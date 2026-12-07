package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.yield

/**
 * T1.4 (redesign v2): playlists left the sidebar for Library (G6), so the rail has no scroll list;
 * changing destinations keeps the rail and Search button fixed at the exact same coordinates.
 */
class SidebarScrollTest {
    @Test fun navigatingKeepsTheRailFixedInPlace() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val section = mutableStateOf<RailSection?>(RailSection.Home)
        val scene = ImageComposeScene(1280, 800, Density(1f), ui) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) {
                    RiffRailAndSearch(activeSection = section.value, onNavigate = {}, readsPage = false)
                }
            }
        }
        try {
            var frame = 0L
            suspend fun settle() { repeat(8) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667L).close() } }
            fun bounds(tag: String): androidx.compose.ui.geometry.Rect {
                fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
                return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
                    .first { it.config.getOrNull(SemanticsProperties.TestTag) == tag }.boundsInRoot
            }
            settle()
            val railBefore = bounds("riff_rail")
            val searchBefore = bounds("rail_search")
            for (next in listOf(RailSection.Podcasts, RailSection.Radio, RailSection.Library, RailSection.Search, null, RailSection.Home)) {
                section.value = next
                settle()
                assertEquals(railBefore, bounds("riff_rail"), "rail stayed fixed on $next")
                assertEquals(searchBefore, bounds("rail_search"), "search button stayed fixed on $next")
            }
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
