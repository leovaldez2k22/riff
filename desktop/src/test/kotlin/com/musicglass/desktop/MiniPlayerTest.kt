@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R4.10: the mini player's controls and the tray's labels. Compact has the artwork, title, previous/play/next/
 * like and the pin and back buttons (no lyrics button since 20 November 2026); expanded shows the lyrics and the controls; back asks for the full player.
 * Offscreen; no window.
 */
class MiniPlayerTest {
    private val song = FixtureTracks.all.first().copy(title = "Cinnamon Girl", artist = "Lana Del Rey")

    private class Rig(val scene: ImageComposeScene, val calls: MutableList<String>) {
        private var frame = 0L
        suspend fun settle(frames: Int = 8) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        fun descriptions() = nodes().flatMap {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }.map { it.toString() }
        fun click(description: String) {
            val node = nodes().first {
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d.toString() == description }
            }
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private fun withMini(expanded: Boolean, pinned: Boolean = false, saved: Boolean = false,
        block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val calls = mutableListOf<String>()
        val scene = ImageComposeScene(if (expanded) 360 else 360, if (expanded) 460 else 132, Density(1f), ui) {
            RiffTheme(false) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    Box(Modifier.fillMaxSize()) {
                        MiniPlayerContent(song, true, false, remember { mutableStateOf(42_000L) }, .5f, expanded, pinned,
                            saved, onTogglePlay = { calls += "play" }, onNext = { calls += "next" },
                            onPrevious = { calls += "previous" }, onSeek = { calls += "seek" },
                            onToggleAlwaysOnTop = { calls += "pin" }, onToggleExpand = { calls += "expand" },
                            onRestoreMain = { calls += "restore" }, onToggleLike = { calls += "like" })
                    }
                }
            }
        }
        try { block(Rig(scene, calls)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun compactHasEveryControlTheVisionLists() = withMini(expanded = false) { r ->
        r.settle()
        val descriptions = r.descriptions()
        listOf("Previous", "Pause", "Next", "Like", "Back to the full window", "Always on top").forEach {
            assertTrue(it in descriptions, "missing $it: $descriptions")
        }
        // Owner, 20 November 2026: no Lyrics (Sing) button on the mini player.
        assertTrue("Lyrics" !in descriptions, "the Lyrics button is gone: $descriptions")
        r.click("Previous"); r.click("Next"); r.click("Pause"); r.click("Like"); r.click("Always on top")
        r.click("Back to the full window")
        r.settle()
        assertEquals(listOf("previous", "next", "play", "like", "pin", "restore"), r.calls, "a control's click opens nothing else")
    }

    @Test fun aClickOnEmptySpaceOpensTheFullPlayer() = withMini(expanded = false) { r ->
        r.settle()
        val at = androidx.compose.ui.geometry.Offset(200f, 126f) // below the transport row, beside the artwork
        r.scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
        r.scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
        r.settle()
        assertEquals(listOf("restore"), r.calls)
    }

    @Test fun expandedShowsTheLyricsAndTheControls() = withMini(expanded = true, pinned = true) { r ->
        r.settle()
        val descriptions = r.descriptions()
        listOf("Previous", "Pause", "Next", "Like", "Back to the full window", "Unpin", "Compact").forEach {
            assertTrue(it in descriptions, "missing $it: $descriptions")
        }
        r.click("Compact")
        r.settle()
        assertEquals(listOf("expand"), r.calls)
    }

    /** Overnight wireframe, 22 November 2026: the expanded player names the song beside its whole cover, with the times. */
    @Test fun expandedNamesTheSongBesideItsCover() = withMini(expanded = true) { r ->
        r.settle()
        val text = r.scene.renderedText()
        assertTrue("Cinnamon Girl" in text && "Lana Del Rey" in text, "the song and artist: $text")
        assertTrue(text.any { it.startsWith("0:42 / ") }, "the times: $text")
    }

    @Test fun aSavedSongShowsTheFilledHeart() = withMini(expanded = false, saved = true) { r ->
        r.settle()
        assertTrue("Unlike" in r.descriptions(), "saved reads Unlike: ${r.descriptions()}")
    }

    @Test fun miniTopSeekCommitsOnlyOnceOnRelease() = withMini(expanded = false) { r ->
        r.settle()
        val seekNode = r.nodes().first {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d.toString() == "Seek" }
        }
        val bounds = seekNode.boundsInRoot
        val y = bounds.center.y
        r.scene.sendPointerEvent(PointerEventType.Press, androidx.compose.ui.geometry.Offset(bounds.left + 20f, y), buttons = PointerButtons(isPrimaryPressed = true))
        r.settle(2)
        assertEquals(0, r.calls.count { it == "seek" }, "press alone must not dispatch a seek")
        for (x in listOf(60f, 120f, 180f, 240f)) {
            r.scene.sendPointerEvent(PointerEventType.Move, androidx.compose.ui.geometry.Offset(bounds.left + x, y), buttons = PointerButtons(isPrimaryPressed = true))
            r.settle(1)
        }
        assertEquals(0, r.calls.count { it == "seek" }, "dragging must not dispatch seeks on every pointer move")
        r.scene.sendPointerEvent(PointerEventType.Release, androidx.compose.ui.geometry.Offset(bounds.left + 240f, y), buttons = PointerButtons())
        r.settle(2)
        assertEquals(1, r.calls.count { it == "seek" }, "releasing the drag commits exactly one seek")
    }

    @Test fun theTrayTooltipIsTheSongAndIsCutToOneHundredAndTwentySevenCharacters() {
        assertEquals("Riff \u00b7 Cinnamon Girl \u2014 Lana Del Rey", trayTooltip("Cinnamon Girl", "Lana Del Rey"))
        assertEquals("Riff", trayTooltip("", ""))
        val long = trayTooltip("x".repeat(300), "y".repeat(300))
        assertEquals(127, long.length)
        assertTrue(long.endsWith("\u2026"))
    }

    @Test fun theSleepLabelCountsTheMinutesLeft() {
        val now = System.currentTimeMillis()
        assertEquals("9 min", sleepRemainingLabel(SleepPlan(SleepMode.Deadline, now + 9 * 60_000L), now))
        assertEquals("3 songs", sleepRemainingLabel(SleepPlan(SleepMode.Tracks, songsLeft = 3), now))
        assertEquals("end of queue", sleepRemainingLabel(SleepPlan(SleepMode.Queue), now))
        assertEquals(null, sleepRemainingLabel(SleepPlan(SleepMode.Off), now))
    }
}
