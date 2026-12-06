package com.musicglass.personal

import androidx.media3.common.MimeTypes
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class AnimatedArtworkProvidersTest {

    private fun fakeJwt(kid: String, iss: String, expSec: Long): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"ES256","kid":"$kid"}""".toByteArray(StandardCharsets.UTF_8))
        val payload = enc.encodeToString("""{"iss":"$iss","exp":$expSec}""".toByteArray(StandardCharsets.UTF_8))
        val sig = enc.encodeToString("fixture-signature".toByteArray(StandardCharsets.UTF_8))
        return "$header.$payload.$sig"
    }

    @Test
    fun hostAndSchemeAllowlistEnforcesHttpsAndBlocksDisallowedRedirects() {
        assertTrue(isAllowedAnimatedArtworkUrl("https://music.apple.com/us/browse"))
        assertTrue(isAllowedAnimatedArtworkUrl("https://amp-api.music.apple.com/v1/catalog/us/search"))
        assertTrue(isAllowedAnimatedArtworkUrl("https://mvod.itunes.apple.com/video.m3u8"))
        assertTrue(isAllowedAnimatedArtworkUrl("https://is1-ssl.mzstatic.com/image/thumb/video.m3u8"))
        assertTrue(isAllowedAnimatedArtworkUrl("https://api.tidal.com/v1/search"))
        assertTrue(isAllowedAnimatedArtworkUrl("https://resources.tidal.com/videos/a/b/1280x1280.mp4"))

        // Non-HTTPS and non-allowlisted hosts are rejected.
        assertFalse(isAllowedAnimatedArtworkUrl("http://music.apple.com/us/browse"))
        assertFalse(isAllowedAnimatedArtworkUrl("https://music.apple.com.attacker.example/us/browse"))
        assertFalse(isAllowedAnimatedArtworkUrl("https://evil.example/cover.mp4"))
        assertFalse(isAllowedAnimatedArtworkUrl("http://127.0.0.1:8080/test", allowLoopbackForTests = false))
        assertTrue(isAllowedAnimatedArtworkUrl("http://127.0.0.1:8080/test", allowLoopbackForTests = true))

        // Redirect from loopback to an unallowed external host is blocked before contacting it.
        DynamicLoopbackServer { _, _ ->
            LoopbackReply(302, "", mapOf("Location" to "https://evil.example/leak"))
        }.use { server ->
            val client = newAnimatedArtworkHttpClient(allowLoopbackForTests = true)
            val err = runCatching {
                client.newCall(Request.Builder().url("${server.baseUrl}/redirect").build()).execute()
            }.exceptionOrNull()
            assertTrue("Expected IOException blocking redirect, got $err", err is IOException)
        }
    }

    @Test
    fun appleProviderScrapesJwtAndParsesInlineAndAlbumEditorialVideo() = runBlocking {
        val nowMs = 1_700_000_000_000L
        val jwt = fakeJwt("WebPlayKid1", "AMPWebPlay", (nowMs / 1000L) + 3600L)
        val inlineSquare = "https://mvod.itunes.apple.com/inline-square.m3u8"
        val inlineTall = "https://mvod.itunes.apple.com/inline-tall.m3u8"
        val albumSquare = "https://mvod.itunes.apple.com/album-square.m3u8"

        val browseHtml = """<html><script type="module" src="/assets/index~abc123.js"></script></html>"""
        val indexJs = """const token="$jwt";"""
        val inlineSearchJson = """{
            "results": {
                "songs": {
                    "data": [{
                        "id": "s1",
                        "attributes": {
                            "name": "Blinding Lights",
                            "artistName": "The Weeknd",
                            "albumName": "After Hours",
                            "editorialVideo": {
                                "motionDetailSquare": {"video": "$inlineSquare"},
                                "motionDetailTall": {"video": "$inlineTall"}
                            }
                        }
                    }]
                }
            }
        }"""
        val albumFollowUpSearchJson = """{
            "results": {
                "songs": {
                    "data": [{
                        "id": "s2",
                        "attributes": {
                            "name": "Save Your Tears",
                            "artistName": "The Weeknd",
                            "albumName": "After Hours"
                        },
                        "relationships": {
                            "albums": {"data": [{"id": "alb99"}]}
                        }
                    }]
                }
            }
        }"""
        val albumJson = """{
            "data": [{
                "id": "alb99",
                "attributes": {
                    "editorialVideo": {
                        "motionSquareVideo1x1": {"video": "$albumSquare"}
                    }
                }
            }]
        }"""

        FixtureHttpServer(
            mapOf(
                "/us/browse" to FixtureHttpServer.Reply(browseHtml.toByteArray(), 200, "text/html"),
                "/assets/index~abc123.js" to FixtureHttpServer.Reply(indexJs.toByteArray(), 200, "application/javascript"),
                "/v1/catalog/us/search?term=Blinding+Lights+The+Weeknd&types=songs,albums&limit=10&extend=editorialVideo&include=albums" to
                    FixtureHttpServer.Reply(inlineSearchJson.toByteArray(), 200, "application/json"),
                "/v1/catalog/us/search?term=Save+Your+Tears+The+Weeknd&types=songs,albums&limit=10&extend=editorialVideo&include=albums" to
                    FixtureHttpServer.Reply(albumFollowUpSearchJson.toByteArray(), 200, "application/json"),
                "/v1/catalog/us/albums/alb99?extend=editorialVideo" to
                    FixtureHttpServer.Reply(albumJson.toByteArray(), 200, "application/json"),
            ),
        ).use { server ->
            val provider = AppleMusicArtworkProvider(
                client = newAnimatedArtworkHttpClient(allowLoopbackForTests = true),
                browseBaseUrl = server.baseUrl,
                apiBaseUrl = server.baseUrl,
                allowLoopbackForTests = true,
                wallClock = { nowMs },
                monotonicClock = { 10_000L },
                storefrontProvider = { "US" },
            )

            val inline = provider.lookup("vid1", "Blinding Lights (Official Video)", "The Weeknd", "After Hours")
            assertNotNull(inline)
            assertEquals(AnimatedCoverSource.AppleMusic, inline!!.source)
            assertEquals(inlineSquare, inline.primaryUrl)
            assertEquals(inlineTall, inline.fallbackUrl)
            assertEquals(inlineTall, inline.tallUrl)
            assertEquals(MimeTypes.APPLICATION_M3U8, inline.mimeType)

            val fromAlbum = provider.lookup("vid2", "Save Your Tears", "The Weeknd", "After Hours")
            assertNotNull(fromAlbum)
            assertEquals(albumSquare, fromAlbum!!.primaryUrl)
            assertNull(fromAlbum.fallbackUrl)
        }
    }

    @Test
    fun appleProviderFindsAnimatedAlbumInSearchResultsAndFromSongAttributeUrl() = runBlocking {
        val nowMs = 1_700_000_000_000L
        val jwt = fakeJwt("WebPlayKid1", "AMPWebPlay", (nowMs / 1000L) + 3600L)
        val graduationSquare = "https://mvod.itunes.apple.com/graduation.m3u8"
        val evermoreSquare = "https://mvod.itunes.apple.com/evermore.m3u8"

        val searchHtml = """<html><script type="module" src="/assets/index~abc123.js"></script></html>"""
        val indexJs = """const token="$jwt";"""
        // Real Apple Music shape for Graduation: songs have no relationships block, album #1 has empty editorialVideo, album #2 has motion art.
        val graduationSearchJson = """{
            "results": {
                "songs": {
                    "data": [{
                        "id": "1442846712",
                        "attributes": {
                            "name": "Flashing Lights",
                            "artistName": "Kanye West",
                            "albumName": "Graduation",
                            "url": "https://music.apple.com/in/album/flashing-lights/1442845779?i=1442846712"
                        }
                    }]
                },
                "albums": {
                    "data": [
                        {"id": "1442845779", "attributes": {"name": "Graduation", "artistName": "Kanye West", "editorialVideo": {}}},
                        {"id": "1451901307", "attributes": {"name": "Graduation", "artistName": "Kanye West", "editorialVideo": {"motionDetailSquare": {"video": "$graduationSquare"}}}}
                    ]
                }
            }
        }"""
        // Real Apple Music shape when album ID must be extracted from attributes.url (/album/willow/1547316125?i=...).
        val evermoreSearchJson = """{
            "results": {
                "songs": {
                    "data": [{
                        "id": "1547316386",
                        "attributes": {
                            "name": "willow",
                            "artistName": "Taylor Swift",
                            "albumName": "evermore (deluxe version)",
                            "url": "https://music.apple.com/in/album/willow/1547316125?i=1547316386"
                        }
                    }]
                }
            }
        }"""
        val evermoreAlbumJson = """{
            "data": [{
                "id": "1547316125",
                "attributes": {
                    "editorialVideo": {
                        "motionDetailSquare": {"video": "$evermoreSquare"}
                    }
                }
            }]
        }"""

        FixtureHttpServer(
            mapOf(
                "/us/search" to FixtureHttpServer.Reply(searchHtml.toByteArray(), 200, "text/html"),
                "/assets/index~abc123.js" to FixtureHttpServer.Reply(indexJs.toByteArray(), 200, "application/javascript"),
                "/v1/catalog/in/search?term=Flashing+Lights+Kanye+West&types=songs,albums&limit=10&extend=editorialVideo&include=albums" to
                    FixtureHttpServer.Reply(graduationSearchJson.toByteArray(), 200, "application/json"),
                "/v1/catalog/in/search?term=willow+Taylor+Swift&types=songs,albums&limit=10&extend=editorialVideo&include=albums" to
                    FixtureHttpServer.Reply(evermoreSearchJson.toByteArray(), 200, "application/json"),
                "/v1/catalog/in/albums/1547316125?extend=editorialVideo" to
                    FixtureHttpServer.Reply(evermoreAlbumJson.toByteArray(), 200, "application/json"),
            ),
        ).use { server ->
            val provider = AppleMusicArtworkProvider(
                client = newAnimatedArtworkHttpClient(allowLoopbackForTests = true),
                browseBaseUrl = server.baseUrl,
                apiBaseUrl = server.baseUrl,
                allowLoopbackForTests = true,
                wallClock = { nowMs },
                monotonicClock = { 10_000L },
                storefrontProvider = { "IN" },
            )

            val grad = provider.lookup("vidGrad", "Flashing Lights", "Kanye West", "Graduation")
            assertNotNull(grad)
            assertEquals(graduationSquare, grad!!.primaryUrl)

            val ever = provider.lookup("vidEver", "willow", "Taylor Swift", null)
            assertNotNull(ever)
            assertEquals(evermoreSquare, ever!!.primaryUrl)
        }
    }

    @Test
    fun appleProviderRotatesRejectedJwtOn401AndBacksOffOn429() = runBlocking {
        val nowMs = 1_700_000_000_000L
        var monoMs = 1_000L
        val badJwt = fakeJwt("WebPlayKidOld", "AMPWebPlay", (nowMs / 1000L) + 3600L)
        val goodJwt = fakeJwt("WebPlayKidNew", "AMPWebPlay", (nowMs / 1000L) + 3600L)
        val searchCalls = AtomicInteger(0)
        var return429 = false

        val browseHtml = """<script src="/assets/index-aaa.js"></script>"""
        val jsWithBoth = """const a="$badJwt"; const b="$goodJwt";"""
        val okSearch = """{"results":{"songs":{"data":[{"id":"1","attributes":{"name":"Starboy","artistName":"The Weeknd","albumName":"Starboy","editorialVideo":{"motionDetailSquare":{"video":"https://mvod.itunes.apple.com/starboy.m3u8"}}}}]}}}"""

        DynamicLoopbackServer { path, authHeader ->
            when {
                path == "/us/browse" -> LoopbackReply(200, browseHtml)
                path == "/assets/index-aaa.js" -> LoopbackReply(200, jsWithBoth)
                path.startsWith("/v1/catalog/") -> {
                    searchCalls.incrementAndGet()
                    when {
                        return429 -> LoopbackReply(429, "")
                        authHeader == "Bearer $badJwt" -> LoopbackReply(401, "")
                        authHeader == "Bearer $goodJwt" -> LoopbackReply(200, okSearch)
                        else -> LoopbackReply(401, "")
                    }
                }
                else -> LoopbackReply(404, "")
            }
        }.use { server ->
            val provider = AppleMusicArtworkProvider(
                client = newAnimatedArtworkHttpClient(allowLoopbackForTests = true),
                browseBaseUrl = server.baseUrl,
                apiBaseUrl = server.baseUrl,
                allowLoopbackForTests = true,
                wallClock = { nowMs },
                monotonicClock = { monoMs },
                storefrontProvider = { "us" },
            )

            // First call gets 401 with badJwt, rotates to goodJwt, succeeds on retry.
            val hit = provider.lookup("vid1", "Starboy", "The Weeknd", "Starboy")
            assertNotNull(hit)
            assertEquals("https://mvod.itunes.apple.com/starboy.m3u8", hit!!.primaryUrl)
            assertEquals(2, searchCalls.get())

            // 429 triggers 15-minute backoff so subsequent call hits zero network.
            return429 = true
            assertNull(provider.lookup("vid2", "Starboy", "The Weeknd", "Starboy"))
            val callsAfter429 = searchCalls.get()
            monoMs += 60_000L // only 1 minute elapsed
            assertNull(provider.lookup("vid3", "Starboy", "The Weeknd", "Starboy"))
            assertEquals("Expected zero requests during 429 backoff", callsAfter429, searchCalls.get())
        }
    }

    @Test
    fun tidalProviderExpandsUuidAndBacksOffOn429() = runBlocking {
        var monoMs = 5_000L
        val calls = AtomicInteger(0)
        var status = 200
        val uuid = "11223344-5566-7788-99aa-bbccddeeff00"
        val responseJson = """{
            "tracks": {
                "items": [{
                    "title": "Get Lucky",
                    "artists": [{"name": "Daft Punk"}, {"name": "Pharrell Williams"}],
                    "album": {
                        "title": "Random Access Memories",
                        "videoCover": "$uuid"
                    }
                }]
            }
        }"""

        DynamicLoopbackServer { _, _ ->
            calls.incrementAndGet()
            LoopbackReply(status, if (status == 200) responseJson else "")
        }.use { server ->
            val provider = TidalArtworkProvider(
                client = newAnimatedArtworkHttpClient(allowLoopbackForTests = true),
                apiBaseUrl = server.baseUrl,
                videoBaseUrl = "https://resources.tidal.com",
                allowLoopbackForTests = true,
                monotonicClock = { monoMs },
                countryProvider = { "US" },
            )

            val hit = provider.lookup("vid1", "Get Lucky (Official Audio)", "Daft Punk, Pharrell Williams", "Random Access Memories")
            assertNotNull(hit)
            assertEquals(AnimatedCoverSource.Tidal, hit!!.source)
            assertEquals(
                "https://resources.tidal.com/videos/11223344/5566/7788/99aa/bbccddeeff00/1280x1280.mp4",
                hit.primaryUrl,
            )
            assertEquals(MimeTypes.VIDEO_MP4, hit.mimeType)

            status = 429
            assertNull(provider.lookup("vid2", "Get Lucky", "Daft Punk", null))
            val callsAfter429 = calls.get()
            monoMs += 120_000L
            assertNull(provider.lookup("vid3", "Get Lucky", "Daft Punk", null))
            assertEquals("Expected zero requests during TIDAL 429 backoff", callsAfter429, calls.get())
        }
    }

    private data class LoopbackReply(
        val status: Int,
        val body: String,
        val headers: Map<String, String> = emptyMap(),
    )

    private class DynamicLoopbackServer(
        private val handler: (path: String, authHeader: String?) -> LoopbackReply,
    ) : Closeable {
        private val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 300 }
        private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "animated-artwork-test").apply { isDaemon = true } }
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
                            val auth = lines.firstOrNull { it.startsWith("Authorization:", ignoreCase = true) }
                                ?.substringAfter(":")?.trim()
                            val reply = handler(path, auth)
                            val bytes = reply.body.toByteArray(StandardCharsets.UTF_8)
                            val resp = buildString {
                                append("HTTP/1.1 ${reply.status} Test\r\n")
                                append("Content-Length: ${bytes.size}\r\n")
                                append("Content-Type: application/json\r\n")
                                append("Connection: close\r\n")
                                reply.headers.forEach { (k, v) -> append("$k: $v\r\n") }
                                append("\r\n")
                            }
                            client.getOutputStream().apply {
                                write(resp.toByteArray(StandardCharsets.US_ASCII))
                                write(bytes)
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
