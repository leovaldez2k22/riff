package com.musicglass.personal

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

// Cache reduction, stage 4b (owner, 19 November; option A, 22 November): no 15-minute limit on loading ahead. The
// player's memory buffer keeps its limits (RIFF_AHEAD_MAX_MS, RIFF_AHEAD_BYTES). A long song is read from the cache in
// pieces, so the player's cache lock covers one piece instead of everything to the song's end (Media3 1.11 locks the
// range a reader writes), and once the memory buffer is full a writer fetches the rest of the song into the cache.

/** A song this long or longer may outrun the memory buffer: it is read in pieces and its rest is fetched to disk. */
internal const val LONG_SONG_MS = RIFF_AHEAD_MAX_MS - 60_000L
/** The most of a long song one cache read locks (1 MB ≈ 50 s of audio, so even 16–20 min tracks fetch their tail). */
internal const val LONG_SONG_PIECE_BYTES = 1L * 1024 * 1024
/** How far the writer steps past a range the player holds. */
private const val LOCKED_STEP_BYTES = 256L * 1024

/** Whether a song is read in pieces: one the audio cache keeps (never a video or a live stream), of [LONG_SONG_MS] or more. */
internal fun longSongPieces(cacheKey: String?, durationMs: Long?): Boolean = cacheKey != null && (durationMs ?: 0) >= LONG_SONG_MS

/** Whether the playing long song's rest is fetched now: it plays, whole songs are allowed (stage 4), and memory is full. */
internal fun longSongFetchWanted(offered: Boolean, playing: Boolean, dataSaver: Boolean, metered: Boolean): Boolean =
    offered && playing && wholeSongAllowed(dataSaver, metered)

