@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Recovery R4.8 (M23, M24): the artwork's flight. The rect is the bar's at 0, the square at 1 and in between half-way;
 * reduced motion starts at the square; closing takes the overlay away and hands the artwork back to the bar. Offscreen.
 */
class PlayerMorphTest {
    private val song = FixtureTracks.all.first()
    private val barRect = Rect(100f, 800f, 160f, 860f)
    private val squareRect = Rect(0f, 0f, 900f, 900f)

    @Test fun theArtworkRectRunsFromTheBarToTheSquare() {
        assertEquals(barRect, playerArtworkRect(barRect, squareRect, 0f))
        assertEquals(squareRect, playerArtworkRect(barRect, squareRect, 1f))
        val half = playerArtworkRect(barRect, squareRect, .5f)
        assertTrue(half.left <= barRect.left && half.left >= squareRect.left, "the left edge is between")
        assertTrue(half.right >= barRect.right && half.right <= squareRect.right, "the right edge is between")
        assertTrue(half.top <= barRect.top && half.top >= squareRect.top, "the top edge is between")
        assertTrue(half.bottom >= barRect.bottom && half.bottom <= squareRect.bottom, "the bottom edge is between")
        assertTrue(half.width > barRect.width && half.width < squareRect.width, "it grows from 60 to 900")
        assertEquals(barRect, playerArtworkRect(barRect, squareRect, -1f), "progress is clamped")
    }

    private fun boundsOf(nodes: List<SemanticsNode>, description: String): Rect? = nodes.firstOrNull { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.toString() == description }
    }?.boundsInRoot

    private class PlayerRig(val scene: ImageComposeScene, val nodes: () -> List<SemanticsNode>,
        val settle: suspend (Int) -> Unit, val open: (Boolean) -> Unit)

    private fun withPlayer(reduced: Boolean = false, progress: Float = 1f, barArt: Rect? = null,
        block: suspend (PlayerRig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        var scene: ImageComposeScene? = null
        var frame = 0L
        suspend fun settle(frames: Int = 1) {
            repeat(frames) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); yield()
                scene!!.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene!!.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(reduced) {
                val barArtwork = remember { mutableStateOf(barArt) }
                CompositionLocalProvider(LocalPlayerBarArtwork provides barArtwork) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.size(RiffPlayerBar.artwork).offset(x = 100.dp, y = 800.dp)
                            .semantics { contentDescription = "Bar artwork" })
                        RiffFullPlayer(
                            state = FullPlayerState(song, true, false, .5f, false, RepeatMode.Off, false, false,
                                false, null, "This PC", null),
                            position = remember { mutableStateOf(0L) }, progress = progress, onClose = {},
                            dispatch = {}, onSeek = {}, onTogglePlay = {}, onNext = {}, onPrevious = {},
                            onToggleShuffle = {}, onToggleRepeat = {}, onVolume = {}, onLike = {}, onLyrics = {},
                            onQueue = {}, onMiniPlayer = {})
                    }
                }
            }
        }
        try { block(PlayerRig(scene!!, ::nodes, ::settle, {})) } finally { scene!!.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun atTheStartTheArtworkIsStillTheBars() = withPlayer(progress = 0f, barArt = barRect) { rig ->
        rig.settle(3)
        val art = boundsOf(rig.nodes(), "Player artwork")
        assertNotNull(art)
        assertEquals(barRect.width, art.width, 2f, "the player's artwork starts at the bar's size")
        assertEquals(barRect.height, art.height, 2f)
    }

    @Test fun whenOpenTheArtworkIsTheSquare() = withPlayer(progress = 1f, barArt = barRect) { rig ->
        rig.settle(3)
        val art = boundsOf(rig.nodes(), "Player artwork")
        assertNotNull(art)
        assertTrue(art.height in 895f..905f, "the square is the window's height: ${art.height}")
        assertTrue(art.left < 5f && art.top < 5f, "and starts at the top left: ${art.left}, ${art.top}")
    }

    @Test fun reducedMotionStartsAtTheSquare() = withPlayer(reduced = true, progress = 0f, barArt = barRect) { rig ->
        rig.settle(3)
        val art = boundsOf(rig.nodes(), "Player artwork")
        assertNotNull(art)
        assertTrue(art.height > 800f, "no bounds animation: the artwork is the square from the first frame")
    }

    @Test fun closingTakesTheOverlayAwayAndLeavesTheBarArtwork() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        var frame = 0L
        val snapshot = mutableStateOf(HostSnapshot(currentTrack = song, playerOpen = true))
        var scene: ImageComposeScene? = null
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene!!.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        fun has(description: String) = nodes().any {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d.toString() == description }
        }
        scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(false) {
                RiffPlayerHost(snapshot.value, remember { mutableStateOf(0L) }, {}) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.size(RiffPlayerBar.artwork).offset(x = 100.dp, y = 800.dp)
                            .semantics { contentDescription = "Bar artwork" })
                    }
                }
            }
        }
        fun settle(frames: Int) {
            repeat(frames) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                scene!!.render(++frame * 16_666_667).close() }
        }
        try {
            settle(5)
            assertTrue(has("Player artwork"), "the overlay opens from the command's state")
            snapshot.value = snapshot.value.copy(playerOpen = false)
            settle(60)
            assertTrue(!has("Player artwork"), "the overlay is gone after its closing motion")
            assertTrue(has("Bar artwork"), "the bar's artwork is back in its place")
        } finally { scene!!.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun ghostPlayerNeverStealsKeyboardFocus() = withOffscreenUi { ui ->
        var frame = 0L
        val showGhost = mutableStateOf(false)
        var fieldFocused = false
        val fieldFocus = FocusRequester()
        val scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(false) {
                Box(Modifier.fillMaxSize()) {
                    if (showGhost.value) {
                        RiffFullPlayer(
                            state = FullPlayerState(song, false, false, .5f, false, RepeatMode.Off, false, false,
                                false, null, "This PC", null),
                            position = remember { mutableStateOf(0L) }, progress = 1f, onClose = {},
                            dispatch = {}, onSeek = {}, onTogglePlay = {}, onNext = {}, onPrevious = {},
                            onToggleShuffle = {}, onToggleRepeat = {}, onVolume = {}, onLike = {}, onLyrics = {},
                            onQueue = {}, onMiniPlayer = {}, ghost = true)
                    }
                    Box(Modifier.size(80.dp).focusRequester(fieldFocus).onFocusChanged { fieldFocused = it.isFocused }.focusable())
                    LaunchedEffect(Unit) { fieldFocus.requestFocus() }
                }
            }
        }
        suspend fun settle(frames: Int) {
            repeat(frames) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                yield()
                scene.render(++frame * 16_666_667).close()
            }
        }
        try {
            settle(4)
            assertTrue(fieldFocused, "the foreground control holds focus before the ghost mounts")
            showGhost.value = true
            settle(6)
            assertTrue(fieldFocused, "mounting the hidden ghost player must not steal focus")
        } finally { scene.close() }
    }
}
