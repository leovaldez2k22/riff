package com.musicglass.personal

import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.Path
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay

/** Feature 34.4: what the player's lyric row shows at a moment. */
internal sealed interface PlayerLyricRow {
    /**
     * A line of the lyrics; [past] when it is the last line sung rather than one being sung. [parts] are its words'
     * timings when the lyrics are word-synced, so the line lights word by word as in the full lyrics (phone checks
     * 29 Oct, bug 14); empty for line-synced lyrics.
     */
    data class Line(val text: String, val past: Boolean, val parts: List<LyricPart> = emptyList()) : PlayerLyricRow
    /** An instrumental stretch, [progress] of the way through. */
    data class Gap(val progress: Float) : PlayerLyricRow
}

internal const val PLAYER_LYRIC_POLL_MS = 250L

/**
 * How far through [part] the sweep is at [atMs], 0 to 1. The line is lit by drawing, a pixel at a time, as the full
 * lyrics are: a count of letters lit them one after another (owner, 30 Oct).
 */
internal fun playerLyricSweep(part: LyricPart, atMs: Long): Float =
    ((atMs - part.startMs).toFloat() / (part.endMs - part.startMs).coerceAtLeast(1)).coerceIn(0f, 1f)

/**
 * The row for [document] at [atMs]: the line being sung; between lines (and before the first) the last one sung
 * or the first to come, dimmed; the dots during an instrumental stretch; the first line of untimed lyrics. Null, and
 * no row, for an instrumental song or no lyrics.
 */
internal fun playerLyricRow(document: LyricsDocument?, atMs: Long): PlayerLyricRow? = PlayerLyrics.of(document)?.rowAt(atMs)

/**
 * 5.4.2: a song's lyrics made ready for the player's line once, when they arrive: the sung lines and the timed
 * lines with their instrumental gaps. [rowAt] then allocates nothing but the row it returns.
 */
internal class PlayerLyrics private constructor(val timed: Boolean, private val first: String, private val lines: List<LyricLine>) {
    companion object {
        /** Null for no lyrics, an instrumental song, or lyrics with nothing sung. */
        fun of(document: LyricsDocument?): PlayerLyrics? {
            if (document == null || document.instrumental) return null
            val first = document.lines.firstOrNull { it.text.isNotBlank() } ?: return null
            return PlayerLyrics(document.timed, first.text, if (document.timed) withInstrumentalGaps(document.lines) else emptyList())
        }
    }

    fun rowAt(atMs: Long): PlayerLyricRow {
    if (!timed) return PlayerLyricRow.Line(first, past = false)
    lines.firstOrNull { it.gap && atMs >= it.startMs && atMs < it.endMs }?.let {
        return PlayerLyricRow.Gap(((atMs - it.startMs).toFloat() / (it.endMs - it.startMs).coerceAtLeast(1)).coerceIn(0f, 1f))
    }
    val active = activeLyricLine(lines, atMs)
    if (active >= 0) return PlayerLyricRow.Line(lines[active].text, past = false, parts = lines[active].parts)
    val last = lines.lastOrNull { !it.gap && it.text.isNotBlank() && it.startMs in 0..atMs }
    return PlayerLyricRow.Line(last?.text ?: first, past = true)
    }

    /** Milliseconds until the next line/gap transition after [atMs], bounded for smooth boundary wakeups. */
    fun nextBoundaryDelayMs(atMs: Long): Long {
        if (!timed || lines.isEmpty()) return PLAYER_LYRIC_POLL_MS
        var next = Long.MAX_VALUE
        for (line in lines) {
            if (line.startMs > atMs && line.startMs < next) next = line.startMs
            val end = if (line.gap) line.endMs else line.untilMs
            if (end > atMs && end < next) next = end
            if (line.gap && atMs in line.startMs until line.endMs) return 32L
        }
        return if (next == Long.MAX_VALUE) PLAYER_LYRIC_POLL_MS else (next - atMs).coerceIn(16L, PLAYER_LYRIC_POLL_MS)
    }
}

/**
 * Owner, 13 Nov: the line sung at [atMs], for the seek bar's drag; null between lines (an instrumental stretch) and for
 * untimed lyrics, which have no place in time.
 */
internal fun seekLyricLine(lyrics: PlayerLyrics, atMs: Long): String? {
    if (!lyrics.timed) return null
    return (lyrics.rowAt(atMs + DEFAULT_LYRICS_OFFSET_MS) as? PlayerLyricRow.Line)?.text?.takeIf { it.isNotBlank() }
}

/**
 * The current song's lyrics for the seek bar: the same load as [PlayerLyricLine] (the repository shares it), so a drag
 * asks for nothing. Recomposes only when the song or its lyrics change.
 */
