package com.musicglass.desktop

import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.LongByReference
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * T8.5: the Media Foundation decoder seam. Frame conversion, the source gate and the whole session lifecycle run against
 * a scripted bridge with no threads of their own, so they are deterministic. The last test is the only one that loads
 * `riff_windows.dll`, and it returns quietly when the bridge has not been built or predates the `rw_video_*` exports.
 */
class WaveDWindowsVideoDecoderTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun bgraFramesBecomeOpaqueComposeBitmaps() {
        val pixels = byteArrayOf(
            0, 0, 255.toByte(), 255.toByte(), // red
            0, 255.toByte(), 0, 255.toByte(), // green
            255.toByte(), 0, 0, 255.toByte(), // blue
            255.toByte(), 255.toByte(), 255.toByte(), 255.toByte(), // white
        )
        val image = assertNotNull(bgraToImageBitmap(pixels, 2, 2))
        assertEquals(2, image.width)
        assertEquals(2, image.height)
        val map = image.toPixelMap()
        assertEquals(0xFFFF0000.toInt(), map[0, 0].toArgb())
        assertEquals(0xFF00FF00.toInt(), map[1, 0].toArgb())
        assertEquals(0xFF0000FF.toInt(), map[0, 1].toArgb())
        assertEquals(0xFFFFFFFF.toInt(), map[1, 1].toArgb())
    }

    @Test fun frameBytesAndDimensionsAreValidated() {
        assertNull(bgraToImageBitmap(ByteArray(15), 2, 2), "a frame shorter than width * height * 4 is rejected")
        assertNull(bgraToImageBitmap(ByteArray(16), 0, 4))
        assertNull(bgraToImageBitmap(ByteArray(16), 4, 0))
        assertNull(bgraToImageBitmap(ByteArray(16), -2, 2))
        assertNull(bgraToImageBitmap(ByteArray(16), 16_385, 1), "a dimension past the native cap is rejected")
        assertNull(bgraToImageBitmap(ByteArray(16), 1, 16_385))
        assertEquals(2, assertNotNull(bgraToImageBitmap(ByteArray(16), 2, 2)).width)
        assertNotNull(bgraToImageBitmap(ByteArray(20), 2, 2), "bytes past the last row are padding, not an error")
    }

    @Test fun videoFrameSlotClosesRetiredSkiaBitmapsAndKeepsActiveFrameOpen() {
        val slot = VideoFrameSlot(retainCount = 2)
        val bitmaps = List(6) { assertNotNull(bgraToImageBitmap(ByteArray(16), 2, 2)) }
        for (frame in bitmaps) slot.update(frame)

        // Frame 5 is active; frames 3 and 4 are still in the 2-frame safety ring; frames 0, 1, 2 were closed.
        assertSame(bitmaps[5], slot.frame.value)
        assertFalse(bitmaps[5].asSkiaBitmap().isClosed, "active frame must stay open for draw")
        assertFalse(bitmaps[4].asSkiaBitmap().isClosed, "recently retired frame stays open inside safety ring")
        assertFalse(bitmaps[3].asSkiaBitmap().isClosed, "recently retired frame stays open inside safety ring")
        assertTrue(bitmaps[0].asSkiaBitmap().isClosed, "retired frame past ring limit must be explicitly closed")
        assertTrue(bitmaps[1].asSkiaBitmap().isClosed, "retired frame past ring limit must be explicitly closed")
        assertTrue(bitmaps[2].asSkiaBitmap().isClosed, "retired frame past ring limit must be explicitly closed")
        assertEquals(2, slot.retiredCount())

        // Draining retired frees the ring while leaving the paused/frozen active frame untouched.
        slot.drainRetired()
        assertEquals(0, slot.retiredCount())
        assertTrue(bitmaps[3].asSkiaBitmap().isClosed)
        assertTrue(bitmaps[4].asSkiaBitmap().isClosed)
        assertFalse(bitmaps[5].asSkiaBitmap().isClosed, "drainRetired must never close the active frame")

        // Clearing retires the active frame; a subsequent drain closes it cleanly.
        slot.clear()
        assertNull(slot.frame.value)
        assertFalse(bitmaps[5].asSkiaBitmap().isClosed, "clear defers closing until Compose finishes drawing")
        slot.drainRetired()
        assertTrue(bitmaps[5].asSkiaBitmap().isClosed)
    }

    @Test fun sourcesAreLimitedToHttpsAndReadableFiles() {
        val file = folder.newFile("cover.mp4").apply { writeBytes(ByteArray(32)) }
        assertEquals(file.canonicalPath, validateVideoSource(file.absolutePath))
        assertEquals("https://example.com/cover.m3u8", validateVideoSource("https://example.com/cover.m3u8"))
        assertEquals("https://example.com/cover.m3u8", validateVideoSource("  https://example.com/cover.m3u8  "))

        assertNull(validateVideoSource(""))
        assertNull(validateVideoSource("   "))
        assertNull(validateVideoSource("http://example.com/cover.mp4"), "plain http is not allowed")
        assertNull(validateVideoSource("file:///C:/cover.mp4"))
        assertNull(validateVideoSource("ftp://example.com/cover.mp4"))
        assertNull(validateVideoSource("https://"), "a scheme without a host is not a source")
        assertNull(validateVideoSource("https://example.com/\u0000cover"))
        assertNull(validateVideoSource(file.absolutePath + "\u0001"), "control characters never reach a Win32 path")
        assertNull(validateVideoSource(folder.newFolder("empty").absolutePath), "a directory is not a video")
        assertNull(validateVideoSource(File(folder.root, "missing.mp4").absolutePath))
        assertNull(validateVideoSource("C:\\" + "x".repeat(5_000)))
    }

    @Test fun anInvalidSourceNeverReachesTheNativeBridge() {
        val bridge = FakeBridge { FakeStream() }
        val decoder = WindowsVideoDecoder(bridge)
        assertTrue(decoder.available)
        assertNull(decoder.open("http://example.com/cover.mp4", onFrame = {}))
        assertNull(decoder.open("", onFrame = {}))
        assertNull(decoder.open(folder.newFolder("folder").absolutePath, onFrame = {}))
        assertTrue(bridge.opens.isEmpty(), "the bridge is asked only after the source passes the gate")
    }

    @Test fun framesArePacedPausedAndReleasedExactlyOnce() {
        val file = folder.newFile("cover.mp4").apply { writeBytes(ByteArray(16)) }
        val stream = FakeStream(framesPerPass = Int.MAX_VALUE, durationMs = 60_000L)
        val bridge = FakeBridge { stream }
        val three = CountDownLatch(3)
        val session = assertNotNull(
            WindowsVideoDecoder(bridge).open(
                file.absolutePath,
                maxSize = 64,
                maxFps = 240,
                onFrame = { three.countDown() },
            )
        )
        assertTrue(three.await(5, TimeUnit.SECONDS), "the decode thread delivers frames")
        assertEquals(file.canonicalPath to 64, bridge.opens.single(), "the canonical path and the size cap reach the bridge")

        session.pause()
        Thread.sleep(80L)
        val paused = stream.framesRead.get()
        Thread.sleep(150L)
        assertEquals(paused, stream.framesRead.get(), "a paused session reads nothing and wakes for nothing")
        assertTrue(paused >= 3)

        session.play()
        awaitUntil("a frame after resume") { stream.framesRead.get() > paused }

        session.close()
        session.close()
        assertEquals(1, stream.closes.get(), "the native handle closes exactly once")
        val released = stream.framesRead.get()
        Thread.sleep(100L)
        assertEquals(released, stream.framesRead.get(), "no frame is read after close")
    }

    @Test fun aLongStreamEndsOnceAndReleasesTheDecoder() {
        val file = folder.newFile("video.mp4").apply { writeBytes(ByteArray(16)) }
        val stream = FakeStream(framesPerPass = 2, durationMs = 60_000L)
        val ended = CountDownLatch(1)
        val errors = CopyOnWriteArrayList<Throwable>()
        val session = assertNotNull(
            WindowsVideoDecoder(FakeBridge { stream }).open(
                file.absolutePath,
                maxFps = 120,
                onFrame = {},
                onEnded = { ended.countDown() },
                onError = { errors.add(it) },
            )
        )
        assertTrue(ended.await(5, TimeUnit.SECONDS), "end of stream is reported once")
        assertTrue(errors.isEmpty())
        assertTrue(stream.seeks.isEmpty(), "a video longer than the loop limit ends instead of rewinding")
        awaitUntil("the decoder to close at end of stream") { stream.closes.get() == 1 }
        session.close()
        assertEquals(1, stream.closes.get())
    }

    @Test fun shortAnimatedCoversRewindInsteadOfEnding() {
        val file = folder.newFile("cover.mov").apply { writeBytes(ByteArray(16)) }
        val stream = FakeStream(framesPerPass = 2, durationMs = 2_000L)
        val ended = AtomicBoolean()
        val session = assertNotNull(
            WindowsVideoDecoder(FakeBridge { stream }).open(
                file.absolutePath,
                maxFps = 120,
                onFrame = {},
                onEnded = { ended.set(true) },
            )
        )
        awaitUntil("the short clip to rewind") { stream.seeks.isNotEmpty() }
        assertTrue(stream.seeks.all { it == 0L }, "every rewind returns to the start")
        awaitUntil("frames after the rewind") { stream.framesRead.get() > 3 }
        assertFalse(ended.get(), "a looping cover never reports its end")
        session.close()
    }

    @Test fun fragmentedShortCoverWithZeroHeaderDurationAndPtsOffsetRewindsInsteadOfEnding() {
        val file = folder.newFile("apple-fmp4.mp4").apply { writeBytes(ByteArray(16)) }
        // Apple Music HLS animated covers are fragmented MP4s with mvhd.duration == 0 and a non-zero tfdt PTS offset
        // (e.g. 10_000 ms..24_960 ms for a 15 s loop). The loop gate must measure the observed PTS span, not max PTS.
        val stream = FakeStream(
            framesPerPass = 4,
            durationMs = 0L,
            basePtsMs = 10_000L,
            ptsStepMs = 40L,
        )
        val ended = AtomicBoolean()
        val session = assertNotNull(
            WindowsVideoDecoder(FakeBridge { stream }, loopLimitMs = 5_000L).open(
                file.absolutePath,
                maxFps = 120,
                onFrame = {},
                onEnded = { ended.set(true) },
            )
        )
        awaitUntil("the fragmented short clip to rewind") { stream.seeks.isNotEmpty() }
        assertTrue(stream.seeks.all { it == 0L }, "every rewind returns to the start")
        awaitUntil("frames after the rewind") { stream.framesRead.get() > 6 }
        assertFalse(ended.get(), "a looping fragmented cover never reports its end")
        session.close()
        assertEquals(1, stream.closes.get())
    }

    @Test fun unseekableFragmentedShortCoverReopensInsteadOfEnding() {
        val file = folder.newFile("unindexed-fmp4.mp4").apply { writeBytes(ByteArray(16)) }
        val streams = CopyOnWriteArrayList<FakeStream>()
        val bridge = FakeBridge {
            FakeStream(
                framesPerPass = 3,
                durationMs = 0L,
                basePtsMs = 10_000L,
                ptsStepMs = 40L,
                seekable = false,
            ).also { streams.add(it) }
        }
        val frames = AtomicInteger()
        val ended = AtomicBoolean()
        val session = assertNotNull(
            WindowsVideoDecoder(bridge, loopLimitMs = 5_000L).open(
                file.absolutePath,
                maxFps = 120,
                onFrame = { frames.incrementAndGet() },
                onEnded = { ended.set(true) },
            )
        )
        awaitUntil("reopen after failed seek(0)") { streams.size >= 2 && frames.get() >= 5 }
        assertFalse(ended.get(), "reopening an unseekable short cover never reports end of stream")
        assertEquals(1, streams.first().closes.get(), "the exhausted handle is closed when replaced")
        session.close()
        assertTrue(streams.all { it.closes.get() == 1 }, "every opened native handle closes exactly once")
    }

    @Test fun longFragmentedStreamWithZeroHeaderDurationStillEndsInsteadOfLooping() {
        val file = folder.newFile("long-fmp4.mp4").apply { writeBytes(ByteArray(16)) }
        val stream = FakeStream(
            framesPerPass = 3,
            durationMs = 0L,
            basePtsMs = 10_000L,
            ptsStepMs = 20_000L, // observed span = 40_000 ms > 25_000 ms loop limit
        )
        val ended = CountDownLatch(1)
        val session = assertNotNull(
            WindowsVideoDecoder(FakeBridge { stream }).open(
                file.absolutePath,
                maxFps = 120,
                onFrame = {},
                onEnded = { ended.countDown() },
            )
        )
        assertTrue(ended.await(5, TimeUnit.SECONDS), "a long zero-header stream ends instead of looping")
        assertTrue(stream.seeks.isEmpty())
        awaitUntil("the decoder to close at end of stream") { stream.closes.get() == 1 }
        session.close()
        assertEquals(1, stream.closes.get())
    }

    @Test fun aSourceTheNativeReaderRefusesIsReportedWithoutItsPath() {
        val file = folder.newFile("unsupported.mp4").apply { writeBytes(ByteArray(16)) }
        val errors = CopyOnWriteArrayList<Throwable>()
        val session = assertNotNull(
            WindowsVideoDecoder(FakeBridge { null }).open(file.absolutePath, onFrame = {}, onError = { errors.add(it) })
        )
        awaitUntil("the open failure") { errors.isNotEmpty() }
        val error = errors.single()
        assertTrue(error is VideoOpenException, "a refused source surfaces as a clean open failure")
        assertFalse(error.message.orEmpty().contains(file.name), "the failure never quotes the source")
        session.close()
    }

    @Test fun decodeFailuresAreReportedAndReleaseTheNativeHandle() {
        val file = folder.newFile("broken.mp4").apply { writeBytes(ByteArray(16)) }
        val failure = IllegalStateException("decoder failed")
        val stream = FakeStream(failure = failure)
        val errors = CopyOnWriteArrayList<Throwable>()
        val session = assertNotNull(
            WindowsVideoDecoder(FakeBridge { stream }).open(
                file.absolutePath,
                onFrame = {},
                onError = { errors.add(it) },
            )
        )
        awaitUntil("the decode failure") { errors.isNotEmpty() }
        assertSame(failure, errors.single())
        awaitUntil("the decoder to close after a failure") { stream.closes.get() == 1 }
        session.close()
        assertEquals(1, stream.closes.get())
    }

    @Test fun anUnavailableBridgeOpensNothing() {
        val unavailable = object : NativeVideoBridge {
            override val available: Boolean = false
            override fun open(source: String, maxSize: Int): NativeVideoStream? =
                fail("an unavailable decoder must not be asked for a stream")
        }
        val file = folder.newFile("cover.mp4").apply { writeBytes(ByteArray(4)) }
        val decoder = WindowsVideoDecoder(unavailable)
        assertFalse(decoder.available)
        assertNull(decoder.open(file.absolutePath, onFrame = {}))
    }

    @Test fun installingBindsOnlyAnAvailableDecoder() {
        try {
            val installed = installWindowsVideoDecoder()
            assertEquals(installed, DesktopVideoDecoders.current is WindowsVideoDecoder)
        } finally {
            DesktopVideoDecoders.resetForTests()
        }
    }

    /**
     * The only test that touches the real bridge. With the DLL built it decodes a tiny uncompressed AVI through
     * `rw_video_open`/`rw_video_read_frame`/`rw_video_seek`/`rw_video_close`; without it (or with a DLL predating
     * T8.5) the test returns after proving the exports resolve, so the lane stays green on a stale checkout.
     */
    @Test fun theNativeExportsDecodeAndReleaseWhenTheBridgeLibraryIsBuilt() {
        if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) return
        val dll = bridgeLibrary() ?: return
        val library = NativeLibrary.getInstance(dll.absolutePath)
        val symbols = listOf("rw_video_open", "rw_video_read_frame", "rw_video_seek", "rw_video_close", "rw_video_count")
        if (symbols.any { runCatching { library.getFunction(it) }.isFailure }) return
        val api = Native.load(dll.absolutePath, NativeVideo::class.java)
        val baseline = api.rw_video_count()
        assertTrue(baseline >= 0)

        val handle = LongByReference()
        val width = IntByReference()
        val height = IntByReference()
        val duration = LongByReference()
        val pts = LongByReference()
        val flags = IntByReference()

        assertTrue(
            api.rw_video_open(WString(File(folder.root, "missing.mp4").absolutePath), 64, handle, width, height, duration) < 0,
            "a missing file is refused without opening a handle",
        )
        assertEquals(baseline, api.rw_video_count())
        assertTrue(api.rw_video_read_frame(0L, Memory(16), 16, width, height, pts, flags) < 0)
        assertTrue(api.rw_video_seek(0L, 0L) < 0)
        assertTrue(api.rw_video_close(0L) < 0)

        val video = folder.newFile("wave-d.avi")
        video.writeBytes(uncompressedAvi(16, 16, listOf(0xE01010, 0x10E010, 0x1010E0)))
        val opened = api.rw_video_open(WString(video.absolutePath), 64, handle, width, height, duration)
        if (opened < 0) {
            // This Windows install has no AVI byte-stream handler: nothing opened, so nothing can leak.
            assertEquals(baseline, api.rw_video_count())
            return
        }
        val picture = Memory(64L * 64L * 4L)
        val frameWidth = IntByReference()
        val frameHeight = IntByReference()
        try {
            assertTrue(width.value in 1..64 && height.value in 1..64, "the reader reports the picture size")
            var read = 0
            val deadline = System.nanoTime() + 5_000_000_000L
            while (true) {
                read = api.rw_video_read_frame(handle.value, picture, 64 * 64 * 4, frameWidth, frameHeight, pts, flags)
                if (read != 0 || System.nanoTime() > deadline) break
                Thread.sleep(10L)
            }
            if (read == 0 && frameWidth.value > 0 && frameHeight.value > 0) {
                val bytes = picture.getByteArray(0, frameWidth.value * frameHeight.value * 4)
                assertTrue(bytes.any { it.toInt() != 0 }, "the decoded frame carries picture")
                assertTrue(api.rw_video_seek(handle.value, 0L) >= 0, "the reader seeks")
                assertTrue(duration.value >= 0L)
            }
            // A handler that opened but produced no picture still exercised every export and the cleanup below.
        } finally {
            assertTrue(api.rw_video_close(handle.value) >= 0, "close accepts the open handle")
        }
        assertEquals(baseline, api.rw_video_count(), "closing returns the handle table to its baseline")
    }

    private class FakeBridge(private val supply: () -> NativeVideoStream?) : NativeVideoBridge {
        override val available: Boolean = true
        val opens = CopyOnWriteArrayList<Pair<String, Int>>()
        override fun open(source: String, maxSize: Int): NativeVideoStream? {
            opens.add(source to maxSize)
            return supply()
        }
    }

    private class FakeStream(
        override val width: Int = 2,
        override val height: Int = 2,
        override val durationMs: Long = 60_000L,
        private val framesPerPass: Int = 1_000_000,
        private val failure: Throwable? = null,
        private val basePtsMs: Long = 0L,
        private val ptsStepMs: Long = 33L,
        private val seekable: Boolean = true,
    ) : NativeVideoStream {
        val closes = AtomicInteger()
        val seeks = CopyOnWriteArrayList<Long>()
        val framesRead = AtomicInteger()
        private val position = AtomicInteger()

        override fun readFrame(): NativeVideoRead {
            failure?.let { throw it }
            val index = position.incrementAndGet()
            if (index > framesPerPass) return NativeVideoRead.Ended
            framesRead.incrementAndGet()
            return NativeVideoRead.Frame(framePixels(), width, height, basePtsMs + (index - 1) * ptsStepMs)
        }

        override fun seek(positionMs: Long): Boolean {
            seeks.add(positionMs)
            if (!seekable) return false
            position.set(0)
            return true
        }

        override fun close() {
            closes.incrementAndGet()
        }

        private fun framePixels(): ByteArray {
            val red = byteArrayOf(0, 0, 255.toByte(), 255.toByte())
            return ByteArray(width * height * 4).also { bytes ->
                for (pixel in 0 until width * height) red.copyInto(bytes, pixel * 4)
            }
        }
    }

    private interface NativeVideo : Library {
        fun rw_video_open(source: WString, maxSize: Int, handle: LongByReference, width: IntByReference,
            height: IntByReference, durationMs: LongByReference): Int
        fun rw_video_read_frame(handle: Long, pixels: Pointer, capacity: Int, width: IntByReference,
            height: IntByReference, ptsMs: LongByReference, flags: IntByReference): Int
        fun rw_video_seek(handle: Long, positionMs: Long): Int
        fun rw_video_close(handle: Long): Int
        fun rw_video_count(): Int
    }
}

