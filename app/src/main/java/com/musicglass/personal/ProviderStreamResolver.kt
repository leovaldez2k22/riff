package com.musicglass.personal

import okhttp3.HttpUrl.Companion.toHttpUrl
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrolist.innertubex.InnerTubeLogEvent
import com.metrolist.innertubex.InnerTubeLogLevel
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.extraction.YtConfigParser
import io.ktor.client.request.get
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.*
import kotlinx.coroutines.withContext

internal class AppPlayerConfigRepository(context: Context, prefsName: String = "player_config") : PlayerConfigRepository {
    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    override val enabled = true
    override val sourceUrl =
        "https://raw.githubusercontent.com/MetrolistGroup/faraday/master/registry/player_configs.json"
    override val defaultSourceUrl = sourceUrl
    override var cachedJson: String
        get() = prefs.getString("json", "").orEmpty()
        set(value) { prefs.edit().putString("json", value).apply() }
    override var cachedAtMs: Long
        get() = prefs.getLong("at", 0L)
        set(value) { prefs.edit().putLong("at", value).apply() }
    override var cachedSourceUrl: String
        get() = prefs.getString("source", "").orEmpty()
        set(value) { prefs.edit().putString("source", value).apply() }
    override var cachedEtag: String
        get() = prefs.getString("etag", "").orEmpty()
        set(value) { prefs.edit().putString("etag", value).apply() }
}

/**
 * Where a song's audio comes from. Asks the pinned library for a stream, with challenges solved in the
 * separate solver process and never in this one, and keeps what it resolved in a small in-memory cache.
 * Signed addresses stay in that cache and in the player; they are never written to disk or logged.
 */
