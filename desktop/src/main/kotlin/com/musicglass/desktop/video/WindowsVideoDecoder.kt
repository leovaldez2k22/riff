package com.musicglass.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.LongByReference
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo

/**
 * T8.5 (G1 = A1): the Windows Media Foundation decoder behind [DesktopVideoDecoders].
 *
 * Frames are decoded by `riff_windows.dll` (`rw_video_*`, see `native/riff-windows/riff_video.cpp`) as top-down BGRA
 * through the video processor MFT, already scaled to [maxSize] by the native side. This class owns one daemon thread per
 * open stream, paces frames to `maxFps`, holds the last picture while paused (no timer runs, so a paused cover costs no
 * CPU) and guarantees the native handle is closed exactly once on [Session.close], end of stream or error.
 *
 * Only a readable local file or an `https://` URL is accepted. The source string goes to the native decoder and nowhere
 * else: it is never logged, stored or quoted in an error.
 */
internal class WindowsVideoDecoder(
    private val bridge: NativeVideoBridge? = WindowsVideoNative.bridge(),
    private val loopLimitMs: Long = SHORT_CLIP_LOOP_MS,
    private val closeJoinMs: Long = CLOSE_JOIN_MS,
) : DesktopVideoFrameDecoder {
    override val available: Boolean get() = bridge?.available == true

    override fun open(
        source: String,
        maxSize: Int,
        maxFps: Int,
        onFrame: (ImageBitmap) -> Unit,
        onEnded: () -> Unit,
        onError: (Throwable) -> Unit,
    ): DesktopVideoFrameSession? {
        val decoder = bridge ?: return null
        if (!decoder.available) return null
        val validated = validateVideoSource(source) ?: return null
        val size = maxSize.coerceIn(MIN_VIDEO_SIZE, MAX_VIDEO_SIZE)
        // Opening runs on the session's own thread: an https handshake must not stall the caller, and Media Foundation
        // wants a multi-threaded apartment, which a UI thread may not be free to give it.
        return Session(
            openStream = { decoder.open(validated, size) },
            maxFps = maxFps.coerceIn(MIN_VIDEO_FPS, MAX_VIDEO_FPS),
            loopLimitMs = loopLimitMs,
            closeJoinMs = closeJoinMs,
            onFrame = onFrame,
            onEnded = onEnded,
            onError = onError,
        )
    }

    override fun openSynced(
        source: String,
        maxSize: Int,
        clock: () -> Long,
        onFrame: (ImageBitmap) -> Unit,
        onEnded: () -> Unit,
        onError: (Throwable) -> Unit,
    ): DesktopVideoFrameSession? {
        val decoder = bridge ?: return null
        if (!decoder.available) return null
        val validated = validateVideoSource(source) ?: return null
        val size = maxSize.coerceIn(MIN_VIDEO_SIZE, MAX_VIDEO_SIZE)
        // A watched picture never loops: it ends with its episode or video.
        return Session(
            openStream = { decoder.open(validated, size) },
            maxFps = MAX_VIDEO_FPS,
            loopLimitMs = 0L,
            closeJoinMs = closeJoinMs,
            onFrame = onFrame,
            onEnded = onEnded,
            onError = onError,
            clock = clock,
        )
    }

    override fun openSegmented(
        feed: () -> SegmentFeed,
        maxSize: Int,
        clock: () -> Long,
        onFrame: (ImageBitmap) -> Unit,
        onEnded: () -> Unit,
        onError: (Throwable) -> Unit,
    ): DesktopVideoFrameSession? {
        val decoder = bridge ?: return null
        if (!decoder.available) return null
        val size = maxSize.coerceIn(MIN_VIDEO_SIZE, MAX_VIDEO_SIZE)
        return Session(
            openStream = { val made = feed(); SegmentedVodStream.open(decoder, made, size) ?: run { made.close(); null } },
            maxFps = MAX_VIDEO_FPS,
            loopLimitMs = 0L,
            closeJoinMs = closeJoinMs,
            onFrame = onFrame,
            onEnded = onEnded,
            onError = onError,
            clock = clock,
        )
    }

    override fun openLive(
        picture: LivePicture,
        maxSize: Int,
        onFrame: (ImageBitmap) -> Unit,
        onError: (Throwable) -> Unit,
    ): DesktopVideoFrameSession? {
        val decoder = bridge ?: return null
        if (!decoder.available) return null
        val size = maxSize.coerceIn(MIN_VIDEO_SIZE, MAX_VIDEO_SIZE)
        return Session(
            openStream = { LiveSegmentStream.open(decoder, picture, size) },
            maxFps = MAX_VIDEO_FPS,
            loopLimitMs = 0L,
            closeJoinMs = closeJoinMs,
            onFrame = onFrame,
            onEnded = { onError(VideoOpenException()) },
            onError = onError,
            live = true,
        )
    }

    /**
     * One open cover or Theater picture. [seek] is opt-in surface for the Theater scrubber; the seam itself only asks
     * for play and pause. The stream is opened and decoded on one daemon thread, so every native call has the same
     * owner and a paused session costs no CPU.
     */
    internal class Session(
        private val openStream: () -> NativeVideoStream?,
        private val maxFps: Int,
        private val loopLimitMs: Long,
        private val closeJoinMs: Long,
        private val onFrame: (ImageBitmap) -> Unit,
        private val onEnded: () -> Unit,
        private val onError: (Throwable) -> Unit,
        private val clock: (() -> Long)? = null,
        /** A live picture keeps its own pace from its timestamps, starting again from the frame after a gap or a pause. */
        private val live: Boolean = false,
    ) : DesktopVideoFrameSession {
        private val lock = ReentrantLock()
        private val wake = lock.newCondition()
        private val stream = AtomicReference<NativeVideoStream?>()
        private val finished = AtomicBoolean()
        @Volatile private var playing = true
        @Volatile private var closed = false
        @Volatile private var anchorPts = NO_ANCHOR
        private var anchorNanos = 0L
        private val worker = Thread(null, ::decodeLoop, "RiffVideoFrame", NATIVE_THREAD_STACK).apply { isDaemon = true; start() }

        override fun play() = setPlaying(true)

        override fun pause() = setPlaying(false)

        private fun setPlaying(next: Boolean) {
            if (closed) return
            lock.withLock {
                if (!closed) {
                    if (!next) anchorPts = NO_ANCHOR
                    playing = next
                    wake.signalAll()
                }
            }
        }

        /** Moves the decoder; false before the stream has opened, after close, or when it cannot seek. */
        override fun seek(positionMs: Long): Boolean {
            if (positionMs < 0L || closed) return false
            val current = stream.get() ?: return false
            return runCatching { current.seek(positionMs) }.getOrDefault(false)
        }

        override fun close() {
            val alreadyClosed = lock.withLock {
                val previous = closed
                if (!previous) {
                    closed = true
                    playing = false
                    wake.signalAll()
                }
                previous
            }
            if (alreadyClosed) return
            if (Thread.currentThread() !== worker) worker.join(closeJoinMs)
            // The join is bounded: a source stuck in a network read is closed here anyway. The native side keeps the
            // reader alive for the in-flight read and releases it when that read returns, so nothing leaks either way.
            releaseStream()
        }

        private fun decodeLoop() {
            var opened: NativeVideoStream = runCatching { openStream() }.getOrNull() ?: run {
                if (!closed && finished.compareAndSet(false, true)) runCatching { onError(VideoOpenException()) }
                return
            }
            stream.set(opened)
            val intervalNanos = 1_000_000_000L / maxFps
            var nextFrameAt = 0L
            var framesInPass = 0
            var minPtsMs = Long.MAX_VALUE
            var maxPtsMs = Long.MIN_VALUE
            try {
                if (closed) return
                while (true) {
                    lock.withLock {
                        while (!closed && !playing) wake.await()
                    }
                    if (closed) return
                    when (val read = opened.readFrame()) {
                        is NativeVideoRead.Frame -> {
                            if (closed) return
                            framesInPass++
                            if (read.ptsMs < minPtsMs) minPtsMs = read.ptsMs
                            if (read.ptsMs > maxPtsMs) maxPtsMs = read.ptsMs
                            if (live) {
                                if (showLive(read)) bgraToImageBitmap(read.pixels, read.width, read.height)?.let(onFrame)
                                continue
                            }
                            val sync = clock
                            if (sync != null) {
                                if (showWhenDue(opened, read, sync)) bgraToImageBitmap(read.pixels, read.width, read.height)?.let(onFrame)
                                continue
                            }
                            bgraToImageBitmap(read.pixels, read.width, read.height)?.let(onFrame)
                            nextFrameAt = if (nextFrameAt == 0L) System.nanoTime() + intervalNanos
                            else maxOf(nextFrameAt + intervalNanos, System.nanoTime())
                            waitUntil(nextFrameAt)
                        }
                        NativeVideoRead.Pending -> {
                            nextFrameAt = 0L
                            waitUntil(System.nanoTime() + PENDING_RETRY_NANOS)
                        }
                        NativeVideoRead.Ended -> {
                            val observedDurationMs = if (minPtsMs <= maxPtsMs) (maxPtsMs - minPtsMs).coerceAtLeast(0L) else 0L
                            val next = rewindOrReopen(opened, framesInPass, observedDurationMs)
                            if (next == null) {
                                if (finished.compareAndSet(false, true)) runCatching { onEnded() }
                                return
                            }
                            opened = next
                            framesInPass = 0
                            minPtsMs = Long.MAX_VALUE
                            maxPtsMs = Long.MIN_VALUE
                            nextFrameAt = 0L
                        }
                    }
                }
            } catch (error: Throwable) {
                if (!closed && finished.compareAndSet(false, true)) runCatching { onError(error) }
            } finally {
                releaseStream()
            }
        }

        /**
         * Holds a frame until the clock reaches it. A frame far behind or ahead of the clock (a seek, a resume after
         * a long pause) moves the decoder there instead; a slightly late one is dropped.
         */
        private fun showWhenDue(current: NativeVideoStream, frame: NativeVideoRead.Frame, sync: () -> Long): Boolean {
            var now = sync()
            if (frame.ptsMs < now - SYNC_LATE_MS) {
                if (now - frame.ptsMs > SYNC_JUMP_MS) runCatching { current.seek(now) }
                return false
            }
            while (!closed && playing && frame.ptsMs > now + SYNC_EARLY_MS) {
                if (frame.ptsMs - now > SYNC_JUMP_MS) { runCatching { current.seek(now) }; return false }
                waitUntil(System.nanoTime() + SYNC_POLL_NANOS)
                now = sync()
            }
            return !closed
        }

        /** A live frame waits for its time after the first; a gap (a pause, a skipped segment) starts the pace again. */
        private fun showLive(frame: NativeVideoRead.Frame): Boolean {
            val now = System.nanoTime()
            val due = anchorNanos + (frame.ptsMs - anchorPts) * 1_000_000L
            if (anchorPts == NO_ANCHOR || kotlin.math.abs(due - now) > SYNC_JUMP_MS * 1_000_000L) {
                anchorPts = frame.ptsMs; anchorNanos = now
                return !closed
            }
            if (due < now - SYNC_LATE_MS * 1_000_000L) return false
            waitUntil(due)
            return !closed && playing
        }

        private fun waitUntil(targetNanos: Long) {
            lock.withLock {
                var remaining = targetNanos - System.nanoTime()
                while (!closed && playing && remaining > 0L) remaining = wake.awaitNanos(remaining)
            }
        }

        /**
         * Animated covers are short clips (often fragmented MP4s with `mvhd.duration == 0`, a non-zero `tfdt` PTS
         * offset, and no seek table): rewind when the header or observed PTS span fits within [loopLimitMs], and fall
         * back to reopening the stream if Media Foundation refuses `seek(0)` on an unindexed fragmented MP4. Long
         * videos end instead.
         */
        private fun rewindOrReopen(current: NativeVideoStream, framesInPass: Int, observedDurationMs: Long): NativeVideoStream? {
            if (closed || loopLimitMs <= 0L || framesInPass <= 0) return null
            val effectiveDuration = if (current.durationMs > 0L) current.durationMs else observedDurationMs
            if (effectiveDuration > loopLimitMs) return null
            if (runCatching { current.seek(0L) }.getOrDefault(false)) return current
            // Fragmented MP4s without a `sidx` seek table can fail `seek(0)` at EOF; reopen cleanly from frame 0.
            if (closed) return null
            val reopened = runCatching { openStream() }.getOrNull() ?: return null
            val previous = lock.withLock {
                if (closed) null else stream.getAndSet(reopened)
            }
            if (closed) {
                runCatching { reopened.close() }
                return null
            }
            if (previous != null && previous !== reopened) runCatching { previous.close() }
            return reopened
        }

        /** Exactly one caller wins the handle: the worker's exit, or a close that could not join it in time. */
        private fun releaseStream() {
            stream.getAndSet(null)?.let { runCatching { it.close() } }
        }
    }
}

