package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.*

/** Desktop list K2 (22 December 2026): quitting during a download left the song paused until it was started again by hand. */
class DownloadCloseTest {
    private val bytes = "fake encoded bytes, long enough for two reads".toByteArray()
    private val track = TrackRecord(Scopes.GUEST, "youtube:abcdefghijk", "Recording", "Performer", durationMs = 10_000, sourceKind = "youtube")

    /** With [stall], the first read never ends by itself: it fails when the source is closed, as a cut connection does. */
    private inner class Source(private val stall: CountDownLatch?, private val reading: CountDownLatch) : CachedByteSource(10_000) {
        private val closed = CountDownLatch(1)
        override fun length() = bytes.size.toLong()
        override fun readAt(position: Long, target: ByteArray, offset: Int, count: Int): Int {
            if (position >= bytes.size) return -1
            reading.countDown()
            if (stall != null) { closed.await(20, TimeUnit.SECONDS); throw java.io.IOException("Stream closed") }
            val n = minOf(count, bytes.size - position.toInt()); System.arraycopy(bytes, position.toInt(), target, offset, n); return n
        }
        override fun close() { closed.countDown() }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000L
        while (!condition()) { check(System.nanoTime() < end) { "Timed out: $what" }; Thread.sleep(10) }
    }

    @Test fun aSongCutOffByQuittingGoesOnAtTheNextStart() {
        val root = kotlin.io.path.createTempDirectory("riff-download-close").toFile()
        try {
            SqliteLibraryRepository(File(root, "db")).use { store ->
                val reading = CountDownLatch(1)
                DesktopDownloads(store, File(root, "downloads"), { Source(CountDownLatch(1), reading) }, verify = {}).use { downloads ->
                    downloads.request(track)
                    assertTrue(reading.await(15, TimeUnit.SECONDS), "the download has started")
                }
                val left = DownloadRepository(store).get(track.scope, track.id)?.state
                assertEquals(DownloadState.Queued, left, "it waits its turn, not for the listener")
                DesktopDownloads(store, File(root, "downloads"), { Source(null, CountDownLatch(1)) }, verify = {}).use { downloads ->
                    waitFor("it finishes by itself") { downloads.repository.get(track.scope, track.id)?.state == DownloadState.Complete }
                }
            }
        } finally { root.deleteRecursively() }
    }

    @Test fun aSongTheListenerPausedStaysPaused() {
        val root = kotlin.io.path.createTempDirectory("riff-download-pause").toFile()
        try {
            SqliteLibraryRepository(File(root, "db")).use { store ->
                val reading = CountDownLatch(1)
                DesktopDownloads(store, File(root, "downloads"), { Source(CountDownLatch(1), reading) }, verify = {}).use { downloads ->
                    downloads.request(track)
                    assertTrue(reading.await(15, TimeUnit.SECONDS))
                    downloads.pause(track.scope, track.id)
                    waitFor("it pauses") { downloads.repository.get(track.scope, track.id)?.state == DownloadState.Paused }
                }
                assertEquals(DownloadState.Paused, DownloadRepository(store).get(track.scope, track.id)?.state)
            }
        } finally { root.deleteRecursively() }
    }
}
