@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.musicglass.desktop.automix.SongSection
import com.musicglass.desktop.automix.SongShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

/**
 * Wave B UI smoothness: the shimmer, the pop-up veil, the turntable rasters and split, the `SongItem` copy check and the
 * Frost/Reduced liquid thumb gating. Offscreen; no window, provider or audio.
 */
class WaveBUiSmoothnessTest {
    private suspend fun ImageComposeScene.frames(from: Long, count: Int): Long {
        var frame = from
        repeat(count) {
            Snapshot.sendApplyNotifications()
            yield()
            render(++frame * 16_666_667L).close()
        }
        return frame
    }

    private fun ImageComposeScene.bytesAt(nanos: Long): ByteArray {
        Snapshot.sendApplyNotifications()
        return render(nanos).use { image -> image.encodeToData()!!.use { it.bytes } }
    }

    /** UI-01: a hundred placeholders read the page phase only while drawing, so shimmer frames are repaints. */
    @Test fun shimmerAdvancesWithoutRecomposingThePlaceholder() = withOffscreenUi { ui ->
        val compositions = AtomicInteger()
        ShimmerCompositionProbe.onCompose = { compositions.incrementAndGet() }
        val scene = ImageComposeScene(220, 60, Density(1f), ui) {
            RiffTheme(false) {
                Box(Modifier.size(180.dp, 24.dp)) {
                    RiffPlaceholder(modifier = Modifier.fillMaxSize())
                }
            }
        }
        try {
            var frame = scene.frames(0L, 6)
            val settled = compositions.get()
            val first = scene.bytesAt(++frame * 16_666_667L)
            frame = scene.frames(frame, 30)
            val last = scene.bytesAt(++frame * 16_666_667L)
            assertEquals(settled, compositions.get(), "shimmer frames must not recompose the placeholder")
            assertFalse(first.contentEquals(last), "the shimmer band moves between frames")
        } finally {
            scene.close()
            ShimmerCompositionProbe.onCompose = null
        }
    }

    /** UI-04: the veil alpha is a draw read; opening and closing a dialog does not recompose its content per frame. */
    @Test fun thePopupVeilDoesNotRecomposeItsContent() = withOffscreenUi { ui ->
        val expanded = mutableStateOf(true)
        val contentCompositions = AtomicInteger()
        var frame = 0L
        val scene = ImageComposeScene(900, 700, Density(1f), ui) {
            RiffTheme(false) {
                RiffShellSurface({ FixtureTracks.all.first() }, GlassQuality.Full) {
                    val backdrop = LocalRiffBackdrop.current
                    Box(Modifier.fillMaxSize().then(if (backdrop != null) Modifier.kyantPageSource(backdrop) else Modifier)) {
                        Box(Modifier.size(80.dp))
                    }
                    if (backdrop != null) CompositionLocalProvider(LocalRiffBackdrop provides backdrop) {
                        RiffGlassPopup(expanded = expanded.value, onDismissRequest = { expanded.value = false },
                            anchor = null, placement = PopupPlacement.Centre, veil = true, paneTitle = "Wave B dialog",
                            clearPlayerBar = false) {
                            SideEffect { contentCompositions.incrementAndGet() }
                            RiffGlassMenuRow("A dialog row", onClick = {})
                        }
                    }
                }
            }
        }
        try {
            frame = scene.frames(frame, 6)
            val opened = contentCompositions.get()
            assertTrue(opened >= 1, "the dialog content composed")
            frame = scene.frames(frame, 20)
            assertEquals(opened, contentCompositions.get(), "veil alpha frames must not recompose the dialog content")
            expanded.value = false
            frame = scene.frames(frame, 20)
            assertTrue(contentCompositions.get() <= opened + 1,
                "closing recomposes at most once more: ${contentCompositions.get()} after $opened")
        } finally {
            scene.close()
        }
    }

    /** UI-02/03: a hovered section ring is drawn live; it never adds a vinyl raster. */
    @Test fun hoveringASectionRingDoesNotRasterizeTheVinylAgain() = withOffscreenUi { ui ->
        TurntableRasterStats.reset()
        val shape = SongShape(200_000, 120.0, FloatArray(120) { if (it in 30..60) -12f else -24f },
            listOf(SongSection(0, "Wave B intro"), SongSection(60_000, "Wave B chorus"), SongSection(120_000, "Wave B outro")))
        val song = FixtureTracks.all.first().copy(title = "Wave B hover", durationMs = shape.durationMs)
        var frame = 0L
        val scene = ImageComposeScene(900, 900, Density(1f), ui) {
            RiffTheme(false) {
                Turntable(song, null, true, false, mutableStateOf(0L),
                    onSeek = {}, onTogglePlay = {}, onNext = {}, onPrevious = {}, onLike = {},
                    modifier = Modifier.fillMaxSize(), shape = shape)
            }
        }
        try {
            withTimeout(5_000) {
                while (TurntableRasterStats.vinylRasters == 0) {
                    frame = scene.frames(frame, 1)
                    delay(10)
                }
            }
            frame = scene.frames(frame, 6)
            val baseline = TurntableRasterStats.vinylRasters
            val deck = DeckGeometry.of(Size(900f, 900f))
            val chorus = shape.sections[1]
            val share = RiffTurntable.needleStart +
                (RiffTurntable.needleEnd - RiffTurntable.needleStart) * chorus.startMs.toFloat() / shape.durationMs.toFloat()
            val onRing = deck.centre - Offset(deck.radius * share, 0f)
            scene.sendPointerEvent(PointerEventType.Move, onRing)
            frame = scene.frames(frame, 6)
            scene.sendPointerEvent(PointerEventType.Move, deck.centre - Offset(deck.radius * .7f, 0f))
            frame = scene.frames(frame, 6)
            scene.sendPointerEvent(PointerEventType.Move, onRing)
            frame = scene.frames(frame, 6)
            assertEquals(baseline, TurntableRasterStats.vinylRasters, "hover must not rasterize the vinyl again")
        } finally {
            scene.close()
        }
    }

