package com.musicglass.personal

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.inspector.MediaExtractorCompat
import java.nio.ByteOrder

/** How much of a song's end and start Automix reads. */
internal const val ANALYSIS_TAIL_MS = 45_000L
internal const val ANALYSIS_HEAD_MS = 30_000L
/**
 * Research report 31 Oct, 1.7: a song on the phone (a download or a file) has its last 64 s read, 32 bars at 120 BPM, so
 * a phrase can be seen whole. A stream's cached tail stays at [ANALYSIS_TAIL_MS]. About 40 % more decoding and beat
 * model time, on these songs only.
 */
internal const val ANALYSIS_LOCAL_TAIL_MS = 64_000L

/** A tail kept from before 1.7: a song on the phone whose stored tail is the old 45 s one is read again. */
internal fun shortLocalTail(tail: TrackEnvelope): Boolean =
    tail.durationMs - tail.startMs < ANALYSIS_LOCAL_TAIL_MS - 2_000 && tail.startMs > 0
/** The start of a cached stream that must be there: the container's header and index sit in it. */
internal const val CACHED_HEAD_BYTES = 256L * 1024

/** How many of a cached stream's last bytes hold its tail: the tail's share of the length, with a quarter more for a variable bitrate. */
internal fun cachedTailBytes(length: Long, durationMs: Long): Long =
    (length.toDouble() * minOf(1.0, (ANALYSIS_TAIL_MS * 1.25 + 2_000) / durationMs)).toLong().coerceIn(1, length)
/** How many of a cached stream's first bytes hold its head: as for the tail, at least the container's header. */
internal fun cachedHeadBytes(length: Long, durationMs: Long): Long =
    maxOf(CACHED_HEAD_BYTES, (length.toDouble() * minOf(1.0, (ANALYSIS_HEAD_MS * 1.25 + 2_000) / durationMs)).toLong()).coerceIn(1, length)
/** Kept back from the start of a cached run, for a variable bitrate and the extractor landing on the cluster before. */
internal const val CACHED_RUN_MARGIN_MS = 3_000L
/**
 * Automix plan 2.1: a stream that has never played to its end has its head read from the unbroken run of cached bytes
 * from its start (the preload's), at most this much, once the run holds at least [CACHED_HEAD_BYTES].
 */
internal const val CACHED_PREFIX_MAX_BYTES = 2L * 1024 * 1024
/** 2.1: a head read from a prefix is used when it covers this much; its beats only from [PARTIAL_HEAD_BEATS_MS]. */
internal const val PARTIAL_HEAD_MIN_MS = 8_000L
internal const val PARTIAL_HEAD_BEATS_MS = 12_000L

/** 2.1: how many bytes from 0 the cached spans ([position] to [position] + [length], in order) hold without a gap. */
internal fun cachedPrefixBytes(spans: List<Pair<Long, Long>>): Long {
    var end = 0L
    for ((position, length) in spans.sortedBy { it.first }) { if (position > end) break; end = maxOf(end, position + length) }
    return end
}

/**
 * 2.1: a head decoded from a prefix, as the planner may use it: none under [PARTIAL_HEAD_MIN_MS] of sound, and without
 * its beats under [PARTIAL_HEAD_BEATS_MS] (the trackers need the context); the entry and the intro skip always.
 */
internal fun partialHead(envelope: TrackEnvelope): TrackEnvelope? {
    val ms = envelope.loudnessDb.size.toLong() * ENVELOPE_BLOCK_MS
    return when {
        ms < PARTIAL_HEAD_MIN_MS -> null
        ms < PARTIAL_HEAD_BEATS_MS -> TrackEnvelope(envelope.startMs, envelope.loudnessDb, envelope.lowDb, envelope.durationMs, null, envelope.kDb, envelope.key, envelope.vocalDb, envelope.peakDb)
        else -> envelope
    }
}

/**
 * 2.1: whether a prefix of [bytes] is worth decoding, after one of [lastBytes] (null: none yet) gave [coveredMs] of
 * head: once the preload has grown by a quarter, until the head is whole.
 */
internal fun partialHeadDue(bytes: Long, lastBytes: Long?, coveredMs: Long?): Boolean = bytes >= CACHED_HEAD_BYTES &&
    (lastBytes == null || bytes >= lastBytes + lastBytes / 4 && (coveredMs ?: 0) < ANALYSIS_HEAD_MS - 1_000)

