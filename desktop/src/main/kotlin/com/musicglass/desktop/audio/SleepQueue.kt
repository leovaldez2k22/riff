package com.musicglass.desktop.audio

import com.musicglass.desktop.SongItem
import kotlin.math.abs
import kotlin.math.ln

/**
 * PLAN.md Task 15.13 (Riff+ feature 19): desktop port of the phone's Sleep queue
 * (`app/src/plus/java/com/musicglass/personal/SleepQueue.kt`).
 * Ranks analysed songs calmest-first (mood tags > tempo/loudness/energy + familiarity bonus)
 * and picks the natural fade-out endpoint (phrase end -> synced lyric gap -> song end).
 */
internal data class CalmCandidate(
    val track: SongItem,
    val bpm: Double? = null,
    val loudnessDb: Double? = null,
    val energy: Float? = null,
    val playCount: Int = 0,
    val moodTags: Set<String> = emptySet(),
)

private val CALM_MOOD_TAGS = setOf("calm", "sleep", "chill", "ambient", "acoustic", "soft")
private val ENERGETIC_MOOD_TAGS = setOf("energetic", "workout", "party", "intense", "hype")

/** Scores calmness (higher = calmer and more suitable for sleep), matching phone `calmScore`. */
internal fun calmScore(candidate: CalmCandidate): Double {
    var score = 0.0
    val lowerTags = candidate.moodTags.map { it.lowercase() }.toSet()
    if (lowerTags.any { it in CALM_MOOD_TAGS }) score += 40.0
    if (lowerTags.any { it in ENERGETIC_MOOD_TAGS }) score -= 40.0

    candidate.bpm?.takeIf { it in 30.0..240.0 }?.let { bpm ->
        val folded = if (bpm > 150.0) bpm / 2.0 else bpm
        val dist = abs(folded - 76.0)
        score += (30.0 - dist * 0.65).coerceIn(-20.0, 30.0)
    }
    candidate.loudnessDb?.takeIf { it.isFinite() }?.let { lufs ->
        score += ((-lufs - 10.0) * 1.8).coerceIn(-15.0, 22.0)
    }
    candidate.energy?.takeIf { it.isFinite() }?.let { energy ->
        score += ((1.0 - energy.coerceIn(0f, 1f)) * 20.0)
    }
    if (candidate.playCount > 0) {
        score += (ln(candidate.playCount.toDouble() + 1.0) * 3.5).coerceAtMost(12.0)
    }
    return score
}

/** Ranks [candidates] calmest first, preferring analysed songs over completely unanalysed ones. */
internal fun rankCalmSongs(candidates: List<CalmCandidate>, limit: Int = 30): List<CalmCandidate> =
    candidates
        .filter { !it.track.isLive && !it.track.isEpisode }
        .sortedWith(
            compareByDescending<CalmCandidate> {
                it.moodTags.isNotEmpty() || it.bpm != null || it.loudnessDb != null || it.energy != null
            }.thenByDescending { calmScore(it) }.thenByDescending { it.playCount },
        )
        .take(limit)