internal class ProviderStreamResolver(context: Context, private val session: ProviderSessionManager) : StreamResolver {
    private val dependencies get() = session.dependencies
    private val appContext get() = session.appContext
    private val runtimeScope get() = session.scope
    private val playbackEvents get() = session.playbackEvents
    private val innerTube get() = session.innerTube
    private val http get() = session.http
    private val authRevision get() = session.authRevision
    private val cacheLock = Any()
    private val dataSaverPrefs=appContext.getSharedPreferences(DATA_SAVER_PREFS,Context.MODE_PRIVATE)
    private val qualityPrefs=appContext.getSharedPreferences(STREAM_QUALITY_PREFS,Context.MODE_PRIVATE)
    /** Read at each lookup, so a change applies from the next song without interrupting this one. */
    private fun chosenQuality(download:Boolean):AudioQuality = streamingAudioQuality(dataSaverPrefs.getBoolean("enabled",false),download,
        // Feature 17: Wi-Fi and mobile data each have their own; a metered hotspot counts as mobile data.
        networkSongQuality(dataSaverPrefs, MeteredNetwork.metered(appContext)))
    /** Bytes kept at one quality are not offered when another is chosen. */
    fun streamQualityName():String = chosenQuality(false).name
    /** Q18-090: Premium is known for an account only once YouTube served it a Premium-only format. */
    private fun premiumConfirmed():Boolean = session.signedIn && session.accountScopeKey()?.let {qualityPrefs.getBoolean("premium:$it",false)}==true
    private var streamRevision=0L
    private val streamCache=linkedMapOf<String,ProviderStream>()
    /** One lookup in flight and how many callers wait on it (4.2): it is cancelled only when the last of them stops waiting. */
    private class Flight(val job:Deferred<Result<ProviderStream>>) { var users=0 }
    private val streamFlights=mutableMapOf<String,Flight>()
    /** Clients googlevideo refused past a stream's first range, and until when (wall time) songs avoid them. */
    private val refused=mutableMapOf<String,Long>()
    private val configStore = RemotePlayerConfigStore(http, AppPlayerConfigRepository(context))
    private val configParser:YtConfigParser = PlainPlayers(YtConfigParserImpl(http, innerTube, configStore))
    private val streamTokens = AndroidStreamTokenProvider(context.applicationContext, http, onEvent = { playbackEvents.append(it) })
    // The library needs one of its own ciphers to build the extractor. It is replaced by the :solver bridge
    // before any use; if that fails, online resolution is refused (requireSolver) and this one never runs.
    private val unusedInProcessCipher=YouTubeCipherService(http,configStore)
    private val remoteCipher=RemoteCipherClient(context.applicationContext,onEvent={playbackEvents.append(it)})
    internal var cipherIsolated by mutableStateOf(false)
        private set
    /** Fail closed: challenges are never solved in the process that plays audio. */
    private fun requireSolver():RemoteCipherClient =
        if(cipherIsolated) remoteCipher else throw SolverUnavailableException("Solver bridge is not installed")
    /** Q18-067: the player each watch config named last, signed out (false) and signed in (true). */
    private val configPlayers=java.util.concurrent.ConcurrentHashMap<Boolean,String>()
    private val extractor = InnerTubeExtractor(
        configParser = object : YtConfigParser by configParser {
            override suspend fun fetchConfig(videoId: String, useLoginCookies: Boolean) =
                try { configParser.fetchConfig(videoId, useLoginCookies) }
                catch (_: IllegalStateException) {
                    configParser.fetchEmbeddedConfig(videoId, useLoginCookies = false)
                }.also { config -> config.playerUrl.takeIf { it.isNotBlank() }?.let {
                    configPlayers[useLoginCookies] = it
                    // Q18-098: kept for the next start, so the other player can be fetched beside the first.
                    if (qualityPrefs.getString(playerKey(useLoginCookies), null) != it) qualityPrefs.edit().putString(playerKey(useLoginCookies), it).apply()
                } }
        },
        cipherService = unusedInProcessCipher,
        innerTube = innerTube,
        tokenProvider = streamTokens,
        logger = { event ->
            streamStageEvent(event)?.let(playbackEvents::append)
            StartupDiagnostics.extractorStep(event)
            if (BuildConfig.DEBUG) extractorDiagnosticLine(event)?.let {
                diagnosticLogcat("RiffExtractor", it, warning = event.level >= InnerTubeLogLevel.WARN)
            }
        },
    )
    // When the streams were last made ready (at start and by warmUp); completion-tracked so failures retry cleanly.
    private val warmupTracker = StreamWarmupTracker(dependencies.clocks::monotonicMillis)
    private val pictureWarmup = StreamWarmupTracker(dependencies.clocks::monotonicMillis)
    @Volatile private var fullyWarmAtMs: Long? = null
    private var bootstrapCacheSet = false
    init {
        cipherIsolated=runCatching {dependencies.installSolverBridge(extractor,remoteCipher)}
            .onFailure {playbackEvents.append("solver_bridge_unavailable ${it.javaClass.simpleName}")}.isSuccess
        if (cipherIsolated && dependencies.startProviderBackgroundWork) {
            warmupTracker.launchIfDue(runtimeScope, force = true) {
                val mode = streamWarmupMode(session.signedIn, remoteCipher.solveCount > 0L)
                if (mode == StreamWarmupMode.Full) dependencies.wait(2000)
                prewarm("start", mode)
            }
        }
        // 4.6.2 and 4.6.3, at once rather than after the prewarm's two seconds: a widget or notification tap can ask
        // for a song straight away. The metered state starts following the system, and the disk cache loads its index
        // here instead of under the first play. Gated like the prewarm, so JVM tests (no solver) never open the shared
        // disk cache in the background of another test.
        if (cipherIsolated && dependencies.startProviderBackgroundWork && !session.second) runtimeScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {MeteredNetwork.start(appContext)}
            val started=dependencies.clocks.monotonicMillis()
            runCatching {MusicDiskCache.get(appContext);MusicDiskCache.index(appContext)}
                .onSuccess {playbackEvents.append("disk_cache_ready ms=${dependencies.clocks.monotonicMillis()-started}")
                    // Cache reduction stage 0: what the cache holds, before any rule removes anything.
                    // Stage 3: play counts for the free-space floor's order, before anything can be evicted by it.
                    runCatching {loadCachePlays(appContext)}
                    runCatching {MusicDiskCache.census(appContext)}.onSuccess {playbackEvents.append(it)}
                    // Stage 2: the daily sweep, after the census so the census shows what it found.
                    runCatching {sweepCache(appContext) {playbackEvents.append(it)}}
                    runCatching {Edition.cacheReady(appContext)}}
                .onFailure {playbackEvents.append("disk_cache_warm_failed type=${it.javaClass.simpleName}")}
        }
        session.onReset {
            warmupTracker.reset(); pictureWarmup.reset(); fullyWarmAtMs = null
            synchronized(cacheLock) {streamCache.clear();streamFlights.values.forEach {it.job.cancel()};streamFlights.clear()}
            runtimeScope.launch {streamTokens.forgetAccounts()}
        }
    }

    /**
     * Gets the next song ready to start quickly when the app comes back to the screen. Signed-in sessions that have not
     * needed :solver stay lightweight (visitor + API DNS only, zero solver/WebView contention); signed-out sessions and
     * sessions that fell back to :solver warm the full extractor and token path. At most once in [STREAM_REWARM_INTERVAL_MS].
     */
    fun warmUp() {
        if (!cipherIsolated || !dependencies.startProviderBackgroundWork) return
        warmupTracker.launchIfDue(runtimeScope) {
            prewarm("foreground", streamWarmupMode(session.signedIn, remoteCipher.solveCount > 0L))
        }
    }

    /**
     * Watch: a picture's stream always needs a token and the solver, signed in or not, and signed in the usual warm-up
     * leaves both out. Without them the first video waited for all of it, or was given up before they were ready.
     */
    fun warmUpPictures() {
        if (!cipherIsolated || !dependencies.startProviderBackgroundWork) return
        pictureWarmup.launchIfDue(runtimeScope) {
            warmupTracker.idle()
            if (!streamRewarmDue(fullyWarmAtMs, dependencies.clocks.monotonicMillis())) true else prewarm("watch", StreamWarmupMode.Full)
        }
    }

    private fun playerKey(signedIn:Boolean)=if(signedIn) "player:signed_in" else "player:signed_out"
    private suspend fun preloadSecondPlayer(player:String,early:Boolean) {
        val second=dependencies.clocks.monotonicMillis()
        requireSolver().preloadPlayerCode(player)
        playbackEvents.append("stream_prewarm_player ms=${dependencies.clocks.monotonicMillis()-second} phase=${if(early) "early" else "late"}")
    }

    private suspend fun prewarm(reason: String, mode: StreamWarmupMode): Boolean =
        StartupDiagnostics.await(StartupDiagnostics.Stage.Warmup, StartupDiagnostics.Kind.Provider) {
            if (mode == StreamWarmupMode.Full) QuietStart.over()
            val started = dependencies.clocks.monotonicMillis()
            val phase = if (mode == StreamWarmupMode.Lightweight) "light" else "full"
            suspendCatching {
                if (mode == StreamWarmupMode.Lightweight) {
                    coroutineScope {
                        val dns = async { warmProviderApiHosts() }
                        settleVisitor(innerTube.sessionSnapshot().visitorData) { innerTube.fetchFreshVisitorData(innerTube.sessionSnapshot()) }
                        dns.await()
                    }
                } else {
                    // The public player address and versions survive a restart; nothing here belongs to a session or account.
                    if (!bootstrapCacheSet) {
                        bootstrapCacheSet = true
                        extractor.setPlayerBootstrapCache({ qualityPrefs.getString("player_bootstrap", null)?.takeIf { "\"signatureTimestamp\"" in it } }, { qualityPrefs.edit().putString("player_bootstrap", it).apply() })
                    }
                    val premiumHigh = premiumConfirmed() && chosenQuality(false) == AudioQuality.HIGH
                    // Q18-098: the players YouTube named last time; when they differ, the second is fetched beside the first
                    // instead of after it, so a song tapped during the start-up prewarm does not wait for both in turn.
                    val early = secondPlayerToPreload(session.signedIn, premiumHigh, qualityPrefs.getString(playerKey(false), null), qualityPrefs.getString(playerKey(true), null))
                    coroutineScope {
                        val dns = async { warmProviderApiHosts() }
                        val beside = early?.let { player -> async { suspendCatching { preloadSecondPlayer(player, early = true) } } }
                        settleVisitor(innerTube.sessionSnapshot().visitorData) { innerTube.fetchFreshVisitorData(innerTube.sessionSnapshot()) }
                        extractor.prewarm()
                        beside?.await()
                        dns.await()
                    }
                    laterPlayerToPreload(early, secondPlayerToPreload(session.signedIn, premiumHigh, configPlayers[false], configPlayers[true]))
                        ?.let { preloadSecondPlayer(it, early = false) }
                }
            }.fold(
                onSuccess = {
                    if (mode == StreamWarmupMode.Full) fullyWarmAtMs = dependencies.clocks.monotonicMillis()
                    playbackEvents.append("stream_prewarm reason=$reason phase=$phase ms=${dependencies.clocks.monotonicMillis() - started}")
                    true
                },
                onFailure = {
                    playbackEvents.append("stream_prewarm_failed reason=$reason type=${it::class.simpleName}")
                    false
                },
            )
        }

    suspend fun resolve(videoId:String,live:Boolean=false,excludedProfiles:Set<String> = emptySet(),video:Boolean=false,download:Boolean=false,maxVideoHeight:Int=effectiveVideoSize(PlaybackModes.quality,false).second):Result<ProviderStream> =
        resolve(StreamRequest(videoId,live,excludedProfiles,video,download,chosenQuality(download),maxVideoHeight))

    /** Signed URLs stay in a bounded RAM cache and never enter the durable music database. */
    override suspend fun resolve(request:StreamRequest):Result<ProviderStream> {
        val (videoId,live,excludedProfiles,video,download,quality,maxVideoHeight)=request
        if(ownServer(videoId)) return Result.failure(java.io.IOException("Not a YouTube song"))
        if(excludedProfiles.isNotEmpty()) return resolveFresh(videoId,live,excludedProfiles,video,download,quality,maxVideoHeight)
        val flight=synchronized(cacheLock) {
            val revision=streamRevision
            val vCap = if (video) maxVideoHeight else 0
            val key="$authRevision:$videoId:$live:$video:$download:$quality:$vCap:$revision"
            StartupDiagnostics.point(StartupDiagnostics.Stage.UrlCache, StartupDiagnostics.Kind.Provider, streamCache[key]?.let { it.expiresAtMs - dependencies.clocks.wallTimeMillis() } ?: -1L)
            streamCache[key]?.takeIf { reusableStream(it.expiresAtMs,dependencies.clocks.wallTimeMillis(),live) }?.let {return Result.success(it)}
            (streamFlights[key] ?: Flight(runtimeScope.async(start = CoroutineStart.LAZY) {
                val result=withinLookupDeadline(60_000) {
                    try {resolveFresh(videoId,live,emptySet(),video,download,quality,maxVideoHeight)}
                    catch(e:CancellationException) {
                        currentCoroutineContext().ensureActive()
                        playbackEvents.append("provider_session_refresh_retry")
                        dependencies.wait(150);resolveFresh(videoId,live,emptySet(),video,download,quality,maxVideoHeight)
                    }
                }
                val flightJob = currentCoroutineContext()[Job]
                result.getOrNull()?.let {stream->synchronized(cacheLock) {if(revision==streamRevision && streamFlights[key]?.job === flightJob) {streamCache[key]=stream;while(streamCache.size>32) streamCache.remove(streamCache.keys.first())}}}
                result
            }).also {flight->streamFlights[key]=flight;flight.job.invokeOnCompletion {synchronized(cacheLock) {if(streamFlights[key]===flight) streamFlights.remove(key)}}})
                .also {it.users++}
        }
        try {
            return StartupDiagnostics.await(StartupDiagnostics.Stage.FlightWait, StartupDiagnostics.Kind.Provider) { flight.job.await() }
        } finally {
            // A skipped song's lookup stops once nobody waits for it; one another caller still waits on keeps going.
            // Under the lock, and out of the map first, so no new caller can join a flight that is being cancelled.
            synchronized(cacheLock) {
                if(--flight.users==0 && !flight.job.isCompleted) { streamFlights.values.removeAll { it===flight }; flight.job.cancel() }
            }
        }
    }
    /** Drops the minted attestation so the next stream mints a fresh one (it can go stale after a network change). */
    suspend fun invalidateAttestation() {
        streamTokens.invalidateAttestation()
        // Every prefetched bootstrap using that attestation is stale, not just the failed song.
        synchronized(cacheLock) {streamRevision++;streamCache.clear();streamFlights.clear()}
    }
    /**
     * 20 Nov: signed in, WEB_REMIX without a token (web_remix__nopo) gave direct addresses googlevideo refused with 403,
     * at a song's start or after its first range, so at a blend's handover too; a fresh address from it was refused the
     * same way, and web_remix__po played. So a refused client is avoided by every song for [REFUSED_CLIENT_MS], and the
     * addresses it already gave (the next songs') are dropped.
     */
    fun refuseClient(profile:String) { synchronized(cacheLock) {
        refused[profile]=dependencies.clocks.wallTimeMillis()+REFUSED_CLIENT_MS
        streamCache.values.removeAll {it.profileId==profile}
        playbackEvents.append("stream_client_refused profile=${profile.lowercase()}")
    } }
    private fun refusedClients():Set<String> = synchronized(cacheLock) {
        val now=dependencies.clocks.wallTimeMillis(); refused.values.removeAll {it<=now}; refused.keys.toSet()
    }
    fun invalidateStream(videoId:String) { synchronized(cacheLock) {
        streamCache.keys.removeAll { it.contains(":$videoId:") }
        // Detach old flights without cancelling their existing callers. Their identity check prevents
        // a late completion from publishing a rejected URL or removing a newer flight.
        streamFlights.keys.removeAll { it.contains(":$videoId:") }
    } }
    private suspend fun resolveFresh(videoId: String, live: Boolean, excludedProfiles: Set<String>, video:Boolean,download:Boolean,quality:AudioQuality,maxVideoHeight:Int): Result<ProviderStream> {
        ScreenRest.hurry()
        val request=StreamRequest(videoId,live,excludedProfiles,video,download,quality,maxVideoHeight)
        return try {
            StartupDiagnostics.await(StartupDiagnostics.Stage.Resolve, StartupDiagnostics.Kind.Provider) { dependencies.resolver?.resolve(request) ?: resolveLiveOr(request) }
        } catch (error: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Result.failure(IllegalStateException("Could not prepare this track (TimeoutCancellationException)", error))
        }
    }
    /** Whether a station's sound can be asked for without its picture. */
    fun givesLiveSound() = session.signedIn && dependencies.clocks.wallTimeMillis() > qualityPrefs.getLong(LIVE_SOUND_REFUSED,0)
    fun refuseLiveSound() {qualityPrefs.edit().putLong(LIVE_SOUND_REFUSED,dependencies.clocks.wallTimeMillis()+LIVE_SOUND_REFUSED_MS).apply();playbackEvents.append("live_sound_refused");synchronized(cacheLock) {streamCache.clear()}}
    /** A station that gives no sound alone is asked for its playlist; when that answers, the others are not tried without it first. */
    private suspend fun resolveLiveOr(request:StreamRequest):Result<ProviderStream> {
        val soundAlone = request.live && !request.video && !request.download && givesLiveSound()
        SoundTracks.looks(request.videoId);val first = resolveUsingExtractor(request,soundAlone)
        // A language that was picked and that no client has must not keep the video from playing.
        if(first.isFailure && SoundTracks.missing(request.videoId)) {SoundTracks.giveUp(request.videoId);return resolveLiveOr(request)}
        return if(!soundAlone || first.isSuccess) first else resolveUsingExtractor(request,false).onSuccess {refuseLiveSound()}
    }
    private suspend fun resolveUsingExtractor(request:StreamRequest,soundOfLive:Boolean):Result<ProviderStream> = withContext(dependencies.dispatchers.io) {
        val (videoId,live,excludedProfiles,video,download,quality,maxVideoHeight)=request
        val solverFailures=remoteCipher.unavailableCount
        fun failure(error:Throwable)=Result.failure<ProviderStream>(keepSolverCause(error,remoteCipher.unavailableCount!=solverFailures))
        try {
            val revision = authRevision
            require(videoId.matches(STREAM_VIDEO_ID)) { "Invalid video ID" }
            requireSolver()
            val signedOut = !session.signedIn
            // A station's sound alone comes from the client that a picture must not use (LiveSound.kt).
            val pictured = video || (live && !soundOfLive)
            val hints = streamHints(pictured,live,download,quality,premiumConfirmed(),signedOut,maxVideoHeight,ownPicture=PlaybackModes.wishes!=null)
            val excluded = excludedProfiles + picturedExclusions(video,live,soundOfLive) +
                signedOutSongExclusions(signedOut,video,live,download)
            // Q18-089: a download asks WEB_REMIX first, the client that gives the best formats; any other answers if it cannot.
            val preferred = (downloadClientOverride(download,video,live,excluded) ?: wishedClient(PlaybackModes.wishes,download,video,live,excluded))?.let {client->
                try {extractor.extract(videoId = videoId,hints = hints.copy(playbackClientOverrideId = client),excludedClients = excluded,audioQuality = quality)}
                catch(e:TimeoutCancellationException) {currentCoroutineContext().ensureActive();playbackEvents.append("download_preferred_client_failed type=TimeoutCancellationException causes=");null}
                catch(e:CancellationException) {throw e}
                catch(e:Exception) {playbackEvents.append("download_preferred_client_failed type=${readableFailureName(e)} causes=${readableFailureCauses(e)}");null}
            }
            val avoided = if (download) emptySet() else refusedClients() - excluded
            suspend fun extract(without:Set<String>) = extractor.extract(videoId = videoId,hints = hints,excludedClients = without,audioQuality = quality)
            // A refused client is still better than none: when no other answers, it is asked after all.
            val stream = preferred ?: (if (avoided.isEmpty()) extract(excluded) else
                (try {extract(excluded + avoided)} catch(e:TimeoutCancellationException) {currentCoroutineContext().ensureActive();null} catch(e:CancellationException) {throw e} catch(e:Exception) {null}) ?: extract(excluded)
            ) ?: return@withContext failure(
                IllegalStateException("No playable audio stream is available for this track"))
            if (authRevision != revision) return@withContext Result.failure(
                IllegalStateException("Account changed while preparing the track"))
            playbackEvents.append("stream_resolved profile=${stream.profileId?.lowercase()} " +
                "transport=${if (stream.sabrBootstrap != null) "SABR" else if (
                    stream.mimeType?.contains("mpegurl", ignoreCase = true) == true) "HLS" else "DIRECT"} " +
                "po_token=${stream.sabrBootstrap?.poToken != null} itag=${stream.itag ?: 0} kbps=${(stream.bitrate?:0)/1000} " +
                "quality=${quality.name} premium_hint=${hints.premium} loudness=${validLoudnessDb(stream.loudnessDb) != null}")
            if (premiumOnlyFormat(stream.itag)) session.accountScopeKey()?.let {qualityPrefs.edit().putBoolean("premium:$it",true).apply()}
            if (!download && (stream.requireBoundedRange || stream.useRangeChunks)) {
                return@withContext Result.failure(
                    IllegalStateException("This track requires bounded-range streaming, which this player does not support"))
            }
            if(soundOfLive && !isLiveSound(android.net.Uri.parse(stream.audioUrl))) return@withContext failure(IllegalStateException("This station gives no sound alone"))
            val hls=stream.mimeType?.contains("mpegurl",ignoreCase=true)==true
            val audioUrl=if(hls) prepareYoutubeHlsManifest(stream.audioUrl) {challenge ->
                val challengeUrl="https://manifest.googlevideo.com/videoplayback?n=$challenge"
                // The page and the embedded page can name different players, and one whose challenge is not solved is not the last word (5 Dec).
                solveWithPlayers(listOf({configParser.fetchConfig(videoId,useLoginCookies=false).playerUrl},{configParser.fetchEmbeddedConfig(videoId,useLoginCookies=false).playerUrl})) {player->
                    playbackEvents.append("manifest_challenge_found")
                    val solveStarted=dependencies.clocks.monotonicMillis()
                    // Asked as a format's address, the way a song's is: the library's single-address call tries its old
                    // solver first, which on player 11a45ffb ran 56 s before falling back, so radio never started (31 Oct).
                    val solved=requireSolver().processFormats(player,listOf(hlsChallengeFormat(challengeUrl))).firstOrNull()?.url
                        ?.toHttpUrl()?.queryParameter("n")?.takeIf {it!=challenge}
                        ?: requireSolver().processNParameter(player,challengeUrl)?.toHttpUrl()?.queryParameter("n")?.takeIf {it!=challenge}
                    playbackEvents.append("manifest_challenge_${if(solved==null) "unsolved" else "solved"} ms=${dependencies.clocks.monotonicMillis()-solveStarted}")
                    solved
                }
            } else stream.audioUrl
            playbackEvents.append("manifest_ready hls=$hls")
            val videoUrl=stream.videoUrl?.takeUnless {it==stream.audioUrl}
            Result.success(ProviderStream(audioUrl, stream.headers, if(soundOfLive) LIVE_SOUND_MIME else stream.mimeType,
                stream.sabrBootstrap,stream.profileId,videoUrl,stream.videoMimeType,stream.sabrVideoBootstrap,videoId,
                stream.itag,stream.bitrate?:0,stream.contentLengthBytes,maxOf((stream.mediaMetadata?.durationSeconds?:0)*1000,stream.sabrBootstrap?.durationMs?:0),
                streamUrlExpiry(audioUrl, stream.expiresAt?.toEpochMilliseconds() ?: 0, dependencies.clocks.wallTimeMillis()),
                stream.requireBoundedRange || stream.useRangeChunks,video,stream.mediaMetadata?.title.orEmpty(),stream.mediaMetadata?.author.orEmpty(),stream.mediaMetadata?.channelId,
                validLoudnessDb(stream.loudnessDb)))
        } catch (error: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            playbackEvents.append("stream_prepare_failed type=TimeoutCancellationException")
            failure(IllegalStateException("Could not prepare this track (TimeoutCancellationException)", error))
        } catch (error: CancellationException) {
            throw error
        } catch (error: StreamResolveException) {
            failure(IllegalStateException(if (error.reason ==
                    StreamResolveException.Reason.NO_PLAYABLE_STREAM)
                "No supported audio stream is available for this track"
            else "Track unavailable: ${error.reason}"))
        } catch (error: Exception) {
            playbackEvents.append("stream_prepare_failed type=${error::class.simpleName}")
            // The cause is kept for recovery to classify; it is never shown or logged.
            failure(IllegalStateException("Could not prepare this track (${error::class.simpleName})",error))
        }
    }


    fun trimMemory() = streamTokens.letGo(TOKEN_BROWSER_SPARE_MS)
    fun close() { streamTokens.dispose() }
}

