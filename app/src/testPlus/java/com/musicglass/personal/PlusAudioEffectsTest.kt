package com.musicglass.personal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class PlusAudioEffectsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun mainAndTailKeepTheOriginalOrderAndFollowSettingsUntilRelease() {
        val prefs = EqualizerSettings.prefs(context)
        val first = EqualizerConfig(enabled = true, toneX = 4, balance = .3f)
        EqualizerSettings.write(prefs, first)
        val effects = PlusAudioEffects(context)
        effects.start()
        // Sing first, then vocal clarity fallback, then blend stem lanes, equalizer, spatial (off by default), night mode.
        assertTrue(effects.beforeBoost[0] is SingProcessor)
        assertTrue(effects.beforeBoost[1] is VocalClarityProcessor)
        assertTrue(effects.beforeBoost[2] is StemLaneProcessor)
        val main = effects.beforeBoost[3] as EqualizerProcessor
        assertTrue(effects.beforeBoost[4] is SpatialAudioProcessor)
        val mainNight = effects.beforeBoost[5] as NightModeProcessor
        val tail = effects.createTail()
        assertTrue(tail.processors[0] is SingProcessor)
        assertTrue(tail.processors[1] is VocalClarityProcessor)
        assertTrue(tail.processors[2] is StemLaneProcessor)
        val outgoing = tail.processors[3] as EqualizerProcessor
        assertTrue(tail.processors[4] is SpatialAudioProcessor)
        val tailNight = tail.processors[5] as NightModeProcessor
        assertTrue(tail.processors[6] is EchoProcessor)
        assertEquals(first, main.equalizer.config)
        assertEquals(first, outgoing.equalizer.config)
        NightModeSettings.set(context, NightModePreset.Medium)
        assertEquals(NightModePreset.Medium, mainNight.engine.preset)
        assertEquals(NightModePreset.Medium, tailNight.engine.preset)
        val next = first.copy(toneX = -3, focused = true)
        EqualizerSettings.write(prefs, next)
        assertEquals(next, main.equalizer.config)
        assertEquals(next, outgoing.equalizer.config)
        val out = BlendLanes(0, 1_000, floatArrayOf(1f), floatArrayOf(-24f), floatArrayOf(-4f))
        val inc = BlendLanes(0, 1_000, floatArrayOf(1f), floatArrayOf(-5f), floatArrayOf(-20f))
        effects.shelfLanes(out, inc)
        assertSame(out, outgoing.equalizer.lane)
        assertSame(inc, main.equalizer.lane)
        effects.shelfLanes(null, null)
        assertNull(outgoing.equalizer.lane); assertNull(main.equalizer.lane)
        val cue = EchoOut(1000, 250, 500)
        effects.echo(cue)
        assertEquals(cue, (tail.processors[6] as EchoProcessor).echo.cue)
        tail.release(); effects.release()
        EqualizerSettings.write(prefs, first)
        assertEquals(next, main.equalizer.config)
        NightModeSettings.set(context, NightModePreset.Off)
    }

    @Test fun releasingAnEarlierTailDoesNotDetachItsReplacement() {
        val effects = PlusAudioEffects(context)
        effects.start()
        val old = effects.createTail()
        val current = effects.createTail()
        old.release()
        val lane = BlendLanes(0, 1_000, floatArrayOf(1f), floatArrayOf(-18f))
        effects.shelfLanes(lane, null)
        assertSame(lane, (current.processors[3] as EqualizerProcessor).equalizer.lane)
        assertNull((old.processors[3] as EqualizerProcessor).equalizer.lane)
        current.release(); effects.release()
    }
}
