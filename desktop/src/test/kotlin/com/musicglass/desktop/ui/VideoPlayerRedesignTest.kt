package com.musicglass.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T11.1 focused tests for [VideoPlayerRedesignPage]:
 * Watch mode, Lyrics side tab, Theater toggle, G3 mode switch gating, and G4 VideoQuality options (no 1440p).
 */
class VideoPlayerRedesignTest {

    private fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)

    private fun allNodes(scene: ImageComposeScene): List<SemanticsNode> =
        scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }

    private fun findByTag(scene: ImageComposeScene, tag: String): SemanticsNode? =
        allNodes(scene).firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

    private fun findByText(scene: ImageComposeScene, text: String): SemanticsNode? =
        allNodes(scene).firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } ||
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == text }
        }

    private fun sampleSnapshot(): HostSnapshot = HostSnapshot(
        currentRoute = WorkspaceRoute.VideoPlayer,
        currentTrack = EmptyDesktopTrack.copy(
            id = "vid-test-1",
            title = "Live Session",
            artist = "Test Artist",
            album = "Test Venue",
            durationMs = 240_000L,
        ),
        playWhenReady = true,
        isPlaying = true,
        videoQuality = "1080p",
        musicPlaybackRate = 1f,
    )

    @Test
    fun watchModeTogglesToTheaterAndOpensSettingsWithout1440pPerG4() {
        val commands = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(width = 1920, height = 1080) {
            RiffTheme(true) {
                VideoPlayerRedesignPage(
                    snapshot = sampleSnapshot(),
                    position = mutableStateOf(60_000L),
                    dispatch = { commands += it },
                )
            }
        }
        try {
            scene.render(0L)
            // G3: without a fixture override, the Song | Video mode pill stays hidden until real Song/Video switching exists.
            assertNull(findByTag(scene, "video_mode_switch"))
            assertNotNull(findByTag(scene, "video_watch_surface"))
            assertNotNull(findByTag(scene, "video_side_panel"))

            // Switch to Theater mode.
            findByTag(scene, "video_theater_toggle")!!.config[SemanticsActions.OnClick].action?.invoke()
            scene.render(16_000_000L)
            assertNotNull(findByTag(scene, "video_theater_surface"))
            assertNull(findByTag(scene, "video_side_panel"))

            // Open Theater settings sheet and verify G4 quality choices (Auto, 1080p, 720p, 480p, Sound only — NO 1440p).
            findByTag(scene, "video_settings_button")!!.config[SemanticsActions.OnClick].action?.invoke()
            scene.render(32_000_000L)
            assertNotNull(findByTag(scene, "video_settings_sheet"))
            assertNotNull(findByText(scene, "Auto"))
            assertNotNull(findByText(scene, "1080p"))
            assertNotNull(findByText(scene, "720p"))
            assertNotNull(findByText(scene, "480p"))
            assertNotNull(findByText(scene, "Sound only"))
            assertNull(findByText(scene, "1440p"), "G4: 1440p must not be offered until VideoQuality supports it")

            // Choosing 720p dispatches SetVideoQuality("720p").
            findByText(scene, "720p")!!.config[SemanticsActions.OnClick].action?.invoke()
            scene.render(48_000_000L)
            assertTrue(commands.any { it is DesktopCommand.SetVideoQuality && it.quality == "720p" })

            // Choosing 1.25x speed dispatches SetPlaybackSpeed(1.25f).
            findByText(scene, "1.25\u00d7")!!.config[SemanticsActions.OnClick].action?.invoke()
            scene.render(64_000_000L)
            assertTrue(commands.any { it is DesktopCommand.SetPlaybackSpeed && it.rate == 1.25f })

            // Choosing End of video dispatches SetSleepTimer(Tracks, 1).
            findByText(scene, "End of video")!!.config[SemanticsActions.OnClick].action?.invoke()
            scene.render(80_000_000L)
            assertTrue(commands.any { it is DesktopCommand.SetSleepTimer && it.plan.mode == SleepMode.Tracks && it.plan.songsLeft == 1 })
        } finally {
            scene.close()
        }
    }

    @Test
    fun sideTabsSwitchToLyricsAndPlayPauseDispatches() {
        val commands = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(width = 1920, height = 1080) {
            RiffTheme(true) {
                VideoPlayerRedesignPage(
                    snapshot = sampleSnapshot(),
                    position = mutableStateOf(30_000L),
                    dispatch = { commands += it },
                )
            }
        }
        try {
            scene.render(0L)
            findByTag(scene, "video_play_pause")!!.config[SemanticsActions.OnClick].action?.invoke()
            assertEquals(listOf<DesktopCommand>(DesktopCommand.TogglePlayPause), commands)

            // Switch to Lyrics tab and confirm empty-state fallback is shown when no lyrics are loaded.
            findByText(scene, "Lyrics")!!.config[SemanticsActions.OnClick].action?.invoke()
            scene.render(16_000_000L)
            assertNotNull(findByText(scene, "No lyrics available"))
            assertFalse(allNodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.contains("Kito Mae") }
            })
        } finally {
            scene.close()
        }
    }
}
