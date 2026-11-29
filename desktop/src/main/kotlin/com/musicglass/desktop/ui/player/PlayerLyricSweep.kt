package com.musicglass.desktop

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.isActive

/** How far [part] has been sung at [atMs], from 0 (not yet) to 1 (done): the phone's `playerLyricSweep`. */
internal fun playerLyricSweep(part: LyricPart, atMs: Long): Float =
    if (part.endMs <= part.startMs) (if (atMs >= part.startMs) 1f else 0f)
    else ((atMs - part.startMs).toFloat() / (part.endMs - part.startMs)).coerceIn(0f, 1f)

/**
 * Owner, 22 November 2026: the player's one lyric line lights word by word as it is sung, as on the phone
 * (app PlayerLyricLine.kt, SweptLyricLine): the line is drawn dim, and each word turns white from its start to its end,
 * with a soft edge where the sweep is. Only drawing reads [position], so the sweep never recomposes the row.
 */
@Composable
internal fun SweptPlayerLyric(text: String, parts: List<LyricPart>, style: TextStyle, position: () -> Long, modifier: Modifier = Modifier) {
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    val words = remember(layout, parts) {
        val measured = layout ?: return@remember emptyList()
        val end = measured.layoutInput.text.length
        parts.mapNotNull { part ->
            val from = part.from.coerceIn(0, end); val to = part.to.coerceIn(from, end)
            if (from == to) null else {
                val path = measured.getPathForRange(from, to)
                SweptWord(part, path, path.getBounds(), measured.getBidiRunDirection(from) == ResolvedTextDirection.Rtl)
            }
        }
    }
    val lit = RiffColors.white.copy(alpha = RiffImmersive.lyricAlpha)
    // Audit O3 (22 November 2026): every sung word redrew the whole line through its own clip on every frame. The sung
    // words now share one clip, rebuilt only when that set changes; only the word being sung draws on its own.
    val sung = remember(words) { SungClip() }
    BasicText(text, style = style.copy(color = RiffColors.white.copy(alpha = RiffImmersive.lyricSweepDim), platformStyle = RiffClearType), maxLines = 1,
        overflow = TextOverflow.Ellipsis, onTextLayout = { layout = it },
        modifier = modifier.drawWithContent {
            drawContent()
            val measured = layout ?: return@drawWithContent
            val now = position()
            val soft = RiffLyrics.sweepEdge.toPx()
            var signature = 0L
            words.forEachIndexed { index, word -> if (playerLyricSweep(word.part, now) >= 1f) signature = signature * 31 + index + 1 }
            if (signature != sung.signature) {
                sung.signature = signature
                sung.path = Path().apply { words.forEach { if (playerLyricSweep(it.part, now) >= 1f) addPath(it.path) } }
            }
            if (signature != 0L) clipPath(sung.path) { drawText(measured, color = lit) }
            for (word in words) {
                val fraction = playerLyricSweep(word.part, now)
                if (fraction <= 0f || fraction >= 1f) continue
                val bounds = word.bounds
                val brush = run {
                    val edge = if (word.rtl) bounds.right - bounds.width * fraction else bounds.left + bounds.width * fraction
                    if (word.rtl) Brush.horizontalGradient(listOf(Color.Transparent, lit), startX = edge - soft / 2, endX = edge + soft / 2)
                    else Brush.horizontalGradient(listOf(lit, Color.Transparent), startX = edge - soft / 2, endX = edge + soft / 2)
                }
                clipPath(word.path) { drawText(measured, brush = brush) }
            }
        })
}

/** The sung words' shared clip, and which words it holds. */
private class SungClip { var signature = 0L; var path = Path() }

private class SweptWord(val part: LyricPart, val path: Path, val bounds: Rect, val rtl: Boolean)

/**
 * The position the swept line reads while it draws: the audio clock moved on to this frame, as the lyrics page reads
 * it (LyricsView). Frames run only while [running] (a word-timed line is shown and the song plays).
 */
@Composable
internal fun rememberPlayerLyricClock(entryId: String?, playing: Boolean, running: Boolean, position: State<Long>,
    durationMs: Long, offsetMs: Long): () -> Long {
    val host = LocalDesktopHost.current
    var frameNanos by remember { mutableLongStateOf(System.nanoTime()) }
    LaunchedEffect(running, playing) {
        if (running && playing) while (isActive) frameNanos = ComposeLyricsFrameSource.nextFrameNanos()
    }
    val latest by rememberUpdatedState(Triple(entryId, playing, offsetMs))
    return remember(host, position, durationMs) {
        { LyricsPresentationClock.position(host?.clockAnchor?.value, latest.first, latest.second, frameNanos, position.value, durationMs) + latest.third }
    }
}
