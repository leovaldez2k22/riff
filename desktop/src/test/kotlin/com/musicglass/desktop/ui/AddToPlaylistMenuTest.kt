@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.*
import kotlinx.coroutines.yield
import org.junit.Rule
import kotlin.test.*

/**
 * Desktop list H8, H9 (22 December 2026): "Add to playlist" saved or removed the song on an album page, and opened the
 * song's own page on Downloads and This PC. It opens the playlist chooser on all three.
 */
class AddToPlaylistMenuTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    private val songs = FixtureTracks.all.take(3)

    private fun check(more: String, page: @Composable (HostCommandSink) -> Unit) {
        val host = hosts.create()
        val sent = mutableListOf<DesktopCommand>()
        withOffscreenUi { ui ->
            val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
                RiffTheme(true) {
                    CompositionLocalProvider(LocalDesktopHost provides host, LocalArtworkRepository provides null, LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                        page { sent += it }
                    }
                }
            }
            try {
                var frame = 0L
                suspend fun settle() = repeat(30) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
                fun nodes(): List<SemanticsNode> {
                    fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
                    return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
                }
                fun press(node: SemanticsNode?) {
                    var at = node
                    while (at != null && at.config.getOrNull(SemanticsActions.OnClick) == null) at = at.parent
                    assertNotNull(at, "something to press").config[SemanticsActions.OnClick].action!!.invoke()
                }
                settle()
                press(nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == more }); settle()
                press(nodes().lastOrNull { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Add to playlist" } }); settle()
                assertTrue("New playlist" in scene.renderedText(), "the chooser is open: ${scene.renderedText()}")
                assertEquals(emptyList(), sent, "and nothing was changed on the way")
            } finally { scene.close() }
        }
    }

    @Test fun onAnAlbumPage() = check("collection_row_more:0") {
        CollectionPage(CollectionPageModel("album", "Record", "Band", songs, "", songs[0].dominantColor, songs.size.toLong(), ownPlaylist = false),
            it, {}, { _, _ -> }, modifier = Modifier.fillMaxSize())
    }

    @Test fun onDownloads() = check("downloads_row_more:0") {
        DownloadsStage(rows = songs.map { song -> DesktopDownloadItem(DownloadJob("local", song.id, DownloadState.Complete, 1_000_000L, -1L), song) }, pending = null,
            folder = "/tmp/downloads", dispatch = it, modifier = Modifier.fillMaxSize())
    }

    @Test fun onThisPc() = check("this_pc_row_more:0") {
        ThisPcStage(ThisPcScreenState(DesktopCatalog(all = songs.map { song -> song.copy(sourcePath = "D:\\Music\\${song.id}.flac") }),
            listOf(WatchedFolderInfo("f1", "D:\\Music", 3, 1_000_000L, WatchedFolderState.Watching)), emptyMap()), it, onPlayTrack = {}, modifier = Modifier.fillMaxSize())
    }
}
