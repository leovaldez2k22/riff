package com.musicglass.personal

import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ln

/**
 * Phase 2.3 (Riff+, feature 19): Sleep queue — builds a calm queue from analysed songs already on the phone
 * (low loudness, slow tempo, low energy, weighted towards songs played often; Phase 5 mood tags take priority when
 * present), falls back to read-only YouTube Music Sleep/Chill lists for mostly streamed libraries, and picks a natural
 * fade-out point (phrase end from whole-song structure → next gap in synced lyrics → song end).
 */
internal data class CalmCandidate(
    val track: ProviderTrack,
    val bpm: Double? = null,
    val loudnessDb: Double? = null,
    val energy: Float? = null,
    val playCount: Int = 0,
    val moodTags: Set<String> = emptySet(),
)

/** Which natural boundary chose the fade-out point, for diagnostics and tests. */
internal enum class SleepFadeBreak { PhraseEnd, LyricGap, SongEnd }

internal data class SleepFadeTarget(val endMs: Long, val source: SleepFadeBreak)

private val CALM_MOOD_TAGS = setOf("calm", "sleep", "chill", "ambient", "acoustic", "soft")
private val ENERGETIC_MOOD_TAGS = setOf("energetic", "workout", "party", "intense", "hype")
internal val SLEEP_MOOD_QUERIES = listOf("Sleep calm acoustic", "Chill late night music")

/**
 * Scores calmness (higher = calmer and more suitable for sleep). Mood tags from Phase 5 lead when present;
 * otherwise tempo (ideal ~60–90 BPM), low loudness, and low energy dominate, with a gentle familiarity bonus
 * from [CalmCandidate.playCount].
 */
internal fun calmScore(candidate: CalmCandidate): Double {
    var score = 0.0
    val lowerTags = candidate.moodTags.map { it.lowercase() }.toSet()
    if (lowerTags.any { it in CALM_MOOD_TAGS }) score += 40.0
    if (lowerTags.any { it in ENERGETIC_MOOD_TAGS }) score -= 40.0

    candidate.bpm?.takeIf { it in 30.0..240.0 }?.let { bpm ->
        // Fold double-time readings gently; 65–88 BPM is ideal sleep tempo.
        val folded = if (bpm > 150.0) bpm / 2.0 else bpm
        val dist = abs(folded - 76.0)
        score += (30.0 - dist * 0.65).coerceIn(-20.0, 30.0)
    }
    candidate.loudnessDb?.takeIf { it.isFinite() }?.let { lufs ->
        // Quieter tracks (-18 dB and below) score higher than -6 dB brickwalled tracks.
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
        .filter { !it.track.isLive }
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

    // 1) Whole-song structure phrase boundaries (prefer 16-bar long lines, then 8-bar phrase lines, then outro start).
    if (structure != null) {
        val phraseCandidates = buildList {
            structure.longLinesMs.forEach { add(it) }
            structure.phraseLinesMs.forEach { add(it) }
            structure.outroStartMs?.let { add(it) }
        }.filter { it in floor..safeDuration }.sorted()
        phraseCandidates.firstOrNull()?.let { return SleepFadeTarget(it, SleepFadeBreak.PhraseEnd) }
    }

    // 2) Next gap in synced lyrics (>= 1,200 ms between consecutive lines, or after the final sung line).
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

    // 3) Fallback: song's end.
    return SleepFadeTarget(safeDuration, SleepFadeBreak.SongEnd)
}

/**
 * Builds a calm sleep queue for Riff+: gathers downloaded analysed songs first (using DjAnalysis, SongStructure,
 * BundleLoudness, and Phase 5 mood tags if present); falls back to read-only YouTube Music Sleep/Chill searches
 * when fewer than 5 analysed songs exist on the phone.
 */
internal suspend fun buildCalmSleepQueue(context: Context, provider: YouTubeMusicProvider, limit: Int = 25): List<ProviderTrack> =
    withContext(Dispatchers.IO) {
        val store = OfflineMusicStore.get(context)
        val dj = DjAnalysisStore.get(context)
        val structures = SongStructureStore.get(context)
        val downloads = store.rows(store.currentScope).filter { it.status == DownloadState.Complete && !it.track.isLive }
        val localCandidates = downloads.map { dl ->
            val mediaId = "yt:${dl.track.videoId}"
            val djRec = dj.read(mediaId)
            val struct = structures.read(mediaId)
            val loudness = BundleLoudness.read(store.directory(dl.scope, dl.track.videoId))
            val tags = emptySet<String>() // Phase 5 wires AudioTagStore mood tags here.
            CalmCandidate(
                track = dl.track,
                bpm = struct?.bpm?.takeIf { it > 0 } ?: djRec?.bpm,
                loudnessDb = loudness,
                playCount = dl.plays,
                moodTags = tags,
            )
        }
        val analysed = localCandidates.filter { it.bpm != null || it.loudnessDb != null || it.moodTags.isNotEmpty() }
        if (analysed.size >= 5) {
            return@withContext rankCalmSongs(analysed, limit).map { it.track }
        }
        // Streamed-library fallback: read-only Sleep/Chill search lists (writes nothing to the account).
        val remote = SLEEP_MOOD_QUERIES.flatMap { q -> provider.search(q).getOrNull().orEmpty() }
            .filter { !it.isLive }
            .distinctBy { it.videoId }
            .take(limit)
        (rankCalmSongs(localCandidates, limit).map { it.track } + remote).distinctBy { it.videoId }.take(limit)
    }

/** Button inside [SleepTimerDialog] (Riff+ only) that queues calm songs and arms a 30-minute sleep timer. */
@Composable internal fun SleepQueueDialogAction(playback: PlaybackGateway, onDismiss: () -> Unit) {
    if (playback is LaptopPlayer) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    TextButton(
        enabled = !loading,
        onClick = {
            loading = true
            uiHaptic(HapticCue.Confirm)
            scope.launch {
                val tracks = buildCalmSleepQueue(context, YouTubeMusicProvider.shared(context))
                loading = false
                if (tracks.isNotEmpty()) {
                    playback.playCollection(tracks, 0, string(R.string.sleep_queue_title))
                    if (playback.state.sleepDeadlineMs <= 0L && playback.state.sleepSongsLeft <= 0) {
                        playback.setSleepTimer(30)
                    }
                    onDismiss()
                }
            }
        },
        modifier = Modifier.fillMaxWidth().testTag("sleep_queue_start"),
    ) {
        Text(string(if (loading) R.string.sleep_queue_building else R.string.sleep_queue_action), color = Pink)
    }
}
