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
        repeat(10) { z.zoomBy(2f, Offset.Zero) }
        assertEquals(VIDEO_ZOOM_MAX, z.scale, 0f)
        // A very tall picture needs 5x to cover the screen, so the limit is 5x there.
        assertEquals(5f, videoMaxScale(videoFillScale(screen, Size(480f, 1080f))), 1e-4f)
    }

    @Test fun reachingFullScreenFromBelowIsSignalledOnceAndAgainOnlyAfterGoingBack() {
        val z = zoom()
        assertFalse(z.zoomBy(1.1f, Offset.Zero))
        assertTrue("1.1 -> 1.32 passes 1.25", z.zoomBy(1.2f, Offset.Zero))
        assertFalse("already past full screen", z.zoomBy(1.2f, Offset.Zero))
        assertFalse("coming back down is not the moment", z.zoomBy(.6f, Offset.Zero))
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
        z.zoomBy(2f, Offset.Zero)
        z.panBy(Offset(5_000f, -5_000f))
        // 3840 x 2160 over 2400 x 1080: 720 px to spare left and right, 540 up and down.
        assertEquals(Offset(720f, -540f), z.shownOffset)
        // Back to fit, nothing is left to move.
        z.zoomBy(.1f, Offset.Zero)
        assertEquals(Offset.Zero, z.shownOffset)
        z.zoomBy(2f, Offset.Zero); z.reset()
        assertEquals(1f, z.scale, 0f); assertEquals(Offset.Zero, z.offset)
    }

    @Test fun theStrongCueIsItsOwnFirmVibration() {
        val steps = hapticRecipe(HapticCue.VideoFullScreen)
        assertTrue(steps.size >= 2)
        assertTrue("strong: every step at full strength", steps.all { it.scale >= 1f })
    }
}
