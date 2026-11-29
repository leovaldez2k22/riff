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
 * Recovery R4.17 (vision 2.8) and the owner's Downloads markup (21 November 2026): the header line with the folder, the
 * soft chips and pending count, search behind its icon, each status's words and action, the Downloading and Ready
 * offline groups, the Ready offline tick, removal from the song menu with Undo, and the empty card. Offscreen.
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
        fun tagged(tag: String) = nodes().filter { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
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

    @Test fun theHeaderLineCountsSongsSizeAndFolder() = withPage { r ->
        r.settle()
        val bytes = rows.sumOf { it.job.bytes }
        assertTrue(r.text("4 songs · ${downloadSizeText(bytes)} · /tmp/downloads") != null,
            "the header line: ${r.scene.renderedText()}")
        assertTrue(r.described("Change folder") != null, "the folder pill")
        assertEquals("1.9 MB", downloadSizeText(2_000_000))
        assertEquals("976 KB", downloadSizeText(1_000_000))
    }

    @Test fun theChipsCarryThePendingCount() = withPage { r ->
        r.settle()
        assertTrue(r.text("All") != null && r.text("Ready offline") != null, "the chips")
        assertTrue(r.text("Downloading 3") != null, "three pending downloads: ${r.scene.renderedText()}")
    }

    @Test fun eachStatusUsesThePhonesWordsAndItsAction() = withPage { r ->
        r.settle()
        listOf("Paused", "Retry needed", "Downloading 50%").forEach { word ->
            assertTrue(r.text(word) != null, "the status $word: ${r.scene.renderedText()}")
        }
        listOf("Resume download", "Retry download", "Pause download").forEach { action ->
            assertTrue(r.described(action) != null, "the action $action")
        }
    }

    @Test fun removeDownloadIsInTheSongMenu() = withPage { r ->
        r.settle()
        val more = r.described("More for ${tracks[0].title}") ?: error("the song menu")
        r.click(more)
        r.settle()
        val remove = r.text("Remove download") ?: error("Remove download in the menu: ${r.scene.renderedText()}")
        r.click(remove)
        r.settle()
        assertTrue(r.calls.any { it == DesktopCommand.RemoveDownload("local", tracks[0].id) }, "Remove dispatches: ${r.calls}")
    }

    @Test fun downloadingComesBeforeReadyOffline() = withPage { r ->
        r.settle()
        val moving = r.tagged("downloads_group:Downloading").firstOrNull() ?: error("the Downloading group")
        val ready = r.tagged("downloads_group:Ready offline").firstOrNull() ?: error("the Ready offline group")
        assertTrue(moving.boundsInRoot.top < ready.boundsInRoot.top, "Downloading first")
        assertTrue(r.described("Pause all") != null && r.described("Play all") != null, "each group's action")
    }

    @Test fun aClickPlaysTheSong() = withPage { r ->
        r.settle()
        val row = r.described("Play ${tracks[0].title}") ?: error("the cover's play")
        r.click(row)
        r.settle()
        assertTrue(r.calls.any { it is DesktopCommand.PlayCollection }, "a ready song plays from the group: ${r.calls}")
    }

    @Test fun readyOfflineHasItsTick() = withPage { r ->
        r.settle()
        assertTrue(r.described("Ready offline") != null, "the tick's label")
    }

    @Test fun searchHidesBehindItsIcon() = withPage { r ->
        r.settle()
        assertTrue(r.described("Search downloaded songs") == null, "no field until asked")
        r.click(r.described("Search downloads") ?: error("the search icon"))
        r.settle()
        assertTrue(r.described("Search downloaded songs") != null, "the field opens")
    }

    @Test fun searchFiltersTheTable() = withPage(search = "Cinnamon") { r ->
        r.settle()
        assertTrue(r.text("Cinnamon Girl") != null, "the match stays: ${r.scene.renderedText()}")
        assertTrue(r.text(tracks[1].title) == null, "another download is filtered")
    }

    @Test fun pendingChipFiltersTheTable() = withPage(chip = "Pending") { r ->
        r.settle()
        assertTrue(r.tagged("downloads_group:Ready offline").isEmpty(), "the complete download is hidden")
        assertTrue(r.text(tracks[0].title) == null, "its song too")
        assertTrue(r.text("Paused") != null && r.text("Retry needed") != null, "the pending ones stay")
    }

    @Test fun anEmptyPageHasTheCardAndNoTableHeader() = withPage(rows = emptyList()) { r ->
        r.settle()
        assertTrue(r.text("No downloads yet") != null && r.text("Browse Home") != null, "the empty card: ${r.scene.renderedText()}")
        assertTrue(r.text("Title") == null && r.text("Status") == null, "no table header")
    }

    @Test fun removalOffersUndo() = withPage(pending = "local" to tracks[0].id) { r ->
        r.settle()
        val undo = r.text("Undo") ?: error("the Undo link: ${r.scene.renderedText()}")
        r.click(undo)
        r.settle()
        assertTrue(r.calls.any { it == DesktopCommand.UndoDownloadRemoval }, "Undo dispatches: ${r.calls}")
    }

    @Test fun searchMissShowsFilterEmptyStateWithClearActionAndNoDuplicateRowPlayTarget() = withPage(search = "NoSuchTrackXYZ") { r ->
        r.settle()
        assertTrue(r.text("No matching downloads") != null, "filter miss should show matching empty state: ${r.scene.renderedText()}")
        assertTrue(r.text("No downloads yet") == null, "filter miss must not say No downloads yet")
        val clear = r.text("Clear filters") ?: error("Clear filters button missing: ${r.scene.renderedText()}")
        r.click(clear)
        r.settle()
        assertTrue(r.text(tracks[0].title) != null, "clearing filters restores downloads")
        val playTargets = r.tagged("download_row").count { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.contains("Play ${tracks[0].title}") == true }
        assertTrue(playTargets == 1, "each download row should expose a single clickable play target")
    }
}
