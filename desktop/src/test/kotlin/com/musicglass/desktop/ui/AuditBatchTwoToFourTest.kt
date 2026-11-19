package com.musicglass.desktop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.junit.Test
import java.awt.Rectangle
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The owner's desktop UI audit (19 November), batches 2–4: dock clearance, anchors, slider geometry and the visible grid.
 * Pure geometry, checked without a window.
 */
class AuditBatchTwoToFourTest {
    private val eps = 0.001f

    @Test fun s3TheNoticeClearsTheVisibleBarAndTheMiniPlayerHasNone() {
        assertEquals(RiffPlayerBar.height, noticeClearance(null, main = true), "72 dp bar, not the old 88 dp")
        assertEquals(RiffPlayerBar.height + RiffPlayerBar.replayLift, noticeClearance(1_000L, main = true))
        assertEquals(0.dp, noticeClearance(1_000L, main = false), "the mini-player has no dock")
        assertTrue(RiffPlayerBar.clearance > RiffPlayerBar.height, "list ends scroll clear of the bar (A6/S2)")
    }

    @Test fun a5TheDragLyricStaysInsideTheBar() {
        assertEquals(400f, lyricBubbleLeft(500f, 200f, 1200f), "centred on the pointer")
        assertEquals(0f, lyricBubbleLeft(20f, 200f, 1200f), "the left edge")
        assertEquals(1000f, lyricBubbleLeft(1190f, 200f, 1200f), "the right edge")
        assertEquals(0f, lyricBubbleLeft(50f, 300f, 200f), "wider than the bar starts at its left")
    }

    @Test fun s16AndA1ThumbFillAndPointerShareOneTravel() {
        val track = 240f; val thumb = 40f
        assertEquals(0f, liquidFractionAt(20f, track, thumb), eps, "the thumb's centre at the start is 0")
        assertEquals(1f, liquidFractionAt(220f, track, thumb), eps, "and at the end is 1")
        assertEquals(.5f, liquidFractionAt(120f, track, thumb), eps)
        assertEquals(0f, liquidFractionAt(5f, track, thumb), eps, "a click in the outer half-thumb picks the end")
        assertEquals(1f, liquidFractionAt(239f, track, thumb), eps)
        assertEquals(.5f, liquidFractionAt(10f, 30f, thumb), eps, "a track no longer than the thumb reads its middle")
        for (fraction in listOf(0f, .25f, .5f, 1f)) {
            val centre = thumb / 2 + fraction * (track - thumb)
            assertEquals(centre / track, liquidFillShare(fraction, track, thumb), eps, "fill ends under the thumb at $fraction")
            assertEquals(fraction, liquidFractionAt(centre, track, thumb), eps, "the pointer at the thumb reads $fraction")
        }
    }

    @Test fun a3TheSplitPlayerKeepsAUsableControlsColumn() {
        val cover = assertNotNull(playerCoverWidth(1000f, 800f), "1000 x 800 still splits")
        assertTrue(1000f - cover >= RiffImmersive.minPlayerWidth.value, "the controls get at least 456 dp, not 160 dp")
        assertEquals(800f, playerCoverWidth(1440f, 800f)!!, eps, "a wide window's cover is as tall as the player")
        assertNull(playerCoverWidth(840f, 600f), "too little room for a 400 dp cover stacks")
        assertTrue(playerStacks(900f, 900f))
    }

    @Test fun s9TheSearchFieldIsMeasuredFirstAndCentred() {
        assertEquals(RiffTopBar.searchMax, titleSearchWidth(2000.dp), "capped at 600 dp; the drag areas split the rest")
        assertEquals(RiffTopBar.searchMin, titleSearchWidth(300.dp), "never below 240 dp while there is room")
        assertEquals(200.dp, titleSearchWidth(200.dp), "never wider than its region")
        val mid = titleSearchWidth(700.dp)
        assertTrue(mid > RiffTopBar.searchMin && mid < RiffTopBar.searchMax)
    }

    @Test fun t1T2TheCaptionGlyphsShareOneCentreAndTheArrowsOneShape() {
        fun ys(icon: androidx.compose.ui.graphics.vector.ImageVector): List<Float> {
            val path = (icon.root.first() as androidx.compose.ui.graphics.vector.VectorPath).pathData
            return path.flatMap { node ->
                when (node) {
                    is androidx.compose.ui.graphics.vector.PathNode.MoveTo -> listOf(node.y)
                    is androidx.compose.ui.graphics.vector.PathNode.HorizontalTo -> emptyList()
                    else -> emptyList()
                }
            }
        }
        assertEquals(11f, ys(RiffIcons.Minimize).first(), eps, "the dash starts at y = 11, centred on 12")
        fun commands(icon: androidx.compose.ui.graphics.vector.ImageVector) =
            (icon.root.first() as androidx.compose.ui.graphics.vector.VectorPath).pathData.map { it::class }
        assertEquals(commands(RiffIcons.Back), commands(RiffIcons.Forward), "Forward is Back mirrored, node for node")
        assertEquals(RiffIcons.LogoMark.viewportWidth, RiffIcons.LogoMark.viewportHeight, "the cropped logo is square")
        assertEquals(54f, RiffIcons.LogoMark.viewportWidth, eps, "cropped to the ribbon's 54 units, not 108")
    }

