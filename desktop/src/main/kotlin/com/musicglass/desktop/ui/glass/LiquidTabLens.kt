package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.roundToInt

/** A tab lens mid-glide: where its rectangle is and how far it is stretched along the direction of travel. */
internal data class TabLensStep(val rect: Rect, val stretchY: Float)

/** How much the lens stretches at the fastest point of a glide (8 %, the brief's M12). */
internal const val TAB_LENS_STRETCH = .08f

/**
 * The lens's frame [progress] of the way from [from] to [to]. It stretches along the vertical path by up to
 * [TAB_LENS_STRETCH] at the halfway point and is unstretched at both ends, so a faster move reads as more of a stretch.
 * The pure part, so the numbers are testable without a scene.
 */
internal fun tabLensStep(progress: Float, from: Rect, to: Rect): TabLensStep {
    val p = progress.coerceIn(0f, 1f)
    fun lerp(a: Float, b: Float) = a + (b - a) * p
    val rect = Rect(lerp(from.left, to.left), lerp(from.top, to.top), lerp(from.right, to.right), lerp(from.bottom, to.bottom))
    return TabLensStep(rect, TAB_LENS_STRETCH * (1f - abs(2f * p - 1f)))
}

/**
 * Recovery R4.4 (M12): the sidebar's moving selection (Step 6 uses it). One `Control`-glass pill glides from the old
 * item's bounds to the selected item's with `settle`, stretching 8 % along the path and settling back, so the column
 * reads as one liquid control. Bounds are in the parent's coordinates (vertical items, unlike the phone's bottom tabs).
 * Reduced motion puts the pill on the new item at once.
 */
@Composable
internal fun RiffTabLens(bounds: List<Rect>, selected: Int, modifier: Modifier = Modifier, snap: Boolean = false) {
    val target = bounds.getOrNull(selected) ?: return
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(selected, target, motion.reduced, snap) {
        if (snap) { from = target; to = target; progress.snapTo(1f); return@LaunchedEffect }
        if (target == to && progress.value >= 1f) return@LaunchedEffect
        from = tabLensStep(progress.value, from, to).rect
        to = target
        if (motion.reduced) progress.snapTo(1f)
        else {
            progress.snapTo(0f)
            progress.animateTo(1f, GlassMotion.settle(motion))
        }
    }
    val frame = tabLensStep(progress.value, from, to)
    val rect = frame.rect
    val capsule = RoundedCornerShape(50)
    Box(
        modifier.offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }.testTag("sidebar_lens")
            .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
            .graphicsLayer {
                scaleY = 1f + frame.stretchY
                scaleX = 1f - frame.stretchY / 4f
            },
    ) {
        // The lens's glass, then a light face so the selection reads even over a dark page (rule 16).
        Box(Modifier.matchParentSize().riffGlass(RiffGlassRole.Control, capsule))
        Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Color.White.copy(alpha = RiffOpacity.glassTintFloor), capsule))
    }
}