/** How long after one warm-up another may start; coming back to the app more often than this does nothing. */
internal const val STREAM_REWARM_INTERVAL_MS = 5 * 60_000L

internal fun streamRewarmDue(lastMs: Long?, nowMs: Long, intervalMs: Long = STREAM_REWARM_INTERVAL_MS) =
    lastMs == null || nowMs - lastMs >= intervalMs

/** Phase 4: lightweight API warm-up avoids :solver/WebView contention on signed-in cold starts until a fallback actually needs :solver. */
internal enum class StreamWarmupMode { Lightweight, Full }

internal fun streamWarmupMode(signedIn: Boolean, solverPreviouslyUsed: Boolean): StreamWarmupMode =
    if (!signedIn || solverPreviouslyUsed) StreamWarmupMode.Full else StreamWarmupMode.Lightweight

internal val PROVIDER_API_HOSTS = listOf("music.youtube.com", "youtubei.googleapis.com")

internal suspend fun warmProviderApiHosts(dns: (String) -> Unit = { java.net.InetAddress.getAllByName(it) }) =
    withContext(Dispatchers.IO) { PROVIDER_API_HOSTS.forEach { host -> runCatching { dns(host) } } }

/** Tracks warm-up completion time so failed or cancelled runs never suppress the next foreground retry. */
internal class StreamWarmupTracker(private val nowMs: () -> Long, private val intervalMs: Long = STREAM_REWARM_INTERVAL_MS) {
    private val lock = Any()
    private var completedAtMs: Long? = null
    private var active: Job? = null