    @Test fun a7TheHoverActionsHaveTwoTargetsAndTheirGap() {
        assertEquals(RiffDesktop.iconTarget * 2 + RiffDesktop.microInset, RiffLibrary.actionColumn)
    }

    @Test fun s4TheSidebarWidthFollowsTheSameFractionAsItsLabels() {
        assertEquals(240.dp, sidebarWidthAt(240.dp, 0f))
        assertEquals(RiffSidebar.narrowWidth, sidebarWidthAt(240.dp, 1f))
        val half = sidebarWidthAt(240.dp, .5f)
        assertEquals((240f + RiffSidebar.narrowWidth.value) / 2, half.value, eps, "half way is half as wide")
    }

    @Test fun a12OnlyTheDrawnThumbTakesAPress() {
        val (start, length) = scrollThumbSpan(500f, 1500, 0, 24f)
        assertEquals(0f, start, eps); assertEquals(125f, length, eps)
        assertTrue(scrollThumbHit(60f, 500f, 1500, 0, 24f), "on the thumb")
        assertFalse(scrollThumbHit(400f, 500f, 1500, 0, 24f), "the rest of the edge strip goes to its control")
        val (end, _) = scrollThumbSpan(500f, 1500, 1500, 24f)
        assertEquals(375f, end, eps, "scrolled to the end, the thumb ends at the track's end")
    }

    @Test fun f17TheDragPreviewStaysInTheWindow() {
        val shell = IntSize(1200, 800); val preview = IntSize(280, 48)
        assertEquals(IntOffset(112, 112), dragPreviewOrigin(Offset(100f, 100f), preview, shell, 12), "below and right")
        assertEquals(IntOffset(1100 - 12 - 280, 112), dragPreviewOrigin(Offset(1100f, 100f), preview, shell, 12),
            "near the right edge it flips to the pointer's left")
        assertEquals(IntOffset(112, 790 - 12 - 48), dragPreviewOrigin(Offset(100f, 790f), preview, shell, 12),
            "near the bottom it flips above")
        val tiny = dragPreviewOrigin(Offset(5f, 5f), IntSize(280, 48), IntSize(200, 40), 12)
        assertEquals(IntOffset(0, 0), tiny, "a shell smaller than the preview pins it to the corner")
    }

    @Test fun f4TheMiniPlayersPlaceAndSizesAreSavedAndRestored() {
        val dir = Files.createTempDirectory("riff-window").toFile()
        try {
            val manager = DesktopWindowStateManager(java.io.File(dir, "window.json")) { listOf(Rectangle(0, 0, 1920, 1040)) }
            assertEquals(360f to 160f, miniSizeFor(WindowGeometryRecord(), WindowMode.MiniCompact), "first use")
            assertEquals(360f to 460f, miniSizeFor(WindowGeometryRecord(), WindowMode.MiniExpanded))
            assertNull(miniSizeFor(WindowGeometryRecord(), WindowMode.Main))
            val record = WindowGeometryRecord()
                .withMini(WindowMode.MiniCompact, 1500f, 820f, 420f, 180f)
                .withMini(WindowMode.MiniExpanded, null, null, 400f, 560f)
            manager.saveState(record)
            val back = manager.loadState()
            assertEquals(1500f, back.miniX); assertEquals(820f, back.miniY)
            assertEquals(420f to 180f, miniSizeFor(back, WindowMode.MiniCompact), "the resized compact size returns")
            assertEquals(400f to 560f, miniSizeFor(back, WindowMode.MiniExpanded), "and the expanded one, separately")
            assertEquals(360f to 160f, miniSizeFor(back.copy(miniCompactWidth = 100f, miniCompactHeight = 50f), WindowMode.MiniCompact),
                "never below the mode's smallest")
            val place = manager.clampToScreenWorkArea(1900, 1030, 420, 180)
            assertTrue(place.x + place.width <= 1920 && place.y + place.height <= 1040, "restored on screen: $place")
        } finally { dir.deleteRecursively() }
    }

    @Test fun f9TheExpandedMiniPlayerGivesTheLyricsAReadableViewport() {
        val art = miniExpandedArtworkHeight(460.dp)
        assertEquals(460.dp - RiffMini.expandedControls - RiffMini.lyricsMin, art, "the lyrics get their 200 dp first")
        assertEquals(1000.dp * RiffMini.expandedArtworkShare, miniExpandedArtworkHeight(1000.dp), "a tall window keeps the old share")
        assertEquals(0.dp, miniExpandedArtworkHeight(250.dp), "no artwork rather than squeezed lyrics")
        val tools = miniLyricsTools(loaded = true, translatable = true, translating = false, {}, {}, {})
        assertEquals(listOf("timing", "translation", "refresh"), tools.map { it.id }, "the tools are one menu")
        assertEquals(listOf("refresh"), miniLyricsTools(false, true, false, {}, {}, {}).map { it.id })
    }
}
