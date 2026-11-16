package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.DownloadJob
import com.musicglass.data.PageState
import com.musicglass.data.TrackSort
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R4.14 (G27): Library's three shortcut cards - Downloads with its collage and count, On this PC with the local
 * song count, and Encore - and where each one goes. Offscreen.
 */
class LibraryShortcutsTest {
    private val catalog = DesktopCatalog(FixtureTracks.all, emptyList(),
        listOf(PlaylistItem("p", "Mix", "Local", RiffColors.pink, FixtureTracks.all)))
    private val downloads = FixtureTracks.all.take(2).mapIndexed { index, song ->
        DesktopDownloadItem(DownloadJob(scope = "local", trackId = song.id, state = com.musicglass.data.DownloadState.Complete),
            song.copy(id = "dl-$index"))
    }
    private val table = object : LibraryPageSource {
        override val revisions = MutableStateFlow(0L)
        override fun identities(sort: TrackSort, descending: Boolean) = FixtureTracks.all.map { it.id }
        override fun page(sort: TrackSort, descending: Boolean, offset: Int, limit: Int) =
            FixtureTracks.all.drop(offset).take(limit).map { LibraryTableRecord(it, 0L) }
        override fun tracks(ids: List<String>) = FixtureTracks.all.filter { it.id in ids }
    }

    private class Rig(val scene: ImageComposeScene, val calls: MutableList<DesktopCommand>) {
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
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private fun withStage(block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val calls = mutableListOf<DesktopCommand>()
        val state = LibraryScreenState(catalog, downloads, null, table, null, AccountLibraryView(), false)
        val scene = ImageComposeScene(1200, 800, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                    LocalArtworkRepository provides null) {
                    LibraryStage(state, { command -> calls += command }, {}, modifier = Modifier.fillMaxSize())
                }
            }
        }
        try { block(Rig(scene, calls)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun threeCardsShowTheirCounts() = withStage { r ->
        r.settle()
        listOf("Downloads", "On this PC", "Encore").forEach { card ->
            assertTrue(r.text(card) != null, "the $card card: ${r.scene.renderedText()}")
        }
        assertTrue(r.text("2 songs") != null, "the download count")
        assertTrue(r.text("${FixtureTracks.all.size} songs") != null, "the local count")
        assertTrue(r.text("What you came back to") != null, "the Encore line")
    }

    @Test fun downloadsAndEncoreOpenTheirPages() = withStage { r ->
        r.settle()
        r.click(r.text("Downloads") ?: error("the Downloads card"))
        r.settle()
        assertTrue(r.calls.any { it is DesktopCommand.SetRoute && it.route == WorkspaceRoute.Downloads }, "${r.calls}")
        r.click(r.text("Encore") ?: error("the Encore card"))
        r.settle()
        assertTrue(r.calls.any { it is DesktopCommand.SetRoute && it.route == WorkspaceRoute.Encore }, "${r.calls}")
    }

    @Test fun onThisPcSwitchesToTheSongsTable() = withStage { r ->
        r.settle()
        r.click(r.text("On this PC") ?: error("the On this PC card"))
        r.settle()
        assertTrue(r.scene.renderedText().any { "songs" in it }, "the Songs table opened: ${r.scene.renderedText()}")
        assertEquals(0, r.calls.size, "the switch is local; no host command is needed")
    }
}
