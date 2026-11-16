@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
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
import com.musicglass.data.DownloadState
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R4.17 (vision 2.8): Downloads. The header line, chips and pending count, search, each status's words and
 * action, the Ready offline tick, and removal with Undo. Offscreen.
 */
class DownloadsPageTest {
    private val tracks = FixtureTracks.all
    private fun item(index: Int, state: DownloadState, bytes: Long = 1_000_000L, total: Long = -1L) =
        DesktopDownloadItem(DownloadJob("local", tracks[index].id, state, bytes, total),
            tracks[index].copy(id = "dl-${state.name}-$index"))
    private val rows = listOf(
        item(0, DownloadState.Complete, 2_000_000L),
        item(1, DownloadState.Paused, 500_000L),
        item(2, DownloadState.Failed, 0L),
        item(3, DownloadState.Transferring, 500_000L, 1_000_000L))

    private class Rig(val scene: ImageComposeScene, val calls: MutableList<DesktopCommand>) {
        private var frame = 0L
        suspend fun settle(frames: Int = 24) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun text(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
        }
        fun described(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.toString() == label }
        }
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private fun withPage(rows: List<DesktopDownloadItem> = this.rows, pending: Pair<String, String>? = null,
        chip: String = "All", search: String = "", block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val calls = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1200, 800, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    DownloadsStage(rows, pending, "/tmp/downloads", { command -> calls += command },
                        Modifier.fillMaxSize(), initialChip = chip, initialSearch = search)
                }
            }
        }
        try { block(Rig(scene, calls)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theHeaderLineCountsSongsAndSize() = withPage { r ->
        r.settle()
        val bytes = rows.sumOf { it.job.bytes }
        assertTrue(r.text("Kept on this PC \u00b7 4 songs, ${downloadSizeText(bytes)}") != null,
            "the header line: ${r.scene.renderedText()}")
        assertEquals("1.9 MB", downloadSizeText(2_000_000))
        assertEquals("976 KB", downloadSizeText(1_000_000))
    }

    @Test fun theChipsCarryThePendingCount() = withPage { r ->
        r.settle()
        assertTrue(r.text("All") != null && r.text("Downloaded") != null, "the chips")
        assertTrue(r.text("Pending (3)") != null, "three pending downloads: ${r.scene.renderedText()}")
    }

    @Test fun eachStatusUsesThePhonesWordsAndItsAction() = withPage { r ->
        r.settle()
        listOf("Ready offline", "Paused", "Retry needed", "Downloading 50%").forEach { word ->
            assertTrue(r.text(word) != null, "the status $word: ${r.scene.renderedText()}")
        }
        listOf("Resume download", "Retry download", "Pause download", "Remove download").forEach { action ->
            assertTrue(r.described(action) != null, "the action $action")
        }
    }

    @Test fun readyOfflineHasItsTick() = withPage { r ->
        r.settle()
        assertTrue(r.described("Ready offline") != null, "the tick's label")
    }

    @Test fun searchFiltersTheTable() = withPage(search = "Cinnamon") { r ->
        r.settle()
        assertTrue(r.text("Cinnamon Girl") != null, "the match stays: ${r.scene.renderedText()}")
        assertTrue(r.text(tracks[1].title) == null, "another download is filtered")
    }

    @Test fun pendingChipFiltersTheTable() = withPage(chip = "Pending") { r ->
        r.settle()
        assertTrue(r.text("Ready offline") == null, "the complete download is hidden")
        assertTrue(r.text("Paused") != null && r.text("Retry needed") != null, "the pending ones stay")
    }

    @Test fun removalOffersUndo() = withPage(pending = "local" to tracks[0].id) { r ->
        r.settle()
        val undo = r.text("Undo") ?: error("the Undo link: ${r.scene.renderedText()}")
        r.click(undo)
        r.settle()
        assertTrue(r.calls.any { it == DesktopCommand.UndoDownloadRemoval }, "Undo dispatches: ${r.calls}")
    }
}
