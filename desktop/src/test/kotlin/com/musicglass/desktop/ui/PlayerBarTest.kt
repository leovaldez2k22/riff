@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Recovery R4.7 (vision 1.3): the floating player bar. Exactly the left block, the transport over the seek bar and the
 * five right-hand controls in the owner's order; queue, Cast, the mini-player and replay are not on the bar. Offscreen;
 * no window.
 */
class PlayerBarTest {
    private class Rig(val scene: ImageComposeScene, val calls: MutableList<String>,
        val opened: MutableList<Float> = mutableListOf()) {
        private var frame = 0L
        suspend fun settle(frames: Int = 8) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        fun descriptions(): List<String> = nodes().flatMap {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }.map { it.toString() }
        fun node(description: String): SemanticsNode = nodes().first {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { line -> line.toString() == description }
        }
        fun click(description: String) {
            val at = node(description).boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
        }
    }

    private fun withBar(width: Int = 960, height: Int = 400, playWhenReady: Boolean = false,
        failure: String? = null, sing: Boolean = false, heightPx: Int = 0,
        pressPlay: Boolean = false, block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val calls = mutableListOf<String>()
        val position = mutableStateOf(42_000L)
        val scene = ImageComposeScene(width, height, Density(1f), ui) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        Spacer(Modifier.weight(1f))
                        PlayerBar(FixtureTracks.all.first(), playWhenReady, false, position, .5f, false,
                            RepeatMode.Off, sing,
                            onTogglePlay = { calls += "play" }, onNext = { calls += "next" },
                            onPrevious = { calls += "previous" }, onSeek = { calls += "seek" },
                            onVolumeChange = { calls += "volume $it" }, onToggleShuffle = { calls += "shuffle" },
                            onToggleRepeat = { calls += "repeat" }, onOpenFocusedPlayer = { calls += "player" },
                            onLyrics = { calls += "lyrics" }, onSing = { calls += "sing" },
                            playbackFailure = failure)
                    }
                }
            }
        }
        try { block(Rig(scene, calls)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    /** Owner, 19 November 2026 (Home picture): transport on the left, the song in the middle, the toggles on the right. */
    @Test fun theRightHandControlsKeepThePicturesOrderAndNothingElse() = withBar { r ->
        r.settle()
        // Owner, 21 November 2026: no Sing in the bar.
        val order = listOf("Lyrics", "Volume", "Repeat: Off", "Shuffle", "Expand the player")
        val descriptions = r.descriptions()
        order.forEach { assertTrue(it in descriptions, "missing $it: $descriptions") }
        val xs = order.map { r.node(it).boundsInRoot.left }
        assertEquals(xs.sorted(), xs, "the controls read left to right as $order")
        listOf("Sing", "Queue", "Cast", "Mini-player", "Replay", "More player options").forEach { label ->
            assertFalse(label in descriptions, "$label is not a bar control: $descriptions")
        }
        // The transport is on the left, the toggles on the right half.
        assertTrue(r.node("Play").boundsInRoot.center.x < 200f, "the transport sits on the left")
        assertTrue(r.node("Volume").boundsInRoot.left > 600f, "the toggles are on the right")
        assertTrue("More for this song" in descriptions, "the song's menu sits beside the heart")
    }

    @Test fun clickingTheArtworkOrTitleOpensTheFullPlayer() = withBar { r ->
        r.settle()
        val middle = r.node("Open the player").boundsInRoot
        r.click("Open the player")
        r.settle()
        assertEquals(listOf("player"), r.calls, "the artwork and title open the player")
        assertTrue(middle.width > 150f && middle.height >= 52f, "the artwork and both lines are the target")
        r.click("Expand the player")
        r.settle()
        assertEquals(listOf("player", "player"), r.calls, "the arrow opens it too")
    }

    @Test fun aFailureShowsItsMessageAndTurnsPlayIntoRetry() = withBar(failure = "The audio device was lost") { r ->
        r.settle()
        assertTrue("Retry" in r.descriptions(), "play becomes Retry: ${r.descriptions()}")
        assertTrue("The audio device was lost" in r.scene.renderedText(), "the failure replaces the artist line")
        assertFalse("Play" in r.descriptions())
        r.click("Retry")
        r.settle()
        assertEquals(listOf("play"), r.calls, "Retry dispatches the same rebuild Play does")
    }

    /** Owner, 21 November 2026: Sing left the bar; it stays in the full player's tools, even while it is on. */
    @Test fun singIsNotInTheBarEvenWhenItIsOn() = withBar(sing = true) { r ->
        r.settle()
        assertFalse("Sing" in r.descriptions(), "no Sing button: ${r.descriptions()}")
        assertTrue("Repeat: Off" in r.descriptions())
    }

    @Test fun theTransportStillSeeksAndChangesTrack() = withBar(playWhenReady = true) { r ->
        r.settle()
        assertTrue("Pause" in r.descriptions(), "playing shows Pause: ${r.descriptions()}")
        r.click("Previous"); r.click("Next"); r.click("Pause")
        r.settle()
        assertEquals(listOf("previous", "next", "play"), r.calls)
    }

    @Test fun moreMenuMatchesFullPlayerAndOmitsSongLink() = withBar(height = 800) { r ->
        r.settle()
        r.click("More for this song")
        r.settle(4)
        val text = r.scene.renderedText()
        for (expected in listOf("Playback tools", "Sleep timer", "Playback speed", "Sing", "Equalizer",
            "This song", "Add to playlist", "Share YouTube Music link")) {
            assertTrue(expected in text, "expected '$expected' in player bar menu: $text")
        }
        assertFalse("Copy song.link" in text, "song.link must not appear in player bar menu: $text")
    }

    @Test fun expandButtonClearsSeekBarAndRespondsNearTopEdgeWhenDurationUnknown() = withOffscreenUi { ui ->
        val calls = mutableListOf<String>()
        val position = mutableStateOf(0L)
        val freshSong = FixtureTracks.all.first().copy(durationMs = 0L)
        val scene = ImageComposeScene(960, 400, Density(1f), ui) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        Spacer(Modifier.weight(1f))
                        PlayerBar(freshSong, true, true, position, .5f, false, RepeatMode.Off, false,
                            onTogglePlay = { calls += "play" }, onNext = { calls += "next" },
                            onPrevious = { calls += "previous" }, onSeek = { calls += "seek" },
                            onVolumeChange = { calls += "volume" }, onToggleShuffle = { calls += "shuffle" },
                            onToggleRepeat = { calls += "repeat" }, onOpenFocusedPlayer = { calls += "player" },
                            onLyrics = { calls += "lyrics" }, onSing = { calls += "sing" })
                    }
                }
            }
        }
        try {
            val r = Rig(scene, calls)
            r.settle()
            val expand = r.node("Expand the player").boundsInRoot
            val seek = r.nodes().first {
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { line -> line.toString().startsWith("Playback seek slider") }
            }.boundsInRoot
            assertTrue(seek.bottom < expand.top, "seek bar bottom (${seek.bottom}) must stay clear above Expand top (${expand.top})")
            // Click near the upper region of Expand the player: must open immediately on first click.
            val upper = Offset(expand.center.x, expand.top + 3f)
            scene.sendPointerEvent(PointerEventType.Press, upper, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, upper, buttons = PointerButtons())
            r.settle(2)
            assertEquals(listOf("player"), calls, "upper area of Expand the player must trigger on first click")
        } finally { scene.close() }
    }

    @Test fun singleClickWithSlightMouseMovementStillFiresOnPlayerBar() = withBar { r ->
        r.settle()
        val expand = r.node("Expand the player").boundsInRoot.center
        r.scene.sendPointerEvent(PointerEventType.Press, expand, buttons = PointerButtons(isPrimaryPressed = true))
        r.scene.sendPointerEvent(PointerEventType.Move, expand + Offset(2f, 1.5f), buttons = PointerButtons(isPrimaryPressed = true))
        r.scene.sendPointerEvent(PointerEventType.Release, expand + Offset(2f, 1.5f), buttons = PointerButtons())
        r.settle(2)
        assertEquals(listOf("player"), r.calls, "blockInputBehind must not consume Move and cancel a single click with mouse jitter")

        val play = r.node("Play").boundsInRoot.center
        r.scene.sendPointerEvent(PointerEventType.Press, play, buttons = PointerButtons(isPrimaryPressed = true))
        r.scene.sendPointerEvent(PointerEventType.Move, play + Offset(-2f, 2f), buttons = PointerButtons(isPrimaryPressed = true))
        r.scene.sendPointerEvent(PointerEventType.Release, play + Offset(-2f, 2f), buttons = PointerButtons())
        r.settle(2)
        assertEquals(listOf("player", "play"), r.calls, "Play button must also respond to single click with slight mouse movement")
    }
}
