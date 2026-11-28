package com.musicglass.desktop.audio

import com.musicglass.desktop.LyricsDocument
import com.musicglass.desktop.SongItem
import com.musicglass.desktop.automix.SongStructure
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

internal enum class SleepFadeBreak { PhraseEnd, LyricGap, SongEnd }

internal data class SleepFadeTarget(val endMs: Long, val source: SleepFadeBreak)

internal const val SLEEP_FADE_DEFAULT_MS = 15_000L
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

/**
 * Finds the best natural fade-out endpoint at or after [earliestEndMs] inside a song of [durationMs]:
 * 1. Phrase end from [structure] (`longLinesMs` / `phraseLinesMs` / `outroStartMs`).
 * 2. Next gap in synced [lyrics] (end of a line followed by >= 1,200 ms silence, or last line end).
 * 3. Song end ([durationMs]).
 */
internal fun naturalSleepFadeEndMs(
    positionMs: Long,
    durationMs: Long,
    earliestEndMs: Long,
    fadeMs: Long = SLEEP_FADE_DEFAULT_MS,
    structure: SongStructure? = null,
    lyrics: LyricsDocument? = null,
): SleepFadeTarget {
    val safeDuration = durationMs.coerceAtLeast(positionMs)
    val floor = maxOf(earliestEndMs, positionMs + fadeMs.coerceAtLeast(2_000L))
    if (safeDuration <= floor) return SleepFadeTarget(safeDuration, SleepFadeBreak.SongEnd)

    if (structure != null) {
        val phraseCandidates = buildList {
            structure.longLinesMs.forEach { add(it) }
            structure.phraseLinesMs.forEach { add(it) }
            structure.outroStartMs?.let { add(it) }
        }.filter { it in floor..safeDuration }.sorted()
        phraseCandidates.firstOrNull()?.let { return SleepFadeTarget(it, SleepFadeBreak.PhraseEnd) }
    }

    val timed = lyrics?.lines?.filter { it.startMs >= 0L }?.sortedBy { it.startMs }.orEmpty()
    if (timed.isNotEmpty()) {
        for (i in timed.indices) {
            val line = timed[i]
            val lineEnd = line.endMs.takeIf { it > line.startMs } ?: (line.startMs + 2_500L)
            val nextStart = timed.getOrNull(i + 1)?.startMs ?: safeDuration
            val gap = nextStart - lineEnd
            if (gap >= 1_200L) {
                val breakPoint = (lineEnd + minOf(gap / 2L, 1_500L)).coerceAtMost(safeDuration)
                if (breakPoint >= floor) return SleepFadeTarget(breakPoint, SleepFadeBreak.LyricGap)
            }
        }
    }

    return SleepFadeTarget(safeDuration, SleepFadeBreak.SongEnd)
}