    /** UI-02/03/05: the 600 ms Automix split resizes the decks but reuses the one cap-sized vinyl raster. */
    @Test fun anAutomixSplitDoesNotRasterizeTheVinylAgain() = withOffscreenUi { ui ->
        TurntableRasterStats.reset()
        val shape = SongShape(200_000, 120.0, FloatArray(120) { if (it in 30..60) -12f else -24f },
            listOf(SongSection(0, "Wave B split intro"), SongSection(60_000, "Wave B split chorus"),
                SongSection(120_000, "Wave B split outro")))
        val song = FixtureTracks.all.first().copy(title = "Wave B split", durationMs = shape.durationMs)
        val next = song.copy(id = "wave-b-split-partner", title = "Wave B partner")
        val partner = mutableStateOf<BlendPartner?>(null)
        var frame = 0L
        val position = mutableStateOf(190_000L)
        val scene = ImageComposeScene(1200, 600, Density(1f), ui) {
            RiffTheme(false) {
                TurntableStage(song, null, shape, true, false, position, partner.value, mutableStateOf(4_000L),
                    onSeek = {}, onTogglePlay = {}, onNext = {}, onPrevious = {}, onLike = {},
                    modifier = Modifier.fillMaxSize())
            }
        }
        try {
            withTimeout(5_000) {
                while (TurntableRasterStats.vinylRasters == 0) {
                    frame = scene.frames(frame, 1)
                    delay(10)
                }
            }
            frame = scene.frames(frame, 6)
            val baseline = TurntableRasterStats.vinylRasters
            partner.value = BlendPartner(next, incoming = true, shape = shape)
            frame = scene.frames(frame, 60)
            assertEquals(baseline, TurntableRasterStats.vinylRasters,
                "a split only lays the decks out; the vinyl raster is reused")
        } finally {
            scene.close()
        }
    }

    /** UI-08: two copies with fresh arrays holding the same pixels are one song. */
    @Test fun songCopiesWithEqualDeckMeshPixelsAreStructurallyEqual() {
        val base = FixtureTracks.all.first()
        val first = base.copy(deckMesh = intArrayOf(0xFF112233.toInt(), 0xFF445566.toInt(), 0xFF778899.toInt()))
        val second = base.copy(deckMesh = intArrayOf(0xFF112233.toInt(), 0xFF445566.toInt(), 0xFF778899.toInt()))
        assertNotSame(first.deckMesh, second.deckMesh, "the copies hold distinct arrays")
        assertEquals(first, second, "equal pixels are equal songs")
        assertEquals(first.hashCode(), second.hashCode(), "equal copies hash the same")
        assertNotEquals(first, second.copy(deckMesh = intArrayOf(0xFF112233.toInt(), 0xFF445566.toInt())),
            "different mesh pixels are a different song")
    }

    /** UI-16, then owner 10 December 2026 (no glass on desktop): the thumb never uses Kyant's lens. */
    @Test fun theLiquidThumbNeverUsesKyant() {
        assertFalse(usesLightweightGlass(RiffGlassRole.Control, GlassQuality.Full))
        assertTrue(usesLightweightGlass(RiffGlassRole.Control, GlassQuality.Frost))
        assertTrue(usesLightweightGlass(RiffGlassRole.Control, GlassQuality.Reduced))
        assertFalse(usesLightweightGlass(RiffGlassRole.Control, GlassQuality.Solid))
        assertFalse(liquidThumbUsesKyant(GlassQuality.Full))
        assertFalse(liquidThumbUsesKyant(GlassQuality.Frost))
        assertFalse(liquidThumbUsesKyant(GlassQuality.Reduced))
        assertFalse(liquidThumbUsesKyant(GlassQuality.Solid))
    }

    /** UI-16: the switch and slider draw their white face at Full, Frost and Reduced. */
    @Test fun liquidControlsRenderAtEveryGlassQuality() = withOffscreenUi { ui ->
        for (quality in listOf(GlassQuality.Full, GlassQuality.Frost, GlassQuality.Reduced)) {
            var frame = 0L
            val scene = ImageComposeScene(220, 130, Density(1f), ui) {
                RiffTheme(false) {
                    CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(quality)) {
                        Box(Modifier.fillMaxSize().background(RiffColors.ink)) {
                            Box(Modifier.size(70.dp)) { RiffLiquidSwitch(checked = true) }
                            Box(Modifier.size(160.dp, 40.dp).align(Alignment.BottomCenter)) {
                                LiquidSliderFace(.5f, held = false, modifier = Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            }
            try {
                frame = scene.frames(frame, 10)
                val image = ImageIO.read(scene.bytesAt(++frame * 16_666_667L).inputStream())
                var white = false
                for (x in 0 until image.width) for (y in 0 until image.height) {
                    val rgb = image.getRGB(x, y)
                    if (((rgb shr 16) and 0xff) > 235 && ((rgb shr 8) and 0xff) > 235 && (rgb and 0xff) > 235) {
                        white = true
                        break
                    }
                }
                assertTrue(white, "$quality draws the liquid thumb's white face")
            } finally {
                scene.close()
            }
        }
    }
}
