package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Recovery R3.5 (finding F2): the sidebar is grouped (Listen, Your music, Playlists), the account and Settings are
 * pinned below the list, Diagnostics leaves, and the compact rail keeps only route icons. Offscreen; no window.
 */
class SidebarGroupsTest {
    private class Rig(val scene: ImageComposeScene, val route: androidx.compose.runtime.MutableState<WorkspaceRoute>, val opened: MutableList<String>) {
        private var frame = 0L
        suspend fun settle() { repeat(8) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() } }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        fun descriptions() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.map { it.toString() }
        fun node(description: String): SemanticsNode = nodes().first {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { line -> line.toString() == description }
        }
        fun click(description: String) {
            val at = node(description).boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
        }
    }

    private fun withRig(width: Int, height: Int, playlists: List<SidebarPlaylist>, compact: Boolean = false, block: suspend (Rig) -> Unit) =
        withOffscreenUi { ui ->
            assertTrue(java.awt.Window.getWindows().isEmpty())
            val route = mutableStateOf(WorkspaceRoute.Home)
            val opened = mutableListOf<String>()
            val scene = ImageComposeScene(width, height, Density(1f), ui) {
                RiffTheme(true) {
                    Box(Modifier.fillMaxSize()) {
                        NavigationSidebar(route.value, isCompactRail = compact, onNavigate = { route.value = it },
                            playlists = playlists, onOpenPlaylist = { opened += it })
                    }
                }
            }
            try { block(Rig(scene, route, opened)) } finally { scene.close() }
            assertTrue(java.awt.Window.getWindows().isEmpty())
        }

    private fun playlists(count: Int) = (1..count).map { SidebarPlaylist("pl-$it", "Playlist $it", false) }

    @Test fun theGroupsHaveHeadingsAndDiagnosticsIsGone() = withRig(300, 1000, playlists(3)) { r ->
        r.settle()
        val text = r.scene.renderedText()
        listOf("LISTEN", "YOUR MUSIC", "PLAYLISTS").forEach { heading -> assertTrue(heading in text, "missing $heading: $text") }
        val descriptions = r.descriptions()
        listOf("Home", "Search", "Discover", "Radio", "Podcasts", "Library", "Downloads", "Encore", "Account", "Settings").forEach {
            assertTrue(it in descriptions, "missing route $it: $descriptions")
        }
        assertFalse(descriptions.any { it == "Diagnostics" }, "Diagnostics left the sidebar: $descriptions")
        assertFalse(text.any { it == "Diagnostics" }, "Diagnostics left the sidebar: $text")
    }

    @Test fun theFooterSitsBelowTheList() = withRig(300, 1000, playlists(3)) { r ->
        r.settle()
        val routes = r.nodes().filter {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { line ->
                line.toString() in setOf("Home", "Search", "Discover", "Radio", "Podcasts", "Library", "Downloads", "Encore")
            }
        }
        assertTrue(routes.isNotEmpty(), "route rows are drawn")
        val listBottom = routes.maxOf { it.boundsInRoot.bottom }
        val account = r.node("Account").boundsInRoot
        val settings = r.node("Settings").boundsInRoot
        assertTrue(account.top >= listBottom, "the account row is pinned below the list: $account vs $listBottom")
        assertTrue(settings.top >= account.bottom, "Settings follows the account row: $settings vs $account")
        assertTrue(settings.bottom <= 1000f, "Settings is inside the sidebar: $settings")
    }

    @Test fun clickingAPlaylistOpensIt() = withRig(300, 1000, listOf(SidebarPlaylist("pl-gallery", "Morning mix", false))) { r ->
        r.settle()
        assertTrue("Morning mix" in r.descriptions(), "the playlist row is drawn: ${r.descriptions()}")
        r.click("Morning mix")
        r.settle()
        assertEquals(listOf("pl-gallery"), r.opened)
        assertEquals(WorkspaceRoute.Home, r.route.value, "a playlist click does not change the route by itself")
    }

    @Test fun sixtyPlaylistsShowFiftyRowsAndSeeAll() = withRig(300, 4400, playlists(60)) { r ->
        r.settle()
        val descriptions = r.descriptions()
        val shown = (1..50).filter { "Playlist $it" in descriptions }
        assertEquals(50, shown.size, "fifty playlist rows are drawn: ${shown.size}")
        assertFalse("Playlist 51" in descriptions, "the fifty-first row is cut: $descriptions")
        assertTrue("See all" in r.scene.renderedText(), "See all is offered for the rest")
    }

    @Test fun theCompactRailHasNoPlaylistsOrHeadings() = withRig(120, 900, playlists(3), compact = true) { r ->
        r.settle()
        val descriptions = r.descriptions()
        listOf("Home", "Library", "Encore", "Account", "Settings").forEach { assertTrue(it in descriptions, "missing rail icon $it: $descriptions") }
        assertFalse(descriptions.any { it.startsWith("Playlist ") }, "no playlist rows in the rail: $descriptions")
        val text = r.scene.renderedText()
        assertTrue("LISTEN" !in text && "PLAYLISTS" !in text, "no headings in the rail: $text")
    }

    @Test fun clickingARailIconNavigates() = withRig(120, 900, emptyList(), compact = true) { r ->
        r.settle()
        r.click("Library")
        r.settle()
        assertEquals(WorkspaceRoute.Library, r.route.value)
        assertTrue(r.opened.isEmpty())
    }
}
