package com.musicglass.desktop

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged

/**
 * The full player's title scrolls when it is longer than its row, and nowhere else. A title that moves fades at both ends
 * instead of being cut through a letter. The fade on the left lies in a strip before the row's own edge, so at rest the
 * first letter stands where the artist's name does, at full strength.
 */
internal fun Modifier.playerTitleMarquee(enabled: Boolean): Modifier = if (!enabled) this else composed {
    var textWidth by remember { mutableIntStateOf(0) }
    layout { measurable, constraints ->
        val fade = RiffMarquee.fade.roundToPx()
        val row = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + fade))
        layout((row.width - fade).coerceIn(constraints.minWidth, constraints.maxWidth), row.height) { row.place(-fade, 0) }
    }
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (textWidth <= size.width) return@drawWithContent
            val fade = RiffMarquee.fade.toPx()
            drawRect(Brush.horizontalGradient(0f to Color.Transparent, fade / size.width to Color.Black,
                1f - fade / size.width to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
        }
        .basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = RiffMarquee.firstDelayMs, repeatDelayMillis = RiffMarquee.restMs)
        .onSizeChanged { textWidth = it.width }
        .padding(start = RiffMarquee.fade)
}
