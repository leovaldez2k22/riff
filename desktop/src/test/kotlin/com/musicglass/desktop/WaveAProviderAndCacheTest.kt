package com.musicglass.desktop

import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.PlayerConfig
import com.musicglass.data.Scopes
import com.musicglass.data.SqliteLibraryRepository
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

/** Wave A: AUDIO-01/02/04, NET-04 and T1.6 provider/catalog rules, with no real network. */
class WaveAProviderAndCacheTest {
    private lateinit var root: File
    private var previousData: String? = null
    private lateinit var server: HttpServer
    private val bytes = ByteArray(700_000) { (it * 13).toByte() }
    private val lookups = AtomicInteger()
    private val mediaRequests = AtomicInteger()

    @Before fun start() {
        root = kotlin.io.path.createTempDirectory("riff-wave-a-").toFile()
        previousData = System.getProperty("riff.data.dir"); System.setProperty("riff.data.dir", root.path)
        DesktopStartupTimings.clearForTest()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/media") { exchange ->
            mediaRequests.incrementAndGet()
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

    private fun stream(id: String) = ExtractedStream(videoId = id, audioUrl = "http://127.0.0.1:${server.address.port}/media?lmt=1&sig=s",
        headers = emptyMap(), contentLengthBytes = bytes.size.toLong(), itag = 251, mimeType = "audio/webm", codecs = "opus", bitrate = 128000,
        loudnessDb = -7.0, expiresAt = kotlin.time.Instant.fromEpochMilliseconds(System.currentTimeMillis() + 3_600_000), sampleRate = 48000,
        clientName = "test", profileId = "test", requireBoundedRange = true, rangeChunkSizeBytes = 262144)

    private fun provider(policy: DesktopStreamingPolicy = DesktopStreamingPolicy(),
                         networkCost: () -> WindowsNetworkCost.Result = { WindowsNetworkCost.Result(1) }) =
        DesktopProvider(File(root, "provider"), policy = { policy }, networkCost = networkCost,
            extractOverride = { id, _ -> lookups.incrementAndGet(); stream(id) })

    private fun readAll(source: CachedByteSource): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(65536); var at = 0L
        while (true) { val n = source.readAt(at, buffer, 0, buffer.size); if (n < 0) break; out.write(buffer, 0, n); at += n }
        return out.toByteArray()
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (!condition()) { assertTrue(System.nanoTime() < deadline, "timed out waiting for $what"); Thread.sleep(10) }
    }

    /** AUDIO-01: a part-cached open starts one lease before any read; a whole-cached open starts none. */
    @Test fun aPartCachedOpenStartsOneEagerLeaseAndAWholeCachedOpenStartsNone() = runBlocking {
        val saver = DesktopStreamingPolicy(dataSaver = true)
        provider(saver).use { provider -> provider.openAudio("abcdefghijk").use { it.readAt(262_143, ByteArray(1), 0, 1) } }
        lookups.set(0); mediaRequests.set(0)
        provider(saver).use { provider ->
            provider.openAudio("abcdefghijk").use { source ->
                assertEquals("cache_start", source.startupTiming?.source)
                waitUntil("the eager lease") { lookups.get() == 1 }
                assertEquals(0, mediaRequests.get(), "the eager lease starts before any media request")
                val target = ByteArray(1000)
                assertEquals(1000, source.readAt(300_000, target, 0, target.size))
                assertContentEquals(bytes.copyOfRange(300_000, 301_000), target)
                assertEquals(1, lookups.get(), "the missing block reused the eager lease instead of looking the song up again")
            }
        }
        // The same song, now all on disk: no lease and no media request may start.
        provider().use { provider -> provider.openAudio("abcdefghijk").use { assertContentEquals(bytes, readAll(it)) } }
        lookups.set(0); mediaRequests.set(0)
        provider().use { provider ->
            provider.openAudio("abcdefghijk").use { source ->
                assertEquals("cache_whole", source.startupTiming?.source)
                Thread.sleep(250)
                assertEquals(0, lookups.get(), "a whole-cached song started a lease")
                assertContentEquals(bytes, readAll(source))
                assertEquals(0, mediaRequests.get(), "a whole-cached song made a media request")
            }
        }
    }

    /** AUDIO-02: one Windows cost query per open, however many fill blocks follow. */
    @Test fun networkCostIsResolvedOnceAcrossAMultiBlockOpen() = runBlocking {
        val costs = AtomicInteger()
        val policy = DesktopStreamingPolicy(unmeteredQuality = StreamQuality.High, meteredQuality = StreamQuality.Low)
        provider(policy) { costs.incrementAndGet(); WindowsNetworkCost.Result(1) }.use { provider ->
            provider.openAudio("abcdefghijk").use { source ->
                assertEquals(1, costs.get(), "the open did not resolve the cost once")
                waitUntil("the whole-song fill") { (source as HttpRangeByteSource).fullyLoaded }
                assertEquals(1, costs.get(), "a fill block asked Windows for the network cost again")
            }
        }
    }