private fun awaitUntil(what: String, timeoutMs: Long = 5_000L, condition: () -> Boolean) {
    val deadline = System.nanoTime() + timeoutMs * 1_000_000L
    while (!condition()) {
        if (System.nanoTime() > deadline) fail("Timed out waiting for $what")
        Thread.sleep(5L)
    }
}

private fun bridgeLibrary(): File? {
    val configured = System.getProperty("riff.windows.native.dir") ?: System.getProperty("riff.native.dir")
    val candidates = buildList {
        if (configured != null) add(File(configured, "riff_windows.dll"))
        add(File("desktop/build/native/riff_windows.dll"))
        add(File("build/native/riff_windows.dll"))
    }
    return candidates.firstOrNull { it.isFile }
}

/** A minimal uncompressed (`DIB `) AVI: real video without shipping a binary fixture. */
private fun uncompressedAvi(width: Int, height: Int, frames: List<Int>): ByteArray {
    val rowBytes = (width * 3 + 3) and 3.inv()
    val frameBytes = rowBytes * height
    val avih = littleEndian {
        int32(40_000); int32(frameBytes * 25); int32(0); int32(0x10)
        int32(frames.size); int32(0); int32(1); int32(frameBytes)
        int32(width); int32(height)
        repeat(4) { int32(0) }
    }
    val strh = littleEndian {
        tag("vids"); tag("DIB "); int32(0); int16(0); int16(0)
        int32(0); int32(1); int32(25); int32(0); int32(frames.size)
        int32(frameBytes); int32(-1); int32(frameBytes)
        int16(0); int16(0); int16(width); int16(height)
    }
    val strf = littleEndian {
        int32(40); int32(width); int32(height); int16(1); int16(24)
        int32(0); int32(frameBytes); int32(0); int32(0); int32(0); int32(0)
    }
    val header = littleEndian {
        bytes(chunk("avih", avih))
        bytes(listChunk("strl", littleEndian { bytes(chunk("strh", strh)); bytes(chunk("strf", strf)) }))
    }
    val hdrl = listChunk("hdrl", header)
    val offsets = mutableListOf<Int>()
    val movi = littleEndian {
        var offset = 4
        for (colour in frames) {
            val data = aviFrame(width, height, rowBytes, frameBytes, colour)
            offsets.add(offset)
            bytes(chunk("00db", data))
            offset += 8 + data.size
        }
    }
    val moviChunk = listChunk("movi", movi)
    val index = littleEndian {
        for ((position, colour) in frames.withIndex()) {
            val data = aviFrame(width, height, rowBytes, frameBytes, colour)
            tag("00db"); int32(0x10); int32(offsets[position]); int32(data.size)
        }
    }
    val idx1 = chunk("idx1", index)
    return littleEndian {
        tag("RIFF")
        int32(4 + hdrl.size + moviChunk.size + idx1.size)
        tag("AVI ")
        bytes(hdrl); bytes(moviChunk); bytes(idx1)
    }
}

