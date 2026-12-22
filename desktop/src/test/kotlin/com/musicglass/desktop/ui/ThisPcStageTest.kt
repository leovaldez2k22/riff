package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Redesign v2 T4.2 (`LOCKED.md` "On this PC", `14-this-pc.html`):
 * Watched folders (Watching / Scanning / Unavailable), List / Table / Drift switch,
 * substring search (`"bea"` -> `"Beat It"`, `"Love Beats"`, `"Unbearable"`), quality badges,
 * Albums 7-across grid, song context menu, empty drop zone, and folder drop routing.
 */
class ThisPcStageTest {
    private val sampleSongs = listOf(
        FixtureTracks.all[0].copy(id = "s1", title = "Beat It", artist = "Artist A", album = "Album A", sourcePath = "D:\\Music\\beat_it.flac"),
        FixtureTracks.all[1].copy(id = "s2", title = "Love Beats", artist = "Artist B", album = "Album B", sourcePath = "D:\\Music\\love_beats.mp3"),
        FixtureTracks.all[2].copy(id = "s3", title = "Unbearable", artist = "Artist C", album = "Album C", sourcePath = "D:\\Music\\unbearable.wav"),
        FixtureTracks.all[0].copy(id = "s4", title = "Quiet Dawn", artist = "Artist D", album = "Album D", sourcePath = "D:\\Music\\quiet_dawn.ogg"),
    )
    private val sampleFolders = listOf(
        WatchedFolderInfo("f1", "D:\\Music", 1102, 31_000_000_000L, WatchedFolderState.Watching),
        WatchedFolderInfo("f2", "E:\\FLAC Rips", 182, 4_000_000_000L, WatchedFolderState.Scanning, 412, 640, 182),
        WatchedFolderInfo("f3", "F:\\Old Laptop", 0, 3_000_000_000L, WatchedFolderState.Unavailable),
    )
    private val sampleMeta = mapOf(
        "s1" to LocalTrackMetadata("FLAC 24/96", true, 2021, 41, "FLAC \u00b7 24-bit / 96 kHz"),
        "s2" to LocalTrackMetadata("MP3 320", false, 2022, 12, "MP3 \u00b7 320 kbps \u00b7 7.9 MB"),
    )

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
    }

    private fun tagged(scene: ImageComposeScene, tag: String): SemanticsNode? =
        nodes(scene).firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

    private suspend fun settle(scene: ImageComposeScene, frames: Int = 10) {
        var f = 1L
        repeat(frames) {
            Snapshot.sendApplyNotifications()
            scene.render(f++ * 16_666_667L).close()
            delay(4)
        }
    }

    @Test fun substringSearchMatchesAnywhereInTitleArtistOrAlbum() {
        val matched = sampleSongs.filter { thisPcMatchesQuery(it, "bea") }.map { it.title }
        assertEquals(listOf("Beat It", "Love Beats", "Unbearable"), matched)
        assertTrue(thisPcMatchesQuery(sampleSongs[3], "Artist D"))
        assertFalse(thisPcMatchesQuery(sampleSongs[3], "bea"))
    }

    @Test fun qualityDerivationDistinguishesLosslessAndLossy() {
        assertEquals("FLAC 24/96" to true, deriveLocalQuality(sampleSongs[0], sampleMeta["s1"]))
        assertEquals("MP3 320" to false, deriveLocalQuality(sampleSongs[1], sampleMeta["s2"]))
        assertEquals("WAV" to true, deriveLocalQuality(sampleSongs[2], null))
        assertEquals("OGG" to false, deriveLocalQuality(sampleSongs[3], null))
    }

    @Test fun droppingAFolderRegistersLibraryRoot() {
        val dir = Files.createTempDirectory("riff-drop-folder").toFile()
        try {
            val cmd = desktopDroppedFile(dir)
            assertTrue(cmd is DesktopCommand.RegisterLibraryRoot && cmd.directory == dir, "folder drop registers root: $cmd")
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun foldersViewSwitchAlbumsAndSongMenuWorkOffscreen() { withOffscreenUi { ui ->
        val commands = mutableListOf<DesktopCommand>()
        val catalog = DesktopCatalog(all = sampleSongs, playlists = listOf(PlaylistItem("p1", "Local Mix", "", RiffColors.raised, sampleSongs)))
        val state = ThisPcScreenState(catalog, sampleFolders, sampleMeta, playingTrackId = "s1")
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full), LocalArtworkRepository provides null) {
                    ThisPcStage(state, { commands += it }, onPlayTrack = { commands += DesktopCommand.PlayTrack(it) }, modifier = Modifier.fillMaxSize())
                }
            }
        }
        try {
            settle(scene)
            val text = scene.renderedText().joinToString("\n")
            assertTrue("On this PC" in text && "D:\\Music" in text && "Watching" in text, text)
            assertTrue("Scanning \u00b7 182 new so far" in text && "Can't reach the drive \u00b7 Plug it in" in text, text)
            assertTrue("FLAC 24/96" in text && "MP3 320" in text, text)
            assertNotNull(tagged(scene, "this_pc_az_rail"), "A-Z rail shown on Songs table")
            assertNotNull(tagged(scene, "this_pc_view_switch"), "List / Table / Drift switch shown on Songs")

            // Open Song context menu and verify its items (H10, H13: no placeholder for editing, and one queue item).
            tagged(scene, "this_pc_row_more:1")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            val menuText = scene.renderedText().joinToString("\n")
            assertTrue("Show in Explorer" in menuText && "Edit song details" !in menuText && "Play next" !in menuText && "File details" in menuText && "Hide from this page" in menuText, menuText)
            assertTrue("MP3 \u00b7 320 kbps \u00b7 7.9 MB" in menuText, menuText)

            commands.clear()
            nodes(scene).first { "Hide from this page" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
                .config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            assertTrue(DesktopCommand.SetPcSongHidden(setOf(sampleSongs[1].id), true) in commands, "$commands")
            settle(scene)

            // Dismiss menu and switch to Albums pill.
            tagged(scene, "this_pc_menu_dimmer")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            tagged(scene, "this_pc_pill:Albums")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertNotNull(tagged(scene, "this_pc_album:Album A"), "Albums grid shows album cards")
            assertEquals(null, tagged(scene, "this_pc_view_switch"), "List / Table / Drift switch is Songs-only")

            // Switch back to Songs and toggle Drift view.
            tagged(scene, "this_pc_pill:Songs")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            tagged(scene, "this_pc_view:drift")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertNotNull(tagged(scene, "drift_field"), "Drift view renders DriftField")
        } finally { scene.close() }
    } }

    @Test fun emptyStateShowsDropZoneAndUseMyMusicFolderDispatchesRegisterRoot() { withOffscreenUi { ui ->
        val commands = mutableListOf<DesktopCommand>()
        val state = ThisPcScreenState(DesktopCatalog(emptyList(), emptyList(), emptyList()), emptyList())
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full), LocalArtworkRepository provides null) {
                    ThisPcStage(state, { commands += it }, onPlayTrack = {}, modifier = Modifier.fillMaxSize())
                }
            }
        }
        try {
            settle(scene)
            val text = scene.renderedText().joinToString("\n")
            assertTrue("No music folders yet" in text, text)
            assertTrue("Bring your own music" in text, text)
            assertTrue("MP3, AAC, FLAC, ALAC, WAV, OGG and Opus" in text, text)
            tagged(scene, "this_pc_use_music_folder")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            val reg = commands.filterIsInstance<DesktopCommand.RegisterLibraryRoot>().singleOrNull()
            assertNotNull(reg, "Use my Music folder registers ~/Music: $commands")
            assertEquals(File(System.getProperty("user.home"), "Music"), reg.directory)
        } finally { scene.close() }
    } }
}
