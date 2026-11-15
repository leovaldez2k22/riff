@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R4.4: the liquid controls. The pure mapping is checked exactly; the switch's thumb is checked in pixels;
 * input (Space, wheel, arrows) goes through the real kit rows.
 */
class LiquidControlsTest {
    private fun rig(content: @Composable () -> Unit, size: IntSize = IntSize(360, 240),
        block: suspend (ImageComposeScene) -> Unit) = withOffscreenUi { ui ->
        val scene = ImageComposeScene(size.width, size.height, Density(1f), ui) {
            RiffTheme(false) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    Box(Modifier.fillMaxSize().background(RiffColors.ink)) { content() }
                }
            }
        }
        try {
            block(scene)
        } finally {
            scene.close()
        }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    private suspend fun ImageComposeScene.frames(count: Int = 24) {
        repeat(count) { index ->
            Snapshot.sendApplyNotifications()
            render(index * 16_000_000L).close()
            delay(6)
        }
    }

    private suspend fun ImageComposeScene.pixels(): java.awt.image.BufferedImage {
        Snapshot.sendApplyNotifications()
        val bytes = render(1_000_000_000L).use { image -> image.encodeToData()!!.use { it.bytes } }
        return javax.imageio.ImageIO.read(bytes.inputStream())
    }

    /** The first and last x of near-white pixels on a row, or null when there are none. */
    private fun whiteSpan(frame: java.awt.image.BufferedImage, y: Int): Pair<Int, Int>? {
        var first = -1
        var last = -1
        for (x in 0 until frame.width) {
            val rgb = frame.getRGB(x, y)
            val r = (rgb shr 16) and 0xff; val g = (rgb shr 8) and 0xff; val b = rgb and 0xff
            if (r > 235 && g > 235 && b > 235) {
                if (first < 0) first = x
                last = x
            }
        }
        return if (first < 0) null else first to last
    }

    @Test fun theThumbRestsAtTheStartAndTravelsTheWholeWay() {
        assertEquals(0f, liquidThumbOffset(0f, track = 64f, thumb = 40f))
        assertEquals(24f, liquidThumbOffset(1f, track = 64f, thumb = 40f), "32 px of travel less the 8 px the pill starts in")
        assertEquals(12f, liquidThumbOffset(.5f, track = 64f, thumb = 40f))
        assertEquals(0f, liquidThumbOffset(-2f, track = 64f, thumb = 40f), "clamped at the start")
        assertEquals(24f, liquidThumbOffset(3f, track = 64f, thumb = 40f), "clamped at the end")
        assertEquals(0f, liquidThumbOffset(1f, track = 30f, thumb = 40f), "a thumb wider than its track does not move")
    }

    @Test fun theSwitchThumbIsAtTheStartWhenOffAndAtTheEndWhenOn() {
        val on = mutableStateOf(false)
        rig(size = IntSize(160, 80), content = {
            Box(Modifier.size(64.dp, 48.dp)) { RiffLiquidSwitch(on.value) }
        }) { scene ->
            scene.frames()
            val off = whiteSpan(scene.pixels(), 24)
            assertTrue(off != null, "the white thumb is drawn")
            assertEquals(2, off!!.first, "off, the 40 dp thumb starts 2 dp in")
            on.value = true
            scene.frames()
            val shown = whiteSpan(scene.pixels(), 24)
            assertTrue(shown != null, "the thumb is still drawn")
            assertEquals(22, shown!!.first, "on, it has travelled the 20 dp")
        }
    }

    @Test fun spaceTogglesTheSwitchRow() {
        val on = mutableStateOf(false)
        rig({ RiffSwitchRow("Wifi", on.value, { on.value = it }) }) { scene ->
            scene.frames()
            scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyUp))
            scene.frames(4)
            scene.sendKeyEvent(KeyEvent(Key.Spacebar, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(Key.Spacebar, KeyEventType.KeyUp))
            scene.frames(4)
            assertTrue(on.value, "Space toggles the row")
        }
    }

    @Test fun theWheelStepsTheSliderOneNotchAtATime() {
        val value = mutableStateOf(30f)
        rig({ RiffSlider("Volume", value.value, 0f..100f, { value.value = it }, Modifier.size(300.dp, 90.dp)) }) { scene ->
            scene.frames()
            scene.sendPointerEvent(PointerEventType.Scroll, Offset(150f, 45f), scrollDelta = Offset(0f, 1f))
            scene.frames(4)
            assertEquals(29f, value.value, "one notch down is one step")
            scene.sendPointerEvent(PointerEventType.Scroll, Offset(150f, 45f), scrollDelta = Offset(0f, -1f))
            scene.frames(4)
            assertEquals(30f, value.value, "one notch up is one step back")
            value.value = 0f
            scene.frames(2)
            scene.sendPointerEvent(PointerEventType.Scroll, Offset(150f, 45f), scrollDelta = Offset(0f, 1f))
            scene.frames(4)
            assertEquals(0f, value.value, "the value clamps at the start")
        }
    }
}
