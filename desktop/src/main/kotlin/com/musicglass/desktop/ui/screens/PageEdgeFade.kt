package com.musicglass.desktop

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithCache

/**
 * Owner, 19 November: a colour page (playlist, album, artist) melts into the window's wash where it meets the sidebar,
 * instead of starting at a hard edge. Its left [RiffCollection.sidebarFade] fades in from clear, on a smooth curve.
 */
internal fun Modifier.sidebarEdgeFade(): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val width = RiffCollection.sidebarFade.toPx().coerceAtMost(size.width)
            val stops = Array(RiffCollection.sidebarFadeStops) { index ->
                val x = index / (RiffCollection.sidebarFadeStops - 1f)
                val shown = x * x * (3f - 2f * x)
                x to Color.Black.copy(alpha = shown)
            }
            val mask = Brush.horizontalGradient(*stops, startX = 0f, endX = width)
            onDrawWithContent {
                drawContent()
                drawRect(mask, size = androidx.compose.ui.geometry.Size(width, size.height), blendMode = BlendMode.DstIn)
            }
        }
