package com.musicglass.personal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pinch zoom of the full-screen video (owner, 12 December 2026). */
class VideoZoomTest {
    // A 16:9 picture fit on a 20:9 landscape phone: 1920 x 1080 inside 2400 x 1080, so full screen is 1.25x.
    private val screen = Size(2400f, 1080f)
    private val picture = Size(1920f, 1080f)
    private fun zoom() = VideoZoom().apply { screen = this@VideoZoomTest.screen; picture = this@VideoZoomTest.picture }

    @Test fun fullScreenIsTheScaleThatCoversTheScreen() {
        assertEquals(1.25f, videoFillScale(screen, picture), 1e-4f)
        // A 4:3 picture needs more; a picture as wide as the screen is already full screen.
        assertEquals(2400f / 1440f, videoFillScale(screen, Size(1440f, 1080f)), 1e-4f)
        assertEquals(1f, videoFillScale(screen, screen), 0f)
        // Unknown sizes never zoom.
        assertEquals(1f, videoFillScale(Size.Zero, picture), 0f)
        assertEquals(1f, videoFillScale(screen, Size.Zero), 0f)
    }

    @Test fun theZoomNeverGoesBelowFitNorPastThreeTimesUnlessFullScreenNeedsMore() {
        val z = zoom()
        z.zoomBy(.5f, Offset.Zero)
        assertEquals(1f, z.scale, 0f)
        repeat(10) { z.zoomBy(2f, Offset.Zero, spreadPx = 200f) }
        assertEquals(VIDEO_ZOOM_MAX, z.scale, 0f)
        // A very tall picture needs 5x to cover the screen, so the limit is 5x there.
        assertEquals(5f, videoMaxScale(videoFillScale(screen, Size(480f, 1080f))), 1e-4f)
    }

    @Test fun reachingFullScreenFromBelowIsSignalledOnceAndAgainOnlyAfterGoingBack() {
        val z = zoom()
        assertFalse(z.zoomBy(1.1f, Offset.Zero))
        assertTrue("1.1 -> 1.32 reaches 1.25", z.zoomBy(1.2f, Offset.Zero))
        assertEquals("and holds there", 1.25f, z.scale, 1e-4f)
        assertFalse("still held: no second signal", z.zoomBy(1.2f, Offset.Zero))
        assertFalse("coming back down is not the moment", z.zoomBy(.6f, Offset.Zero, spreadPx = -100f))
        assertTrue(z.scale < 1.25f)
        assertTrue(z.zoomBy(1.5f, Offset.Zero))
        // A picture that already covers the screen has no such moment.
        val wide = VideoZoom().apply { this.screen = screen; this.picture = screen }
        assertFalse(wide.zoomBy(2f, Offset.Zero))
    }

    @Test fun aPinchLetGoNearFullScreenSettlesOnItAndSignalsWhenItCameFromBelow() {
        assertEquals(1.25f, settleVideoScale(1.20f, 1.25f), 0f)
        assertEquals(1.25f, settleVideoScale(1.30f, 1.25f), 0f)
        assertEquals(1.15f, settleVideoScale(1.15f, 1.25f), 0f)
        assertEquals(1f, settleVideoScale(1.01f, 1.25f), 0f)
        val z = zoom()
        z.zoomBy(1.2f, Offset.Zero)
        assertTrue("settling 1.2 up to 1.25 is reaching full screen", z.settle())
        assertTrue(z.atFill)
        val over = zoom(); over.zoomBy(1.3f, Offset.Zero)
        assertFalse("settling down onto full screen from above is not", over.settle())
        assertEquals(1.25f, over.scale, 1e-4f)
    }

