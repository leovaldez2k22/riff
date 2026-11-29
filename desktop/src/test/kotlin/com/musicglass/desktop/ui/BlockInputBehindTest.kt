package com.musicglass.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Test
import kotlin.test.assertEquals

/** Owner, 20 November (bug 11): the page behind the player and the bottom bar must not take clicks. */
class BlockInputBehindTest {
    @Test fun clicksOnTheCoverNeverReachThePageBehind() {
        var page = 0
        var front = 0
        val scene = ImageComposeScene(200, 200, Density(1f)) {
            Box(Modifier.fillMaxSize().clickable { page++ }) {
                Box(Modifier.size(150.dp).blockInputBehind()) {
                    Box(Modifier.size(40.dp).clickable { front++ })
                }
            }
        }
        fun click(at: Offset) {
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
            scene.render().close()
        }
        try {
            scene.render().close()
            click(Offset(100f, 100f)); assertEquals(0, page, "an empty part of the cover swallows the click")
            click(Offset(20f, 20f)); assertEquals(1, front, "the cover's own buttons still work"); assertEquals(0, page)
            // Single click with slight mouse movement between press and release must still fire the front button.
            scene.sendPointerEvent(PointerEventType.Press, Offset(20f, 20f), buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, Offset(22f, 21f), buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, Offset(22f, 21f), buttons = PointerButtons())
            scene.render().close()
            assertEquals(2, front, "front button must still fire on single click with slight mouse movement")
            assertEquals(0, page)
            click(Offset(180f, 180f)); assertEquals(1, page, "outside the cover the page works")
        } finally { scene.close() }
    }
}
