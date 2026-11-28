package com.musicglass.desktop

import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*

/** Android ProviderStreamResolver streamHints, Q18-090 and signedOutSongExclusions, as desktop asks (night of 23 November). */
class StreamHintsTest {
    private fun stream(itag: Int) = ExtractedStream(videoId = "abcdefghijk", audioUrl = "https://media.example/stream?lmt=1", headers = emptyMap(),
        contentLengthBytes = 1024, itag = itag, mimeType = "audio/webm", codecs = "opus", bitrate = 256000, loudnessDb = null,
        expiresAt = kotlin.time.Instant.fromEpochMilliseconds(3600000000), sampleRate = 48000, clientName = "test", profileId = "test", requireBoundedRange = false, rangeChunkSizeBytes = 0)

    @Test fun songsMatchAndroidStreamHintsNarrowingAndPremiumGating() {
        val signedInSong = desktopStreamHints(download = false, quality = AudioQuality.HIGH, premium = false, signedOut = false)
        assertFalse(signedInSong.allowHls)
        assertFalse(signedInSong.allowSabr, "signed-in song narrows out SABR like Android")
        assertFalse(signedInSong.allowBoundedRange, "song playback narrows out bounded-range like Android")
        assertFalse(signedInSong.premium)

        val signedOutSong = desktopStreamHints(download = false, quality = AudioQuality.HIGH, premium = false, signedOut = true)
        assertFalse(signedOutSong.allowHls)
        assertTrue(signedOutSong.allowSabr, "signed-out song allows SABR like Android")
        assertFalse(signedOutSong.allowBoundedRange)

        assertTrue(desktopStreamHints(false, AudioQuality.HIGH, premium = true, signedOut = false).premium)
        assertFalse(desktopStreamHints(false, AudioQuality.AUTO, premium = true, signedOut = false).premium, "Premium only for high-quality audio")

        val downloadHigh = desktopStreamHints(true, AudioQuality.HIGH, premium = true, signedOut = false)
        assertFalse(downloadHigh.allowHls)
        assertTrue(downloadHigh.allowSabr)
        assertTrue(downloadHigh.allowBoundedRange)
        assertTrue(downloadHigh.premium, "high-quality download honors confirmed Premium like Android")
        assertEquals("WEB_REMIX", desktopDownloadClientOverride(download = true, excluded = emptySet()))
        assertNull(desktopDownloadClientOverride(download = false, excluded = emptySet()))
        assertNull(desktopDownloadClientOverride(download = true, excluded = setOf("WEB_REMIX")))
    }

    @Test fun signedOutSongsNeverAskVisionOsTokenlessSabr() {
        assertEquals(setOf("VISIONOS_SABR"), desktopSongExclusions(signedOut = true, download = false))
        assertEquals(emptySet(), desktopSongExclusions(signedOut = true, download = true))
        assertEquals(emptySet(), desktopSongExclusions(signedOut = false, download = false))
    }

    @Test fun onlyTheTwoPremiumFormatsConfirmPremium() {
        assertTrue(premiumOnlyFormat(774)); assertTrue(premiumOnlyFormat(141))
        assertFalse(premiumOnlyFormat(251)); assertFalse(premiumOnlyFormat(140)); assertFalse(premiumOnlyFormat(null))
    }

    @Test fun aSignedInLookupAsksPremiumOnlyAfterThisAccountWasServedAPremiumFormat(): Unit = runBlocking {
        val dir = kotlin.io.path.createTempDirectory("riff-stream-hints-").toFile()
        val asked = mutableListOf<Pair<ContentHints, Set<String>>>()
        var itag = 251
        val high = { DesktopStreamingPolicy(StreamQuality.High, StreamQuality.High) }
        try {
            DesktopProvider(dir, policy = high, networkCost = { WindowsNetworkCost.Result(null) }, musicSession = fakeMusicSession(),
                extractOverride = { _, _ -> stream(itag) }, onLookup = { h, e -> asked += h to e }).use { provider ->
                provider.resolve("abcdefghijk")
                assertFalse(asked.last().first.premium, "not before YouTube served Premium"); assertEquals(emptySet(), asked.last().second)
                itag = 774; provider.resolve("abcdefghijk")
                itag = 251; provider.resolve("abcdefghijk")
                assertTrue(asked.last().first.premium, "confirmed by the 774 answer")
            }
            asked.clear()
            DesktopProvider(dir, policy = high, networkCost = { WindowsNetworkCost.Result(null) }, musicSession = fakeMusicSession("another-owner"),
                extractOverride = { _, _ -> stream(251) }, onLookup = { h, e -> asked += h to e }).use { it.resolve("abcdefghijk") }
            assertFalse(asked.single().first.premium, "Premium is kept per account")
            asked.clear()
            DesktopProvider(dir, policy = high, networkCost = { WindowsNetworkCost.Result(null) },
                extractOverride = { _, _ -> stream(774) }, onLookup = { h, e -> asked += h to e }).use { it.resolve("abcdefghijk"); it.resolve("abcdefghijk") }
            assertEquals(setOf("VISIONOS_SABR"), asked.first().second)
            assertFalse(asked.last().first.premium, "signed out never records or asks Premium")
            assertFalse(dir.resolve("stream-quality.properties").readText().contains("cookie", ignoreCase = true))
        } finally { dir.deleteRecursively() }
    }

    /** Pass E: recording Premium is bookkeeping. A folder it cannot write must never fail the song being played. */
    @Test fun aPremiumRecordThatCannotBeWrittenIsDroppedQuietly() {
        val blocker = kotlin.io.path.createTempFile("riff-not-a-folder-").toFile()
        try {
            val confirmations = PremiumConfirmations(java.io.File(blocker, "provider"))
            confirmations.record("scope-a")
            assertFalse(confirmations.confirmed("scope-a"), "nothing was kept, and nothing was thrown")
        } finally { blocker.delete() }
    }
}
