package com.musicglass.personal

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.abs

/**
 * Pinch zoom of the full-screen video (owner, 12 December 2026): from the fit size, never smaller, up to [VIDEO_ZOOM_MAX]
 * times it (or to full screen, when the picture needs more than that to cover it). Reaching full screen from below is
 * signalled with a strong vibration and holds there ([VIDEO_FILL_HOLD]); a pinch let go close to full screen settles on it; past full screen one finger moves
 * the picture. Offsets are in pixels from the screen's centre, where both players centre the picture.
 */
internal const val VIDEO_ZOOM_MAX = 3f

/** How close to full screen, as a share of it, a released pinch settles on it. */
internal const val VIDEO_ZOOM_SNAP = .05f

/**
 * Full screen holds (owner, 12 December: "very easy to enlarge past it"). Once there, the fingers must spread this much
 * further to zoom on past it, or pinch in to [VIDEO_FILL_LET_GO] of it to go back below; anything between stays on it.
 * Crossing full screen from either side lands on it first.
 */
internal const val VIDEO_FILL_HOLD = 1.45f
internal const val VIDEO_FILL_LET_GO = .8f

/** Below this a released pinch goes back to the fit size, so a picture is never left a hair larger than fit. */
internal const val VIDEO_ZOOM_REST = 1.02f

private const val EPSILON = .001f

/** The scale at which [picture] (its fit size on screen) covers [screen]; 1 until both are known. */
internal fun videoFillScale(screen: Size, picture: Size): Float =
    if (screen.width <= 0f || screen.height <= 0f || picture.width <= 0f || picture.height <= 0f) 1f
    else maxOf(screen.width / picture.width, screen.height / picture.height).coerceAtLeast(1f)

internal fun videoMaxScale(fill: Float) = maxOf(VIDEO_ZOOM_MAX, fill)

/** [offset] kept so that no edge of the zoomed picture comes inside the screen on an axis where it overflows. */
internal fun clampVideoOffset(offset: Offset, scale: Float, screen: Size, picture: Size): Offset {
    val x = ((picture.width * scale - screen.width) / 2f).coerceAtLeast(0f)
    val y = ((picture.height * scale - screen.height) / 2f).coerceAtLeast(0f)
    // + 0f: coerceIn into [-0, 0] can give -0, which is not equal to Offset.Zero.
    return Offset(offset.x.coerceIn(-x, x) + 0f, offset.y.coerceIn(-y, y) + 0f)
}

/** The scale and offset after zooming by [factor] about [focus] (from the screen's centre): the point under it stays put. */
internal fun zoomVideoAbout(scale: Float, offset: Offset, factor: Float, focus: Offset, max: Float): Pair<Float, Offset> {
    val next = (scale * factor).coerceIn(1f, max)
    val ratio = next / scale
    return next to (focus - (focus - offset) * ratio)
}

/** Where a released pinch rests: on full screen when within [VIDEO_ZOOM_SNAP] of it, on the fit size just above it. */
internal fun settleVideoScale(scale: Float, fill: Float): Float = when {
    fill > 1f + EPSILON && abs(scale - fill) <= fill * VIDEO_ZOOM_SNAP -> fill
    scale < VIDEO_ZOOM_REST -> 1f
    else -> scale
}

/** Whether going from [before] to [after] reached full screen from below: the moment of the strong vibration. */
internal fun reachedVideoFill(before: Float, after: Float, fill: Float): Boolean =
    fill > 1f + EPSILON && before < fill - EPSILON && after >= fill - EPSILON

/**
 * The zoom of one full-screen session. Its fields are snapshot state, so the player and the video surface read them
 * without being recomposed by each other. [screen] is set by the player, [picture] by the video surface.
 */
@Stable internal class VideoZoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    var screen by mutableStateOf(Size.Zero)
    var picture by mutableStateOf(Size.Zero)

    val fill: Float get() = videoFillScale(screen, picture)
    val zoomed: Boolean get() = scale > 1f + EPSILON
    val atFill: Boolean get() = fill > 1f + EPSILON && abs(scale - fill) <= EPSILON

    /** The offset as shown: kept inside the picture even after the screen or the picture changed size. */
    val shownOffset: Offset get() = clampVideoOffset(offset, scale, screen, picture)

    /** Held on full screen, and how far the fingers have pinched since it was reached (1 = not at all). */
    private var holding = false
    private var pressure = 1f

    /** One step of a pinch. True when this step reached full screen from below. */
    fun zoomBy(factor: Float, focus: Offset, pan: Offset = Offset.Zero): Boolean {
        val before = scale; val fillAt = fill; val max = videoMaxScale(fillAt)
        val wanted = (before * factor).coerceIn(1f, max)
        if (fillAt > 1f + EPSILON && !holding && (before < fillAt - EPSILON && wanted >= fillAt || before > fillAt + EPSILON && wanted <= fillAt)) {
            holding = true; pressure = 1f
            // The whole pinch counts, not the part left after clamping, so one big pinch carries straight through.
            return step(before, fillAt, held(fillAt, max, before * factor / fillAt), focus, pan)
        }
        return step(before, fillAt, if (holding) held(fillAt, max, factor) else wanted, focus, pan)
    }

    /** The scale while held on full screen, after pinching by [factor] more: full screen, or free of it past either end. */
    private fun held(fillAt: Float, max: Float, factor: Float): Float {
        pressure *= factor
        return when {
            pressure >= VIDEO_FILL_HOLD -> { holding = false; (fillAt * pressure / VIDEO_FILL_HOLD).coerceAtMost(max) }
            pressure <= VIDEO_FILL_LET_GO -> { holding = false; (fillAt * pressure / VIDEO_FILL_LET_GO).coerceAtLeast(1f) }
            else -> fillAt
        }
    }

    private fun step(before: Float, fillAt: Float, next: Float, focus: Offset, pan: Offset): Boolean {
        val moved = focus - (focus - shownOffset) * (next / before)
        scale = next; offset = clampVideoOffset(moved + pan, next, screen, picture)
        return reachedVideoFill(before, next, fillAt)
    }

    fun panBy(delta: Offset) { offset = clampVideoOffset(shownOffset + delta, scale, screen, picture) }

    /** The pinch was let go. True when settling reached full screen from below. */
    fun settle(): Boolean {
        val before = scale; val fillAt = fill
        val next = settleVideoScale(before, fillAt)
        scale = next; offset = clampVideoOffset(offset, next, screen, picture)
        // A picture left on full screen holds there for the next pinch too.
        holding = atFill; pressure = 1f
        return reachedVideoFill(before, next, fillAt)
    }

    fun reset() { scale = 1f; offset = Offset.Zero; holding = false; pressure = 1f }
}
