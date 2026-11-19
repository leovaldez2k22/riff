package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R1.8, kept for R4.6: changing the destination keeps the sidebar's scroll offset. The list state is one per
 * sidebar, not one per route, so the playlists stay where the user left them.
 */
class SidebarScrollTest {
    @Test fun navigatingKeepsTheSidebarScrollOffset() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val route = mutableStateOf(WorkspaceRoute.Home)
        val playlists = (1..60).map { SidebarPlaylist("pl-$it", "Playlist $it", false, "Playlist \u00b7 3 songs") }
        val scene = ImageComposeScene(280, 480, Density(1f), ui) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) {
                    NavigationSidebar(route.value, isCompactRail = false, onNavigate = { route.value = it },
                        playlists = playlists)
                }
            }
        }
        try {
            var frame = 0L
            suspend fun settle() { repeat(30) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() } }
            fun visiblePlaylistNumbers(): List<Int> = scene.renderedText()
                .mapNotNull { line -> Regex("Playlist (\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() }
            settle()
            repeat(8) {
                scene.sendPointerEvent(PointerEventType.Scroll, Offset(140f, 300f), scrollDelta = Offset(0f, 400f))
                settle()
            }
            val before = visiblePlaylistNumbers()
            assertTrue(before.isNotEmpty() && before.min() > 1, "the list scrolled past the first playlist: $before")
            route.value = WorkspaceRoute.Library
            settle()
            // The lazy list also keeps a few rows composed beyond the viewport, and which ones it keeps can change when
            // the page changes; the scroll is kept when the last row on screen is the same and the top did not jump back.
            val after = visiblePlaylistNumbers()
            assertEquals(before.max(), after.max(), "a destination change keeps the sidebar's scroll: $before -> $after")
            assertTrue(after.min() > 1, "the list did not jump back to the top: $after")
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}