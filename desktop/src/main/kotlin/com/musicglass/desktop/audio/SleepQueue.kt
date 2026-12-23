package com.musicglass.desktop.audio

import com.musicglass.desktop.SongItem
import kotlin.math.abs
import kotlin.math.ln

/**
 * PLAN.md Task 15.13 (Riff+ feature 19): desktop port of the phone's Sleep queue
 * (`app/src/plus/java/com/musicglass/personal/SleepQueue.kt`).
 * Ranks measured songs calmest first (tempo and loudness, with a bonus for familiar songs)
 * and picks the natural fade-out endpoint (phrase end -> synced lyric gap -> song end).
 */
internal data class CalmCandidate(
    val track: SongItem,
    val bpm: Double? = null,
    val loudnessDb: Double? = null,
    val playCount: Int = 0,
) {
    val measured: Boolean get() = bpm != null || loudnessDb != null
}

/** With fewer measured songs than this, the phone and Riff for Windows fill the queue from YouTube Music's sleep lists. */
internal const val CALM_MEASURED_ENOUGH = 5
internal const val CALM_QUEUE_SONGS = 25
/** The phone's own searches (SleepQueue.kt, SLEEP_MOOD_QUERIES). */
internal val SLEEP_MOOD_QUERIES = listOf("Sleep calm acoustic", "Chill late night music")

/** Scores calmness (higher = calmer and more suitable for sleep), matching phone `calmScore`. */
internal fun calmScore(candidate: CalmCandidate): Double {
    var score = 0.0
    candidate.bpm?.takeIf { it in 30.0..240.0 }?.let { bpm ->
        val folded = if (bpm > 150.0) bpm / 2.0 else bpm
        val dist = abs(folded - 76.0)
        score += (30.0 - dist * 0.65).coerceIn(-20.0, 30.0)
    }
    candidate.loudnessDb?.takeIf { it.isFinite() }?.let { lufs ->
        score += ((-lufs - 10.0) * 1.8).coerceIn(-15.0, 22.0)
    }
    if (candidate.playCount > 0) {
        score += (ln(candidate.playCount.toDouble() + 1.0) * 3.5).coerceAtMost(12.0)
    }
    return score
}

/** The measured songs among [candidates], calmest first. A song nobody has measured may be anything, so it is left out. */
internal fun rankCalmSongs(candidates: List<CalmCandidate>, limit: Int = CALM_QUEUE_SONGS): List<CalmCandidate> =
    candidates
        .filter { it.measured && !it.track.isLive && !it.track.isEpisode }
        .sortedWith(compareByDescending<CalmCandidate> { calmScore(it) }.thenByDescending { it.playCount })
        .take(limit)

/** The songs of a calm queue: the measured ones, then songs found by [search] when too few are measured. */
internal suspend fun calmQueue(candidates: List<CalmCandidate>, limit: Int = CALM_QUEUE_SONGS, search: suspend (String) -> List<SongItem>): List<SongItem> {
    val own = rankCalmSongs(candidates, limit).map { it.track }
    if (own.size >= CALM_MEASURED_ENOUGH) return own
    val found = SLEEP_MOOD_QUERIES.flatMap { query ->
        try { search(query) } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel } catch (_: Exception) { emptyList() }
    }.filter { !it.isLive && !it.isEpisode && it.available }
    return (own + found).distinctBy { it.id }.take(limit)
}
