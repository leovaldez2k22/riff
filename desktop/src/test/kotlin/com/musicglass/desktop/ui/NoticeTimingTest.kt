@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.*

/**
 * Night plan 5A (23 November 2026): the notice pill's timing (R4.21). 4 s alone, 6 s with Undo, paused while the
 * pointer is over it, and a newer notice replaces the text and starts its own time. Real time, offscreen.
 */
class NoticeTimingTest {
    private class Rig(ui: kotlin.coroutines.CoroutineContext, undo: Boolean) {
        val message = mutableStateOf<String?>("First notice")
        val dismissedAt = mutableListOf<Long>()
        var undone = 0
        private val start = System.nanoTime()
        val scene = ImageComposeScene(900, 400, Density(1f), ui) {
            RiffTheme(true) { CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                RiffNotice(message.value, undoLabel = if (undo) "Undo" else null, onUndo = if (undo) ({ undone++ }) else null,
                    onDismiss = { dismissedAt += System.currentTimeMillis(); message.value = null })
            } }
        }
        val shownAt = System.currentTimeMillis()
        suspend fun pump(ms: Long) {
            val until = System.currentTimeMillis() + ms
            do { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime() - start).close(); yield(); Thread.sleep(16) }
            while (System.currentTimeMillis() < until)
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun textNode(text: String) = nodes().firstOrNull { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }
    }

    @Test fun aNoticeWithoutUndoLeavesAfterFourSeconds() = withOffscreenUi { ui ->
        val rig = Rig(ui, undo = false)
        try {
            rig.pump(3_500)
            assertTrue(rig.dismissedAt.isEmpty(), "still shown at 3.5 s")
            rig.pump(1_500)
            assertEquals(1, rig.dismissedAt.size, "gone by 5 s")
            assertTrue(rig.dismissedAt.single() - rig.shownAt in 3_900..5_000, "left after ${rig.dismissedAt.single() - rig.shownAt} ms")
        } finally { rig.scene.close() }
    }

    @Test fun aNoticeWithUndoStaysSixSecondsAndUndoWorksWhileShown() = withOffscreenUi { ui ->
        val rig = Rig(ui, undo = true)
        try {
            rig.pump(4_800)
            assertTrue(rig.dismissedAt.isEmpty(), "an Undo notice is still shown at 4.8 s")
            val undo = assertNotNull(rig.nodes().firstOrNull { "Undo" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
            undo.config[SemanticsActions.OnClick].action?.invoke()
            assertEquals(1, rig.undone)
            rig.pump(1_800)
            assertEquals(1, rig.dismissedAt.size, "gone by 6.6 s")
            assertTrue(rig.dismissedAt.single() - rig.shownAt in 5_900..7_000, "left after ${rig.dismissedAt.single() - rig.shownAt} ms")
            rig.pump(300)
            assertNull(rig.nodes().firstOrNull { "Undo" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() },
                "Undo leaves with its notice")
        } finally { rig.scene.close() }
    }

    @Test fun thePointerOverTheNoticePausesItAndLeavingStartsItsTimeAgain() = withOffscreenUi { ui ->
        val rig = Rig(ui, undo = false)
        try {
            rig.pump(400)
            val bounds = assertNotNull(rig.textNode("First notice")).boundsInRoot
            rig.scene.sendPointerEvent(PointerEventType.Enter, bounds.center)
            rig.scene.sendPointerEvent(PointerEventType.Move, bounds.center)
            rig.pump(5_500)
            assertTrue(rig.dismissedAt.isEmpty(), "a notice under the pointer stays")
            val left = System.currentTimeMillis()
            rig.scene.sendPointerEvent(PointerEventType.Move, Offset(2f, 2f))
            rig.scene.sendPointerEvent(PointerEventType.Exit, Offset(-10f, -10f))
            rig.pump(3_400)
            assertTrue(rig.dismissedAt.isEmpty(), "leaving starts a full 4 s again")
            rig.pump(1_400)
            assertEquals(1, rig.dismissedAt.size)
            assertTrue(rig.dismissedAt.single() - left in 3_900..5_000, "left ${rig.dismissedAt.single() - left} ms after the pointer")
        } finally { rig.scene.close() }
    }

    @Test fun aNewerNoticeReplacesTheTextAndGetsItsOwnTime() = withOffscreenUi { ui ->
        val rig = Rig(ui, undo = false)
        try {
            rig.pump(3_000)
            val replaced = System.currentTimeMillis()
            rig.message.value = "Second notice"
            rig.pump(300)
            assertNotNull(rig.textNode("Second notice")); assertNull(rig.textNode("First notice"), "one pill, the newer text")
            val live = rig.textNode("Second notice")!!.config.getOrNull(SemanticsProperties.LiveRegion)
            assertEquals(LiveRegionMode.Polite, live, "the newer text is announced politely")
            rig.pump(2_500)
            assertTrue(rig.dismissedAt.isEmpty(), "the first notice's time does not cut the second short")
            rig.pump(1_800)
            assertEquals(1, rig.dismissedAt.size)
            assertTrue(rig.dismissedAt.single() - replaced in 3_900..5_000, "left ${rig.dismissedAt.single() - replaced} ms after replacement")
        } finally { rig.scene.close() }
    }
}
