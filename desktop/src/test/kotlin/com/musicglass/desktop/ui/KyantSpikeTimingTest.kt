package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Ignore
import org.junit.Test
import kotlin.test.assertTrue

/**
 * Recovery R3.22: the dock drawn 120 times with Riff's glass and again with Kyant's, to put a number on the spike.
 * This is not a pass/fail gate; the numbers are recorded in [phase3-status.md] and the test is ignored afterwards so it
 * does not slow the lane. Run it by hand after a glass change.
 */
class KyantSpikeTimingTest {
    private fun percentile(sorted: LongArray, fraction: Double): Long =
        sorted[((sorted.size - 1) * fraction).toInt().coerceIn(0, sorted.size - 1)]

    private suspend fun measure(ui: kotlinx.coroutines.CoroutineDispatcher, kyant: Boolean): Pair<Long, Long> {
        val scene = ImageComposeScene(1280, 800, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalKyantGlass provides kyant, LocalMotionPolicy provides MotionPolicy(true, 1f),
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    RiffShellSurface({ FixtureTracks.all.first() }, GlassQuality.Full) {
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f))
                            DesktopDock(currentTrack = FixtureTracks.all.first(), isPlaying = false,
                                position = remember { mutableStateOf(42_000L) }, volume = 1f, isShuffle = false,
                                repeatMode = RepeatMode.Off, inspectorTab = InspectorTab.None,
                                onTogglePlay = {}, onNext = {}, onPrevious = {}, onSeek = {}, onVolumeChange = {},
                                onToggleShuffle = {}, onToggleRepeat = {}, onToggleInspector = {}, onOpenMiniPlayer = {})
                        }
                    }
                }
            }
        }
        try {
            repeat(10) { scene.render(it * 16_666_667L).close() }
            val times = LongArray(120)
            repeat(120) { index ->
                val start = System.nanoTime()
                scene.render((10 + index) * 16_666_667L).close()
                times[index] = System.nanoTime() - start
            }
            times.sort()
            return percentile(times, .5) to percentile(times, .95)
        } finally { scene.close() }
    }

    @Ignore("Recorded 15 November 2026 (see docs/desktop/phase3-status.md); run by hand for a new measurement")
    @Test fun theDockRendersForAWhileWithBothGlasses() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val old = measure(ui, kyant = false)
        val kyant = measure(ui, kyant = true)
        println("KYANT_SPIKE old median=${old.first / 1_000_000.0} ms p95=${old.second / 1_000_000.0} ms; " +
            "kyant median=${kyant.first / 1_000_000.0} ms p95=${kyant.second / 1_000_000.0} ms")
        assertTrue(old.first > 0 && kyant.first > 0, "both glass paths drew")
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
