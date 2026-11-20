package com.musicglass.desktop

import androidx.compose.ui.unit.dp
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Overnight audit, 21 November 2026: the clear-cut bugs the offscreen sweep found. */
class OvernightAuditFixesTest {
    @Test fun countsReadSingularForOne() {
        assertEquals("1 song", counted(1, "song"))
        assertEquals("1 song", counted(1L, "song"))
        assertEquals("0 songs", counted(0, "song"))
        assertEquals("12 plays", counted(12, "play"))
    }

    @Test fun panelHeadersClearTheMiniPlayerCorner() {
        // The corner button spans [screenEdge, screenEdge + closeSize] from the window's right edge; a panel header ends
        // at sidePad + its clearance. With sidePad 48 the ✕ used to overlap the button by 12 dp.
        val buttonInnerEdge = RiffSpace.screenEdge + RiffImmersive.closeSize
        for (pad in listOf(16.dp, 32.dp, 48.dp, RiffImmersive.sidePad)) {
            val headerEnd = pad + RiffImmersive.cornerClearance(pad)
            assertTrue(headerEnd >= buttonInnerEdge + RiffDesktop.microInset, "pad $pad: header ends $headerEnd, button from $buttonInnerEdge")
        }
        assertEquals(0.dp, RiffImmersive.cornerClearance(200.dp))
    }

    @Test fun theStackedPlayerFitsTheSmallestWindow() {
        // At the window's 800 x 600 minimum the stacked player's bottom row (Lyrics, output, Queue) fell off the window.
        val (square, gap) = stackedSquare(600.dp, 704.dp)
        assertTrue(RiffImmersive.sidePad + square + gap + RiffImmersive.stackControlsMin + gap <= 600.dp, "square $square, gap $gap")
        assertTrue(square >= RiffImmersive.stackArtworkMin)
        // A tall stacked window keeps the full square and the roomy gaps.
        assertEquals(RiffImmersive.stackArtwork to RiffImmersive.sidePad, stackedSquare(1000.dp, 704.dp))
    }
}
