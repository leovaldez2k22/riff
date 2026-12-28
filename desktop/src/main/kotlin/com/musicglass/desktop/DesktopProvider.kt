package com.musicglass.desktop

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.*
import com.metrolist.innertubex.extraction.YtConfigParser
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.File
import java.util.concurrent.CompletableFuture

/** Isolated public or verified Music read session. Feed reads never mutate the account. */
internal class DesktopProvider(
    private val configDirectory:File,
    private val policy:()->DesktopStreamingPolicy={DesktopStreamingPolicy()},
    private val networkCost:()->WindowsNetworkCost.Result=WindowsNetworkCost::current,
    private val onSelection:((AudioQuality,WindowsNetworkCost.Result,Boolean)->Unit)?=null,
    /** Explicit test backend; production always uses the real extractor below. */
    private val extractOverride:(suspend (String,AudioQuality)->ExtractedStream?)?=null,
    /** Test seam: the hints and excluded clients each lookup asks with. */
    private val onLookup:((ContentHints,Set<String>)->Unit)?=null,
    private val musicSession:MusicSession?=null,
    engine:io.ktor.client.engine.HttpClientEngine?=null,
    private val lookupDeadlineMs:Long=STREAM_LOOKUP_DEADLINE_MS,
    onRotatedCookies: (MusicCookieRotation) -> Unit = {},
    /** AUDIO-23 test seam: the clock the in-memory SABR parameter cache checks expiry against. */
    private val now:()->Long=System::currentTimeMillis,
    /** Test seam: YouTube's answer about a live station; the argument says whether to ask as a new visitor. */
    private val livePlayer:(suspend (String,Boolean)->String)?=null,
) : MusicFeedClient,AccountMutationClient {
    private val json = Json { ignoreUnknownKeys = true;encodeDefaults=true }
    private val originalAudioTransport=DesktopOriginalAudioTransport(engine?:CIO.create{})
    private val client = HttpClient(originalAudioTransport) {
        followRedirects=musicSession==null
        if (musicSession != null) install(musicCookieRotationPlugin(musicSession, onRotatedCookies))
        install(HttpTimeout) { requestTimeoutMillis = 45_000; connectTimeoutMillis = 15_000; socketTimeoutMillis = 30_000 }
        install(ContentNegotiation) { json(json) }
    }
    private val tube = InnerTube(client)
    init{musicSession?.let{tube.replaceSession(it.cookie,it.visitor,it.syncId,it.accountIndex,true)}}
    val localeDescription get()=tube.locale.toString()
    val originalAudioCounts get()=originalAudioTransport.compressedPresent.get() to originalAudioTransport.compressedRemoved.get()
    private val config = object : PlayerConfigRepository {
        private val prefs = java.util.Properties().apply {
            val f = File(configDirectory, "player-config.properties")
            if (f.isFile) f.inputStream().use { load(it) }
        }
        private fun save() {
            configDirectory.mkdirs()
            val f = File(configDirectory, "player-config.properties")
            val temp = File(configDirectory, "player-config.properties.tmp")
            temp.outputStream().use { prefs.store(it, "Provider player configuration; no credentials") }
            java.nio.file.Files.move(temp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
        override val enabled = true
        override val sourceUrl = "https://raw.githubusercontent.com/ZemerTeam/zemer-cipher/master/library/src/main/assets/player_configs.json"
        override val defaultSourceUrl get() = sourceUrl
        override var cachedJson: String
            get() = prefs.getProperty("json", "")
            set(v) { prefs.setProperty("json", v); save() }
        override var cachedAtMs: Long
            get() = prefs.getProperty("at", "0").toLongOrNull() ?: 0
            set(v) { prefs.setProperty("at", v.toString()); save() }
        override var cachedSourceUrl: String
            get() = prefs.getProperty("source", "")
            set(v) { prefs.setProperty("source", v); save() }
        override var cachedEtag: String
            get() = prefs.getProperty("etag", "")
            set(v) { prefs.setProperty("etag", v); save() }
    }
    private val store = RemotePlayerConfigStore(client, config)
    private val cipher = YouTubeCipherService(client, store)
    /** 9cdbfe44: the `_tcl` player build is read as the plain one, so a live station does not fail at random. */
    private val configParser: YtConfigParser = PlainPlayers(YtConfigParserImpl(client, tube, store))
    private val extractor = InnerTubeExtractor(configParser, cipher, tube)
    private fun quality(download:Boolean):AudioQuality{
        val cost=if(download)WindowsNetworkCost.Result(null)else networkCost()
        return policy().checked().quality(cost,download).also{onSelection?.invoke(it,cost,download)}
    }
    private data class OpenSelection(val quality:AudioQuality,val metered:Boolean)
    /**
     * AUDIO-02: an open resolves the Windows network cost once, not on every 256 KiB fill block. A download's quality
     * is fixed, so it bypasses the query as `quality(download)` already does.
     */
    private fun openSelection(download:Boolean):OpenSelection{
        val cost=if(download)WindowsNetworkCost.Result(null)else networkCost()
        val quality=policy().checked().quality(cost,download).also{onSelection?.invoke(it,cost,download)}
        return OpenSelection(quality,!cost.unmetered)
    }
    suspend fun resolve(videoId:String,download:Boolean=false):ExtractedStream = resolveAtQuality(videoId,quality(download),download)
    /*
     * Startup speed plan Phase 5 (owner, 25 November 2026: look-ahead even on metered connections; only Data Saver stops
     * it). Looked-up addresses stay in memory, never on disk, for this provider, which serves one account and is closed
     * when the account changes. One lookup serves every caller asking for the same song while it runs, so a look-ahead
     * and a skip to that song share it. An address is used until 60 s before it expires; a refused session forgets them
     * all, and a renewal (an address the server rejected) replaces that song's.
     */
    private data class LookupKey(val videoId:String,val quality:AudioQuality,val download:Boolean)
    private class Lookup(val generation:Long,val result:Deferred<ExtractedStream>){@Volatile var completedAtMs=0L}
    private val lookups=java.util.concurrent.ConcurrentHashMap<LookupKey,Lookup>()
    private val lookupScope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    @Volatile private var lookupGeneration=0L
    /** Lookups started, for tests. */
    internal val lookupCount=java.util.concurrent.atomic.AtomicInteger()
    private fun forgetLookups(){lookupGeneration++;lookups.clear()}
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun reusable(entry:Lookup?):Boolean{
        if(entry==null||entry.generation!=lookupGeneration||entry.result.isCancelled)return false
        if(!entry.result.isCompleted)return true
        val stream=runCatching{entry.result.getCompleted()}.getOrNull()?:return false
        val expire=runCatching{java.net.URI(stream.audioUrl).rawQuery?.split('&')?.firstOrNull{it.startsWith("expire=")}?.substringAfter('=')?.toLong()}.getOrNull()
        val expiresAtMs=stream.expiresAt?.toEpochMilliseconds()?:expire?.times(1000)?:(entry.completedAtMs+LOOKUP_UNDATED_REUSE_MS)
        return expiresAtMs-now()>60_000L
    }
    private suspend fun lookUp(videoId:String,quality:AudioQuality,download:Boolean,reuseSabr:Boolean=true):ExtractedStream{
        val key=LookupKey(videoId,quality,download)
        // AUDIO-23: a signed-out SABR resolution is reusable until its own expiry. Each caller still gets a fresh
        // bootstrap (so nothing one session started is handed to another), and no second `/player` call is made. A
        // reconnect that the server refused asks again and replaces the cached parameters instead.
        if(musicSession==null){
            if(reuseSabr)sabrParameters.take(sabrScope,videoId,quality.name,download)?.let{return it}
            else sabrParameters.remove(sabrScope,videoId,quality.name,download)
        }
        var created:Lookup?=null
        val entry=lookups.compute(key){_,old->
            if(reusable(old))old
            else Lookup(lookupGeneration,lookupScope.async(start=CoroutineStart.LAZY){lookupCount.incrementAndGet();resolveAtQuality(videoId,quality,download)}).also{created=it}
        }!!
        // Registered and started outside compute: a handler that runs at once must not touch the map inside it.
        created?.let{fresh->fresh.result.invokeOnCompletion{failure->if(failure!=null)lookups.remove(key,fresh)else fresh.completedAtMs=now()};fresh.result.start()}
        val stream=try{entry.result.await()}catch(refused:MusicSessionRefused){forgetLookups();throw refused}
        // A SABR bootstrap starts one session; it is not handed out twice.
        if(stream.sabrBootstrap!=null){
            lookups.remove(key,entry)
            if(musicSession==null)sabrParameters.put(sabrScope,videoId,quality.name,download,stream,sabrParameterExpiryMs(stream,now()))
        }
        return stream
    }
    /** Exposed to the regression test (AUDIO-23): the one place both look-ahead and open resolve a signed-out stream. */
    internal suspend fun lookUpForTest(videoId:String,quality:AudioQuality,download:Boolean=false)=lookUp(videoId,quality,download)
    /** A renewal asks again; the song's remembered address was rejected and is replaced. */
    private suspend fun renewLookup(videoId:String,quality:AudioQuality,download:Boolean):ExtractedStream{
        lookups.remove(LookupKey(videoId,quality,download))
        // A refused SABR session is not reused from the parameter cache: this answer must be fresh.
        return lookUp(videoId,quality,download,reuseSabr=false)
    }
    /**
     * Phase 5: looks up the next song while this one plays and resolves its media host's name, so a skip or the next
     * song starts without either. Nothing for a song that opens from disk; nothing with Data Saver on.
     */
    fun lookAhead(videoId:String,evenIfCached:Boolean=false){
        if(!videoId.matches(Regex("[A-Za-z0-9_-]{11}"))||now()-refusedAtMs<REFUSED_REST_MS)return
        // Called from the mixer: everything, the network cost check included, runs on the provider's threads.
        lookupScope.launch{
            try{
                val policy=policy().checked()
                if(policy.dataSaver)return@launch
                val quality=policy.quality(networkCost(),false)
                val directory=File(DesktopPaths.root,"audio-cache")
                val scopeTag=musicSession?.let{musicScopeFor(it.syncId)}?:"guest"
                // Owner, 12 December 2026: the start-up look-ahead ([evenIfCached]) runs the lookup even for a song on
                // disk, so the session's first lookup (YouTube's player script, cold code: 8.7 s measured) is paid then.
                if(!evenIfCached)streamIndex(directory).get(scopeTag,videoId,quality.name)?.let{entry->
                    val folder=File(directory,"verified-blocks/"+com.musicglass.data.SqliteLibraryRepository.digest(entry.representationKey))
                    if(File(folder,"0.block").isFile)return@launch
                }
                val stream=lookUp(videoId,quality,false)
                if(stream.sabrBootstrap==null){
                    val address=java.net.URI(stream.audioUrl)
                    address.host?.let{java.net.InetAddress.getAllByName(it)}
                    // Owner, 12 December 2026 (first play under 1.5 s): after the lookup, the open waited 1.1 s for its
                    // first bytes, mostly connecting to a new media server. One byte is asked for here, so the open
                    // finds the connection (TCP, TLS, HTTP/2) already made in the shared client's pool.
                    preconnectMedia(address,stream.headers)
                }
            }catch(c:CancellationException){throw c}catch(_:Exception){}
        }
    }
    private fun preconnectMedia(address:java.net.URI,headers:Map<String,String>){
        if(address.scheme!="https"||address.host==null)return
        val started=System.nanoTime()
        val request=java.net.http.HttpRequest.newBuilder(address).timeout(java.time.Duration.ofSeconds(10))
            .header("Range","bytes=0-0").header("Accept-Encoding","identity")
        headers.filterKeys{it.lowercase() !in setOf("range","accept-encoding","if-range","host","content-length")}.forEach{(k,v)->request.header(k,v)}
        val status=runCatching{DesktopMediaHttp.client.send(request.GET().build(),java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode()}.getOrDefault(-1)
        System.err.println("RIFF_MEDIA_PRECONNECT status=$status ms=${elapsedMs(started)}")
    }
    @Volatile private var preparedPlayersAttached=false
    /** PreprocessedPlayerCache parity: the prepared player script is read from disk instead of prepared again. */
    private suspend fun prepareCipher() {
        if(!preparedPlayersAttached){
            cipher.setPreprocessedPlayerCache({sharedPreparedPlayers.read(it)},{key,value->sharedPreparedPlayers.write(key,value)})
            preparedPlayersAttached=true
        }
        cipher.initialize()
    }
    private val premium=PremiumConfirmations(configDirectory)
    private val premiumScope get()=musicSession?.let{musicScopeFor(it.syncId)}
    /**
     * AUDIO-23 (G6a = Yes): a signed-out SABR resolution's parameters, reusable in memory for this provider's lifetime.
     * It is bounded, checked against the resolution's own expiry before every use, and never written to disk: a one-shot
     * bootstrap is recreated from it for each open, so a look-ahead plus the open it serves costs one `/player` call.
     */
    private val sabrParameters=SabrParameterCache(now=now)
    private val sabrScope get()=musicSession?.let{musicScopeFor(it.syncId)}?:"guest"
    /** 0.50.0 Phase 1.4: seven days of audio-only live variant refusals, keyed by digests only. */
    private val liveAudioOnlyRefusals=LiveAudioRefusals(File(configDirectory,"live-audio-refusals.properties"),now=now)
    private suspend fun resolveAtQuality(videoId:String,quality:AudioQuality,download:Boolean=false):ExtractedStream=try{withTimeout(lookupDeadlineMs){
        require(videoId.matches(Regex("[A-Za-z0-9_-]{11}")))
        // ProviderStreamResolver parity (Task 13.11 / D33): HLS never asked, SABR/bounded-range narrowed as Android,
        // Premium once confirmed, signed out never VISIONOS's tokenless SABR, and WEB_REMIX preferred for downloads.
        val signedOut=musicSession==null
        val hints=desktopStreamHints(download,quality,premium.confirmed(premiumScope),signedOut=signedOut)
        val excluded=desktopSongExclusions(signedOut,download)
        onLookup?.invoke(hints,excluded)
        val lookupStarted=System.nanoTime()
        var cipherMs=0L
        ((if(extractOverride!=null)extractOverride.invoke(videoId,quality)else{
            prepareCipher()
            cipherMs=elapsedMs(lookupStarted)
            val preferred=desktopDownloadClientOverride(download,excluded)?.let{client->
                try{extractor.extract(videoId,hints=hints.copy(playbackClientOverrideId=client),excludedClients=excluded,audioQuality=quality)}
                catch(c:CancellationException){throw c}
                catch(_:Exception){null}
            }
            preferred?:extractor.extract(videoId,hints=hints,excludedClients=excluded,audioQuality=quality)
        })?:throw java.io.IOException("Provider returned no playable source"))
            .also{if(premiumOnlyFormat(it.itag))premium.record(premiumScope)}
            .also{refusedAtMs=Long.MIN_VALUE/2}
            // Owner's signed-in checks, 27 November 2026: which client and format each lookup got, and what was asked.
            // No song id, address or account: only the client, format and the hints.
            .also{System.err.println("RIFF_STREAM_LOOKUP signedIn=${!signedOut} download=$download quality=${quality.name} premiumHint=${premium.confirmed(premiumScope)&&quality==AudioQuality.HIGH} sabrAllowed=${download||signedOut} excluded=${excluded.sorted()} client=${it.clientName} itag=${it.itag} mime=${it.mimeType?.substringBefore(';')} sabr=${it.sabrBootstrap!=null} bounded=${it.requireBoundedRange} hls=${it.mimeType?.contains("mpegurl",true)==true||it.audioUrl.contains(".m3u8")} cipher_ms=$cipherMs total_ms=${elapsedMs(lookupStarted)}")}
    }}catch(_:TimeoutCancellationException){throw StreamLookupTimeoutException(lookupDeadlineMs)}
    catch(c:CancellationException){throw c}catch(e:Exception){if(streamRefused(generateSequence<Throwable>(e){it.cause}.take(16).toList()))refusedAtMs=now()
        if(musicSession!=null&&musicAuthenticationRefusal(e))throw MusicSessionRefused();throw e}
    /**
     * 28 December 2026: when YouTube last refused a song. Songs the pointer rests on are not looked up for a while after it;
     * only what is played asks, and the first song that plays ends the rest.
     */
    @Volatile private var refusedAtMs=Long.MIN_VALUE/2
    /**
     * Owner, 9 December 2026 ("add the ability to stream videos in Riff"): the picture of a video, an episode or a live
     * station, asked for as the phone's ProviderStreamResolver does (`wantVideo`, capped at [maxHeight]). Media
     * Foundation opens it itself, so only a direct address is asked for: no SABR, and HLS only for a live picture.
     */
    suspend fun resolveVideo(videoId:String,maxHeight:Int,live:Boolean=false,allowHls:Boolean=live,allowSabr:Boolean=false):ExtractedStream=try{withTimeout(lookupDeadlineMs){
        require(videoId.matches(Regex("[A-Za-z0-9_-]{11}")))
        val hints=com.metrolist.innertubex.extraction.ContentHints(isLive=live,wantVideo=true,maxVideoHeight=maxHeight)
            .withStreamCapabilities(allowHls=allowHls,allowSabr=allowSabr,allowBoundedRange=false)
        val scripted=videoExtractOverride
        val found=if(scripted!=null)scripted(videoId,maxHeight) else{
            prepareCipher()
            extractor.extract(videoId,hints=hints,excludedClients=emptySet(),audioQuality=quality(false))
        }
        (found?.takeIf{it.videoUrl!=null}?:throw java.io.IOException("Provider returned no picture"))
            .also{System.err.println("RIFF_VIDEO_LOOKUP live=$live client=${it.clientName} itag=${it.videoItag} mime=${it.videoMimeType?.substringBefore(';')} height=${it.videoHeight}")}
    }}catch(_:TimeoutCancellationException){throw StreamLookupTimeoutException(lookupDeadlineMs)}
    /** The SABR picture as one progressive byte flow (init segment then media), as the phone's SabrAudioDataSource(video) reads it. */
    @OptIn(com.metrolist.innertubex.sabr.ExperimentalSabrApi::class)
    internal fun sabrVideoBytes(bootstrap:com.metrolist.innertubex.sabr.SabrBootstrap)=com.metrolist.innertubex.sabr.SabrVideoStream(client,bootstrap).bytes()
    /** FP3: the SABR picture's chunks from [startMs], its read-ahead paced by the sound's [position]. */
    @OptIn(com.metrolist.innertubex.sabr.ExperimentalSabrApi::class)
    internal fun sabrVideoChunks(bootstrap:com.metrolist.innertubex.sabr.SabrBootstrap,startMs:Long,position:()->Long)=
        com.metrolist.innertubex.sabr.SabrVideoStream(client,bootstrap,playbackPositionMs=position,initialPlayerTimeMs=startMs).chunks()
    /** Tests: a scripted video lookup instead of the network. */
    @Volatile internal var videoExtractOverride:((String,Int)->ExtractedStream?)?=null
    suspend fun suggestions(query:String):SearchSuggestions=withContext(Dispatchers.IO){withinProviderDeadline(15000){
        require(query.length in 1..100)
        val response=tube.getSearchSuggestions(YouTubeClient.WEB_REMIX,query,false)
        if(response.status.value!=200)throw ProviderHttpException(response.status.value,"Suggestions")
        val bytes=response.bodyAsChannel().toInputStream().use{it.readNBytes(1_000_001)}
        require(bytes.size<=1_000_000){"Suggestions response exceeds byte limit"}
        parseSearchSuggestions(json.parseToJsonElement(bytes.toString(Charsets.UTF_8)),query)
    }}
    suspend fun search(query: String): List<SongItem> = searchResults(query).tracks
    /** One filtered YouTube Music search's first page; null when it failed. */
    private suspend fun filteredSearch(query:String,params:String):List<ProviderHomeCard>?=try{
        val filtered=tube.search(YouTubeClient.WEB_REMIX,query,params=params,setLogin=false)
        if(filtered.status.value==200)parseDesktopCatalogPage(json.parseToJsonElement(filtered.bodyAsText())).cards else null
    }catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){null}

    /**
     * [known]: video ids this PC knows (played, liked, downloaded), ranked first among title matches; [suggestionsOn]:
     * whether the search box may ask YouTube Music's suggestions (SearchTitleRescue.kt asks them only then).
     */
    suspend fun searchResults(query: String, known: Set<String> = emptySet(), suggestionsOn: Boolean = true, exact: Boolean = false, mine: suspend () -> Set<String> = { emptySet() }, early: ((DesktopSearchResult) -> Unit)? = null): DesktopSearchResult = withinProviderDeadline(45_000) { kotlinx.coroutines.coroutineScope {
        require(query.length in 1..200)
        // Owner, 21 November 2026 (search was slow): the Songs-filtered search starts alongside the main one instead of
        // after it. Owner, 27 December 2026: it is always read too, since the song asked for may be missing although
        // another of the same name is there (SearchTogether.kt).
        val filteredSongs = async { if(exact)emptyList() else filteredSearch(query,SONGS_FILTER).orEmpty() }
        // Android also falls back to mixed search when the provider retires a static Songs filter.
        val response = tube.search(YouTubeClient.WEB_REMIX, query, params = if(exact)SEARCH_EXACT_PARAMS else null, setLogin = false)
        if (response.status.value != 200) throw ProviderHttpException(response.status.value, "Provider search")
        val root = json.parseToJsonElement(response.bodyAsText())
        // Keep the primary endpoint's type: a collection's play button is not a song row.
        val music = try { parseDesktopSearchResult(root) }
            catch (_: ProviderUnavailableException) { DesktopSearchResult(emptyList()) }
        // Feature 9: titles are compared with the words YouTube Music searched for, not with a misspelling of them.
        val meant=music.correction?.takeIf{!it.suggested}?.shown?:query
        // Problem 3 (25 December 2026): what is already here shows while the songs are late. They get a moment first, so
        // that the best match does not change under the pointer.
        val songs=kotlinx.coroutines.withTimeoutOrNull(SEARCH_SONGS_GRACE_MS){filteredSongs.await()}?:run{
            if(music.cards.isNotEmpty())early?.invoke(music)
            filteredSongs.await()
        }
        val together=searchTogether(music.cards,songs,meant,if(exact)emptySet()else mine(),known)
        // Owner, 11 December 2026: a title alone can miss the song meant; see SearchTitleRescue.kt. A failed request
        // leaves the answer as it was.
        val best=try{
            if(exact)music.cards else rescueTitleSearch(meant,together,known,
                suggest=if(suggestionsOn&&meant.length<=100){words->try{suggestions(words).queries}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){null}}else null,
                songs={words->filteredSearch(words,SONGS_FILTER)},videos={words->filteredSearch(words,VIDEOS_FILTER)})
        }catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){together}
        // A song that moved to the top takes the place of YouTube's best match.
        val merged=music.copy(cards=best,topResult=music.topResult?.let{top->best.firstOrNull()?.takeIf{it.key()!=top.key()}?:top})
        if (merged.tracks.isNotEmpty()) merged else merged.copy(cards=(merged.cards+searchPage(query).cards).distinctBy{it.key()})
    } }

    /** Feature 29: one kind's rows for [query], 20 or so at a time; [cursor] asks for the next ones. */
    suspend fun searchKind(query:String,kind:String,cursor:String?=null):Pair<List<ProviderHomeCard>,String?> = withinProviderDeadline(30_000){ coroutineScope {
        require(query.length in 1..200 && (cursor?.length?:0)<=32768)
        val params=requireNotNull(SEARCH_KIND_PARAMS[kind])
        val featured=if(kind=="Playlists"&&cursor==null)async{filteredSearch(query,SEARCH_FEATURED_PLAYLISTS).orEmpty()}else null
        val response=tube.search(YouTubeClient.WEB_REMIX,query=if(cursor==null)query else null,params=if(cursor==null)params else null,continuation=cursor,setLogin=false)
        if(response.status.value!=200)throw ProviderHttpException(response.status.value,"Provider search")
        val page=parseDesktopCatalogPage(json.parseToJsonElement(response.bodyAsText()))
        (featured?.await().orEmpty()+page.cards).filter{ofSearchKind(kind,it)}.distinctBy{it.key()} to page.next
    } }

    suspend fun searchPage(query:String,cursor:String?=null):DesktopCatalogPage=withinProviderDeadline(45_000){
        require(query.length in 1..200 && (cursor?.length?:0)<=32768)
        val response=tube.search(YouTubeClient.WEB,query=query,continuation=cursor,setLogin=false)
        if(response.status.value!=200)throw ProviderHttpException(response.status.value,"Public video search")
        val payload=json.parseToJsonElement(response.bodyAsText())
        (payload as? JsonObject)?.get("responseContext")?.jsonObject?.get("visitorData")?.jsonPrimitive?.contentOrNull?.let{tube.visitorData=it}
        parseDesktopCatalogPage(payload)
    }
    suspend fun catalog(browseId:String="FEmusic_home",cursor:String?=null,params:String?=null):DesktopCatalogPage=withinProviderDeadline(45_000){
        require(browseId.length in 1..300 && (cursor?.length?:0)<=32768)
        val response=musicRequest{tube.browse(YouTubeClient.WEB_REMIX,browseId=if(cursor==null)browseId else null,params=if(cursor==null)params else null,continuation=cursor,setLogin=musicSession!=null)}
        val payload=musicPayload(response)
        (payload as? JsonObject)?.get("responseContext")?.jsonObject?.get("visitorData")?.jsonPrimitive?.contentOrNull?.let{tube.visitorData=it}
        parseDesktopCatalogPage(payload,browseId.takeIf{it.startsWith("MPRE")}).let{page->
            if(browseId in LIKED_MUSIC_IDS&&cursor==null)page.copy(artworkUrl=LIKED_MUSIC_ART)else page
        }
    }
    /** A page of a playlist from a link, from YouTube itself: YouTube Music leaves some playlists empty (27 December 2026). */
    suspend fun linkedPage(id:String,cursor:String?):LinkedPage=withinProviderDeadline(45_000){
        require(id.matches(Regex("[A-Za-z0-9_-]{2,198}"))&&(cursor?.length?:0)<=32768)
        val response=musicRequest{tube.browse(YouTubeClient.WEB,browseId=if(cursor==null)"VL$id"else null,params=if(cursor==null)WITH_LOST else null,continuation=cursor,setLogin=musicSession!=null)}
        parseLinkedPage(musicPayload(response))
    }
    /**
     * A signed-out YouTube Music request with fields the library cannot send (24 December 2026). [endpoint] is one of
     * YouTube Music's own ("browse", "next", "search"); [fields] go beside the usual client description.
     */
    private suspend fun musicPost(endpoint:String,fields:Map<String,JsonElement>):JsonElement{
        require(endpoint in setOf("browse","next","search","music/get_queue"))
        val music=YouTubeClient.WEB_REMIX
        val described=JsonObject(mapOf("clientName" to JsonPrimitive(music.clientName),"clientVersion" to JsonPrimitive(music.clientVersion),
            "hl" to JsonPrimitive(tube.locale.hl),"gl" to JsonPrimitive(tube.locale.gl))+(tube.visitorData?.let{mapOf("visitorData" to JsonPrimitive(it))}?:emptyMap()))
        val body=JsonObject(fields+("context" to JsonObject(mapOf("client" to described))))
        val reply=client.post("https://music.youtube.com/youtubei/v1/$endpoint?prettyPrint=false") {
            header("Origin","https://music.youtube.com");header("Referer","https://music.youtube.com/")
            setBody(io.ktor.http.content.TextContent(body.toString(),io.ktor.http.ContentType.Application.Json))
        }
        if(reply.status.value!=200)throw ProviderHttpException(reply.status.value,"YouTube Music $endpoint")
        val bytes=reply.bodyAsChannel().toInputStream().use{it.readNBytes(16_000_001)}
        require(bytes.size<=16_000_000){"YouTube Music's answer is too long"}
        return json.parseToJsonElement(bytes.toString(Charsets.UTF_8))
    }
    /** The charts of one country. YouTube reads the choice from the page's form; `params` never changed the chart. */
    suspend fun charts(country:String):ChartsData=withinProviderDeadline(45_000){
        val code=checkedChartsCountry(country)
        parseChartsPage(musicPost("browse",mapOf("browseId" to JsonPrimitive(EXPLORE_CHARTS_BROWSE_ID),
            "formData" to JsonObject(mapOf("selectedValues" to JsonArray(listOf(JsonPrimitive(code))))))),code)
    }
    /** The ranked songs of one chart list ("Top 100 Music Videos India"), with their arrows. */
    suspend fun chartList(list:ProviderHomeCard):List<ChartEntry>{
        val page=catalog(checkNotNull(list.browseId))
        return rankedEntries(page.cards.filter{it.videoId!=null},page.raw?.let{json.parseToJsonElement(it)})
    }
    /** A station YouTube keeps itself: an artist's own (RDEM...), one made from a playlist (RDAMPL...), or a mood of one. */
    suspend fun station(playlistId:String,params:String?=null,videoId:String?=null,cursor:String?=null):DesktopCatalogPage=withinProviderDeadline(45_000){
        require(playlistId.length in 3..300&&(videoId==null||videoId.matches(PLAYABLE_ID)))
        val response=tube.next(YouTubeClient.WEB_REMIX,videoId=videoId,playlistId=playlistId,params=params,continuation=cursor)
        if(response.status.value!=200)throw ProviderHttpException(response.status.value,"Station")
        val payload=json.parseToJsonElement(response.bodyAsText())
        (payload as? JsonObject)?.get("responseContext")?.jsonObject?.get("visitorData")?.jsonPrimitive?.contentOrNull?.let{tube.visitorData=it}
        parseDesktopCatalogPage(payload)
    }
    suspend fun recommendations(videoId:String,cursor:String?=null):DesktopCatalogPage=withinProviderDeadline(45_000){
        require(videoId.matches(Regex("[A-Za-z0-9_-]{11}")))
        resolveRadioPage(videoId,cursor,next={token->
            val response=tube.next(YouTubeClient.WEB_REMIX,videoId=videoId,playlistId="RDAMVM$videoId",params="wAEB",continuation=token)
            if(response.status.value!=200)throw ProviderHttpException(response.status.value,"Recommendations")
            val payload=json.parseToJsonElement(response.bodyAsText())
            (payload as? JsonObject)?.get("responseContext")?.jsonObject?.get("visitorData")?.jsonPrimitive?.contentOrNull?.let{tube.visitorData=it}
            parseDesktopCatalogPage(payload)
        },related={id->catalog(id)},artistSearch={name->searchResults(name).cards})
    }
    /** Who performed, wrote and produced a song, as YouTube Music's own credits window says; empty when it has none. */
    suspend fun credits(videoId:String):List<SongCredit> = withinProviderDeadline(20_000){
        require(videoId.matches(PLAYABLE_ID))
        songCredits(musicPost("browse",mapOf("browseId" to JsonPrimitive("MPTC$videoId"))))
    }
    /** Feature 38: live takes, acoustic versions and covers of a song, from its "Related" page. */
    suspend fun otherVersions(videoId:String):List<SongItem> = withinProviderDeadline(30_000){
        require(videoId.matches(PLAYABLE_ID))
        val next=tube.next(YouTubeClient.WEB_REMIX,videoId=videoId)
        if(next.status.value!=200)throw ProviderHttpException(next.status.value,"Related songs")
        val related=relatedBrowseId(json.parseToJsonElement(next.bodyAsText()))?:return@withinProviderDeadline emptyList()
        catalog(related).sections.firstOrNull{it.title.equals("Other performances",ignoreCase=true)}?.cards.orEmpty()
            .filter{it.videoId!=null&&it.videoId!=videoId}.distinctBy{it.videoId}.map{it.listed()}
    }
    /**
     * Android albumFor / artistFor: the song's own row in YouTube Music's watch answer names its album and artist. An
     * artist still unknown is found by searching for the song's artist name, as Android's Artists-filter search does.
     */
    suspend fun songLinks(videoId:String,artist:String):Pair<String?,String?> = withinProviderDeadline(30_000){
        require(videoId.matches(Regex("[A-Za-z0-9_-]{11}")))
        val response=tube.next(YouTubeClient.WEB_REMIX,videoId=videoId)
        if(response.status.value>=400)throw ProviderHttpException(response.status.value,"Song links")
        val (album,artistId)=songLinksFrom(json.parseToJsonElement(response.bodyAsText()),videoId)
        album to (artistId ?: artist.substringBefore(" \u2022 ").substringBefore(", ").trim().takeIf(String::isNotBlank)?.let{name->
            searchResults(name).cards.firstOrNull{it.kind==CatalogKind.Artist&&lyricsNormalize(it.title)==lyricsNormalize(name)}?.browseId})
    }
    /** The page behind an artist's own address ("@coldplay"), or null when YouTube knows no such address. */
    suspend fun artistForHandle(handle:String):String?=withinProviderDeadline(20_000){
        val reply=client.post("https://www.youtube.com/youtubei/v1/navigation/resolve_url?prettyPrint=false") {
            setBody(io.ktor.http.content.TextContent(handleLookupBody(handle).toString(),io.ktor.http.ContentType.Application.Json))
        }
        if(reply.status.value==404)return@withinProviderDeadline null
        if(reply.status.value>=400)throw ProviderHttpException(reply.status.value,"Artist link")
        val bytes=reply.bodyAsChannel().toInputStream().use{it.readNBytes(1_000_001)}
        require(bytes.size<=1_000_000)
        handleBrowseId(json.parseToJsonElement(bytes.toString(Charsets.UTF_8)))
    }
    suspend fun artistPhoto(name:String,channel:String?):String?=withTimeoutOrNull(30_000) {
        suspend fun photo(id:String):String? {
            val page=catalog(id)
            val root=page.raw?.let{json.parseToJsonElement(it)}?:return null
            val header=listOf("musicImmersiveHeaderRenderer","musicVisualHeaderRenderer","musicDetailHeaderRenderer").firstNotNullOfOrNull{catalogRenderer(root,it)}
            return providerThumbnail(header?.get("thumbnail"))?:providerThumbnail(header?.get("foregroundThumbnail"))
        }
        suspend fun optional(id:String):String?=try{photo(id)}catch(cancel:CancellationException){throw cancel}catch(_:Exception){null}
        channel?.takeIf{it.matches(Regex("UC[A-Za-z0-9_-]{22}"))}?.let{optional(it)}?.let{return@withTimeoutOrNull it}
        val id=searchResults(name).cards.firstOrNull{it.kind==CatalogKind.Artist&&lyricsNormalize(it.title)==lyricsNormalize(name)}?.browseId?:return@withTimeoutOrNull null
        optional(id)
    }
    /** The years these songs came out, as YouTube Music writes them in a queue; what it names none for is left out. */
    suspend fun songYears(ids:List<String>):Map<String,Int> = withinProviderDeadline(30_000){
        require(ids.size in 1..50&&ids.all(PLAYABLE_ID::matches))
        readSongYears(musicPost("music/get_queue",mapOf("videoIds" to JsonArray(ids.map(::JsonPrimitive)))))
    }
    /** What YouTube Music's queue calls these videos, in one request (feature 40). */
    suspend fun queueCards(ids:List<String>):List<ProviderHomeCard> = withinProviderDeadline(30_000){
        require(ids.size in 1..50&&ids.all(PLAYABLE_ID::matches))
        parseCatalogCards(musicPost("music/get_queue",mapOf("videoIds" to JsonArray(ids.map(::JsonPrimitive)))))
    }
    /** How many hear a live station now and since when it is on air (feature 22), as YouTube's own page asks each few seconds. */
    suspend fun stationNow(videoId:String):StationNow? = withinProviderDeadline(20_000){
        require(PLAYABLE_ID.matches(videoId))
        val reply=client.post("https://www.youtube.com/youtubei/v1/updated_metadata?prettyPrint=false") {
            setBody(io.ktor.http.content.TextContent(stationNowBody(videoId).toString(),io.ktor.http.ContentType.Application.Json))
        }
        if(reply.status.value>=400)throw ProviderHttpException(reply.status.value,"Live listeners")
        val bytes=reply.bodyAsChannel().toInputStream().use{it.readNBytes(1_000_001)}
        require(bytes.size<=1_000_000)
        stationNow(json.parseToJsonElement(bytes.toString(Charsets.UTF_8)))
    }
    private val radioGate=kotlinx.coroutines.sync.Semaphore(4)
    /** [onChannel] hears each channel as it answers: its live streams, none when it is off air, null when it could not be asked. */
    suspend fun liveStations(category:String="All",onChannel:(RadioChannel,List<ProviderHomeCard>?)->Unit={_,_->}):List<ProviderHomeSection> = coroutineScope {
        require(category in radioCategories)
        val shelves=channelsForRadio(category).map{channel->async(Dispatchers.IO){
            radioGate.acquire()
            val cards:List<ProviderHomeCard>? = try{withTimeoutOrNull(18_000){
                // Lag audit (11 December 2026), as the phone does: the channel's Live list is asked for by its id, about an
                // eighth of the bytes of the channel's page (which some fifty channels made several hundred MB a visit to
                // read and search). The page is still read when that fails or the channel has no id.
                val listed=if(channel.id.isEmpty())null else runCatching{
                    val reply=client.post("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false") {
                        setBody(io.ktor.http.content.TextContent(channelStreamsBody(channel.id).toString(),io.ktor.http.ContentType.Application.Json))
                    }
                    if(reply.status.value>=400)null else {
                        val bytes=reply.bodyAsChannel().toInputStream().use{it.readNBytes(5_000_001)}
                        require(bytes.size<=5_000_000)
                        json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).takeIf{catalogRenderer(it,"twoColumnBrowseResultsRenderer")!=null}
                    }
                }.getOrNull()
                val root=listed?:run{
                    val response=client.get("https://www.youtube.com/@${channel.handle}/streams") {
                        header("User-Agent","Mozilla/5.0");header("Accept-Language","en-US,en;q=0.9")
                    }
                    if(response.status.value!=200)null else {
                        val bytes=response.bodyAsChannel().toInputStream().use{it.readNBytes(5_000_001)}
                        require(bytes.size<=5_000_000)
                        youtubeInitialData(bytes.toString(Charsets.UTF_8))
                    }
                }
                root?.let(::parseCatalogCards)?.filter{it.kind==CatalogKind.Live&&it.videoId!=null}?.map{it.copy(subtitle=channel.name)}
            }}catch(cancel:CancellationException){throw cancel}catch(_:Exception){null}finally{radioGate.release()}
            onChannel(channel,cards)
            cards?.takeIf{it.isNotEmpty()}?.let{ProviderHomeSection(channel.name,it)}
        }}.awaitAll().filterNotNull()
        uniqueRadioShelves(shelves).also{if(category=="Featured"||category=="All")check(it.isNotEmpty()){"No live stations could be reached"}}
    }
    suspend fun podcastSections(genre:String="For you",cachedHome:DesktopCatalogPage?=null):List<ProviderHomeSection> {
        // Android parity (audited 23 November 2026): a genre chip searches "<genre> podcasts" with the Podcasts filter.
        if(genre!="For you")return withinProviderDeadline(45_000){
            val response=musicRequest{tube.search(YouTubeClient.WEB_REMIX,"$genre podcasts",params="EgWKAQJQAWoMEA4QChADEAQQCRAF",setLogin=musicSession!=null)}
            val cards=parseDesktopCatalogPage(musicPayload(response)).cards.filter{it.kind in setOf(CatalogKind.Podcast,CatalogKind.Episode)}
            if(cards.isEmpty())emptyList()else listOf(ProviderHomeSection(genre,cards))
        }
        // Lag audit Fix 4: reuse the already-loaded Home page instead of issuing a second sequential Home request.
        val home=cachedHome?.takeIf{it.raw!=null}?:catalog()
        val existing=home.sections.filter(::podcastShelf)
        val root=home.raw?.let{json.parseToJsonElement(it)}
        val endpoint=root?.let{catalogBrowseFilter(it,"Podcasts")}
        val dedicated=endpoint?.let{try{catalog(it.first,params=it.second).sections}catch(cancel:CancellationException){throw cancel}catch(auth:MusicSessionRefused){throw auth}catch(_:Exception){emptyList()}}.orEmpty()
        if((dedicated+existing).isNotEmpty())return(dedicated+existing).distinctBy{it.title}
        val response=musicRequest{tube.search(YouTubeClient.WEB_REMIX,"podcasts",params="EgWKAQJQAWoMEA4QChADEAQQCRAF",setLogin=musicSession!=null)}
        val cards=parseDesktopCatalogPage(musicPayload(response)).cards.filter{it.kind in setOf(CatalogKind.Podcast,CatalogKind.Episode)}
        return if(cards.isEmpty())emptyList()else listOf(ProviderHomeSection("Discover shows",cards))
    }

    override suspend fun readFeed(command:DesktopCommand.BrowseProvider)=catalog(command.id,command.cursor,command.params)
    override suspend fun readLibrary(command:DesktopCommand.BrowseProvider):DesktopCatalogPage=withinProviderDeadline(45000){
        check(musicSession!=null){"Connect a Music account to read its library"}
        val response=musicRequest{tube.browse(YouTubeClient.WEB_REMIX,browseId=command.id,continuation=command.cursor?:command.sort,params=command.params,setLogin=true)}
        parseDesktopCatalogPage(musicPayload(response),command.id.takeIf{it.startsWith("MPRE")}).let{page->
            if(command.id in LIKED_MUSIC_IDS&&command.cursor==null)page.copy(artworkUrl=LIKED_MUSIC_ART)else page
        }
    }
    override suspend fun readPodcasts(genre:String)=podcastSections(genre)
    override suspend fun readPodcasts(genre:String,cachedHome:DesktopCatalogPage?)=podcastSections(genre,cachedHome)
    private suspend fun musicRequest(block:suspend ()->io.ktor.client.statement.HttpResponse):io.ktor.client.statement.HttpResponse=try{block()}catch(c:CancellationException){throw c}catch(e:Exception){if(musicSession!=null&&musicAuthenticationRefusal(e))throw MusicSessionRefused();throw e}
    private suspend fun musicPayload(response:io.ktor.client.statement.HttpResponse):JsonElement {
        if(musicSession!=null&&response.status.value==401)throw MusicSessionRefused()
        // An error answer's body is capped at 64 KiB; a successful page keeps its own 4 MiB limit.
        val ok=response.status.value in 200..299
        val limit=if(ok)4*1024*1024 else MAX_ERROR_BODY_BYTES
        val bytes=response.bodyAsChannel().toInputStream().use{it.readAtMost(limit)}
        if(ok)require(bytes.size<=limit){"Provider response exceeds byte limit"}
        val payload=runCatching{json.parseToJsonElement(bytes.toString(Charsets.UTF_8))}.getOrNull()
        val error=(payload as? JsonObject)?.get("error") as? JsonObject
        if(musicSession!=null&&error?.get("status")?.jsonPrimitive?.contentOrNull=="UNAUTHENTICATED")throw MusicSessionRefused()
        if(response.status.value!=200)throw ProviderHttpException(response.status.value,"Catalog")
        // Android ProviderCatalogRepository: an HTTP 200 whose body is an error envelope is a failure, not an empty page.
        providerEnvelopeError(payload)?.let{throw it}
        return checkNotNull(payload){"Provider response is not JSON"}
    }
    /**
     * Owner, 12 December 2026 (a saved song's first play waited 9 s on the account's failing lookup): the song from this
     * provider's disk cache, with no lookup, or null when it is not there.
     */
    suspend fun openCached(videoId:String):CachedByteSource? {
        if(!videoId.matches(Regex("[A-Za-z0-9_-]{11}")))return null
        val selection=openSelection(false)
        val scopeTag=musicSession?.let{musicScopeFor(it.syncId)}?:"guest"
        return openFromDisk(videoId,selection.quality,File(DesktopPaths.root,"audio-cache"),scopeTag,selection.metered)
    }
    suspend fun openAudio(videoId:String,download:Boolean=false):CachedByteSource {
        val selection=openSelection(download)
        val selectedQuality=selection.quality
        val metered=selection.metered
        val directory = File(DesktopPaths.root, "audio-cache")
        val scopeTag = musicSession?.let { musicScopeFor(it.syncId) } ?: "guest"
        if(!download)openFromDisk(videoId,selectedQuality,directory,scopeTag,metered)?.let{return it}
        val started=System.nanoTime()
        val stream=lookUp(videoId,selectedQuality,download)
        val resolved=System.nanoTime()
        val duration = (stream.mediaMetadata?.durationSeconds ?: 0) * 1000L
        // AUDIO-23: a reused SABR resolution's copy need not carry the extractor's body metadata; its bootstrap does.
        val sabrDuration = if (duration > 0) duration else stream.sabrBootstrap?.durationMs ?: 0L
        return (stream.sabrBootstrap?.let { bootstrap ->
            GrowingMediaByteSource(directory, sabrDuration, com.metrolist.innertubex.sabr.SabrAudioStream(client, bootstrap).bytes(),reconnect={
                val renewed=renewLookup(videoId,selectedQuality,download)
                check(renewed.itag==stream.itag&&renewed.codecs==stream.codecs&&renewed.mimeType==stream.mimeType){"Media representation changed during reconnect"}
                com.metrolist.innertubex.sabr.SabrAudioStream(client,checkNotNull(renewed.sabrBootstrap){"Media transport changed during reconnect"}).bytes()
            })
        } ?: HttpRangeByteSource(java.net.URI(stream.audioUrl), stream.headers, directory, duration,representationKey=representation(stream,selectedQuality),cacheBudgetBytes={policy().checked().cacheSizeBytes},
            cacheKeepFreeBytes=CACHE_KEEP_FREE_BYTES,loadWholeSong=!download,
            aheadLimitMs={desktopAheadLimitMs(policy().dataSaver,metered)},
            entryTag=CacheEntryTag(scopeTag,videoId,selectedQuality.name),
            refreshLease={
            // Audit W5 (22 November 2026): renewed at the quality it opened with, not one picked again under today's network.
            val renewed=runBlocking{renewLookup(videoId,selectedQuality,download)}
            check(renewed.sabrBootstrap==null){"Provider transport changed; reopen at content time"}
            MediaLease(java.net.URI(renewed.audioUrl),renewed.headers,representation(renewed,selectedQuality))
        })).also{
            it.loudnessDb=validLoudnessDb(stream.loudnessDb);it.startupTiming=StartupTiming("network",elapsedMs(started,resolved),elapsedMs(resolved))
            val key=representation(stream,selectedQuality)
            val length=stream.contentLengthBytes
            if(!download&&it is HttpRangeByteSource&&key!=null&&length!=null&&key.matches(DesktopCachedStreamEntry.KEY)&&length in 1..134_217_728L)
                streamIndex(directory).put(scopeTag,videoId,selectedQuality.name,DesktopCachedStreamEntry(key,length,duration.coerceAtLeast(0),it.loudnessDb))
        }
    }
    /** A validated live choice: the media playlist, its already-fetched text, headers and whether it is sound-only. */
    private data class LiveChoice(val uri:java.net.URI,val text:String,val headers:Map<String,String>,val audioOnly:Boolean)
    /**
     * Desktop live streams (owner, 27 November 2026): a station is asked for as the phone asks (live, video allowed, HLS
     * allowed, no SABR), and its manifest is prepared with the same challenge solver. 0.50.0 Phase 1.4: signed in, the
     * audio-only variant is preferred; an audio-only HTTP 403 is remembered for seven days and the muxed/lowest-overhead
     * fallback is used instead. Signed out, the lowest-overhead playable variant is chosen. The media playlist fetched
     * while validating a choice is the one the reader starts from, so starting costs one request per choice.
     */
    private val openData=lazy{OpenData()}
    /** Feature 57: a radio station's stream; the list names its address at each start. */
    suspend fun openStation(id:String):CachedByteSource {
        val address=withinProviderDeadline(30_000){WorldRadio(openData.value::read).address(id)}
        return StationByteSource(java.net.URI(address))
    }
    suspend fun openLive(videoId:String):CachedByteSource {
        require(videoId.matches(Regex("[A-Za-z0-9_-]{11}")))
        val scope=musicSession?.let{musicScopeFor(it.syncId)}?:"guest"
        var headers:Map<String,String> = emptyMap()
        suspend fun choose(fresh:Boolean):LiveChoice {
            // RA1: a station looked up in the last half hour starts from its remembered address; one that no longer
            // answers is looked up again.
            val remembered=if(fresh)null else liveManifests.get(videoId)
            val (manifest,sent)=remembered?:liveManifest(videoId);headers=sent
            val master=java.net.URI(manifest)
            val masterText=try{liveFetch(master,sent,2L*1024*1024).toString(Charsets.UTF_8)}catch(error:LiveHttpException){
                if(remembered==null)throw error
                liveManifests.forget(videoId)
                return choose(true)
            }
            val choices=chooseLivePlaylist(livePlaylistChoices(master,masterText),signedOut=musicSession==null,
                audioOnlyRefused=liveAudioOnlyRefusals.refused(scope,videoId),saveData=policy().dataSaver)
            var last:Exception?=null;var recorded=false
            for(choice in choices){
                try{
                    val body=liveFetch(choice.uri,sent,2L*1024*1024).toString(Charsets.UTF_8)
                    return LiveChoice(choice.uri,body,sent,choice.audioOnly)
                }catch(error:LiveHttpException){
                    last=error
                    // 0.50.0 Phase 1.4: remember only that this station's audio-only choice was refused; the key on
                    // disk is a digest, never the station id, address or its parameters.
                    if(error.status==403&&choice.audioOnly&&!recorded&&musicSession!=null){liveAudioOnlyRefusals.record(scope,videoId);recorded=true}
                    if(error.status in setOf(403,404,410))continue
                    throw error
                }
            }
            throw last?:java.io.IOException("The live station listed no playable stream")
        }
        val first=withContext(Dispatchers.IO){choose(false)}
        // A sound-only choice can also refuse a segment after its playlist was accepted; the reader reports that too.
        val onRefused: (suspend (java.net.URI) -> Unit)? = if (first.audioOnly && musicSession != null) {
            val handler: suspend (java.net.URI) -> Unit = { refused -> if (refused == first.uri) liveAudioOnlyRefusals.record(scope, videoId) }
            handler
        } else null
        return LiveHlsByteSource(first.uri,{uri,max->liveFetch(uri,headers,max)},renew={choose(true).uri},initialText=first.text,onRefused=onRefused)
    }
    /**
     * Owner, 9 December 2026 ("do the live picture too"): a live station's picture, as whole HLS segments (MPEG-TS, or
     * fragmented MP4 after its init segment) for the native live feed. Its own variant, chosen by [maxHeight]; the
     * sound keeps its own stream. [LivePicture.fragmented] says which container the segments are.
     */
    suspend fun openLivePicture(videoId:String,maxHeight:Int):LivePicture {
        require(videoId.matches(Regex("[A-Za-z0-9_-]{11}")))
        // RA1: the picture starts from the address the sound just looked up, when there is one that still answers.
        val remembered=liveManifests.get(videoId)
        val (manifest,sent)=remembered?:liveManifest(videoId)
        return withContext(Dispatchers.IO){
            val master=java.net.URI(manifest)
            val masterText=try{liveFetch(master,sent,2L*1024*1024).toString(Charsets.UTF_8)}catch(error:LiveHttpException){
                if(remembered==null)throw error
                liveManifests.forget(videoId)
                return@withContext null
            }
            val chosen=pickLiveVideoPlaylist(master,masterText,maxHeight)?:throw java.io.IOException("The station sends no picture")
            val body=liveFetch(chosen,sent,2L*1024*1024).toString(Charsets.UTF_8)
            val fragmented=parseLiveMediaPlaylist(chosen,body).initSegment!=null
            val picture=LivePicture(fragmented)
            picture.source=LiveHlsByteSource(chosen,{uri,max->liveFetch(uri,sent,max)},renew={
                val (again,headers)=liveManifest(videoId)
                val base=java.net.URI(again)
                pickLiveVideoPlaylist(base,liveFetch(base,headers,2L*1024*1024).toString(Charsets.UTF_8),maxHeight)?:chosen
            },initialText=body,raw=true,onSegment=picture::add)
            picture
        }?:openLivePicture(videoId,maxHeight)
    }
    private val liveManifests=LiveManifestMemory()
    /**
     * Owner, 27 December 2026 ("radio isn't working"): signed out, the library asks no client for a live station (each is
     * marked unfit for live or needs a token), although YouTube gives VISIONOS, which plays the songs, the station's
     * playlist too. So Riff asks for it itself. A refused visitor is replaced once, as for songs.
     */
    private suspend fun liveFromPlayer(videoId:String):Pair<String,Map<String,String>> {
        val asked=YouTubeClient.VISIONOS
        suspend fun ask(newVisitor:Boolean):LiveAnswer {
            livePlayer?.let{return liveAnswer(it(videoId,newVisitor))}
            if(newVisitor||tube.visitorData==null)runCatchingUnlessCancelled{tube.fetchFreshVisitorData()}?.let{tube.visitorData=it}
            val reply=tube.player(asked,videoId)
            if(reply.status.value>=400)throw ProviderHttpException(reply.status.value,"Live station")
            val bytes=reply.bodyAsChannel().toInputStream().use{it.readNBytes(5_000_001)}
            require(bytes.size<=5_000_000)
            return liveAnswer(bytes.toString(Charsets.UTF_8))
        }
        var answer=ask(false)
        if(answer.manifest==null&&answer.status=="LOGIN_REQUIRED")answer=ask(true)
        val manifest=answer.manifest
        System.err.println("RIFF_LIVE_LOOKUP client=${asked.clientName} direct=true hls=${manifest!=null} status=${answer.status}")
        return (manifest?:throw StationUnavailable(if(answer.status=="LOGIN_REQUIRED")YOUTUBE_REFUSED else STATION_ENDED)) to mapOf("User-Agent" to asked.userAgent)
    }
    private suspend fun <T> runCatchingUnlessCancelled(block:suspend ()->T):T?=try{block()}catch(c:CancellationException){throw c}catch(_:Exception){null}
    private suspend fun liveManifest(videoId:String):Pair<String,Map<String,String>> = try{withTimeout(60_000){coroutineScope{
        // RA1: the player's config is fetched while the station is looked up, not after it (about a second sooner).
        // Signed out the playlist has no challenge to solve, so it is fetched only if one turns up.
        val signedOut=musicSession==null
        val configAhead=async(Dispatchers.IO,if(signedOut)CoroutineStart.LAZY else CoroutineStart.DEFAULT){runCatching{configParser.fetchConfig(videoId,false)}}
        val hints=com.metrolist.innertubex.extraction.ContentHints(wantVideo=true,isLive=true)
            .withStreamCapabilities(allowHls=true,allowSabr=false,allowBoundedRange=false)
        suspend fun fromLibrary():Pair<String,Map<String,String>> {
        prepareCipher()
        val excluded=desktopSongExclusions(signedOut,false)
        val stream=(if(extractOverride!=null)extractOverride.invoke(videoId,AudioQuality.LOW)
            else extractor.extract(videoId,hints=hints,excludedClients=excluded,audioQuality=AudioQuality.LOW))
            ?:throw StationUnavailable(STATION_ENDED)
        val hls=stream.mimeType?.contains("mpegurl",true)==true||stream.audioUrl.contains(".m3u8")
        System.err.println("RIFF_LIVE_LOOKUP client=${stream.clientName} hls=$hls")
        if(!hls)throw StationUnavailable(STATION_ENDED)
        return stream.audioUrl to stream.headers
        }
        val (address,sent)=if(signedOut)liveFromPlayer(videoId) else try{fromLibrary()}catch(refused:StreamResolveException){
            if(musicAuthenticationRefusal(refused))throw refused
            liveFromPlayer(videoId)
        }
        prepareLiveManifest(address){challenge->
            prepareCipher()
            val challengeUrl="https://manifest.googlevideo.com/videoplayback?n=$challenge"
            fun n(url:String?)=url?.let{u->java.net.URI(u).rawQuery?.split('&')?.firstOrNull{it.startsWith("n=")}?.removePrefix("n=")}
            // The phone's tcl fix, part 2 (9cdbfe44): the page's player first, then the embedded page's.
            solveWithPlayers(listOf({configAhead.await().getOrThrow().playerUrl},{configParser.fetchEmbeddedConfig(videoId,false).playerUrl})){player->
                n(cipher.processFormats(player,listOf(com.metrolist.innertubex.models.response.PlayerResponse.StreamingData.Format(itag=0,url=challengeUrl,mimeType="application/x-mpegURL"))).firstOrNull()?.url)
                    ?.takeIf{it!=challenge}?:n(cipher.processNParameter(player,challengeUrl))?.takeIf{it!=challenge}
            }
        }.also{configAhead.cancel()} to sent
    }.also{liveManifests.put(videoId,it)}}}catch(_:TimeoutCancellationException){throw StreamLookupTimeoutException(60_000)}
    catch(c:CancellationException){throw c}catch(e:Exception){if(musicSession!=null&&musicAuthenticationRefusal(e))throw MusicSessionRefused();throw e}
    private fun streamIndex(directory:File)=DesktopCachedStreamIndex.at(File(directory,"stream-index-v1.tsv"))
    /**
     * Startup speed plan Phase 3 (25 November 2026): a song whose first verified block is on disk opens from disk, before
     * any network lookup (offline too, when the whole song is there). A part-cached song resolves its one address as it
     * opens (AUDIO-01), so the first missing block does not also wait for that lookup; a whole-cached song starts none.
     * The address must name the same representation; anything else drops the index entry and the song is looked up.
     */
    private fun openFromDisk(videoId:String,quality:AudioQuality,directory:File,scopeTag:String,metered:Boolean):CachedByteSource? {
        val index=streamIndex(directory)
        val entry=index.get(scopeTag,videoId,quality.name)?:return null
        val folder=File(directory,"verified-blocks/"+com.musicglass.data.SqliteLibraryRepository.digest(entry.representationKey))
        if(!File(folder,"0.block").isFile){index.remove(scopeTag,videoId,quality.name);return null}
        // AUDIO-04: one directory listing, not a stat of every block (a two-hour song has 8,192 of them).
        val whole=cachedStreamWhole(folder,entry.contentLength)
        val started=System.nanoTime()
        suspend fun renewedLease():MediaLease {
            val renewed=renewLookup(videoId,quality,false)
            check(renewed.sabrBootstrap==null){"Provider transport changed; reopen at content time"}
            val representation=representation(renewed,quality)
            if(representation!=entry.representationKey)index.remove(scopeTag,videoId,quality.name)
            return MediaLease(java.net.URI(renewed.audioUrl),renewed.headers,representation)
        }
        // AUDIO-01: a part-cached song resolves its one lease while it opens, so the first missing block does not also
        // wait for it. A whole-cached song starts nothing: it plays offline as before.
        val eager:CompletableFuture<MediaLease>?=if(whole||!lookupScope.isActive)null else CompletableFuture<MediaLease>()
        val eagerJob=eager?.let{future->
            lookupScope.launch(Dispatchers.IO){
                try{future.complete(renewedLease())}
                catch(cancel:CancellationException){future.cancel(false);throw cancel}
                catch(error:Exception){future.completeExceptionally(error)}
            }.also{job->job.invokeOnCompletion{cause->if(cause!=null&&!future.isDone)future.completeExceptionally(cause)}}
        }
        return try{
            HttpRangeByteSource(null,emptyMap(),directory,entry.durationMs,representationKey=entry.representationKey,cacheBudgetBytes={policy().checked().cacheSizeBytes},
                cacheKeepFreeBytes=CACHE_KEEP_FREE_BYTES,loadWholeSong=true,
                aheadLimitMs={desktopAheadLimitMs(policy().dataSaver,metered)},
                entryTag=CacheEntryTag(scopeTag,videoId,quality.name),
                refreshLease={runBlocking{renewedLease()}},
                eagerLease=eager,
                cancelEagerLease={eagerJob?.cancel();eager?.cancel(true)}).also{source->
                if(source.length()!=entry.contentLength){source.close();throw java.io.IOException("Cached representation size changed")}
                source.loudnessDb=entry.loudnessDb
                source.startupTiming=StartupTiming(if(whole)"cache_whole" else "cache_start",0,elapsedMs(started))
            }
        }catch(c:CancellationException){eagerJob?.cancel();eager?.cancel(true);throw c}catch(_:Exception){eagerJob?.cancel();eager?.cancel(true);index.remove(scopeTag,videoId,quality.name);null}
    }
    /**
     * AUDIO-04: whether every block of [contentLength] is on disk, in one directory enumeration (at most 8,192 names)
     * instead of one stat per block. The names are the folder's own `N.block` files; a stray or missing index leaves
     * its slot false.
     */
    internal fun cachedStreamWhole(folder:File,contentLength:Long):Boolean {
        if(contentLength<=0)return false
        val blocks=(contentLength-1)/262144+1
        if(blocks>MAX_STREAM_BLOCKS)return false
        val seen=BooleanArray(blocks.toInt())
        val names=folder.list()?:return false
        for(name in names){
            if(!name.endsWith(".block"))continue
            val index=name.substring(0,name.length-6).toIntOrNull()?:continue
            if(index in seen.indices)seen[index]=true
        }
        return seen.all{it}
    }
    internal fun representation(stream:ExtractedStream,quality:AudioQuality):String? {
        val uri=java.net.URI(stream.audioUrl)
        val parameters=uri.rawQuery.orEmpty().split('&').mapNotNull{val pair=it.split('=',limit=2);if(pair.size==2)pair[0] to java.net.URLDecoder.decode(pair[1],Charsets.UTF_8)else null}.groupBy({it.first},{it.second})
        val modified=parameters["lmt"]?.singleOrNull()?.takeIf{it.matches(Regex("[0-9]{1,24}"))}?:return null
        val length=stream.contentLengthBytes?.takeIf{it>0}?:return null
        return com.musicglass.data.SqliteLibraryRepository.digest("original-v1:${musicSession?.let{musicScopeFor(it.syncId)}?:"anonymous"}:direct:${quality.name}:${stream.videoId}:${stream.itag}:${stream.mimeType}:${stream.codecs}:${stream.bitrate}:$length:$modified")
    }
    suspend fun captureResolvedStream(stream: ExtractedStream, destination: File): Long = withinProviderDeadline(150_000) {
        destination.parentFile.mkdirs()
        var bytes = 0L
        destination.outputStream().use { output ->
            val bootstrap = stream.sabrBootstrap
            if (bootstrap != null) {
                com.metrolist.innertubex.sabr.SabrAudioStream(client, bootstrap).bytes().collect { chunk ->
                    bytes += chunk.size
                    check(bytes <= 64L * 1024 * 1024) { "Provider probe exceeds capture limit" }
                    output.write(chunk)
                }
            } else withContext(Dispatchers.IO) {
                val request = java.net.http.HttpRequest.newBuilder(java.net.URI(stream.audioUrl)).timeout(java.time.Duration.ofSeconds(120))
                stream.headers.forEach { (k,v) -> request.header(k,v) }
                val response = DesktopMediaHttp.client.send(request.GET().build(), java.net.http.HttpResponse.BodyHandlers.ofInputStream())
                check(response.statusCode() in 200..299) { "Provider media HTTP ${response.statusCode()}" }
                response.body().use { input -> val buffer=ByteArray(65536); while(true) { val n=input.read(buffer); if(n<0) break; bytes+=n; check(bytes<=64L*1024*1024); output.write(buffer,0,n) } }
            }
        }
        bytes
    }

    private suspend fun mutationReply(call:suspend()->io.ktor.client.statement.HttpResponse):MutationReply {
        check(musicSession!=null){"Connect a Music account first"}
        val response=try{musicRequest(call)}catch(e:com.metrolist.innertubex.InnerTubeHttpException){if(e.status.value==401)throw MusicSessionRefused();return MutationReply(e.status.value,"")}
        val bytes=response.bodyAsChannel().toInputStream().use{it.readNBytes(1_000_001)};require(bytes.size<=1_000_000){"Account response exceeds limit"}
        val body=bytes.toString(Charsets.UTF_8)
        val error=runCatching{Json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("status")?.jsonPrimitive?.contentOrNull}.getOrNull()
        if(response.status.value==401||error=="UNAUTHENTICATED")throw MusicSessionRefused()
        return MutationReply(response.status.value,body)
    }
    override suspend fun rating(id:String):Boolean? {require(id.matches(Regex("[A-Za-z0-9_-]{11}")));val reply=mutationReply{tube.next(YouTubeClient.WEB_REMIX,videoId=id)};check(reply.status in 200..299){"Song rating unavailable"};return parseAccountRating(json.parseToJsonElement(reply.body))}
    override suspend fun rate(id:String,liked:Boolean):MutationReply {require(id.matches(Regex("[A-Za-z0-9_-]{11}")));return mutationReply{if(liked)tube.likeVideo(YouTubeClient.WEB_REMIX,id)else tube.unlikeVideo(YouTubeClient.WEB_REMIX,id)}}
    override suspend fun append(playlist:String,id:String):MutationReply {checkedRemotePlaylist(playlist);require(id.matches(Regex("[A-Za-z0-9_-]{11}")));return mutationReply{tube.addToPlaylist(YouTubeClient.WEB_REMIX,playlist,id)}}
    override suspend fun create(title:String):MutationReply {require(title.isNotBlank()&&title.length<=150);return mutationReply{tube.createPlaylist(YouTubeClient.WEB_REMIX,title)}}
    /** Sent by Riff itself, because the library adds one song at a time and cannot name who may see a new playlist. */
    override suspend fun createFilled(title:String,ids:List<String>):MutationReply {
        require(title.isNotBlank()&&title.length<=150&&ids.size in 1..LINKED_AT_ONCE&&ids.all{it.matches(Regex("[A-Za-z0-9_-]{11}"))})
        return mutationReply{signedMusicPost("playlist/create"){put("title",title);put("privacyStatus","PRIVATE");putJsonArray("videoIds"){ids.forEach{add(it)}}}}
    }
    override suspend fun appendMany(playlist:String,ids:List<String>):MutationReply {
        checkedRemotePlaylist(playlist);require(ids.size in 1..LINKED_AT_ONCE&&ids.all{it.matches(Regex("[A-Za-z0-9_-]{11}"))})
        // Without the last word YouTube turns the whole request down for one song that is in the playlist already.
        return mutationReply{signedMusicPost("browse/edit_playlist"){put("playlistId",playlist.removePrefix("VL"));putJsonArray("actions"){ids.forEach{id->
            addJsonObject{put("action","ACTION_ADD_VIDEO");put("addedVideoId",id);put("dedupeOption","DEDUPE_OPTION_SKIP")}}}}}
    }
    /** A change on the account that the library has no request for, signed as YouTube Music's own site signs it. Never sent twice. */
    private suspend fun signedMusicPost(endpoint:String,fields:JsonObjectBuilder.()->Unit):io.ktor.client.statement.HttpResponse {
        require(endpoint in setOf("playlist/create","browse/edit_playlist"))
        val account=tube.sessionSnapshot();val key=account.sapisid;check(!account.cookie.isNullOrBlank()&&!key.isNullOrBlank()){"Connect a Music account first"}
        val music=YouTubeClient.WEB_REMIX;val site="https://music.youtube.com";val at=System.currentTimeMillis()/1000
        val hash=java.security.MessageDigest.getInstance("SHA-1").digest("$at $key $site".toByteArray()).joinToString(""){"%02x".format(it)}
        val body=buildJsonObject{put("context",json.encodeToJsonElement(music.toContext(account.locale,account.visitorData,account.dataSyncId)));fields()}
        return client.post("$site/youtubei/v1/$endpoint?prettyPrint=false") {
            header("User-Agent",music.userAgent);header("X-YouTube-Client-Name",music.clientId);header("X-YouTube-Client-Version",music.clientVersion)
            header("Origin",site);header("X-Origin",site);header("Referer","$site/");header("X-Goog-AuthUser",account.authUser)
            account.delegatedSessionId?.takeIf{it.isNotBlank()}?.let{header("X-Goog-PageId",it)}
            account.visitorData?.let{header("X-Goog-Visitor-Id",it)};header("Cookie",account.cookie);header("Authorization","SAPISIDHASH ${at}_$hash")
            setBody(io.ktor.http.content.TextContent(body.toString(),io.ktor.http.ContentType.Application.Json))
        }
    }
    override suspend fun dislike(id:String):MutationReply {require(id.matches(Regex("[A-Za-z0-9_-]{11}")));return mutationReply{tube.dislikeVideo(YouTubeClient.WEB_REMIX,id)}}
    override suspend fun feedback(tokens:List<String>):MutationReply {require(tokens.isNotEmpty());return mutationReply{tube.feedback(YouTubeClient.WEB_REMIX,tokens)}}
    override suspend fun nextForFeedback(id:String):MutationReply {require(id.matches(Regex("[A-Za-z0-9_-]{11}")));return mutationReply{tube.next(YouTubeClient.WEB_REMIX,videoId=id,playlistId="RDAMVM$id")}}
    override suspend fun renamePlaylist(playlist:String,title:String):MutationReply {checkedRemotePlaylist(playlist);require(title.isNotBlank()&&title.length<=150);return mutationReply{tube.renamePlaylist(YouTubeClient.WEB_REMIX,playlist,title)}}
    override suspend fun deletePlaylist(playlist:String):MutationReply {checkedRemotePlaylist(playlist);return mutationReply{tube.deletePlaylist(YouTubeClient.WEB_REMIX,playlist)}}
    override suspend fun movePlaylistSong(playlist:String,setVideoId:String,successorSetVideoId:String?):MutationReply {checkedRemotePlaylist(playlist);require(setVideoId.isNotBlank());return mutationReply{tube.movePlaylistSong(YouTubeClient.WEB_REMIX,playlist,setVideoId,successorSetVideoId.orEmpty())}}
    override suspend fun removePlaylistSong(playlist:String,setVideoId:String,videoId:String):MutationReply {checkedRemotePlaylist(playlist);require(setVideoId.matches(Regex("[A-Za-z0-9_-]{1,200}"))&&videoId.matches(Regex("[A-Za-z0-9_-]{11}")));return mutationReply{tube.removePlaylistSong(YouTubeClient.WEB_REMIX,playlist,setVideoId,videoId)}}
    @Volatile private var playerStamp:Pair<Long,Int>?=null
    /** The library finds no timestamp in the "player_es6" build YouTube hands out now; the script itself states it. */
    private suspend fun stampFromScript(playerUrl:String):Int? {
        val uri=java.net.URI(playerUrl)
        require(uri.scheme=="https"&&uri.userInfo==null&&uri.host in setOf("www.youtube.com","music.youtube.com")){"Unexpected player host"}
        val reply=client.get(playerUrl)
        if(reply.status.value !in 200..299)return null
        return playerStampIn(reply.bodyAsChannel().toInputStream().use{it.readNBytes(8_000_000)}.toString(Charsets.UTF_8))
    }
    override suspend fun reportPlay(id:String):MutationReply {
        require(id.matches(PLAYABLE_ID))
        // 28 December 2026: asked without the player's timestamp, YouTube answers "The page needs to be reloaded" and names
        // no address to tell a play to, so no play had ever counted. The timestamp changes about once a day.
        val now=System.currentTimeMillis()
        val stamp=playerStamp?.takeIf{now-it.first<PLAYER_STAMP_MS}?.second
            ?:runCatchingUnlessCancelled{configParser.fetchConfig(id,false).let{it.signatureTimestamp?:stampFromScript(it.playerUrl)}}?.also{playerStamp=now to it}
        val player=mutationReply{tube.player(YouTubeClient.WEB_REMIX,id,signatureTimestamp=stamp)}
        val url=playReportUrl(player.body)?:run{playerStamp=null;return MutationReply(404,playerSays(player.body))}
        return mutationReply{tube.registerPlayback(YouTubeClient.WEB_REMIX,url,playNonce())}
    }
    override suspend fun saveAlbum(playlistId:String,saved:Boolean):MutationReply {require(playlistId.matches(Regex("[A-Za-z0-9_-]{2,200}")));return mutationReply{if(saved)tube.likePlaylist(YouTubeClient.WEB_REMIX,playlistId)else tube.unlikePlaylist(YouTubeClient.WEB_REMIX,playlistId)}}
    override fun close(){lookupScope.cancel();try{tube.close()}finally{try{client.close()}finally{originalAudioTransport.close()}}}
}