@Composable
internal fun rememberSeekLyrics(state: PlaybackUiState, provider: YouTubeMusicProvider): PlayerLyrics? {
    val context = LocalContext.current
    val repository = remember(context) { LyricsRepository.get(context) }
    // Taken from the state the panel already read, so the seek bar adds no read of its own (PlayerFixesTest).
    val track = remember(state.mediaId, state.title, state.artist, state.album, state.durationMs, state.live, state.video) {
        if (state.mediaId.isEmpty() || state.live || state.video) null
        else LyricsTrack(state.mediaId, state.title, state.artist, state.album, state.durationMs)
    }
    var document by remember(track) { mutableStateOf<LyricsDocument?>(null) }
    LaunchedEffect(track) {
        val wanted = track ?: return@LaunchedEffect
        repository.observe(wanted) { provider.lyricsFor(wanted.mediaId.removePrefix("yt:"), wanted.durationMs) }
            .collect { document = it.document }
    }
    return remember(document) { PlayerLyrics.of(document) }
}

/**
 * The current lyric line just above the seek bar. Tapping opens the full lyrics. It reads the lyrics the player has
 * already asked for, and the position only while it is shown.
 */
@Composable
internal fun PlayerLyricLine(playback: PlaybackGateway, provider: YouTubeMusicProvider, visible: Boolean, onLyrics: () -> Unit,
    modifier: Modifier = Modifier,
    /** False while the player moves: the line stays where it is and stands still, so the rows around it do not jump. */
    resting: Boolean = true) {
    val state = playback.state
    val context = LocalContext.current
    val repository = remember(context) { LyricsRepository.get(context) }
    val track = remember(state.mediaId, state.title, state.artist, state.album, state.durationMs) {
        LyricsTrack(state.mediaId, state.title, state.artist, state.album, state.durationMs)
    }
    var document by remember(track) { mutableStateOf<LyricsDocument?>(null) }
    LaunchedEffect(track) {
        if (state.mediaId.isEmpty() || state.live || state.video) return@LaunchedEffect
        repository.observe(track) { provider.lyricsFor(track.mediaId.removePrefix("yt:"), track.durationMs) }
            .collect { document = it.document }
    }
    // 5.4.2: prepared when the lyrics arrive; wake up right on the next lyric/gap boundary instead of waiting a blind 250 ms.
    val prepared = remember(document) { PlayerLyrics.of(document) }
    val displayLeadMs = if (state.playing) lyricDisplayLeadMs(LocalUiRefreshRate.current) else 0L
    var position by remember(state.mediaId) { mutableLongStateOf(playback.currentPositionMs()) }
    LaunchedEffect(visible && resting, state.mediaId, state.playing, prepared, displayLeadMs) {
        if (!visible || !resting) return@LaunchedEffect
        position = playback.currentPositionMs()
        if (state.playing) {
            while (visible && state.playing) {
                val waitMs = prepared?.nextBoundaryDelayMs(position + DEFAULT_LYRICS_OFFSET_MS + displayLeadMs) ?: PLAYER_LYRIC_POLL_MS
                delay(waitMs)
                position = playback.currentPositionMs()
            }
        } else {
            snapshotFlow { playback.positionMs }.collect { position = playback.currentPositionMs() }
        }
    }
    val row by remember(prepared, visible, displayLeadMs) { derivedStateOf { if (visible) prepared?.rowAt(position + DEFAULT_LYRICS_OFFSET_MS + displayLeadMs) else null } }
    val lastRow = remember { arrayOfNulls<PlayerLyricRow>(1) }
    row?.let { lastRow[0] = it }
    val motion = LocalMotionPolicy.current
    // A word-synced line follows the music each frame while it is shown; only its drawing reads the time.
    val parts = (row as? PlayerLyricRow.Line)?.takeUnless { it.past }?.parts.orEmpty()
    var now by remember(state.mediaId) { mutableLongStateOf(position) }
    LaunchedEffect(visible && resting, state.playing, parts, position) {
        now = playback.currentPositionMs()
        while (visible && resting && state.playing && parts.isNotEmpty()) { withFrameMillis { }; now = playback.currentPositionMs() }
    }
    AnimatedVisibility(row != null, modifier,
        // The rows above and below make room for it and close up again; they used to jump by its height.
        enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) + expandVertically(GlassMotion.timed(GlassMotion.selectionMs, motion)),
        exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)) + shrinkVertically(GlassMotion.exit(GlassMotion.selectionMs, motion))) {
        // On its way out it still says what it said, instead of vanishing at once.
        val shown = row ?: lastRow[0] ?: return@AnimatedVisibility
        val spoken = (shown as? PlayerLyricRow.Line)?.text ?: string(R.string.instrumental)
        Row(Modifier.fillMaxWidth().heightIn(min = RiffPlayer.circle).clickable(onClick = hapticClick(onLyrics))
            .semantics(mergeDescendants = true) { contentDescription = string(R.string.lyrics_x_open_full_lyrics, spoken) }
            .testTag("player_lyric_line"), verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(shown, Modifier.weight(1f, fill = false), label = "player lyric line",
                contentKey = { (it as? PlayerLyricRow.Line)?.text ?: "gap" },
                transitionSpec = {
                    if (motion.reduced) fadeIn(snap()) togetherWith fadeOut(snap())
                    else (fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) + slideInVertically(GlassMotion.timed(GlassMotion.selectionMs, motion)) { it / 4 }) togetherWith
                        fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))
                }) { current ->
                when (current) {
                    is PlayerLyricRow.Line -> if (current.parts.isEmpty() || current.past) Text(current.text,
                        color = White.copy(alpha = if (current.past) .55f else .92f),
                        fontSize = RiffPlayer.lyricLine, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    else SweptLyricLine(current.text, current.parts) { now + DEFAULT_LYRICS_OFFSET_MS + displayLeadMs }
                    is PlayerLyricRow.Gap -> Canvas(Modifier.width(RiffPlayer.lyricDot * (LYRIC_GAP_DOTS * 2 - 1)).heightIn(min = RiffPlayer.lyricDot)) {
                        val radius = RiffPlayer.lyricDot.toPx() / 2f
                        repeat(LYRIC_GAP_DOTS) { dot ->
                            drawCircle(White.copy(alpha = .3f + .62f * lyricGapDotFill(current.progress, dot)), radius,
                                Offset(radius + dot * radius * 4, size.height / 2f))
                        }
                    }
                }
            }
            Text("›", color = White.copy(alpha = .55f), fontSize = RiffPlayer.lyricLine, modifier = Modifier.padding(start = RiffSpace.tight))
        }
    }
}

