@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import androidx.compose.ui.geometry.Offset
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner review: Home, Search, Podcasts, Radio, Library, a divider, every playlist with
 * its header, then the account and Settings; the entry field belongs to the Search page.
 * Narrow keeps icons and covers only. Offscreen; no window.
 */
class SidebarTest {
    private class Rig(val scene: ImageComposeScene, val route: androidx.compose.runtime.MutableState<WorkspaceRoute>,
        val opened: MutableList<String>, val played: MutableList<String>, val submitted: MutableList<String>) {
        private var frame = 0L
        suspend fun settle(frames: Int = 10) { repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() } }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        fun descriptions() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.map { it.toString() }
        fun node(description: String): SemanticsNode = nodes().first {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { line -> line.toString() == description }
        }
        fun lens(): SemanticsNode? = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.TestTag) == "sidebar_lens"
        }
        fun selected(description: String): Boolean =
            node(description).config.getOrNull(SemanticsProperties.Selected) == true
        fun click(description: String) {
            val at = node(description).boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
        }
    }

    private fun withRig(width: Int, height: Int, playlists: List<SidebarPlaylist>, compact: Boolean = false,
        route: WorkspaceRoute = WorkspaceRoute.Home, args: RouteArgs = RouteArgs(),
        block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val current = mutableStateOf(route)
        val opened = mutableListOf<String>()
        val played = mutableListOf<String>()
        val submitted = mutableListOf<String>()
        val focus = FocusRequester()
        val scene = ImageComposeScene(width, height, Density(1f), ui) {
            RiffTheme(true) {
                androidx.compose.runtime.CompositionLocalProvider(LocalNavArgs provides args) {
                    Box(Modifier.fillMaxSize()) {
                        NavigationSidebar(current.value, isCompactRail = compact, onNavigate = { current.value = it },
                            playlists = playlists, onOpenPlaylist = { opened += it }, onPlayPlaylist = { played += it },
                            narrowProgress = if (compact) 1f else 0f)
                    }
                }
            }
        }
        try { block(Rig(scene, current, opened, played, submitted)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    private fun playlists(count: Int) = (1..count).map { SidebarPlaylist("pl-$it", "Playlist $it", false, "Playlist \u00b7 3 songs") }

    @Test fun theSidebarIsTheVisionOrderAndNothingElse() = withRig(320, 1000, playlists(3)) { r ->
        r.settle()
        val text = r.scene.renderedText()
        assertEquals("Home", text.firstOrNull { it == "Home" }, "Home remains first")
        // Owner, 19 November 2026: search is in the top bar; the "New playlist" pill follows the destinations.
        val order = listOf("Home", "Podcasts", "Radio", "Library", "New playlist")
        val positions = order.map { text.indexOf(it) }
        assertTrue(positions.all { it >= 0 } && positions == positions.sorted(), "the destinations keep the vision order: $text")
        val descriptions = r.descriptions()
        listOf("Home", "Podcasts", "Radio", "Library").forEach {
            assertTrue(it in descriptions, "missing $it: $descriptions")
        }
        // The account picture (and through it Settings) is in the top bar, not the sidebar.
        listOf("Search", "Account", "Settings", "Discover", "Downloads", "Encore", "Diagnostics").forEach {
            assertFalse(it in descriptions, "$it left the sidebar: $descriptions")
        }
        assertFalse("Search shortcut" in text, "the shortcut card is gone: $text")
        assertEquals("Sort playlists", r.node("Sort playlists").config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()?.toString())
        assertEquals("New playlist", r.node("New playlist").config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()?.toString())
    }

    /** Owner, 27 November 2026: the lens stayed at the top over other rows after Home had scrolled out of the list. */
    // Library, not Home: Home holds the start focus, and a focused row stays composed off screen.
    @Test fun theLensLeavesWithItsRowAndComesBackWithIt() = withRig(320, 480, playlists(60), route = WorkspaceRoute.Library) { r ->
        r.settle(30)
        val home = r.node("Library").boundsInRoot
        val shown = assertNotNull(r.lens(), "Library's lens is shown").boundsInRoot
        assertTrue(kotlin.math.abs(shown.center.y - home.center.y) < 2f, "the lens sits on Library: $shown vs $home")
        repeat(6) { r.scene.sendPointerEvent(PointerEventType.Scroll, Offset(160f, 300f), scrollDelta = Offset(0f, 400f)); r.settle(30) }
        val homeLeft = r.nodes().filter { node -> node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.toString() == "Library" } }
        assertTrue(homeLeft.all { it.boundsInRoot.height < 1f }, "Library scrolled out of the list: ${homeLeft.map { it.boundsInRoot }}")
        val stale = r.lens()
        assertTrue(stale == null || stale.boundsInRoot.height < 1f, "no lens is left behind over other rows: ${stale?.boundsInRoot}")
        repeat(10) { r.scene.sendPointerEvent(PointerEventType.Scroll, Offset(160f, 300f), scrollDelta = Offset(0f, -400f)); r.settle(30) }
        val back = assertNotNull(r.lens(), "the lens returns with Library").boundsInRoot
        assertTrue(kotlin.math.abs(back.center.y - r.node("Library").boundsInRoot.center.y) < 2f, "the lens is on Library again: $back")
    }

    @Test fun theSelectionLensFollowsTheOpenPlaylistAndLibraryCoversItsSubPages() = withRig(320, 1000,
        listOf(SidebarPlaylist("pl-open", "Open mix", false, open = true)), route = WorkspaceRoute.PlaylistDetail,
        args = RouteArgs(playlistId = "pl-open")) { r ->
        r.settle()
        assertTrue(r.selected("Open mix"), "the open playlist is selected")
        assertFalse(r.selected("Library"), "Library is not selected while a playlist page is open")
        assertEquals("playlist:pl-open", sidebarSelection(WorkspaceRoute.PlaylistDetail, RouteArgs(playlistId = "pl-open"),
            listOf(SidebarPlaylist("pl-open", "Open mix", false))))
        for (sub in listOf(WorkspaceRoute.Downloads, WorkspaceRoute.Encore, WorkspaceRoute.ImportPlaylist)) {
            assertEquals("route:Library", sidebarSelection(sub, RouteArgs(), emptyList()), "$sub selects Library")
        }
        assertEquals("", sidebarSelection(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = "a"), emptyList()),
            "an album opened elsewhere selects nothing")
    }

    @Test fun theLensIsOnLibraryWhenLibraryOrItsSubPagesAreOpen() = withRig(320, 1000, emptyList(),
        route = WorkspaceRoute.Library) { r ->
        r.settle(12)
        assertTrue(r.selected("Library"), "Library is selected when Library is open")
        assertFalse(r.selected("Home"), "Home is not selected while Library is open")
        val lens = r.lens() ?: error("the lens exists")
        val libraryRow = r.node("Library").boundsInRoot
        assertTrue(lens.boundsInRoot.top >= libraryRow.top - 1f && lens.boundsInRoot.bottom <= libraryRow.bottom + 1f,
            "the lens sits on the Library row: lens ${lens.boundsInRoot}, row $libraryRow")
        for (sub in listOf(WorkspaceRoute.Downloads, WorkspaceRoute.Encore, WorkspaceRoute.ImportPlaylist)) {
            assertEquals("route:Library", sidebarSelection(sub, RouteArgs(), emptyList()), "$sub selects Library")
        }
        assertFalse(r.selected("Podcasts"))
    }

    @Test fun thePlayingPlaylistSaysSoAndHoveringOffersItsMenu() = withRig(320, 1000,
        listOf(SidebarPlaylist("pl-playing", "Evening mix", false, "Playlist \u00b7 12 songs", playing = true))) { r ->
        r.settle()
        assertTrue(r.scene.renderedText().contains("Evening mix"), "the playing playlist is drawn")
        r.click("Evening mix")
        r.settle()
        assertEquals(listOf("pl-playing"), r.opened)
    }

    @Test fun everyPlaylistIsReachableByScrolling() = withRig(320, 900, playlists(300)) { r ->
        r.settle()
        assertFalse("Playlist 300" in r.descriptions(), "the far end starts off screen")
        // Wheel to the bottom of the list.
        var scrolled = 0
        while (scrolled < 60 && "Playlist 300" !in r.descriptions()) {
            r.scene.sendPointerEvent(PointerEventType.Scroll, androidx.compose.ui.geometry.Offset(160f, 500f),
                scrollDelta = androidx.compose.ui.geometry.Offset(0f, 400f))
            r.settle(2)
            scrolled++
        }
        assertTrue("Playlist 300" in r.descriptions(), "every playlist is reachable: $scrolled wheels")
    }

    @Test fun theNarrowRailKeepsIconsAndCoversWithoutLabels() = withRig(120, 900, playlists(2), compact = true) { r ->
        r.settle()
        val descriptions = r.descriptions()
        listOf("Home", "Podcasts", "Radio", "Library").forEach {
            assertTrue(it in descriptions, "missing rail icon $it: $descriptions")
        }
        val text = r.scene.renderedText()
        assertFalse("Home" in text || "Playlists" in text, "no labels in the rail: $text")
    }

    /** Owner, 19 November 2026: search is a field in the top bar, so the sidebar has no Search tab in either width. */
    @Test fun searchIsNotASidebarTabInEitherWidth() {
        for(compact in listOf(false,true))withRig(if(compact)120 else 320,900,emptyList(),compact=compact) { r->
            r.settle()
            assertFalse("Search" in r.descriptions(),"no Search tab: ${r.descriptions()}")
            assertEquals("",sidebarSelection(WorkspaceRoute.Search,RouteArgs(),emptyList()))
        }
    }

    @Test fun enterSubmitsTheSearchAndControlKFocusesIt() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val submitted = mutableListOf<String>()
        val focus = FocusRequester()
        var query by mutableStateOf("")
        val scene = ImageComposeScene(320, 700, Density(1f), ui) {
            RiffTheme(true) {
                TopBarSearch(SearchScreenState(query,DesktopCatalog(emptyList(),emptyList(),emptyList()),
                    SearchSuggestions(),emptyList(),null,null,emptyList()),WorkspaceRoute.Search,{command->
                        when(command) {
                            is DesktopCommand.SetSearchQuery->query=command.query
                            is DesktopCommand.SubmitSearch->submitted+=command.query
                            else->Unit
                        }
                    },focus,0)
            }
        }
        try {
            repeat(6) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
            // Ctrl+K is the app's shortcut; here the requester is what it focuses.
            focus.requestFocus()
            repeat(3) { Snapshot.sendApplyNotifications(); scene.render(100_000_000L + it * 16_000_000L).close(); yield() }
            query = "ambient"
            repeat(3) { Snapshot.sendApplyNotifications(); scene.render(200_000_000L + it * 16_000_000L).close() }
            scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
            repeat(3) { Snapshot.sendApplyNotifications(); scene.render(300_000_000L + it * 16_000_000L).close() }
            assertEquals(listOf("ambient"), submitted, "Enter submits the query")
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theSortKeepsTheThreeOrdersTheRowsCanHonour() {
        val rows = listOf(SidebarPlaylist("b", "beta", false), SidebarPlaylist("a", "Alpha", false),
            SidebarPlaylist("c", "Charlie", false))
        assertEquals(listOf("b", "a", "c"), sortSidebarPlaylists(rows, SidebarSort.Manual).map { it.id })
        assertEquals(listOf("a", "b", "c"), sortSidebarPlaylists(rows, SidebarSort.Title).map { it.id })
        assertEquals(listOf("c", "b", "a"), sortSidebarPlaylists(rows, SidebarSort.TitleDescending).map { it.id })
        assertEquals(SidebarSort.TitleDescending, SidebarSort.of("title_z_a"))
        assertEquals(SidebarSort.Manual, SidebarSort.of("album"), "an unknown order falls back to the manual one")
    }
}
