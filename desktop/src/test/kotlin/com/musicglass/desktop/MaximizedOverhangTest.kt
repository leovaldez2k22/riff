package com.musicglass.desktop

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.awt.Rectangle
import org.junit.Test
import kotlin.test.assertEquals

/** Owner's pass, 27 November 2026: maximized at 125 %, the window reached 7 units past the work area on every side. */
class MaximizedOverhangTest {
    @Test fun theHiddenBorderIsPaddedAwayOnEachSide() {
        val padding = overhangPadding(Rectangle(-7, -7, 1550, 830), Rectangle(0, 0, 1536, 816))
        assertEquals(7.dp, padding.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(7.dp, padding.calculateTopPadding())
        assertEquals(7.dp, padding.calculateRightPadding(LayoutDirection.Ltr))
        assertEquals(7.dp, padding.calculateBottomPadding())
    }

    @Test fun aWindowInsideTheWorkAreaIsNotPadded() {
        val padding = overhangPadding(Rectangle(100, 50, 900, 600), Rectangle(0, 0, 1536, 816))
        assertEquals(0.dp, padding.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(0.dp, padding.calculateBottomPadding())
    }
}