/** A word-synced line, dim, with each word lit across as it is sung and a short soft edge at the sweep. Settings' lyrics preview draws one too. */
@Composable
internal fun SweptLyricLine(text: String, parts: List<LyricPart>, size: androidx.compose.ui.unit.TextUnit = RiffPlayer.lyricLine, position: () -> Long) {
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    // 5.4.2: each word's path, direction and bounds once per measured line; the words sung so far merged into one path.
    val words = remember(layout, parts) {
        val measured = layout ?: return@remember emptyList()
        parts.filter { it.to <= text.length }.map { part ->
            val path = measured.getPathForRange(part.from, part.to)
            SweptWord(part, path, measured.getBidiRunDirection(part.from) == ResolvedTextDirection.Rtl, path.getBounds())
        }
    }
    val sung = remember(words) { SungMerge(Path()) }
    Text(text, color = White.copy(alpha = .45f), fontSize = size, fontWeight = FontWeight.SemiBold,
        maxLines = 1, overflow = TextOverflow.Ellipsis, onTextLayout = { layout = it },
        modifier = Modifier.drawWithContent {
            drawContent()
            val measured = layout ?: return@drawWithContent
            val at = position()
            val soft = RiffLyrics.sweepEdge.toPx()
            // Wholly sung words: one clip and one text draw for all of them.
            val merged = sung.merge(words.size, at, { words[it].part.endMs }) { words[it].path }
            if (merged > 0) clipPath(sung.sung) { drawText(measured, SweptLit) }
            for (index in merged until words.size) {
                val word = words[index]
                val fraction = playerLyricSweep(word.part, at)
                if (fraction <= 0f) continue
                val bounds = word.bounds
                // Wholly sung, plain white; being sung, white up to the sweep and fading out over the soft edge.
                val brush = if (fraction >= 1f) SweptLit else {
                    val edge = if (word.rtl) bounds.right - bounds.width * fraction else bounds.left + bounds.width * fraction
                    Brush.horizontalGradient(if (word.rtl) SweptFadeIn else SweptFadeOut, startX = edge - soft / 2f, endX = edge + soft / 2f)
                }
                clipPath(word.path) { drawText(measured, brush) }
            }
        })
}

private class SweptWord(val part: LyricPart, val path: Path, val rtl: Boolean, val bounds: androidx.compose.ui.geometry.Rect)
private val SweptLitColor = White.copy(alpha = .92f)
private val SweptLit = SolidColor(SweptLitColor)
private val SweptFadeOut = listOf(SweptLitColor, Color.Transparent)
private val SweptFadeIn = listOf(Color.Transparent, SweptLitColor)
