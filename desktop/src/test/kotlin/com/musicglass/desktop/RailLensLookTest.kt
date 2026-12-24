package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sidebar's lens no longer clips itself (the clip froze the first click on Library); it must look as it did. */
class RailLensLookTest {
    /** As it was drawn until 24 December 2026. */
    private fun Modifier.clippedLens(): Modifier {
        val shape = RoundedCornerShape(RiffRedesignShell.railTabCorner)
        return clip(shape).background(Color.White.copy(alpha = RiffRedesignShell.railTabActiveFillAlpha), shape).drawBehind {
            val stroke = RiffDesktop.hairline.toPx()
            drawLine(Color.White.copy(alpha = RiffRedesignShell.railTabActiveTopHighlightAlpha), Offset(0f, stroke / 2f), Offset(size.width, stroke / 2f), stroke)
        }
    }

    private fun levels(density: Float, stretch: Float, lens: Modifier.() -> Modifier): Array<IntArray> {
        val scene = ImageComposeScene((90 * density).roundToInt(), (100 * density).roundToInt(), Density(density)) {
            Box(Modifier.fillMaxSize().background(RiffRedesignColors.railGlass).padding(8.dp)) {
                Box(Modifier.size(66.dp, 68.dp).graphicsLayer { scaleY = 1f + stretch; scaleX = 1f - stretch / 4f }.lens())
            }
        }
        return try {
            val map = scene.render().toComposeImageBitmap().toPixelMap()
            Array(map.height) { y -> IntArray(map.width) { x -> (map[x, y].green * 255).roundToInt() } }
        } finally { scene.close() }
    }

    @Test fun theLensLooksAsItDidWithTheClip() {
        for (density in listOf(1f, 1.25f, 1.5f, 2f)) for (stretch in listOf(0f, 0.12f)) {
            val before = levels(density, stretch) { clippedLens() }
            val now = levels(density, stretch) { railLensFill() }
            val differences = before.indices.flatMap { y -> before[y].indices.map { x -> abs(before[y][x] - now[y][x]) } }
            // The clip softened the edge a second time: at most a quarter of the brightest white (0.29 of 255 less the glass), about 17.
            assertTrue("at $density stretched $stretch a pixel differs by ${differences.max()} of 255", differences.max() <= 17)
            assertTrue("only the soft edge may differ", differences.count { it > 2 } < 4 * 68 * density)
            assertTrue("the lens is there", now.maxOf { it.max() } > now[0][0] + 30)
        }
    }
}