    fun lastCompletedAtMs(): Long? = synchronized(lock) { completedAtMs }
    fun reset() = synchronized(lock) { completedAtMs = null }
    /** Waits for the warm-up that runs now, if one does. */
    suspend fun idle() { synchronized(lock) { active }?.join() }

    fun launchIfDue(scope: CoroutineScope, force: Boolean = false, work: suspend () -> Boolean): Boolean {
        synchronized(lock) {
            if (active?.isActive == true) return false
            if (!force && !streamRewarmDue(completedAtMs, nowMs(), intervalMs)) return false
            active = scope.launch {
                val ok = try { work() } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
                synchronized(lock) { completedAtMs = if (ok) nowMs() else null }
            }
            return true
        }
    }
}

/**
 * The extraction library catches a solver failure inside its own steps and reports a generic one, so recovery
 * would class a solver that is down as a timeout (Q18-022). When the solver failed during the lookup, the
 * failure carries [SolverUnavailableException] so recovery says the resolver is unavailable and offers Retry.
 */
internal fun keepSolverCause(failure:Throwable,solverFailed:Boolean):Throwable =
    if(!solverFailed || generateSequence(failure) {it.cause}.take(16).any {it is SolverUnavailableException}) failure
    else SolverUnavailableException("Online playback resolver unavailable",failure)

