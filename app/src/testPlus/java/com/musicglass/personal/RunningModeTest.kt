package com.musicglass.personal

import org.junit.Assert.*
import org.junit.Test

class RunningModeTest {
    private fun track(id: String, live: Boolean = false) = ProviderTrack(
        videoId = id, title = "Track $id", artist = "Artist", artworkUrl = "", isLive = live,
    )

    @Test fun stepCadenceTrackerSmoothsRegularStepsAndResetsAfterPause() {
        val tracker = StepCadenceTracker(windowSteps = 6)
        // 170 SPM -> 352.94 ms per step
        var t = 1_000L
        assertNull(tracker.onStep(t))
        assertNull(tracker.onStep(t + 353))
        assertNull(tracker.onStep(t + 706))
        val spm = tracker.onStep(t + 1_059)
        assertNotNull(spm)
        assertEquals(170.0, spm!!, 1.5)

        // Single outlier bounce does not break the median.
        val afterOutlier = tracker.onStep(t + 1_310) // 251 ms short bounce
        assertEquals(170.0, afterOutlier!!, 5.0)

        // Pause > 2 s resets the window.
        assertNull(tracker.onStep(t + 5_000))
    }

    @Test fun matchesDirectHalfAndDoubleTempoWithinEightPercentAndComputesSpeedRatio() {
        val cadence = 170.0
        // Direct match (165 BPM -> speed 170/165 ≈ 1.030)
        val direct = matchBpmToCadence(165.0, cadence)!!
        assertEquals(1.0, direct.multiplier, 0.001)
        assertEquals(170f / 165f, direct.speedRatio, 0.005f)

        // Half-time match (85 BPM * 2 = 170 -> speed 1.0)
        val half = matchBpmToCadence(85.0, cadence)!!
        assertEquals(2.0, half.multiplier, 0.001)
        assertEquals(1.0f, half.speedRatio, 0.005f)

        // Out of tolerance (120 BPM is >8% away from 170 and 85)
        assertNull(matchBpmToCadence(120.0, cadence))

        val picked = pickRunningTracks(
            listOf(
                RunningTrackCandidate(track("off"), 120.0),
                RunningTrackCandidate(track("near"), 162.0),
                RunningTrackCandidate(track("exactHalf"), 85.0),
                RunningTrackCandidate(track("live", live = true), 170.0),
            ),
            cadenceSpm = cadence,
        )
        assertEquals(listOf("exactHalf", "near"), picked.map { it.first.videoId })
    }

    @Test fun automixBeatTimingScalesProportionallyAtNonOnePlaybackSpeeds() {
        val grid = BeatGrid(bpm = 120.0, beatsMs = longArrayOf(0L, 500L, 1_000L, 1_500L), downbeatsMs = longArrayOf(0L), confidence = 0.9f, downbeatConfidence = 0.8f)
        // At 1.06x speed, 1000 ms of song audio plays in ~943 ms wall-clock and effective BPM is 127.2.
        assertEquals(943L, automixWallTimeAtSpeed(1_000L, 1.06f))
        assertEquals(127.2, effectiveAutomixBpm(grid, 1.06f), 0.01)
        // At 0.94x speed, 1000 ms of song audio plays in ~1063 ms wall-clock and effective BPM is 112.8.
        assertEquals(1_063L, automixWallTimeAtSpeed(1_000L, 0.94f))
        assertEquals(112.8, effectiveAutomixBpm(grid, 0.94f), 0.01)
    }
}
