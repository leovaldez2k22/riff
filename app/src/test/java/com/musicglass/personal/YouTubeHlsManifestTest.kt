package com.musicglass.personal
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test
class YouTubeHlsManifestTest {
    @Test fun solvesPathChallengeAndMovesTokenBeforePlaylistSuffix() = runBlocking {
        val url=prepareYoutubeHlsManifest("https://manifest.googlevideo.com/api/manifest/n/challenge/playlist/index.m3u8?pot=token&cpn=nonce") {value->assertEquals("challenge",value);"solved"}.toHttpUrl()
        assertEquals("/api/manifest/n/solved/pot/token/playlist/index.m3u8",url.encodedPath)
        assertNull(url.queryParameter("pot"));assertEquals("nonce",url.queryParameter("cpn"))
    }
    @Test fun preservesSignedPathAndExistingPathToken() = runBlocking {
        val raw="https://manifest.googlevideo.com/api/sig/signature/pot/existing/file/index.m3u8?other=value"
        assertEquals(raw,prepareYoutubeHlsManifest(raw) {error("No challenge")})
    }
    @Test fun refusesUnsolvedChallengesInsteadOfHandingThePlayerARejectedUrl() = runBlocking {
        assertTrue(runCatching {prepareYoutubeHlsManifest("https://manifest.googlevideo.com/api/n/challenge/playlist/index.m3u8") {null}}.isFailure)
    }

    /** On the phone the first station after a start was "not reached" now and then: one player's challenge was not solved. */
    @Test fun aChallengeThatOnePlayerDoesNotSolveIsAskedOfTheNext() = kotlinx.coroutines.runBlocking {
        val asked = mutableListOf<String>()
        assertEquals("n", solveWithPlayers(listOf({ "a" }, { error("no page") }, { "b" }, { "c" })) { asked += it; if (it == "b") "n" else null })
        assertEquals(listOf("a", "b"), asked)
        assertNull(solveWithPlayers(listOf({ "a" }, { "b" })) { null })
        assertEquals("no page", runCatching { solveWithPlayers(listOf({ error("no page") })) { "n" } }.exceptionOrNull()?.message)
    }
    @Test fun thePlayerIsReadInItsPlainBuild() {
        fun config(player: String, timestamp: Int?) = com.metrolist.innertubex.extraction.PlayerConfig("https://www.youtube.com/s/player/05692067/$player.vflset/en_GB/base.js", timestamp, "visitor", null, null)
        assertEquals(config("player_ias", 20788), plainPlayer(config("player_ias_tcl", 20788001)))
        assertEquals("a timestamp from elsewhere is already the plain one", config("player_embed", 20788), plainPlayer(config("player_embed_tcl", 20788)))
        val plain = config("player_ias", 20788); assertSame(plain, plainPlayer(plain)); assertNull(plainPlayer(config("player_ias_tcl", null)).signatureTimestamp)
    }
}