/** The extractor's own steps that carry a duration, so a phone run shows where a slow start goes (Q18-059). */
private val STREAM_STAGES = setOf("prewarm completed", "embedded config ready", "watch page config ready",
    "player responses received", "cipher processing completed", "cipher fallback completed")

/** Only the step's fixed name and its milliseconds: never a client, profile, track or address. */
internal fun streamStageEvent(event: com.metrolist.innertubex.InnerTubeLogEvent): String? {
    if (event.message !in STREAM_STAGES) return null
    val ms = event.details["elapsedMs"]?.toLongOrNull() ?: return null
    // A field, not a bare word: DiagnosticEvent keeps only listed key=value pairs.
    return "stream_stage stage=${event.message.replace(' ', '_')} ms=$ms"
}

private val EXTRACTOR_DIAGNOSTIC_KEYS = listOf("client", "profile", "exceptionType", "count", "elapsedMs", "hasSts", "signatureTimestamp")
private val EXTRACTOR_DIAGNOSTIC_URL = Regex("""\S*://\S*""")
private val EXTRACTOR_DIAGNOSTIC_SEPARATORS = Regex("[^a-z0-9]+")
private val EXTRACTOR_DIAGNOSTIC_NUMBER = Regex("-?[0-9]{1,15}")

private fun extractorDiagnosticValue(key: String, raw: String): String? = when (key) {
    "client", "profile" -> raw.lowercase().filter { it.isLetterOrDigit() || it == '_' || it == '+' }.take(32)
        .takeIf { it.isNotEmpty() && it[0].isLetter() }
    "exceptionType" -> raw.substringAfterLast('.').filter { it.isLetterOrDigit() || it == '_' }.take(48)
        .takeIf { it.isNotEmpty() }
    "count", "elapsedMs", "signatureTimestamp" -> raw.takeIf { EXTRACTOR_DIAGNOSTIC_NUMBER.matches(it) }
    "hasSts" -> raw.lowercase().takeIf { it == "true" || it == "false" }
    else -> null
}

