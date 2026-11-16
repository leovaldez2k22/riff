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
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Recovery R4.14: Library's persistent chip row under the page title. The chips are the phone's, not the old tabs, and
 * switching one never drills down or shows Back. Offscreen; no window, provider or account.
 */
class LibraryTabsTest {
    private val playlists = listOf(PlaylistItem("pl-one", "Morning mix", "A local playlist", RiffColors.pink, FixtureTracks.all))
    private val catalog = DesktopCatalog(FixtureTracks.all, emptyList(), playlists)

    private val table = object : LibraryPageSource {
        override val revisions = MutableStateFlow(0L)
        override fun identities(sort: TrackSort, descending: Boolean) = FixtureTracks.all.map { it.id }
        override fun page(sort: TrackSort, descending: Boolean, offset: Int, limit: Int) =
            FixtureTracks.all.drop(offset).take(limit).map { LibraryTableRecord(it, 0L) }
        override fun tracks(ids: List<String>) = FixtureTracks.all.filter { it.id in ids }
    }

    private fun state() = LibraryScreenState(catalog, emptyList(), null, table, null,
        AccountLibraryView(owner = null, pages = emptyMap()), accountAvailable = false)

    private class Rig(val scene: ImageComposeScene, val state: MutableState<LibraryScreenState>) {
        private var frame = 0L
        suspend fun settle() { repeat(14) { Snapshot.sendApplyNotifications(); scene.render(++frame * 16_666_667).close(); delay(5) } }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun textNode(value: String): SemanticsNode? = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == value }
        }
        fun click(node: SemanticsNode) {
            val at = node.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
        }
        suspend fun clickChip(label: String) { click(textNode(label) ?: error("chip $label: ${scene.renderedText()}")); settle() }
        fun text() = scene.renderedText()
    }

    private fun withRig(block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val state = mutableStateOf(state())
        val scene = ImageComposeScene(1200, 800, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(state.value, {}, {}, modifier = Modifier.fillMaxSize()) }
        }
        val rig = Rig(scene, state)
        try { block(rig) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theChipsAreThePhonesInItsOrder() = withRig { r ->
        r.settle()
        assertEquals(libraryChips, listOf("All", "Songs", "Liked songs", "Playlists", "Albums", "Artists", "Podcasts", "History"))
        val visible = libraryChips.mapNotNull { label -> r.textNode(label)?.let { label to it } }
        assertTrue(visible.size >= 6, "the chips are drawn: ${r.text()}")
        visible.zipWithNext().forEach { (a, b) ->
            assertTrue(a.second.boundsInRoot.left < b.second.boundsInRoot.left, "${a.first} before ${b.first}")
            assertTrue(abs(a.second.boundsInRoot.top - b.second.boundsInRoot.top) <= 1f, "${a.first} and ${b.first} share one row")
        }
        assertFalse(r.text().contains("Account"), "the old Account tab is gone: ${r.text()}")
    }

    @Test fun choosingSongsShowsTheTableAndTheChipsStay() = withRig { r ->
        r.settle()
        r.clickChip("Songs")
        val text = r.text()
        assertTrue(text.any { "songs" in it }, "the Songs table is shown: $text")
        assertTrue("Playlists" in text && "Liked songs" in text, "the chips stay visible: $text")
        assertFalse(text.any { it.contains("Back to collections") }, "no Back control: $text")
    }

    @Test fun noChipEverShowsABackControl() = withRig { r ->
        r.settle()
        for (chip in listOf("Songs", "Liked songs", "Playlists", "Albums", "Artists", "Podcasts", "History", "All")) {
            r.clickChip(chip)
            assertFalse(r.text().any { it.contains("Back to collections") }, "$chip has no Back control")
        }
    }

    @Test fun theChipRowScrollsRatherThanWrappingAtNineHundredPixels() = withOffscreenUi { ui ->
        val screen = mutableStateOf(state())
        val scene = ImageComposeScene(900, 700, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(screen.value, {}, {}, modifier = Modifier.fillMaxSize()) }
        }
        val rig = Rig(scene, screen)
        try {
            rig.settle()
            val tops = libraryChips.mapNotNull { rig.textNode(it)?.boundsInRoot?.top }.distinct()
            assertTrue(tops.size <= 1, "the chips stay on one row: $tops")
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
