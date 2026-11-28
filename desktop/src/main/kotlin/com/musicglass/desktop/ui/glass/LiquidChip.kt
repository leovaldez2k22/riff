package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

/**
 * Recovery R4.4 (M30): the sliding selection behind a `RiffChipGroup`. One `Control`-glass pill glides from the old
 * chip's bounds to the new one's with `settle`, carrying the selected chip's white face at 92 % (the brief's selected
 * chip). Reduced motion puts it there at once; with no bounds yet nothing is drawn.
 *
 * The chips themselves draw only their labels over it for the selected one (their own face is skipped), so the group
 * reads as one liquid control while an unselected chip is still a `Chip` capsule of its own.
 */
@Composable
internal fun RiffChipLens(target: Rect?, modifier: Modifier = Modifier) {
    if (target == null) return
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current
    val spec = GlassMotion.settle<Float>(motion)
    val x by animateFloatAsState(target.left, spec, label = "chip lens x")
    val y by animateFloatAsState(target.top, spec, label = "chip lens y")
    val width by animateFloatAsState(target.width, spec, label = "chip lens width")
    val height by animateFloatAsState(target.height, spec, label = "chip lens height")
    val capsule = RoundedCornerShape(50)
    Box(
        modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(with(density) { width.toDp() }, with(density) { height.toDp() })
            .riffGlass(RiffGlassRole.Control, capsule),
    )
}

/** One chip's face: a `Chip`-glass capsule; selected, a white face at 92 % over it (above the glass, rule 16). */
@Composable
internal fun ChipFace(selected: Boolean, hovered: Boolean,
    content: @Composable () -> Unit) {
    val capsule = RoundedCornerShape(50)
    Box(Modifier.fillMaxHeight().riffGlass(RiffGlassRole.Chip, capsule)) {
        // The face is a child, so it is drawn above the glass rather than under its surface.
        when {
            selected -> Box(Modifier.matchParentSize().background(Color.White.copy(alpha = RiffOpacity.nearOpaque), capsule))
            hovered -> Box(Modifier.matchParentSize().background(Color.White.copy(alpha = RiffOpacity.hover), capsule))
            // Owner's Home picture (19 November): resting chips are soft filled pills, not outlines.
            else -> Box(Modifier.matchParentSize().background(Color.White.copy(alpha = RiffHome.softFill), capsule))
        }
        Box(Modifier.fillMaxHeight(), contentAlignment = androidx.compose.ui.Alignment.Center) { content() }
    }
}