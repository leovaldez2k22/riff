package com.musicglass.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs

/** A tab lens mid-glide: where its rectangle is and how far it is stretched along the direction of travel. */
internal data class LensStep(val rect: Rect, val stretchY: Float)

/** How much the lens stretches at the fastest point of a glide (8 %, the brief's M12). */
internal const val TAB_LENS_STRETCH = .08f

/**
 * The lens's frame [progress] of the way from [from] to [to]. It stretches along the vertical path by up to
 * [TAB_LENS_STRETCH] at the halfway point and is unstretched at both ends, so a faster move reads as more of a stretch.
 * The pure part, so the numbers are testable without a scene.
 */
internal fun tabLensStep(progress: Float, from: Rect, to: Rect): LensStep {
    val p = progress.coerceIn(0f, 1f)
    fun lerp(a: Float, b: Float) = a + (b - a) * p
    val rect = Rect(lerp(from.left, to.left), lerp(from.top, to.top), lerp(from.right, to.right), lerp(from.bottom, to.bottom))
    return LensStep(rect, TAB_LENS_STRETCH * (1f - abs(2f * p - 1f)))
}
