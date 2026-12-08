@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Recovery R4.8: the full player. The right column is the phone's order, the output row puts This PC and Cast on the left
 * and lyrics, queue and mini-player on the right, the … menu carries the eleven rows in two groups, and Escape and the ⌄
 * close it without touching the page below. Offscreen; no window.
 */
class FullPlayerTest {
    private class Rig(val scene: ImageComposeScene, val dispatch: MutableList<DesktopCommand>,
        val closed: MutableList<Boolean>) {
        private var frame = 0L
        suspend fun settle(frames: Int = 12) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        fun descriptions(): List<String> = nodes().flatMap {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
        fun node(description: String): SemanticsNode = nodes().first {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d == description }
        }
        fun text(): List<String> = scene.renderedText()
        fun click(description: String) {
            val at = node(description).boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
        }
    }

    private val song = FixtureTracks.all.first().copy(title = "Cinnamon Girl", artist = "Lana Del Rey", album = "Norman")

    private fun withPlayer(width: Int = 1440, height: Int = 900, open: Boolean = true,
        lyric: String? = "And the sky turned over", track: SongItem = song,
        showStatsForNerds: Boolean = true, snapshot: HostSnapshot? = null, block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val dispatch = mutableListOf<DesktopCommand>()
        val closed = mutableListOf<Boolean>()
        val position = mutableStateOf(42_000L)
        val state = snapshot?.let { fullPlayerState(it, lyric) } ?: FullPlayerState(track, true, false, .6f, false, RepeatMode.Off, false, true,
            visualizerShown = false, sleepText = null, outputName = "This PC", lyricLine = lyric,
            showStatsForNerds = showStatsForNerds)
        val scene = ImageComposeScene(width, height, Density(1f), ui) {
            RiffTheme(false) {
                Box(Modifier.fillMaxSize()) {
                    RiffFullPlayer(state, position, progress = 1f, onClose = { closed += true },
                        dispatch = { dispatch += it }, onSeek = { dispatch += DesktopCommand.SeekTo(it) },
                        onTogglePlay = { dispatch += DesktopCommand.TogglePlayPause },
                        onNext = { dispatch += DesktopCommand.NextTrack },
                        onPrevious = { dispatch += DesktopCommand.PreviousTrack },
                        onToggleShuffle = { dispatch += DesktopCommand.ToggleShuffle },
                        onToggleRepeat = { dispatch += DesktopCommand.ToggleRepeat },
                        onVolume = { dispatch += DesktopCommand.SetVolume(it) }, onLike = { dispatch += DesktopCommand.ToggleSavedTrack(song) },
                        onLyrics = { dispatch += DesktopCommand.ToggleInspector(InspectorTab.Lyrics) },
                        onQueue = { dispatch += DesktopCommand.ToggleInspector(InspectorTab.Queue) },
                        onMiniPlayer = { dispatch += DesktopCommand.SetWindowMode(WindowMode.MiniCompact) })
                }
            }
        }
        try { block(Rig(scene, dispatch, closed)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun anEligibleUnlikedSongStillShowsTheLikeAction() = withPlayer(snapshot = HostSnapshot(
        currentTrack = song.copy(id = "youtube:fx000000001", scope = "guest"),
        accountState = AccountState.SignedIn(fakeMusicProfile),
        accountToken = accountWriteUiToken,
        isCurrentTrackSaved = false,
    )) { rig ->
        rig.settle()
        assertTrue("Like" in rig.descriptions())
        assertFalse("Remove like" in rig.descriptions())
    }

    @Test fun aLikedSongShowsTheRemoveLikeAction() = withPlayer { rig ->
        rig.settle()
        assertTrue("Remove like" in rig.descriptions())
    }

    @Test fun theRightColumnIsThePhonesOrder() = withPlayer { r ->
        r.settle()
        val order = listOf("Player title", "Lyrics", "Playback seek slider", "Shuffle", "Volume", "This PC")
        // Owner, 20 November (bug 8): without lyrics the row stays empty; it never says "No lyrics".
        assertTrue(r.descriptions().none { it.startsWith("Current lyric") })
        val descriptions = r.descriptions()
        order.forEach { name ->
            assertTrue(descriptions.any { it.startsWith(name) }, "missing $name: $descriptions")
        }
        val tops = order.map { name -> r.nodes().first {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d.startsWith(name) }
        }.boundsInRoot.top }
        assertEquals(tops.sorted(), tops, "title, lyric, seek, transport, volume, output row run down the column")
        assertTrue("Pause" in descriptions || "Play" in descriptions, "the play circle is there")
    }

    // The desktop has no Cast (owner review, 19 November): the output sits alone on the left.
    /** Owner, 21 November 2026: the phone's bottom row, lyrics, the output and the queue in three equal cells. */
    @Test fun theBottomRowIsThePhonesLyricsOutputAndQueue() = withPlayer { r ->
        r.settle()
        val row = listOf("Lyrics", "This PC", "Queue")
        row.forEach { assertTrue(it in r.descriptions(), "missing $it: ${r.descriptions()}") }
        val bounds = row.map { name -> r.nodes().last {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d == name }
        }.boundsInRoot }
        val xs = bounds.map { it.left }
        assertEquals(xs.sorted(), xs, "lyrics, then the output, then the queue")
        val widths = bounds.map { it.width }
        assertTrue(widths.max() - widths.min() < 2f, "three equal cells: $widths")
        assertTrue("Mini-player" in r.descriptions(), "the mini-player button moved to the top corner")
        assertFalse("Cast" in r.descriptions(), "no Cast on the desktop")
    }

    @Test fun theMenuHasTheTwoGroupsAndElevenRowsInThePhonesWords() = withPlayer { r ->
        r.settle()
        // The … circle opens the menu.
        val more = r.nodes().first {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d == "More song options" }
        }
        r.scene.sendPointerEvent(PointerEventType.Press, more.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
        r.scene.sendPointerEvent(PointerEventType.Release, more.boundsInRoot.center, buttons = PointerButtons())
        r.settle(4)
        val text = r.text()
        val expected = listOf(
            "About this song", "Add to playlist", "Share song",
            "View album", "View artist",
            "Playback tools", "Stats for nerds", "History in Encore",
        )
        val positions = expected.map { word -> text.indexOfFirst { it == word } }
        assertTrue(positions.all { it >= 0 }, "the menu has every row in the locked words: $text")
        assertEquals(positions.sorted(), positions, "the rows keep the locked order: $text")
        // Opening Playback tools reveals Sleep timer, Playback speed, Sing, Equalizer in its submenu.
        val tools = r.nodes().first {
            it.config.getOrNull(SemanticsProperties.TestTag) == "player_menu_playback_tools"
        }
        r.scene.sendPointerEvent(PointerEventType.Press, tools.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
        r.scene.sendPointerEvent(PointerEventType.Release, tools.boundsInRoot.center, buttons = PointerButtons())
        r.settle(4)
        val subText = r.text()
        for (item in listOf("Sleep timer", "Playback speed", "Sing", "Equalizer")) {
            assertTrue(item in subText, "Playback tools submenu contains '$item': $subText")
        }
    }

    @Test fun escapeAndTheCloseButtonCloseIt() = withPlayer { r ->
        r.settle()
        r.click("Close the player")
        r.settle(2)
        assertEquals(listOf(true), r.closed, "⌄ closes the player")
        r.scene.sendKeyEvent(androidx.compose.ui.input.key.KeyEvent(androidx.compose.ui.input.key.Key.Escape,
            androidx.compose.ui.input.key.KeyEventType.KeyDown))
        r.settle(2)
        assertEquals(listOf(true, true), r.closed, "Escape closes the player")
    }

    @Test fun theStackThresholdSplitsAtAspectOnePointTwoFive() {
        assertTrue(playerStacks(900f, 900f), "900 x 900 stacks as on the phone")
        assertTrue(playerStacks(960f, 900f), "960 x 900 is still narrower than the split")
        assertFalse(playerStacks(1440f, 900f), "1440 x 900 is the 9 : 7 split")
        assertFalse(playerStacks(1000f, 800f), "1000 x 800 is exactly at the threshold and splits")
    }

    @get:org.junit.Rule internal val hosts = DesktopHostTestFixture()

    @Test fun openingThePlayerDoesNotPushHistoryAndBackClosesIt() {
        runBlocking {
            val host = hosts.create()
            val before = host.state.value
            assertFalse(before.canNavigateBack)
            host.dispatch(DesktopCommand.OpenFocusedPlayer)
            host.dispatch(DesktopCommand.CloseFocusedPlayer)
            val opened = host.state.value
            assertFalse(opened.playerOpen, "the close command clears the overlay")
            assertFalse(opened.canNavigateBack, "opening and closing the player never adds a history entry")
            assertEquals(before.currentRoute, opened.currentRoute, "the page under the player is untouched")
            host.dispatch(DesktopCommand.OpenFocusedPlayer)
            assertTrue(host.state.value.playerOpen, "the command opens the overlay")
            host.dispatch(DesktopCommand.NavigateBack)
            assertFalse(host.state.value.playerOpen, "Back closes the player first")
            assertEquals(before.currentRoute, host.state.value.currentRoute, "and leaves the page where it was")
        }
    }

    @Test fun signedInYoutubeSongMenuOffersDownloadSingShareAndPin() {
        val signedInTrack = song.copy(
            id = "youtube:AbCdEfGhIjK",
            sourcePath = "youtube:AbCdEfGhIjK",
            scope = musicScopeFor("player-menu"),
        )
        assertTrue(canDownloadSong(signedInTrack), "signed-in non-live YouTube Music songs can be downloaded")
        assertFalse(canDownloadSong(signedInTrack.copy(isLive = true)), "live streams cannot be downloaded")
        withPlayer(track = signedInTrack) { r ->
            r.settle()
            r.click("More song options")
            r.settle(4)
            val text = r.text()
            for (expected in listOf("Download", "Share song", "Pin to speed dial", "Playback tools")) {
                assertTrue(expected in text, "expected '$expected' in full player menu: $text")
            }
            assertFalse("Copy song.link" in text, "song.link must not appear in full player menu: $text")
            val downloadNode = r.nodes().first { node ->
                node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick) != null && (
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Download" } ||
                        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == "Download" }
                    )
            }
            assertTrue(downloadNode.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.action?.invoke() == true)
            r.settle(2)
            assertTrue(r.dispatch.any { it == DesktopCommand.DownloadTrack(signedInTrack) }, "clicking Download dispatches DownloadTrack")
        }
    }

    @Test fun statsForNerdsRowRespectsShowStatsForNerdsSetting() {
        withPlayer(showStatsForNerds = false) { r ->
            r.settle()
            r.click("More song options")
            r.settle(4)
            assertFalse("Stats for nerds" in r.text(), "Stats for nerds should hide when disabled in Settings: ${r.text()}")
        }
    }
}
