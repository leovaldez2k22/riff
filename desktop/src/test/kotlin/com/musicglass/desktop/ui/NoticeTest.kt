@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Recovery R4.21: the notice pill's message, pink Undo and callback. */
class NoticeTest {
    @Test fun noticeShowsItsMessageAndUndoCallsBack() = withOffscreenUi { ui ->
        var undone = 0
        val scene = ImageComposeScene(900, 400, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    RiffNotice("Download removed", undoLabel = "Undo", onUndo = { undone++ }, onDismiss = {})
                }
            }
        }
        try {
            repeat(10) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close(); yield() }
            val text = scene.renderedText()
            assertTrue("Download removed" in text)
            assertTrue("Undo" in text)
            fun nodes(): List<SemanticsNode> {
                fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
                return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
            }
            val undo = nodes().first { "Undo" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            scene.sendPointerEvent(PointerEventType.Press, undo.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, undo.boundsInRoot.center, buttons = PointerButtons())
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render(10_000_000_000L + it * 16_000_000L).close(); yield() }
            assertEquals(1, undone)
        } finally { scene.close() }
    }
}
