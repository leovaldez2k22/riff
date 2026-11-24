package com.musicglass.personal

import kotlin.math.abs

/**
 * Phase 6.2 (Riff+, feature 14): Running mode cadence engine, tempo-matching queue filter, pitch-preserving
 * playback speed nudge, and Automix non-1.0x beat-timing check.
 *
 * Owner gate respected: `ACTIVITY_RECOGNITION` permission is NOT added to `AndroidManifest.xml` until the owner
 * explicitly approves it (Open Decision #4). This file contains the pure cadence, tempo matching, and Automix
 * speed-scaling logic so wiring the step sensor and UI toggle later is trivial once approved.
 */
internal const val RUNNING_TOLERANCE = 0.08
internal const val RUNNING_MIN_CADENCE_SPM = 100.0
internal const val RUNNING_MAX_CADENCE_SPM = 220.0

/** Rolling step-cadence estimator (steps per minute) from monotonic step timestamps in ms, resistant to outliers. */
internal class StepCadenceTracker(private val windowSteps: Int = 8) {
    private val timestamps = ArrayDeque<Long>()

    fun reset() = timestamps.clear()

    /** Records a step at [timestampMs] and returns the current smoothed cadence in SPM, or null until 4 steps arrive. */
    fun onStep(timestampMs: Long): Double? {
        if (timestamps.isNotEmpty() && timestampMs <= timestamps.last()) return cadenceSpm()
        // Reset window on a pause longer than 2 seconds between steps.
        if (timestamps.isNotEmpty() && timestampMs - timestamps.last() > 2_000L) timestamps.clear()
        timestamps.addLast(timestampMs)
        while (timestamps.size > windowSteps + 1) timestamps.removeFirst()
        return cadenceSpm()
    }

    fun cadenceSpm(): Double? {
        if (timestamps.size < 4) return null
        val intervals = (1 until timestamps.size)
            .map { timestamps[it] - timestamps[it - 1] }
            .filter { it in 220L..900L } // 66..272 SPM plausible step range
            .sorted()
        if (intervals.size < 3) return null
        val medianMs = intervals[intervals.size / 2].toDouble()
        val spm = 60_000.0 / medianMs
        return spm.takeIf { it in RUNNING_MIN_CADENCE_SPM..RUNNING_MAX_CADENCE_SPM }
    }
}

internal data class TempoMatch(
    val multiplier: Double, // 1.0 (direct), 2.0 (half-time song), or 0.5 (double-time song)
    val effectiveBpm: Double,
    val speedRatio: Float, // playback speed to match cadence exactly (pitch stays 1.0f)
    val relativeError: Double,
)

/**
 * Checks whether [songBpm] matches [cadenceSpm] within [tolerance] (±8% default) directly, at half tempo,
 * or at double tempo. Returns the best [TempoMatch] including the pitch-preserving speed nudge ratio.
 */
internal fun matchBpmToCadence(songBpm: Double, cadenceSpm: Double, tolerance: Double = RUNNING_TOLERANCE): TempoMatch? {
    if (songBpm !in 35.0..250.0 || cadenceSpm !in RUNNING_MIN_CADENCE_SPM..RUNNING_MAX_CADENCE_SPM) return null
    val candidates = listOf(1.0, 2.0, 0.5).map { mult ->
        val eff = songBpm * mult
        val err = abs(eff - cadenceSpm) / cadenceSpm
        val speed = (cadenceSpm / eff).toFloat()
        TempoMatch(mult, eff, speed, err)
    }
    return candidates.filter { it.relativeError <= tolerance }.minByOrNull { it.relativeError }
}

internal data class RunningTrackCandidate(val track: ProviderTrack, val bpm: Double?)

/** Filters and orders [candidates] that match [cadenceSpm] within ±8% (or half/double), closest match first. */
internal fun pickRunningTracks(
    candidates: List<RunningTrackCandidate>,
    cadenceSpm: Double,
    limit: Int = 30,
): List<Pair<ProviderTrack, TempoMatch>> =
    candidates
        .asSequence()
        .filter { !it.track.isLive && it.bpm != null }
        .mapNotNull { c -> matchBpmToCadence(c.bpm!!, cadenceSpm)?.let { m -> c.track to m } }
        .sortedBy { it.second.relativeError }
        .take(limit)
        .toList()

/**
 * Automix beat-timing check at non-1.0x playback speeds:
 * When Media3 plays at [speed] (pitch = 1.0f), wall-clock time between two song positions scales by `1 / speed`,
 * and effective BPM becomes `bpm * speed`. Returns the wall-clock duration in ms for a [songDeltaMs] beat span.
 */
internal fun automixWallTimeAtSpeed(songDeltaMs: Long, speed: Float): Long {
    val safeSpeed = speed.coerceIn(0.5f, 2.0f)
    return (songDeltaMs / safeSpeed.toDouble()).toLong()
}

/** Adjusts a song's [BeatGrid] effective BPM and beat wall-clock spacing for playback at [speed]. */
internal fun effectiveAutomixBpm(grid: BeatGrid, speed: Float): Double = grid.bpm * speed.coerceIn(0.5f, 2.0f)
