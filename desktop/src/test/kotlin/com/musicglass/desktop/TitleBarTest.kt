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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
            for (arrow in listOf("Back", "Forward")) {
                val bounds = described(fresh, arrow).boundsInRoot
                assertEquals(0, chromeHitTest(bounds.center.x.toInt(), bounds.top.toInt(),
                    1100, 300, 8, false, assertNotNull(caption), java.awt.Rectangle()),
                    "the top of $arrow is a client hit")
            }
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

    // Owner, 19 November 2026: with the full player open, no logo, history, search or account; the window keeps its buttons.
    @Test fun theOpenPlayerLeavesOnlyTheWindowButtons() = withOffscreenUi { ui ->
        val scene = ImageComposeScene(1000, 60, Density(1f), ui) {
            RiffTheme(true) { TitleBar(TitleBarState(mini = false, maximized = false, canGoBack = true, playerOpen = true), {},
                search = { m -> androidx.compose.foundation.layout.Box(m.semantics { contentDescription = "Search field" }) }) }
        }
        try {
            scene.render(0).close()
            fun walk(node: androidx.compose.ui.semantics.SemanticsNode): List<androidx.compose.ui.semantics.SemanticsNode> =
                listOf(node) + node.children.flatMap(::walk)
            val labels = scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }.flatMap { node ->
                node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty() +
                    node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().map { it.text }
            }
            listOf("Back", "Forward", "Riff", "Search field", "Account and settings").forEach {
                assertFalse(it in labels, "$it is hidden while the player is open: $labels")
            }
            listOf("Minimize", "Maximize", "Close").forEach { assertTrue(it in labels, "$it stays: $labels") }
        } finally { scene.close() }
    }

    @Test fun albumPlaylistAndArtistPagesKeepOnlyTheArrowsAndTheWindowButtons() = withOffscreenUi { ui ->
        fun scene(pageUnder: Boolean) = ImageComposeScene(1100, 300, Density(1f), ui) {
            RiffTheme(true) { TitleBar(TitleBarState(mini = false, maximized = false, canGoBack = true, pageUnder = pageUnder), {},
                search = { modifier -> androidx.compose.foundation.layout.Box(modifier.semantics { contentDescription = "Search field" }) }) }
        }
        for (pageUnder in listOf(false, true)) {
            val bar = scene(pageUnder)
            try {
                repeat(6) { Snapshot.sendApplyNotifications(); bar.render(it * 16_000_000L).close() }
                listOf("Back", "Forward", "Minimize", "Close").forEach { assertTrue(has(bar, it), "$it stays (pageUnder=$pageUnder)") }
                listOf("Refresh", "Search field", "Account and settings").forEach {
                    assertEquals(!pageUnder, has(bar, it), "$it shows only off those pages (pageUnder=$pageUnder)")
                }
            } finally { bar.close() }
        }
    }

    @Test fun titleBarTooltipsFlipBelowTopEdgeButtonsAndNeverOverlapThem() {
        val window = androidx.compose.ui.unit.IntSize(1280, 800)
        val popup = androidx.compose.ui.unit.IntSize(120, 32)
        // Top-left Back arrow and top-right Close button sit at y = 0..36: tooltip must land strictly below them.
        val back = androidx.compose.ui.unit.IntRect(12, 8, 44, 40)
        val backPos = tooltipPosition(back, window, popup, gapPx = 6, edgePx = 6)
        assertTrue(backPos.y >= back.bottom + 6, "Back tooltip must sit below Back arrow: $backPos vs $back")
        assertTrue(backPos.x >= 6 && backPos.x + popup.width <= window.width - 6, "Back tooltip clamped inside window")

        val close = androidx.compose.ui.unit.IntRect(1234, 0, 1280, 36)
        val closePos = tooltipPosition(close, window, popup, gapPx = 6, edgePx = 6)
        assertTrue(closePos.y >= close.bottom + 6, "Close tooltip must sit below Close button: $closePos vs $close")
        assertTrue(closePos.x + popup.width <= window.width - 6, "Close tooltip clamped inside right edge: $closePos")

        // Bottom dock control still places its tooltip above the control.
        val dockPlay = androidx.compose.ui.unit.IntRect(80, 740, 116, 776)
        val dockPos = tooltipPosition(dockPlay, window, popup, gapPx = 6, edgePx = 6)
        assertTrue(dockPos.y + popup.height <= dockPlay.top - 6, "Dock tooltip sits above dock button: $dockPos vs $dockPlay")
    }
}
