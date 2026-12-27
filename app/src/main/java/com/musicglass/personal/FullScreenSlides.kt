package com.musicglass.personal

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What one finger does over a full-screen picture at its fit size, for a player that wants more than a drag down to leave.
 * Nothing of it runs while the screen is locked, the picture is zoomed or TalkBack is on.
 */
internal interface FullScreenSlides {
    /** A finger that began at [from] has moved by [by]. True takes the slide: it neither taps nor leaves full screen. */
    fun move(from: Offset, by: Offset, area: Size): Boolean
    fun end(cancelled: Boolean)
    /** A finger that stays still for a moment; false when it is lifted. */
    fun hold(on: Boolean)
    /** The finger that holds has moved by [by] since it came down. */
    fun held(by: Offset) {}
    /** Whether two fingers zoom, whether a video begins filling the screen, and whether reaching it is felt. */
    val pinches: Boolean get() = true
    val fills: Boolean get() = false
    val felt: Boolean get() = true
    /** How many times its size a picture can be pulled to. */
    val zoomMost: Float get() = VIDEO_ZOOM_MAX
    /** What is shown of a slide, over the picture and under the controls; [bare] while those are away. */
    @Composable fun BoxScope.Marks(bare: Boolean)
}

/** This much of the line, to either side of where a finger set out, leads back to there. */
internal const val SNAP_PART = .01f
/**
 * Where a video was when a finger began to move through it. Once the finger has been away, coming near again holds it at
 * just that place, so that letting go there changes nothing. [near] is how near, in milliseconds. In the same way it is
 * held where a chapter starts ([marks]), more narrowly where chapters are short.
 */
internal class SeekSnap(val homeMs: Long, private val near: Long, marks: List<Long> = emptyList()) {
    private val marks = marks.filter { it > 0 }.distinct().sorted(); private var mark: Long? = null
    private var away = false
    var held = false; private set
    /** Where a finger that points at [to] leads; [onHeld] each time it has come back. */
    fun place(to: Long, onHeld: () -> Unit): Long {
        val far = kotlin.math.abs(to - homeMs)
        if (!away) { away = far > near * 3 / 2; return to }
        val was = held; held = far <= if (was) near * 5 / 4 else near
        if (held && !was) onHeld()
        if (held) { mark = null; return homeMs }
        val before = mark; mark = before?.takeIf { kotlin.math.abs(to - it) <= room(it) * 5 / 4 } ?: marks.minByOrNull { kotlin.math.abs(to - it) }?.takeIf { kotlin.math.abs(to - it) <= room(it) }
        if (mark != null && mark != before) onHeld()
        return mark ?: to
    }
    /** How near [at] a finger is held: never so far that no place between two chapters could be reached. */
    private fun room(at: Long): Long { val n = marks.indexOf(at); return minOf(near, (at - (marks.getOrNull(n - 1) ?: 0)) / 4, ((marks.getOrNull(n + 1) ?: Long.MAX_VALUE) - at) / 4) }
}

/** A stretch of the timeline in a colour of its own. */
internal data class BarMark(val startMs: Long, val endMs: Long, val color: androidx.compose.ui.graphics.Color)

/** Loudness past the phone's own, asked for by a screen for as long as it shows a video; 1 is none. The booster in Settings is apart. */
internal val screenGain = MutableStateFlow(1f)
/** Below 1 what Watch plays is quieter than the phone is set to, as was asked for a channel. */
internal val screenTrim = MutableStateFlow(1f)
/** Watch's Shorts are silent for as long as they play; what is not Watch's is always heard ([PictureSwitch]). */
internal val screenMute = MutableStateFlow(false)

/** The colour of the line, the dot and what is chosen in a full-screen player: Watch brings its own, null is Listen's. */
internal val LocalFullScreenTint = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.ui.graphics.Color?> { null }
@androidx.compose.runtime.Composable internal fun fullScreenTint() = LocalFullScreenTint.current ?: RiffFullPlayer.pink

/** How much each part of the video is watched, 0 to 1 from its beginning to its end; empty where that is not known. */
internal val LocalWatchedMost = staticCompositionLocalOf<List<Float>> { emptyList() }
/** The hills of what is watched most, standing on [foot] and at most [high] tall, as YouTube shows them while a finger moves through the video. */
internal fun DrawScope.watchedMost(parts: List<Float>, foot: Float, high: Float) {
    if (parts.size < 2) return
    val step = size.width / parts.size; fun x(i: Int) = (i + .5f) * step
    fun y(i: Int) = foot - parts[i].coerceIn(0f, 1f) * high
    val hills = Path().apply { moveTo(0f, foot); lineTo(0f, y(0)); lineTo(x(0), y(0)); for (i in 1 until parts.size) { val middle = (x(i - 1) + x(i)) / 2; cubicTo(middle, y(i - 1), middle, y(i), x(i), y(i)) }; lineTo(size.width, y(parts.lastIndex)); lineTo(size.width, foot); close() }
    drawPath(hills, Brush.verticalGradient(listOf(Color.White.copy(alpha = .62f), Color.White.copy(alpha = .38f)), startY = foot - high, endY = foot))
}
