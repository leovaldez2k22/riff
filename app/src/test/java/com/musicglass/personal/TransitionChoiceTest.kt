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
