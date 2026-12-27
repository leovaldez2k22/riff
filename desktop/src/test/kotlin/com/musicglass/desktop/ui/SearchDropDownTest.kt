@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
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
import kotlin.test.assertTrue

/**
 * Recovery R4.12 (G21, M52): the search drop-down. Typing shows the top result, suggestions and matching past searches;
 * the arrow fills the box without searching; the close removes one past search; arrows and Enter walk the rows; Esc
 * closes and a second Esc clears. Offscreen; no window.
 */
class SearchDropDownTest {
    private val top = ProviderHomeCard("Dua Lipa", "Artist", null, browseId = "UC-dua", kind = CatalogKind.Artist)
    private val suggestions = SearchSuggestions(listOf("dua lipa levitating", "dua saleh"), emptyList())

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

    @Test fun searchPageKeepsFieldFocusedAcrossFirstLetterSuggestionsAndClearing() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val query = mutableStateOf("")
        val sug = mutableStateOf(SearchSuggestions(emptyList(), emptyList()))
        val cards = mutableStateOf<List<ProviderHomeCard>>(emptyList())
        val focus = FocusRequester()
        val scene = ImageComposeScene(1280, 860, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    SearchPage(
                        state = SearchScreenState(
                            query = query.value,
                            catalog = LocalDesktopCatalog.current,
                            suggestions = sug.value,
                            recent = listOf("dua lipa"),
                            status = null,
                            top = if (cards.value.isNotEmpty()) top else null,
                            cards = cards.value,
                            mode = SearchMode.Catalog,
                        ),
                        dispatch = { cmd ->
                            if (cmd is DesktopCommand.SetSearchQuery) {
                                query.value = cmd.query
                                sug.value = if (cmd.query.isNotEmpty()) suggestions else SearchSuggestions(emptyList(), emptyList())
                                if (cmd.query.isEmpty()) cards.value = emptyList()
                            }
                        },
                        searchFocus = focus,
                    )
                }
            }
        }
        val r = Rig(scene)
        try {
            r.settle()
            focus.requestFocus()
            r.settle()
            fun fieldNode() = r.nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.EditableText) != null }
            assertEquals(true, fieldNode()?.config?.getOrNull(SemanticsProperties.Focused), "field starts focused")
            val setText = fieldNode()!!.config[androidx.compose.ui.semantics.SemanticsActions.SetText].action!!
            // Typing the first letter opens suggestions & scrim — the persistent field must keep focus.
            assertTrue(setText.invoke(androidx.compose.ui.text.AnnotatedString("d")))
            r.settle()
            assertEquals("d", query.value)
            assertEquals(true, fieldNode()?.config?.getOrNull(SemanticsProperties.Focused), "field stays focused after typing first letter")
            // Results arriving switches body from SearchLanding to SearchStage — field stays mounted & focused.
            cards.value = listOf(top)
            r.settle()
            assertEquals(true, fieldNode()?.config?.getOrNull(SemanticsProperties.Focused), "field stays focused when results arrive")
            // Clearing all words back to empty returns to SearchLanding — field still stays focused.
            val setText2 = fieldNode()!!.config[androidx.compose.ui.semantics.SemanticsActions.SetText].action!!
            assertTrue(setText2.invoke(androidx.compose.ui.text.AnnotatedString("")))
            r.settle()
            assertEquals("", query.value)
            assertEquals(true, fieldNode()?.config?.getOrNull(SemanticsProperties.Focused), "field stays focused after clearing all words")
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    /** 28 December 2026: "See all" beside Moods & genres led to a page that said "Nothing here yet". */
    @Test fun everyMoodOpensWhereTheyStand() = withOffscreenUi { ui ->
        val said = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1280, 2400, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    SearchPage(
                        state = SearchScreenState(query = "", catalog = LocalDesktopCatalog.current, suggestions = SearchSuggestions(emptyList(), emptyList()),
                            recent = emptyList(), status = null, top = null, cards = emptyList(), mode = SearchMode.Catalog,
                            exploreMoods = (1..40).map { ExploreMoodTile(title = "Mood $it", browseId = "FEmood$it", params = null, kind = "mood") }),
                        dispatch = { said += it }, searchFocus = FocusRequester(), focusGeneration = 0,
                    )
                }
            }
        }
        val r = Rig(scene)
        try {
            r.settle()
            fun tiles() = r.nodes().count { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("mood:") == true }
            suspend fun press(tag: String) { r.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == tag }.config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!(); r.settle() }
            assertEquals(12, tiles())
            press("search_see_all:Moods & genres"); assertEquals(40, tiles())
            press("moods_fewer"); assertEquals(12, tiles())
            assertTrue(said.none { it is DesktopCommand.OpenSeeAll })
        } finally { scene.close() }
    }
    /** Ctrl+K on a scrolled page must bring the floating field back into view, never focus it off-screen. */
    @Test fun ctrlKOnAScrolledPageBringsTheFieldBackIntoView() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val focus = FocusRequester()
        val generation = mutableStateOf(0)
        val moods = (1..12).map { ExploreMoodTile(title = "Mood $it", browseId = "FEmood$it", params = null, kind = "mood") }
        val releases = (1..8).map { ProviderHomeCard("Album $it", "Artist", null, browseId = "MPREb$it", kind = CatalogKind.Album) }
        val scene = ImageComposeScene(1280, 600, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    SearchPage(
                        state = SearchScreenState(
                            query = "",
                            catalog = LocalDesktopCatalog.current,
                            suggestions = SearchSuggestions(emptyList(), emptyList()),
                            recent = (1..6).map { "past $it" },
                            status = null,
                            top = null,
                            cards = emptyList(),
                            mode = SearchMode.Catalog,
                            exploreMoods = moods,
                            newReleases = releases,
                        ),
                        dispatch = {},
                        searchFocus = focus,
                        focusGeneration = generation.value,
                    )
                }
            }
        }
        val r = Rig(scene)
        try {
            r.settle()
            fun fieldNode() = r.nodes().first { it.config.getOrNull(SemanticsProperties.EditableText) != null }
            val restingTop = fieldNode().boundsInRoot.top
            repeat(12) {
                scene.sendPointerEvent(PointerEventType.Scroll, androidx.compose.ui.geometry.Offset(640f, 450f),
                    scrollDelta = androidx.compose.ui.geometry.Offset(0f, 3f))
                r.settle(4)
            }
            r.settle(40)
            assertTrue(fieldNode().boundsInRoot.bottom <= 0f, "precondition: the page scrolled the field away (${fieldNode().boundsInRoot})")
            generation.value = 1
            r.settle(40)
            assertEquals(true, fieldNode().config.getOrNull(SemanticsProperties.Focused), "Ctrl+K focuses the field")
            assertEquals(restingTop, fieldNode().boundsInRoot.top, 1f, "the focused field is back where it rests")
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
