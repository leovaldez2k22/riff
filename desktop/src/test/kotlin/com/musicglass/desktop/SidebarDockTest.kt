@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.yield

/** T1.4 (redesign v2): verifies RiffRail and RiffSearchButton geometry at 1920x1080 and compact height < 640 dp. */
class SidebarDockTest {
    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
    }

    private fun tagged(scene: ImageComposeScene, tag: String): SemanticsNode =
        nodes(scene).first { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

    @Test fun onlyCoverPagesRunUnderTheDock() {
        assertEquals(
            setOf(
                WorkspaceRoute.AlbumDetail,
                WorkspaceRoute.PlaylistDetail,
                WorkspaceRoute.ArtistDetail,
                WorkspaceRoute.Downloads,
                WorkspaceRoute.Radio,
                WorkspaceRoute.Encore,
                WorkspaceRoute.VideoPlayer,
            ),
            FULL_BLEED_ROUTES,
        )
        val ready = com.musicglass.data.PageState.Ready(emptyList<ProviderHomeCard>())
        for (id in listOf("UCartist", "MPREalbum", "VLplaylist"))
            assertTrue(runsUnderDock(WorkspaceRoute.Discover, DesktopCommand.BrowseProvider(id), ready), id)
        assertFalse(runsUnderDock(WorkspaceRoute.Discover, DesktopCommand.BrowseProvider(query = "music"), ready), "a search page")
        assertFalse(runsUnderDock(WorkspaceRoute.Discover, DesktopCommand.BrowseProvider("UCartist"),
            com.musicglass.data.PageState.Loading), "a page still loading keeps the plain frame")
        assertFalse(runsUnderDock(WorkspaceRoute.Home, DesktopCommand.BrowseProvider("UCartist"), ready))
    }

    @Test fun theDockIsItsOwnGlassRoleWithAFilmAndARoundedEdge() {
        val spec = RiffGlassRoles.of(RiffGlassRole.Dock)
        assertEquals(RiffSidebar.dockCorner, spec.corner)
        assertEquals(RiffSidebar.DOCK_TINT_ALPHA, spec.tintAlpha)
        assertTrue(spec.lensScale > 0f, "the rim bends at Full")
    }

    @Test fun railAndSearchButtonMatchShellCssGeometryAt1920x1080() = withOffscreenUi { ui ->
        val scene = ImageComposeScene(1920, 1080, Density(1f), ui) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) {
                    RiffRailAndSearch(activeSection = RailSection.Home, onNavigate = {}, readsPage = false)
                }
            }
        }
        try {
            repeat(6) { Snapshot.sendApplyNotifications(); yield(); scene.render(it * 16_666_667L).close() }
            val rail = tagged(scene, "riff_rail").boundsInRoot
            val search = tagged(scene, "rail_search").boundsInRoot
            // shell.css: .rail left 24, width 76, height 286, top = (1080 - 286)/2 - 42 = 355.
            assertTrue(abs(rail.left - 24f) <= 1f, "rail left: $rail")
            assertTrue(abs(rail.width - 76f) <= 1f, "rail width: $rail")
            assertTrue(abs(rail.top - 355f) <= 1f, "rail top: $rail")
            assertTrue(abs(rail.height - 286f) <= 1f, "rail height: $rail")
            // shell.css: .searchbtn left 24, size 76x76, top = 540 + 118 = 658.
            assertTrue(abs(search.left - 24f) <= 1f, "search left: $search")
            assertTrue(abs(search.width - 76f) <= 1f, "search width: $search")
            assertTrue(abs(search.height - 76f) <= 1f, "search height: $search")
            assertTrue(abs(search.top - 658f) <= 1f, "search top: $search")
        } finally {
            scene.close()
        }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun searchButtonMovesEightDpBelowRailWhenWindowUnder640High() = withOffscreenUi { ui ->
        val scene = ImageComposeScene(800, 600, Density(1f), ui) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) {
                    RiffRailAndSearch(activeSection = RailSection.Home, onNavigate = {}, readsPage = false)
                }
            }
        }
        try {
            repeat(6) { Snapshot.sendApplyNotifications(); yield(); scene.render(it * 16_666_667L).close() }
            val rail = tagged(scene, "riff_rail").boundsInRoot
            val search = tagged(scene, "rail_search").boundsInRoot
            val gap = search.top - rail.bottom
            assertTrue(abs(gap - 8f) <= 1f, "Expected 8 dp gap under 640 height, got $gap ($rail vs $search)")
        } finally {
            scene.close()
        }
    }
}