/**
 * Debug-only extractor diagnostics: the library message becomes a fixed slug and only whitelisted, shape-checked
 * detail values survive. URLs, tokens, cookies, media IDs and exception messages are never logged.
 */
internal fun extractorDiagnosticLine(event: InnerTubeLogEvent): String? {
    val message = event.message
    val lower = message.lowercase()
    if (event.level < InnerTubeLogLevel.WARN && "selected" !in lower && "fetchconfig" !in lower &&
        "no playable" !in lower && "rejected" !in lower) return null
    val slug = message.replace(EXTRACTOR_DIAGNOSTIC_URL, "url").lowercase()
        .replace(EXTRACTOR_DIAGNOSTIC_SEPARATORS, "_").trim('_').take(36).ifEmpty { "event" }
    val fields = EXTRACTOR_DIAGNOSTIC_KEYS.mapNotNull { key ->
        event.details[key]?.let { extractorDiagnosticValue(key, it) }?.let { "$key=$it" }
    }
    return (listOf("extractor_$slug") + fields).joinToString(" ")
}

/**
 * Q18-059: without a visitor in the session the prewarm mints its token for the visitor in the player config, and the
 * first song then fetches a fresh visitor, so the token provider drops that token and mints another (about 2.4 s on
 * the phone). The visitor is fetched, and kept in the session, before the prewarm, so both use the same one.
 */
