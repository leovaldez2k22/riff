package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics

/** Enough stops that the ramp does not band across a near-flat colour. */
internal const val EDGE_FADE_STOPS = 12

/**
 * Feature 11: twelve stops on an ease-out curve, from [peak] black at the edge to nothing. smoothstep keeps the
 * far end flat, so the fade has no visible line where it stops.
 */
internal fun edgeFadeStops(peak: Float): Array<Pair<Float, Color>> = Array(EDGE_FADE_STOPS) { i ->
    val x = i / (EDGE_FADE_STOPS - 1f)
    val left = 1f - x
    x to Color.Black.copy(alpha = peak * left * left * (3f - 2f * left))
}

/**
 * Feature 11: the page fades to slightly dark under the status bar. Behind the floating bar at the bottom it did too, until the
 * owner had that taken away (25 December 2026).
 * Drawing only: it takes no touches and says nothing to a screen reader.
 */
@Composable
internal fun EdgeFades(highContrast: Boolean, atTop: Boolean = true) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + RiffEdgeFade.topExtra
    val topBrush = remember(highContrast) { Brush.verticalGradient(*edgeFadeStops(if (highContrast) RiffEdgeFade.highContrastPeak else RiffEdgeFade.topPeak)) }
    Box(Modifier.fillMaxSize().clearAndSetSemantics { }.testTag("edge_fades")) {
        if (atTop) Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(top).background(topBrush))
    }
}
