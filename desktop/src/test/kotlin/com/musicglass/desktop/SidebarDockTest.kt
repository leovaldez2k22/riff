@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Owner, 20 November 2026: the sidebar as a floating liquid-glass dock (concept B) with its own collapse button. */
class SidebarDockTest {
    @Test fun theButtonCollapsesToTheRailAndReturnsToTheLastWideWidth() {
        assertEquals(WorkspaceLayoutCalculator.RAIL_WIDTH.dp, dockToggleWidth(collapsed = false, lastWide = 260.dp))
        assertEquals(260.dp, dockToggleWidth(collapsed = true, lastWide = 260.dp), "back to the width the owner dragged")
        assertEquals(WorkspaceLayoutCalculator.SIDEBAR_DEFAULT_WIDTH.dp, dockToggleWidth(collapsed = true, lastWide = 72.dp),
            "a rail since launch opens at the default width")
        // The widths the button asks for land on the right side of the calculator's own rail rule.
        assertTrue(WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, InspectorTab.entries.first(), dockToggleWidth(false, 260.dp)).isCompactRail)
        assertFalse(WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, InspectorTab.entries.first(), dockToggleWidth(true, 72.dp)).isCompactRail)
    }

    @Test fun onlyCoverPagesRunUnderTheDock() {
        assertEquals(setOf(WorkspaceRoute.AlbumDetail, WorkspaceRoute.PlaylistDetail, WorkspaceRoute.ArtistDetail), FULL_BLEED_ROUTES)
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

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
    }
    private fun named(scene: ImageComposeScene, name: String) = nodes(scene).firstOrNull {
        it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { line -> line == name }
    }

    @Test fun theDockShowsTheRightButtonForEachStateAndNoneOnANarrowWindow() = withOffscreenUi { ui ->
        for ((compact, label) in listOf(false to "Collapse sidebar", true to "Expand sidebar")) {
            var toggled = 0
            val offer = mutableStateOf(true)
            val scene = ImageComposeScene(if (compact) 120 else 320, 800, Density(1f), ui) {
                RiffTheme(true) {
                    CompositionLocalProvider(LocalNavArgs provides RouteArgs()) {
                        Box(Modifier.fillMaxSize()) {
                            NavigationSidebar(WorkspaceRoute.Home, isCompactRail = compact, onNavigate = {},
                                narrowProgress = if (compact) 1f else 0f,
                                onToggleCollapse = if (offer.value) ({ toggled++ }) else null)
                        }
                    }
                }
            }
            try {
                var frame = 0L
                suspend fun settle() = repeat(8) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
                settle()
                assertTrue(nodes(scene).any { it.config.getOrNull(SemanticsProperties.TestTag) == "sidebar_dock" })
                val button = named(scene, label) ?: error("no $label button")
                val at = button.boundsInRoot.center
                scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
                scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
                settle()
                assertEquals(1, toggled, label)
                offer.value = false
                settle()
                assertEquals(null, named(scene, label), "a narrow window is always the rail, so it offers no button")
            } finally { scene.close() }
        }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
