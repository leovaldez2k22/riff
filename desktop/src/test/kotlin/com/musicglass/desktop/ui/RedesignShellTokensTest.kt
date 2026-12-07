package com.musicglass.desktop

import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** T1.2: verifies `mockSp`, `mockEm`, redesign palette tokens, and `RiffRedesignShell` against `shell.css`. */
class RedesignShellTokensTest {
    @Test fun mockSpCompensatesForDesktopTextScale() {
        val drawn = mockSp(44f).value * RiffDesktop.textScale
        assertTrue(abs(drawn - 44f) < 0.001f, "Expected 44 px drawn, got $drawn")
        val drawnInt = mockSp(15).value * RiffDesktop.textScale
        assertTrue(abs(drawnInt - 15f) < 0.001f, "Expected 15 px drawn, got $drawnInt")
    }

    @Test fun mockEmConvertsCssPixelTrackingToEm() {
        val em = mockEm(-1.2f, 44f).value
        assertTrue(abs(em * 44f - (-1.2f)) < 0.001f)
    }

    @Test fun shellTokensMatchShellCssAndSpec() {
        assertEquals(140f, RiffRedesignShell.contentLeft.value)
        assertEquals(40f, RiffRedesignShell.edge.value)
        assertEquals(124f, RiffRedesignShell.narrowContentLeft.value)
        assertEquals(32f, RiffRedesignShell.titleBarHeight.value)
        assertEquals(24f, RiffRedesignShell.railLeft.value)
        assertEquals(76f, RiffRedesignShell.railWidth.value)
        assertEquals(38f, RiffRedesignShell.railCorner.value)
        assertEquals(4f, RiffRedesignShell.railPadding.value)
        assertEquals(42f, RiffRedesignShell.railLift.value)
        assertEquals(68f, RiffRedesignShell.railTabHeight.value)
        assertEquals(34f, RiffRedesignShell.railTabCorner.value)
        assertEquals(76f, RiffRedesignShell.searchButtonSize.value)
        assertEquals(118f, RiffRedesignShell.searchButtonOffsetFromCenter.value)
        assertEquals(34f, RiffRedesignShell.topRowMarginTop.value)
        assertEquals(64f, RiffRedesignShell.topRowHeight.value)
        assertEquals(48f, RiffRedesignShell.avatarSize.value)
        assertEquals(38f, RiffRedesignShell.backLeft.value)
        assertEquals(34f, RiffRedesignShell.backTop.value)
        assertEquals(48f, RiffRedesignShell.backSize.value)
        assertEquals(96f, RiffRedesignShell.fadeTopHeight.value)
        assertEquals(150f, RiffRedesignShell.fadeBottomHeight.value)
    }

    @Test fun redesignColorsMatchRulesAndMockups() {
        assertEquals(0xFF5DCAA5.toInt(), RiffRedesignColors.mint.toArgb())
        assertEquals(0xFFF0997B.toInt(), RiffRedesignColors.coral.toArgb())
        assertEquals(0xFF8FF0B4.toInt(), RiffRedesignColors.warmGreen.toArgb())
        assertEquals(0xFF0F2A2A.toInt(), RiffRedesignColors.offlineTeal.toArgb())
        assertEquals(0xFF0C0C0F.toInt(), RiffRedesignColors.podcastGround.toArgb())
        assertEquals(0xFF1F5A63.toInt(), RiffRedesignColors.chillMoodGround.toArgb())
        assertEquals(0xFF6B4F1C.toInt(), RiffRedesignColors.hipHopGenreGround.toArgb())
    }
}
