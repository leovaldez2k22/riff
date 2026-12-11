@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import java.awt.Rectangle
import org.junit.Test
import kotlin.test.*

/**
 * Redesign v2 (G2): transparent 32 dp top strip holding only Minimize, Maximize/Restore and Close (46 dp each = 138 dp
 * total) at the top right, with the empty left region acting as the native window drag area.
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
    private fun click(scene: ImageComposeScene, description: String) {
        val at = described(scene, description).boundsInRoot.center
        scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
        scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
    }

    @Test fun singleTransparent32DpStripWithWindowControlsOnlyAndDragArea() = withOffscreenUi { ui ->
        val sent = mutableListOf<CaptionAction>()
        var caption = Rectangle()
        var maximize = Rectangle()
        var controls = Rectangle()
        val scene = ImageComposeScene(1920, 100, Density(1f), ui) {
            RiffTheme(true) {
                TitleBar(
                    TitleBarState(mini = false, maximized = false),
                    onCaption = { sent += it },
                    onCaptionBounds = { caption = it },
                    onMaximizeBounds = { maximize = it },
                    onControlsBounds = { controls = it },
                )
            }
        }
        try {
            repeat(6) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
            assertEquals(32f, RiffDesktop.captionRowHeight.value)
            assertEquals(32f, RiffDesktop.titleBarHeight.value)

            // Window controls, and Refresh at the top left (owner, 11 December 2026); no logo, arrows, search or account.
            assertTrue(scene.renderedText().isEmpty(), "no wordmark or text in G2 title strip: ${scene.renderedText()}")
            listOf("Back", "Forward", "Search", "Account and settings", "Riff, go to Home").forEach {
                assertFalse(has(scene, it), "$it must not live in the G2 title strip")
            }
            listOf("Refresh", "Minimize", "Maximize", "Close").forEach {
                assertTrue(has(scene, it), "$it stays in the G2 title strip")
            }

            // Exact geometry at 1920 wide: 3 × 46 dp = 138 dp at top-right, Refresh's 46 dp at top-left, 1736 × 32 dp drag area between.
            assertEquals(Rectangle(46, 0, 1736, 32), caption, "the empty area between drags the window")
            assertEquals(Rectangle(1828, 0, 46, 32), maximize, "Maximize is 46 × 32 dp")
            assertEquals(1782, controls.x)
            assertEquals(0, controls.y)
            assertEquals(32, controls.height)
            assertTrue(controls.width >= 138, "controls span all three 46 dp buttons: $controls")

            // Native hit-testing honours drag area, Maximize Snap Layouts, and client clicks on Minimize/Close.
            assertEquals(2, chromeHitTest(400, 16, 1920, 1080, 4, false, caption, maximize, controls))
            assertEquals(9, chromeHitTest(1850, 2, 1920, 1080, 4, false, caption, maximize, controls))
            assertEquals(0, chromeHitTest(1800, 2, 1920, 1080, 4, false, caption, maximize, controls))
            assertEquals(0, chromeHitTest(1900, 2, 1920, 1080, 4, false, caption, maximize, controls))
            assertEquals(0, chromeHitTest(400, 40, 1920, 1080, 4, false, caption, maximize, controls))

            // Transparent: no painted background or border on the drag area.
            val bytes = scene.render(100_000_000L).use { image -> image.encodeToData()!!.use { it.bytes } }
            val frame = javax.imageio.ImageIO.read(bytes.inputStream())
            assertEquals(0, frame.getRGB(0, 10) and 0xffffff, "transparent strip paints no background")

            // Click actions fire cleanly.
            click(scene, "Minimize"); click(scene, "Maximize"); click(scene, "Close")
            repeat(3) { Snapshot.sendApplyNotifications(); scene.render(200_000_000L + it * 16_000_000L).close() }
            assertEquals(listOf(CaptionAction.Minimize, CaptionAction.Maximize, CaptionAction.Close), sent)
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun maximizedAndMiniWindowButtonsSwapLabelsAndActions() = withOffscreenUi { ui ->
        val sent = mutableListOf<CaptionAction>()
        val maximized = ImageComposeScene(1100, 80, Density(1f), ui) {
            RiffTheme(true) { TitleBar(TitleBarState(mini = false, maximized = true), { sent += it }) }
        }
        try {
            repeat(4) { Snapshot.sendApplyNotifications(); maximized.render(it * 16_000_000L).close() }
            assertTrue(has(maximized, "Restore"))
            assertFalse(has(maximized, "Maximize"))
            click(maximized, "Restore")
            assertEquals(listOf(CaptionAction.Maximize), sent)
        } finally { maximized.close() }

        sent.clear()
        val mini = ImageComposeScene(400, 80, Density(1f), ui) {
            RiffTheme(true) { TitleBar(TitleBarState(mini = true, maximized = false), { sent += it }) }
        }
        try {
            repeat(4) { Snapshot.sendApplyNotifications(); mini.render(it * 16_000_000L).close() }
            assertTrue(has(mini, "Restore main") && has(mini, "Minimize") && has(mini, "Close"))
            assertFalse(has(mini, "Maximize"))
            click(mini, "Restore main")
            assertEquals(listOf(CaptionAction.RestoreMain), sent)
        } finally { mini.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun titleBarTooltipsFlipBelowTopEdgeButtonsAndNeverOverlapThem() {
        val window = IntSize(1280, 800)
        val popup = IntSize(120, 32)
        val close = IntRect(1234, 0, 1280, 32)
        val closePos = tooltipPosition(close, window, popup, gapPx = 6, edgePx = 6)
        assertTrue(closePos.y >= close.bottom + 6, "Close tooltip must sit below Close button: $closePos vs $close")
        assertTrue(closePos.x + popup.width <= window.width - 6, "Close tooltip clamped inside right edge: $closePos")

        // Bottom dock control still places its tooltip above the control.
        val dockPlay = IntRect(80, 740, 116, 776)
        val dockPos = tooltipPosition(dockPlay, window, popup, gapPx = 6, edgePx = 6)
        assertTrue(dockPos.y + popup.height <= dockPlay.top - 6, "Dock tooltip sits above dock button: $dockPos vs $dockPlay")
    }
}
