package com.musicglass.desktop

import com.metrolist.innertubex.sabr.SabrChunk
import java.io.ByteArrayOutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

/**
 * Owner's bug round, 10 December 2026 (FP3): a picture YouTube offers only as H.264 MP4 (most podcast episodes have no
 * WebM copy) gave Media Foundation's URL reader no frame at all, so Watch showed the storyboard's stills. The same
 * fragmented MP4 does decode one segment at a time from memory, as a live station's picture already is: such a picture
 * comes as its segments, each with its init segment and its start on the video's timeline.
 */
internal class TimedSegment(val startMs: Long, val durationMs: Long, val bytes: ByteArray)

/** A picture's segments from a position on: the next one, or null when none came within the wait. */
internal interface SegmentFeed : AutoCloseable {
    fun next(waitMs: Long): TimedSegment?
    /** Fetches again from [positionMs]: a seek, or a decoder that fell behind the sound. */
    fun restart(positionMs: Long)
}

/**
 * The SABR picture as whole segments. [chunks] opens the download at a position; its chunks are joined per segment
 * (by sequence number) after the init segment. Only a few finished segments wait at once: the download itself is paced
 * by the sound's position, which the caller hands to the SABR stream.
 */
internal class SabrSegmentFeed(
    private val chunks: (startMs: Long) -> Flow<SabrChunk>,
    startMs: Long,
    /** How one segment is made readable: MP4 fragments become plain MP4s; WebM clusters follow their header as they are. */
    private val wrap: (init: ByteArray, media: ByteArray) -> ByteArray? = ::plainMp4,
    private val retryMs: Long = 1_000L,
) : SegmentFeed {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ready = LinkedBlockingQueue<Pair<Long, TimedSegment>>(FEED_READY_SEGMENTS)
    private val generation = AtomicLong()
    @Volatile private var job: Job? = null
    @Volatile private var closed = false

    init { start(startMs.coerceAtLeast(0L)) }

    private fun start(from: Long) {
        val run = generation.incrementAndGet()
        job?.cancel()
        ready.clear()
        job = scope.launch {
            val init = ByteArrayOutputStream()
            var media = ByteArrayOutputStream()
            var sequence: Int? = null
            var segmentStart = from
            var segmentLength = 0L
            var tries = 0
            suspend fun emit() {
                if (media.size() == 0 || init.size() == 0) { media = ByteArrayOutputStream(); return }
                // FP3: each fragment as a plain MP4, which Media Foundation reads; one it cannot is passed over.
                val whole = wrap(init.toByteArray(), media.toByteArray()) ?: run { media = ByteArrayOutputStream(); return }
                val segment = TimedSegment(segmentStart.coerceAtLeast(0L), segmentLength, whole)
                media = ByteArrayOutputStream()
                runInterruptible {
                    while (!closed && generation.get() == run && !ready.offer(run to segment, FEED_POLL_MS, TimeUnit.MILLISECONDS)) Unit
                }
                tries = 0
            }
            // Desktop list N8 (23 December 2026): a broken download used to end the picture for good. It is asked for again
            // from the first piece not handed over, waiting longer each time, until it has failed FEED_TRIES times in a row.
            var at = from
            while (true) try {
                chunks(at).collect { chunk ->
                    if (generation.get() != run) throw CancellationException()
                    if (chunk.isInitialization) {
                        // A new init segment after media (a format change) starts the next segments afresh.
                        if (media.size() > 0) { emit(); init.reset() }
                        init.write(chunk.data)
                        return@collect
                    }
                    val key = chunk.sequenceNumber
                    if (key == null || key != sequence) {
                        emit()
                        sequence = key
                        segmentStart = chunk.startMs ?: (segmentStart + segmentLength)
                        segmentLength = chunk.durationMs ?: 0L
                    }
                    media.write(chunk.data)
                }
                emit()
                break
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: Throwable) {
                System.err.println("RIFF_VIDEO_SEGMENTS_FAILED ${error.javaClass.simpleName}: ${error.message?.take(200)}")
                if (++tries > FEED_TRIES) break
                at = if (media.size() > 0) segmentStart else segmentStart + segmentLength
                init.reset(); media = ByteArrayOutputStream(); sequence = null
                segmentStart = at; segmentLength = 0L
                delay((retryMs shl (tries - 1).coerceAtMost(4)).coerceAtMost(FEED_RETRY_MAX_MS))
            }
        }
    }

    override fun next(waitMs: Long): TimedSegment? {
        val deadline = System.nanoTime() + waitMs * 1_000_000L
        while (!closed) {
            val left = (deadline - System.nanoTime()) / 1_000_000L
            if (left <= 0L) return null
            val (run, segment) = ready.poll(left, TimeUnit.MILLISECONDS) ?: return null
            if (run == generation.get()) return segment
        }
        return null
    }

    override fun restart(positionMs: Long) { if (!closed) start(positionMs.coerceAtLeast(0L)) }

    override fun close() { closed = true; scope.cancel(); ready.clear() }
}

