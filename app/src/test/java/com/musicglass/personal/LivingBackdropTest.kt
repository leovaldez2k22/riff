package com.musicglass.personal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Stage 1 & 2: animated artwork preferences, export boundary, quadrant anchors, Living Backdrop clock gate & fallback. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LivingBackdropTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun preferencesHaveExpectedDefaultsAndExportOnlyLivingBackdrop() {
        context.getSharedPreferences("accessibility_display", Context.MODE_PRIVATE).edit().clear().commit()
        val settings = AccessibilitySettings(context)
        assertTrue("Living backdrop defaults on", settings.livingBackdrop)
        assertTrue("Animated covers defaults on", settings.animatedCovers)
        assertFalse("Wi-Fi only defaults off", settings.animatedCoversWifiOnly)

        settings.updateLivingBackdrop(false)
        settings.updateAnimatedCovers(false)
        settings.updateAnimatedCoversWifiOnly(true)
        val reloaded = AccessibilitySettings(context)
        assertFalse(reloaded.livingBackdrop)
        assertFalse(reloaded.animatedCovers)
        assertTrue(reloaded.animatedCoversWifiOnly)

        // Verify LocalDataTransfer exports living_backdrop ONLY, never animated_covers or animated_covers_wifi_only.
        val now = 1_760_000_000_000L
        assertNotNull(parseRecord(OwnerKind.Device, org.json.JSONObject().put("t", "setting").put("k", "accessibility_display.living_backdrop").put("v", false), now))
        assertNull("animated_covers must never be imported", parseRecord(OwnerKind.Device, org.json.JSONObject().put("t", "setting").put("k", "accessibility_display.animated_covers").put("v", true), now))
        assertNull("animated_covers_wifi_only must never be imported", parseRecord(OwnerKind.Device, org.json.JSONObject().put("t", "setting").put("k", "accessibility_display.animated_covers_wifi_only").put("v", false), now))
    }

    @Test fun quadrantAnchorsAverageEachQuadrantAndPreserveWhiteCoverScrims() {
        val deck = IntArray(BACKDROP_GRID * BACKDROP_GRID) { idx ->
            val r = idx / BACKDROP_GRID; val c = idx % BACKDROP_GRID
            when {
                r < 3 && c < 3 -> 0xFFE02020.toInt()
                r < 3 && c >= 3 -> 0xFF20E020.toInt()
                r >= 3 && c < 3 -> 0xFF2020E0.toInt()
                else -> 0xFFE0E020.toInt()
            }
        }
        val anchors = quadrantAnchors(deck)
        assertEquals(4, anchors.size)
        assertEquals(0xFFE02020.toInt(), anchors[0])
        assertEquals(0xFF20E020.toInt(), anchors[1])
        assertEquals(0xFF2020E0.toInt(), anchors[2])
        assertEquals(0xFFE0E020.toInt(), anchors[3])

        // White cover scrims remain identical so white text contrast is unchanged.
        val whiteDeck = IntArray(BACKDROP_GRID * BACKDROP_GRID) { 0xFFFAFAFA.toInt() }
        val (deckScrim, panelScrim) = backdropScrims(whiteDeck)
        assertTrue("White cover keeps deckScrim for white text contrast", deckScrim > 0.35f)
        assertTrue("White cover keeps panelScrim for open queue", panelScrim > 0.5f)
    }

    @Test fun clockGateStopsAtZeroFpsOnPauseReducedMotionPowerSaveQueueDragOrVideo() {
        assertTrue(livingBackdropShouldRun(true, false, false, true, false, false, 0f))
        assertTrue(livingBackdropShouldRun(true, false, false, true, false, false, 0.5f))
        assertFalse("Disabled", livingBackdropShouldRun(false, false, false, true, false, false, 0f))
        assertFalse("Reduced motion", livingBackdropShouldRun(true, true, false, true, false, false, 0f))
        assertFalse("Power saver", livingBackdropShouldRun(true, false, true, true, false, false, 0f))
        assertFalse("Paused", livingBackdropShouldRun(true, false, false, false, false, false, 0f))
        assertFalse("Dragging", livingBackdropShouldRun(true, false, false, true, true, false, 0f))
        assertFalse("Queue open", livingBackdropShouldRun(true, false, false, true, false, true, 0f))
        assertTrue("Lower deck stays alive while animated cover plays on top", livingBackdropShouldRun(true, false, false, true, false, false, 0.995f))
    }

    /** The clock's loop on a panel of [hz]: frames it is woken for per step drawn, and the steps' spacing in ms. */
    private fun livingClock(hz: Double, steps: Int = 30): Pair<Double, List<Double>> {
        val period = 1000.0 / hz
        fun nextFrameAtOrAfter(t: Double) = kotlin.math.ceil(t / period - 1e-9) * period
        var t = 0.0; var last = -1.0; var wakes = 0; val spacing = mutableListOf<Double>()
        while (spacing.size < steps) {
            wakes++
            val dt = if (last < 0) 0.0 else t - last
            if (last >= 0 && dt < LIVING_BACKDROP_FRAME_MS) { t += period; continue }
            if (last >= 0) spacing += dt
            last = t
            t = nextFrameAtOrAfter(t + LIVING_BACKDROP_SLEEP_MS)
        }
        return wakes.toDouble() / steps to spacing
    }

    @Test fun livingClockSleepsBetweenStepsInsteadOfWakingEveryFrame() {
        for (hz in listOf(60.0, 90.0, 120.0, 144.0)) {
            val (wakesPerStep, spacing) = livingClock(hz)
            assertTrue("$hz Hz: at most two wakes a step, was $wakesPerStep", wakesPerStep <= 2.05)
            assertTrue("$hz Hz: about 20 fps, spacing $spacing", spacing.all { it >= LIVING_BACKDROP_FRAME_MS && it < 62.0 })
        }
        // 60 and 90 Hz: the frame after the sleep is the one drawn on.
        assertEquals(1.0, livingClock(60.0).first, .05)
        assertEquals(1.0, livingClock(90.0).first, .05)
    }

    @Test fun livingPaletteEasesBetweenCoversAndDoesNotJumpBack() {
        val first = intArrayOf(0xFFE02020.toInt(), 0xFF20E020.toInt(), 0xFF2020E0.toInt(), 0xFFE0E020.toInt())
        val second = intArrayOf(0xFF402020.toInt(), 0xFF204020.toInt(), 0xFF202040.toInt(), 0xFF404020.toInt())
        val out = IntArray(4)
        mixLivingAnchors(first, second, 0f, out)
        assertArrayEquals(first, out)
        mixLivingAnchors(first, second, 1f, out)
        assertArrayEquals(second, out)
        mixLivingAnchors(first, second, .5f, out)
        assertNotEquals(first[0], out[0]); assertNotEquals(second[0], out[0])

        val state = LivingBackdropState({ true }, { false }, { false }, { 0f }, { 0f })
        assertFalse(state.hasAnchors())
        state.setTargetAnchors(first)
        assertTrue(state.hasAnchors())
        assertArrayEquals(first, state.anchors())
        state.setTargetAnchors(second)
        // The fade starts where the previous palette was, so a skip never flashes the old colours first.
        assertEquals(first[0], state.anchors()[0])
        val afterFade = state.anchors(android.os.SystemClock.uptimeMillis() + LIVING_ANCHOR_FADE_MS + 1)
        assertArrayEquals(second, afterFade)
    }

    @Test fun lissajousPainterDrawsWithoutErrorAcrossFrames() {
        val painter = LissajousBackdropPainter()
        val bmp = Bitmap.createBitmap(128, 256, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val anchors = intArrayOf(0xFF3344AA.toInt(), 0xFFAA3366.toInt(), 0xFF228866.toInt(), 0xFF885522.toInt())
        try {
            painter.draw(canvas, 128f, 256f, 0f, 0f, anchors, 0.5f)
            painter.draw(canvas, 128f, 256f, 4.5f, 0.7f, anchors, 0.5f)
            // Confirm non-empty rendered pixels.
            assertTrue(bmp.getPixel(64, 128) != 0)
            // Clipping hidden top region leaves pixels above startY untouched while drawing lower deck.
            bmp.eraseColor(0)
            painter.draw(canvas, 128f, 256f, 4.5f, 0f, anchors, 0.5f, startY = 64f)
            assertEquals("pixels above startY stay unrendered", 0, bmp.getPixel(64, 16))
            assertTrue("pixels below startY render normally", bmp.getPixel(64, 160) != 0)
        } finally {
            bmp.recycle()
        }
    }

    @Test fun singleColorChromaticAndMonochromeCoversExpandIntoDistinctLivingAnchors() {
        val solidGreen = IntArray(BACKDROP_GRID * BACKDROP_GRID) { 0xFF8ACE00.toInt() }
        val greenAnchors = quadrantAnchors(solidGreen)
        assertEquals(4, greenAnchors.toSet().size)
        val greenMinChannelSpread = (0 until 4).flatMap { i -> (i + 1 until 4).map { j ->
            val a = greenAnchors[i]; val b = greenAnchors[j]
            kotlin.math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) +
                kotlin.math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) +
                kotlin.math.abs((a and 0xFF) - (b and 0xFF))
        } }.max()
        assertTrue("Single-colour chromatic cover should expand into visible analogous shades: $greenMinChannelSpread", greenMinChannelSpread >= 40)

        val solidDark = IntArray(BACKDROP_GRID * BACKDROP_GRID) { 0xFF181818.toInt() }
        val darkAnchors = quadrantAnchors(solidDark)
        assertEquals(4, darkAnchors.toSet().size)
        for (c in darkAnchors) {
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            assertTrue("Monochrome cover stays monochrome without fake chroma", maxOf(r, g, b) - minOf(r, g, b) <= 6)
        }
    }

    @Test fun animatedFrameBitmapExtractsMatchedBackdropAndLuminance() {
        val black = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val colored = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        try {
            black.eraseColor(0xFF000000.toInt())
            assertTrue("Blank black fade-in frame detected as dark", bitmapMeanLuminance(black) < 0.01f)

            colored.eraseColor(0xFF2266CC.toInt())
            assertTrue("Visible frame luminance above threshold", bitmapMeanLuminance(colored) > 0.05f)
            val extracted = backdropImagesFromBitmap(colored)
            assertEquals(4, extracted.anchors.size)
            assertEquals(4, extracted.anchors.toSet().size)
            val seam = bitmapBottomSeamTone(colored)
            assertTrue("Seam tone reflects blue animated frame", seam.blue > seam.red)
        } finally {
            black.recycle()
            colored.recycle()
        }
    }
}
