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

    @Test fun maximized32DpTitleStripKeepsCaptionAndWindowButtonsHittableAtTopEdge() {
        val caption = Rectangle(0, 0, 1782, 32)
        val maximize = Rectangle(1828, 0, 46, 32)
        val controls = Rectangle(1782, 0, 139, 32)
        assertEquals(32.dp, RiffDesktop.captionRowHeight)
        assertEquals(32.dp, RiffDesktop.titleBarHeight)
        assertEquals(2, chromeHitTest(500, 0, 1920, 1080, 6, true, caption, maximize, controls))
        assertEquals(9, chromeHitTest(1850, 0, 1920, 1080, 6, true, caption, maximize, controls))
        assertEquals(0, chromeHitTest(1919, 0, 1920, 1080, 6, true, caption, maximize, controls))
    }
}
