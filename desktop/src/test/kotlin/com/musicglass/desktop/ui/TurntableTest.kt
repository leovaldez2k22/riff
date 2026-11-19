package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The full player's record (owner, 19 November): the tonearm seeks where it is dropped and pauses when lifted off, the
 * label plays or pauses and a double-click likes, a quick sideways flick skips, and turning the vinyl scrubs about eight
 * seconds a turn. Offscreen; no window, provider or audio.
 */
class TurntableTest {
    private val song = FixtureTracks.all.first().copy(title = "Cinnamon Girl", artist = "Lana Del Rey", durationMs = 200_000)

    private class Rig(val scene: ImageComposeScene, val calls: MutableList<String>, val deck: DeckGeometry) {
        var frame = 0L
        var clock = 1_000L
        suspend fun settle(frames: Int = 6) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun press(at: Offset) { clock += 16; scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true), timeMillis = clock) }
        fun move(at: Offset, stepMs: Long = 16) { clock += stepMs; scene.sendPointerEvent(PointerEventType.Move, at, buttons = PointerButtons(isPrimaryPressed = true), timeMillis = clock) }
        fun release(at: Offset) { clock += 16; scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), timeMillis = clock) }
        /** A slow drag in [steps] even steps, so it is a drag rather than a flick. */
        fun drag(from: Offset, to: Offset, steps: Int = 20, stepMs: Long = 40) {
            press(from)
            for (i in 1..steps) move(from + (to - from) * (i / steps.toFloat()), stepMs)
            release(to)
        }
    }

    private fun withDeck(playing: Boolean = true, positionMs: Long = 0L, block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        val calls = mutableListOf<String>()
        val position = mutableStateOf(positionMs)
        val scene = ImageComposeScene(900, 900, Density(1f), ui) {
            RiffTheme(false) {
                Turntable(song, null, playing, false, position,
                    onSeek = { calls += "seek:$it" }, onTogglePlay = { calls += "toggle" }, onNext = { calls += "next" },
                    onPrevious = { calls += "previous" }, onLike = { calls += "like" }, modifier = Modifier.fillMaxSize())
            }
        }
        try {
            val rig = Rig(scene, calls, DeckGeometry.of(Size(900f, 900f)))
            rig.settle()
            block(rig)
        } finally { scene.close() }
    }

    @Test fun droppingTheTonearmHalfwaySeeksToTheMiddle() = withDeck { r ->
        r.drag(r.deck.needleAt(0f), r.deck.needleAt(.5f))
        r.settle()
        val seek = r.calls.single { it.startsWith("seek:") }.removePrefix("seek:").toLong()
        assertEquals(100_000.0, seek.toDouble(), 3_000.0, "the needle's place is the song's place: ${r.calls}")
    }

    @Test fun liftingTheTonearmOffTheRecordPauses() = withDeck { r ->
        r.drag(r.deck.needleAt(0f), r.deck.centre + Offset(-r.deck.radius * 1.3f, 0f))
        r.settle()
        assertEquals(listOf("toggle"), r.calls, "lifted off the record, the song pauses")
    }

    @Test fun aClickOnTheLabelPlaysOrPausesAndADoubleClickLikes() = withDeck { r ->
        val label = r.deck.centre + Offset(r.deck.radius * .1f, 0f)
        r.press(label); r.release(label)
        r.settle(45)
        assertEquals(listOf("toggle"), r.calls, "one click on the label plays or pauses")
        r.calls.clear()
        r.press(label); r.release(label); r.press(label); r.release(label)
        r.settle(45)
        assertEquals(listOf("like"), r.calls, "a double-click likes, without pausing")
    }

    @Test fun aQuickSidewaysFlickSkips() = withDeck { r ->
        val from = r.deck.centre + Offset(r.deck.radius * .3f, r.deck.radius * .6f)
        r.press(from)
        for (i in 1..4) r.move(from + Offset(-r.deck.radius * .2f * i, 0f), 16)
        r.release(from + Offset(-r.deck.radius * .8f, 0f))
        r.settle(40)
        assertTrue("next" in r.calls, "a flick to the left skips to the next song: ${r.calls}")
    }

    @Test fun turningTheVinylAQuarterTurnScrubsTwoSeconds() = withDeck(positionMs = 60_000) { r ->
        val radius = r.deck.radius * .7f
        fun at(degrees: Double) = r.deck.centre + Offset((cos(degrees * PI / 180) * radius).toFloat(), (sin(degrees * PI / 180) * radius).toFloat())
        // Start below the needle's sweep, at the left, and turn clockwise a quarter.
        r.press(at(180.0))
        for (step in 1..30) r.move(at(180.0 + 90.0 * step / 30), 40)
        r.release(at(270.0))
        r.settle()
        val seek = r.calls.single { it.startsWith("seek:") }.removePrefix("seek:").toLong()
        assertEquals(62_000.0, seek.toDouble(), 300.0, "a quarter turn is about two seconds on: ${r.calls}")
    }
}
