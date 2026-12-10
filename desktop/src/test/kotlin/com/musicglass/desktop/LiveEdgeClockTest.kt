package com.musicglass.desktop

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Owner's bug round, 10 December 2026 (RA3): a paused live station runs behind the broadcast until Go live. */
class LiveEdgeClockTest {
    @Test fun aPauseCountsAsTimeBehindTheBroadcast() {
        val clock = LiveEdgeClock()
        clock.update("st", live = true, playing = false, buffering = true, nowMs = 0)
        clock.update("st", live = true, playing = true, buffering = false, nowMs = 2_000)
        assertEquals(0L, clock.behind("st", 10_000), "loading is not a pause")
        clock.update("st", live = true, playing = false, buffering = false, nowMs = 10_000)
        assertEquals(45_000L, clock.behind("st", 55_000), "behind for as long as it is paused")
        clock.update("st", live = true, playing = true, buffering = false, nowMs = 70_000)
        assertEquals(60_000L, clock.behind("st", 500_000), "resumed, it stays that far behind")
        assertTrue(shouldGoLive(LIVE_TARGET_OFFSET_MS + clock.behind("st", 500_000)))
    }

    @Test fun goLiveAndAnotherStationStartAtTheLivePoint() {
        val clock = LiveEdgeClock()
        clock.update("st", live = true, playing = true, buffering = false, nowMs = 0)
        clock.update("st", live = true, playing = false, buffering = false, nowMs = 1_000)
        clock.update("st", live = true, playing = true, buffering = false, nowMs = 120_000)
        clock.reset("st")
        assertEquals(0L, clock.behind("st", 200_000))
        assertFalse(shouldGoLive(LIVE_TARGET_OFFSET_MS + clock.behind("st", 200_000)))
        clock.update("other", live = true, playing = true, buffering = false, nowMs = 210_000)
        assertEquals(0L, clock.behind("other", 300_000))
        clock.update("song", live = false, playing = false, buffering = false, nowMs = 310_000)
        assertEquals(0L, clock.behind("other", 400_000), "a song is never behind")
    }
}
