package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertTrue

/**
 * Recovery R1.8: navigating keeps the sidebar's scroll offset. The sidebar used to build a new list state per route,
 * so at a window height where its list overflows, choosing Search scrolled Home out of view. Offscreen, no window.
 */
class SidebarScrollTest {
    @Test fun navigatingKeepsTheScrollOffsetAndRevealsACutOffRoute() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val route = mutableStateOf(WorkspaceRoute.Home)
        val scene = ImageComposeScene(260, 300, Density(1f), ui) {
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
}
