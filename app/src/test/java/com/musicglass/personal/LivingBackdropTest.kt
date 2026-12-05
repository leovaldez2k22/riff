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
        assertTrue("Living backdrop defaults on (zero network)", settings.livingBackdrop)
        assertFalse("Animated covers is opt-in (default off)", settings.animatedCovers)
        assertTrue("Wi-Fi only defaults on", settings.animatedCoversWifiOnly)

        settings.updateLivingBackdrop(false)
        settings.updateAnimatedCovers(true)
        settings.updateAnimatedCoversWifiOnly(false)
        val reloaded = AccessibilitySettings(context)
        assertFalse(reloaded.livingBackdrop)
        assertTrue(reloaded.animatedCovers)
        assertFalse(reloaded.animatedCoversWifiOnly)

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
        } finally {
            bmp.recycle()
        }
    }
}
