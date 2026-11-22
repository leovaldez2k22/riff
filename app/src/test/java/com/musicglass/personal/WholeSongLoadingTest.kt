package com.musicglass.personal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner, 9 November 2026: a streamed song loads to its end as it plays, except under Data saver. Cache reduction stage 4
 * narrows that to unmetered networks.
 */
class WholeSongLoadingTest {
    @Test fun loadingGoesOnToTheEndOnlyWithDataSaverOffOnAnUnmeteredNetwork() {
        assertTrue(wholeSongMayLoad(10 * 60_000_000L, dataSaver = false, metered = false))
        assertTrue(wholeSongMayLoad(59_000_000L, dataSaver = true, metered = false))
        assertFalse(wholeSongMayLoad(RIFF_AHEAD_SAVER_MS * 1000L, dataSaver = true, metered = false))
        assertTrue(wholeSongMayLoad(59_000_000L, dataSaver = false, metered = true))
        assertFalse(wholeSongMayLoad(RIFF_AHEAD_SAVER_MS * 1000L, dataSaver = false, metered = true))
        assertFalse(wholeSongAllowed(dataSaver = true, metered = true))
        assertTrue("nearly every song loads whole in memory", RIFF_AHEAD_MAX_MS >= 15 * 60_000)
    }
}
