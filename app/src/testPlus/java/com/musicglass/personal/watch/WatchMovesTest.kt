package com.musicglass.personal.watch

import androidx.compose.ui.geometry.Size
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
    @Test fun theShrunkVideoFloatsAtTheSideOfTheThumb() {
        val card = Size(528f, 297f); val right = cardPlace(1080f, 2400f, card, 22f, 200f, rightToLeft = false); assertEquals(1058f, right.right, .01f); assertEquals(2200f, right.bottom, .01f); assertEquals(528f, right.width, .01f)
        assertEquals("On the other side where one reads that way", 22f, cardPlace(1080f, 2400f, card, 22f, 200f, rightToLeft = true).left, .01f)
    }
}
