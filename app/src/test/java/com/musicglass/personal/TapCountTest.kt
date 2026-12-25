package com.musicglass.personal

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapCountTest {
    private val at = Offset(100f, 100f)

    @Test fun twoTapsSoonAndNearGoTogether() {
        val taps = TapCount(300); assertFalse(taps.goesOn(at, 1_000, 50f)); assertEquals(1, taps.tap(at, 1_000, false))
        assertTrue(taps.goesOn(at + Offset(20f, 0f), 1_200, 50f)); assertEquals(2, taps.tap(at, 1_200, true))
        assertFalse("A third one begins anew", taps.goesOn(at, 1_300, 50f))
    }

    @Test fun lateOrFarOnesDoNot() {
        val taps = TapCount(300); taps.tap(at, 1_000, false)
        assertFalse(taps.goesOn(at, 1_301, 50f)); assertFalse(taps.goesOn(at + Offset(60f, 0f), 1_100, 50f)); taps.forget(); assertFalse(taps.goesOn(at, 1_100, 50f))
    }

    @Test fun threeCanBeCountedToo() { val taps = TapCount(300, most = 3); taps.tap(at, 0, false); taps.tap(at, 100, true); assertTrue(taps.goesOn(at, 200, 50f)); assertEquals(3, taps.tap(at, 200, true)) }
}