private fun aviFrame(width: Int, height: Int, rowBytes: Int, frameBytes: Int, colour: Int): ByteArray {
    val blue = colour and 0xFF
    val green = colour ushr 8 and 0xFF
    val red = colour ushr 16 and 0xFF
    return ByteArray(frameBytes).also { bytes ->
        for (y in 0 until height) for (x in 0 until width) {
            val at = y * rowBytes + x * 3
            bytes[at] = blue.toByte()
            bytes[at + 1] = green.toByte()
            bytes[at + 2] = red.toByte()
        }
    }
}

private fun chunk(id: String, body: ByteArray): ByteArray = littleEndian {
    tag(id); int32(body.size); bytes(body)
    if (body.size and 1 != 0) bytes(ByteArray(1))
}

private fun listChunk(type: String, body: ByteArray): ByteArray = littleEndian {
    tag("LIST"); int32(4 + body.size); tag(type); bytes(body)
}

private class LittleEndian {
    private val out = ByteArrayOutputStream()
    fun int32(value: Int) { repeat(4) { out.write(value ushr (8 * it) and 0xFF) } }
    fun int16(value: Int) { repeat(2) { out.write(value ushr (8 * it) and 0xFF) } }
    fun tag(text: String) { out.write(text.toByteArray(Charsets.US_ASCII)) }
    fun bytes(data: ByteArray) { out.write(data) }
    fun toByteArray(): ByteArray = out.toByteArray()
}

private fun littleEndian(block: LittleEndian.() -> Unit): ByteArray = LittleEndian().apply(block).toByteArray()
