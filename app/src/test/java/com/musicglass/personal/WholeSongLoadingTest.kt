package com.musicglass.personal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner, 9 November & 24 November 2026 (Phase 1b): a streamed song loads to its end as it plays on both Wi-Fi and
 * mobile data; only Data saver caps loading to one minute ahead (`RIFF_AHEAD_SAVER_MS`).
 */
class WholeSongLoadingTest {
    @Test fun loadingGoesOnToTheEndWheneverDataSaverIsOff() {
        assertTrue(wholeSongAllowed(dataSaver = false))
        assertFalse(wholeSongAllowed(dataSaver = true))
        assertTrue(wholeSongMayLoad(10 * 60_000_000L, dataSaver = false))
        assertTrue(wholeSongMayLoad(59_000_000L, dataSaver = true))
        assertFalse(wholeSongMayLoad(RIFF_AHEAD_SAVER_MS * 1000L, dataSaver = true))
        assertTrue("nearly every song loads whole in memory", RIFF_AHEAD_MAX_MS >= 15 * 60_000)
    }
}