/**
 * Owner, 9 December 2026: a live picture as one stream. Media Foundation opens a finished MPEG-TS segment but not an
 * endless one, so each segment of [LivePicture.segments] is opened from memory on its own thread while the one before
 * it plays, and the frames run on from one to the next. A segment that cannot be read is passed over.
 */
internal class LiveSegmentStream private constructor(
    private val bridge: NativeVideoBridge,
    private val picture: LivePicture,
    private val maxSize: Int,
    first: NativeVideoStream,
) : NativeVideoStream {
    override val width: Int = first.width
    override val height: Int = first.height
    override val durationMs: Long = 0L
    private val ready = java.util.concurrent.LinkedBlockingQueue<NativeVideoStream>(LIVE_READY_SEGMENTS)
    @Volatile private var current: NativeVideoStream? = first
    @Volatile private var closed = false
    private val opener = Thread(null, ::openAhead, "RiffLiveSegments", NATIVE_THREAD_STACK).apply { isDaemon = true; start() }

    private fun openAhead() {
        try {
            while (!closed) {
                val bytes = picture.segments.poll(LIVE_POLL_MS, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
                val opened = runCatching { bridge.openSegment(bytes, picture.fragmented, maxSize) }.getOrNull() ?: continue
                var placed = false
                while (!closed && !placed) placed = ready.offer(opened, LIVE_POLL_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
                if (!placed) runCatching { opened.close() }
            }
        } catch (_: InterruptedException) {
        }
    }

    override fun readFrame(): NativeVideoRead {
        if (closed) return NativeVideoRead.Ended
        val playing = current ?: (ready.poll(LIVE_POLL_MS, java.util.concurrent.TimeUnit.MILLISECONDS)?.also { current = it }
            ?: return NativeVideoRead.Pending)
        val read = try { playing.readFrame() } catch (_: VideoDecodeException) { NativeVideoRead.Ended }
        if (read == NativeVideoRead.Ended) {
            runCatching { playing.close() }
            current = null
            fresh = true
            return NativeVideoRead.Pending
        }
        if (read !is NativeVideoRead.Frame) return read
        // Each segment's clock starts near zero; its first frame follows the last one shown, one frame-step on.
        if (fresh) {
            fresh = false
            shift = if (lastPts < 0) 0L else lastPts + step - read.ptsMs
        }
        val pts = read.ptsMs + shift
        if (lastPts >= 0 && pts > lastPts) step = (pts - lastPts).coerceAtMost(MAX_FRAME_STEP_MS)
        lastPts = pts
        return read.copy(ptsMs = pts)
    }

    /** Where the frames of the segment being read are moved to on the joined timeline. */
    private var shift = 0L
    private var lastPts = -1L
    private var step = DEFAULT_FRAME_STEP_MS
    @Volatile private var fresh = true

    override fun seek(positionMs: Long): Boolean = false

    override fun close() {
        closed = true
        opener.interrupt()
        current?.let { runCatching { it.close() } }
        current = null
        while (true) { val left = ready.poll() ?: break; runCatching { left.close() } }
    }

    companion object {
        /** Waits for the first segment and opens it; null when none comes or none can be read. */
        fun open(bridge: NativeVideoBridge, picture: LivePicture, maxSize: Int): NativeVideoStream? {
            val deadline = System.nanoTime() + LIVE_FIRST_SEGMENT_MS * 1_000_000L
            while (System.nanoTime() < deadline) {
                val bytes = picture.segments.poll(LIVE_POLL_MS, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
                val first = bridge.openSegment(bytes, picture.fragmented, maxSize) ?: continue
                return LiveSegmentStream(bridge, picture, maxSize, first)
            }
            return null
        }
    }
}

/** The frame source behind [WindowsVideoDecoder]: `riff_windows.dll` in production, a scripted fake in tests. */
internal interface NativeVideoBridge {
    val available: Boolean
    fun open(source: String, maxSize: Int): NativeVideoStream?
    /** One finished live segment, decoded from memory; null where the DLL cannot. */
    fun openSegment(bytes: ByteArray, fragmented: Boolean, maxSize: Int): NativeVideoStream? = null
}

/** One `rw_video_*` handle. Calls may come from the decode thread and the UI thread; the native side serialises them. */
internal interface NativeVideoStream : AutoCloseable {
    val width: Int
    val height: Int
    /** Presentation duration in ms, or 0 when the source does not declare one (a live stream). */
    val durationMs: Long
    fun readFrame(): NativeVideoRead
    fun seek(positionMs: Long): Boolean
}

internal sealed interface NativeVideoRead {
    data class Frame(val pixels: ByteArray, val width: Int, val height: Int, val ptsMs: Long) : NativeVideoRead

    /** No picture yet (a stream tick or a buffering source); ask again shortly. */
    data object Pending : NativeVideoRead

    /** End of stream. The session either rewinds a short clip or reports [DesktopVideoFrameDecoder.open]'s `onEnded`. */
    data object Ended : NativeVideoRead
}

/** A native decode failure. Carries the HRESULT only: the source path or URL is never part of it. */
internal class VideoDecodeException(val hresult: Int) :
    RuntimeException("Video decode failed (0x${hresult.toUInt().toString(16)})")

/** The native reader refused the source (unsupported container, offline network); deliberately carries no source. */
internal class VideoOpenException : RuntimeException("Video source could not be opened")

/**
 * Turns one top-down BGRA frame into an opaque `RGBA_8888` Compose bitmap matching [opaqueArtworkBitmap]'s exact
 * [ColorType] and [ColorAlphaType]. Matching static artwork's `RGBA_8888` format prevents Skia Ganesh on Direct3D12
 * from compiling a second set ofBGRA fragment pipeline state objects (480–520 ms synchronous render-thread stalls)
 * when an animated cover arrives or closes. The alpha byte is forced opaque because Media Foundation's RGB32 leaves
 * the fourth byte at 0.
 */
internal fun bgraToImageBitmap(pixels: ByteArray, width: Int, height: Int): ImageBitmap? {
    if (width !in 1..MAX_FRAME_DIMENSION || height !in 1..MAX_FRAME_DIMENSION) return null
    val rowBytes = width * 4
    val totalBytesLong = rowBytes.toLong() * height
    if (totalBytesLong > Int.MAX_VALUE || pixels.size.toLong() < totalBytesLong) return null
    val byteCount = totalBytesLong.toInt()
    val rgba = borrowVideoRgbaScratch(byteCount)
    try {
        var at = 0
        while (at < byteCount) {
            val b = pixels[at]
            val g = pixels[at + 1]
            val r = pixels[at + 2]
            rgba[at] = r
            rgba[at + 1] = g
            rgba[at + 2] = b
            rgba[at + 3] = OPAQUE_BYTE
            at += 4
        }
        val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE)
        // installPixels copies rgba into Skia's native buffer; setImmutable lets every draw share one GPU texture.
        val bitmap = org.jetbrains.skia.Bitmap()
        if (!bitmap.installPixels(info, rgba, rowBytes)) { bitmap.close(); return null }
        bitmap.setImmutable()
        return bitmap.asComposeImageBitmap()
    } finally {
        returnVideoRgbaScratch(rgba)
    }
}

private const val VIDEO_RGBA_SCRATCH_LIMIT = 16 * 1024 * 1024
private val videoRgbaScratch = AtomicReference(ByteArray(0))

private fun borrowVideoRgbaScratch(bytes: Int): ByteArray {
    val pooled = videoRgbaScratch.getAndSet(EMPTY_BYTES)
    return if (pooled.size == bytes) pooled else ByteArray(bytes)
}

private fun returnVideoRgbaScratch(bytes: ByteArray) {
    if (bytes.size in 1..VIDEO_RGBA_SCRATCH_LIMIT) videoRgbaScratch.set(bytes)
}

private val LOOPBACK_VIDEO = Regex("""^http://127\.0\.0\.1:\d{1,5}/v/[0-9a-f]{32}$""")
private val VIDEO_URL_SCHEME = Regex("""^[a-zA-Z][a-zA-Z0-9+.\-]*://""")

/**
 * The one gate every source passes before the native decoder sees it: a readable local file or an `https://` URL, with
 * no control characters (a shared link that carried a NUL must not reach a Win32 path API).
 */
internal fun validateVideoSource(source: String): String? {
    val trimmed = source.trim()
    if (trimmed.isEmpty() || trimmed.length >= MAX_SOURCE_LENGTH) return null
    for (character in trimmed) {
        val code = character.code
        if (code < 0x20 || code == 0x7F) return null
    }
    if (VIDEO_URL_SCHEME.containsMatchIn(trimmed)) {
        // A SABR picture is served to the decoder by [LoopbackVideoServer] on this machine only.
        if (LOOPBACK_VIDEO.matches(trimmed)) return trimmed
        if (!trimmed.startsWith("https://", ignoreCase = true)) return null
        return trimmed.takeIf { it.length > HTTPS_PREFIX_LENGTH + 1 }
    }
    val file = runCatching { File(trimmed).canonicalFile }.getOrNull() ?: return null
    return file.path.takeIf { file.isFile && file.canRead() }
}

/** Binds the native decoder once; false leaves [DesktopVideoDecoders.current] on the no-op seam. */
internal fun installWindowsVideoDecoder(): Boolean {
    if (DesktopVideoDecoders.current is WindowsVideoDecoder) return true
    val decoder = WindowsVideoDecoder()
    if (!decoder.available) return false
    DesktopVideoDecoders.bind(decoder)
    return true
}

private object WindowsVideoNative {
    @Volatile private var resolved = false
    @Volatile private var instance: NativeVideoBridge? = null

    fun bridge(): NativeVideoBridge? {
        if (resolved) return instance
        return synchronized(this) {
            if (!resolved) {
                instance = JnaVideoBridge.create()
                resolved = true
            }
            instance
        }
    }
}

private interface VideoApi : Library {
    fun rw_video_open(source: WString, maxSize: Int, handle: LongByReference, width: IntByReference,
        height: IntByReference, durationMs: LongByReference): Int
    fun rw_video_read_frame(handle: Long, bgra: Pointer, capacity: Int, width: IntByReference,
        height: IntByReference, ptsMs: LongByReference, flags: IntByReference): Int
    fun rw_video_seek(handle: Long, positionMs: Long): Int
    fun rw_video_close(handle: Long): Int
}

/** Owner, 9 December 2026: one finished live segment opened from memory; a DLL that predates it has none. */
private interface SegmentVideoApi : Library {
    fun rw_video_open_memory(bytes: Pointer, count: Int, kind: Int, maxSize: Int, handle: LongByReference, width: IntByReference,
        height: IntByReference, durationMs: LongByReference): Int
}

private class JnaVideoBridge private constructor(private val api: VideoApi, private val segmentApi: SegmentVideoApi?) : NativeVideoBridge {
    override val available: Boolean = true

    companion object {
        /** Null on anything but Windows, when the DLL is missing, or when it predates the `rw_video_*` exports. */
        fun create(): JnaVideoBridge? {
            if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) return null
            val configured = System.getProperty("riff.windows.native.dir") ?: System.getProperty("riff.native.dir")
            val candidates = buildList {
                if (configured != null) add(File(configured, "riff_windows.dll"))
                add(File("desktop/build/native/riff_windows.dll"))
                add(File("build/native/riff_windows.dll"))
            }
            val file = candidates.firstNotNullOfOrNull { candidate ->
                runCatching { candidate.canonicalFile }.getOrNull()?.takeIf { it.isFile }
            } ?: return null
            val api = runCatching { Native.load(file.absolutePath, VideoApi::class.java) }.getOrNull() ?: return null
            val live = runCatching { Native.load(file.absolutePath, SegmentVideoApi::class.java) }.getOrNull()?.takeIf { segment ->
                runCatching { segment.rw_video_open_memory(Memory(1), 0, 0, MIN_VIDEO_SIZE, LongByReference(), IntByReference(), IntByReference(), LongByReference()) < 0 }
                    .getOrDefault(false)
            }
            return JnaVideoBridge(api, live).takeIf { it.probe() }
        }
    }

    /** Calls all four exports with arguments they reject before doing any work; proves the symbols are bound. */
    private fun probe(): Boolean {
        val handle = LongByReference()
        val width = IntByReference()
        val height = IntByReference()
        val duration = LongByReference()
        val opened = runCatching { api.rw_video_open(WString(""), MIN_VIDEO_SIZE, handle, width, height, duration) }
            .getOrNull() ?: return false
        val buffer = Memory(4)
        val pts = LongByReference()
        val flags = IntByReference()
        val read = runCatching {
            api.rw_video_read_frame(0L, buffer, 4, width, height, pts, flags)
        }.getOrNull() ?: return false
        val seek = runCatching { api.rw_video_seek(0L, 0L) }.getOrNull() ?: return false
        val close = runCatching { api.rw_video_close(0L) }.getOrNull() ?: return false
        return opened < 0 && read < 0 && seek < 0 && close < 0
    }

    override fun open(source: String, maxSize: Int): NativeVideoStream? {
        val handle = LongByReference()
        val width = IntByReference()
        val height = IntByReference()
        val duration = LongByReference()
        val result = api.rw_video_open(WString(source), maxSize, handle, width, height, duration)
        if (result < 0 || handle.value == 0L || width.value <= 0 || height.value <= 0) {
            if (handle.value != 0L) runCatching { api.rw_video_close(handle.value) }
            return null
        }
        val capacity = frameCapacity(width.value, height.value, maxSize)
        val buffer = runCatching { Memory(capacity.toLong()) }.getOrNull()
        if (buffer == null) {
            runCatching { api.rw_video_close(handle.value) }
            return null
        }
        return JnaVideoStream(api, handle.value, width.value, height.value, duration.value, buffer, capacity)
    }

    override fun openSegment(bytes: ByteArray, fragmented: Boolean, maxSize: Int): NativeVideoStream? {
        val segment = segmentApi ?: return null
        val handle = LongByReference()
        val width = IntByReference()
        val height = IntByReference()
        val duration = LongByReference()
        if (bytes.isEmpty()) return null
        // A segment is handed over in native memory: JNA copies a Java array argument onto the calling thread's stack,
        // and a live segment of a few megabytes overflowed it (the app died with 0xC00000FD on 9 December).
        val native = runCatching { Memory(bytes.size.toLong()) }.getOrNull() ?: return null
        val result = try {
            native.write(0, bytes, 0, bytes.size)
            runCatching { segment.rw_video_open_memory(native, bytes.size, if (fragmented) 1 else 0, maxSize, handle, width, height, duration) }
                .getOrDefault(HRESULT_INVALID_ARGUMENT)
        } finally { native.close() }
        if (result < 0 || handle.value == 0L || width.value <= 0 || height.value <= 0) {
            if (handle.value != 0L) runCatching { api.rw_video_close(handle.value) }
            return null
        }
        val capacity = frameCapacity(width.value, height.value, maxSize)
        val buffer = runCatching { Memory(capacity.toLong()) }.getOrNull()
        if (buffer == null) {
            runCatching { api.rw_video_close(handle.value) }
            return null
        }
        return JnaVideoStream(api, handle.value, width.value, height.value, duration.value, buffer, capacity)
    }
}

private class JnaVideoStream(
    private val api: VideoApi,
    initialHandle: Long,
    override val width: Int,
    override val height: Int,
    override val durationMs: Long,
    private val pixels: Memory,
    private val capacity: Int,
) : NativeVideoStream {
    // No monitor here: the native side serialises reader calls itself, and close must never wait on a blocked read.
    private val handle = AtomicLong(initialHandle)
    @Volatile private var ended = false
    // Reused on the single decode thread so 30 fps frames do not allocate ~140 MB/s of transient ByteArrays.
    private var scratch: ByteArray = EMPTY_BYTES

    override fun readFrame(): NativeVideoRead {
        val target = handle.get()
        if (target == 0L || ended) return NativeVideoRead.Ended
        val frameWidth = IntByReference()
        val frameHeight = IntByReference()
        val pts = LongByReference()
        val flags = IntByReference()
        val result = api.rw_video_read_frame(target, pixels, capacity, frameWidth, frameHeight, pts, flags)
        if (result < 0) throw VideoDecodeException(result)
        val endOfStream = flags.value and FLAG_EOF != 0
        val pixelWidth = frameWidth.value
        val pixelHeight = frameHeight.value
        if (result == 0 && pixelWidth > 0 && pixelHeight > 0) {
            if (pixelWidth > MAX_FRAME_DIMENSION || pixelHeight > MAX_FRAME_DIMENSION) {
                throw VideoDecodeException(HRESULT_INVALID_ARGUMENT)
            }
            val bytes = pixelWidth.toLong() * 4L * pixelHeight
            if (bytes > capacity.toLong()) throw VideoDecodeException(HRESULT_INVALID_ARGUMENT)
            if (endOfStream) ended = true
            val byteCount = bytes.toInt()
            val buffer = if (scratch.size == byteCount) scratch else ByteArray(byteCount).also { scratch = it }
            pixels.read(0, buffer, 0, byteCount)
            return NativeVideoRead.Frame(buffer, pixelWidth, pixelHeight, pts.value)
        }
        if (endOfStream) {
            ended = true
            return NativeVideoRead.Ended
        }
        return NativeVideoRead.Pending
    }

    override fun seek(positionMs: Long): Boolean {
        val target = handle.get()
        if (target == 0L || positionMs < 0L) return false
        val result = api.rw_video_seek(target, positionMs)
        if (result >= 0) ended = false
        return result >= 0
    }

    override fun close() {
        val target = handle.getAndSet(0L)
        ended = true
        if (target != 0L) runCatching { api.rw_video_close(target) }
    }
}

/** The largest frame a session can receive: the video's own size capped on both axes by `maxSize`. */
private fun frameCapacity(width: Int, height: Int, maxSize: Int): Int {
    val fittedWidth = minOf(width.toLong(), maxSize.toLong())
    val fittedHeight = minOf(height.toLong(), maxSize.toLong())
    return (fittedWidth * fittedHeight * 4L).coerceIn(4L, Int.MAX_VALUE.toLong()).toInt()
}

private const val MIN_VIDEO_SIZE = 16
private const val MAX_VIDEO_SIZE = 8192
private const val MIN_VIDEO_FPS = 1
private const val MAX_VIDEO_FPS = 120
private const val MAX_FRAME_DIMENSION = 16_384
private const val MAX_SOURCE_LENGTH = 4096
private const val HTTPS_PREFIX_LENGTH = 8
private const val SHORT_CLIP_LOOP_MS = 25_000L
private const val CLOSE_JOIN_MS = 250L
private const val PENDING_RETRY_NANOS = 4_000_000L
private const val FLAG_EOF = 1
private const val HRESULT_INVALID_ARGUMENT = -0x7FF8FFA9 // E_INVALIDARG

/** A watched picture's tolerance around the playing position (owner, 9 December 2026). */
private const val SYNC_LATE_MS = 80L
private const val SYNC_EARLY_MS = 8L
private const val SYNC_JUMP_MS = 2_500L
private const val SYNC_POLL_NANOS = 4_000_000L
private const val NO_ANCHOR = Long.MIN_VALUE
/** Threads that call into Media Foundation get room for its decoders' deep calls (the JVM's default is 1 MiB). */
private const val NATIVE_THREAD_STACK = 8L * 1024 * 1024
private const val LIVE_FIRST_SEGMENT_MS = 30_000L
private const val LIVE_POLL_MS = 500L
private const val LIVE_READY_SEGMENTS = 2
private const val DEFAULT_FRAME_STEP_MS = 33L
private const val MAX_FRAME_STEP_MS = 200L

private const val OPAQUE_BYTE: Byte = -1
private val EMPTY_BYTES = ByteArray(0)
private const val DEFAULT_RETAINED_VIDEO_FRAMES = 4

/**
 * Holds the active video [ImageBitmap] for Compose draw phase and explicitly closes retired native Skia bitmaps once
 * [retainCount] newer frames have superseded them. Without explicit disposal, 30 fps video/animated covers accumulate
 * hundreds of megabytes of off-heap Skia pixel buffers between G1GC cycles.
 *
 * Frames arrive on the decoder's thread and are closed there, however long the window takes over its own frame, so no
 * number of kept frames makes one safe to hold: a frame is drawn only through [withVideoFrame].
 */
internal class VideoFrameSlot(private val retainCount: Int = DEFAULT_RETAINED_VIDEO_FRAMES) {
    val frame = mutableStateOf<ImageBitmap?>(null)
    private val lock = Any()
    private val retired = ArrayDeque<org.jetbrains.skia.Bitmap>(retainCount + 2)

    fun update(next: ImageBitmap) {
        val previous = frame.value
        frame.value = next
        if (previous != null && previous !== next) retire(previous)
    }

    fun clear() {
        val previous = frame.value
        frame.value = null
        if (previous != null) retire(previous)
    }

    /** Closes all already-retired bitmaps after Compose has finished any frame that could have referenced them. */
    fun drainRetired() {
        val toClose = synchronized(lock) {
            if (retired.isEmpty()) return
            retired.toList().also { retired.clear() }
        }
        for (bitmap in toClose) closeVideoFrame(bitmap)
    }

    internal fun retiredCount(): Int = synchronized(lock) { retired.size }

    private fun retire(bitmap: ImageBitmap) {
        val skia = runCatching { bitmap.asSkiaBitmap() }.getOrNull() ?: return
        val toClose = synchronized(lock) {
            retired.addLast(skia)
            if (retired.size > retainCount) retired.removeFirst() else null
        }
        if (toClose != null) closeVideoFrame(toClose)
    }
}