/** Explicit read-only diagnostic; prints capabilities, never signed URLs or credentials. */
internal object DesktopProviderProbe {
    @JvmStatic fun main(args: Array<String>) = runBlocking {
        require(args.size == 2) { "Arguments: isolated state directory, video ID" }
        DesktopProvider(File(args[0])).use { provider ->
            val start = System.nanoTime()
            val stream = provider.resolve(args[1])
            println("RIFF_PROVIDER_RESOLVED codec=${stream.codecs} mime=${stream.mimeType} bytes=${stream.contentLengthBytes} sabr=${stream.sabrBootstrap != null} profile=${stream.profileId} elapsedMs=${(System.nanoTime()-start)/1_000_000}")
            val destination = File(args[0], "actual-provider-audio.webm")
            val count = provider.captureResolvedStream(stream, destination)
            println("RIFF_PROVIDER_CAPTURED bytes=$count")
        }
    }
}
/** Read-only diagnostic for the video picture: what was resolved, whether googlevideo serves it past the first range,
 * and whether Media Foundation decodes frames from it. Prints no address. */
internal object DesktopVideoProbe {
    @JvmStatic fun main(args: Array<String>) = runBlocking {
        require(args.size >= 2) { "Arguments: isolated state directory, video ID[, max height]" }
        val height = args.getOrNull(2)?.toIntOrNull() ?: 720
        DesktopProvider(File(args[0])).use { provider ->
            if (args.getOrNull(3) == "live") {
                // Owner, 9 December 2026: a live station's picture through the native live feed.
                val picture = args[1].split(',').firstNotNullOfOrNull { id ->
                    try { provider.openLivePicture(id, height) } catch (e: Throwable) {
                        println("RIFF_LIVE_PICTURE_FAILED ${e::class.simpleName}: ${e.message?.take(200)}"); null
                    }
                } ?: return@use
                println("RIFF_LIVE_PICTURE fragmented=${picture.fragmented}")
                val decoder = WindowsVideoDecoder()
                val frames = java.util.concurrent.atomic.AtomicInteger()
                val sizes = java.util.concurrent.atomic.AtomicReference("")
                val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>()
                val firstAt = java.util.concurrent.atomic.AtomicLong(0L); val began = System.nanoTime()
                val session = decoder.openLive(picture, 640, { if (frames.incrementAndGet() == 1) firstAt.set((System.nanoTime() - began) / 1_000_000); sizes.set("${it.width}x${it.height}") }, { failure.set(it) })
                println("RIFF_LIVE_SESSION opened=${session != null}")
                session?.play()
                val started = System.nanoTime()
                repeat(6) {
                    Thread.sleep(5_000)
                    println("RIFF_LIVE_FRAMES t=${(System.nanoTime() - started) / 1_000_000_000}s frames=${frames.get()} size=${sizes.get()} error=${failure.get()?.message}")
                }
                session?.pause(); Thread.sleep(3_000); val paused = frames.get()
                session?.play(); Thread.sleep(6_000)
                println("RIFF_LIVE_RESUMED frames=${frames.get() - paused} firstFrameMs=${firstAt.get()} error=${failure.get()?.message}")
                val closing = System.nanoTime()
                session?.close(); picture.close()
                println("RIFF_LIVE_CLOSED ms=${(System.nanoTime() - closing) / 1_000_000}")
                return@use
            }
            val stream = try { provider.resolveVideo(args[1], height, allowSabr = true) } catch (e: Throwable) {
                var c: Throwable? = e; while (c != null) { println("RIFF_VIDEO_FAILED ${c::class.qualifiedName}: ${c.message?.take(300)}"); c = c.cause }
                return@use
            }
            println("RIFF_VIDEO_RESOLVED client=${stream.clientName} vitag=${stream.videoItag} vmime=${stream.videoMimeType} h=${stream.videoHeight} sabr=${stream.sabrVideoBootstrap != null}")
            val decoder = WindowsVideoDecoder()
            val mp4 = segmentedPicture(stream)
            if (mp4 != null) {
                // FP3: an MP4 picture, segment by segment, from 24 minutes in; then a jump an hour on.
                val base = java.util.concurrent.atomic.AtomicLong(24 * 60_000L)
                val began = System.nanoTime()
                val clock = { base.get() + (System.nanoTime() - began) / 1_000_000 }
                val frames = java.util.concurrent.atomic.AtomicInteger()
                val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>()
                val session = decoder.openSegmented({ SabrSegmentFeed({ from -> provider.sabrVideoChunks(mp4, from, clock) }, clock()) }, 640, clock,
                    { frames.incrementAndGet() }, {}, { failure.set(it) })
                println("RIFF_VIDEO_SEGMENTED opened=${session != null}")
                session?.play()
                Thread.sleep(15_000)
                println("RIFF_VIDEO_PLAY frames=${frames.get()} clockMs=${clock()} error=${failure.get()?.message}")
                val before = frames.get()
                base.addAndGet(60 * 60_000L)
                Thread.sleep(15_000)
                println("RIFF_VIDEO_AFTER_JUMP frames=${frames.get() - before} clockMs=${clock()} error=${failure.get()?.message}")
                session?.close()
                return@use
            }
            val source = openVideoPictureSource(provider, stream, File(args[0], "pictures")) ?: run { println("RIFF_VIDEO_NO_SOURCE"); return@use }
            println("RIFF_VIDEO_DECODER available=${decoder.available} loopback=${source.url.startsWith("http://127.0.0.1")}")
            val frames = java.util.concurrent.atomic.AtomicInteger()
            val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>()
            val base = java.util.concurrent.atomic.AtomicLong(0L)
            val started = System.nanoTime()
            val clock = { base.get() + (System.nanoTime() - started) / 1_000_000 }
            val session = decoder.openSynced(source.url, 640, clock, { frames.incrementAndGet() }, {}, { failure.set(it) })
            session?.play()
            Thread.sleep(8_000)
            println("RIFF_VIDEO_PLAY frames=${frames.get()} clockMs=${clock()} error=${failure.get()?.message}")
            val before = frames.get(); base.set(60_000L)
            Thread.sleep(12_000)
            println("RIFF_VIDEO_AFTER_JUMP frames=${frames.get() - before} clockMs=${clock()} error=${failure.get()?.message}")
            session?.close(); source.close()
        }
    }
}
/** The phone's rules (owner, 9 and 19 November 2026): the audio cache has no size cap but leaves 2 GB free on the drive. */
internal const val CACHE_KEEP_FREE_BYTES = 2L * 1024 * 1024 * 1024
/** Data saver loads at most this far ahead of the play position, as the phone does. */
internal const val DATA_SAVER_AHEAD_MS = 60_000L

internal const val STREAM_LOOKUP_DEADLINE_MS=90_000L
/** Startup plan Phase 5: how long a looked-up address with no expiry in it is used again. */
internal const val LOOKUP_UNDATED_REUSE_MS=5*60_000L
/**
 * Parity with Android's ProviderStreamResolver (Q18-103, audited 22 November 2026): a lookup past its deadline is a
 * network failure. withTimeout ends in a CancellationException, which every caller takes for its own release and
 * passes on silently, so a lookup that hung offline left the song loading for good.
 */
internal class StreamLookupTimeoutException(ms:Long):java.io.IOException("Stream lookup took longer than $ms ms")

/** YouTube Music's Songs and Videos search filters (the `params` its own chips send). */
private const val SONGS_FILTER = "EgWKAQIIAWoMEA4QChADEAQQCRAF"
private const val VIDEOS_FILTER = "EgWKAQIQAWoMEA4QChADEAQQCRAF"

/** How long looking ahead rests after a refusal (28 December 2026). */
internal const val REFUSED_REST_MS=10*60_000L
