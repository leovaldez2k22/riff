@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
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
 * Redesign v2 Downloads (`13-downloads.html`, `LOCKED.md` "Downloads"): split teal cover pane with folder & drive info,
 * collapsible Arriving glass card with status words & Pause all, YouTube Music download kind pills (Songs/Albums/
 * Playlists/Episodes), Search downloads & Sort chip, Songs table with Ready offline tick, Song menu with Remove download,
 * Undo toast, and Empty state with Browse Home & hints. Offscreen.
 */
class DownloadsPageTest {
    private val tracks = FixtureTracks.all
    private fun item(index: Int, state: DownloadState, bytes: Long = 1_000_000L, total: Long = -1L) =
        DesktopDownloadItem(
            DownloadJob("local", tracks[index].id, state, bytes, total),
            tracks[index].copy(id = "dl-${state.name}-$index"),
        )

    private val rows = listOf(
        item(0, DownloadState.Complete, 2_000_000L),
        item(1, DownloadState.Paused, 500_000L),
        item(2, DownloadState.Failed, 0L),
        item(3, DownloadState.Transferring, 500_000L, 1_000_000L),
    )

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
            val action = node.config.getOrNull(SemanticsActions.OnClick)?.action
            if (action != null) {
                action.invoke()
            } else {
                scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
                scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
            }
        }
    }

    /** Desktop list H4: each progress update, about one a megabyte, closed the open song menu. */
    @Test fun theSongMenuStaysOpenWhileSomethingDownloads() = withOffscreenUi { ui ->
        val shown = androidx.compose.runtime.mutableStateOf(rows)
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null, LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    DownloadsStage(rows = shown.value, pending = null, folder = "/tmp/downloads", dispatch = {}, modifier = Modifier.fillMaxSize())
                }
            }
        }
        try {
            val r = Rig(scene, mutableListOf())
            r.settle()
            r.click(r.tagged("downloads_row_more:0").first()); r.settle()
            assertTrue(r.text("Remove download") != null, "the menu is open")
            shown.value = rows.dropLast(1) + item(3, DownloadState.Transferring, 900_000L, 1_000_000L); r.settle()
            assertTrue(r.text("Remove download") != null, "and stays open")
            shown.value = rows.drop(1); r.settle()
            assertTrue(r.text("Remove download") == null, "it closes when its song leaves the list")
        } finally { scene.close() }
    }

    private fun withPage(
        rows: List<DesktopDownloadItem> = this.rows,
        pending: Pair<String, String>? = null,
        chip: String = "Songs",
        search: String = "",
        block: suspend (Rig) -> Unit,
    ) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val calls = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(
                    LocalDesktopHost provides null,
                    LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                ) {
                    DownloadsStage(
                        rows = rows,
                        pending = pending,
                        folder = "/tmp/downloads",
                        dispatch = { command -> calls += command },
                        modifier = Modifier.fillMaxSize(),
                        initialChip = chip,
                        initialSearch = search,
                    )
                }
            }
        }
        try { block(Rig(scene, calls)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theLeftPaneShowsFolderSummaryAndChangeFolder() = withPage { r ->
        r.settle()
        assertTrue(r.text("Downloads") != null && r.text("On this PC") != null, "left pane titles: ${r.scene.renderedText()}")
        assertTrue(r.text("/tmp/downloads") != null, "drive folder shown: ${r.scene.renderedText()}")
        assertTrue(r.described("Change folder") != null, "Change folder button")
        assertTrue(r.described("Shuffle downloads") != null && r.described("Play downloads") != null, "Shuffle & Play buttons")
        assertEquals("1.9 MB", downloadSizeText(2_000_000))
        assertEquals("976 KB", downloadSizeText(1_000_000))
    }

    @Test fun theKindPillsShowDownloadsCategories() = withPage { r ->
        r.settle()
        listOf("Songs", "Albums", "Playlists", "Episodes").forEach { kind ->
            assertTrue(r.tagged("downloads_pill:$kind").isNotEmpty(), "kind pill $kind missing")
        }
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
        val more = r.tagged("downloads_row_more:0").firstOrNull() ?: error("the song menu button")
        r.click(more)
        r.settle()
        val remove = r.text("Remove download") ?: error("Remove download in the menu: ${r.scene.renderedText()}")
        r.click(remove)
        r.settle()
        assertTrue(r.calls.any { it == DesktopCommand.RemoveDownload("local", tracks[0].id) }, "Remove dispatches: ${r.calls}")
    }

    @Test fun arrivingCardComesBeforeReadySongsWithPauseAll() = withPage { r ->
        r.settle()
        val arriving = r.tagged("downloads_arriving").firstOrNull() ?: error("Arriving card missing")
        val row = r.tagged("download_row").firstOrNull() ?: error("Ready song row missing")
        assertTrue(arriving.boundsInRoot.top < row.boundsInRoot.top, "Arriving card sits above Ready songs")
        assertTrue(r.described("Pause all") != null, "Pause all pill")
    }

    @Test fun aClickPlaysTheSong() = withPage { r ->
        r.settle()
        val row = r.described("Play ${tracks[0].title}") ?: error("the song play target")
        r.click(row)
        r.settle()
        assertTrue(r.calls.any { it is DesktopCommand.PlayCollection }, "a ready song plays from the list: ${r.calls}")
    }

    @Test fun readyOfflineHasItsTick() = withPage { r ->
        r.settle()
        assertTrue(r.described("Ready offline") != null, "the mint tick's label")
    }

    @Test fun searchFieldIsAlwaysVisibleAndFiltersSongs() = withPage(
        rows = listOf(
            item(0, DownloadState.Complete, 2_000_000L),
            item(1, DownloadState.Complete, 1_500_000L),
        ),
        search = "Cinnamon",
    ) { r ->
        r.settle()
        assertTrue(r.described("Search downloads") != null, "Search downloads field")
        assertTrue(r.text("Cinnamon Girl") != null, "the match stays: ${r.scene.renderedText()}")
        assertTrue(r.text(tracks[1].title) == null, "non-matching song filtered")
        assertEquals(1, r.tagged("download_row").size, "only the matching ready song row renders")
    }

    @Test fun albumsPillShowsDownloadedAlbumsWithStatusTags() = withPage(chip = "Albums") { r ->
        r.settle()
        assertTrue(r.tagged("download_row").isEmpty(), "Albums pill replaces Songs table")
        assertTrue(r.text("All here") != null || r.text("Downloading") != null, "album status badge: ${r.scene.renderedText()}")
    }

    @Test fun anEmptyPageHasTheEmptyCopyBrowseHomeAndNoTableHeader() = withPage(rows = emptyList()) { r ->
        r.settle()
        assertTrue(r.text("Nothing downloaded yet") != null && r.text("Browse Home") != null, "empty state: ${r.scene.renderedText()}")
        assertTrue(r.text("No songs yet") != null, "left pane empty summary")
        assertTrue(r.tagged("downloads_table_header").isEmpty(), "no table header when empty")
    }

    @Test fun removalOffersUndoToast() = withPage(pending = "local" to tracks[0].id) { r ->
        r.settle()
        assertTrue(r.tagged("downloads_undo_toast").isNotEmpty(), "Undo toast shown")
        val undo = r.tagged("downloads_undo_button").firstOrNull() ?: error("Undo button missing")
        r.click(undo)
        r.settle()
        assertTrue(r.calls.any { it == DesktopCommand.UndoDownloadRemoval }, "Undo dispatches: ${r.calls}")
    }

    @Test fun searchMissShowsFilterEmptyStateWithClearActionAndNoDuplicateRowPlayTarget() = withPage(search = "NoSuchTrackXYZ") { r ->
        r.settle()
        assertTrue(r.text("No matching downloads") != null, "filter miss should show matching empty state: ${r.scene.renderedText()}")
        assertTrue(r.text("Nothing downloaded yet") == null, "filter miss must not say Nothing downloaded yet")
        val clear = r.described("Clear filters") ?: error("Clear filters button missing")
        r.click(clear)
        r.settle()
        assertTrue(r.text(tracks[0].title) != null, "clearing filters restores downloads")
        val playTargets = r.tagged("download_row").count {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Play ${tracks[0].title}") == true
        }
        assertTrue(playTargets == 1, "each download row should expose a single clickable play target")
    }
}
