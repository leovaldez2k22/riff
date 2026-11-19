package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Automix plan 2.3: the transition table, one test a row. */
class TransitionChoiceTest {
    private val plain = Ending.Plain
    @Test fun riffAndSmartHaveNoBeatRows() =
        assertEquals(Transition.SMART, chooseTransition(onBeat = false, echoFits = true, ending = Ending.FadeOut(1), tempoGap = .01, beatsSure = true))
    @Test fun anEchoOutKeepsTodaysRuleUntilTheOwnersListen() =
        assertEquals("before the fade row: no echo-out is lost", Transition.ECHO, chooseTransition(true, echoFits = true, ending = Ending.FadeOut(1), tempoGap = .12, beatsSure = true))
    @Test fun aFadeOutIsBlendedWithoutBeatWork() =
        assertEquals(Transition.FADE, chooseTransition(true, false, Ending.FadeOut(1), .01, true))
    @Test fun unsureBeatsGetSmartsBlend() {
        assertEquals(Transition.SMART, chooseTransition(true, false, plain, .01, beatsSure = false))
        assertEquals("no incoming grid", Transition.SMART, chooseTransition(true, false, plain, null, beatsSure = false))
    }
    @Test fun closeTemposGetABeatBlend() {
        assertEquals(Transition.BEAT, chooseTransition(true, false, plain, .01, true))
        assertEquals("1.5 % to 8 %: 1.10 shortens it", Transition.BEAT, chooseTransition(true, false, plain, .08, true))
        assertEquals("a cold ending: on a downbeat, 2.4's length", Transition.BEAT, chooseTransition(true, false, Ending.Cold, .02, true))
    }
    @Test fun farTemposWithoutAnEchoGetAShortBlend() =
        assertEquals(Transition.SHORT, chooseTransition(true, false, plain, .12, true))

    // Automix plan 3.3: Riff+'s filter sweep takes key clashes and pairs without usable beats, after the echo and the fade.
    @Test fun clashingKeysAndUnusableBeatsAreSweptInRiffPlus() {
        assertEquals(Transition.SWEEP, chooseTransition(true, false, plain, .01, true, canSweep = true, keysClash = true))
        assertEquals("unsure beats", Transition.SWEEP, chooseTransition(true, false, plain, .01, false, canSweep = true))
        assertEquals("no incoming grid", Transition.SWEEP, chooseTransition(true, false, plain, null, false, canSweep = true))
        assertEquals("an echo-out first", Transition.ECHO, chooseTransition(true, true, plain, .12, true, canSweep = true, keysClash = true))
        assertEquals("a fade first", Transition.FADE, chooseTransition(true, false, Ending.FadeOut(1), .01, true, canSweep = true, keysClash = true))
        assertEquals("keys that agree keep the beat blend", Transition.BEAT, chooseTransition(true, false, plain, .01, true, canSweep = true))
        assertEquals("Riff has no sweep", Transition.BEAT, chooseTransition(true, false, plain, .01, true, keysClash = true))
        assertEquals("nor has Smart", Transition.SMART, chooseTransition(false, false, plain, .01, true, canSweep = true, keysClash = true))
    }

    @Test fun aSweepsLanesFilterTheOutgoingSongInsteadOfTheSwap() {
        val pair = blendLanes(200_000, 6_000, 0, SmartPlan(194_000, 200_000, 0, sweep = true), shelved = true)
        val hp = pair.outgoing.highPassHz!!
        assertEquals(SWEEP_FROM_HZ, hp.first(), .01f)
        assertEquals(SWEEP_TO_HZ, hp.last(), .5f)
        assertEquals("half way on a log scale", Math.sqrt((SWEEP_FROM_HZ * SWEEP_TO_HZ).toDouble()), hp[3_000].toDouble(), .5)
        assertTrue("no shelves", pair.outgoing.lowCutDb == null && pair.incoming.lowCutDb == null)
        assertTrue("the incoming song is not filtered", pair.incoming.highPassHz == null)
        assertEquals("equal power", crossfadeGains(.5f).first, pair.outgoing.gain[3_000], 1e-6f)
        assertTrue("Riff never sweeps", blendLanes(200_000, 6_000, 0, SmartPlan(194_000, 200_000, 0, sweep = true), shelved = false).outgoing.highPassHz == null)
    }

    @Test fun theNarrowerEchoRowNeedsALoudPercussiveBar() {
        // 120 BPM: the low band jumps 20 dB on each beat (a kick) at the body's level; or sits still.
        val beats = BeatGrid(120.0, LongArray(80) { 160_000L + it * 500 }, LongArray(20) { 160_000L + it * 2_000 }, .9f, .9f)
        fun tail(kick: Boolean, level: Float) = TrackEnvelope(160_000, FloatArray(400) { level }, FloatArray(400) { if (kick && it % 5 == 0) -10f else -30f }, 200_000, beats)
        val loud = TrackEnvelope(160_000, FloatArray(400) { if (it < 300) -10f else -10f }, tail(true, -10f).lowDb, 200_000, beats)
        assertTrue(echoLoudAndPercussive(loud, 180_000))
        assertFalse("no kick", echoLoudAndPercussive(tail(false, -10f), 180_000))
        val quietBar = TrackEnvelope(160_000, FloatArray(400) { if (it in 180..199) -20f else -10f }, tail(true, -10f).lowDb, 200_000, beats)
        assertFalse("quiet at the cut", echoLoudAndPercussive(quietBar, 180_000))
    }
}
