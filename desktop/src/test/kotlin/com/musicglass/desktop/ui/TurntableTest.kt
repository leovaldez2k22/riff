package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.jetbrains.skia.Bitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.musicglass.desktop.automix.SongSection
import com.musicglass.desktop.automix.SongShape
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The full player's record (owner, 19 November): the tonearm seeks where it is dropped and pauses when lifted off, the
 * label plays or pauses and a double-click likes, and turning the vinyl scrubs about eight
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

    private val shape = SongShape(200_000, 128.0, FloatArray(200) { if (it in 60..120) -12f else -24f },
        listOf(SongSection(0, "Intro"), SongSection(60_000, "Chorus"), SongSection(120_000, "Outro")))

    private fun withDeck(playing: Boolean = true, positionMs: Long = 0L, shape: SongShape? = null, block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        val calls = mutableListOf<String>()
        val position = mutableStateOf(positionMs)
        val scene = ImageComposeScene(900, 900, Density(1f), ui) {
            RiffTheme(false) {
                Turntable(song, null, playing, false, position,
                    onSeek = { calls += "seek:$it" }, onTogglePlay = { calls += "toggle" }, onNext = { calls += "next" },
                    onPrevious = { calls += "previous" }, onLike = { calls += "like" }, modifier = Modifier.fillMaxSize(), shape = shape)
            }
        }
        try {
            val rig = Rig(scene, calls, DeckGeometry.of(Size(900f, 900f)))
            rig.settle()
            block(rig)
        } finally { scene.close() }
    }

    @Test fun theOpeningDeckShowsTheStaticVinylBeforeTheLiveLabelAndArm() = withOffscreenUi { ui ->
        withContext(Dispatchers.Default) { prewarmTurntableRuntime() }
        val inFlight = mutableStateOf(true)
        val track = song.copy(dominantColor = Color(0xFFFF6688))
        val deck = DeckGeometry.of(Size(600f, 460f))
        val scene = ImageComposeScene(600, 460, Density(1f), ui) {
            RiffTheme(false) {
                Turntable(track, null, false, false, mutableStateOf(0L), {}, {}, {}, {}, {},
                    Modifier.fillMaxSize(), animating = inFlight.value)
            }
        }
        var frame = 0L
        fun sample(): Pair<Int, Int> {
            Snapshot.sendApplyNotifications()
            return scene.render(frame++ * 16_000_000L).use { image ->
                Bitmap.makeFromImage(image).use { bitmap ->
                    val label = bitmap.getColor(deck.centre.x.toInt() + 20, deck.centre.y.toInt())
                    val pivot = bitmap.getColor(deck.pivot.x.toInt(), deck.pivot.y.toInt())
                    label to pivot
                }
            }
        }
        try {
            val (neutral, hiddenArm) = sample()
            assertEquals(255, neutral ushr 24, "the first deck frame contains the vinyl")
            assertTrue(((neutral ushr 16) and 0xff) < 40, "the first frame shows the neutral preview")
            assertEquals(0, hiddenArm ushr 24, "the live hardware arrives after the preview")
            inFlight.value = false
            withTimeout(5_000) {
                while (true) {
                    val (label, arm) = sample()
                    if (((label ushr 16) and 0xff) > 130 && arm ushr 24 > 190) break
                    delay(10)
                }
            }
        } finally {
            scene.close()
        }
    }

    @Test fun theOutboardMountClearsThePlatterAndTheArmReachesEveryGroove() {
        for (size in listOf(Size(900f, 900f), Size(420f, 300f), Size(240f, 360f), Size(800f, 300f))) {
            val deck = DeckGeometry.of(size)
            val radius = deck.radius
            val mountClearance = (deck.pivot - deck.centre).getDistance() -
                radius * (RiffTurntable.matEdge + RiffTurntable.bearingBase)
            assertTrue(mountClearance / radius in 0.03f..0.10f, "mount and platter should have a narrow gap at $size")
            val counterweightReach = Offset(RiffTurntable.counterweightEnd, RiffTurntable.counterweightThickness / 2f)
                .getDistance() * radius
            assertTrue(deck.pivot.y > counterweightReach, "counterweight should clear the top at $size")
            assertTrue(deck.pivot.x + maxOf(counterweightReach, radius * RiffTurntable.mountTabLength) < size.width,
                "mount and counterweight should clear the right edge at $size")

            for (step in 0..10) {
                val progress = step / 10f
                val needle = deck.needleAt(progress)
                val ring = (needle - deck.centre).getDistance()
                assertEquals(deck.armLength, (needle - deck.pivot).getDistance(), .001f)
                assertEquals(progress, checkNotNull(deck.progressForRing(ring)), .0001f)
            }
        }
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
        // The first click acts at once, so the second takes it back; the music ends as it was.
        assertEquals(listOf("toggle", "like", "toggle"), r.calls, "a double-click likes and leaves playing as it was")
    }

    @Test fun aQuickSidewaysFlickNoLongerSkips() = withDeck { r ->
        val from = r.deck.centre + Offset(r.deck.radius * .3f, r.deck.radius * .6f)
        r.press(from)
        for (i in 1..4) r.move(from + Offset(-r.deck.radius * .2f * i, 0f), 16)
        r.release(from + Offset(-r.deck.radius * .8f, 0f))
        r.settle(40)
        assertTrue("next" !in r.calls && "previous" !in r.calls, "owner, 20 November: no swipe to change songs: ${r.calls}")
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

    @Test fun clickingASectionsRingJumpsToWhereThatPartBegins() = withDeck(shape = shape) { r ->
        // The chorus begins 60 s into 200 s; its ring is that far along the needle's sweep. Click its left side, away from the arm.
        val share = RiffTurntable.needleStart + (RiffTurntable.needleEnd - RiffTurntable.needleStart) * .3f
        val at = r.deck.centre - Offset(r.deck.radius * share, 0f)
        r.press(at); r.release(at)
        r.settle()
        assertEquals(listOf("seek:60000"), r.calls, "the ring is where the chorus begins")
    }

    @Test fun eachRingIsOfferedToScreenReadersByName() = withDeck(shape = shape) { r ->
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        val actions = r.scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
            .flatMap { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.CustomActions).orEmpty() }.map { it.label }
        assertEquals(listOf("Jump to Chorus at 1:00", "Jump to Outro at 2:00"), actions)
    }

    @Test fun theGroovesCrowdTogetherWhereTheSongIsLoud() {
        val grooves = grooveRings(FloatArray(100) { if (it < 50) 0f else 1f }).map { it.first }
        val music = grooves.filter { it <= RiffTurntable.needleStart && it >= RiffTurntable.needleEnd }.sortedDescending()
        val middle = RiffTurntable.needleStart + (RiffTurntable.needleEnd - RiffTurntable.needleStart) / 2f
        val quiet = music.filter { it > middle }; val loud = music.filter { it < middle }
        assertTrue(loud.size > quiet.size * 2, "louder half has more grooves: ${loud.size} against ${quiet.size}")
    }

    @Test fun duringABlendTheIncomingRecordOpensBesideTheOutgoingOneWithACrossfader() = withOffscreenUi { ui ->
        val next = FixtureTracks.all[1].copy(id = "next-song", durationMs = 180_000)
        val position = mutableStateOf(190_000L); val partnerPosition = mutableStateOf(4_000L)
        val scene = ImageComposeScene(1200, 600, Density(1f), ui) {
            RiffTheme(false) {
                TurntableStage(song, null, null, true, false, position, BlendPartner(next, incoming = true), partnerPosition,
                    {}, {}, {}, {}, {}, Modifier.fillMaxSize())
            }
        }
        try {
            var frame = 0L
            repeat(60) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            val nodes = scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
            val names = nodes.flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            assertEquals(1, names.count { it == "Turntable" }, "the song playing out: $names")
            assertEquals(1, names.count { it == "Blending turntable" }, "the song coming in: $names")
            val outgoing = nodes.first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Turntable") == true }
            val incoming = nodes.first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Blending turntable") == true }
            assertTrue(outgoing.boundsInRoot.center.x < incoming.boundsInRoot.center.x, "outgoing on the left, incoming on the right")
            assertTrue(names.any { it.startsWith("Automix crossfader") }, "a crossfader between them: $names")
        } finally { scene.close() }
    }
}
