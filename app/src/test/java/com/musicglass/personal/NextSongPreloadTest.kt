package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 4.6.1 (D12) + Phase 3: next-song preload timing and zero-byte media host pre-warm gating. */
class NextSongPreloadTest {
    @Test fun crossfadeKeepsItsTwelveSeconds() {
        assertEquals(12_000_000L, nextSongPreloadUs(crossfade = true, dataSaver = true, metered = true, lowRam = true))
    }
    @Test fun smartAndAutomixLoadThirtySecondsOnFreeDataOnly() {
        assertEquals(30_000_000L, nextSongPreloadUs(crossfade = true, dataSaver = false, metered = false, lowRam = false, smart = true))
        assertEquals("Data Saver", 12_000_000L, nextSongPreloadUs(true, dataSaver = true, metered = false, lowRam = false, smart = true))
        assertEquals("metered", 12_000_000L, nextSongPreloadUs(true, dataSaver = false, metered = true, lowRam = false, smart = true))
        assertEquals("low RAM", 12_000_000L, nextSongPreloadUs(true, dataSaver = false, metered = false, lowRam = true, smart = true))
        assertEquals("plain crossfade", 12_000_000L, nextSongPreloadUs(true, dataSaver = false, metered = false, lowRam = false, smart = false))
    }
    @Test fun withoutCrossfadeFourSecondsLoadOnWifiAndMobileDataWhenDataSaverOff() {
        assertEquals(NEXT_SONG_PRELOAD_US, nextSongPreloadUs(crossfade = false, dataSaver = false, metered = false, lowRam = false))
        assertEquals(NEXT_SONG_PRELOAD_US, nextSongPreloadUs(crossfade = false, dataSaver = false, metered = true, lowRam = false))
    }
    @Test fun nothingAheadWhenDataSaverOnOrLowRam() {
        assertEquals(0L, nextSongPreloadUs(false, dataSaver = true, metered = false, lowRam = false))
        assertEquals(0L, nextSongPreloadUs(false, dataSaver = true, metered = true, lowRam = false))
        assertEquals(0L, nextSongPreloadUs(false, dataSaver = false, metered = false, lowRam = true))
        assertEquals(0L, nextSongPreloadUs(false, dataSaver = false, metered = true, lowRam = true))
    }

    @Test fun prewarmAllowsDirectGooglevideoOnlyWhenOnlineAndDataSaverOff() {
        val direct = ProviderStream("https://rr1---sn-fixture.googlevideo.com/videoplayback?id=1", emptyMap(), "audio/webm")
        assertEquals("rr1---sn-fixture.googlevideo.com", MediaHostPrewarm.eligibleHost(direct, dataSaver = false, online = true))
        assertNull("Data Saver blocks prewarm", MediaHostPrewarm.eligibleHost(direct, dataSaver = true, online = true))
        assertNull("Offline blocks prewarm", MediaHostPrewarm.eligibleHost(direct, dataSaver = false, online = false))
        assertNull("Null stream", MediaHostPrewarm.eligibleHost(null, dataSaver = false, online = true))
        // Non-googlevideo, HTTP, HLS, video, and SABR are all rejected.
        assertNull(MediaHostPrewarm.eligibleHost(direct.copy(url = "https://example.invalid/audio"), dataSaver = false, online = true))
        assertNull(MediaHostPrewarm.eligibleHost(direct.copy(url = "https://googlevideo.com.example.invalid/audio"), dataSaver = false, online = true))
        assertNull(MediaHostPrewarm.eligibleHost(direct.copy(url = "http://rr1---sn-fixture.googlevideo.com/videoplayback"), dataSaver = false, online = true))
        assertNull(MediaHostPrewarm.eligibleHost(direct.copy(mimeType = "application/vnd.apple.mpegurl"), dataSaver = false, online = true))
        assertNull(MediaHostPrewarm.eligibleHost(direct.copy(includesVideo = true), dataSaver = false, online = true))
        assertNull(MediaHostPrewarm.eligibleHost(direct.copy(videoUrl = "https://rr2---sn-fixture.googlevideo.com/v"), dataSaver = false, online = true))
    }

    @Test fun prewarmCooldownDeduplicatesAndSwallowsErrors() {
        MediaHostPrewarm.clearForTests()
        assertTrue(MediaHostPrewarm.claimHost("rr1---sn-a.googlevideo.com", 1_000L))
        assertFalse("Within cooldown", MediaHostPrewarm.claimHost("rr1---sn-a.googlevideo.com", 30_000L))
        assertTrue("After cooldown", MediaHostPrewarm.claimHost("rr1---sn-a.googlevideo.com", 62_000L))
        // Failures in DNS or preconnect must never propagate.
        var preconnected = false
        MediaHostPrewarm.warmHost(
            host = "rr1---sn-a.googlevideo.com",
            dns = { throw java.net.UnknownHostException("offline") },
            preconnect = { preconnected = true; throw java.io.IOException("refused") },
        )
        assertTrue("Preconnect still attempted safely after DNS failure", preconnected)
        MediaHostPrewarm.clearForTests()
    }

    @Test fun prewarmCollectsDistinctDirectAudioAndVideoGooglevideoHosts() {
        val merged = ProviderStream(
            url = "https://rr1---sn-audio.googlevideo.com/videoplayback?id=1",
            headers = emptyMap(),
            mimeType = "audio/mp4",
            videoUrl = "https://rr2---sn-video.googlevideo.com/videoplayback?id=2",
            videoMimeType = "video/mp4",
            includesVideo = true,
        )
        assertEquals(
            listOf("rr1---sn-audio.googlevideo.com", "rr2---sn-video.googlevideo.com"),
            MediaHostPrewarm.eligibleHosts(merged, dataSaver = false, online = true),
        )
        assertEquals(emptyList<String>(), MediaHostPrewarm.eligibleHosts(merged, dataSaver = true, online = true))
        assertEquals(emptyList<String>(), MediaHostPrewarm.eligibleHosts(merged, dataSaver = false, online = false))
    }
}
