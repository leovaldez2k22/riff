package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R1.8: navigating keeps the sidebar's scroll offset. The sidebar used to build a new list state per route,
 * so at a window height where its list overflows, choosing Search scrolled Home out of view. Offscreen, no window.
 */
class SidebarScrollTest {
    @Test fun navigatingKeepsTheScrollOffsetAndRevealsACutOffRoute() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val route = mutableStateOf(WorkspaceRoute.Home)
        val scene = ImageComposeScene(260, 480, Density(1f), ui) {
            RiffTheme(true) { Box(Modifier.fillMaxSize()) { NavigationSidebar(route.value, isCompactRail = false, onNavigate = { route.value = it }) } }
        }
        try {
            var frame = 0L
            suspend fun settle() { repeat(60) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() } }
            settle()
            val first = scene.renderedText()
            assertTrue("Home" in first, "Home is shown at the start: $first")
            assertTrue(WorkspaceRoute.Encore.label !in first, "the list must overflow at this height for the test to mean anything: $first")

            route.value = WorkspaceRoute.Search
            settle()
            val afterSearch = scene.renderedText()
            assertTrue("Home" in afterSearch && "Search" in afterSearch, "choosing a visible route keeps the list where it was: $afterSearch")

            route.value = WorkspaceRoute.Encore
            settle()
            val afterEncore = scene.renderedText()
            assertTrue(WorkspaceRoute.Encore.label in afterEncore, "choosing a cut-off route scrolls it into view: $afterEncore")
        } finally {
            scene.close()
        }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    /** Recovery R3.5: fifty playlists make the list scroll, and the R1.8 offset still survives a route change. */
    @Test fun fiftyPlaylistsScrollAndTheOffsetSurvivesNavigation() = withOffscreenUi { ui ->
        val route = mutableStateOf(WorkspaceRoute.Home)
        val playlists = (1..50).map { SidebarPlaylist("pl-$it", "Playlist $it", false) }
        val scene = ImageComposeScene(260, 480, Density(1f), ui) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) {
                    NavigationSidebar(route.value, isCompactRail = false, onNavigate = { route.value = it }, playlists = playlists)
                }
            }
        }
        try {
            var frame = 0L
            suspend fun settle(frames: Int = 40) { repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() } }
            fun nodes(): List<SemanticsNode> {
                fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
                return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
            }
            suspend fun scroll(delta: Float) {
                scene.sendPointerEvent(PointerEventType.Scroll, Offset(130f, 160f), scrollDelta = Offset(0f, delta)); settle(8)
            }
            suspend fun scrollUntil(condition: () -> Boolean, delta: Float, label: String) {
                var rounds = 0
                while (!condition()) {
                    check(rounds++ < 120) { "could not scroll to $label: ${scene.renderedText()}" }
                    scroll(delta)
                }
                settle()
            }
            fun listenTop() = nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "LISTEN" }
            }.boundsInRoot.top
            settle()
            assertTrue("Home" in scene.renderedText(), "the list starts at the top")
            assertTrue(scene.renderedText().none { it == "Playlist 1" }, "the playlists start below the fold")

            scrollUntil({ "Playlist 1" in scene.renderedText() }, 20f, "the playlists")
            val scrolled = scene.renderedText()
            assertTrue("Playlist 1" in scrolled, "with fifty playlists the list scrolls down into them: $scrolled")
            assertTrue("Home" !in scrolled, "the top routes have scrolled out: $scrolled")

            scrollUntil({ "LISTEN" in scene.renderedText() }, -20f, "the top")
            assertTrue("Home" in scene.renderedText(), "the list scrolls back to the top: ${scene.renderedText()}")
            val before = listenTop()
            route.value = WorkspaceRoute.Search
            settle()
            val after = scene.renderedText()
            assertTrue("Home" in after && "Search" in after, "choosing a visible route keeps it on screen: $after")
            assertEquals(before, listenTop(), "choosing a visible route keeps the list's offset")
        } finally {
            scene.close()
        }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
