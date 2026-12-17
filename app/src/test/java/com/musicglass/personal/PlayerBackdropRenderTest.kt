package com.musicglass.personal

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * Glitch #2: the static scrim brushes were sized to the whole panel by Compose's ShaderBrush, not to the sub-rect
 * passed to drawRect, which left a razor-sharp horizontal seam on white/off-white covers. These tests render the real
 * scrims into pixels and check the resulting gradient row by row.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerBackdropRenderTest {
    private val panelWidth = 32
    private val panelHeight = 1000

    private fun backdropImages(deckScrim: Float, panelScrim: Float = 0f): PlayerBackdropImages {
        val stub = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).asImageBitmap()
        return PlayerBackdropImages(stub, stub, deckScrim, panelScrim)
    }

    private fun render(images: PlayerBackdropImages): Bitmap {
        val backing = Bitmap.createBitmap(panelWidth, panelHeight, Bitmap.Config.ARGB_8888)
        val image: ImageBitmap = backing.asImageBitmap()
        CanvasDrawScope().draw(
            Density(1f),
            LayoutDirection.Ltr,
            Canvas(image),
            Size(panelWidth.toFloat(), panelHeight.toFloat()),
        ) {
            drawRect(Color.White)
            drawBackdropScrims(outgoing = null, incoming = images, progress = 1f, queue = 0f, alpha = 1f)
        }
        return backing
    }

    private fun redRows(bitmap: Bitmap): IntArray =
        IntArray(panelHeight) { y -> (bitmap.getPixel(panelWidth / 2, y) shr 16) and 0xFF }

    @Test fun whiteCoverHasNoSharpSeamAndDarkensSmoothlyAcrossTheScrimStops() {
        // Real scrim for a pure white cover (deckScrim is about 0.44).
        val whiteDeck = IntArray(BACKDROP_GRID * BACKDROP_GRID) { 0xFFFFFFFF.toInt() }
        val (deckScrim, panelScrim) = backdropScrims(whiteDeck)
        assertTrue("white cover needs a deck scrim, was $deckScrim", deckScrim > .35f)

        val bitmap = render(backdropImages(deckScrim, panelScrim))
        try {
            val rows = redRows(bitmap)

            // Above BACKDROP_SCRIM_TOP (.26): untouched white.
            for (y in 0 until 250) {
                assertTrue("row $y should stay white, was ${rows[y]}", rows[y] >= 250)
            }

            // Across the whole transition (.25..0.60) there is no abrupt single-row drop.
            var maxDrop = 0
            var maxStep = 0
            for (y in 251..600) {
                val step = rows[y - 1] - rows[y]
                maxDrop = maxOf(maxDrop, step)
                maxStep = maxOf(maxStep, abs(step))
                assertTrue("row $y rises: ${rows[y - 1]} -> ${rows[y]}", step >= -1)
            }
            assertTrue("max single-row drop across transition was $maxDrop", maxDrop <= 6)
            assertTrue("max single-row step across transition was $maxStep", maxStep <= 6)

            // Especially smooth across BACKDROP_SCRIM_BOTTOM (.54), where the old solid rect started.
            for (y in 535..545) {
                assertTrue("abrupt step at row $y: ${rows[y - 1]} -> ${rows[y]}", abs(rows[y - 1] - rows[y]) <= 3)
            }
            assertTrue("rows 539 and 540 should be nearly identical: ${rows[539]} -> ${rows[540]}",
                abs(rows[539] - rows[540]) <= 2)

            // At y = 540 (.54) the deck gradient is fully black at alpha deckScrim; the seam scrim is suppressed under
            // that deck scrim, so the lower deck is one scrim, not two.
            val expectedDeck = 255f * (1f - deckScrim)
            assertEquals("row 540 single deck scrim", expectedDeck, rows[540].toFloat(), 8f)
            assertEquals("row 560 single deck scrim", expectedDeck, rows[560].toFloat(), 8f)
            assertEquals("row 700 lower deck single scrim", expectedDeck, rows[700].toFloat(), 8f)
            assertTrue("row 540 stays dark enough for white text, was ${rows[540]}", rows[540] <= 155)
            assertTrue("row 700 stays lighter than the old double-scrimmed charcoal, was ${rows[700]}", rows[700] >= 120)
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun nonWhiteCoverSeamRampRunsFromHalfToSixtyFourPercentAndThenStaysFlat() {
        val bitmap = render(backdropImages(deckScrim = 0f))
        try {
            val rows = redRows(bitmap)

            for (y in 0 until 500) {
                assertTrue("row $y above the seam should stay white, was ${rows[y]}", rows[y] >= 250)
            }
            assertTrue("row 500 at the seam is still white-ish, was ${rows[500]}", rows[500] >= 252)

            // Ramp from 50% of the panel (y = 500) to 64% (y = 640): at y = 570 it is halfway to .36 black.
            val expected570 = 255f * (1f - .36f * (70f / 140f))
            assertEquals("row 570 halfway through the seam ramp", expected570, rows[570].toFloat(), 8f)

            // By 64% (y = 640) the seam is at 36% black (r ~ 163) and stays flat below, not ramping further down.
            val expectedBottom = 255f * (1f - .36f)
            assertEquals("row 640 end of the seam ramp", expectedBottom, rows[640].toFloat(), 8f)
            assertEquals("row 650 flat after the seam ramp", expectedBottom, rows[650].toFloat(), 8f)
            assertEquals("row 800 stays flat", rows[650].toFloat(), rows[800].toFloat(), 2f)

            var maxStep = 0
            for (y in 501..640) maxStep = maxOf(maxStep, abs(rows[y - 1] - rows[y]))
            assertTrue("seam ramp step was $maxStep", maxStep <= 3)
        } finally {
            bitmap.recycle()
        }
    }
}