/** The shortest cached tail worth reading: less, and the end is left to Path B. */
internal const val CACHED_TAIL_MIN_MS = 10_000L

/**
 * How much of a stream's end can be read from a cached run of bytes that starts at [runFrom] and reaches the end:
 * up to [ANALYSIS_TAIL_MS]. A seek into the last minute leaves the run shorter, and the tail with it.
 */
internal fun cachedTailMs(length: Long, runFrom: Long, durationMs: Long): Long =
    if (length <= 0 || durationMs <= 0) 0
    else minOf(ANALYSIS_TAIL_MS, (durationMs.toDouble() * (length - runFrom) / length).toLong() - CACHED_RUN_MARGIN_MS).coerceAtLeast(0)

/**
 * Automix stage 1: reads a stretch of a song the phone holds (a download, or a file on the device) as loudness. The
 * file is decoded on the caller's thread with the platform's decoder; nothing is sent anywhere. A stream is read only
 * from Riff's audio cache, once all of it is there (Feature 9, Path A for streams); nothing is fetched for it. Until
 * then, and for streams the cache does not keep, the blend falls back to the plain crossfade, with the bass swap.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal object TrackAnalysis {
    /** The file or content address a [item] plays from on this phone, or null when it streams. */
    fun localSource(context: Context, item: MediaItem): Uri? {
        if (item.mediaId.startsWith("local:")) return item.localConfiguration?.uri
        if (!item.mediaId.startsWith("yt:")) return null
        val store = OfflineMusicStore.get(context)
        return store.audio(store.currentScope, item.mediaId.removePrefix("yt:"))?.let(Uri::fromFile)
    }

    /**
     * A streamed [item]'s bytes in Riff's audio cache, when its start (the container's header) is there and an unbroken
     * run reaches its end, long enough for [CACHED_TAIL_MIN_MS] of tail. A seek ahead leaves a hole before that run,
     * which is never read. The cache learns a stream's length when its download reaches the end. Null for a song not
     * streamed or not cached that far.
     */
    fun cachedSource(context: Context, item: MediaItem, durationMs: Long): CachedTail? {
        val key = item.localConfiguration?.customCacheKey ?: return null
        val cache = MusicDiskCache.get(context)
        val state = cachedState(cache, key, durationMs)
        if (!(state.known && state.head && state.tail)) return null
        val tailFrom = maxOf(state.runFrom, state.length - cachedTailBytes(state.length, durationMs))
        return CachedTail(CachedBytes.copy(cache, key, state.length, minOf(state.length, CACHED_HEAD_BYTES), state.length - tailFrom), state.tailMs)
    }

    /**
     * A streamed [item]'s start in Riff's audio cache, for its head: when the cache knows its length (so it has played
     * to the end) and holds an unbroken run from the start long enough for [ANALYSIS_HEAD_MS]. The analysis is kept
     * (`AnalysisStore`), so the next time the song comes up next its start is known. Null otherwise; nothing is fetched.
     */
    fun cachedHead(context: Context, item: MediaItem, durationMs: Long): CachedTail? {
        val key = item.localConfiguration?.customCacheKey ?: return null
        val cache = MusicDiskCache.get(context)
        val state = cachedState(cache, key, durationMs)
        if (!(state.known && state.tail)) return null
        val headBytes = cachedHeadBytes(state.length, durationMs)
        if (!cache.isCached(key, 0, headBytes)) return null
        val tailFrom = maxOf(state.runFrom, state.length - cachedTailBytes(state.length, durationMs), headBytes)
        // The tail too, where a container keeps its index at the end.
        return CachedTail(CachedBytes.copy(cache, key, state.length, headBytes, state.length - tailFrom), ANALYSIS_HEAD_MS)
    }

    /** Automix plan 2.1: how much of a streamed [item]'s start the cache holds without a gap, up to [CACHED_PREFIX_MAX_BYTES]. */
    fun cachedPrefixBytes(context: Context, item: MediaItem): Long {
        val key = item.localConfiguration?.customCacheKey ?: return 0
        return minOf(CACHED_PREFIX_MAX_BYTES, cachedPrefixBytes(MusicDiskCache.get(context).getCachedSpans(key).map { it.position to it.length }))
    }

    /**
     * Automix plan 2.1: the first [bytes] of a streamed [item] (see [cachedPrefixBytes]), copied as a file that ends
     * there, for its head before it has played to its end. Decoded with `partial`, it gives as much as is there.
     */
    fun cachedPrefix(context: Context, item: MediaItem, bytes: Long): CachedTail? {
        val key = item.localConfiguration?.customCacheKey ?: return null
        if (bytes < CACHED_HEAD_BYTES) return null
        return CachedTail(CachedBytes.prefix(MusicDiskCache.get(context), key, bytes), ANALYSIS_HEAD_MS)
    }

    /** What the cache holds of a stream: whether it knows the length, and has the start and the tail. For the event log. */
    fun cachedState(context: Context, item: MediaItem, durationMs: Long): CachedState? =
        item.localConfiguration?.customCacheKey?.let { cachedState(MusicDiskCache.get(context), it, durationMs) }

    private fun cachedState(cache: Cache, key: String, durationMs: Long): CachedState {
        val length = ContentMetadata.getContentLength(cache.getContentMetadata(key))
        if (length <= 0 || durationMs <= 0) return CachedState(length, false, cache.isCached(key, 0, CACHED_HEAD_BYTES), length, 0)
        // Where the unbroken run of cached bytes that reaches the end begins.
        var runFrom = length
        for (span in cache.getCachedSpans(key).descendingSet()) {
            if (span.position + span.length < runFrom) break
            runFrom = minOf(runFrom, span.position)
        }
        return CachedState(length, true, cache.isCached(key, 0, minOf(length, CACHED_HEAD_BYTES)), runFrom, cachedTailMs(length, runFrom, durationMs))
    }

    /**
     * The envelope of [lengthMs] from [fromMs] (negative: that far before the end), or null when it cannot be read.
     * [beatModel]: the beats are the model's (Automix only, owner 31 Oct); otherwise stage 2's light tracker's.
     * [beats]: false where nothing reads them (Automix plan 1.8): no onsets and no tracker run at all.
     */
    fun envelope(context: Context, source: Uri, fromMs: Long, lengthMs: Long, beatModel: Boolean, beats: Boolean = true, mediaId: String? = null): TrackEnvelope? =
        envelope({ PlatformDemuxer(MediaExtractor().also { it.setDataSource(context, source, null) }) }, fromMs, lengthMs, null,
            if (beatModel) Edition.beatAnalysis(context) else null, beats, vocals = vocalsFor(context, mediaId))

    /** Automix plan 2.6: [mediaId]'s vocal reader for a window, when the edition has one. */
    private fun vocalsFor(context: Context, mediaId: String?): ((Int, Int, Long) -> VocalReader?)? =
        mediaId?.let { id -> { rate, channels, startMs -> Edition.vocalReader(context, id, rate, channels, startMs) } }

    /**
     * A cached stream's tail. Read with Media3's extractor, which goes to the tail by the container's index; the
     * platform's reads a WebM file's clusters from the start, into the part that was never cached. [knownDurationMs]
     * stands in for a container that does not say its length. [partial]: the bytes end early (2.1's prefix), and what
     * decoded before they did is kept.
     */
    fun envelope(context: Context, cached: CachedTail, knownDurationMs: Long?, head: Boolean = false, beatModel: Boolean, beats: Boolean = true,
                 partial: Boolean = false, mediaId: String? = null): TrackEnvelope? = cached.source.use { bytes ->
        envelope({ Media3Demuxer(MediaExtractorCompat(context).also { it.setDataSource(bytes) }) }, if (head) 0 else -cached.tailMs, cached.tailMs, knownDurationMs,
            if (beatModel) Edition.beatAnalysis(context) else null, beats, partial, vocalsFor(context, mediaId))
    }

    /**
     * Feature 18 (Riff+): [lengthMs] of a song on the phone, from [atShare] of its length (0 to 1), decoded and handed to
     * the [sink] made for its rate, channels and start. The song's length, or null when nothing could be decoded.
     */
    fun window(context: Context, source: Uri, atShare: Double, lengthMs: Long, sink: (rate: Int, channels: Int, startMs: Long) -> PcmSink): Long? =
        decode({ PlatformDemuxer(MediaExtractor().also { it.setDataSource(context, source, null) }) },
            { duration -> (duration * atShare.coerceIn(0.0, 1.0)).toLong().coerceAtMost((duration - lengthMs).coerceAtLeast(0)) }, lengthMs, null, makeSink = sink)

    /**
     * Automix plan 4.4 (Riff+): [lengthMs] from [fromMs] of a song on the phone, decoded into the [sink] made for its
     * rate, channels and start. The song's length, or null when nothing could be decoded.
     */
    fun span(context: Context, source: Uri, fromMs: Long, lengthMs: Long, sink: (rate: Int, channels: Int, startMs: Long) -> PcmSink): Long? =
        decode({ PlatformDemuxer(MediaExtractor().also { it.setDataSource(context, source, null) }) }, { fromMs }, lengthMs, null, makeSink = sink)

    /** The same from a stream's bytes in the cache ([cachedSource], [cachedHead] or, [partial], [cachedPrefix]). */
    fun span(context: Context, cached: CachedTail, knownDurationMs: Long?, fromMs: Long, lengthMs: Long, partial: Boolean,
             sink: (rate: Int, channels: Int, startMs: Long) -> PcmSink): Long? = cached.source.use { bytes ->
        decode({ Media3Demuxer(MediaExtractorCompat(context).also { it.setDataSource(bytes) }) }, { fromMs }, lengthMs, knownDurationMs, partial, sink)
    }

    private fun envelope(open: () -> Demuxer, fromMs: Long, lengthMs: Long, knownDurationMs: Long?, model: BeatAnalysis?, beats: Boolean,
                         partial: Boolean = false, vocals: ((Int, Int, Long) -> VocalReader?)? = null): TrackEnvelope? {
        var builder: EnvelopeBuilder? = null
        val duration = decode(open, { duration -> if (fromMs < 0) duration + fromMs else fromMs }, lengthMs, knownDurationMs, partial) { rate, channels, at ->
            EnvelopeBuilder(rate, channels, at, model, beats || model != null, Edition.keyReader(rate, channels), vocals?.invoke(rate, channels, at)).also { builder = it }.let { b -> PcmSink(b::add) }
        } ?: return null
        return builder?.build(duration)
    }

    private fun decode(open: () -> Demuxer, from: (durationMs: Long) -> Long, lengthMs: Long, knownDurationMs: Long?, partial: Boolean = false,
                       makeSink: (rate: Int, channels: Int, startMs: Long) -> PcmSink): Long? {
        var extractor: Demuxer? = null
        var codec: MediaCodec? = null
        var decoded: Long? = null
        try {
            val extractor = open().also { extractor = it }
            val track = (0 until extractor.trackCount).firstOrNull { extractor.format(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: return null
            val format = extractor.format(track); extractor.select(track)
            val durationMs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1_000 else knownDurationMs ?: return null
            val startMs = from(durationMs).coerceIn(0, durationMs)
            val endMs = minOf(durationMs, startMs + lengthMs)
            extractor.seekTo(startMs * 1_000)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            decoder.configure(format, null, null, 0); decoder.start()
            var sink: PcmSink? = null
            val info = MediaCodec.BufferInfo(); var inputDone = false; var samples = ShortArray(0); var turns = 0
            while (true) {
                if (++turns > 200_000) return null // A decoder that never ends its stream.
                if (!inputDone) decoder.dequeueInputBuffer(10_000).takeIf { it >= 0 }?.let { index ->
                    val size = extractor.read(decoder.getInputBuffer(index)!!)
                    if (size < 0 || extractor.sampleTime > endMs * 1_000) { decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                    else { decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0); extractor.advance() }
                }
                val out = decoder.dequeueOutputBuffer(info, 10_000)
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED || out < 0) continue
                val atMs = info.presentationTimeUs / 1_000
                if (info.size > 0 && atMs >= startMs) {
                    val output = decoder.outputFormat
                    if (output.containsKey(MediaFormat.KEY_PCM_ENCODING) && output.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT) return null
                    val b = sink ?: makeSink(output.getInteger(MediaFormat.KEY_SAMPLE_RATE), output.getInteger(MediaFormat.KEY_CHANNEL_COUNT), atMs).also { sink = it; decoded = durationMs }
                    val shorts = decoder.getOutputBuffer(out)!!.apply { position(info.offset); limit(info.offset + info.size) }.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    if (samples.size < shorts.remaining()) samples = ShortArray(shorts.remaining())
                    val count = shorts.remaining(); shorts.get(samples, 0, count); b.add(samples, count)
                }
                decoder.releaseOutputBuffer(out, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            return if (sink != null) durationMs else null
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) {
            // A file the platform cannot decode is a song without a smart blend; a prefix (2.1) keeps what it had.
            return if (partial) decoded else null
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }; runCatching { extractor?.release() }
        }
    }
}

/** Decoded 16-bit PCM, interleaved, handed over a piece at a time. */
internal fun interface PcmSink { fun add(samples: ShortArray, count: Int) }

/** The few calls an envelope makes of an extractor: the platform's for a file, Media3's for a cached stream. */
private interface Demuxer {
    val trackCount: Int
    val sampleTime: Long
    fun format(track: Int): MediaFormat
    fun select(track: Int)
    /** To the sync sample at or before [us]. */
    fun seekTo(us: Long)
    fun read(buffer: java.nio.ByteBuffer): Int
    fun advance()
    fun release()
}

private class PlatformDemuxer(private val e: MediaExtractor) : Demuxer {
    override val trackCount get() = e.trackCount
    override val sampleTime get() = e.sampleTime
    override fun format(track: Int): MediaFormat = e.getTrackFormat(track)
    override fun select(track: Int) = e.selectTrack(track)
    override fun seekTo(us: Long) = e.seekTo(us, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    override fun read(buffer: java.nio.ByteBuffer) = e.readSampleData(buffer, 0)
    override fun advance() { e.advance() }
    override fun release() = e.release()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private class Media3Demuxer(private val e: MediaExtractorCompat) : Demuxer {
    override val trackCount get() = e.trackCount
    override val sampleTime get() = e.sampleTime
    override fun format(track: Int): MediaFormat = e.getTrackFormat(track)
    override fun select(track: Int) = e.selectTrack(track)
    override fun seekTo(us: Long) = e.seekTo(us, MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC)
    override fun read(buffer: java.nio.ByteBuffer) = e.readSampleData(buffer, 0)
    override fun advance() { e.advance() }
    override fun release() = e.release()
}

internal class CachedState(val length: Long, val known: Boolean, val head: Boolean, val runFrom: Long, val tailMs: Long) {
    val tail get() = tailMs >= CACHED_TAIL_MIN_MS
}

/** A cached stream ready to read, and how much of its end can be: up to [ANALYSIS_TAIL_MS]. */
internal class CachedTail(val source: MediaDataSource, val tailMs: Long)

/**
 * A cached stream's start and tail, copied into memory in two reads, as the platform extractor reads them. The
 * extractor reads in many small jumps; reading each from the cache took tens of seconds on the phone. A read in
 * the part not copied is an error, so the song is left to Path B; nothing is ever fetched.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private class CachedBytes(private val length: Long, private val head: ByteArray, private val tailFrom: Long, private val tail: ByteArray) : MediaDataSource() {
    companion object {
        /** Automix plan 2.1: the first [bytes] of a stream, as a file that ends there. */
        fun prefix(cache: Cache, key: String, bytes: Long): CachedBytes = copy(cache, key, bytes, bytes, 0)
        fun copy(cache: Cache, key: String, length: Long, headBytes: Long, tailBytes: Long): CachedBytes {
            fun read(from: Long, size: Long): ByteArray {
                if (size <= 0) return ByteArray(0)
                val source = CacheDataSource(cache, null)
                val out = ByteArray(size.toInt())
                source.open(DataSpec.Builder().setUri(Uri.EMPTY).setKey(key).setPosition(from).setLength(size).build())
                try {
                    var done = 0
                    while (done < out.size) { val n = source.read(out, done, out.size - done); if (n < 0) break; done += n }
                    if (done < out.size) throw java.io.IOException("cache ended early")
                } finally { source.close() }
                return out
            }
            val tailFrom = maxOf(length - tailBytes, headBytes)
            return CachedBytes(length, read(0, headBytes), tailFrom, read(tailFrom, length - tailFrom))
        }
    }

    override fun getSize() = length

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= length) return -1
        val (part, at) = when {
            position < head.size -> head to position.toInt()
            position >= tailFrom -> tail to (position - tailFrom).toInt()
            else -> throw java.io.IOException("not cached")
        }
        val n = minOf(size, part.size - at)
        System.arraycopy(part, at, buffer, offset, n)
        return n
    }

    override fun close() = Unit
}
