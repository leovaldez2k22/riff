package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean

/** The settle wait before a YouTube Music song is looked up; skipping through a queue makes no requests. */
internal const val ANIMATED_ARTWORK_SETTLE_MS = 350L
private const val MAX_MEMORY_ENTRIES = 128

/**
 * Process-wide coordinator for animated cover lookups, ported from the phone's repository.
 *
 * - 0 ms fast path for a memory/disk hit, including offline replay of media already cached.
 * - 350 ms settle wait before any provider is contacted.
 * - Serialized Apple Music -> TIDAL fallback with a 128-entry positive/negative LRU and provisional upgrade when an
 *   album-less miss later receives album metadata.
 * - No provider is contacted until a [DesktopVideoFrameDecoder] is bound (`T8.5`), because a cover that cannot be
 *   decoded would only cost a request.
 */
internal class AnimatedArtworkRepository(
    val cache: AnimatedArtworkCache = AnimatedArtworkCache(),
    private val providers: List<AnimatedArtworkProvider> = defaultAnimatedProviders(),
    private val videoDecoder: () -> DesktopVideoFrameDecoder = { DesktopVideoDecoders.current },
    private val online: () -> Boolean = { true },
    private val unmetered: () -> Boolean = { true },
    private val dataSaver: () -> Boolean = { false },
    private val downloadMedia: suspend (String, File) -> Boolean = { url, file ->
        animatedArtworkHttpClient.download(url, file)
    },
    private val resolveHls: suspend (String) -> String? = { url -> singleFileHlsMedia(url, animatedArtworkHttpClient) },
) {
    private data class MemoryEntry(val cover: AnimatedCover?, val withAlbum: Boolean)

    private val memoryLock = Any()
    private val memory = object : LinkedHashMap<String, MemoryEntry>(MAX_MEMORY_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MemoryEntry>?): Boolean =
            size > MAX_MEMORY_ENTRIES
    }
    private val lookupMutex = Mutex()
    private val pruneOnce = AtomicBoolean(false)

    fun clearMemory() = synchronized(memoryLock) { memory.clear() }

    /** Clears media and the URL index; the next lookup starts from the providers again. */
    fun clearAll() {
        clearMemory()
        cache.clear()
    }

    /** Account deletion / storage clear: removes the whole cache directory. */
    fun wipe() {
        clearMemory()
        cache.wipe()
    }

    fun observe(
        track: SongItem,
        enabled: Boolean,
        wifiOnly: Boolean,
    ): Flow<AnimatedCover?> = flow {
        val cleanId = track.id.removePrefix("youtube:").removePrefix("yt:").trim()
        if (!enabled || cleanId.isEmpty() || track.id.startsWith("local:") || track.id.startsWith("android:") ||
            track.title.isBlank() || track.artist.isBlank() || !videoDecoder().available
        ) {
            emit(null)
            return@flow
        }
        if (pruneOnce.compareAndSet(false, true)) withContext(Dispatchers.IO) { cache.pruneIfDue() }
        val hasAlbum = !track.album.isNullOrBlank()

        // 0 ms fast path: memory cache or disk URL index.
        val cached = checkExisting(cleanId, hasAlbum)
        if (cached != null) {
            emit(cached.cover?.takeIf { canPlayCover(it, wifiOnly) })
            return@flow
        }

        delay(ANIMATED_ARTWORK_SETTLE_MS)

        val resolved = lookupMutex.withLock {
            val rechecked = checkExisting(cleanId, hasAlbum)
            if (rechecked != null) {
                return@withLock rechecked.cover?.takeIf { canPlayCover(it, wifiOnly) }
            }
            if (!canLookupOnline(wifiOnly)) return@withLock null

            var found: AnimatedCover? = null
            for (provider in providers) {
                found = provider.lookup(cleanId, track.title, track.artist, track.album)
                if (found != null) break
            }
            if (found != null) {
                withContext(Dispatchers.IO) {
                    cache.register(found)
                    cache.touch(found.videoId)
                }
                ensureMedia(found)
                writeMemory(cleanId, MemoryEntry(found, withAlbum = true))
            } else {
                writeMemory(cleanId, MemoryEntry(null, withAlbum = hasAlbum))
            }
            found
        }
        emit(resolved)
    }.flowOn(Dispatchers.IO)

    /** The local cached file when present, else the provider URL the native decoder should stream. */
    suspend fun playbackSource(cover: AnimatedCover): String = withContext(Dispatchers.IO) {
        cache.mediaFor(cover.videoId)?.absolutePath
            // The Windows decoder can't open an HLS playlist, so such a cover plays only from its downloaded file.
            ?: if (cover.mimeType == ANIMATED_MIME_HLS && ensureMedia(cover)) cache.mediaFor(cover.videoId)?.absolutePath ?: cover.primaryUrl
            else cover.primaryUrl
    }

    /** Downloads the cover once when the drive has headroom; a failure leaves the stream URL usable. */
    suspend fun ensureMedia(cover: AnimatedCover): Boolean = withContext(Dispatchers.IO) {
        if (cache.mediaFor(cover.videoId) != null) return@withContext true
        if (!cache.canStore()) return@withContext false
        val target = cache.mediaFile(cover)
        // Owner, 11 December 2026 (animated covers never showed): Apple's covers are HLS playlists over one fragmented
        // MP4 file. That file is what is downloaded, since the Windows decoder plays it but not the playlist.
        suspend fun fetch(url: String): Boolean =
            if (cover.mimeType == ANIMATED_MIME_HLS) resolveHls(url)?.let { downloadMedia(it, target) } ?: false
            else downloadMedia(url, target)
        val downloaded = fetch(cover.primaryUrl) || (cover.fallbackUrl?.let { fetch(it) } ?: false)
        if (downloaded && target.isFile && target.length() > 0L) {
            cache.registerMedia(cover, target)
            true
        } else {
            target.delete()
            false
        }
    }

    private suspend fun checkExisting(videoId: String, hasAlbum: Boolean): MemoryEntry? {
        readMemory(videoId, hasAlbum)?.let { return it }
        val fromDisk = withContext(Dispatchers.IO) { cache.index.get(videoId) } ?: return null
        val entry = MemoryEntry(fromDisk, withAlbum = true)
        writeMemory(videoId, entry)
        return entry
    }

    private fun readMemory(videoId: String, hasAlbum: Boolean): MemoryEntry? = synchronized(memoryLock) {
        val entry = memory[videoId] ?: return null
        // Upgrade a provisional album-less miss once album metadata is available.
        if (entry.cover == null && !entry.withAlbum && hasAlbum) return null
        entry
    }

    private fun writeMemory(videoId: String, entry: MemoryEntry) = synchronized(memoryLock) {
        memory[videoId] = entry
    }

    private suspend fun canPlayCover(cover: AnimatedCover, wifiOnly: Boolean): Boolean {
        if (withContext(Dispatchers.IO) { cache.hasCachedBytes(cover.primaryUrl) }) return true
        return canLookupOnline(wifiOnly)
    }

    private fun canLookupOnline(wifiOnly: Boolean): Boolean {
        if (dataSaver()) return false
        if (!online()) return false
        if (wifiOnly && !unmetered()) return false
        return true
    }
}

