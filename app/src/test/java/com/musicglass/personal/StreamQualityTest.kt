package com.musicglass.personal

import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.strategy.ClientSelectionRequest
import com.metrolist.innertubex.extraction.strategy.ContentAwareFallbackStrategy
import com.metrolist.innertubex.extraction.strategy.PlaybackTransportPreference
import com.metrolist.innertubex.extraction.strategy.PoTokenProviderKind
import org.junit.Assert.*
import org.junit.Test

/** Q18-089 and Q18-090: which client a download asks first, and when the library is told the account has Premium. */
class StreamQualityTest {
    @Test fun aDownloadAsksWebRemixFirstUnlessItIsExcluded() {
        assertEquals("WEB_REMIX", downloadClientOverride(download = true, video = false, live = false, excluded = emptySet()))
        assertNull(downloadClientOverride(download = false, video = false, live = false, excluded = emptySet()))
        assertNull(downloadClientOverride(download = true, video = true, live = false, excluded = emptySet()))
        assertNull("a recovery that ruled it out is kept", downloadClientOverride(download = true, video = false, live = false, excluded = setOf("WEB_REMIX")))
    }

    @Test fun premiumIsPassedOnlyWhenConfirmedAndOnlyForHighQualityAudio() {
        assertTrue(streamHints(video = false, live = false, download = false, quality = AudioQuality.HIGH, premium = true).premium)
        assertTrue(streamHints(video = false, live = false, download = true, quality = AudioQuality.HIGH, premium = true).premium)
        assertFalse(streamHints(video = false, live = false, download = false, quality = AudioQuality.HIGH, premium = false).premium)
        assertFalse(streamHints(video = false, live = false, download = false, quality = AudioQuality.LOW, premium = true).premium)
        assertFalse(streamHints(video = true, live = false, download = false, quality = AudioQuality.HIGH, premium = true).premium)
        val download = streamHints(video = false, live = false, download = true, quality = AudioQuality.HIGH, premium = true)
        assertTrue("the transport limits stay", download.allowSabr && download.allowBoundedRange && !download.allowHls)
    }

    @Test fun aSignedOutSongMayUseSabrButNotTheTokenlessVisionOsOne() {
        // 31 Oct: signed out, a song's direct addresses have no token and googlevideo answers 403 after the first bytes.
        val signedOut = streamHints(video = false, live = false, download = false, quality = AudioQuality.AUTO, premium = false, signedOut = true)
        assertTrue(signedOut.allowSabr && !signedOut.allowHls && !signedOut.allowBoundedRange)
        assertFalse("signed in, songs stay direct (5 Oct)", streamHints(video = false, live = false, download = false, quality = AudioQuality.AUTO, premium = false).allowSabr)
        assertEquals(setOf("VISIONOS_SABR"), signedOutSongExclusions(signedOut = true, video = false, live = false, download = false))
        assertEquals(emptySet<String>(), signedOutSongExclusions(signedOut = false, video = false, live = false, download = false))
        assertEquals("video, live and downloads keep their clients", emptySet<String>(),
            signedOutSongExclusions(signedOut = true, video = true, live = false, download = false) +
                signedOutSongExclusions(signedOut = true, video = false, live = true, download = false) +
                signedOutSongExclusions(signedOut = true, video = false, live = false, download = true))
    }

    private fun selectedNames(hints: ContentHints, exclusions: Set<String>): Set<String> =
        ContentAwareFallbackStrategy().selectClients(ClientSelectionRequest(
            hints = hints,
            authenticated = true,
            premium = hints.premium,
            availablePoTokenProviders = setOf(PoTokenProviderKind.WEBPAGE_ATTESTATION),
            javaScriptRuntimeAvailable = true,
            webViewAvailable = true,
            fastPathOnly = false,
            transportPreference = if (hints.isLive == true) PlaybackTransportPreference.HLS else PlaybackTransportPreference.SABR,
            excludedClients = exclusions,
        )).candidates.mapNotNullTo(mutableSetOf()) { it.manifest?.id }

