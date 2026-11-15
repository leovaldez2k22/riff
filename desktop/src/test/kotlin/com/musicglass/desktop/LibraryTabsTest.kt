package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.MutableState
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
import com.musicglass.data.PageState
import com.musicglass.data.TrackSort
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.math.roundToInt

/**
 * Recovery R3.6 (finding F1): Library is persistent tabs under a fixed header, not a drill-down with a Back control.
 * Offscreen; no window, provider or account.
 */
class LibraryTabsTest {
    private val playlists = listOf(PlaylistItem("pl-one", "Morning mix", "A local playlist", RiffColors.pink, FixtureTracks.all))
    private val catalog = DesktopCatalog(FixtureTracks.all, emptyList(), playlists)

    /** A page source over the fixture songs, so the Songs tab shows the real table. */
    private val table = object : LibraryPageSource {
        override val revisions = MutableStateFlow(0L)
        override fun identities(sort: TrackSort, descending: Boolean) = FixtureTracks.all.map { it.id }
        override fun page(sort: TrackSort, descending: Boolean, offset: Int, limit: Int) =
            FixtureTracks.all.drop(offset).take(limit).map { LibraryTableRecord(it, 0L) }
        override fun tracks(ids: List<String>) = FixtureTracks.all.filter { it.id in ids }
    }

    private fun state(available: Boolean) = LibraryScreenState(catalog, emptyList(), null, table, null,
        AccountLibraryView(owner = if (available) "account_test" else null,
            pages = mapOf(AccountLibraryKind.Playlists to PageState.Ready(listOf(
                ProviderHomeCard("Account mix", "Account playlist", null, browseId = "VLaccount", kind = CatalogKind.Playlist))))),
        accountAvailable = available)

    private class Rig(val scene: ImageComposeScene, val state: MutableState<LibraryScreenState>) {
        private var frame = 0L
        suspend fun settle() { repeat(10) { Snapshot.sendApplyNotifications(); scene.render(++frame * 16_666_667).close(); delay(5) } }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        fun tag(value: String): SemanticsNode = nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == value }
        fun click(node: SemanticsNode) {
            val at = node.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
        }
        suspend fun clickTab(index: Int) { click(tag("library_tabs_$index")); settle() }
        fun text() = scene.renderedText()
    }

    private fun withRig(available: Boolean, block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val state = mutableStateOf(state(available))
        val scene = ImageComposeScene(1200, 800, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(state.value, {}, {}, modifier = Modifier.fillMaxSize()) }
        }
        val rig = Rig(scene, state)
        try { block(rig) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    private fun labels(rig: Rig) = (0 until 6).mapNotNull { index ->
        rig.nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "library_tabs_$index" }
    }

    @Test fun theTabsArePlaylistsSongsAlbumsArtistsDownloadsAndAccountOnlyWhenAvailable() = withRig(available = false) { r ->
        r.settle()
        assertEquals(5, labels(r).size, "five local tabs: ${r.text()}")
        val heading = r.text()
        listOf("Playlists", "Songs", "Albums", "Artists", "Downloads").forEach { assertTrue(it in heading, "missing tab $it: $heading") }
        assertFalse("Account" in heading, "no Account tab while signed out: $heading")
    }

    @Test fun theAccountTabAppearsWhenTheAccountIsAvailable() = withRig(available = true) { r ->
        r.settle()
        assertEquals(6, labels(r).size, "six tabs with an account: ${r.text()}")
        assertTrue("Account" in r.text(), "the Account tab is offered: ${r.text()}")
    }

    @Test fun choosingSongsShowsTheTableAndTheTabsStay() = withRig(available = false) { r ->
        r.settle()
        r.clickTab(1)
        val text = r.text()
        assertTrue(text.any { "songs ·" in it }, "the Songs tab shows the table's count row: $text")
        assertTrue("Playlists" in text && "Downloads" in text, "the tab row stays visible above the content: $text")
        assertEquals(5, labels(r).size, "the tabs are still there after switching: $text")
        assertFalse(text.any { it.contains("Back to collections") }, "no Back control: $text")
    }

    @Test fun noTabEverShowsABackControl() = withRig(available = true) { r ->
        r.settle()
        repeat(6) { index ->
            r.clickTab(index)
            val text = r.text()
            assertFalse(text.any { it.contains("Back to collections") }, "tab $index has no Back control: $text")
            assertEquals(6, labels(r).size, "tab $index keeps the tab row: $text")
        }
    }

    @Test fun signOutOnTheAccountTabFallsBackToPlaylists() = withRig(available = true) { r ->
        r.settle()
        r.clickTab(5)
        assertTrue(r.text().any { it.contains("YouTube Music library") }, "the Account tab opened: ${r.text()}")
        r.state.value = state(false)
        r.settle()
        val text = r.text()
        assertEquals(5, labels(r).size, "the Account tab is gone: $text")
        assertFalse(text.any { it.contains("YouTube Music library") }, "the Account content is gone: $text")
        assertTrue("Morning mix" in text, "the Playlists tab is shown instead: $text")
    }

    /** The brief's stop-and-ask case: six tabs must fit one row at the narrow width, not wrap. */
    @Test fun sixTabsFitOneRowAtNineHundredPixels() = withOffscreenUi { ui ->
        val screen = mutableStateOf(state(true))
        val scene = ImageComposeScene(900, 700, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(screen.value, {}, {}, modifier = Modifier.fillMaxSize()) }
        }
        val rig = Rig(scene, screen)
        try {
            rig.settle()
            val tabs = labels(rig).sortedBy { it.boundsInRoot.left }
            assertEquals(6, tabs.size, "six tabs are drawn: ${rig.text()}")
            assertEquals(1, tabs.map { it.boundsInRoot.top.roundToInt() }.distinct().size, "the tabs share one row: ${tabs.map { it.boundsInRoot.top }}")
            tabs.zipWithNext().forEach { (left, right) ->
                assertTrue(left.boundsInRoot.right <= right.boundsInRoot.left + 1f, "tabs do not overlap: ${left.boundsInRoot} / ${right.boundsInRoot}")
            }
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
