package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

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
