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
 * signalled with a strong vibration and locks there ([VIDEO_FILL_HOLD_DP]); a pinch let go close to full screen settles on it; past full screen one finger moves
 * the picture. Offsets are in pixels from the screen's centre, where both players centre the picture.
 */
internal const val VIDEO_ZOOM_MAX = 3f

/** How close to full screen, as a share of it, a released pinch settles on it. */
internal const val VIDEO_ZOOM_SNAP = .05f

/**
 * Full screen locks while the fingers are still on the glass (owner, 12 December: it kept expanding and only snapped back
 * when let go). Crossing full screen from either side lands on it; it stays there until the fingers have spread this far
 * apart since (in dp), or pinched together [VIDEO_FILL_LET_GO_DP]; then the zoom follows the fingers again from full
 * screen. A distance, not a ratio: with the fingers close together a ratio was used up in a centimetre.
 */
internal const val VIDEO_FILL_HOLD_DP = 140f
internal const val VIDEO_FILL_LET_GO_DP = 90f

/** Below this a released pinch goes back to the fit size, so a picture is never left a hair larger than fit. */
internal const val VIDEO_ZOOM_REST = 1.02f

private const val EPSILON = .001f

/** The scale at which [picture] (its fit size on screen) covers [screen]; 1 until both are known. */
internal fun videoFillScale(screen: Size, picture: Size): Float =
    if (screen.width <= 0f || screen.height <= 0f || picture.width <= 0f || picture.height <= 0f) 1f
    else maxOf(screen.width / picture.width, screen.height / picture.height).coerceAtLeast(1f)

internal fun videoMaxScale(fill: Float, most: Float = VIDEO_ZOOM_MAX) = maxOf(most, fill)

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

/** A video fills the screen by itself only where little of it is lost: not one that is square, or stands on its side. */
internal fun fillsWell(fill: Float): Boolean = fill > 1f + EPSILON && fill <= VIDEO_FILLS_MOST
private const val VIDEO_FILLS_MOST = 1.4f

/** Whether going from [before] to [after] reached full screen from below: the moment of the strong vibration. */
internal fun reachedVideoFill(before: Float, after: Float, fill: Float): Boolean =
    fill > 1f + EPSILON && before < fill - EPSILON && after >= fill - EPSILON

/**
 * The zoom of one full-screen session. Its fields are snapshot state, so the player and the video surface read them
 * without being recomposed by each other. [screen] is set by the player, [picture] by the video surface.
 */
@Stable internal class VideoZoom(private val most: Float = VIDEO_ZOOM_MAX) {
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

    /** The lock distances in pixels, set by the player from [VIDEO_FILL_HOLD_DP] and [VIDEO_FILL_LET_GO_DP]. */
    var holdPx = VIDEO_FILL_HOLD_DP
    var letGoPx = VIDEO_FILL_LET_GO_DP

    /** Locked on full screen, and how far apart the fingers have moved since it locked (px, negative together). */
    var locked = false
        private set
    private var spread = 0f

    /**
     * One step of a pinch. [spreadPx] is how much further apart the fingers are than at the last step (negative when
     * closer). True when this step reached full screen from below.
     */
    fun zoomBy(factor: Float, focus: Offset, pan: Offset = Offset.Zero, spreadPx: Float = 0f): Boolean {
        val before = scale; val fillAt = fill; val max = videoMaxScale(fillAt, most)
        val wanted = (before * factor).coerceIn(1f, max)
        val next = when {
            locked -> {
                spread += spreadPx
                if (spread >= holdPx || spread <= -letGoPx) { locked = false; wanted } else fillAt
            }
            fillAt > 1f + EPSILON && (before < fillAt - EPSILON && wanted >= fillAt || before > fillAt + EPSILON && wanted <= fillAt) -> {
                locked = true; spread = 0f; fillAt
            }
            else -> wanted
        }
        return step(before, fillAt, next, focus, pan)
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
        // A picture left on full screen is locked there for the next pinch too.
        locked = atFill; spread = 0f
        return reachedVideoFill(before, next, fillAt)
    }

    /** Straight to full screen, and held there. */
    fun fillNow() { if (fill > 1f + EPSILON) { scale = fill; offset = Offset.Zero; locked = true; spread = 0f } }

    fun reset() { scale = 1f; offset = Offset.Zero; locked = false; spread = 0f }
}
