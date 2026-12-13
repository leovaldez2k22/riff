package com.musicglass.desktop

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.ImageBitmap
import org.jetbrains.skia.Bitmap
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopStartupAndArtworkTest {
    @Test fun aStalledWindowDoesNotSkipTheStartupWave() = runBlocking {
        val frames = object : MonotonicFrameClock {
            private var time = 0L
            private var count = 0

            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                time += if (count++ == 2) 500_000_000L else 16_000_000L
                return onFrame(time)
            }
        }
        val steps = mutableListOf<Float>()
        withContext(frames) { animateDesktopStartupPhase(740) { steps += it } }

        assertEquals(16f / 740f, steps.first(), 0.001f)
        // The 500 ms stall moves the wave by at most one frame's limit (100 ms, owner 12 December 2026), never to its end.
        val limit = STARTUP_MAX_FRAME_STEP_NANOS / 1_000_000f / 740f
        assertTrue(steps.zipWithNext().all { (a, b) -> b > a && b - a <= limit + .001f })
        assertTrue(steps.zipWithNext().any { (a, b) -> b - a > .03f })
        assertTrue(steps.size >= 35)
        assertEquals(1f, steps.last())
    }

    @Test fun wideStartupStartsOutsideTheWindowAndLightsTheSidesAsTheWavesApproach() = withOffscreenUi { ui ->
        val scene = ImageComposeScene(1600, 600, Density(1f), ui) {
            DesktopStartupOverlay(true, desktopStartupLook(IconDesign.A.key, AccentPreset.Rose.key), onFinished = {},
                waitForShell = true, shellLaidOut = true)
        }
        val ink = 0xFF080A12.toInt()
        val rose = AccentPreset.Rose.icon.toInt()
        try {
            fun render(frame: Int) {
                Snapshot.sendApplyNotifications()
                scene.render(frame * 16_000_000L).close()
            }
            scene.render(0L).use { image ->
                Bitmap.makeFromImage(image).use { bitmap ->
                    for (y in 20 until 600 step 20) {
                        for (x in 20 until 1600 step 20) assertEquals(ink, bitmap.getColor(x, y), "at $x, $y")
                    }
                }
            }
            // ST1: the wave holds its first frame for a few smooth frames once the shell is laid out.
            val hold = STARTUP_TEST_HOLD_FRAMES
            val waveFrames = DESKTOP_WAVE_ARRIVAL_MS / 16
            val midFrame = waveFrames / 2
            for (frame in 1..midFrame + hold) render(frame)
            scene.render((midFrame + 1 + hold) * 16_000_000L).use { image ->
                Bitmap.makeFromImage(image).use { bitmap ->
                    assertTrue((bitmap.getColor(380, 300) and 0xff0000) > (ink and 0xff0000), "ambient light reaches the sides")
                }
            }
            // The wave's last frame: the finished logo then holds while the shell is prepared beneath it.
            for (frame in midFrame + 2 + hold until waveFrames + hold) render(frame)
            scene.render((waveFrames + hold) * 16_000_000L).use { image ->
                Bitmap.makeFromImage(image).use { bitmap ->
                    val ribbonColumns = (600..1000).filter { x -> (220..380).any { y -> bitmap.getColor(x, y) == rose } }
                    assertTrue(ribbonColumns.isNotEmpty() && ribbonColumns.last() - ribbonColumns.first() > 145, "the centered mark fills the larger icon footprint")
                }
            }
        } finally {
            scene.close()
        }
    }

    @Test fun aNewCoverStartsWithoutTheOldCoversBackdrop() = withOffscreenUi { ui ->
        val image = mutableStateOf(ImageBitmap(16, 16))
        val results = mutableListOf<PreparedPlayerBackdrop?>()
        val scene = ImageComposeScene(32, 32, Density(1f), ui) {
            val backdrop = rememberPreparedPlayerBackdrop(image.value)
            SideEffect { results += backdrop }
        }
        var frame = 0L
        fun render() {
            Snapshot.sendApplyNotifications()
            scene.render(frame++ * 16_000_000L).close()
        }
        try {
            withTimeout(5_000) {
                while (results.lastOrNull() == null) {
                    render()
                    delay(10)
                }
            }
            val previous = results.last()
            results.clear()
            image.value = ImageBitmap(16, 16)
            render()
            assertTrue(results.isNotEmpty())
            assertNull(results.first())
            withTimeout(5_000) {
                while (results.lastOrNull() == null) {
                    render()
                    delay(10)
                }
            }
            assertTrue(results.last() !== previous)
        } finally {
            scene.close()
        }
    }
}

/** ST1: frames the startup wave holds on a smooth machine before it plays (the first, then four smooth ones). */
internal const val STARTUP_TEST_HOLD_FRAMES = 5