internal suspend fun settleVisitor(current: String?, fetch: suspend () -> String?): Boolean {
    if (!current.isNullOrBlank()) return false
    fetch()
    return true
}

private const val LIVE_SOUND_REFUSED = "liveSoundRefusedUntil"
private const val LIVE_SOUND_REFUSED_MS = 7 * 24 * 60 * 60_000L
internal const val STREAM_QUALITY_PREFS = "stream_quality"

/**
 * Q18-089: a failure's class name as it can be read in a release build. A name R8 has shortened (ja5) says nothing,
 * so the nearest superclass whose name was kept stands in for it (IOException), never a message.
 */
internal fun readableFailureName(error: Throwable): String =
    generateSequence<Class<*>>(error.javaClass) { it.superclass }.map { it.simpleName }
        .firstOrNull { it.length >= 4 && it[0].isUpperCase() && it.all(Char::isLetterOrDigit) } ?: "Throwable"

/** Q18-089: the cause chain below [error], up to three, each as [readableFailureName] gives it; "none" without one. */
internal fun readableFailureCauses(error: Throwable): String =
    generateSequence(error.cause) { it.cause?.takeIf { c -> c !== it } }.take(3).map(::readableFailureName)
        .joinToString(">").ifEmpty { "none" }

/** Q18-103: a lookup that passed its deadline. An IOException, so recovery treats it as the network failing. */
internal class StreamLookupTimeoutException(ms: Long) : java.io.IOException("Stream lookup took longer than $ms ms")

/**
 * Q18-103: a lookup past its deadline becomes a failure. withTimeout ends in a CancellationException, which every
 * caller takes for its own release and passes on silently, so an offline lookup that hung after the player responses
 * left the song buffering for good and never reached the wait for a connection.
 */
