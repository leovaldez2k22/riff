package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Test

/** 4.6.1 (D12): the next song is opened ahead without crossfade too, but never on paid data or a low-RAM phone. */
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
    @Test fun withoutCrossfadeAFewSecondsAreOpenedOnFreeData() {
        assertEquals(NEXT_SONG_PRELOAD_US, nextSongPreloadUs(crossfade = false, dataSaver = false, metered = false, lowRam = false))
    }
    @Test fun nothingAheadOnPaidDataOrALowRamPhone() {
        assertEquals(0L, nextSongPreloadUs(false, dataSaver = true, metered = false, lowRam = false))
        assertEquals(0L, nextSongPreloadUs(false, dataSaver = false, metered = true, lowRam = false))
        assertEquals(0L, nextSongPreloadUs(false, dataSaver = false, metered = false, lowRam = true))
    }
}
