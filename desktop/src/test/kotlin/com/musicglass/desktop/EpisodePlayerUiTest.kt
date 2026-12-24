@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)

package com.musicglass.desktop

import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Owner, 9 December 2026: an episode plays in its own player, as on the phone: back 15, forward 30, Listen | Watch. */
class EpisodePlayerUiTest {
    // Not an 11-character id, so the film store asks nothing of the network.
    private val episode = SongItem("yt:episode-test", "An episode", "A host", "A show", 3_600_000L, Color.Black, IntArray(0), emptyList(),
        scope = "guest", isEpisode = true)

    @Test fun skipsPlayAndCloseDispatchTheirCommands() = withOffscreenUi { ui ->
        val sent = mutableListOf<DesktopCommand>()
        val position = mutableLongStateOf(600_000L)
        val snapshot = HostSnapshot(currentTrack = episode, isPlaying = true)
        val scene = ImageComposeScene(1280, 900, Density(1f), ui) {
            RiffTheme(true) { EpisodePlayerRedesign(snapshot, position, { 1f }, { sent += it }) }
        }
        var frame = 0L
        suspend fun frames() { repeat(6) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close(); delay(10) } }
        fun nodes(): List<SemanticsNode> { fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::all)
            return scene.semanticsOwners.flatMap { all(it.rootSemanticsNode) } }
        fun tagged(tag: String) = nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        suspend fun click(tag: String) { val at = tagged(tag).boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons()); frames() }
        try {
            frames()
            for (tag in listOf("episode_player", "episode_film", "episode_mode", "episode_speed", "episode_queue")) tagged(tag)
            assertTrue(scene.renderedText().any { it.contains("10:00") }, "the clock says where the episode is")
            // Owner's bug round, 10 December 2026. FP5: Listen shows the episode's picture 16:9, not square.
            val picture = tagged("episode_picture").boundsInRoot
            assertEquals(16f / 9f, picture.width / picture.height, .02f, "Listen picture $picture")
            // PC2: More sits below the window controls' strip, not under Close.
            assertTrue(tagged("episode_more").boundsInRoot.top >= RiffDesktop.captionRowHeight.value, "More ${tagged("episode_more").boundsInRoot}")
            // PC1: the queue is a card inside the window's edge, not a slab against it.
            click("episode_queue")
            val queue = tagged("episode_queue_panel").boundsInRoot
            assertTrue(queue.right <= 1280f - RiffEpisodePlayer.queueInset.value + .5f && queue.top >= RiffDesktop.captionRowHeight.value, "queue $queue")
            click("episode_queue")
            click("episode_back"); click("episode_forward"); click("episode_play"); click("episode_close")
            assertEquals(listOf(DesktopCommand.SeekTo(585_000L), DesktopCommand.SeekTo(630_000L), DesktopCommand.TogglePlayPause,
                DesktopCommand.CloseFocusedPlayer), sent)
        } finally { scene.close() }
    }

    /** Owner's bug round, 10 December 2026: FP2, a video opens in Watch; FP4, enlarging it opens the Theater with its controls. */
    @Test fun aVideoOpensInWatchAndEnlargesIntoTheTheater() = withOffscreenUi { ui ->
        EpisodeWatch.watch = false
        val sent = mutableListOf<DesktopCommand>()
        val video = episode.copy(isEpisode = false, isVideo = true)
        val snapshot = HostSnapshot(currentTrack = video, isPlaying = true)
        var full = false
        val scene = ImageComposeScene(1280, 900, Density(1f), ui) {
            androidx.compose.runtime.CompositionLocalProvider(LocalWindowFullScreen provides { full = it }) {
                RiffTheme(true) { EpisodePlayerRedesign(snapshot, mutableLongStateOf(600_000L), { 1f }, { sent += it }, watchFirst = true,
                    onClose = { sent += DesktopCommand.NavigateBack }) }
            }
        }
        var frame = 0L
        suspend fun frames() { repeat(6) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close(); delay(10) } }
        fun nodes(): List<SemanticsNode> { fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::all)
            return scene.semanticsOwners.flatMap { all(it.rootSemanticsNode) } }
        fun has(tag: String) = nodes().any { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        fun tagged(tag: String) = nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        suspend fun click(tag: String) { val at = tagged(tag).boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons()); frames() }
        try {
            frames()
            assertTrue(EpisodeWatch.watch, "a video opens in Watch")
            click("episode_full_open")
            assertTrue(has("fs_player") && full, "the Theater fills the screen")
            // Owner, 12 December 2026: the phone's layout, with icons for settings, a back button and leave full screen.
            for (tag in listOf("fs_back", "fs_settings", "fs_back15", "fs_fwd30", "fs_play", "fs_volume", "fs_speed", "fs_lock", "room_full_close"))
                assertTrue(has(tag), "Theater has $tag")
            click("fs_settings")
            assertTrue(has("fs_settings_panel") && !has("fs_captions"), "settings slide in; captions come back when they work")
            click("fs_settings_close")
            click("fs_fwd30")
            assertEquals(DesktopCommand.SeekTo(630_000L), sent.last())
            scene.sendKeyEvent(androidx.compose.ui.input.key.KeyEvent(androidx.compose.ui.input.key.Key.Escape, androidx.compose.ui.input.key.KeyEventType.KeyDown)); frames()
            assertTrue(!has("fs_player") && !full, "Escape leaves the Theater")
            click("episode_close")
            assertEquals(DesktopCommand.NavigateBack, sent.last())
        } finally { scene.close(); EpisodeWatch.watch = false }
    }
}
