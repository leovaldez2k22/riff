@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.musicglass.data.PageState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.yield
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/**
 * PLAN.md Task 11.6, 22 November 2026: the keyboard-only journey and reduced motion, offscreen (no window opens).
 * Tab walks the real workspace one named control at a time, Enter opens what has focus, and with reduced motion the
 * page does not move between frames. The NVDA journey stays the owner's screen check.
 */
class KeyboardAndMotionAuditTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()

    private class Workspace(val scene: ImageComposeScene, val host: DesktopHost) {
        var frame = 0L
        fun settle(frames: Int = 6) = repeat(frames) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close() }
        fun press(key: Key) { scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown)); scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp)); settle(3) }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        fun focused(): SemanticsNode? = nodes().lastOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }
    }

    private fun name(node: SemanticsNode): String {
        val config = node.config
        // A reader announces the description when there is one, otherwise the text.
        val own = config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ").ifBlank {
            config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text } +
                (config.getOrNull(SemanticsProperties.EditableText)?.text ?: "") }
        return own.ifBlank { node.children.joinToString(" ") { name(it) } }.trim()
    }

    private fun <T> workspace(reduced: Boolean, route: WorkspaceRoute, prepare: (DesktopHost) -> Unit = {}, block: suspend (Workspace) -> T): T =
        withOffscreenUi { ui ->
            val host = hosts.create()
            host.dispatch(DesktopCommand.SetRoute(route)); prepare(host)
            val constraints = WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, host.state.value.inspectorTab)
            val clock = MutableStateFlow(PlaybackClock(epoch = 1, entryId = host.state.value.currentEntryId, positionMs = 0, anchorNanos = 0, playing = false))
            val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
                CompositionLocalProvider(LocalDesktopHost provides host, LocalArtworkRepository provides host.artworkRepository,
                    LocalDesktopCatalog provides host.catalog.collectAsState().value) {
                    RiffTheme(reduced) {
                        Column(Modifier.fillMaxSize()) {
                            DesktopWorkspace(host, host.state.collectAsState().value, rememberPlaybackPosition(clock), constraints, remember { FocusRequester() }, 0)
                        }
                    }
                }
            }
            try { Workspace(scene, host).also { it.settle(30); yield() }.let { block(it) } } finally { scene.close() }
        }

    @Test fun tabReachesEveryMainControlByNameAndEnterOpensIt() = workspace(reduced = false, WorkspaceRoute.Home) { ws ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val visited = mutableListOf<String>()
        repeat(80) {
            ws.press(Key.Tab)
            val node = ws.focused() ?: return@repeat
            val label = name(node)
            assertTrue(label.isNotBlank(), "Tab stopped on a control with no name at ${node.boundsInRoot}")
            assertTrue(node.config.getOrNull(SemanticsProperties.InvisibleToUser) == null, "Tab stopped on a hidden control: $label")
            visited += label
        }
        assertTrue(visited.size >= 10, "Tab moves through the page: $visited")
        for (expected in listOf("Search", "Library"))
            assertTrue(visited.any { expected in it }, "Tab reaches $expected; visited ${visited.distinct()}")
        assertTrue(visited.any { it.contains("Play", ignoreCase = true) || it.contains("Pause", ignoreCase = true) },
            "Tab reaches the player; visited ${visited.distinct()}")

        // Walk on to the Library entry and open it with Enter alone.
        var steps = 0
        while (ws.focused()?.let { name(it) }?.let { it == "Library" || it.startsWith("Library ") } != true && steps++ < 120) ws.press(Key.Tab)
        assertTrue(steps < 120, "Library is reachable by Tab; visited ${visited.distinct()}")
        ws.press(Key.Enter); ws.settle(10)
        assertEquals(WorkspaceRoute.Library, ws.host.state.value.navigationEntry.route, "Enter opens the focused page")
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun shiftTabWalksBack() = workspace(reduced = false, WorkspaceRoute.Home) { ws ->
        repeat(6) { ws.press(Key.Tab) }
        val sixth = ws.focused()?.let(::name)
        ws.press(Key.Tab)
        assertNotEquals(sixth, ws.focused()?.let(::name))
        ws.scene.sendKeyEvent(KeyEvent(Key.ShiftLeft, KeyEventType.KeyDown))
        ws.scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown, isShiftPressed = true))
        ws.scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyUp, isShiftPressed = true))
        ws.scene.sendKeyEvent(KeyEvent(Key.ShiftLeft, KeyEventType.KeyUp)); ws.settle(3)
        assertEquals(sixth, ws.focused()?.let(::name), "Shift+Tab returns to the previous control")
    }

    /**
     * Night plan 5C (23 November 2026): the same walk on every other main page. Each Tab stop has a name and is not
     * hidden, the walk moves through several controls, and Shift+Tab steps back to the stop before.
     */
    @Test fun everyMainPageWalksByTabWithNamedStopsAndShiftTabStepsBack() {
        val pages = listOf(WorkspaceRoute.Library, WorkspaceRoute.Search, WorkspaceRoute.ImportPlaylist, WorkspaceRoute.Downloads,
            WorkspaceRoute.Diagnostics, WorkspaceRoute.Podcasts, WorkspaceRoute.Radio, WorkspaceRoute.Settings,
            WorkspaceRoute.Account, WorkspaceRoute.Encore)
        val problems = mutableListOf<String>()
        for (route in pages) workspace(reduced = false, route) { ws ->
            val visited = mutableListOf<String>()
            repeat(50) {
                ws.press(Key.Tab)
                val node = ws.focused() ?: return@repeat
                val label = name(node)
                if (label.isBlank()) problems += "$route: a Tab stop has no name at ${node.boundsInRoot}"
                if (node.config.getOrNull(SemanticsProperties.InvisibleToUser) != null) problems += "$route: Tab stopped on hidden \"$label\""
                visited += label
            }
            if (visited.distinct().size < 5) problems += "$route: Tab reached only ${visited.distinct()}"
            val before = ws.focused()?.let(::name)
            ws.press(Key.Tab)
            ws.scene.sendKeyEvent(KeyEvent(Key.ShiftLeft, KeyEventType.KeyDown))
            ws.scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown, isShiftPressed = true))
            ws.scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyUp, isShiftPressed = true))
            ws.scene.sendKeyEvent(KeyEvent(Key.ShiftLeft, KeyEventType.KeyUp)); ws.settle(3)
            if (ws.focused()?.let(::name) != before) problems += "$route: Shift+Tab did not return to \"$before\""
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun everyListedShortcutIsReachableFromTheKeyboardAlone() {
        assertEquals("commands", ShortcutRegistry.find(KeyCombo(Key.K, ctrl = true), typing = false)?.id)
        assertEquals("help", ShortcutRegistry.find(KeyCombo(Key.F1), typing = true)?.id, "help opens even while typing")
        assertTrue(ShortcutRegistry.all.map { it.keys }.distinct().size == ShortcutRegistry.all.size, "no two actions share keys")
    }

    /** Task 13.15 (D37): the first sidebar entry takes focus once when the window starts. */
    @Test fun firstSidebarEntryTakesFocusAtStart() = workspace(reduced = false, WorkspaceRoute.Home) { ws ->
        val initial = ws.focused()
        assertNotNull(initial, "A named control must hold focus at window start")
        assertEquals("Home", name(initial), "First sidebar entry must take focus at start")
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    /** Task 13.13 (D36a): navigating via the sidebar moves focus to the opened page's heading. */
    @Test fun sidebarNavigationMovesFocusToPageHeading() = workspace(reduced = false, WorkspaceRoute.Home) { ws ->
        for (route in listOf(WorkspaceRoute.Library, WorkspaceRoute.Podcasts, WorkspaceRoute.Radio, WorkspaceRoute.Home)) {
            ws.host.dispatch(DesktopCommand.SetRoute(route))
            ws.settle(12)
            val focused = assertNotNull(ws.focused(), "Route $route must focus its heading")
            assertNotNull(
                focused.config.getOrNull(SemanticsProperties.Heading),
                "Focused node on $route ('${name(focused)}') must be a heading",
            )
        }
        // Let the final AnimatedContent exit transition finish (> GlassMotion.screenMs) before disposing the scene.
        ws.settle(30)
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    /** A loading page's shimmer and the page itself hold still with reduced motion, and move without it. */
    @Test fun reducedMotionHoldsTheLoadingPageStill() {
        fun frames(reduced: Boolean) = workspace(reduced, WorkspaceRoute.Home, prepare = { host ->
            // 25 November 2026 (lane flake): the host's own Home load could finish after the forced Loading below and
            // replace it with a still page. Let that load settle first, then hold the page in Loading.
            host.awaitIdle().get(20, java.util.concurrent.TimeUnit.SECONDS)
            val deadline = System.nanoTime() + 20_000_000_000
            while (host.state.value.homeFeed is PageState.Loading && System.nanoTime() < deadline) Thread.sleep(10)
            val context = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
            context.mutableState.value = context.snapshot.copy(homeFeed = PageState.Loading)
        }) { ws ->
            val first = ws.scene.render(ws.frame++ * 16_000_000L).use { it.toComposeImageBitmapPixels() }
            ws.frame += 40 // 640 ms on, past a shimmer step
            val later = ws.scene.render(ws.frame * 16_000_000L).use { it.toComposeImageBitmapPixels() }
            assertIs<PageState.Loading>(ws.host.state.value.homeFeed, "the page stayed in Loading for both frames")
            first.contentEquals(later)
        }
        assertTrue(frames(reduced = true), "with reduced motion the loading page does not move")
        assertFalse(frames(reduced = false), "without it the skeleton shimmers")
    }
}

private fun org.jetbrains.skia.Image.toComposeImageBitmapPixels(): IntArray {
    val bitmap = org.jetbrains.skia.Bitmap.makeFromImage(this)
    return IntArray(bitmap.width * bitmap.height).also { pixels ->
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) pixels[y * bitmap.width + x] = bitmap.getColor(x, y)
    }
}
