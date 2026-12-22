package com.musicglass.desktop

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.net.URI
import kotlin.test.*

/**
 * Owner, 19 November 2026: the desktop loads the whole song in the background, as the phone does, gives way to playback
 * (a seek moves the fill), keeps Data saver's one minute ahead, and lets the audio cache use the drive while leaving
 * 2 GB free. Everything runs against a local server; no provider or audio is touched.
 */
class WholeSongLoadingTest {
    private class Server(val bytes: ByteArray, val delayMs: Long = 0) : AutoCloseable {
        val requests = mutableListOf<Long>()
        /** An error status to answer with in place of the song; 0 for none. */
        @Volatile var refuse = 0
        @Volatile var refused = 0
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = java.util.concurrent.Executors.newFixedThreadPool(4)
            createContext("/audio") { request ->
                val status = refuse
                if (status != 0) { refused++; request.sendResponseHeaders(status, -1); request.close(); return@createContext }
                val range = Regex("bytes=(\\d+)-(\\d+)").matchEntire(request.requestHeaders.getFirst("Range"))!!
                val start = range.groupValues[1].toInt(); val end = minOf(range.groupValues[2].toInt(), bytes.lastIndex)
                synchronized(requests) { requests += start / 262_144L }
                if (delayMs > 0) Thread.sleep(delayMs)
                val body = bytes.copyOfRange(start, end + 1)
                request.responseHeaders.add("Content-Range", "bytes $start-$end/${bytes.size}")
                request.responseHeaders.add("ETag", "\"whole-v1\"")
                request.sendResponseHeaders(206, body.size.toLong()); request.responseBody.use { it.write(body) }
            }
            start()
        }
        val uri get() = URI("http://127.0.0.1:${server.address.port}/audio")
        fun seen() = synchronized(requests) { requests.toList() }
        override fun close() { server.stop(0); (server.executor as java.util.concurrent.ExecutorService).shutdownNow() }
    }

    private fun waitFor(timeoutMs: Long = 15_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) { check(System.currentTimeMillis() < deadline) { "timed out" }; Thread.sleep(20) }
    }

    private fun song(blocks: Int) = ByteArray(blocks * 262_144 - 1000) { (it * 13 + it / 7).toByte() }

    @Test fun theWholeSongLoadsInTheBackgroundOnceItStarts() {
        val bytes = song(12)
        val directory = kotlin.io.path.createTempDirectory("riff-whole").toFile()
        Server(bytes).use { server ->
            try {
                HttpRangeByteSource(server.uri, emptyMap(), directory, durationMs = 240_000, loadWholeSong = true).use { source ->
                    val target = ByteArray(4096); source.readAt(0, target, 0, target.size)
                    waitFor { source.fullyLoaded }
                    assertTrue(source.backgroundBytes > 0, "the fill fetched the rest")
                    assertEquals(bytes.size.toLong(), source.loadedThroughByte(), "the seek bar shows it all loaded")
                    val before = source.networkBytes
                    val all = ByteArray(bytes.size); var at = 0
                    while (at < all.size) at += source.readAt(at.toLong(), all, at, all.size - at)
                    assertContentEquals(bytes, all)
                    assertEquals(before, source.networkBytes, "playing it through needs no more requests")
                    assertEquals((0L until 12L).toSet(), server.seen().toSet(), "each block once")
                    assertEquals(12, server.seen().size, "no block fetched twice")
                    val copy = File(directory, "snapshot.media")
                    assertTrue(source.cachedEncodedSnapshot(copy), "Automix can read the whole song")
                    copy.delete()
                    // Automix waits for exactly these: the outgoing song's tail and the incoming song's head.
                    assertNotNull(source.cachedTailSnapshot(), "the tail Automix analyses is on disk").close()
                    assertNotNull(source.cachedHeadSnapshot(), "the head Automix analyses is on disk").close()
                }
            } finally { directory.deleteRecursively() }
        }
    }

    @Test fun aSeekMovesTheFillToTheNewPlace() {
        val bytes = song(40)
        val directory = kotlin.io.path.createTempDirectory("riff-whole-seek").toFile()
        Server(bytes, delayMs = 60).use { server ->
            try {
                HttpRangeByteSource(server.uri, emptyMap(), directory, durationMs = 600_000, loadWholeSong = true).use { source ->
                    val target = ByteArray(4096); source.readAt(0, target, 0, target.size)
                    waitFor { server.seen().size >= 3 }
                    source.readAt(30L * 262_144 + 10, target, 0, target.size)
                    assertContentEquals(bytes.copyOfRange(30 * 262_144 + 10, 30 * 262_144 + 10 + 4096), target)
                    waitFor { 31L in server.seen() }
                    val order = server.seen()
                    assertTrue(29L !in order || order.indexOf(31L) < order.indexOf(29L),
                        "after the seek the fill goes on from the new place, not from where it was: $order")
                    waitFor(30_000) { source.fullyLoaded }
                    assertEquals(40, server.seen().toSet().size, "and still loads the rest of the song")
                }
            } finally { directory.deleteRecursively() }
        }
    }

    @Test fun dataSaverLoadsOnlyAMinuteAhead() {
        val bytes = song(40)
        val directory = kotlin.io.path.createTempDirectory("riff-whole-saver").toFile()
        Server(bytes).use { server ->
            try {
                // Ten minutes over 40 blocks: one minute is just under four blocks, so blocks 0 to 3.
                HttpRangeByteSource(server.uri, emptyMap(), directory, durationMs = 600_000, loadWholeSong = true,
                    aheadLimitMs = { DATA_SAVER_AHEAD_MS }).use { source ->
                    val target = ByteArray(4096); source.readAt(0, target, 0, target.size)
                    waitFor { 3L in server.seen() }
                    Thread.sleep(1_500)
                    assertTrue(server.seen().max() <= 4L, "no more than a minute ahead: ${server.seen()}")
                    assertFalse(source.fullyLoaded)
                }
            } finally { directory.deleteRecursively() }
        }
    }

    @Test fun closingTheSongStopsTheFill() {
        val bytes = song(40)
        val directory = kotlin.io.path.createTempDirectory("riff-whole-close").toFile()
        Server(bytes, delayMs = 80).use { server ->
            try {
                val source = HttpRangeByteSource(server.uri, emptyMap(), directory, durationMs = 600_000, loadWholeSong = true)
                val target = ByteArray(4096); source.readAt(0, target, 0, target.size)
                waitFor { server.seen().size >= 3 }
                source.close()
                Thread.sleep(200)
                val atClose = server.seen().size
                Thread.sleep(800)
                assertEquals(atClose, server.seen().size, "no request after the song closed")
                assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".media") }, "its temporary file is gone")
            } finally { directory.deleteRecursively() }
        }
    }

    @Test fun downloadsAndOrdinarySourcesDoNotFill() {
        val bytes = song(12)
        val directory = kotlin.io.path.createTempDirectory("riff-whole-off").toFile()
        Server(bytes).use { server ->
            try {
                HttpRangeByteSource(server.uri, emptyMap(), directory, durationMs = 240_000).use { source ->
                    val target = ByteArray(4096); source.readAt(0, target, 0, target.size)
                    Thread.sleep(800)
                    assertEquals(listOf(0L), server.seen(), "without loadWholeSong only what is read is fetched")
                    assertEquals(0L, source.backgroundBytes)
                }
            } finally { directory.deleteRecursively() }
        }
    }

    /** Desktop list M2: a drop longer than the fill's quick retries used to end it for the rest of the song. */
    @Test fun theFillGoesOnAfterALongConnectionDrop() {
        val bytes = song(12)
        val directory = kotlin.io.path.createTempDirectory("riff-whole-drop").toFile()
        Server(bytes).use { server ->
            try {
                HttpRangeByteSource(server.uri, emptyMap(), directory, durationMs = 240_000, loadWholeSong = true, fillBackoffMs = 20).use { source ->
                    val target = ByteArray(4096); source.readAt(0, target, 0, target.size)
                    server.refuse = 503
                    waitFor { server.refused >= HttpRangeByteSource.FILL_MAX_FAILURES }
                    Thread.sleep(300)
                    server.refuse = 0
                    waitFor { source.fullyLoaded }
                }
            } finally { directory.deleteRecursively() }
        }
    }

    /** Desktop list M3: an expired address was renewed only once playback had run into the gap. */
    @Test fun theFillAsksForANewAddressItself() {
        val bytes = song(12)
        val directory = kotlin.io.path.createTempDirectory("riff-whole-renew").toFile()
        val asked = java.util.concurrent.atomic.AtomicInteger()
        Server(bytes).use { server ->
            try {
                HttpRangeByteSource(server.uri, emptyMap(), directory, durationMs = 240_000, representationKey = "song|opus", loadWholeSong = true,
                    refreshLease = { asked.incrementAndGet(); server.refuse = 0; MediaLease(server.uri, emptyMap(), "song|opus") }).use { source ->
                    val target = ByteArray(4096); source.readAt(0, target, 0, target.size)
                    server.refuse = 403
                    waitFor { source.fullyLoaded }
                    assertTrue(asked.get() <= 1, "one new address is enough: ${asked.get()}")
                }
            } finally { directory.deleteRecursively() }
        }
    }

    @Test fun aNewAddressThatIsRefusedTooIsNotAskedForOverAndOver() {
        val bytes = song(12)
        val directory = kotlin.io.path.createTempDirectory("riff-whole-refused").toFile()
        val asked = java.util.concurrent.atomic.AtomicInteger()
        Server(bytes).use { server ->
            try {
                HttpRangeByteSource(server.uri, emptyMap(), directory, durationMs = 240_000, representationKey = "song|opus", loadWholeSong = true, fillBackoffMs = 200,
                    refreshLease = { asked.incrementAndGet(); MediaLease(server.uri, emptyMap(), "song|opus") }).use { source ->
                    val target = ByteArray(4096); source.readAt(0, target, 0, target.size)
                    server.refuse = 403
                    waitFor { asked.get() > 0 }
                    Thread.sleep(2_500)
                    assertTrue(asked.get() in 1..3, "asked ${asked.get()} times in 2.5 s; waits of 1 s and 2 s lie between")
                    server.refuse = 0
                    waitFor { source.fullyLoaded }
                }
            } finally { directory.deleteRecursively() }
        }
    }

    @Test fun theCacheHasNoSizeCapButLeavesTwoGigabytesFree() {
        val root = kotlin.io.path.createTempDirectory("riff-free-space").toFile()
        try {
            val block = ByteArray(1000) { it.toByte() }
            var usable = CACHE_KEEP_FREE_BYTES + 50L * 1024 * 1024
            PersistentAudioBlocks(root, "song-a", budget = 0, keepFreeBytes = CACHE_KEEP_FREE_BYTES, usableSpace = { usable }).use { cache ->
                cache.write(0, 1000, block)
                assertNotNull(cache.read(0), "with room to spare a block is kept, whatever the old size budget said")
            }
            usable = CACHE_KEEP_FREE_BYTES - 1
            PersistentAudioBlocks(root, "song-b", budget = Long.MAX_VALUE / 4, keepFreeBytes = CACHE_KEEP_FREE_BYTES, usableSpace = { usable }).use { cache ->
                cache.write(0, 1000, block)
                assertNull(cache.read(0), "a drive under 2 GB free takes no more audio")
            }
            assertTrue(File(root, com.musicglass.data.SqliteLibraryRepository.digest("song-a")).listFiles().orEmpty()
                .none { it.name.endsWith(".block") }, "the song played longest ago made room")
        } finally { root.deleteRecursively() }
    }
}
