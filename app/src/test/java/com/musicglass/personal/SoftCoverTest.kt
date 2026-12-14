package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Owner, 12 December 2026: the album panel's cover ground showed its pixels as blocks; it is softened before stretching. */
class SoftCoverTest {
    private val side = SOFT_COVER_PX
    private fun grey(c: Int) = (c shr 16) and 0xFF

    @Test fun blocksOfAStretchedSmallCoverLeaveNoHardEdges() {
        // 8 x 8 blocks of black and white: what a 8-pixel cover enlarged to 64 looks like before softening.
        val blocks = IntArray(side * side) { i -> val x = i % side; val y = i / side; if ((x / 8 + y / 8) % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val soft = softenPixels(blocks, side, side, SOFT_COVER_RADIUS, SOFT_COVER_PASSES)
        var steepest = 0
        for (y in 0 until side) for (x in 1 until side) steepest = maxOf(steepest, abs(grey(soft[y * side + x]) - grey(soft[y * side + x - 1])))
        // A block edge was a jump of 255 between neighbours; softened, no step is more than a few levels.
        assertTrue("steepest step $steepest", steepest <= 24)
    }

    @Test fun anEvenColourAndItsOpacityStayAsTheyAre() {
        val even = IntArray(side * side) { 0xFF336699.toInt() }
        assertTrue(softenPixels(even, side, side, SOFT_COVER_RADIUS, SOFT_COVER_PASSES).all { it == 0xFF336699.toInt() })
        assertEquals("the input is not changed", 0xFF336699.toInt(), even[0])
    }
}
