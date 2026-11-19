@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Recovery R4.21: Enter confirms, Esc cancels, and the destructive action is the soft-red button. */
class GlassDialogTest {
    private class Rig(val scene: ImageComposeScene, val calls: MutableList<String>) {
        private var frame = 0L
        suspend fun settle(frames: Int = 16) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun texts(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun text(label: String) = texts().firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == label }
        }
        suspend fun key(key: Key) {
            scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
            settle(6)
        }
    }

    private fun withDialog(style: DialogStyle = DialogStyle.Normal, block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        val calls = mutableListOf<String>()
        val scene = ImageComposeScene(900, 700, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    RiffGlassDialog("Delete playlist?", "The playlist leaves this PC.", "Delete",
                        style = style, onConfirm = { calls += "confirm" }, onDismiss = { calls += "dismiss" })
                }
            }
        }
        try { block(Rig(scene, calls)) } finally { scene.close() }
    }

    @Test fun enterConfirmsAndEscapeCancels() = withDialog { r ->
        r.settle()
        assertTrue(r.text("Delete playlist?") != null)
        r.key(Key.Enter)
        assertEquals(listOf("confirm"), r.calls)
    }

    @Test fun escapeCancels() = withDialog { r ->
        r.settle()
        r.key(Key.Escape)
        assertEquals(listOf("dismiss"), r.calls)
    }

    @Test fun destructiveDialogsHonorTheInitiallyFocusedCancelButton()=withDialog(DialogStyle.Destructive) { r->
        r.settle()
        r.key(Key.Enter)
        assertEquals(listOf("dismiss"),r.calls)
    }

    @Test fun theDestructiveDialogStillShowsItsAction() = withDialog(DialogStyle.Destructive) { r ->
        r.settle()
        assertTrue(r.text("Delete") != null, "the destructive action is a button")
        assertTrue(r.text("Cancel") != null, "Cancel stays on the left")
    }
}