/**
 * Providers are built on first use, not when the repository (and every Full Player test) is composed. Until `T8.5`
 * binds a decoder no lookup happens at all, so no HTTP client is created.
 */
private class LazyAnimatedProvider(private val create: () -> AnimatedArtworkProvider) : AnimatedArtworkProvider {
    private val delegate by lazy(create)
    override suspend fun lookup(videoId: String, title: String, artist: String, album: String?): AnimatedCover? =
        delegate.lookup(videoId, title, artist, album)
}

private fun defaultAnimatedProviders(): List<AnimatedArtworkProvider> = listOf(
    LazyAnimatedProvider { AppleMusicArtworkProvider() },
    LazyAnimatedProvider { TidalArtworkProvider() },
)

/**
 * The UI's view of one cover: the resolved cover (for the label/clear row), its latest decoded frame, and the alpha the
 * living backdrop reads as `videoCoverAlpha`. Both states are read in draw phase, so 30 fps frames never recompose.
 */
internal class AnimatedCoverView(
    val cover: AnimatedCover?,
    val frame: State<ImageBitmap?>,
    val alpha: State<Float>,
)

@Composable
internal fun rememberAnimatedCoverView(
    track: SongItem,
    enabled: Boolean,
    wifiOnly: Boolean,
    playing: Boolean,
    ready: State<Boolean>? = null,
): AnimatedCoverView {
    val repository = DesktopAnimatedArtwork.repository()
    val cleanId = track.id.removePrefix("youtube:").removePrefix("yt:").trim()
    val cover by produceState<AnimatedCover?>(initialValue = null, track.id, track.album, enabled to wifiOnly) {
        if (!enabled) {
            value = null
            return@produceState
        }
        // Keep the active cover intact if metadata (such as album) enriches for the same track.
        if (value?.videoId != cleanId) value = null
        repository.observe(track, enabled, wifiOnly).collect { value = it }
    }
    val frameSlot = remember { VideoFrameSlot() }
    val alpha = remember { mutableFloatStateOf(0f) }
    val latestPlaying by rememberUpdatedState(playing)
    var activeSession by remember { mutableStateOf<DesktopVideoFrameSession?>(null) }
    // Keep the video session open across play/pause transitions so pausing freezes on the current frame instead of
    // reverting to the static cover (owner bug #8). Only track/cover changes tear down the decoder.
    LaunchedEffect(cover) {
        frameSlot.clear()
        alpha.floatValue = 0f
        activeSession = null
        val found = cover ?: run {
            withFrameNanos {}
            withFrameNanos {}
            frameSlot.drainRetired()
            return@LaunchedEffect
        }
        val decoder = DesktopVideoDecoders.current
        if (!decoder.available) return@LaunchedEffect
        // Wait for the Full Player open morph to finish before starting Windows Media Foundation hardware DXVA so
        // video decode initialization never contends with Skia Direct3D12 on the landing frame.
        if (ready != null && !ready.value) snapshotFlow { ready.value }.first { it }
        val source = repository.playbackSource(found)
        var opened: DesktopVideoFrameSession? = null
        val session = runCatching {
            decoder.open(
                source = source,
                maxSize = ANIMATED_COVER_MAX_SIZE,
                onFrame = { bitmap ->
                    frameSlot.update(bitmap)
                    alpha.floatValue = 1f
                    if (!latestPlaying) runCatching { opened?.pause() }
                },
                onEnded = { alpha.floatValue = 0f },
                onError = { alpha.floatValue = 0f },
            )
        }.getOrNull() ?: return@LaunchedEffect
        opened = session
        activeSession = session
        try {
            runCatching { session.play() }
            while (true) kotlinx.coroutines.delay(1_000L) // motion: loop — the decoder owns its frame cadence
        } finally {
            activeSession = null
            runCatching { session.close() }
            frameSlot.clear()
            alpha.floatValue = 0f
        }
    }
    LaunchedEffect(activeSession, playing) {
        val session = activeSession ?: return@LaunchedEffect
        if (playing) {
            runCatching { session.play() }
        } else if (frameSlot.frame.value != null) {
            runCatching { session.pause() }
            withFrameNanos {}
            withFrameNanos {}
            frameSlot.drainRetired()
        }
    }
    return AnimatedCoverView(cover, frameSlot.frame, alpha)
}

