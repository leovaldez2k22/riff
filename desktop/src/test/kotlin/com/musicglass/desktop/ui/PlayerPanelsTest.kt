@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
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
 * Recovery R4.9: the full player's panels. The artwork never moves; the slim strip appears only while a panel is open;
 * ✕ goes back to the controls (and DJ order's back to the queue); the bar's lyrics button opens the player at lyrics.
 */
class PlayerPanelsTest {
    @get:org.junit.Rule internal val hosts = DesktopHostTestFixture()

    private val song = FixtureTracks.all.first().copy(title = "Cinnamon Girl", artist = "Lana Del Rey")

    private class Rig(val scene: ImageComposeScene, val panels: MutableList<PlayerPanel>, val node: (String) -> SemanticsNode?,
        val text: () -> List<String>, val settle: suspend (Int) -> Unit, val click: (String) -> Unit)

    private fun withOverlay(initial: PlayerPanel = PlayerPanel.Controls,
        block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val panels = mutableListOf<PlayerPanel>()
        var panel by mutableStateOf(initial)
        val host = hosts.create()
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(false) {
                CompositionLocalProvider(LocalPlayerBarArtwork provides remember { mutableStateOf<Rect?>(null) },
                    LocalDesktopHost provides host,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    Box(Modifier.fillMaxSize()) {
                        RiffFullPlayer(
                            state = FullPlayerState(song, true, false, .6f, false, RepeatMode.Off, false, true, false,
                                false, null, "This PC", null),
                            position = remember { mutableStateOf(0L) }, progress = 1f, onClose = {}, dispatch = {},
                            onSeek = {}, onTogglePlay = {}, onNext = {}, onPrevious = {}, onToggleShuffle = {},
                            onToggleRepeat = {}, onVolume = {}, onLike = {}, onLyrics = { panels += PlayerPanel.Lyrics; panel = PlayerPanel.Lyrics },
                            onQueue = { panels += PlayerPanel.Queue; panel = PlayerPanel.Queue }, onMiniPlayer = {},
                            panel = panel, onPanel = { panels += it; panel = it })
                    }
                }
            }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        fun node(description: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d.toString() == description }
        }
        fun click(description: String) {
            val n = node(description) ?: error("no $description in ${nodes().map { it.config.getOrNull(SemanticsProperties.ContentDescription) }}")
            scene.sendPointerEvent(PointerEventType.Press, n.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, n.boundsInRoot.center, buttons = PointerButtons())
        }
        var frame = 0L
        suspend fun settle(frames: Int = 8) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        try {
            block(Rig(scene, panels, ::node, { scene.renderedText() }, ::settle, ::click))
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    // Owner, 19 November: the record spins above the controls; when the queue or lyrics take the column it goes away
    // with them and comes back when they close. The artwork on the left never moves.
    @Test fun queueReplacesTheControlsAndTheRecordWhileTheArtworkStaysPut() = withOverlay { r ->
        r.settle(8)
        val before = r.node("Player artwork")?.boundsInRoot
        assertTrue(r.node("Turntable") != null, "the record is there with the controls")
        r.click("Queue")
        r.settle(45)
        val after = r.node("Player artwork")?.boundsInRoot
        assertTrue(r.node("Seek") == null, "owner, 20 November: no bar under the queue")
        assertTrue(r.node("Back to the controls") != null, "✕ returns to the controls")
        assertTrue(r.node("Turntable") == null, "the record goes away while the queue is open")
        assertEquals(before, after, "the artwork never moves when the column swaps")
        r.click("Back to the controls")
        r.settle(45)
        assertTrue(r.node("Turntable") != null, "and the record comes back when it closes")
    }

    @Test fun lyricsHaveNoBottomBarAndTheirOwnWayBack() = withOverlay { r ->
        r.settle(8)
        r.click("Lyrics")
        r.settle(45)
        assertTrue(r.node("Seek") == null, "owner, 20 November: no bar under the lyrics")
        r.click("Back to the controls")
        r.settle(45)
        assertTrue(PlayerPanel.Controls in r.panels, "the lyrics' ✕ returns to the controls")
    }

    @Test fun closeGoesBackToTheControlsAndDjOrderBackToTheQueue() = withOverlay(initial = PlayerPanel.DjOrder) { r ->
        r.settle(8)
        r.click("Back to the queue")
        r.settle(8)
        assertTrue(PlayerPanel.Queue in r.panels, "DJ order's ✕ returns to the queue")
        r.click("Back to the controls")
        r.settle(8)
        assertTrue(PlayerPanel.Controls in r.panels, "the queue's ✕ returns to the controls")
    }

    // Owner, 21 November 2026 (queue markup, from the phone): four glass buttons, "Continue playing" and History.
    @Test fun theQueueHasItsFourButtonsAndContinuePlaying() = withOverlay(initial = PlayerPanel.Queue) { r ->
        r.settle(8)
        listOf("Shuffle off", "Repeat off", "Refresh suggestions", "DJ order").forEach {
            assertTrue(r.node(it) != null, "the button $it")
        }
        assertTrue("Continue playing" in r.text() && "History" in r.text(), "the heading and History: ${r.text()}")
        assertTrue(r.node("Queue options") == null && r.node("More Actions") == null, "no … menus")
        r.click("DJ order")
        r.settle(6)
        assertEquals(PlayerPanel.DjOrder, r.panels.last(), "the waveform button opens DJ order")
    }

    // Owner, 21 November 2026 (lyrics markup): the song and its artist head the lyrics.
    @Test fun theLyricsAreHeadedByTheSong() = withOverlay(initial = PlayerPanel.Lyrics) { r ->
        r.settle(8)
        assertTrue("Cinnamon Girl" in r.text() && "Lana Del Rey" in r.text(), "the song heads the lyrics: ${r.text()}")
    }

    @Test fun theBarsLyricsButtonOpensThePlayerAtLyrics() {
        val host = hosts.create()
        assertFalse(host.state.value.playerOpen)
        host.dispatch(DesktopCommand.OpenPlayerPanel(PlayerPanel.Lyrics))
        assertTrue(host.state.value.playerOpen)
        assertEquals(PlayerPanel.Lyrics, host.state.value.playerPanel)
        host.dispatch(DesktopCommand.SetPlayerPanel(PlayerPanel.Queue))
        assertEquals(PlayerPanel.Queue, host.state.value.playerPanel)
        host.dispatch(DesktopCommand.CloseFocusedPlayer)
        assertFalse(host.state.value.playerOpen)
    }
}
