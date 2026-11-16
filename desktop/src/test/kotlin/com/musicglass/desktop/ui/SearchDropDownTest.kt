@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Recovery R4.12 (G21, M52): the search drop-down. Typing shows the top result, suggestions and matching past searches;
 * the arrow fills the box without searching; the close removes one past search; arrows and Enter walk the rows; Esc
 * closes and a second Esc clears. Offscreen; no window.
 */
class SearchDropDownTest {
    private val top = ProviderHomeCard("Dua Lipa", "Artist", null, browseId = "UC-dua", kind = CatalogKind.Artist)
    private val suggestions = SearchSuggestions(listOf("dua lipa levitating", "dua saleh"), emptyList())
    private val history = listOf("dua old", "cinnamon girl")

    private class Rig(val scene: ImageComposeScene) {
        private var frame = 0L
        suspend fun settle(frames: Int = 16) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun text(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == label }
        }
        fun described(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.toString() == label }
        }
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
        fun move(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Move, node.boundsInRoot.center)
        }
        suspend fun key(key: Key) {
            scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
            settle(6)
        }
    }

    private fun withSidebar(queryStart: String = "", recentStart: List<String> = history,
        block: suspend (Rig, androidx.compose.runtime.MutableState<String>, MutableList<String>, MutableList<String>) -> Unit) =
        withOffscreenUi { ui ->
            assertTrue(java.awt.Window.getWindows().isEmpty())
            val query = mutableStateOf(queryStart)
            val submitted = mutableListOf<String>()
            val removed = mutableListOf<String>()
            val opened = mutableListOf<String>()
            val focus = FocusRequester()
            val latestHistory = mutableStateOf(recentStart)
            val scene = ImageComposeScene(1100, 800, Density(1f), ui) {
                RiffTheme(true) {
                    CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                        NavigationSidebar(WorkspaceRoute.Home, false, {}, Modifier.width(280.dp).height(800.dp),
                            searchQuery = query.value, onSearchQuery = { query.value = it },
                            onSubmitSearch = { submitted += it }, searchFocus = focus,
                            searchSuggestions = suggestions, searchTopResult = top,
                            recentSearches = latestHistory.value, onRemoveRecentSearch = {
                                removed += it
                                latestHistory.value = latestHistory.value.filterNot { entry -> entry == it }
                            }, onOpenSearchResult = { opened += "open:${it.title}" },
                            onPlaySearchResult = { opened += "play:${it.title}" })
                    }
                }
            }
            val rig = Rig(scene)
            try {
                rig.settle()
                // Focus the box directly: a typed query hides the placeholder node.
                focus.requestFocus()
                rig.settle()
                block(rig, query, submitted, removed)
            } finally { scene.close() }
            assertTrue(java.awt.Window.getWindows().isEmpty())
        }

    @Test fun typingShowsTheTopResultSuggestionsAndMatchingHistory() = withSidebar(queryStart = "dua") { r, _, _, _ ->
        r.settle()
        assertNotNull(r.text("Dua Lipa"), "the top result: ${r.scene.renderedText()}")
        assertNotNull(r.text("dua lipa levitating"), "a suggestion")
        assertNotNull(r.described("Put \"dua lipa levitating\" in the search box"), "the suggestion's arrow")
        assertNotNull(r.text("dua old"), "a matching past search")
        assertTrue(r.text("cinnamon girl") == null, "a past search that does not match is hidden")
    }

    @Test fun theArrowFillsTheBoxWithoutSearching() = withSidebar(queryStart = "dua") { r, query, _, _ ->
        r.settle()
        val arrow = r.described("Put \"dua lipa levitating\" in the search box") ?: error("the arrow")
        r.click(arrow)
        r.settle()
        assertEquals("dua lipa levitating", query.value, "the suggestion is in the box")
    }

    @Test fun theCloseRemovesOnePastSearch() = withSidebar(queryStart = "") { r, _, _, removed ->
        r.settle()
        val row = r.text("cinnamon girl") ?: error("the history row: ${r.scene.renderedText()}")
        r.move(row)
        r.settle()
        val close = r.described("Remove \"cinnamon girl\" from past searches") ?: error("the remove button")
        r.click(close)
        r.settle()
        assertEquals(listOf("cinnamon girl"), removed)
        assertTrue(r.text("cinnamon girl") == null, "the removed search is gone")
    }

    @Test fun downDownEnterActivatesTheSecondRow() = withSidebar(queryStart = "dua") { r, _, submitted, _ ->
        r.settle()
        r.key(Key.DirectionDown)
        r.key(Key.DirectionDown)
        r.key(Key.Enter)
        assertEquals(listOf("dua lipa levitating"), submitted, "the second row (the first suggestion) searches")
    }

    @Test fun escapeClosesAndASecondEscapeClears() = withSidebar(queryStart = "dua") { r, query, _, _ ->
        r.settle()
        r.key(Key.Escape)
        assertTrue(r.text("dua lipa levitating") == null, "the panel closed")
        assertEquals("dua", query.value, "the box keeps its text")
        r.key(Key.Escape)
        assertEquals("", query.value, "a second Escape clears the box")
    }

    @Test fun thePanelIsNeverUnderThePlayerBar() = withSidebar(queryStart = "dua",
        recentStart = listOf("dua one", "dua two", "dua three", "dua four")) { r, _, _, _ ->
        r.settle()
        val pane = r.nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.PaneTitle) == "Search suggestions" }
            ?: error("the drop-down pane exists")
        val limit = 800f - with(Density(1f)) { RiffDesktop.dockHeight.toPx() }
        assertTrue(pane.boundsInRoot.bottom <= limit + 1f,
            "the drop-down ends above the player bar: ${pane.boundsInRoot} vs $limit")
    }
}