/**
 * Process-wide animated cover cache at `DesktopPaths.root/animated-artwork-v1`. Host commands, Settings and the Full
 * Player all reach the same instance, so a clear or an account deletion empties what the player reads.
 */
internal object DesktopAnimatedArtwork {
    private val lock = Any()
    private var currentRoot: String? = null
    private var current: AnimatedArtworkRepository? = null

    fun repository(): AnimatedArtworkRepository = synchronized(lock) {
        val root = File(DesktopPaths.root, ANIMATED_ARTWORK_DIR)
        if (currentRoot != root.path) {
            current = null
            currentRoot = root.path
        }
        current ?: AnimatedArtworkRepository(cache = AnimatedArtworkCache(root)).also { current = it }
    }

    fun usedBytes(): Long = runCatching { repository().cache.usedBytes() }.getOrDefault(0L)

    fun pruneIfDue() {
        runCatching { repository().cache.pruneIfDue() }
    }

    /** Clears every cached cover and index row (Settings → Storage → Animated covers). */
    fun clear() {
        runCatching { repository().clearAll() }
    }

    /** Account deletion / storage clear removes the directory too. */
    fun wipe() {
        synchronized(lock) { current?.wipe(); current = null }
        runCatching { File(DesktopPaths.root, ANIMATED_ARTWORK_DIR).deleteRecursively() }
    }

