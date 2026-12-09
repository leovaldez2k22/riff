package com.musicglass.desktop

import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Owner, 9 December 2026: streamed video pictures (SABR download, loopback serving, frames held to the sound). */
class VideoPictureTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun byteRangesFollowRfc7233() {
        assertEquals(0L to 99L, parseByteRange("bytes=0-", 100))
        assertEquals(10L to 19L, parseByteRange("bytes=10-19", 100))
        assertEquals(90L to 99L, parseByteRange("bytes=90-500", 100))
        assertEquals(80L to 99L, parseByteRange("bytes=-20", 100))
        assertNull(parseByteRange("bytes=100-", 100), "a start past the end is unsatisfiable")
        assertNull(parseByteRange("bytes=20-10", 100))
        assertNull(parseByteRange(null, 100))
    }

    @Test fun onlyAServedPictureOnThisMachineIsAcceptedOverPlainHttp() {
        val token = "0123456789abcdef0123456789abcdef"
        assertEquals("http://127.0.0.1:5000/v/$token", validateVideoSource("http://127.0.0.1:5000/v/$token"))
        assertNull(validateVideoSource("http://127.0.0.2:5000/v/$token"))
        assertNull(validateVideoSource("http://127.0.0.1:5000/other/$token"))
        assertNull(validateVideoSource("http://example.com/v/$token"))
    }

    @Test fun aRangeNotYetDownloadedWaitsForItsBytes() {
        val growing = GrowingVideoFile(folder.newFile("p.webm"), 8L)
        val url = LoopbackVideoServer.publish(growing)
        try {
            growing.append(byteArrayOf(1, 2, 3, 4))
            val later = thread { Thread.sleep(300); growing.append(byteArrayOf(5, 6, 7, 8)); growing.finish() }
            val connection = URI(url).toURL().openConnection() as HttpURLConnection
            connection.setRequestProperty("Range", "bytes=2-")
            assertEquals(206, connection.responseCode)
            assertEquals("bytes 2-7/8", connection.getHeaderField("Content-Range"))
            assertContentEquals(byteArrayOf(3, 4, 5, 6, 7, 8), connection.inputStream.use { it.readAllBytes() })
            later.join()
        } finally {
            LoopbackVideoServer.withdraw(url)
            growing.close()
        }
        val gone = URI(url).toURL().openConnection() as HttpURLConnection
        assertEquals(404, gone.responseCode, "a closed picture is no longer served")
    }

    @Test fun aSyncedPictureHoldsFramesForTheClockAndJumpsWithIt() {
        val stream = ClockStream()
        val decoder = WindowsVideoDecoder(bridge = object : NativeVideoBridge {
            override val available = true
            override fun open(source: String, maxSize: Int): NativeVideoStream = stream
        })
        val clock = AtomicLong(0L)
        val shown = AtomicInteger()
        val session = decoder.openSynced(folder.newFile("clip.webm").absolutePath, 64, { clock.get() }, { shown.incrementAndGet() })!!
        try {
            waitFor { shown.get() >= 1 }
            Thread.sleep(150)
            assertTrue(shown.get() <= 2, "frames ahead of a still clock are held, not shown (${shown.get()})")
            clock.set(60_000L)
            waitFor { stream.seeks.any { it >= 60_000L } }
            waitFor { stream.lastShownPts.get() >= 60_000L }
        } finally {
            session.close()
        }
    }

    private fun waitFor(condition: () -> Boolean) {
        val until = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < until) { "timed out" }
            Thread.sleep(10)
        }
    }

    /** Frames every 40 ms from the last seek; records seeks and the newest frame handed out. */
    private class ClockStream : NativeVideoStream {
        override val width = 2
        override val height = 2
        override val durationMs = 600_000L
        val seeks = CopyOnWriteArrayList<Long>()
        val lastShownPts = AtomicLong(-1)
        private val next = AtomicLong(0)
        override fun readFrame(): NativeVideoRead {
            val pts = next.getAndAdd(40)
            lastShownPts.set(pts)
            return NativeVideoRead.Frame(ByteArray(16), 2, 2, pts)
        }
        override fun seek(positionMs: Long): Boolean { seeks.add(positionMs); next.set(positionMs); return true }
        override fun close() {}
    }
}
