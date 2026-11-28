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

    @Test fun aFullBleedPageStartsAtTheWindowTopAndKeepsItsWordsBelowTheBar() {
        val (top, inset) = place(fullBleed = true)
        assertEquals(0f, top, "the page's colour and cover run under the arrows")
        assertEquals(RiffDesktop.titleBarHeight, inset, "its words and lists start below the bar")
    }

    @Test fun everyOtherPageStillStartsBelowTheBar() {
        val (top, inset) = place(fullBleed = false)
        assertEquals(RiffDesktop.titleBarHeight.value, top)
        assertEquals(0.dp, inset)
    }
}