/**
 * Reads [inner] (a cache reader) in bounded pieces of [piece] bytes, opening the next where one ends. A piece that ends
 * early is the song's end (the cache reader stores the length then); [knownLength], when the stream has one, keeps the
 * last piece inside the song.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal class PieceReads(private val inner: DataSource, private val piece: Long, private val knownLength: () -> Long?) : DataSource {
    private var spec: DataSpec? = null
    private var position = 0L
    private var end = C.LENGTH_UNSET.toLong()
    private var pieceLeft = 0L
    private var open = false
    private var ended = false

    override fun addTransferListener(transferListener: TransferListener) = inner.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec; position = dataSpec.position; ended = false
        end = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.position + dataSpec.length else knownLength()?.takeIf { it > 0 } ?: C.LENGTH_UNSET.toLong()
        if (end != C.LENGTH_UNSET.toLong() && position > end) throw DataSourceException(androidx.media3.common.PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        openPiece()
        return if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else if (end != C.LENGTH_UNSET.toLong()) end - position else C.LENGTH_UNSET.toLong()
    }

    private fun openPiece() {
        val want = if (end == C.LENGTH_UNSET.toLong()) piece else minOf(piece, end - position)
        if (want <= 0) { ended = true; return }
        inner.open(checkNotNull(spec).buildUpon().setPosition(position).setLength(want).build())
        open = true; pieceLeft = want
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (true) {
            if (ended) return C.RESULT_END_OF_INPUT
            val n = inner.read(buffer, offset, minOf(length.toLong(), pieceLeft).toInt())
            if (n != C.RESULT_END_OF_INPUT) { position += n; pieceLeft -= n; if (pieceLeft > 0) return n }
            // The piece is done: read whole, the next one follows; ended early, that was the song's end.
            val whole = pieceLeft == 0L
            inner.close(); open = false
            if (!whole) { ended = true; return if (n == C.RESULT_END_OF_INPUT) C.RESULT_END_OF_INPUT else n }
            try { openPiece() } catch (e: DataSourceException) { if (DataSourceException.isCausedByPositionOutOfRange(e)) ended = true else throw e }
            if (n != C.RESULT_END_OF_INPUT) return n
        }
    }

    override fun getUri(): Uri? = inner.uri ?: spec?.uri
    override fun getResponseHeaders(): Map<String, List<String>> = inner.responseHeaders
    override fun close() { if (open) { open = false; inner.close() }; spec = null }
}

/**
 * Writes a long song's rest into [cache] from [from], skipping what is cached and stepping past what another reader
 * (the player) holds, so it never waits on the player's lock or downloads a piece the player is writing. Stops at the
 * song's end, or when [cancelled]. Returns the bytes it wrote. Blocking: call on a background thread.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun fetchRest(cache: Cache, key: String, reader: () -> DataSource, spec: DataSpec, knownLength: Long?, cancelled: () -> Boolean,
    from: Long = 0): Long {
    var position = from
    var wrote = 0L
    var lockedSteps = 0
    val buffer = ByteArray(64 * 1024)
    fun length() = knownLength?.takeIf { it > 0 } ?: ContentMetadata.getContentLength(cache.getContentMetadata(key)).takeIf { it > 0 }
    while (!cancelled()) {
        val total = length()
        if (total != null && position >= total) break
        val window = if (total == null) LONG_SONG_PIECE_BYTES else minOf(LONG_SONG_PIECE_BYTES, total - position)
        val cached = cache.getCachedLength(key, position, window)
        if (cached > 0) { position += cached; continue }
        val hole = -cached
        // A hole another reader holds is its to fill: step on and look again.
        val probe = cache.startReadWriteNonBlocking(key, position, hole)
        if (probe == null) {
            // The player's piece is at most LONG_SONG_PIECE_BYTES; much more held means an open-ended reader, so give up.
            if (++lockedSteps > 4 * LONG_SONG_PIECE_BYTES / LOCKED_STEP_BYTES) break
            position += minOf(hole, LOCKED_STEP_BYTES); continue
        }
        lockedSteps = 0
        if (probe.isCached) { position += probe.length.coerceAtLeast(1); continue }
        cache.releaseHoleSpan(probe)
        val source = reader()
        var read = 0L
        try {
            source.open(spec.buildUpon().setPosition(position).setLength(hole).build())
            while (!cancelled()) { val n = source.read(buffer, 0, buffer.size); if (n == C.RESULT_END_OF_INPUT) break; read += n }
        } catch (e: DataSourceException) {
            if (!DataSourceException.isCausedByPositionOutOfRange(e)) throw e
        } finally { runCatching { source.close() } }
        position += read; wrote += read
        // A hole read short is the song's end (the cache reader stored the length), unless it was stopped.
        if (read < hole && !cancelled()) break
    }
    return wrote
}

/**
 * One fetch at a time, for the playing song. [PlaybackSources] says which long songs it reads in pieces ([reads]); the
 * service calls [follow] on each player event and its five-second tick. A new song, Data saver or a metered network
 * stops the fetch; a pause does not start one.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal class LongSongFetch(private val scope: CoroutineScope, private val cache: () -> Cache, private val log: (String) -> Unit,
    private val dataSaver: () -> Boolean, private val metered: () -> Boolean) {
    private class Offer(val factory: CacheDataSource.Factory, val spec: DataSpec, val key: String, val length: Long?)
    private val offers = object : LinkedHashMap<String, Offer>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Offer>?) = size > 6
    }
    private var entry: String? = null
    private var entryAtMs = 0L
    /** The running fetch's stop flag; each fetch has its own, so a stopped one never resumes. */
    private var running: java.util.concurrent.atomic.AtomicBoolean? = null
    private val started get() = running != null

    /** The data source for an audio stream the cache keeps: in pieces when the song is long, and offered for a fetch. Any thread. */
    fun reads(item: MediaItem, factory: CacheDataSource.Factory, knownLength: Long?): DataSource.Factory {
        val uri = item.localConfiguration?.uri
        val key = item.localConfiguration?.customCacheKey
        if (uri == null || !longSongPieces(key, item.mediaMetadata.durationMs)) return factory
        val length = knownLength?.takeIf { it > 0 }
        synchronized(offers) { offers[item.entryId()] = Offer(factory, DataSpec.Builder().setUri(uri).setKey(key).build(), key!!, length) }
        return DataSource.Factory { PieceReads(factory.createDataSource(), LONG_SONG_PIECE_BYTES) { length } }
    }

    /** Main thread. */
    fun follow(player: Player) {
        val now = player.currentMediaItem?.entryId()?.takeIf(String::isNotEmpty)
        if (now != entry) { stop(); entry = now; entryAtMs = android.os.SystemClock.elapsedRealtime() }
        val offer = now?.let { synchronized(offers) { offers[it] } }
        if (!longSongFetchWanted(offer != null, player.isPlaying || started, dataSaver(), metered())) { stop(); return }
        if (started || WholeSongLoadControl.memoryFullAtMs < entryAtMs) return
        start(checkNotNull(offer))
    }

    private fun start(offer: Offer) {
        val stopped = java.util.concurrent.atomic.AtomicBoolean(false)
        running = stopped
        val began = android.os.SystemClock.elapsedRealtime()
        scope.launch(Dispatchers.IO) {
            val thread = android.os.Process.myTid()
            val priority = android.os.Process.getThreadPriority(thread)
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            var wrote = 0L
            val result = try {
                wrote = fetchRest(cache(), offer.key, offer.factory::createDataSource, offer.spec, offer.length, stopped::get)
                if (stopped.get()) "stopped" else "whole"
            } catch (_: Exception) { if (stopped.get()) "stopped" else "failed" }
            finally { android.os.Process.setThreadPriority(priority) }
            log("long_song_fetch result=$result mb=${"%.1f".format(java.util.Locale.ROOT, wrote / 1_048_576.0)} ms=${android.os.SystemClock.elapsedRealtime() - began}")
        }
    }

    fun stop() { running?.set(true); running = null }
}
