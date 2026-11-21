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
        // Sing first, so the equalizer shapes the instrumental too (feature 20).
        assertTrue(effects.beforeBoost[0] is SingProcessor)
        // 4.4: the blend's stem lanes right after Sing, in both chains.
        assertTrue(effects.beforeBoost[1] is StemLaneProcessor)
        val main = effects.beforeBoost[2] as EqualizerProcessor
        val tail = effects.createTail()
        assertTrue(tail.processors[0] is SingProcessor)
        assertTrue(tail.processors[1] is StemLaneProcessor)
        val outgoing = tail.processors[2] as EqualizerProcessor
        assertTrue(tail.processors[3] is EchoProcessor)
        assertEquals(first, main.equalizer.config)
        assertEquals(first, outgoing.equalizer.config)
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
        assertEquals(cue, (tail.processors[3] as EchoProcessor).echo.cue)
        tail.release(); effects.release()
        EqualizerSettings.write(prefs, first)
        assertEquals(next, main.equalizer.config)
    }

    @Test fun releasingAnEarlierTailDoesNotDetachItsReplacement() {
        val effects = PlusAudioEffects(context)
        effects.start()
        val old = effects.createTail()
        val current = effects.createTail()
        old.release()
        val lane = BlendLanes(0, 1_000, floatArrayOf(1f), floatArrayOf(-18f))
        effects.shelfLanes(lane, null)
        assertSame(lane, (current.processors[2] as EqualizerProcessor).equalizer.lane)
        assertNull((old.processors[2] as EqualizerProcessor).equalizer.lane)
        current.release(); effects.release()
    }
}