    @Test fun fullScreenLocksWhileTheFingersAreDownUntilTheyHaveSpreadFarEnough() {
        val z = zoom()
        // Spreading straight from fit past full screen locks on it, however far that one step went.
        z.zoomBy(1.6f, Offset.Zero, spreadPx = 300f)
        assertEquals(1.25f, z.scale, 1e-4f); assertTrue(z.locked)
        // Spreading on, but less than the 140 it takes in all: still locked, no matter how much the scale would grow.
        repeat(6) { z.zoomBy(1.2f, Offset.Zero, spreadPx = 20f) }
        assertEquals("locked after 120 px", 1.25f, z.scale, 1e-4f)
        // The 140th pixel frees it, and the zoom follows the fingers again from full screen.
        z.zoomBy(1.1f, Offset.Zero, spreadPx = 20f)
        assertFalse(z.locked); assertEquals(1.375f, z.scale, 1e-4f)
        z.zoomBy(1.2f, Offset.Zero, spreadPx = 20f)
        assertEquals(1.65f, z.scale, 1e-4f)
        // Coming back down locks again, and holds against pinching in by less than 90.
        z.zoomBy(.5f, Offset.Zero, spreadPx = -200f)
        assertEquals(1.25f, z.scale, 1e-4f); assertTrue(z.locked)
        z.zoomBy(.8f, Offset.Zero, spreadPx = -80f)
        assertEquals("held against a small pinch in", 1.25f, z.scale, 1e-4f)
        z.zoomBy(.9f, Offset.Zero, spreadPx = -20f)
        assertTrue("let go below full screen: ${z.scale}", z.scale < 1.25f)
        // Left on full screen, the next pinch starts locked as well.
        z.reset(); z.zoomBy(1.2f, Offset.Zero); z.settle()
        assertTrue(z.atFill); assertTrue(z.locked)
        z.zoomBy(1.5f, Offset.Zero, spreadPx = 100f)
        assertEquals("locked at the start of the next pinch", 1.25f, z.scale, 1e-4f)
        // The distances are the player's, in its pixels.
        val dense = zoom().apply { holdPx = 420f }
        dense.zoomBy(1.3f, Offset.Zero); dense.zoomBy(2f, Offset.Zero, spreadPx = 400f)
        assertEquals("400 of 420 px", 1.25f, dense.scale, 1e-4f)
    }

    @Test fun onlyAPictureThatNearlyFillsFillsByItself() {
        assertTrue(fillsWell(1.25f)); assertFalse("It fills already", fillsWell(1f)); assertFalse("A square one", fillsWell(2.2f)); assertFalse("Held upright", fillsWell(3.9f))
    }

    @Test fun thePointUnderTheFingersStaysPutWhileZooming() {
        val (scale, offset) = zoomVideoAbout(1f, Offset.Zero, 2f, Offset(400f, 100f), VIDEO_ZOOM_MAX)
        assertEquals(2f, scale, 0f)
        // The point 400 px right of the centre was content point 400; at 2x it is drawn at offset + 800, so offset is -400.
        assertEquals(Offset(-400f, -100f), offset)
    }

    @Test fun movingIsKeptInsideThePictureAndImpossibleAtFit() {
        val z = zoom()
        z.panBy(Offset(500f, 500f))
        assertEquals(Offset.Zero, z.shownOffset)
        repeat(3) { z.zoomBy(2f, Offset.Zero, spreadPx = 200f) }
        assertEquals(VIDEO_ZOOM_MAX, z.scale, 0f)
        z.panBy(Offset(5_000f, -5_000f))
        // 5760 x 3240 over 2400 x 1080: 1680 px to spare left and right, 1080 up and down.
        assertEquals(Offset(1680f, -1080f), z.shownOffset)
        // Back to fit, nothing is left to move.
        repeat(2) { z.zoomBy(.1f, Offset.Zero, spreadPx = -200f) }
        assertEquals(Offset.Zero, z.shownOffset)
        z.zoomBy(2f, Offset.Zero); z.reset()
        assertEquals(1f, z.scale, 0f); assertEquals(Offset.Zero, z.offset)
    }

    @Test fun theStrongCueIsItsOwnFirmVibration() {
        val steps = hapticRecipe(HapticCue.VideoFullScreen)
        assertTrue(steps.size >= 2)
        assertTrue("strong: every step at full strength", steps.all { it.scale >= 1f })
        // Where the phone has amplitude control: two 51 ms thuds at the vibrator's full amplitude (owner, 12 December).
        assertEquals(VIDEO_FULL_SCREEN_TIMINGS.size, VIDEO_FULL_SCREEN_AMPLITUDES.size)
        val beats = VIDEO_FULL_SCREEN_TIMINGS.indices.filter { VIDEO_FULL_SCREEN_AMPLITUDES[it] > 0 }
        assertEquals(listOf(51L, 51L), beats.map { VIDEO_FULL_SCREEN_TIMINGS[it] })
        assertTrue(beats.all { VIDEO_FULL_SCREEN_AMPLITUDES[it] == 255 })
    }
}