    /** AUDIO-04: 200 blocks are classified from one listing; a missing or stray block cannot be hidden by a count. */
    @Test fun aTwoHundredBlockRepresentationIsClassifiedFromOneListing() {
        val folder = File(root, "verified-blocks-200").apply { mkdirs() }
        repeat(200) { File(folder, "$it.block").writeBytes(ByteArray(0)) }
        provider().use { provider ->
            assertTrue(provider.cachedStreamWhole(folder, 200L * 262144), "200 blocks are the whole representation")
            File(folder, "199.block").delete()
            assertFalse(provider.cachedStreamWhole(folder, 200L * 262144), "the last block is missing")
            File(folder, "200.block").writeBytes(ByteArray(0))
            assertFalse(provider.cachedStreamWhole(folder, 200L * 262144), "an extra block cannot replace the last block")
            File(folder, "199.block").writeBytes(ByteArray(0)); File(folder, "200.block").delete()
            assertTrue(provider.cachedStreamWhole(folder, 200L * 262144))
            assertFalse(provider.cachedStreamWhole(folder, 200L * 262144 + 1), "a longer representation is not whole")
        }
    }

    // ---- NET-04 -------------------------------------------------------------------------------------------------

    private class LyricsRig : AutoCloseable {
        val root: File = kotlin.io.path.createTempDirectory("riff-wave-a-lyrics-").toFile()
        val store = SqliteLibraryRepository(File(root, "data"))
        val repository = SyncedLyricsRepository(store)
        val song = FixtureTracks.all.first().copy(title = "Song", artist = "Artist", album = "Album", durationMs = 200_000, scope = Scopes.LOCAL)
        val query = LyricsQuery(LyricsTrack(song.id, song.title, song.artist, song.album, song.durationMs))
        override fun close() { store.close(); root.deleteRecursively() }
    }

    private class CountingSource(override val id: String, private val starts: CopyOnWriteArrayList<Long>,
                                private val answer: suspend (LyricsQuery) -> LyricsSourceAnswer = { LyricsSourceAnswer() }) : LyricsSource {
        override val tier = 3
        override val checked = true
        override suspend fun find(query: LyricsQuery): LyricsSourceAnswer {
            starts += System.nanoTime(); return answer(query)
        }
    }

    private fun candidate(source: String, word: Boolean = true): LyricsCandidate {
        val words = "the coast of italy lemons in the sun"
        val raw = if (word) "<tt xmlns=\"http://www.w3.org/ns/ttml\"><body><div><p begin=\"0s\" end=\"3s\"><span begin=\"0s\" end=\"3s\">$words</span></p></div></body></tt>"
        else "[00:00.00]$words"
        return LyricsCandidate(source, "Song", "Artist", 200_000, raw, if (word) "ttml" else "lrc", source, "https://example.test")
    }

    /** NET-04: four word hosts no longer start in the same instant. */
    @Test fun tier3SourcesStartWithABoundedStagger() = runBlocking {
        LyricsRig().use { rig ->
            val starts = CopyOnWriteArrayList<Long>()
            val sources = listOf(CountingSource("Better Lyrics", starts), CountingSource("Better Lyrics · QQ", starts),
                CountingSource("NetEase Cloud Music", starts), CountingSource(LRC_RED_SOURCE, starts))
            val ladder = LyricsSourceLadder(sources, providerLimitMs = 5_000, staggerMs = 0, swapWindowMs = 2_000,
                clock = { System.nanoTime() / 1_000_000 }, tier3StaggerMs = 80)
            ladder.observe(rig.query, rig.song, rig.repository).toList()
            assertEquals(4, starts.size, "every tier-3 source still runs")
            for (index in 1..3) {
                val gapMs = (starts[index] - starts[index - 1]) / 1_000_000
                assertTrue(gapMs >= 40, "tier-3 source $index started only ${gapMs}ms after the previous one")
            }
        }
    }

    /** NET-04: an accepted higher-priority word answer keeps the later host from being contacted. */
    @Test fun tier3KeepsItsPriorityAndSkipsLaterHosts() = runBlocking {
        LyricsRig().use { rig ->
            val firstStarts = CopyOnWriteArrayList<Long>()
            val winner = CountingSource("Better Lyrics", firstStarts) { LyricsSourceAnswer(candidate("Better Lyrics")) }
            LyricsSourceLadder(listOf(winner), staggerMs = 0).observe(rig.query, rig.song, rig.repository).toList()
            val known = assertIs<LyricsLoadState.Loaded>(rig.repository.load(rig.song))
            assertEquals("Better Lyrics", known.document.source)

            val laterStarts = CopyOnWriteArrayList<Long>()
            val later = CountingSource("Better Lyrics · QQ", laterStarts) { LyricsSourceAnswer(candidate("Better Lyrics · QQ")) }
            val ladder = LyricsSourceLadder(listOf(CountingSource("Better Lyrics", CopyOnWriteArrayList()) { LyricsSourceAnswer(candidate("Better Lyrics")) }, later),
                providerLimitMs = 5_000, staggerMs = 0, swapWindowMs = 0, clock = { System.nanoTime() / 1_000_000 }, tier3StaggerMs = 80)
            val states = ladder.observe(rig.query, rig.song, rig.repository, known).toList()
            assertEquals(0, laterStarts.size, "a lower-priority host was contacted after a higher-priority word answer won")
            states.filterIsInstance<LyricsLoadState.Loaded>().forEach { assertEquals("Better Lyrics", it.document.source) }
            assertEquals("Better Lyrics", assertIs<LyricsLoadState.Loaded>(rig.repository.load(rig.song)).document.source)
        }
    }

