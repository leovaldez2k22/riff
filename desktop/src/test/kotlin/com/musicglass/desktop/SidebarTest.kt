@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.yield

/**
 * T1.4 (redesign v2): the floating glass rail holds Home, Podcasts, Radio, Library in order,
 * with Search as its own round glass button underneath. No sidebar playlists, account or settings entries.
 */
class SidebarTest {
    private class Rig(
        val scene: ImageComposeScene,
        val section: androidx.compose.runtime.MutableState<RailSection?>,
        val navigated: MutableList<WorkspaceRoute>,
    ) {
        private var frame = 0L
        suspend fun settle(frames: Int = 10) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        fun descriptions() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.map { it.toString() }
        fun node(description: String): SemanticsNode = nodes().first {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { line -> line.toString() == description }
        }
        fun lens(): SemanticsNode? = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.TestTag) == "rail_lens"
        }
        fun selected(description: String): Boolean =
            node(description).config.getOrNull(SemanticsProperties.Selected) == true
        fun click(description: String) {
            val at = node(description).boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
        }
    }

    private fun withRig(
        width: Int = 1920,
        height: Int = 1080,
        initial: RailSection? = RailSection.Home,
        block: suspend (Rig) -> Unit,
    ) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val section = mutableStateOf(initial)
        val navigated = mutableListOf<WorkspaceRoute>()
        val scene = ImageComposeScene(width, height, Density(1f), ui) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) {
                    RiffRailAndSearch(
                        activeSection = section.value,
                        onNavigate = { route ->
                            navigated += route
                            section.value = topLevelRailSection(route)
                        },
                        readsPage = false,
                    )
                }
            }
        }
        try { block(Rig(scene, section, navigated)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theRailHasTheLockedOrderAndSeparateSearchButton() = withRig { r ->
        r.settle()
        val text = r.scene.renderedText()
        assertEquals(listOf("Home", "Podcasts", "Radio", "Library"), text, "exact four rail labels in locked order")
        val descriptions = r.descriptions()
        listOf("Home", "Podcasts", "Radio", "Library", "Search").forEach {
            assertTrue(it in descriptions, "missing $it: $descriptions")
        }
        listOf("Account", "Settings", "Discover", "Downloads", "Encore", "New playlist", "Sort playlists").forEach {
            assertFalse(it in descriptions, "$it must not live in the rail: $descriptions")
        }
    }

    @Test fun clickingTabsAndSearchNavigatesAndMovesTheSelectionLens() = withRig { r ->
        r.settle()
        assertTrue(r.selected("Home"))
        val homeBounds = r.node("Home").boundsInRoot
        val initialLens = assertNotNull(r.lens()).boundsInRoot
        assertTrue(abs(initialLens.center.y - homeBounds.center.y) <= 1f, "lens starts on Home")

        r.click("Library")
        r.settle()
        assertEquals(WorkspaceRoute.Library, r.navigated.last())
        assertTrue(r.selected("Library"))
        assertFalse(r.selected("Home"))
        val libraryBounds = r.node("Library").boundsInRoot
        val movedLens = assertNotNull(r.lens()).boundsInRoot
        assertTrue(abs(movedLens.center.y - libraryBounds.center.y) <= 1f, "lens moves to Library")

        r.click("Search")
        r.settle()
        assertEquals(WorkspaceRoute.Search, r.navigated.last())
        assertTrue(r.selected("Search"))
        assertNull(r.lens(), "no rail tab lens when Search is active")
    }

    @Test fun neutralPagesLightNeitherRailNorSearch() = withRig(initial = null) { r ->
        r.settle()
        assertNull(r.lens(), "neutral route draws no rail lens")
        listOf("Home", "Podcasts", "Radio", "Library", "Search").forEach {
            assertFalse(r.selected(it), "$it must be unselected on a neutral page")
        }
    }
}
