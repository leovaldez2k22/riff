package com.musicglass.desktop

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.ImageBitmap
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
        assertTrue(steps.zipWithNext().all { (a, b) -> b > a && b - a <= .035f })
        assertTrue(steps.size >= 40)
        assertEquals(1f, steps.last())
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
