@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import org.junit.Test
import kotlin.test.*

/**
 * Recovery R4.5: the bar is the Riff mark, Back and Forward, an empty drag area and the window buttons. No breadcrumb,
 * no search box, no glass. History dims when there is nowhere to go and sends its action when there is.
 */
class TitleBarTest {
    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
    }
    private fun described(scene: ImageComposeScene, description: String): SemanticsNode = nodes(scene).first {
        it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { line -> line.toString() == description }
    }
    private fun has(scene: ImageComposeScene, description: String) = nodes(scene).any {
        it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { line -> line.toString() == description }
    }
    private fun disabled(scene: ImageComposeScene, description: String): Boolean {
        val bounds = described(scene, description).boundsInRoot
        return nodes(scene).any { it.boundsInRoot == bounds && SemanticsProperties.Disabled in it.config }
    }
    private fun click(scene: ImageComposeScene, description: String) {
        val at = described(scene, description).boundsInRoot.center
        scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
        scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
    }

    @Test fun backAndForwardAreDisabledUntilThereIsHistoryAndThenSendTheirAction() = withOffscreenUi { ui ->
        val sent = mutableListOf<CaptionAction>()
        var caption: java.awt.Rectangle? = null
        fun scene(state: TitleBarState) = ImageComposeScene(1100, 300, Density(1f), ui) {
            RiffTheme(true) { TitleBar(state, { sent += it }, onCaptionBounds = { caption = it }) }
        }
        fun frames(scene: ImageComposeScene) {
            repeat(6) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
        }

        val fresh = scene(TitleBarState(mini = false, maximized = false))
        try {
            frames(fresh)
            assertTrue(has(fresh, "Back") && has(fresh, "Forward"), "both history buttons are drawn")
            assertTrue(disabled(fresh, "Back") && disabled(fresh, "Forward"), "both are disabled with no history")
            click(fresh, "Back"); frames(fresh); assertTrue(sent.isEmpty(), "a disabled Back sends nothing: $sent")
            val forwardRight = described(fresh, "Forward").boundsInRoot.right
            val dragLeft = caption?.x?.toFloat() ?: -1f
            assertTrue(dragLeft >= forwardRight, "the drag area starts after Forward: $dragLeft vs $forwardRight")
        } finally { fresh.close() }

        val backOnly = scene(TitleBarState(mini = false, maximized = false, canGoBack = true))
        try {
            frames(backOnly)
            assertFalse(disabled(backOnly, "Back"), "Back can act with history")
            assertTrue(disabled(backOnly, "Forward"), "Forward still cannot")
            click(backOnly, "Back"); frames(backOnly)
            assertEquals(listOf(CaptionAction.Back), sent, "Back sends CaptionAction.Back")
        } finally { backOnly.close() }

        sent.clear()
        val forwardOnly = scene(TitleBarState(mini = false, maximized = false, canGoForward = true))
        try {
            frames(forwardOnly)
            click(forwardOnly, "Forward"); frames(forwardOnly)
            assertEquals(listOf(CaptionAction.Forward), sent, "Forward sends CaptionAction.Forward")
        } finally { forwardOnly.close() }

        val mini = scene(TitleBarState(mini = true, maximized = false, canGoBack = true, canGoForward = true))
        try {
            frames(mini)
            assertFalse(has(mini, "Back") || has(mini, "Forward"), "mini mode has no history buttons")
        } finally { mini.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theBarHasNoBreadcrumbNoSearchBoxAndNoGlass() = withOffscreenUi { ui ->
        val scene = ImageComposeScene(1100, 300, Density(1f), ui) {
            RiffTheme(true) { TitleBar(TitleBarState(mini = false, maximized = false, canGoBack = true), {}) }
        }
        try {
            repeat(6) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
            assertEquals(listOf("Riff"), scene.renderedText(), "only the Riff wordmark, no breadcrumb or search text")
            assertFalse(has(scene, "Search"), "the title bar has no search control")
            assertTrue(has(scene, "Minimize") && has(scene, "Maximize") && has(scene, "Close"),
                "the window buttons are still there")
            // The bar is transparent: the page behind it is untouched, so the pixels at the left of the bar are the page's.
            val bytes = scene.render(100_000_000L).use { image -> image.encodeToData()!!.use { it.bytes } }
            val frame = javax.imageio.ImageIO.read(bytes.inputStream())
            assertEquals(0, frame.getRGB(0, 10) and 0xffffff, "no glass or border is painted at the bar's edge")
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
