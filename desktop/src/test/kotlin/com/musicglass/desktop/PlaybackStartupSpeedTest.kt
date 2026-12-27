package com.musicglass.desktop

import com.metrolist.innertubex.extraction.ExtractedStream
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

/** docs/desktop/playback-startup-speed-plan-2026-11-25.md, Phases 0–3, against a local range server (no real network). */
class PlaybackStartupSpeedTest {
    private lateinit var root: File
    private var previousData: String? = null
    private lateinit var server: HttpServer
    private val bytes = ByteArray(700_000) { (it * 13).toByte() }
    private val mediaRequests = AtomicInteger()
    private val connections = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()
    private val lookups = AtomicInteger()
    @Volatile private var lmt = "1"

    @Before fun start() {
        root = kotlin.io.path.createTempDirectory("riff-startup-speed-").toFile()
        previousData = System.getProperty("riff.data.dir"); System.setProperty("riff.data.dir", root.path)
        DesktopStartupTimings.clearForTest()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/media") { exchange ->
            mediaRequests.incrementAndGet(); connections += exchange.remoteAddress.port
            val range = Regex("bytes=(\\d+)-(\\d+)").matchEntire(exchange.requestHeaders.getFirst("Range"))!!
            val first = range.groupValues[1].toInt(); val last = minOf(range.groupValues[2].toInt(), bytes.lastIndex)
            val body = bytes.copyOfRange(first, last + 1)
            exchange.responseHeaders.add("Content-Range", "bytes $first-$last/${bytes.size}")
            exchange.sendResponseHeaders(206, body.size.toLong()); exchange.responseBody.use { it.write(body) }
        }
        server.executor = java.util.concurrent.Executors.newFixedThreadPool(4)
        server.start()
    }

    @After fun stop() {
        server.stop(0)
        if (previousData == null) System.clearProperty("riff.data.dir") else System.setProperty("riff.data.dir", previousData!!)
        root.deleteRecursively()
    }

    private fun stream(id: String) = ExtractedStream(videoId = id, audioUrl = "http://127.0.0.1:${server.address.port}/media?lmt=$lmt&sig=s",
        headers = emptyMap(), contentLengthBytes = bytes.size.toLong(), itag = 251, mimeType = "audio/webm", codecs = "opus", bitrate = 128000,
        loudnessDb = -7.0, expiresAt = kotlin.time.Instant.fromEpochMilliseconds(System.currentTimeMillis() + 3_600_000), sampleRate = 48000,
        clientName = "test", profileId = "test", requireBoundedRange = true, rangeChunkSizeBytes = 262144)

    private fun provider(policy: DesktopStreamingPolicy = DesktopStreamingPolicy()) = DesktopProvider(File(root, "provider"), policy = { policy },
        networkCost = { WindowsNetworkCost.Result(1) }, extractOverride = { id, _ -> lookups.incrementAndGet(); stream(id) })

    @Test fun eachNetworkOpenRecordsLabelsAndNumbersOnly() = runBlocking {
        provider().use { provider ->
            provider.openAudio("abcdefghijk").use { source ->
                val timing = assertNotNull(source.startupTiming)
                assertEquals("network", timing.source)
                assertTrue(timing.resolveMs >= 0 && timing.openMs >= 0 && timing.decoderMs == null)
                val text = timing.toString() + timing.json().toString()
                for (secret in listOf("abcdefghijk", "127.0.0.1", "sig", "media")) assertFalse(secret in text, "timing names $secret: $text")
            }
        }
    }

    /** All of block 0; since Phase 4 a read returns the bytes that have arrived, so this reads until it has them all. */
    private fun readBlockZero(source: CachedByteSource): Int { val target = ByteArray(262144); var got = 0; while (got < target.size) { val n = source.readAt(got.toLong(), target, got, target.size - got); if (n <= 0) break; got += n }; return got }

    /** Phase 1: two songs opened one after the other reuse one pooled media connection. */
    @Test fun songsShareOneMediaConnection() = runBlocking {
        provider().use { provider ->
            provider.openAudio("abcdefghijk", download = true).use { assertEquals(262144, readBlockZero(it)) }
            provider.openAudio("bcdefghijkl", download = true).use { assertEquals(262144, readBlockZero(it)) }
        }
        assertEquals(2, mediaRequests.get())
        assertEquals(1, connections.size, "the second song opened a new connection")
    }

    /**
     * Phase 2: opening a song walks the cache only when its running count is near the limit. A folder another process
     * added stays until the count is near the limit, and then eviction still removes it.
     */
    @Test fun openingASongEvictsOnlyNearTheLimit() {
        val blocks = File(root, "blocks")
        var budget = 6L * 1024 * 1024
        PersistentAudioBlocks(blocks, "representation-a", budgetProvider = { budget }).close()
        val other = File(blocks, "b".repeat(64)).apply { mkdirs() }
        File(other, "0.block").writeBytes(ByteArray(3 * 1024 * 1024)); other.setLastModified(0)
        PersistentAudioBlocks(blocks, "representation-c", budgetProvider = { budget }).close()
        assertTrue(other.isDirectory, "an open below the limit walked and evicted the cache")
        budget = 3L * 1024 * 1024
        PersistentAudioBlocks(blocks, "representation-d", budgetProvider = { budget }).close()
        assertFalse(other.exists(), "an open near the limit still evicts")
        PersistentAudioBlocks.forgetCountForTest(blocks)
    }

    private fun readAll(source: CachedByteSource): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(65536); var at = 0L
        while (true) { val n = source.readAt(at, buffer, 0, buffer.size); if (n < 0) break; out.write(buffer, 0, n); at += n }
        return out.toByteArray()
    }

    /** Phase 3: the index keeps scopes and qualities apart, survives a new process, and holds at most 512 songs. */
    @Test fun theStreamIndexIsBoundedAndKeepsScopesApart() {
        val file = File(root, "index/stream-index-v1.tsv")
        val entry = DesktopCachedStreamEntry("a".repeat(64), 700_000, 180_000, -7.5)
        DesktopCachedStreamIndex.at(file).put("guest", "abcdefghijk", "HIGH", entry)
        DesktopCachedStreamIndex.forgetForTest(file)
        val index = DesktopCachedStreamIndex.at(file)
        assertEquals(entry, index.get("guest", "abcdefghijk", "HIGH"), "read back from disk")
        assertNull(index.get("account_" + "b".repeat(64), "abcdefghijk", "HIGH"), "another account never hits")
        assertNull(index.get("guest", "abcdefghijk", "LOW"), "another quality never hits")
        for (secret in listOf("http", "sig", "Cookie")) assertFalse(secret in file.readText())
        repeat(600) { index.put("guest", "id%08d".format(it).take(11).padEnd(11, '0'), "HIGH", entry.copy(contentLength = it + 1L)) }
        assertEquals(DesktopCachedStreamIndex.LIMIT, index.size())
        assertNull(index.get("guest", "abcdefghijk", "HIGH"), "the least recently used song left first")
        DesktopCachedStreamIndex.forgetForTest(file)
    }

    /** Phase 3: a song all on disk opens and plays with no lookup and no media request. */
    @Test fun aWholeCachedSongOpensFromDiskWithNoNetwork() = runBlocking {
        provider().use { provider ->
            provider.openAudio("abcdefghijk").use { source ->
                val range = source as HttpRangeByteSource
                val deadline = System.currentTimeMillis() + 10_000
                while (!range.fullyLoaded) { assertTrue(System.currentTimeMillis() < deadline, "the fill loads the song"); Thread.sleep(20) }
            }
        }
        lookups.set(0); mediaRequests.set(0)
        provider().use { provider ->
            provider.openAudio("abcdefghijk").use { source ->
                assertEquals("cache_whole", source.startupTiming?.source); assertEquals(0L, source.startupTiming?.resolveMs)
                assertEquals(-7.0, source.loudnessDb)
                assertContentEquals(bytes, readAll(source))
            }
        }
        assertEquals(0, lookups.get(), "no stream lookup"); assertEquals(0, mediaRequests.get(), "no media request")
    }

    /**
     * Phase 3: a song with only its first block on disk starts from disk and asks for its address when it first needs
     * the network. When the representation changed, the read fails and the next open looks the song up again.
     */
    @Test fun aPartlyCachedSongStartsFromDiskAndLooksUpOnlyWhenItNeedsTheNetwork() = runBlocking {
        val saver = DesktopStreamingPolicy(dataSaver = true) // no duration: the fill stays on the block being played
        // Block 0 read to its last byte, so it is whole and kept. A close while it is still arriving keeps nothing, by
        // design: under the loaded lane of 26 November the bare open-and-close closed first and the next open looked up.
        provider(saver).use { provider -> provider.openAudio("abcdefghijk").use { it.readAt(262_143, ByteArray(1), 0, 1) } }
        lookups.set(0); mediaRequests.set(0)
        provider(saver).use { provider ->
            provider.openAudio("abcdefghijk").use { source ->
                assertEquals("cache_start", source.startupTiming?.source)
                assertEquals(0L, source.startupTiming?.resolveMs, "opened from disk without waiting on lookup")
                assertTrue(lookups.get() in 0..1, "eager lease may already be in flight on cache_start")
                val target = ByteArray(1000)
                assertEquals(1000, source.readAt(1000, target, 0, 1000)); assertEquals(0, mediaRequests.get())
                assertEquals(1000, source.readAt(300_000, target, 0, 1000))
                assertContentEquals(bytes.copyOfRange(300_000, 301_000), target)
                assertEquals(1, lookups.get(), "one lookup for the missing block")
            }
            lmt = "2"
            provider.openAudio("abcdefghijk").use { source ->
                assertEquals("cache_start", source.startupTiming?.source)
                val error = assertFailsWith<java.io.IOException> { source.readAt(600_000, ByteArray(10), 0, 10) }
                assertTrue("reopen" in error.message.orEmpty(), error.message)
            }
            lookups.set(0)
            provider.openAudio("abcdefghijk").use { source -> assertEquals("network", source.startupTiming?.source) }
            // Phase 5: the renewal that found the change looked the song up; the open uses that fresh address.
            assertEquals(0, lookups.get(), "the renewed address was looked up again")
        }
    }

    /** Phase 3: an index entry whose blocks were removed is dropped, and the song is looked up as before. */
    @Test fun removedBlocksFallBackToALookup() = runBlocking {
        provider().use { provider -> provider.openAudio("abcdefghijk").use { readBlockZero(it) } }
        File(root, "audio-cache/verified-blocks").listFiles().orEmpty().filter { it.isDirectory }.forEach { it.deleteRecursively() }
        lookups.set(0)
        // A new provider (as after a restart): the address looked up before is not in memory any more (Phase 5).
        provider().use { provider ->
            provider.openAudio("abcdefghijk").use { source ->
                assertEquals("network", source.startupTiming?.source)
                assertEquals(262144, readBlockZero(source))
            }
            assertEquals(1, lookups.get())
        }
    }

    @Test fun theWorkerKeepsOnlyTheLastSixteenTimings() {
        repeat(20) { DesktopStartupTimings.record(StartupTiming("network", it.toLong(), 1, 2)) }
        val kept = DesktopStartupTimings.snapshot()
        assertEquals(DesktopStartupTimings.LIMIT, kept.size)
        assertEquals(4L, kept.first().resolveMs); assertEquals(19L, kept.last().resolveMs)
        assertEquals(16, DesktopStartupTimings.json().size)
        assertFailsWith<IllegalArgumentException> { StartupTiming("somewhere", 0, 0) }
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (!condition()) { check(System.nanoTime() < deadline) { "timed out waiting for $what" }; Thread.sleep(5) }
    }

    /** Phase 5: a look-ahead and an open of the same song share one lookup, even while the lookup is still running. */
    @Test fun lookAheadAndOpenShareOneLookup() = runBlocking {
        val gate = java.util.concurrent.CountDownLatch(1)
        DesktopProvider(File(root, "provider"), policy = { DesktopStreamingPolicy() }, networkCost = { WindowsNetworkCost.Result(1) },
            extractOverride = { id, _ -> lookups.incrementAndGet(); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { gate.await(10, java.util.concurrent.TimeUnit.SECONDS) }; stream(id) }).use { provider ->
            provider.lookAhead("abcdefghijk")
            waitUntil("the look-ahead to start its lookup") { lookups.get() == 1 }
            val open = this@runBlocking.async(kotlinx.coroutines.Dispatchers.IO) { provider.openAudio("abcdefghijk") }
            kotlinx.coroutines.delay(100); gate.countDown()
            open.await().use { source -> assertEquals(262144, readBlockZero(source)); assertEquals("network", source.startupTiming?.source) }
            assertEquals(1, lookups.get(), "the open asked again instead of sharing the look-ahead's lookup")
        }
    }

    /** 28 December 2026: after YouTube refused a song, songs the pointer rests on are not looked up; what is played still asks. */
    @Test fun aRefusalRestsTheLookAheadUntilASongPlays() = runBlocking {
        val refuse = java.util.concurrent.atomic.AtomicBoolean(true)
        DesktopProvider(File(root, "provider-refused"), policy = { DesktopStreamingPolicy() }, networkCost = { WindowsNetworkCost.Result(1) },
            extractOverride = { id, _ -> lookups.incrementAndGet()
                if (refuse.get()) throw com.metrolist.innertubex.extraction.StreamResolveException(com.metrolist.innertubex.extraction.StreamResolveException.Reason.UNAVAILABLE, "none") else stream(id) }).use { provider ->
            assertFails { provider.openAudio("abcdefghijk") }
            val before = lookups.get()
            provider.lookAhead("bcdefghijkl"); Thread.sleep(300)
            assertEquals(before, lookups.get(), "YouTube was asked ahead right after it said no")
            refuse.set(false)
            provider.openAudio("cdefghijklm").close()
            val played = lookups.get()
            provider.lookAhead("bcdefghijkl")
            waitUntil("the look-ahead to come back") { lookups.get() == played + 1 }
        }
    }

    /** Phase 5: an address looked up ahead is used by the open without another lookup. */
    @Test fun anOpenAfterALookAheadNeedsNoLookup() = runBlocking {
        provider().use { provider ->
            provider.lookAhead("abcdefghijk")
            waitUntil("the look-ahead") { lookups.get() == 1 }
            Thread.sleep(50)
            provider.openAudio("abcdefghijk").use { assertEquals(262144, readBlockZero(it)) }
            assertEquals(1, lookups.get())
        }
    }

    /** Phase 5: Data Saver stops look-ahead; a song on disk needs none. Metered connections still look ahead (owner). */
    @Test fun dataSaverAndCachedSongsSkipTheLookAheadButMeteredDoesNot() = runBlocking {
        DesktopProvider(File(root, "provider-saver"), policy = { DesktopStreamingPolicy(dataSaver = true) }, networkCost = { WindowsNetworkCost.Result(1) },
            extractOverride = { id, _ -> lookups.incrementAndGet(); stream(id) }).use { saver ->
            saver.lookAhead("abcdefghijk"); Thread.sleep(300)
            assertEquals(0, lookups.get(), "Data Saver looked ahead")
        }
        DesktopProvider(File(root, "provider-metered"), policy = { DesktopStreamingPolicy() }, networkCost = { WindowsNetworkCost.Result(2) },
            extractOverride = { id, _ -> lookups.incrementAndGet(); stream(id) }).use { metered ->
            metered.lookAhead("bcdefghijkl")
            waitUntil("the metered look-ahead") { lookups.get() == 1 }
        }
        provider().use { provider ->
            provider.openAudio("cdefghijklm").use { assertEquals(262144, readBlockZero(it)) }
            val before = lookups.get()
            provider.lookAhead("cdefghijklm"); Thread.sleep(300)
            assertEquals(before, lookups.get(), "a song that opens from disk was looked up ahead")
        }
    }

    /** Phase 5: an address the server rejects is looked up again, not served from memory. */
    @Test fun aRejectedAddressIsLookedUpAgain() = runBlocking {
        val forbid = java.util.concurrent.atomic.AtomicBoolean()
        server.removeContext("/media")
        server.createContext("/media") { exchange ->
            mediaRequests.incrementAndGet()
            if (forbid.getAndSet(false)) { exchange.sendResponseHeaders(403, -1); exchange.close(); return@createContext }
            val range = Regex("bytes=(\\d+)-(\\d+)").matchEntire(exchange.requestHeaders.getFirst("Range"))!!
            val first = range.groupValues[1].toInt(); val last = minOf(range.groupValues[2].toInt(), bytes.lastIndex)
            val body = bytes.copyOfRange(first, last + 1)
            exchange.responseHeaders.add("Content-Range", "bytes $first-$last/${bytes.size}")
            exchange.sendResponseHeaders(206, body.size.toLong()); exchange.responseBody.use { it.write(body) }
        }
        provider().use { provider ->
            provider.openAudio("abcdefghijk", download = true).use { source ->
                assertEquals(262144, readBlockZero(source)); assertEquals(1, lookups.get())
                forbid.set(true)
                val target = ByteArray(1000); assertEquals(1000, source.readAt(300_000, target, 0, target.size))
                assertContentEquals(bytes.copyOfRange(300_000, 301_000), target)
            }
            assertEquals(2, lookups.get(), "the renewal reused the rejected address")
        }
    }

    /** Phase 5: when an entry starts playing, the runtime hands the next entry's source to the look-ahead, once. */
    @Test fun theRuntimeLooksAheadToTheNextEntryOnce() {
        val seen = java.util.concurrent.CopyOnWriteArrayList<String>()
        val output = TestPcmOutput()
        val first = FixtureTracks.all[0].id; val second = FixtureTracks.all[1].id
        DesktopAudioRuntime({}, { output }, PcmDecoderFactory { TestDecoderFactory.open(it) }, analysisDirectory = File(root, "automix"), lookAhead = { seen += it }).use { runtime ->
            var ids = 0L
            fun run(command: AudioCommand) = check(runtime.execute(command).success) { "${command::class.simpleName} failed" }
            run(AudioCommand.PrepareSource(++ids, "e1", first, 0)); run(AudioCommand.PrepareSource(++ids, "e2", second, 0))
            run(AudioCommand.LoadQueue(++ids, listOf("e1", "e2"), 0, 0, 0, false))
            run(AudioCommand.SetPlaying(++ids, true))
            waitUntil("the look-ahead for the next entry") { seen.isNotEmpty() }
            run(AudioCommand.SetPlaying(++ids, false)); run(AudioCommand.SetPlaying(++ids, true))
            Thread.sleep(200)
            assertEquals(listOf(second), seen.toList())
        }
    }
}