/**
 * The segments of a [SegmentFeed] as one stream for the synced decoder: each opens from memory, and its frames are
 * placed on the video's timeline from the segment's start. A jump outside the segment being shown fetches again from
 * there; jumps toward a place already being fetched wait for it instead of starting over.
 */
internal class SegmentedVodStream private constructor(
    private val bridge: NativeVideoBridge,
    private val feed: SegmentFeed,
    private val maxSize: Int,
    first: NativeVideoStream,
    segment: TimedSegment,
) : NativeVideoStream {
    override val width: Int = first.width
    override val height: Int = first.height
    override val durationMs: Long = 0L
    @Volatile private var current: NativeVideoStream? = first
    @Volatile private var start = segment.startMs
    @Volatile private var end = segment.startMs + segment.durationMs
    private var firstPts = -1L
    @Volatile private var target: Long? = null
    @Volatile private var skipTo: Long? = null
    @Volatile private var closed = false

    override fun readFrame(): NativeVideoRead {
        if (closed) return NativeVideoRead.Ended
        val playing = current ?: run {
            val next = feed.next(SEGMENT_POLL_MS) ?: return NativeVideoRead.Pending
            // Catching up with the sound: segments that end before it are passed over unopened.
            val ahead = skipTo
            if (ahead != null && next.durationMs > 0L && next.startMs + next.durationMs <= ahead) return NativeVideoRead.Pending
            skipTo = null
            val opened = runCatching { bridge.openSegment(next.bytes, true, maxSize) }.getOrNull() ?: return NativeVideoRead.Pending
            start = next.startMs; end = next.startMs + next.durationMs; firstPts = -1L
            current = opened
            opened
        }
        val read = try { playing.readFrame() } catch (_: VideoDecodeException) { NativeVideoRead.Ended }
        if (read == NativeVideoRead.Ended) {
            runCatching { playing.close() }
            current = null
            return NativeVideoRead.Pending
        }
        if (read !is NativeVideoRead.Frame) return read
        if (firstPts < 0L) firstPts = read.ptsMs
        val pts = start + (read.ptsMs - firstPts)
        target?.let { if (pts >= it - TARGET_SLACK_MS) target = null }
        return read.copy(ptsMs = pts)
    }

    override fun seek(positionMs: Long): Boolean {
        if (closed || positionMs < 0L) return false
        val waiting = target
        if (waiting != null && positionMs >= waiting - TARGET_SLACK_MS && positionMs < waiting + REFETCH_WINDOW_MS) return true
        if (current != null && positionMs >= start && positionMs < maxOf(end, start + TARGET_SLACK_MS)) return true
        // A little ahead (the picture fell behind while a segment came): the segments already on their way are skipped
        // through. Fetching again would only put the picture further behind.
        if (positionMs >= start && positionMs < end + SKIP_AHEAD_MS) {
            skipTo = positionMs
            current?.let { runCatching { it.close() } }
            current = null
            return true
        }
        skipTo = null
        target = positionMs
        feed.restart(positionMs)
        current?.let { runCatching { it.close() } }
        current = null
        return true
    }

    override fun close() {
        closed = true
        current?.let { runCatching { it.close() } }
        current = null
        feed.close()
    }

    companion object {
        /** Waits for the first segment and opens it; null when none comes or none can be read. */
        fun open(bridge: NativeVideoBridge, feed: SegmentFeed, maxSize: Int): NativeVideoStream? {
            val deadline = System.nanoTime() + FIRST_SEGMENT_MS * 1_000_000L
            while (System.nanoTime() < deadline) {
                val segment = feed.next(SEGMENT_POLL_MS) ?: continue
                val first = runCatching { bridge.openSegment(segment.bytes, true, maxSize) }.getOrNull() ?: continue
                return SegmentedVodStream(bridge, feed, maxSize, first, segment)
            }
            return null
        }
    }
}

