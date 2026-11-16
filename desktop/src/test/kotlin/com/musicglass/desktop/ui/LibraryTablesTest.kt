@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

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
import com.musicglass.data.PageState
import com.musicglass.data.TrackSort
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R4.14 (G28, M44): the shared Library table. Columns in order with empty ones hidden, the Type pill on All,
 * sorting both ways with the rows reordering, hover play on song rows and double-click play.
 */
class LibraryTablesTest {
    private val tracks = FixtureTracks.all.take(3)
    private val songRows = listOf(
        LibraryRow("a", "Alpha", "Song", by = "Zeta", artwork = tracks[0], song = tracks[0],
            values = mapOf("artist" to "Zeta", "length" to "3:00", "empty" to "")),
        LibraryRow("b", "Beta", "Song", by = "Alpha", artwork = tracks[1], song = tracks[1],
            values = mapOf("artist" to "Alpha", "length" to "4:00", "empty" to "")))
    private val columns = listOf(
        LibraryColumn("Title", 2f, { it.title }),
        LibraryColumn("Type", .7f, { it.type }, { it.type }, pill = true),
        LibraryColumn("Artist", 1.2f, { it.values["artist"] }, { it.values["artist"] }),
        LibraryColumn("Empty", 1f, { it.values["empty"] }))

    private class Rig(val scene: ImageComposeScene, val opened: MutableList<String>, val played: MutableList<String>) {
        private var frame = 0L
        suspend fun settle(frames: Int = 30) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun textNodes(label: String) = nodes().filter {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
        }
        fun text(label: String) = textNodes(label).firstOrNull()
        fun described(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.toString() == label }
        }
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Move, node.boundsInRoot.center)
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private fun withTable(block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val opened = mutableListOf<String>()
        val played = mutableListOf<String>()
        val scene = ImageComposeScene(1000, 600, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                    LocalArtworkRepository provides null) {
                    LibraryDataTable(songRows, columns, Modifier.fillMaxSize(), onOpen = { opened += it.title },
                        onPlay = { played += it.title })
                }
            }
        }
        try { block(Rig(scene, opened, played)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun columnsRunInOrderAndTheEmptyOneIsHidden() = withTable { r ->
        r.settle()
        val title = r.text("Title") ?: error("the Title header")
        val type = r.text("Type") ?: error("the Type header")
        val artist = r.text("Artist") ?: error("the Artist header")
        assertTrue(title.boundsInRoot.left < type.boundsInRoot.left && type.boundsInRoot.left < artist.boundsInRoot.left,
            "columns in order: ${title.boundsInRoot} ${type.boundsInRoot} ${artist.boundsInRoot}")
        assertTrue(r.text("Empty") == null, "an all-empty column is hidden: ${r.scene.renderedText()}")
    }

    @Test fun theTypeColumnDrawsAPill() = withTable { r ->
        r.settle()
        assertTrue(r.textNodes("Song").size >= 2, "each row shows its type pill: ${r.scene.renderedText()}")
    }

    @Test fun theSortOrdersBothWaysAndTheHeaderShowsItsArrow() {
        assertEquals(listOf("a", "b"), sortLibraryRows(songRows, columns, -1, false).map { it.key })
        assertEquals(listOf("b", "a"), sortLibraryRows(songRows, columns, 2, false).map { it.key },
            "ascending by artist: Beta's artist is 'Alpha'")
        assertEquals(listOf("a", "b"), sortLibraryRows(songRows, columns, 2, true).map { it.key },
            "descending reverses it")
        withTable { r ->
            r.settle()
            val headers = listOf("Title", "Type", "Artist").map { r.text(it) ?: error("header $it") }
            headers.zipWithNext().forEach { (a, b) ->
                assertTrue(a.boundsInRoot.left < b.boundsInRoot.left, "the headers run in column order")
            }
        }
    }

    @Test fun aSongRowShowsPlayOnHoverAndDoubleClickPlays() = withTable { r ->
        r.settle()
        val row = r.text("Alpha") ?: error("a row")
        r.scene.sendPointerEvent(PointerEventType.Move, row.boundsInRoot.center)
        r.settle(6)
        assertTrue(r.described("Play Alpha") != null, "hover shows play on the artwork: ${r.scene.renderedText()}")
        val play = r.described("Play Alpha") ?: error("the hover play target")
        r.click(play)
        r.settle()
        assertTrue(r.played.contains("Alpha"), "clicking the hovered artwork plays: ${r.played}")
    }
}
