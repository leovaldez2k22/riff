package com.musicglass.personal.watch

import androidx.compose.ui.geometry.Offset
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
        val card = Size(528f, 297f); val right = cornerPlace(MiniCorner.BottomEnd, 1080f, 2400f, card, 22f, 150f, 200f, rightToLeft = false); assertEquals(1058f, right.right, .01f); assertEquals(2200f, right.bottom, .01f); assertEquals(528f, right.width, .01f)
        assertEquals("On the other side where one reads that way", 22f, cornerPlace(MiniCorner.BottomEnd, 1080f, 2400f, card, 22f, 150f, 200f, rightToLeft = true).left, .01f)
    }
    @Test fun aShrunkVideoComesToTheNearestCorner() {
        val card = Size(528f, 297f); fun at(corner: MiniCorner) = cornerPlace(corner, 1080f, 2400f, card, 22f, 150f, 200f, false)
        assertEquals(22f, at(MiniCorner.TopStart).left, 0f); assertEquals(150f, at(MiniCorner.TopStart).top, 0f)
        MiniCorner.entries.forEach { assertEquals("Let go where it stands it stays", it, nearestCorner(at(it), Offset.Zero, ::at)) }
        val middle = at(MiniCorner.BottomEnd).translate(Offset(-60f, -500f)); assertEquals(MiniCorner.BottomEnd, nearestCorner(middle, Offset.Zero, ::at))
        assertEquals("Thrown, it goes where it flies", MiniCorner.TopEnd, nearestCorner(middle, Offset(0f, -4_000f), ::at)); assertEquals(MiniCorner.BottomStart, nearestCorner(middle, Offset(-3_000f, 0f), ::at))
    }
}
