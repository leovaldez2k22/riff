package com.musicglass.personal.watch

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where things of Watch go: its floating menus, its sheets under a finger, and the picture in the bar. */
class WatchMovesTest {
    private val window = IntSize(1080, 2340); private val panel = IntSize(870, 900)
    private fun at(x: Int, y: Int) = watchMenuPosition(IntRect(IntOffset(x, y), IntSize(144, 144)), window, panel, 36, 90, 130)

    @Test fun aMenuUnfoldsDownFromItsDotsAndUpNearTheLowerEdge() {
        assertEquals("Its right edge is the dots' own", IntOffset(900 + 144 - 870, 600), at(900, 600))
        assertEquals("No room below: its lower edge is the dots'", IntOffset(174, 1900 + 144 - 900), at(900, 1900))
        assertEquals("Never past the left edge", 36, at(0, 600).x)
        assertEquals("Never under the clock", 126, at(900, 20).y)
    }
    @Test fun aSheetLeavesWhenItIsFlickedOrPulledFarEnough() {
        assertTrue(sheetLeaves(.05f, 1_500f)); assertTrue(sheetLeaves(.4f, 0f)); assertFalse(sheetLeaves(.1f, 0f))
        assertFalse("Thrown back up it stays, however low it was", sheetLeaves(.6f, -1_500f))
    }
    @Test fun thePictureStandsInTheMiddleOfTheBarAtItsStart() {
        val bar = Rect(48f, 2000f, 1032f, 2180f)
        val left = barPicture(bar, 240f, 30f, rightToLeft = false); assertEquals(78f, left.left, .01f); assertEquals(bar.center.y, left.center.y, .01f); assertEquals(135f, left.height, .01f)
        assertEquals("From the right where one reads that way", 1032f - 30f, barPicture(bar, 240f, 30f, rightToLeft = true).right, .01f)
    }
}
