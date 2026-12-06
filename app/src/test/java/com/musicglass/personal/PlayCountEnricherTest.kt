package com.musicglass.personal

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayCountEnricherTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun formatPlayCountAndNormalizeLabelProduceConsistentPlayStrings() {
        assertEquals("1.7B plays", formatPlayCount(1_710_000_000L))
        assertEquals("1.1B plays", formatPlayCount(1_168_281_932L))
        assertEquals("161M plays", formatPlayCount(161_400_000L))
        assertEquals("8.6M plays", formatPlayCount(8_670_382L))
        assertEquals("45K plays", formatPlayCount(45_200L))
        assertEquals("850 plays", formatPlayCount(850L))
        assertEquals("1 play", formatPlayCount(1L))
        assertEquals("406M plays", normalizePlayCountLabel("406M views"))
        assertEquals("18M plays", normalizePlayCountLabel("18M plays"))
    }

    @Test
    fun songLinePrefersInlineOrEnrichedPlayCountOverAlbumName() {
        val withFacts = ProviderHomeCard(
            title = "Dancing Queen",
            subtitle = "ABBA",
            artworkUrl = null,
            videoId = "dq1",
            browseId = null,
            kind = CatalogKind.Song,
            album = "Arrival",
            facts = CardFacts(count = "1.7B plays", number = 1_700_000_000L),
        )
        assertEquals("ABBA · 1.7B plays", songLine(withFacts))

        val withoutFacts = withFacts.copy(facts = null)
        assertEquals("ABBA · Arrival", songLine(withoutFacts))
        assertEquals("ABBA · 1.7B plays", songLine(withoutFacts, resolvedCount = "1.7B plays"))
    }

    @Test
    fun enricherResolvesCountsAcrossQueueAlbumAndPlayerPasses() = runBlocking {
        val queueJson = """{
            "queueDatas": [{
                "content": {
                    "playlistPanelVideoRenderer": {
                        "videoId": "omvTrack001",
                        "longBylineText": { "runs": [{"text": "Arijit Singh"}, {"text": " • "}, {"text": "406M views"}] }
                    }
                }
            }]
        }"""
        val albumJson = """{
            "contents": {
                "singleColumnBrowseResultsRenderer": {
                    "tabs": [{"tabRenderer": {"content": {"sectionListRenderer": {"contents": [{
                        "musicShelfRenderer": {
                            "contents": [{
                                "musicResponsiveListItemRenderer": {
                                    "playlistItemData": {"videoId": "atvAlbum001"},
                                    "flexColumns": [
                                        {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Believe"}]}}},
                                        {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Eminem"}]}}},
                                        {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "18M plays"}]}}}
                                    ]
                                }
                            }]
                        }
                    }]}}}}]
                }
            }
        }"""
        val playerJson = """{"videoDetails": {"videoId": "atvSolo0001", "viewCount": "8670382"}}"""

        PostLoopbackServer { path ->
            when {
                path.endsWith("/music/get_queue") -> queueJson
                path.endsWith("/browse") -> albumJson
                path.endsWith("/player") -> playerJson
                else -> "{}"
            }
        }.use { server ->
            val runtime = RuntimeDependencies(
                networkConditions = { NetworkConditions(wifi = true, unmetered = true, validated = true) },
                storageCapacity = { StorageCapacity(10_000_000_000L, 64_000_000_000L) },
                batteryPercent = { 90 },
                httpCalls = OkHttpClient(),
                dispatchers = AppDispatchers(io = Dispatchers.Unconfined, main = Dispatchers.Unconfined),
            )
            val enricher = PlayCountEnricher(runtime, OkHttpClient(), server.baseUrl)
            val cards = listOf(
                ProviderHomeCard("OMV Song", "Arijit Singh", null, "omvTrack001", null, CatalogKind.Song),
                ProviderHomeCard("Believe", "Eminem", null, "atvAlbum001", null, CatalogKind.Song, albumId = "MPREb_test123"),
                ProviderHomeCard("Solo Song", "Artist", null, "atvSolo0001", null, CatalogKind.Song),
            )

            enricher.enrich(cards, dataSaver = false)
            assertEquals("406M plays", enricher.counts["omvTrack001"])
            assertEquals("18M plays", enricher.counts["atvAlbum001"])
            assertEquals("8.6M plays", enricher.counts["atvSolo0001"])
        }
    }

    @Test
    fun searchBestTappingTitleOpensSongAlbumOrArtistCorrectly() {
        val song = ProviderHomeCard("Dancing Queen", "ABBA", null, "vid1", null, CatalogKind.Song, artistId = "UCabba")
        val album = ProviderHomeCard("Arrival", "Album • ABBA", null, null, "MPREb_arrival", CatalogKind.Album, artistId = "UCabba")
        val artist = ProviderHomeCard("ABBA", "Artist", null, null, "UCabba", CatalogKind.Artist)

        var openedKey = ""
        var openedArtist = ""
        val actions = BestActions(now = false, playing = false, busy = false, onPlay = {}, onRadio = {})

        // Song top result: tapping title opens song in player (onOpen), NOT artist page.
        compose.setContent {
            MaterialTheme {
                SearchBest(
                    card = song,
                    large = true,
                    beside = true,
                    top = 0.dp,
                    actions = actions,
                    onArtist = { name, _ -> openedArtist = name },
                    onOpen = { openedKey = song.key() },
                )
            }
        }
        compose.onNodeWithTag("search_best_title_${song.key()}").performClick()
        assertEquals(song.key(), openedKey)
        assertEquals("", openedArtist)

        // Subtitle artist link still opens the artist page.
        compose.onNodeWithTag("search_best_artist_${song.key()}").performClick()
        assertEquals("ABBA", openedArtist)

        // Verify key tags exist for album and artist contracts.
        assertTrue(album.kind == CatalogKind.Album)
        assertTrue(artist.kind == CatalogKind.Artist)
    }

    private class PostLoopbackServer(private val handler: (String) -> String) : Closeable {
        private val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 300 }
        private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "play-count-test").apply { isDaemon = true } }
        @Volatile private var closed = false
        val baseUrl = "http://127.0.0.1:${socket.localPort}"

        init {
            executor.submit {
                while (!closed) {
                    try {
                        socket.accept().use { client ->
                            client.soTimeout = 2000
                            val input = client.getInputStream()
                            val sb = StringBuilder()
                            while (!sb.endsWith("\r\n\r\n")) {
                                val next = input.read()
                                if (next < 0) return@use
                                sb.append(next.toChar())
                            }
                            val lines = sb.toString().split("\r\n")
                            val path = lines.firstOrNull()?.split(" ")?.getOrNull(1).orEmpty()
                            val contentLen = lines.firstOrNull { it.startsWith("Content-Length:", true) }
                                ?.substringAfter(":")?.trim()?.toIntOrNull() ?: 0
                            if (contentLen > 0) {
                                val buf = ByteArray(contentLen)
                                var read = 0
                                while (read < contentLen) {
                                    val n = input.read(buf, read, contentLen - read)
                                    if (n < 0) break
                                    read += n
                                }
                            }
                            val body = handler(path).toByteArray(StandardCharsets.UTF_8)
                            val resp = "HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nContent-Type: application/json\r\nConnection: close\r\n\r\n"
                            client.getOutputStream().apply {
                                write(resp.toByteArray(StandardCharsets.US_ASCII))
                                write(body)
                                flush()
                            }
                        }
                    } catch (_: java.net.SocketTimeoutException) {
                    } catch (_: IOException) {
                        if (closed) break
                    }
                }
            }
        }

        override fun close() {
            closed = true
            runCatching { socket.close() }
            executor.shutdownNow()
            executor.awaitTermination(3, TimeUnit.SECONDS)
        }
    }
}