    // ---- T1.6 ---------------------------------------------------------------------------------------------------

    private fun playerConfig(player: String, timestamp: Int?) =
        PlayerConfig("https://www.youtube.com/s/player/05692067/$player.vflset/en_GB/base.js", timestamp, "visitor", null, null)

    @Test fun plainPlayersRewritesTheSecondBuildAndItsTimestamp() {
        val tcl = plainPlayer(playerConfig("player_ias_tcl", 1_234_567))
        assertFalse("_tcl" in tcl.playerUrl, tcl.playerUrl)
        assertTrue("/player_ias.vflset/" in tcl.playerUrl, tcl.playerUrl)
        assertEquals(1_234, tcl.signatureTimestamp)
        val small = plainPlayer(playerConfig("player_ias_tcl", 20_123))
        assertEquals(20_123, small.signatureTimestamp, "a plain timestamp is already what YouTube signs for")
        val plain = playerConfig("player_ias", 1_234_567)
        assertEquals(plain, plainPlayer(plain), "a plain build is unchanged")
        // Ported from the phone's YouTubeHlsManifestTest (ae64d0ef).
        assertEquals(playerConfig("player_ias", 20788), plainPlayer(playerConfig("player_ias_tcl", 20788001)))
        kotlin.test.assertNull(plainPlayer(playerConfig("player_ias_tcl", null)).signatureTimestamp)
        kotlin.test.assertSame(plain, plainPlayer(plain))
    }

    private fun podcastRow(video: String, artist: Boolean, showMarker: Boolean = false, videoType: String = "MUSIC_VIDEO_TYPE_PODCAST_EPISODE"): JsonObject =
        buildJsonObject {
            put("musicResponsiveListItemRenderer", buildJsonObject {
                put("title", buildJsonObject { put("runs", buildJsonArray { add(buildJsonObject { put("text", "A row") }) }) })
                put("longBylineText", buildJsonObject { put("runs", buildJsonArray {
                    add(if (artist) buildJsonObject {
                        put("text", "The Artist")
                        put("navigationEndpoint", buildJsonObject { put("browseId", "UCartist00000000000000"); put("pageType", "MUSIC_PAGE_TYPE_ARTIST") })
                    } else buildJsonObject { put("text", "A show") })
                }) })
                put("navigationEndpoint", buildJsonObject { put("videoId", video); put("musicVideoType", videoType) })
                if (showMarker) put("albumId", "MPSPshow00000000000")
            })
        }

    @Test fun aSongPutIntoAPodcastStaysASongAndARealEpisodeStaysAnEpisode() {
        val cards = parseCatalogCards(buildJsonArray {
            add(podcastRow("song0000001", artist = true))
            add(podcastRow("episode0001", artist = false))
            add(podcastRow("episode0002", artist = true, showMarker = true))
        })
        val song = assertNotNull(cards.firstOrNull { it.videoId == "song0000001" })
        assertEquals(CatalogKind.Song, song.kind, "a song naming an artist and no show is music")
        assertTrue(song.isMusic)
        assertEquals(null, song.browseId, "an episode browse id does not stay on a music row")
        assertEquals(CatalogKind.Episode, assertNotNull(cards.firstOrNull { it.videoId == "episode0001" }).kind)
        assertEquals(CatalogKind.Episode, assertNotNull(cards.firstOrNull { it.videoId == "episode0002" }).kind)
    }

    @Test fun musicVideoFlagsAndTheMusicChoiceSurviveACopy() {
        val cards = parseCatalogCards(buildJsonArray { add(podcastRow("video000001", artist = true, videoType = "MUSIC_VIDEO_TYPE_OMV")) })
        val card = assertNotNull(cards.firstOrNull { it.videoId == "video000001" })
        assertEquals(CatalogKind.Song, card.kind)
        assertTrue(card.musicVideo); assertTrue(card.officialMusicVideo); assertFalse(card.isMusic)
        val copy = card.copy(title = "Another title")
        assertTrue(copy.musicVideo); assertTrue(copy.officialMusicVideo); assertFalse(copy.isMusic)
        val asSong = card.copy(isMusic = true)
        assertTrue(asSong.musicVideo); assertTrue(asSong.isMusic, "Play as a song keeps the flags and changes the music choice")
        assertTrue(ProviderHomeCard("Song", "Artist", null, videoId = "song0000010").isMusic)
        assertFalse(ProviderHomeCard("Episode", "Show", null, videoId = "episode0010", kind = CatalogKind.Episode).isMusic)
        assertFalse(ProviderHomeCard("Video", "Artist", null, videoId = "video000010", musicVideo = true).isMusic)
    }
}