    /**
     * Wipes the cache under a specific host directory (a test's temporary root, or the production root). The host's
     * account-deletion path uses this so a test cannot delete the owner's real cache through [DesktopPaths.root].
     */
    fun clearFor(root: File) {
        synchronized(lock) {
            if (currentRoot == root.path) {
                runCatching { current?.wipe() }
                current = null
            }
        }
        runCatching { root.deleteRecursively() }
    }
}

/**
 * The one file an HLS cover's H.264 variant (up to [maxHeight]) is cut from, when its init segment and every segment
 * are byte ranges of the same file; null for any other playlist. HEVC variants are skipped: Windows may lack its decoder.
 */
internal suspend fun singleFileHlsMedia(url: String, http: AnimatedArtworkHttp, maxHeight: Int = ANIMATED_HLS_MAX_HEIGHT): String? {
    val master = URI(url)
    val masterText = http.getText(url) ?: return null
    val variant = pickH264Variant(master, masterText, maxHeight) ?: return null
    if (!isAllowedAnimatedArtworkUri(variant)) return null
    val mediaText = if (variant == master) masterText else http.getText(variant.toString()) ?: return null
    return singleFileOf(variant, mediaText)?.toString()
}

internal fun pickH264Variant(base: URI, text: String, maxHeight: Int): URI? {
    val lines = text.lines().map(String::trim)
    if (lines.firstOrNull()?.startsWith("#EXTM3U") != true) return null
    if (lines.any { it.startsWith("#EXTINF") }) return base
    data class Variant(val uri: URI, val height: Int, val bandwidth: Long)
    val variants = lines.mapIndexedNotNull { index, line ->
        if (!line.startsWith("#EXT-X-STREAM-INF:")) return@mapIndexedNotNull null
        val codecs = Regex("CODECS=\"([^\"]*)\"").find(line)?.groupValues?.get(1).orEmpty()
        if (!codecs.startsWith("avc1")) return@mapIndexedNotNull null
        val height = Regex("RESOLUTION=\\d+x(\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapIndexedNotNull null
        val bandwidth = Regex("(?<![-_A-Z])BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: Long.MAX_VALUE
        val target = lines.drop(index + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return@mapIndexedNotNull null
        runCatching { Variant(base.resolve(target), height, bandwidth) }.getOrNull()
    }
    val fitting = variants.filter { it.height <= maxHeight }
    return (fitting.maxWithOrNull(compareBy<Variant>({ it.height }, { -it.bandwidth })) ?: variants.minByOrNull { it.height })?.uri
}

internal fun singleFileOf(base: URI, mediaText: String): URI? {
    val lines = mediaText.lines().map(String::trim)
    if (lines.firstOrNull()?.startsWith("#EXTM3U") != true) return null
    val files = mutableSetOf<String>()
    lines.firstOrNull { it.startsWith("#EXT-X-MAP:") }?.let { map ->
        Regex("URI=\"([^\"]+)\"").find(map)?.groupValues?.get(1)?.let(files::add) ?: return null
    }
    var expectSegment = false
    for (line in lines) when {
        line.startsWith("#EXTINF") -> expectSegment = true
        line.isNotEmpty() && !line.startsWith("#") && expectSegment -> { files += line; expectSegment = false }
    }
    if (files.size != 1 || lines.none { it.startsWith("#EXT-X-ENDLIST") }) return null
    return runCatching { base.resolve(files.single()) }.getOrNull()
}

internal const val ANIMATED_HLS_MAX_HEIGHT = 1080
/** Sharp on 1080p/1440p player cover surfaces while nearly halving per-frame BGRA bandwidth vs 1080x1080. */
internal const val ANIMATED_COVER_MAX_SIZE = 800