    @Test fun videoExcludesTokenlessVisionOsAndKeepsTokenizedSabrFallbacks() {
        val hints = streamHints(video = true, live = false, download = false, quality = AudioQuality.HIGH, premium = false)
        val exclusions = picturedExclusions(video = true, live = false, soundOfLive = false)
        assertEquals(setOf("VISIONOS_SABR", "WEB_REMIX__nopo", "WEB_REMIX__po", "WEB_REMIX_SABR__nopo", "ANDROID_MUSIC", "IOS_MUSIC"), exclusions)
        val selected = selectedNames(hints, exclusions)
        assertTrue(selected.isNotEmpty())
        assertFalse("VISIONOS_SABR is tokenless and stops at about 0:59", "VISIONOS_SABR" in selected)
        assertFalse("the non-SABR WEB_REMIX profile stays excluded for video", "WEB_REMIX" in selected)
        assertFalse("MWEB_SABR is not selected", "MWEB_SABR" in selected)
        assertFalse("WEB_SAFARI_SABR is not selected", "WEB_SAFARI_SABR" in selected)
        assertTrue(selected.toString(), "TVHTML5_SIMPLY_SABR" in selected)
        assertTrue(selected.toString(), "WEB_SABR" in selected)
        assertTrue("WEB_REMIX_SABR stays as a tokenized fallback: $selected", "WEB_REMIX_SABR" in selected)
    }

    @Test fun aStationWithAPictureStillExcludesEveryMusicClient() {
        assertEquals(setOf("WEB_REMIX", "WEB_REMIX_SABR", "ANDROID_MUSIC", "IOS_MUSIC"),
            picturedExclusions(video = false, live = true, soundOfLive = false))
        assertEquals(setOf("WEB_REMIX", "WEB_REMIX_SABR", "ANDROID_MUSIC", "IOS_MUSIC"),
            picturedExclusions(video = true, live = true, soundOfLive = false))
        assertEquals("a station's sound alone keeps its clients", emptySet<String>(),
            picturedExclusions(video = false, live = true, soundOfLive = true))
        assertEquals(emptySet<String>(), picturedExclusions(video = false, live = false, soundOfLive = false))
        val exclusions = picturedExclusions(video = true, live = true, soundOfLive = false)
        val selected = selectedNames(
            streamHints(video = true, live = true, download = false, quality = AudioQuality.HIGH, premium = false),
            exclusions,
        )
        assertTrue(selected.isNotEmpty())
        assertTrue(selected.toString(), listOf("WEB_REMIX", "WEB_REMIX_SABR", "ANDROID_MUSIC", "IOS_MUSIC").none { it in selected })
    }

    /** Stands for an exception R8 renamed in a release build. */
    private class ja5(cause: Throwable? = null) : java.io.IOException("secret message", cause)

    @Test fun aRenamedFailureIsLoggedByTheNearestKeptName() {
        // Q18-089: "type=ja5" said nothing; the nearest superclass with a real name stands in, and causes follow.
        assertEquals("IOException", readableFailureName(ja5()))
        assertEquals("IllegalStateException", readableFailureName(IllegalStateException("x")))
        assertEquals("none", readableFailureCauses(ja5()))
        assertEquals("IOException>SocketTimeoutException", readableFailureCauses(RuntimeException(ja5(java.net.SocketTimeoutException("t")))))
        val logged = DiagnosticEvent.parse("download_preferred_client_failed type=${readableFailureName(ja5())} causes=${readableFailureCauses(RuntimeException(ja5()))}").text
        assertEquals("download_preferred_client_failed type=IOException causes=IOException", logged)
    }

    @Test fun onlyPremiumOnlyFormatsConfirmPremium() {
        assertTrue(premiumOnlyFormat(774)); assertTrue(premiumOnlyFormat(141))
        assertFalse(premiumOnlyFormat(251)); assertFalse(premiumOnlyFormat(140)); assertFalse(premiumOnlyFormat(null))
    }
}