private const val FEED_READY_SEGMENTS = 3
private const val FEED_POLL_MS = 200L
private const val FEED_TRIES = 20
private const val FEED_RETRY_MAX_MS = 15_000L
private const val SEGMENT_POLL_MS = 250L
private const val FIRST_SEGMENT_MS = 30_000L
private const val TARGET_SLACK_MS = 1_000L
private const val REFETCH_WINDOW_MS = 20_000L
private const val SKIP_AHEAD_MS = 30_000L

/**
 * Owner, 11 December 2026 (episodes' pictures never came): a WebM segment is its header followed by that segment's
 * clusters, which Media Foundation reads from memory, so a WebM picture can start anywhere. The header is rebuilt with
 * only its Info and Tracks under a Segment of unknown size: its SeekHead and Cues point at places in the whole file
 * that a segment from later on does not have.
 */
internal fun webmSegment(init: ByteArray, media: ByteArray): ByteArray? = runCatching {
    if (init.isEmpty() || media.isEmpty()) return null
    val ebml = ebmlElement(init, 0) ?: return null
    if (ebml.id != EBML_HEADER) return null
    val segment = ebmlElement(init, ebml.end) ?: return null
    if (segment.id != EBML_SEGMENT) return null
    val out = java.io.ByteArrayOutputStream()
    out.write(init, 0, ebml.end)
    out.write(byteArrayOf(0x18, 0x53, 0x80.toByte(), 0x67, 0x01, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
    var at = segment.dataStart
    var kept = 0
    while (at < init.size) {
        val child = ebmlElement(init, at) ?: break
        if (child.id == EBML_INFO || child.id == EBML_TRACKS) { out.write(init, at, child.end - at); kept++ }
        if (child.id == EBML_CLUSTER) break
        at = child.end
    }
    if (kept < 2) return null
    out.write(media)
    out.toByteArray()
}.getOrNull()

private class EbmlElement(val id: Long, val dataStart: Int, val end: Int)

/** The element at [at]: its id (with its length marker), where its data starts and where it ends (clipped to the bytes). */
private fun ebmlElement(bytes: ByteArray, at: Int): EbmlElement? {
    fun vint(from: Int, keepMarker: Boolean): Pair<Long, Int>? {
        if (from >= bytes.size) return null
        val first = bytes[from].toInt() and 0xFF
        if (first == 0) return null
        val length = Integer.numberOfLeadingZeros(first) - 23
        if (from + length > bytes.size) return null
        var value = (if (keepMarker) first else first and (0xFF shr length)).toLong()
        for (i in 1 until length) value = (value shl 8) or (bytes[from + i].toLong() and 0xFF)
        val unknown = !keepMarker && value == (1L shl (7 * length)) - 1
        return (if (unknown) -1L else value) to length
    }
    val (id, idLength) = vint(at, true) ?: return null
    val (size, sizeLength) = vint(at + idLength, false) ?: return null
    val dataStart = at + idLength + sizeLength
    val end = if (size < 0 || dataStart + size > bytes.size) bytes.size else (dataStart + size).toInt()
    return EbmlElement(id, dataStart, end)
}

private const val EBML_HEADER = 0x1A45DFA3L
private const val EBML_SEGMENT = 0x18538067L
private const val EBML_INFO = 0x1549A966L
private const val EBML_TRACKS = 0x1654AE6BL
private const val EBML_CLUSTER = 0x1F43B675L
