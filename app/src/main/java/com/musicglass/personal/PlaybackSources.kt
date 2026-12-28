package com.musicglass.personal

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import io.ktor.client.HttpClient
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Whether a paused song is prepared when the app is on screen. The bytes around the saved position must be on the phone. A song
 * only partly there can still top up the player's buffer, so that also needs a network, or the failed read would start recovery
 * on a song nobody asked to play. More must be left than the player buffers (60 s), so it does not go on to the next song.
 */
internal fun preparesOnReturn(allOnPhone: Boolean, aroundOnPhone: Boolean, online: Boolean, positionMs: Long, durationMs: Long) =
    durationMs - positionMs > RETURN_PREPARE_MIN_LEFT_MS && (allOnPhone || (aroundOnPhone && online))
internal const val RETURN_PREPARE_MIN_LEFT_MS = 60_000L

/**
 * Turns a queue entry into something the player can read: a download, an on-device file, a resolved stream, or a
 * catalog entry whose stream is looked up when the player reaches it. Used by the main player and by the crossfade's
 * second player. Owned by the playback service; [createMediaSource] is called on the playback thread.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class PlaybackSources(private val context: Context, private val scope: CoroutineScope, private val provider: YouTubeMusicProvider,
    private val offline: OfflineMusicStore, private val events: PlaybackEventLog, private val audio: AudioTransitionCoordinator,
    private val queue: QueueCoordinator, private val sabrHttp: HttpClient, private val resolvingChanged: () -> Unit,
    private val online: () -> Boolean,
    private val defaults: DefaultMediaSourceFactory = DefaultMediaSourceFactory(context)) : MediaSource.Factory by defaults {
    /** Entries whose stream is being looked up now. Written from the playback thread. */
    private val resolving = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var selectedForDiagnostics: String? = null
    private val preparationGate = SourcePreparationGate()
    fun selected(entry: String?) { selectedForDiagnostics = entry; preparationGate.update(entry, false) }
    fun isResolving(entry: String) = entry in resolving
    private fun isDataSaverOn() =
        context.getSharedPreferences(DATA_SAVER_PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false)
    /** Cache reduction stage 4b: long songs read in pieces, and their rest fetched to disk once memory is full. */
    val longSongs = LongSongFetch(scope, { MusicDiskCache.get(context) }, events::append, ::isDataSaverOn)
    /** Phase 3/5: warm DNS and active transport (HttpEngine QUIC or OkHttp) for resolved direct googlevideo audio & video streams. */
    private fun prewarmDirectStream(stream: ProviderStream) {
        val hosts = MediaHostPrewarm.eligibleHosts(stream, dataSaver = isDataSaverOn(), online = online())
        val now = android.os.SystemClock.elapsedRealtime()
        for (host in hosts) {
            if (!MediaHostPrewarm.claimHost(host, now)) continue
            scope.launch(Dispatchers.IO) { MediaHostPrewarm.warmHost(host, preconnect = { h -> MediaHttpTransport.preconnect(context, h, streamHttp) }) }
        }
    }
    /** The last entries looked up, numbered in the order first seen, so the log can tell a repeat from a new one. */
    private val lookups = LinkedHashMap<String, Int>()
    private var lookupCount = 0
    /** One pool for every stream request, so a seek or the next song reuses the open connection (Q18-057). */
    private val streamHttp by lazy { OkHttpStreamDataSource.client() }
    private fun lookupNumber(entry: String): Int = synchronized(lookups) {
        lookups.getOrPut(entry) { ++lookupCount }.also { if (lookups.size > 64) lookups.remove(lookups.keys.first()) }
    }

    /** The entry last looked up ahead, and that lookup. One try per entry: a failure is not repeated on every event. Main thread. */
    private var aheadEntry: String? = null
    private var ahead: Job? = null

    /**
     * Q18-059: once the selected song plays, the next entry's stream is looked up and kept in the provider's cache,
     * so a skip to it starts without waiting for the lookup (on the phone about 1.5 s goes to the cipher alone).
     * The player itself looks the next entry up only near the end of the song. Called after every player event; main thread.
     */
    fun lookUpNext(player: Player) {
        preparationGate.update(player.currentMediaItem?.entryId(), player.isPlaying)
        val next = if (player.hasNextMediaItem()) player.getMediaItemAt(player.nextMediaItemIndex) else null
        if (next == null || !lookAheadWanted(player.isPlaying, player.currentMediaItem?.mediaId, next.localConfiguration?.uri?.scheme,
                next.mediaId, next.mediaMetadata.extras?.getBoolean("live") == true)) {
            ahead?.cancel(); ahead = null; aheadEntry = null
            return
        }
        val entry = next.entryId().ifEmpty { next.mediaId }
        if (entry == aheadEntry) return
        aheadEntry = entry; ahead?.cancel()
        val videoId = next.mediaId.removePrefix("yt:")
        val wantVideo = PlaybackModes.picture && takesPicture(next)
        ahead = scope.launch {
            if (!wantVideo && withContext(Dispatchers.IO) { offline.audio(offline.currentScope, videoId) } != null) return@launch
            val start = android.os.SystemClock.elapsedRealtime()
            providerOf(context, provider, next).resolve(videoId, video = wantVideo).fold(
                onSuccess = { stream ->
                    events.append("stream_ahead_ready ms=${android.os.SystemClock.elapsedRealtime() - start}")
                    prewarmDirectStream(stream)
                },
                onFailure = { events.append("stream_ahead_failed type=${it::class.simpleName}") })
        }
    }

    /**
     * The app came back to the screen, or restored a queue while on it, with a song waiting: look up its address now, so that
     * Play finds it ready. Nothing is looked up for a song already on the phone or starting from the disk cache. Main thread.
     */
    fun readySelected(player: Player) {
        val item = player.currentMediaItem ?: return
        if (!returnLookupWanted(player.isPlaying, player.playWhenReady, item.localConfiguration?.uri?.scheme, item.mediaId,
                item.mediaMetadata.extras?.getBoolean("live") == true)) return
        val videoId = item.mediaId.removePrefix("yt:")
        val entry = item.entryId()
        val scopeNow = offline.currentScope
        val who = providerOf(context, provider, item)
        val quality = who.streamQualityName()
        scope.launch {
            val positionMs = player.currentPosition
            val durationMs = item.mediaMetadata.durationMs ?: 0L
            val (downloaded, cached, around) = withContext(Dispatchers.IO) {
                val saved = offline.audio(scopeNow, videoId) != null
                val found = if (saved) null else MusicDiskCache.playable(context, cacheScope(who, provider, scopeNow), videoId, quality)
                Triple(saved, found?.second, found != null && MusicDiskCache.holdsAround(context, found.first, positionMs, durationMs))
            }
            if (downloaded || cached != null) {
                // Play on a restored song waited for the player to read from the file's last seek point to the saved position:
                // up to about 1 s, seen on the phone. That reading now happens here, paused, from the bytes already on the phone.
                if (preparesOnReturn(downloaded || cached == CachedPart.Whole, around, online(), positionMs, durationMs)
                    && player.currentMediaItem?.entryId() == entry && player.playbackState == Player.STATE_IDLE
                    && !player.playWhenReady && player.playerError == null) {
                    events.append("prepared_on_return"); player.prepare()
                }
                return@launch
            }
            val start = android.os.SystemClock.elapsedRealtime()
            who.resolve(videoId).onSuccess { stream ->
                events.append("stream_ready_on_return ms=${android.os.SystemClock.elapsedRealtime() - start}")
                prewarmDirectStream(stream)
            }
        }
    }

    private class LocalBundle(val audio: File, val loudness: Double?, val artwork: File?)

    /**
     * A sound download of [track] for [scope], read on I/O, or null. The marker vouches for the length; the first bytes
     * must also be a container a download is written in. A download that fails this is never handed to the decoder: it is
     * marked for downloading again and the song streams.
     */
    private fun localBundle(scope: String, track: ProviderTrack): LocalBundle? {
        val file = offline.audio(scope, track.videoId) ?: return null
        val folder = file.parentFile!!
        BundleValidator.problem(folder)?.let { problem ->
            events.append("download_invalid reason=${problem.wire}"); offline.markDamaged(scope, track.videoId); return null
        }
        if (track.isLive) return null
        return LocalBundle(file, BundleLoudness.read(folder), offline.artwork(scope, track.videoId))
    }

    override fun createMediaSource(item: MediaItem): MediaSource {
        if (item.localConfiguration?.uri?.scheme == "catalog") {
            return DeferredProviderSource(item) {
                // Only the selected entry and the one the player preloads reach this point; the rest of the queue is not looked up.
                val entry = item.entryId()
                preparationGate.await(entry)
                if (ownServer(item.mediaId)) return@DeferredProviderSource Edition.ownSource(context, item) ?: throw java.io.IOException("No server for this song")
                if (isWatch(item)) Edition.ownSource(context, item)?.let { return@DeferredProviderSource it }
                resolving.add(entry); scope.launch { resolvingChanged() }
                // Which entry is not kept, only whether it is one seen before: a small number, new for each new entry.
                events.append("stream_resolve_start lookup=${lookupNumber(entry)}")
                try {
                    val track = queue.trackFromItem(item)
                    val scopeKey = offline.currentScope
                    val who = providerOf(context, provider, item); val cacheKey = cacheScope(who, provider, scopeKey)
                    val wantVideo = shouldResolveVideoOnLoad(item, PlaybackModes.picture)
                    val fromDisk = !track.isLive && !wantVideo
                    // Phase 1.3: combine local download check, quality lookup, and disk-cache check into a single I/O hop.
                    val (bundle, quality, cachedHit) = withContext(Dispatchers.IO) {
                        val b = if (wantVideo) null else localBundle(scopeKey, track)
                        val q = who.streamQualityName()
                        val c = if (b == null && fromDisk) MusicDiskCache.playable(context, cacheKey, track.videoId, q) else null
                        Triple(b, q, c)
                    }
                    // The account changed while the files were read: that owner's download/cache is not used.
                    val scopeValid = offline.currentScope == scopeKey
                    val local = bundle?.takeIf { scopeValid }
                    if (local != null) {
                        queue.servedFromDownload(entry, true)
                        audio.learnLoudness(item, local.loudness)
                        val art = local.artwork?.let(Uri::fromFile)
                        val resolved = item.buildUpon().setUri(Uri.fromFile(local.audio)).setCustomCacheKey(null).setMediaMetadata(item.mediaMetadata.buildUpon().apply { if (art != null) setArtworkUri(art) }.build()).build()
                        return@DeferredProviderSource createMediaSource(resolved)
                    }
                    queue.servedFromDownload(entry, false)
                    val cached = cachedHit?.takeIf { scopeValid && cacheScope(who, provider, scopeKey) == cacheKey }
                    if (cached != null) {
                        events.append("stream_from_cache part=${cached.second.word}")
                        val standIn = cachedStreamStandIn(cached.first, track.videoId)
                        queue.remember(item, standIn)
                        return@DeferredProviderSource createMediaSource(queue.providerItem(track, standIn, queue.keepEntry(item)))
                    }
                    val start = android.os.SystemClock.elapsedRealtime()
                    val stream = StartupDiagnostics.await(StartupDiagnostics.Stage.Resolve, if (entry == selectedForDiagnostics) StartupDiagnostics.Kind.Source else StartupDiagnostics.Kind.Preload) { withinLookupDeadline(if (track.isLive) 60_000L else 30_000L) { who.resolve(track.videoId, track.isLive, video = wantVideo) }.getOrThrow() }
                    events.append("selected_stream_ready ms=${android.os.SystemClock.elapsedRealtime() - start}")
                    prewarmDirectStream(stream)
                    queue.remember(item, stream)
                    audio.learnLoudness(item, stream.loudnessDb)
                    val ready = queue.providerItem(track, stream, queue.keepEntry(item))
                    if (fromDisk) cachedStreamEntry(stream, ready.localConfiguration?.customCacheKey)?.let { kept ->
                        val scopeNow = cacheScope(who, provider, offline.currentScope)
                        scope.launch(Dispatchers.IO) {
                            MusicDiskCache.index(context).put(scopeNow, track.videoId, quality, kept)
                            runCatching { MusicDiskCache.tag(context, kept.cacheKey, scopeNow, track.videoId, quality) }
                        }
                    }
                    createMediaSource(ready)
                } finally { resolving.remove(entry); scope.launch { resolvingChanged() } }
            }
        }
        item.mediaMetadata.extras?.getString("videoUri")?.let { videoUri ->
            val videoMime = item.mediaMetadata.extras?.getString("videoMimeType")
            // A Short's picture is kept by the short video cache, under a key that outlasts its signed address.
            val short = item.mediaMetadata.extras?.getBoolean("short") == true
            val extra = Bundle(item.mediaMetadata.extras).apply { remove("videoUri") }
            val sound = item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extra).build()).build()
            val videoExtra = Bundle().apply { putBoolean("video", true); putBoolean("live", extra.getBoolean("live")); if (short) putBoolean("short", true) }
            val video = MediaItem.Builder().setMediaId("${item.mediaId}:video").setUri(videoUri)
                .apply { if (!videoMime.isNullOrBlank()) setMimeType(videoMime) }
                .apply { if (short) setCustomCacheKey("short-video:${item.mediaId}") }
                .setMediaMetadata(androidx.media3.common.MediaMetadata.Builder().setExtras(videoExtra).build()).build()
            return MergingMediaSource(true, createMediaSource(sound), createMediaSource(video))
        }
        if (item.localConfiguration?.uri?.scheme == "file") {
            // A download: its value lies next to its audio. A file of any other kind has none.
            if (item.mediaId.startsWith("yt:")) audio.learnLoudness(item, BundleLoudness.read(item.localConfiguration?.uri?.path?.let { File(it).parentFile }))
            return offlineMediaSource(context, item)
        }
        val headers = queue.headersFor(item.localConfiguration?.uri.toString())
        val source = DataSource.Factory {
            ProviderMediaDataSource(MediaHttpTransport.createDataSource(context, streamHttp, headers, events),
                sabrHttp, findBootstrap = { key -> queue.sabrSelection(key) }, onSabrResponse = { response ->
                    if (response.requestNumber == 0 || response.failureCategory != null)
                        events.append("sabr_response http=${response.httpStatus ?: 0} failure=${response.failureCategory ?: "none"} init=${response.initializationReceived} media=${response.selectedMediaBytes}")
                })
        }
        val stream = queue.streamFor(item)
        val directAudio = isDirectAudio(stream, item.localConfiguration?.uri?.scheme, item.mediaMetadata.extras?.getBoolean("live") == true)
        val directVideo = !directAudio && item.mediaMetadata.extras?.getBoolean("video") == true &&
            item.mediaMetadata.extras?.getBoolean("live") != true &&
            item.localConfiguration?.uri?.scheme == "https" &&
            item.localConfiguration?.mimeType != androidx.media3.common.MimeTypes.APPLICATION_M3U8
        val upstream = if (directAudio) {
            val who = providerOf(context, provider, item)
            val owner = who.session.value
            val pinned = checkNotNull(stream)
            val addressed = streamUrlFactory(MediaHttpTransport.factory(context, streamHttp, emptyMap(), events), pinned,
                System::currentTimeMillis) {
                if (who.session.value != owner) throw java.io.IOException("Playback owner changed")
                val fresh = who.resolve(pinned.sourceVideoId ?: item.mediaId.removePrefix("yt:")).getOrThrow()
                if (who.session.value != owner) throw java.io.IOException("Playback owner changed")
                fresh
            }
            DataSource.Factory { ChunkedStreamDataSource(addressed.createDataSource(), pinned.contentLength) }
        } else if (directVideo) {
            // Bounded range chunks keep googlevideo from throttling podcast/music video streams on initial buffer fill.
            DataSource.Factory { ChunkedStreamDataSource(source.createDataSource()) }
        } else source
        val default = DefaultDataSource.Factory(context, upstream)
        if (item.localConfiguration?.mimeType == androidx.media3.common.MimeTypes.APPLICATION_M3U8) {
            val head = LiveHead(System::currentTimeMillis); val sound = item.localConfiguration?.uri?.let(::isLiveSound) == true
            return androidx.media3.exoplayer.hls.HlsMediaSource.Factory(if (sound) DataSource.Factory { LiveSoundDataSource(default.createDataSource(), head, providerOf(context, provider, item)::refuseLiveSound) } else default)
                .setPlaylistParserFactory(CheapestFirstPlaylists(MeteredNetwork.metered(context) || dataSaverOn(context)))
                .createMediaSource(item.buildUpon().setLiveConfiguration(LIVE_DISTANCE).build())
        }
        val dataSource = if (item.localConfiguration?.uri?.scheme in setOf("https", "sabr") && item.mediaMetadata.extras?.getBoolean("live") != true && item.mediaMetadata.extras?.getBoolean("video") != true)
            longSongs.reads(item, MusicDiskCache.audioFactory(context, default), stream?.contentLength?.takeIf { directAudio })
            else default
        // What was watched as a Short is kept on the phone for a while: met again, it starts from there.
        val shortPicture = item.mediaMetadata.extras?.getBoolean("short") == true && item.mediaMetadata.extras?.getBoolean("video") == true
        val loaded = if (shortPicture) ShortVideoCache.caching(context, dataSource) else dataSource
        val factory = if (item.localConfiguration?.uri?.scheme in SABR_SCHEMES) SabrJumps.sources(loaded) else DefaultMediaSourceFactory(loaded)
        // Only a direct address can be replaced. A live playlist or segment may 404 for a moment and keeps Media3's retries.
        if (directAudio || item.localConfiguration?.uri?.scheme in SABR_SCHEMES) factory.setLoadErrorHandlingPolicy(StreamLoadErrorPolicy())
        return factory.createMediaSource(item)
    }
}

/**
 * Q18-059: the next entry is looked up ahead only while a song plays, and only when it would otherwise be looked up
 * on arrival: an entry from the catalog (a download or a resolved stream needs no lookup), not live (its address
 * does not keep), and not the song already playing.
 */
/** A song waiting to be played that a lookup could get ready. One that is playing, or about to, has its own lookup. */
internal fun returnLookupWanted(playing: Boolean, playWhenReady: Boolean, scheme: String?, mediaId: String, live: Boolean): Boolean =
    !playing && !playWhenReady && scheme == "catalog" && !live && mediaId.startsWith("yt:")

/** Whether [DeferredProviderSource] should request video immediately on first resolution instead of audio-only then reloading. */
internal fun shouldResolveVideoOnLoad(item: MediaItem, watchPicture: Boolean): Boolean =
    item.mediaMetadata.extras?.getBoolean("video") == true || (watchPicture && takesPicture(item))

internal fun lookAheadWanted(playing: Boolean, currentMediaId: String?, nextScheme: String?, nextMediaId: String, nextLive: Boolean): Boolean =
    playing && nextScheme == "catalog" && !nextLive && nextMediaId.startsWith("yt:") && nextMediaId != currentMediaId

