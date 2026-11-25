package com.musicglass.desktop

import com.metrolist.innertubex.extraction.ExtractedStream
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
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

    /** Phase 1: two songs opened one after the other reuse one pooled media connection. */
    @Test fun songsShareOneMediaConnection() = runBlocking {
        provider().use { provider ->
            provider.openAudio("abcdefghijk", download = true).use { assertEquals(262144, it.readAt(0, ByteArray(262144), 0, 262144)) }
            provider.openAudio("bcdefghijkl", download = true).use { assertEquals(262144, it.readAt(0, ByteArray(262144), 0, 262144)) }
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

    @Test fun theWorkerKeepsOnlyTheLastSixteenTimings() {
        repeat(20) { DesktopStartupTimings.record(StartupTiming("network", it.toLong(), 1, 2)) }
        val kept = DesktopStartupTimings.snapshot()
        assertEquals(DesktopStartupTimings.LIMIT, kept.size)
        assertEquals(4L, kept.first().resolveMs); assertEquals(19L, kept.last().resolveMs)
        assertEquals(16, DesktopStartupTimings.json().size)
        assertFailsWith<IllegalArgumentException> { StartupTiming("somewhere", 0, 0) }
    }
}
