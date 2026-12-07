@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.assertEquals

/** Owner, 20 November 2026: no band over album, playlist and artist pages; their colour starts at the window's top. */
class PageUnderTopBarTest {
    private fun place(fullBleed: Boolean): Pair<Float, Dp> {
        var top = -1f; var inset = Dp(-1f)
        val scene = ImageComposeScene(800, 600, Density(1f), Dispatchers.Unconfined) {
            StagePageFrame(fullBleed, 200.dp, Dp.Unspecified) {
                inset = LocalPageTopInset.current
                Box(Modifier.fillMaxSize().onGloballyPositioned { top = it.positionInRoot().y })
            }
        }
        try { scene.render(0L).close() } finally { scene.close() }
        return top to inset
    }

    @Test fun aFullBleedPageStartsAtTheWindowTopAndKeepsItsWordsClearOfTheStrip() {
        val (top, inset) = place(fullBleed = true)
        assertEquals(0f, top, "the page's colour and cover start at the window's top")
        assertEquals(RiffDesktop.captionRowHeight, inset, "its words and lists know the 32 dp strip height")
    }

    @Test fun regularPagesAlsoStartAtTheWindowTopUnderTheTransparentStrip() {
        val (top, inset) = place(fullBleed = false)
        assertEquals(0f, top, "G2: pages start at y = 0 and place their own title at y = 34")
        assertEquals(0.dp, inset)
    }

    @Test fun framedPageUsesSection6MarginsAndBottomClearanceAt1920AndNarrow() {
        var left = -1f
        var width = -1f
        var bottomClearance = Dp(-1f)
        val wide = ImageComposeScene(1920, 1080, Density(1f), Dispatchers.Unconfined) {
            StagePageFrame(false, RiffRedesignShell.contentLeft, Dp.Unspecified) {
                bottomClearance = LocalPageBottomClearance.current
                Box(Modifier.fillMaxSize().onGloballyPositioned {
                    left = it.positionInRoot().x
                    width = it.size.width.toFloat()
                })
            }
        }
        try { wide.render(0L).close() } finally { wide.close() }
        assertEquals(140f, left, "content starts at x = 140")
        assertEquals(1740f, width, "content spans 1920 - 140 - 40 = 1740")
        assertEquals(RiffRedesignShell.pageBottomClearance, bottomClearance)

        val narrow = ImageComposeScene(800, 600, Density(1f), Dispatchers.Unconfined) {
            StagePageFrame(false, RiffRedesignShell.narrowContentLeft, Dp.Unspecified) {
                Box(Modifier.fillMaxSize().onGloballyPositioned {
                    left = it.positionInRoot().x
                    width = it.size.width.toFloat()
                })
            }
        }
        try { narrow.render(0L).close() } finally { narrow.close() }
        assertEquals(124f, left, "narrow content starts at x = 124")
        assertEquals(636f, width, "narrow content spans 800 - 124 - 40 = 636")
    }
}