internal suspend fun <T> withinLookupDeadline(ms: Long, lookup: suspend () -> Result<T>): Result<T> =
    withTimeoutOrNull(ms) { lookup() } ?: Result.failure(StreamLookupTimeoutException(ms))

/** Q18-090: formats YouTube serves only to Premium accounts: 256 kbps Opus (774) and 256 kbps AAC (141). */
internal fun premiumOnlyFormat(itag: Int?): Boolean = itag == 774 || itag == 141

/**
 * What Riff asks the library for. Tokenless SABR can fail after its first chunk; HLS can adapt between variants; direct
 * audio keeps the format selected for the quality setting. Q18-090: Premium is passed only once it is confirmed, and
 * only for high-quality audio, so the library tries its Premium-capable signed-in clients first.
 */
internal fun streamHints(video: Boolean, live: Boolean, download: Boolean, quality: AudioQuality, premium: Boolean, signedOut: Boolean = false, maxVideoHeight: Int = DEFAULT_VIDEO_QUALITY.maxHeight, ownPicture: Boolean = false): ContentHints =
    // Watch has settings of its own for the picture ([ownPicture]); how songs should sound says nothing about it.
    ContentHints(wantVideo = video, isLive = live, maxVideoHeight = if (quality == AudioQuality.LOW && !ownPicture) minOf(maxVideoHeight, 360) else maxVideoHeight).withStreamCapabilities(
        allowHls = !download && video, allowSabr = video || live || download || signedOut, allowBoundedRange = download)
        .let { if (premium && quality == AudioQuality.HIGH && !video && !live) it.withPremium() else it }

/**
 * Clients a request with a picture must not use. A live station's picture excludes the Music clients. A non-live
 * video excludes VISIONOS_SABR (tokenless, so googlevideo stops it at about 0:59), the non-SABR WEB_REMIX profiles
 * (`__nopo` and `__po`) and the Music clients; WEB_REMIX_SABR stays as a fallback, with its `__nopo` profile excluded
 * so the library mints a PO token instead of playing tokenless. A live station asked for its sound alone excludes
 * nothing here: it uses the client its picture must not.
 */
internal fun picturedExclusions(video: Boolean, live: Boolean, soundOfLive: Boolean): Set<String> = when {
    live && !soundOfLive -> setOf("WEB_REMIX", "WEB_REMIX_SABR", "ANDROID_MUSIC", "IOS_MUSIC")
    video && !live -> setOf("VISIONOS_SABR", "WEB_REMIX__nopo", "WEB_REMIX__po", "WEB_REMIX_SABR__nopo", "ANDROID_MUSIC", "IOS_MUSIC")
    else -> emptySet()
}

/**
 * 31 Oct: signed out, every client that still gives a direct song address gives it without a proof-of-origin token, and
 * googlevideo now answers 403 after the first bytes; the clients with a token (WEB, MWEB) give SABR only. So a signed-out
 * song may use SABR, but not VISIONOS's, which has no token either and stops after its first segment (5 Oct).
 */
internal fun signedOutSongExclusions(signedOut: Boolean, video: Boolean, live: Boolean, download: Boolean): Set<String> =
    if (signedOut && !video && !live && !download) setOf("VISIONOS_SABR") else emptySet()

/** Q18-089: the client a download asks first, or null to let the library choose. */
internal fun downloadClientOverride(download: Boolean, video: Boolean, live: Boolean, excluded: Set<String>): String? =
    "WEB_REMIX".takeIf { download && !video && !live && it !in excluded }
/** What Watch's settings connect as first, until that one has failed. */
internal fun wishedClient(wishes: StreamWishes?, download: Boolean, video: Boolean, live: Boolean, excluded: Set<String>): String? =
    wishes?.client?.takeIf { client -> video && !download && !live && excluded.none { it.startsWith(client) } }

/**
 * Q18-067: signed in, the library prepares only the signed-in watch page's player at start, but a song's lookup begins
 * with the signed-out one unless it asks for Premium audio. When YouTube names two different players, the first song
 * prepared the other one itself (about 2.2 s on the phone after a memory kill). That player, or null when the first
 * lookup will use the one already prepared.
 */
internal fun secondPlayerToPreload(signedIn: Boolean, premiumHigh: Boolean, signedOutPlayer: String?, signedInPlayer: String?): String? =
    signedOutPlayer?.takeIf { signedIn && !premiumHigh && !signedInPlayer.isNullOrBlank() && it.isNotBlank() && it != signedInPlayer }

/** Q18-098: the second player still to fetch once this start's own answers are in: none when the early one was it. */
internal fun laterPlayerToPreload(early: String?, now: String?): String? = now?.takeIf { it != early }

/** Compiled once (4.6.2), not per lookup. */
private val STREAM_VIDEO_ID = PLAYABLE_ID

/** How long a client googlevideo refused mid-stream is avoided ([ProviderStreamResolver.refuseClient]). */
internal const val REFUSED_CLIENT_MS = 30 * 60_000L
