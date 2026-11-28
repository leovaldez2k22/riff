package com.musicglass.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Behavioral regression test: composables using [collectSlice] / [collectHostSlice] must not recompose when
 * unrelated fields of [DesktopHost.state] change, and must still recompose when their selected slice changes.
 */
class HostStateSliceRecompositionTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()

    @Test fun unrelatedHostStateChangesDoNotRecomposeNarrowSliceConsumers() = withOffscreenUi { ui ->
        val host = hosts.create()
        val settingsCount = AtomicInteger(0)
        val eqSliceCount = AtomicInteger(0)
        val trackRowCount = AtomicInteger(0)
        val observedEqEnabled = AtomicBoolean(false)
        val sampleTrack = EmptyDesktopTrack.copy(id = "test:track-1", title = "Night Drive", artist = "Riff")
        val fixedSettings = DesktopSettings()
        val dispatch: HostCommandSink = host::dispatch

        val scene = ImageComposeScene(1280, 800, Density(1f), ui) {
            CompositionLocalProvider(
                LocalDesktopHost provides host,
                LocalArtworkRepository provides host.artworkRepository,
            ) {
                Column(Modifier.fillMaxSize()) {
                    ObservedSettingsProbe(fixedSettings, dispatch, settingsCount)
                    ObservedEqualizerProbe(host, eqSliceCount, observedEqEnabled)
                    ObservedTrackRowProbe(sampleTrack, trackRowCount)
                }
            }
        }
        try {
            var frame = 0L
            fun render() {
                Snapshot.sendApplyNotifications()
                scene.render(frame++ * 16_000_000L).close()
            }
            repeat(15) { render(); yield() }
            val settingsBefore = settingsCount.get()
            val eqBefore = eqSliceCount.get()
            val rowBefore = trackRowCount.get()

            // Dispatch unrelated host state mutations (shuffle, repeat, volume)
            host.dispatch(DesktopCommand.ToggleShuffle)
            host.dispatch(DesktopCommand.ToggleRepeat)
            host.dispatch(DesktopCommand.SetVolume(0.42f))
            val unrelatedDeadline = System.nanoTime() + 2_000_000_000L
            while (host.snapshot.volume != 0.42f && System.nanoTime() < unrelatedDeadline) {
                render(); yield()
            }
            repeat(10) { render(); yield() }

            assertEquals(settingsBefore, settingsCount.get(), "SettingsStage must not recompose on unrelated host state changes")
            assertEquals(eqBefore, eqSliceCount.get(), "Equalizer slice must not recompose on unrelated host state changes")
            assertEquals(rowBefore, trackRowCount.get(), "TrackListRow must not recompose on unrelated host state changes")

            // Dispatch a watched equalizer mutation -> only the equalizer slice consumer should recompose
            val nextEq = host.snapshot.equalizerConfig.copy(enabled = !host.snapshot.equalizerConfig.enabled)
            host.dispatch(DesktopCommand.SetEqualizer(nextEq))
            val eqDeadline = System.nanoTime() + 2_000_000_000L
            while (observedEqEnabled.get() != nextEq.enabled && System.nanoTime() < eqDeadline) {
                render(); yield()
            }
            repeat(10) { render(); yield() }

            assertTrue(eqSliceCount.get() > eqBefore, "Equalizer slice must recompose when equalizerConfig changes")
            assertEquals(nextEq.enabled, observedEqEnabled.get(), "Equalizer slice must observe the updated enabled value")
            assertEquals(settingsBefore, settingsCount.get(), "SettingsStage must still not recompose on equalizerConfig changes")
            assertEquals(rowBefore, trackRowCount.get(), "TrackListRow must still not recompose on equalizerConfig changes")
        } finally {
            scene.close()
        }
    }
}

@Composable
private fun ObservedSettingsProbe(settings: DesktopSettings, dispatch: HostCommandSink, count: AtomicInteger) {
    SideEffect { count.incrementAndGet() }
    SettingsStage(settings, dispatch, initialSection = SettingsSection.Lyrics)
}

@Composable
private fun ObservedEqualizerProbe(host: DesktopHost, count: AtomicInteger, observedEnabled: AtomicBoolean) {
    val eq = host.collectSlice { it.equalizerConfig }.value
    observedEnabled.set(eq.enabled)
    SideEffect { count.incrementAndGet() }
    CanonicalEqualizerPanel()
}

@Composable
private fun ObservedTrackRowProbe(track: SongItem, count: AtomicInteger) {
    SideEffect { count.incrementAndGet() }
    TrackListRow(track) {}
}
