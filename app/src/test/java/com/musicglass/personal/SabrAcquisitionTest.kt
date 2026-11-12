package com.musicglass.personal

import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Roadmap 4.4: readers of one SABR key share one download, at any offset. */
class SabrAcquisitionTest {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @After fun close() = scope.cancel()

    private val song = ByteArray(3 * 1024 * 1024) { (it * 31 + it / 7).toByte() }
    private val downloads = AtomicInteger()

    private fun acquisition(memoryCap: Int = 1024 * 1024, graceMs: Long = 10_000, fail: CompletableDeferred<Unit>? = null) =
        SabrAcquisition(scope, { emit ->
            downloads.incrementAndGet()
            var at = 0
            while (at < song.size) {
                val next = minOf(song.size, at + 64 * 1024)
                emit(song.copyOfRange(at, next)); at = next
                if (fail != null && at >= song.size / 2) { fail.await(); throw IllegalStateException("network gone") }
            }
        }, memoryCap, { folder.newFile() }, readAhead = Long.MAX_VALUE, graceMs = graceMs)

    private fun SabrAcquisition.readAll(from: Long, length: Int): ByteArray {
        val out = ByteArray(length); var got = 0
        while (got < length) { val n = read(from + got, out, got, length - got) { true }; if (n < 0) break; got += n }
        return out.copyOf(got)
    }

    @Test fun aReopenFurtherOnReadsWhatArrivedWithoutDownloadingAgain() {
        val a = acquisition()
        assertTrue(a.attach())
        assertArrayEquals(song.copyOfRange(0, 1024 * 1024), a.readAll(0, 1024 * 1024))
        a.detach()
        // Media3 reopens at 512 kB and then reads past the memory cap into the spilled part.
        assertTrue(a.attach())
        assertArrayEquals(song.copyOfRange(512 * 1024, song.size), a.readAll(512 * 1024L, song.size))
        assertEquals(1, downloads.get())
        a.detach()
    }

    @Test fun twoReadersAtDifferentOffsetsShareOneDownload() {
        val a = acquisition()
        a.attach(); a.attach()
        assertArrayEquals(song.copyOfRange(2_000_000, 2_100_000), a.readAll(2_000_000, 100_000))
        assertArrayEquals(song.copyOfRange(10, 5000), a.readAll(10, 4990))
        assertEquals(-1, a.read(song.size.toLong(), ByteArray(1), 0, 1) { true })
        assertEquals(1, downloads.get())
    }

    @Test fun aFailureReachesEveryReaderAsAPlaybackFailure() {
        val fail = CompletableDeferred<Unit>()
        val a = acquisition(fail = fail)
        a.attach(); a.attach()
        fail.complete(Unit)
        repeat(2) {
            val error = runCatching { a.readAll(0, song.size) }.exceptionOrNull()
            assertTrue("$error", error is SabrPlaybackFailure)
        }
    }

    @Test fun whatArrivedIsFreedOnceNobodyReadsForTheGracePeriod() {
        val a = acquisition(graceMs = 50)
        a.attach(); a.readAll(0, 1000); a.detach()
        val until = System.currentTimeMillis() + 5_000
        while (!a.isFreed && System.currentTimeMillis() < until) Thread.sleep(10)
        assertTrue(a.isFreed)
        // A freed acquisition takes no new readers; the registry makes a new one.
        assertEquals(false, a.attach())
        assertTrue(runCatching { a.read(0, ByteArray(1), 0, 1) { true } }.exceptionOrNull() is IOException)
    }

    @Test fun theRegistryHandsTheSameDownloadToEveryReaderOfAKey() {
        val first = SabrAcquisitions.attach("sabr:test-key") { emit -> downloads.incrementAndGet(); emit(byteArrayOf(1, 2, 3)) }
        val second = SabrAcquisitions.attach("sabr:test-key") { emit -> downloads.incrementAndGet(); emit(byteArrayOf(9)) }
        assertTrue(first === second)
        assertEquals(3, first.read(0, ByteArray(3), 0, 3) { true })
        SabrAcquisitions.close("sabr:test-key")
        assertTrue(first.isFreed)
        assertEquals(1, downloads.get())
    }
}
