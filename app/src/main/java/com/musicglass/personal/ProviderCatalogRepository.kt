package com.musicglass.personal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.http.content.TextContent
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.request.post
import io.ktor.http.contentType
import io.ktor.http.ContentType
import io.ktor.client.request.get
import io.ktor.client.request.header
import androidx.compose.runtime.mutableStateMapOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.*
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** YouTube's own mark for "search for these words as they are". */
private const val EXACT_WORDS = "QgIIAQ=="

/**
 * Everything that is only read from the provider and is the same for whoever asks: search, collections, the
 * home, podcast and radio feeds, recommendations and lyrics. Pages are kept in memory per session generation
 * and dropped when the session changes. Nothing here changes anything at the provider.
 */
internal class ProviderCatalogRepository(private val session: ProviderSessionManager) {
    private val dependencies get() = session.dependencies
    private val appContext get() = session.appContext
    private val runtimeScope get() = session.scope
    private val innerTube get() = session.innerTube
    private val http get() = session.http
    private val json get() = session.json
    private val signedIn get() = session.signedIn
    private val authRevision get() = session.authRevision
    private suspend fun <T> providerResult(block: suspend () -> T): Result<T> = session.providerResult(block)
    private var accountProfile: ProviderProfile?
        get() = session.accountProfile
        set(value) { session.accountProfile = value }
    internal val feedCache=PageMemoryCache(runtimeScope,scheduled=dependencies.startProviderBackgroundWork,clock={java.time.Instant.ofEpochMilli(dependencies.clocks.wallTimeMillis()).atZone(java.time.ZoneId.systemDefault())},retain={key->val page=key.substringAfter(':');page.startsWith("home:") || page.startsWith("podcasts:") || page=="radio" || page.startsWith("radio:")})
    internal val collectionCache=PageMemoryCache(runtimeScope,scheduled=false,clock={java.time.Instant.ofEpochMilli(dependencies.clocks.wallTimeMillis()).atZone(java.time.ZoneId.systemDefault())})
    var homeMoods by mutableStateOf<List<HomeMood>>(emptyList())
        private set
    fun feedKey(key:String)="$authRevision:$key"
    fun cachedFeed(key:String):List<ProviderHomeSection>?=feedCache.peek(feedKey(key))
    // Home always waits for a fresh feed (rc17 behaviour, kept by the owner on 2026-10-03), so no Home
    // snapshot is stored. Unreleased test builds of plan W3 wrote one here; remove it once.
    private val retiredSnapshots=if (dependencies.startProviderBackgroundWork) runtimeScope.launch {runCatching {java.io.File(appContext.noBackupFilesDir,"feed-snapshots").deleteRecursively()}} else null
    fun cachedCollection(id:String):CatalogPage?=collectionCache.peek(feedKey(if(collectionNeedsAll(id)) collectionAllKey(id) else collectionPageKey(id)))
    fun checkFeedWindow()=feedCache.checkWindow()
    /** After an edit or a library change, both of a collection's entries are stale. */ fun dropCollection(id:String) {collectionCache.invalidate(feedKey(collectionPageKey(id)));collectionCache.invalidate(feedKey(collectionAllKey(id)))}
    fun discardPageMemory() {cachedHome=emptyList();podcastEndpoint=null;synchronized(cacheLock) {homeNext.clear()};feedCache.clear();collectionCache.clear();homeMoods=emptyList()}
    /** Memory pressure: pages and searches that are not on show are dropped; Home, Podcasts and Radio stay (no reload). */
    fun trimPageMemory():Int {val dropped=feedCache.trim()+collectionCache.trim();synchronized(cacheLock) {searchCache.clear()};return dropped}
    private data class HomeNextPage(val browseId: String, val token: String, val seen: Set<String>, val emptyStreak: Int = 0)
    private val homeNext = mutableMapOf<String, HomeNextPage>()
    private val searchCache = object : LinkedHashMap<String, Pair<Long, ProviderSearchPage>>(24, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, ProviderSearchPage>>?) =
            size > 24
    }
    private val cacheLock = Any()
    /** What is typed into Search waits behind what was typed before it, and what Riff asks by itself behind its own. What was tapped waits for neither. */
    private val typed = RequestLine(dependencies); private val byItself = RequestLine(dependencies)
    suspend fun inLine() = byItself.wait()
    private val atOnce = Semaphore(4)
    private val homeMore = Mutex()
    private var homeSought = 0 // How often Home was asked on for its Forgotten favourites since it was loaded.
    private val EXACT_WORDS = "QgIIAQ=="
    private val songsFilter = "EgWKAQIIAWoMEA4QChADEAQQCRAF"
    private var cachedHome: List<ProviderHomeSection> = emptyList()
    private var podcastEndpoint: Pair<String,String?>? = null
    init {
        session.onReset {
            cachedHome = emptyList();podcastEndpoint=null
            synchronized(cacheLock) { searchCache.clear(); homeNext.clear() }
            feedCache.clear();collectionCache.clear();homeMoods=emptyList()
        }
    }

    internal suspend fun requestCatalog(browseId: String, token: String? = null, params: String? = null, paced: Boolean = false): CatalogPage {
        val revision = authRevision
        if (paced) inLine()
        // Nothing tapped waits its turn any more, so this is what keeps Riff from asking for too much at once.
        val root = atOnce.withPermit {
            val response = innerTube.browse(YouTubeClient.WEB_REMIX,browseId = browseId,params = params,
                continuation = token,setLogin = signedIn)
            if (response.status.value >= 400) throw ProviderHttpException(response.status.value)
            check(revision == authRevision) { string(R.string.account_changed_while_loading) }
            json.parseToJsonElement(response.bodyAsText())
        }
        // HTTP 200 can carry an error. It is a failure, not a page with nothing on it.
        providerEnvelopeError(root)?.let { throw it }
        return catalogPage(root).let {if(browseId.startsWith("MPRE")) it.albumAudioTracks() else it}
    }
    // Retries a collection page on network errors, timeouts, 429 and 5xx; other HTTP errors and account changes fail at once.
    private suspend fun requestCollectionPage(id: String, token: String? = null, params: String? = null): CatalogPage {
        val revision = authRevision
        var attempt = 0
        while (true) {
            try {
                return withTimeout(15_000) { requestCatalog(id, token, params) }
            } catch (e: Exception) {
                val retryable = when (e) {
                    is TimeoutCancellationException, is java.io.IOException -> true
                    is CancellationException -> throw e
                    is ProviderHttpException -> e.status == 429 || e.status >= 500
                    // The library now retries a 5xx itself, and a 429 only when told how long to wait.
                    is com.metrolist.innertubex.InnerTubeHttpException -> e.status.value == 429
                    else -> false
                }
                if (!retryable || attempt >= 2 || revision != authRevision) {
                    if (e is TimeoutCancellationException) throw IllegalStateException(string(R.string.youtube_music_took_too_long_to_respond))
                    throw e
                }
                attempt++
                dependencies.wait(700L * attempt)
            }
        }
    }
    /** Feature 24: suggestions for the words typed so far; light enough not to wait behind the search pacing. */
    suspend fun searchSuggestions(query: String): Result<SearchSuggestions> = providerResult {
        val revision = authRevision
        val response = innerTube.getSearchSuggestions(YouTubeClient.WEB_REMIX, query.trim().take(100), signedIn)
        if (response.status.value >= 400) throw ProviderHttpException(response.status.value)
        check(revision == authRevision) { string(R.string.account_changed_while_searching) }
        parseSearchSuggestions(json.parseToJsonElement(response.bodyAsText()), query)
    }
    suspend fun discover(query: String)=discover(query,null,"All")
    suspend fun discover(query: String, filter: String)=discover(query,null,filter)
    /** [exact] keeps YouTube from correcting the words. [paced] is off for the second of two questions asked at once. */
    suspend fun discover(query: String, token: String?, filter: String, exact: Boolean = false, paced: Boolean = true): Result<CatalogPage> = providerResult {
        val revision = authRevision
        val params = when(filter) {
            "Songs" -> songsFilter
            "Videos" -> "EgWKAQIQAWoMEA4QChADEAQQCRAF"
            "Albums" -> "EgWKAQIYAWoMEA4QChADEAQQCRAF"
            "Artists" -> "EgWKAQIgAWoMEA4QChADEAQQCRAF"
            "Playlists" -> "Eg-KAQwIABAAGAAgACgBMABqChAEEAMQCRAFEAo%3D"
            "Podcasts" -> "EgWKAQJQAWoMEA4QChADEAQQCRAF"
            else -> if (exact) EXACT_WORDS else null
        }
        if (paced && token == null) typed.wait()
        val response = innerTube.search(YouTubeClient.WEB_REMIX,query = query.trim().take(100),params = params,
            continuation = token,setLogin = signedIn)
        if (response.status.value >= 400) throw ProviderHttpException(response.status.value)
        check(revision == authRevision) { string(R.string.account_changed_while_searching) }
        fun matches(card: ProviderHomeCard): Boolean = when(filter) {
            "Videos" -> card.videoId!=null && card.kind==CatalogKind.Song
            "Albums" -> card.kind == CatalogKind.Album
            "Artists" -> card.kind == CatalogKind.Artist
            "Playlists" -> card.kind == CatalogKind.Playlist
            "Podcasts" -> card.kind in setOf(CatalogKind.Podcast,CatalogKind.Episode)
            "Songs" -> card.kind == CatalogKind.Song && card.videoId != null
            else -> true
        }
        val searchRoot = json.parseToJsonElement(response.bodyAsText())
        providerEnvelopeError(searchRoot)?.let { throw it }
        var page = catalogPage(searchRoot)
        if(token==null && params!=null && filter!="All" && page.cards.none(::matches)) {
            if (paced) typed.wait()
            val mixed=innerTube.search(YouTubeClient.WEB_REMIX,query=query.trim().take(100),setLogin=signedIn)
            if(mixed.status.value<400) {
                val root=json.parseToJsonElement(mixed.bodyAsText())
                val dynamic=catalogSearchFilter(root,filter)
                val mixedPage=catalogPage(root)
                if(dynamic!=null && dynamic!=params) {
                    if (paced) typed.wait()
                    val filtered=innerTube.search(YouTubeClient.WEB_REMIX,query=query.trim().take(100),params=dynamic,setLogin=signedIn)
                    if(filtered.status.value<400) page=catalogPage(json.parseToJsonElement(filtered.bodyAsText()))
                }
                if(page.cards.none(::matches)) page=mixedPage.copy(next=null)
            }
        }
        check(revision == authRevision) { string(R.string.account_changed_while_searching) }
        page.copy(cards=page.cards.filter(::matches))
    }

    /** Signed out on purpose: Encore finding a photo by itself must not reach the account's search history. */
    suspend fun artistPhotoByName(name: String): Result<String?> = providerResult { inLine()
        catalogPage(json.parseToJsonElement(innerTube.search(YouTubeClient.WEB_REMIX,query=name.trim().take(100),params="EgWKAQIgAWoMEA4QChADEAQQCRAF",setLogin=false).bodyAsText()))
            .cards.firstOrNull {it.kind==CatalogKind.Artist && lyricsNormalize(it.title)==lyricsNormalize(name)}?.artworkUrl }
    suspend fun browseCatalog(id: String)=browseCatalog(id,null)
    suspend fun browseCatalog(id: String, token: String?): Result<CatalogPage> = providerResult {
        require(id.matches(Regex("[A-Za-z0-9_-]{2,200}"))) { string(R.string.collection_is_unavailable) }
        if(token!=null) requestCatalog(id,token) else collectionCache.get(feedKey(collectionPageKey(id))) {requestCatalog(id)}
    }
    /** Feature 8: one page of an artist shelf's "See all" grid; [token] is the next page's continuation. */
    suspend fun artistShelfPage(more: ProviderMoreEndpoint, token: String?): Result<CatalogPage> = providerResult {
        require(more.browseId.matches(Regex("[A-Za-z0-9_-]{2,200}"))) { string(R.string.collection_is_unavailable) }
        // A continuation carries everything YouTube needs; the shelf's params only shape the first page.
        collectionCache.get(feedKey("shelf:${more.browseId}:${token ?: more.params.orEmpty()}")) { requestCatalog(more.browseId, token, more.params.takeIf { token == null }) }
    }
    suspend fun completeCollection(id:String):Result<CatalogPage> = providerResult {
        collectionCache.get(feedKey(collectionAllKey(id))) {completeCollectionFresh(id).getOrThrow()}
    }
    // Pages loaded so far for collections still fetching their continuations, so screens can render before the last page.
    private val partialCollections=mutableStateMapOf<String,CatalogPage>()
    fun partialCollection(id:String):CatalogPage?=partialCollections[feedKey(collectionAllKey(id))]
    internal suspend fun completeCollectionFresh(id:String, sort:CollectionSortEndpoint?=null):Result<CatalogPage> = providerResult {
        val revision=authRevision;val key=feedKey(collectionAllKey(id))
        val publishPartial=sort==null
        fun styled(page:CatalogPage)=if(id=="VLLM") page.copy(artworkUrl=likedArtwork()) else page
        try {
            // Collection pages arrive one after another, so they skip the search pacer rather than queueing 800 ms apart.
            val first=requestCollectionPage(sort?.browseId?:id,sort?.continuation,sort?.params)
            var page=first.copy(next=first.collectionNext)
            val seen=mutableSetOf<String>();var truncation:CollectionTruncation?=null;var pages=1;var barren=0
            while(page.next!=null) {
                // A list that is not the whole collection says so; it is never passed off as complete.
                if(page.albumTracks.size>=COLLECTION_TRACK_LIMIT) {truncation=CollectionTruncation.Limit;break}
                // A token seen before, pages that add nothing, or more pages than any collection needs: the provider is going round.
                if(!seen.add(page.next!!) || barren>=2 || pages>=COLLECTION_PAGE_LIMIT) {truncation=CollectionTruncation.RepeatedPage;break}
                if(publishPartial && revision==authRevision) partialCollections[key]=styled(page.copy(next=null))
                val more=requestCollectionPage(id,page.next);pages++
                val known=page.albumTracks.mapTo(HashSet()) {it.setVideoId?:it.key()}
                barren=if(more.albumTracks.any {(it.setVideoId?:it.key()) !in known}) 0 else barren+1
                page=page.copy(cards=page.cards+more.cards,albumTracks=page.albumTracks+more.albumTracks,next=more.collectionNext)
            }
            if(page.albumTracks.size>COLLECTION_TRACK_LIMIT) truncation=CollectionTruncation.Limit
            check(revision==authRevision) {string(R.string.account_changed_while_loading_this_collectio)}
            styled(page.copy(cards=page.cards.take(COLLECTION_TRACK_LIMIT),albumTracks=page.albumTracks.take(COLLECTION_TRACK_LIMIT),next=null,truncation=truncation))
        } finally {if(publishPartial) partialCollections.remove(key)}
    }
    private fun likedArtwork()="android.resource://${appContext.packageName}/${R.drawable.liked_music_art}"
    internal fun libraryArtwork(page:CatalogPage)=page.copy(cards=page.cards.map {if(it.browseId=="VLLM") it.copy(artworkUrl=likedArtwork()) else it})
    suspend fun podcastSections(genre:String="For you"):Result<List<ProviderHomeSection>> = providerResult {
        feedCache.get(feedKey("podcasts:$genre")) {
            if(genre=="For you") podcastSectionsFresh().getOrThrow() else discover("$genre podcasts",null,"Podcasts",paced=false).getOrThrow().let {listOf(ProviderHomeSection(genre,it.cards))}
        }
    }
    private suspend fun podcastSectionsFresh(): Result<List<ProviderHomeSection>> = providerResult {
        homeSections().getOrThrow()
        val existing=cachedHome.filter(::podcastShelf)
        val endpoint=podcastEndpoint
        val page=if(endpoint!=null) try {requestCatalog(endpoint.first,params=endpoint.second)}
            catch(e:CancellationException) {throw e} catch(_:Exception) {null} else null
        // Only when there is no page of podcasts is it worth waiting for what Home may hold further down.
        val shelves=(page?.shelves.orEmpty()+existing).ifEmpty {homeWithForgotten();cachedHome.filter(::podcastShelf)}.distinctBy(ProviderHomeSection::title)
        if(shelves.isNotEmpty()) shelves else {
            val shows=discover("podcasts",null,"Podcasts",paced=false).getOrThrow().cards
            if(shows.isEmpty()) emptyList() else listOf(ProviderHomeSection(string(R.string.discover_shows),shows))
        }
    }
    suspend fun artistFor(track: ProviderTrack): Result<String?> = providerResult {
        if (ownServer(track.videoId)) null else track.artistId ?: run {
            val response = innerTube.next(YouTubeClient.WEB_REMIX,videoId = track.videoId)
            check(response.status.value < 400) { string(R.string.artist_is_unavailable) }
            val root = json.parseToJsonElement(response.bodyAsText())
            val panel = parseQueueTracks(root).firstOrNull { it.videoId == track.videoId }
            panel?.artistId ?: discover(playerArtistLabel(track.artist),null,"Artists",paced = false).getOrThrow().cards
                .firstOrNull { lyricsNormalize(it.title) == lyricsNormalize(playerArtistLabel(track.artist)) }?.browseId
        }
    }
    suspend fun albumFor(videoId: String, known: String?): Result<String?> = providerResult {
        if (ownServer(videoId)) null else known ?: run {
            val response=innerTube.next(YouTubeClient.WEB_REMIX,videoId=videoId)
            check(response.status.value<400) {string(R.string.album_is_unavailable)}
            parseQueueTracks(json.parseToJsonElement(response.bodyAsText())).firstOrNull {it.videoId==videoId}?.albumId
        }
    }
    suspend fun recommendations(videoId: String, token: String? = null, playlistId: String = "RDAMVM$videoId", params: String = "wAEB"): Result<Pair<List<ProviderTrack>,String?>> =
        upNext(videoId,token,playlistId,params).map {it.tracks to it.next}
    /** A page of a [mix] is given as it is: nothing else is put in its place when it is empty. */
    suspend fun upNext(videoId: String, token: String? = null, playlistId: String = "RDAMVM$videoId", params: String? = "wAEB", mix: Boolean = false): Result<UpNext> = providerResult {
        check(!ownServer(videoId)) {string(R.string.up_next_is_unavailable)}
        val revision=authRevision
        val response=innerTube.next(YouTubeClient.WEB_REMIX,videoId=videoId.ifBlank {null},playlistId=playlistId,params=params,continuation=token)
        check(response.status.value<400) {string(R.string.up_next_is_unavailable)}
        val root=json.parseToJsonElement(response.bodyAsText())
        var tracks=parseQueueTracks(root)
        var next=catalogContinuation(root)
        if(!mix && tracks.none {it.videoId!=videoId} && next!=null && next!=token) {
            val more=innerTube.next(YouTubeClient.WEB_REMIX,videoId=videoId.ifBlank {null},playlistId=playlistId,params=params,continuation=next)
            if(more.status.value<400) {
                val data=json.parseToJsonElement(more.bodyAsText());tracks=(tracks+parseQueueTracks(data)).distinctBy(ProviderTrack::videoId);next=catalogContinuation(data)
            }
        }
        if(!mix && tracks.none {it.videoId!=videoId}) {
            val related=relatedBrowseId(root)?.let {id->try {requestCatalog(id)}
                catch(e:CancellationException){throw e} catch(_:Exception){null}}
            tracks=(tracks+related?.cards.orEmpty().mapNotNull {it.track()}).distinctBy(ProviderTrack::videoId)
        }
        if(!mix && tracks.none {it.videoId!=videoId}) {
            // Some sessions expose a single-item radio; artist catalogue rows still come from YouTube Music.
            val artist=tracks.firstOrNull {it.videoId==videoId}?.artist
            if(!artist.isNullOrBlank()) tracks=(tracks+searchPage(playerArtistLabel(artist)).getOrThrow().tracks).distinctBy(ProviderTrack::videoId)
        }
        check(revision==authRevision) {string(R.string.account_changed_while_loading_up_next)}
        // The token just used is never handed back as the next one: the caller would ask for the same page for ever.
        UpNext(tracks,next?.takeUnless {it==token},if(token==null && !mix && Edition.queueMixes) queueMixes(root) else emptyList())
    }
    /** What [channel] has on air now; empty when nothing, null when it could not be asked. */
    suspend fun radioChannel(channel:RadioChannel):List<ProviderHomeCard>? = withContext(dependencies.dispatchers.io) {
        try {withTimeoutOrNull(18_000) {
            // The page with the same list is eight times as large, which counts with some fifty channels.
            val list=if(channel.id.isEmpty()) null else http.post("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false") {
                contentType(ContentType.Application.Json);setBody(TextContent(channelStreamsBody(channel.id).toString(),ContentType.Application.Json))
            }.takeIf {it.status.value<400}?.let {json.parseToJsonElement(it.bodyAsText())}?.takeIf {catalogRenderer(it,"twoColumnBrowseResultsRenderer")!=null}
            (list ?: http.get("https://www.youtube.com/@${channel.handle}/streams") {
                header("User-Agent","Mozilla/5.0");header("Accept-Language","en-US,en;q=0.9")
            }.takeIf {it.status.value<400}?.let {youtubeInitialData(it.bodyAsText())})?.let {root->
                parseCatalogCards(root).filter {it.kind==CatalogKind.Live && it.videoId!=null}.map {it.copy(subtitle=channel.name)}}
        }} catch(e:CancellationException) {throw e} catch(_:Exception) {null}
    }

    suspend fun search(query: String): Result<List<ProviderTrack>> =
        searchPage(query).map(ProviderSearchPage::tracks)

    suspend fun lyricsFor(videoId: String, durationMs: Long): LyricsDocument? = withContext(dependencies.dispatchers.io) {
        if (!videoId.matches(PLAYABLE_ID)) return@withContext null
        val revision = authRevision
        val next = innerTube.next(YouTubeClient.WEB_REMIX, videoId = videoId)
        if (next.status.value >= 400) return@withContext null
        val root = json.parseToJsonElement(next.bodyAsText())
        fun lyricsId(node: JsonElement): String? = when (node) {
            is JsonObject -> (node["browseId"] as? JsonPrimitive)?.content?.takeIf { it.startsWith("MPLY") }
                ?: node.values.firstNotNullOfOrNull(::lyricsId)
            is JsonArray -> node.firstNotNullOfOrNull(::lyricsId)
            else -> null
        }
        val browseId = lyricsId(root) ?: return@withContext null
        // Native timed lyrics are public metadata. Keep this request free of web-only
        // nullable/account fields, which make the mobile endpoint reject the body.
        // The shared HTTP client has no default account headers; InnerTube adds them
        // only to its own signed requests. Song lookup and web fallback stay signed.
        val synced = try {
            val locale = innerTube.locale
            val response = http.post("https://music.youtube.com/youtubei/v1/browse") {
                contentType(ContentType.Application.Json)
                setBody(TextContent(youtubeTimedLyricsBody(browseId, locale.hl, locale.gl).toString(), ContentType.Application.Json))
            }
            if (response.status.value >= 400 || revision != authRevision) null
            else parseYoutubeLyrics(json.parseToJsonElement(response.bodyAsText()), durationMs)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        if (revision != authRevision) return@withContext null
        if (synced?.timed == true) return@withContext synced
        val web = try {
            val response = innerTube.browse(YouTubeClient.WEB_REMIX, browseId = browseId, setLogin = signedIn)
            if (response.status.value >= 400 || revision != authRevision) null
            else parseYoutubeLyrics(json.parseToJsonElement(response.bodyAsText()), durationMs)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        if (revision != authRevision) null else listOfNotNull(synced, web).maxByOrNull { it.quality }
    }

    fun homeHasMore(mood: String = ""): Boolean = synchronized(cacheLock) { homeNext[feedKey("home:$mood")] != null }
    fun invalidateHome(mood: String = "") { val key = feedKey("home:$mood"); synchronized(cacheLock) { homeNext.remove(key) }; feedCache.invalidate(key) }
    suspend fun homeSections()=homeSections("")
    suspend fun homeSections(mood:String):Result<List<ProviderHomeSection>> = providerResult {
        val key = feedKey("home:$mood")
        feedCache.get(key) {
            if(mood.isBlank()) homeSectionsFresh().getOrThrow() else {
                if(homeMoods.isEmpty()) homeSections().getOrThrow()
                val tag=homeMoods.firstOrNull {it.title==mood}?:error("This mood is no longer available")
                val page=requestCatalog(tag.browseId,params=tag.params)
                synchronized(cacheLock) { if (page.next != null) homeNext[key] = HomeNextPage(tag.browseId, page.next, setOf(page.next)) else homeNext.remove(key) }
                page.shelves.ifEmpty {listOf(ProviderHomeSection(mood,page.cards))}
            }
        }
    }
    /**
     * YouTube often sends Forgotten favourites pages later. Home shows its first page at once; this asks on behind it, at most three pages.
     */
    suspend fun homeWithForgotten(): Result<List<ProviderHomeSection>> = providerResult {
        var all = homeSections("").getOrThrow()
        while (all.none { it.title.contains("forgotten fav", true) } && homeSought < 3 && homeHasMore()) { homeSought++; all = loadMoreHomeSections().getOrThrow() }
        all
    }
    suspend fun loadMoreHomeSections(mood: String = ""): Result<List<ProviderHomeSection>> = homeMore.withLock { nextHomeSections(mood) }
    private suspend fun nextHomeSections(mood: String): Result<List<ProviderHomeSection>> = providerResult {
        val revision = authRevision; val key = feedKey("home:$mood")
        val next = synchronized(cacheLock) { homeNext[key] } ?: return@providerResult cachedFeed("home:$mood").orEmpty()
        val more = withContext(dependencies.dispatchers.io) { innerTube.browse(YouTubeClient.WEB_REMIX, browseId = next.browseId, continuation = next.token, setLogin = signedIn) }
        if (more.status.value >= 400) throw ProviderHttpException(more.status.value)
        check(revision == authRevision) { string(R.string.account_changed_while_loading_home) }
        val moreRoot = json.parseToJsonElement(more.bodyAsText()); providerEnvelopeError(moreRoot)?.let { throw it }
        val incoming = parseHomeSections(moreRoot).ifEmpty { catalogPage(moreRoot).shelves }
        val after = catalogContinuation(moreRoot)?.takeUnless { it in next.seen }
        val current = feedCache.peek<List<ProviderHomeSection>>(key).orEmpty()
        val added = incoming.filter { s -> current.none { it.title == s.title } }
        val merged = current + added; val emptyStreak = if (added.isEmpty()) next.emptyStreak + 1 else 0
        synchronized(cacheLock) {
            if (after != null && merged.size < MAX_HOME_SHELVES && emptyStreak < 3) homeNext[key] = HomeNextPage(next.browseId, after, next.seen + after, emptyStreak)
            else homeNext.remove(key)
        }
        feedCache.put(key, merged); if (mood.isBlank()) cachedHome = merged
        merged
    }
    private suspend fun homeSectionsFresh(): Result<List<ProviderHomeSection>> = withContext(dependencies.dispatchers.io) {
        try {
            val revision = authRevision
            val response = innerTube.browse(YouTubeClient.WEB_REMIX,
                browseId = "FEmusic_home", setLogin = signedIn)
            if (response.status.value >= 400) return@withContext Result.failure(
                IllegalStateException(string(R.string.youtube_music_home_is_unavailable_http_x, response.status.value)))
            val root = json.parseToJsonElement(response.bodyAsText())
            val sections = parseHomeSections(root)
            val continuation=catalogContinuation(root)
            if (revision == authRevision) {
                synchronized(cacheLock) {
                    val key = feedKey("home:")
                    if (continuation != null && sections.size < MAX_HOME_SHELVES)
                        homeNext[key] = HomeNextPage("FEmusic_home", continuation, setOf(continuation))
                    else homeNext.remove(key)
                    homeSought = 0
                }
                cachedHome = sections;podcastEndpoint=catalogBrowseFilter(root,"Podcasts");homeMoods=parseHomeMoods(root)
                runtimeScope.launch {suspendCatching {
                    val extra=innerTube.browse(YouTubeClient.WEB_REMIX,browseId="FEmusic_moods_and_genres",setLogin=signedIn)
                    if(extra.status.value<400 && revision==authRevision) homeMoods=(homeMoods+parseHomeMoods(json.parseToJsonElement(extra.bodyAsText()))).distinctBy {it.title}
                }}}
            val serverMessage = findRenderer(root, "messageRenderer")?.let { message ->
                providerText(message["text"]).ifBlank { providerText(message["message"]) }
            }
            if (sections.isEmpty()) return@withContext Result.failure(
                IllegalStateException(serverMessage?.takeIf(String::isNotBlank)
                    ?: string(R.string.youtube_music_returned_no_home_recommendatio)))
            if (authRevision != revision) return@withContext Result.failure(
                IllegalStateException(string(R.string.account_changed_while_loading_home)))
            Result.success(sections)
        } catch (error: CancellationException) {
            accountChangedFailure(string(R.string.account_changed_while_loading_home))
        } catch (error: Exception) {
            Result.failure(IllegalStateException(
                if (error is java.net.UnknownHostException)
                    string(R.string.cannot_reach_music_youtube_com_on_this)
                else string(R.string.could_not_load_youtube_music_home_x, error::class.simpleName)))
        }
    }

    suspend fun profile():Result<ProviderProfile?> = providerResult {
        feedCache.get(feedKey("profile")) {Unit to profileFresh().getOrThrow()}.second.also {accountProfile=it}
    }
    private suspend fun profileFresh(): Result<ProviderProfile?> = withContext(dependencies.dispatchers.io) {
        if (!signedIn) return@withContext Result.success(null)
        try {
            val revision = authRevision
            val response = innerTube.accountMenu(YouTubeClient.WEB_REMIX)
            var profile = if (response.status.value < 400)
                parseAccountProfile(json.parseToJsonElement(response.bodyAsText())) else null
            if (profile == null || profile.name.isBlank() || profile.artworkUrl == null) {
                try {
                    val accounts = innerTube.accountsList(YouTubeClient.WEB_REMIX)
                    if (accounts.status.value < 400) {
                        val selected = parseAccountProfile(json.parseToJsonElement(accounts.bodyAsText()))
                        if (selected != null) profile = ProviderProfile(
                            profile?.name?.takeIf(String::isNotBlank) ?: selected.name,
                            profile?.artworkUrl ?: selected.artworkUrl)
                    }
                } catch (error: CancellationException) { throw error }
                catch (_: Exception) { /* Keep a valid partial account profile. */ }
            }
            if (authRevision != revision || !signedIn) return@withContext Result.failure(
                IllegalStateException(string(R.string.account_changed_while_loading_profile)))
            diagnosticLogcat("RiffProfile", "loaded name=${!profile?.name.isNullOrBlank()} photo=${profile?.artworkUrl != null}")
            accountProfile = profile
            Result.success(profile)
        } catch (error: CancellationException) {
            accountChangedFailure(string(R.string.account_changed_while_loading_profile))
        } catch (error: Exception) {
            Result.failure(IllegalStateException(
                string(R.string.could_not_load_account_profile_x, error::class.simpleName)))
        }
    }

    /** Read-only account library browse. This does not mutate YouTube Music likes. */
    suspend fun likedSongsPage(nextToken: String? = null): Result<ProviderSearchPage> =
        likedSongsRoot(nextToken).map { root -> ProviderSearchPage(parseTracks(root, limit = 2000), findContinuation(root)) }

    /**
     * Q18-038: how many songs Liked music holds: the number its header states, or every page counted (paced like any
     * other library read). [onCount] hears the count so far. An account change on the way fails it.
     */
    suspend fun likedSongsCount(onCount: (Int) -> Unit = {}): Result<LibraryCount> = withContext(dependencies.dispatchers.io) {
        val revision = authRevision
        try {
            val root = likedSongsRoot(null).getOrThrow()
            collectionHeaderSongCount(root)?.let { onCount(it); return@withContext Result.success(LibraryCount(it, true)) }
            val count = countThroughPages(ProviderSearchPage(parseTracks(root, limit = 2000), findContinuation(root)),
                LIKED_SONGS_COUNT_LIMIT, { token -> likedSongsPage(token).getOrThrow() }) { so ->
                if (authRevision == revision) onCount(so)
            }
            if (authRevision != revision || !signedIn) return@withContext Result.failure(
                IllegalStateException(string(R.string.account_changed_while_loading_the_library)))
            Result.success(count)
        } catch (error: CancellationException) {
            accountChangedFailure(string(R.string.account_changed_while_loading_the_library))
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    private suspend fun likedSongsRoot(nextToken: String?): Result<JsonElement> =
        withContext(dependencies.dispatchers.io) {
            if (!signedIn) return@withContext Result.failure(
                IllegalStateException(string(R.string.sign_in_to_view_your_youtube_music)))
            val revision = authRevision
            try {
                val response = innerTube.browse(YouTubeClient.WEB_REMIX,
                    browseId = "VLLM", continuation = nextToken, setLogin = true)
                if (response.status.value >= 400) return@withContext Result.failure(
                    IllegalStateException(string(R.string.account_library_is_unavailable_http_x, response.status.value)))
                val root = json.parseToJsonElement(response.bodyAsText())
                if (authRevision != revision || !signedIn) return@withContext Result.failure(
                    IllegalStateException(string(R.string.account_changed_while_loading_the_library)))
                Result.success(root)
            } catch (error: CancellationException) {
                accountChangedFailure(string(R.string.account_changed_while_loading_the_library))
            } catch (error: Exception) {
                Result.failure(IllegalStateException(
                    string(R.string.could_not_read_the_account_library_x, error::class.simpleName)))
            }
        }

    suspend fun searchPage(query: String, nextToken: String? = null): Result<ProviderSearchPage> = withContext(dependencies.dispatchers.io) {
        try {
            val revision = authRevision
            val useLogin = signedIn
            val cleanQuery = query.trim().take(100)
            val key = cleanQuery.lowercase() + "\u0000" + nextToken.orEmpty()
            val cached = synchronized(cacheLock) { searchCache[key] }
            if (cached != null && authRevision == revision &&
                dependencies.clocks.monotonicMillis() - cached.first < 5 * 60_000L) {
                return@withContext Result.success(cached.second)
            }
            typed.wait()
            val response = innerTube.search(YouTubeClient.WEB_REMIX,
                query = cleanQuery,
                params = songsFilter,
                continuation = nextToken, setLogin = useLogin)
            if (response.status.value == 429) return@withContext Result.failure(
                IllegalStateException(string(R.string.youtube_music_search_is_temporarily_rate_lim)))
            if (response.status.value >= 400) return@withContext Result.failure(
                IllegalStateException(string(R.string.youtube_music_search_is_unavailable_http_x, response.status.value)))
            var root = json.parseToJsonElement(response.bodyAsText())
            var mixedShelves = 0
            var mixedRows = 0
            var mixedSongTracks = emptyList<ProviderTrack>()
            var liveChipFound = false
            var liveFilterTried = false
            if (nextToken == null && parseTracks(root).isEmpty()) {
                typed.wait()
                val mixed = innerTube.search(YouTubeClient.WEB_REMIX,
                    query = cleanQuery, setLogin = useLogin)
                if (mixed.status.value == 429) return@withContext Result.failure(
                    IllegalStateException(string(R.string.youtube_music_search_is_temporarily_rate_lim)))
                if (mixed.status.value < 400) {
                    val mixedRoot = json.parseToJsonElement(mixed.bodyAsText())
                    mixedShelves = countKey(mixedRoot, "musicShelfRenderer")
                    mixedRows = parseTracks(mixedRoot).size
                    mixedSongTracks = parseSongShelfTracks(mixedRoot)
                    val liveFilter = findSongsFilter(mixedRoot)
                    liveChipFound = !liveFilter.isNullOrBlank()
                    if (!liveFilter.isNullOrBlank() && liveFilter != songsFilter) {
                        liveFilterTried = true
                        typed.wait()
                        val refreshed = innerTube.search(YouTubeClient.WEB_REMIX,
                            query = cleanQuery, params = liveFilter, setLogin = useLogin)
                        if (refreshed.status.value == 429) return@withContext Result.failure(
                            IllegalStateException(string(R.string.youtube_music_search_is_temporarily_rate_lim)))
                        if (refreshed.status.value < 400)
                            root = json.parseToJsonElement(refreshed.bodyAsText())
                    }
                }
            }
            val filteredTracks = parseTracks(root)
            if (authRevision != revision) return@withContext Result.failure(
                IllegalStateException(string(R.string.account_changed_while_searching)))
            val useMixedSongs = nextToken == null && filteredTracks.isEmpty() &&
                mixedSongTracks.isNotEmpty()
            val tracks = if (useMixedSongs) mixedSongTracks else filteredTracks
            if (nextToken == null && tracks.isEmpty() && countKey(root, "musicShelfRenderer") == 0) {
                diagnosticLogcat("RiffSearch", "no_song_rows filtered_shelves=0 mixed_shelves=$mixedShelves mixed_rows=$mixedRows mixed_song_rows=${mixedSongTracks.size} songs_chip=$liveChipFound dynamic_retry=$liveFilterTried")
                Result.failure(IllegalStateException(string(R.string.song_catalog_unavailable_on_this_device)))
            } else {
                val page = ProviderSearchPage(tracks,
                    if (useMixedSongs) null else findContinuation(root))
                synchronized(cacheLock) {
                    if (authRevision == revision)
                        searchCache[key] = dependencies.clocks.monotonicMillis() to page
                }
                Result.success(page)
            }
        } catch (error: CancellationException) {
            accountChangedFailure(string(R.string.account_changed_while_searching))
        } catch (error: Exception) {
            Result.failure(IllegalStateException(string(R.string.youtube_music_search_is_unavailable_x, error::class.simpleName)))
        }
    }

    private data class VideoPair(val id:String?)
    suspend fun videoFor(track:ProviderTrack):Result<String?> = providerResult {
        feedCache.get(feedKey("video-pair:${track.videoId}")) {
            val response=innerTube.next(YouTubeClient.WEB_REMIX,videoId=track.videoId,playlistId="RDAMVM${track.videoId}")
            check(response.status.value<400) {string(R.string.could_not_check_the_youtube_music_video)}
            VideoPair(musicVideoPair(json.parseToJsonElement(response.bodyAsText()),track))
        }.id
    }


    private fun findSongsFilter(node: JsonElement): String? = when (node) {
        is JsonObject -> {
            val chip = node["chipCloudChipRenderer"] as? JsonObject
            val label = (chip?.get("text") as? JsonObject)?.get("runs") as? JsonArray
            val name = label?.joinToString("") { run ->
                ((run as? JsonObject)?.get("text"))?.textOrNull.orEmpty()
            }
            val endpoint = chip?.get("navigationEndpoint") as? JsonObject
            val search = endpoint?.get("searchEndpoint") as? JsonObject
            val params = search?.get("params")?.textOrNull
            if (name.equals("Songs", ignoreCase = true) && !params.isNullOrBlank()) params
            else node.values.firstNotNullOfOrNull(::findSongsFilter)
        }
        is JsonArray -> node.firstNotNullOfOrNull(::findSongsFilter)
        else -> null
    }

    private fun providerText(node: JsonElement?): String = when (node) {
        is JsonObject -> node["simpleText"]?.let { it.textOrNull }
            ?: (node["runs"] as? JsonArray)?.joinToString("") {
                (it as? JsonObject)?.get("text")?.textOrNull.orEmpty()
            }.orEmpty()
        else -> node?.let { it.textOrNull }.orEmpty()
    }

    private fun findRenderer(node: JsonElement, key: String): JsonObject? = when (node) {
        is JsonObject -> (node[key] as? JsonObject)
            ?: node.values.firstNotNullOfOrNull { findRenderer(it, key) }
        is JsonArray -> node.firstNotNullOfOrNull { findRenderer(it, key) }
        else -> null
    }

    private fun providerValue(node: JsonElement?, key: String): String? = when (node) {
        is JsonObject -> node[key]?.let {
            it.textOrNull
        } ?: node.values.firstNotNullOfOrNull { providerValue(it, key) }
        is JsonArray -> node.firstNotNullOfOrNull { providerValue(it, key) }
        else -> null
    }

    internal fun parseHomeCard(node: JsonElement): ProviderHomeCard? {
        return parseCatalogCards(node).firstOrNull()
    }

    private fun parseTracks(root: JsonElement, limit: Int = 30): List<ProviderTrack> {
        return parseCatalogCards(root).mapNotNull { it.track() }.distinctBy(ProviderTrack::videoId).take(limit)
    }

    private fun parseSongShelfTracks(node: JsonElement): List<ProviderTrack> = when (node) {
        is JsonObject -> {
            val shelf = node["musicShelfRenderer"] as? JsonObject
            val title = shelf?.get("title") as? JsonObject
            val runs = title?.get("runs") as? JsonArray
            val name = runs?.joinToString("") { run ->
                (run as? JsonObject)?.get("text")?.textOrNull.orEmpty()
            }
            if (name.equals("Songs", ignoreCase = true) && shelf != null) parseTracks(shelf)
            else node.values.flatMap(::parseSongShelfTracks).distinctBy(ProviderTrack::videoId)
        }
        is JsonArray -> node.flatMap(::parseSongShelfTracks).distinctBy(ProviderTrack::videoId)
        else -> emptyList()
    }

    private fun countKey(node: JsonElement, key: String): Int = when (node) {
        is JsonObject -> (if (key in node) 1 else 0) + node.values.sumOf { countKey(it, key) }
        is JsonArray -> node.sumOf { countKey(it, key) }
        else -> 0
    }

    private fun findContinuation(node: JsonElement): String? = when (node) {
        is JsonObject -> {
            val continuations = node["continuations"] as? JsonArray
            val shelfToken = continuations?.firstNotNullOfOrNull { entry ->
                val data = (entry as? JsonObject)?.get("nextContinuationData") as? JsonObject
                data?.get("continuation")?.textOrNull
            }
            if (!shelfToken.isNullOrBlank()) shelfToken else {
                val item = node["continuationItemRenderer"] as? JsonObject
                val endpoint = item?.get("continuationEndpoint") as? JsonObject
                val command = endpoint?.get("continuationCommand") as? JsonObject
                val token = command?.get("token")?.textOrNull
                if (!token.isNullOrBlank()) token else node.values.firstNotNullOfOrNull(::findContinuation)
            }
        }
        is JsonArray -> node.firstNotNullOfOrNull(::findContinuation)
        else -> null
    }
}
