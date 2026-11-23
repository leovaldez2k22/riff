package com.musicglass.personal

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Automix stage 1: the envelope, the plan and the bass swap. */
class SmartTransitionTest {
    /** An envelope from levels in dB, one per 100 ms block. */
    private fun envelope(startMs: Long, durationMs: Long, vararg runs: Pair<Float, Int>): TrackEnvelope {
        val levels = runs.flatMap { (db, blocks) -> List(blocks) { db } }.toFloatArray()
        return TrackEnvelope(startMs, levels, levels.copyOf(), durationMs)
    }

    @Test fun findsTheEndsTheOutroAndTheIntro() {
        // A 45 s tail of a 200 s song: 30 s of body, 8 s fading, then silence.
        val tail = envelope(155_000, 200_000, -10f to 300, -18f to 80, -70f to 70)
        assertEquals(155_000L + 38_000 + 300, tail.audibleEndMs())
        assertEquals(-10f, tail.bodyDb)
        assertEquals(185_000L, tail.outroStartMs())
        val head = envelope(0, 180_000, -70f to 10, -30f to 40, -9f to 250)
        assertEquals(1_000L, head.audibleStartMs())
        assertEquals(5_000L, head.introEndMs())
    }

    @Test fun planStartsAtTheOutroAndEndsWithTheSound() {
        val tail = envelope(155_000, 200_000, -10f to 300, -18f to 80, -70f to 70)
        val plan = planSmartTransition(tail, null)!!
        // The blend is the song's own outro, 8.3 s, whatever the crossfade slider says.
        assertEquals(193_300L, plan.endMs); assertEquals(185_000L, plan.startMs); assertEquals(8_300L, plan.blendMs)
        val shortOutro = envelope(155_000, 200_000, -10f to 330, -18f to 50, -70f to 70)
        assertEquals("a 5 s outro sets a shorter blend", 5_300L, planSmartTransition(shortOutro, null)!!.blendMs)
        assertEquals(0L, plan.incomingStartMs)
    }

    @Test fun aShortOutroUsesTheSettingAndBlendsStayInBounds() {
        val abrupt = envelope(155_000, 200_000, -10f to 440, -70f to 10)
        // An abrupt end has no outro to blend over: the shortest blend.
        assertEquals(SMART_MIN_BLEND_MS, planSmartTransition(abrupt, null)!!.blendMs)
        // A long, slow outro: 12 s at most.
        val long = envelope(155_000, 200_000, -10f to 300, -16f to 140, -70f to 10)
        assertEquals(SMART_MAX_BLEND_MS, planSmartTransition(long, null)!!.blendMs)
    }

    @Test fun theIncomingSongSkipsAShortQuietIntroOnly() {
        val tail = envelope(155_000, 200_000, -10f to 440, -70f to 10)
        val quietIntro = envelope(0, 180_000, -70f to 5, -30f to 45, -9f to 250)
        assertEquals(4_000L, planSmartTransition(tail, quietIntro, 6_000)!!.incomingStartMs)
        assertEquals("not for speech", 500L, planSmartTransition(tail, quietIntro, 6_000, incomingIsMusic = false)!!.incomingStartMs)
        val longIntro = envelope(0, 180_000, -70f to 5, -30f to 150, -9f to 145)
        assertEquals(500L, planSmartTransition(tail, longIntro, 6_000)!!.incomingStartMs)
    }

    @Test fun noPlanWithoutAReadableEnd() {
        assertNull(planSmartTransition(null, null, 6_000))
        assertNull(planSmartTransition(envelope(0, 10_000, -80f to 50), null, 6_000))
    }

    @Test fun theBassSwapsAtTheMidpoint() {
        // The plain smart blend's swap: 1 s around the midpoint of an 8 s blend from 100 s.
        val swap = BassSwap(104_000, BASS_SWAP_MS)
        assertEquals(0f, bassShare(100_000, swap)); assertEquals(0f, bassShare(103_400, swap))
        assertEquals(.5f, bassShare(104_000, swap), .01f)
        assertEquals(1f, bassShare(104_600, swap)); assertEquals(1f, bassShare(108_000, swap))
    }

    @Test fun anAlbumInOrderIsLeftAlone() {
        assertTrue(albumInOrder("Album", 3, "Album", 4))
        assertFalse(albumInOrder("Album", 3, "Album", 6)); assertFalse(albumInOrder("Album", 3, "Other", 4)); assertFalse(albumInOrder(null, 3, null, 4))
    }

    @Test fun theBuilderMeasuresLevelAndLowBand() {
        val rate = 48_000; val builder = EnvelopeBuilder(rate, 2, 0)
        fun tone(hz: Double, amplitude: Double) = ShortArray(rate * 2) { (sin(2 * PI * hz * (it / 2) / rate) * amplitude * 32767).toInt().toShort() }
        builder.add(tone(60.0, .5)); builder.add(tone(5_000.0, .5))
        val env = builder.build(2_000)
        assertEquals(20, env.loudnessDb.size)
        assertEquals(-9f, env.loudnessDb[5], .3f)
        assertTrue("60 Hz is low", env.lowDb[5] > -12f)
        assertTrue("5 kHz is not", env.lowDb[15] < -40f)
    }

    // Automix stage 2: a 120 BPM grid (500 ms beats) with downbeats every 2 s.
    private fun grid(firstMs: Long, count: Int, confidence: Float = .9f, downbeat: Float = .7f) = BeatGrid(120.0,
        LongArray(count) { firstMs + it * 500L }, LongArray(count / 4) { firstMs + it * 2_000L }, confidence, downbeat)

    @Test fun aSureBlendStartsOnADownbeatAndEntersOnOne() {
        val plan = SmartPlan(190_300, 198_000, 1_200)
        val aligned = alignToBeats(plan, grid(160_000, 80), grid(150, 60), phase = 0)!!
        assertTrue(aligned.onBeat)
        assertEquals("the phrase line nearest the stage 1 start", 192_000L, aligned.startMs)
        assertEquals("another phase, another line", 190_000L, alignToBeats(plan, grid(160_000, 80), grid(150, 60), phase = 3)!!.startMs)
        assertEquals("no phrase known: the nearest downbeat", 190_000L, alignToBeats(plan, grid(160_000, 80), grid(150, 60))!!.startMs)
        assertEquals(198_000L, aligned.endMs)
        assertEquals("the first downbeat after the entry", 2_150L, aligned.incomingStartMs)
    }

    @Test fun unsureBeatsKeepStageOne() {
        val plan = SmartPlan(190_300, 198_000, 1_200)
        assertNull(alignToBeats(plan, grid(160_000, 80, confidence = .2f), grid(150, 60)))
        assertNull(alignToBeats(plan, grid(160_000, 80), grid(150, 60, downbeat = .1f)))
        assertNull(alignToBeats(plan, null, grid(150, 60)))
    }

    @Test fun noDownbeatNearTheStartKeepsStageOne() =
        assertNull(alignToBeats(SmartPlan(190_300, 198_000, 1_200), grid(100_000, 80), grid(150, 60)))

    // Automix plan 1.9: each plan says why it is placed as it is.
    private fun beats(bpm: Double, firstMs: Long, bars: Int, confidence: Float = .9f, downbeat: Float = .9f): BeatGrid {
        val beat = 60_000.0 / bpm
        return BeatGrid(bpm, LongArray(bars * 4) { (firstMs + it * beat).toLong() }, LongArray(bars) { (firstMs + it * beat * 4).toLong() }, confidence, downbeat)
    }
    private fun withBeats(e: TrackEnvelope, grid: BeatGrid?) = TrackEnvelope(e.startMs, e.loudnessDb, e.lowDb, e.durationMs, grid)

    @Test fun eachPlanSaysWhy() {
        val tailLevels = envelope(150_000, 200_000, -10f to 400, -80f to 50)
        val headLevels = envelope(0, 180_000, -10f to 300)
        val tail = withBeats(tailLevels, beats(120.0, 150_000, 20))
        val head = withBeats(headLevels, beats(120.0, 0, 15))
        fun why(t: TrackEnvelope, h: TrackEnvelope?, onBeat: Boolean = true) = planSmartTransition(t, h, onBeat = onBeat)!!.why
        assertEquals(PlanWhy.SMART, why(tail, head, onBeat = false))
        assertEquals(PlanWhy.NO_HEAD, why(tail, null))
        assertEquals(PlanWhy.NO_BEATS_OUT, why(tailLevels, head))
        assertEquals(PlanWhy.NO_BEATS_IN, why(tail, headLevels))
        assertEquals(PlanWhy.UNSURE, why(tail, withBeats(headLevels, beats(120.0, 0, 15, confidence = .2f))))
        assertEquals("the outgoing song's downbeats end long before its blend", PlanWhy.NO_DOWNBEAT_IN_REACH,
            why(withBeats(tailLevels, beats(120.0, 150_000, 8)), head))
        assertEquals(PlanWhy.ECHO, why(tail, withBeats(headLevels, beats(100.0, 0, 12))))
        assertEquals("no phrase line found: aligned on a downbeat", PlanWhy.ALIGNED, why(tail, head))
        // The bass comes and goes every fourth bar from the third, so the phrase is known.
        val low = FloatArray(450) { block -> val bar = block / 20; if (block >= 400) -80f else if (bar < 2 || ((bar - 2) / 4) % 2 == 1) -30f else -10f }
        val phrased = TrackEnvelope(150_000, tailLevels.loudnessDb, low, 200_000, beats(120.0, 150_000, 23))
        assertEquals("the phrase found from the bass", PlanWhy.ALIGNED_PHRASE, why(phrased, head))
    }

    // Automix plan 1.2, owner 13 Nov: the trim aims at each song's own level crossed over, not a line between the songs.
    @Test fun theTrimLeavesAFadingOutroAloneAndTakesOffTheSum() {
        // The outgoing song fades 2 dB a second through the blend; the next song is steady.
        val fade = (0 until 8).map { -12f - 2 * it to 10 }.toTypedArray()
        val tail = envelope(180_000, 200_000, -10f to 50, *fade, -30f to 70)
        val plan = SmartPlan(185_000, 193_000, 0)
        val trim = loudnessTrim(plan, tail, envelope(0, 200_000, -16f to 300), 0f, 0f)!!
        assertTrue("never lifts the fade: ${trim.maxOrNull()}", trim.all { it <= .05f })
        assertTrue("two songs summed are turned down mid-blend: ${trim.minOrNull()}", trim.minOrNull()!! < -1f)
    }

    // Automix plan 2.3.
    @Test fun automixBlendsAFadeOverItsFadeAndFarTemposShortly() {
        val fadeLevels = TrackEnvelope(150_000, FloatArray(500) { b -> val t = 150.0 + b / 10.0
            when { t < 190 -> -10f; t < 198 -> (-10 - 2 * (t - 190)).toFloat(); else -> -80f } }, FloatArray(500) { -20f }, 200_000)
        val head = withBeats(envelope(0, 180_000, -10f to 300), beats(120.0, 0, 15))
        val fade = planSmartTransition(withBeats(fadeLevels, beats(120.0, 150_000, 24)), head, onBeat = true)!!
        assertEquals(PlanWhy.FADE, fade.why); assertFalse("no beat work", fade.onBeat)
        // A tempo gap of 12 % and no phrase line to cut on: a short blend, no alignment.
        val tail = withBeats(envelope(150_000, 200_000, -10f to 340, -20f to 100, -80f to 10), beats(120.0, 150_000, 23, downbeat = .6f))
        val far = planSmartTransition(tail, withBeats(envelope(0, 180_000, -30f to 120, -10f to 180), beats(134.4, 0, 15)), onBeat = true)!!
        assertTrue("${far.why}", far.why == PlanWhy.SHORT || far.why == PlanWhy.ECHO)
        if (far.why == PlanWhy.SHORT) { assertTrue(far.blendMs <= SHORT_BLEND_MAX_MS); assertFalse(far.onBeat) }
    }

    // Automix plan 2.6.
    @Test fun whereAWindowIsSungComesFromItsVocalLane() {
        // Body -10 dB; vocals at -15 dB (within 12 dB) from block 20 to 49 with a 0.4 s gap, and at -30 dB elsewhere.
        val lane = FloatArray(300) { i -> if (i in 20..49 && i !in 30..33 || i in 100..101) -15f else -30f }
        val window = TrackEnvelope(155_000, FloatArray(300) { -10f }, FloatArray(300) { -20f }, 200_000, vocalDb = lane)
        assertEquals("the gap closed, the 200 ms run dropped", listOf(157_000L..160_000L), window.sungSpans())
        assertNull("no lane", TrackEnvelope(155_000, FloatArray(300) { -10f }, FloatArray(300) { -20f }, 200_000).sungSpans())
        assertEquals("nothing sung", emptyList<LongRange>(),
            TrackEnvelope(155_000, FloatArray(300) { -10f }, FloatArray(300) { -20f }, 200_000, vocalDb = FloatArray(300) { -40f }).sungSpans())
    }

    // Automix plan 2.4.
    @Test fun aFadeOutIsBlendedOverItsFade() {
        // Body at -10 dB to 190 s, then 2 dB a second down for 8 s, then silence.
        val fade = TrackEnvelope(155_000, FloatArray(450) { b -> val t = 155.0 + b / 10.0
            when { t < 190 -> -10f; t < 198 -> (-10 - 2 * (t - 190)).toFloat(); else -> -80f } }, FloatArray(450) { -20f }, 200_000)
        val ending = fade.ending()
        assertTrue("$ending", ending is Ending.FadeOut)
        val plan = planSmartTransition(fade, envelope(0, 180_000, -10f to 300), onBeat = false)!!
        assertEquals("the blend is the fade: from where it began", 190_000.0, plan.startMs.toDouble(), 1_000.0)
    }

    @Test fun aColdEndingGetsAShortBlend() {
        val cold = envelope(155_000, 200_000, -10f to 400, -80f to 50)
        assertEquals(Ending.Cold, cold.ending())
        val plan = planSmartTransition(cold, envelope(0, 180_000, -40f to 100, -10f to 200), onBeat = false)!!
        assertEquals(3_000L, plan.blendMs)
        assertEquals("ending on the last sound", cold.audibleEndMs(), plan.endMs)
        assertEquals("a ring-out", Ending.RingOut, envelope(155_000, 200_000, -10f to 400, -20f to 10, -30f to 10, -80f to 30).ending())
    }

    @Test fun aLongOutroOverAShortIntroIsShortened() {
        // A 10 s outro at -20 dB under a -10 dB body, plain ending.
        val tail = envelope(155_000, 200_000, -10f to 340, -20f to 100, -80f to 10)
        assertTrue("${tail.ending()}", tail.ending() == Ending.Plain || tail.ending() == Ending.RingOut)
        val longIntro = planSmartTransition(tail, envelope(0, 180_000, -30f to 120, -10f to 180), onBeat = false)!!
        val noIntro = planSmartTransition(tail, envelope(0, 180_000, -10f to 300), onBeat = false)!!
        assertTrue("an intro of its own keeps the outro's length: ${longIntro.blendMs}", longIntro.blendMs >= 9_000)
        assertEquals("a song that starts at full gets the shortest", 3_000L, noIntro.blendMs)
        assertEquals("unknown start: the outro as before", longIntro.blendMs, blendLengthMs(Ending.Plain, 199_000, longIntro.blendMs, null))
    }

    // Automix plan 2.2.
    @Test fun aDownbeatPhaseTheBassContradictsIsLessSure() {
        // 120 BPM from 150 s, 20 bars: a beat every 500 ms, so every fifth 100 ms block.
        val grid = beats(120.0, 150_000, 20, downbeat = .9f)
        fun bassOn(phase: Int) = TrackEnvelope(150_000, FloatArray(450) { -10f }, FloatArray(450) { block ->
            if (block % 5 == 0 && (block / 5) % 4 == phase) -8f else -20f }, 200_000)
        assertEquals("the bass on the grid's downbeats agrees", .9f, bassChecked(grid, bassOn(0)).downbeatConfidence, 0f)
        assertEquals("the bass a beat later halves it", .45f, bassChecked(grid, bassOn(1)).downbeatConfidence, 1e-6f)
        assertEquals("the beats themselves stay as sure", .9f, bassChecked(grid, bassOn(1)).confidence, 0f)
        assertEquals("too few beats to tell", .9f, bassChecked(beats(120.0, 150_000, 3), bassOn(1)).downbeatConfidence, 0f)
    }

    // Automix plan 1.10.
    @Test fun aWiderTempoGapShortensTheBlend() {
        val plan = SmartPlan(188_000, 200_000, 0)
        val out = beats(120.0, 150_000, 25)
        assertEquals("the same tempo keeps stage 1's length", 188_000L, alignToBeats(plan, out, beats(120.0, 0, 15))!!.startMs)
        // 3 % apart: a quarter beat of drift (125 ms) takes 4.2 s, so the blend starts on the downbeat 4 s from the end.
        assertEquals(196_000L, alignToBeats(plan, out, beats(123.6, 0, 15))!!.startMs)
        assertEquals("never under 3 s", 3_000L, alignToBeats(SmartPlan(188_000, 199_000, 0), out, beats(129.6, 0, 15))?.blendMs ?: 3_000L)
    }

    @Test fun theDownbeatsMeetAtTheSwap() {
        val plan = SmartPlan(188_000, 200_000, 0)
        val incoming = beats(123.6, 0, 15)
        val aligned = alignToBeats(plan, beats(120.0, 150_000, 25), incoming)!!
        val swap = swapOnDownbeat(aligned, beats(120.0, 150_000, 25), incoming)!!.atMs
        val inAtSwap = aligned.incomingStartMs + (swap - aligned.startMs)
        assertTrue("an incoming downbeat at the swap: $inAtSwap", incoming.downbeatsMs.any { abs(it - inAtSwap) <= 1 })
        // Within 1.5 %, they meet at the start as before.
        val close = alignToBeats(plan, beats(120.0, 150_000, 25), beats(121.0, 0, 15))!!
        assertTrue(close.incomingStartMs in beats(121.0, 0, 15).downbeatsMs)
    }

    // Automix plan 1.11.
    @Test fun twoSongsThatRunIntoEachOtherAreNotBlended() {
        val loudToTheEnd = envelope(155_000, 200_000, -10f to 450)
        val loudFromTheStart = envelope(0, 180_000, -10f to 300)
        assertTrue(gaplessJoin(loudToTheEnd, loudFromTheStart))
        val plan = planSmartTransition(loudToTheEnd, loudFromTheStart)!!
        assertEquals("a 3 s blend to the end when not one album", PlanWhy.GAPLESS, plan.why)
        assertEquals(197_000L to 200_000L, plan.startMs to plan.endMs)
        assertFalse("a fade at the end", gaplessJoin(envelope(155_000, 200_000, -10f to 400, -30f to 50), loudFromTheStart))
        assertFalse("a quiet intro", gaplessJoin(loudToTheEnd, envelope(0, 180_000, -40f to 20, -10f to 280)))
        assertFalse("silence after the end", gaplessJoin(envelope(155_000, 200_000, -10f to 400, -80f to 50), loudFromTheStart))
        // Phone, 20 Nov: one album's songs may meet quietly and still run into each other; a gap of silence still blends.
        assertTrue("one album, a quiet meeting", gaplessJoin(envelope(155_000, 200_000, -10f to 400, -30f to 50), envelope(0, 180_000, -40f to 20, -10f to 280), oneAlbum = true))
        assertFalse("one album, silence after the end", gaplessJoin(envelope(155_000, 200_000, -10f to 400, -80f to 50), loudFromTheStart, oneAlbum = true))
        assertTrue(sameAlbum("Discovery", " discovery")); assertFalse(sameAlbum("", "")); assertFalse(sameAlbum("A", "B"))
    }

    // Automix plan 1.4: the monitor asks five times a second; the planner runs once per change of its inputs.
    @Test fun planningRunsOncePerChangeOfItsInputs() {
        val memo = PlanMemo()
        val tail = envelope(155_000, 200_000, -10f to 300, -18f to 80, -70f to 70)
        repeat(50) { memo.plan(listOf("a", "b", tail, 0f)) { planSmartTransition(tail, null) } }
        assertEquals(1, memo.runs)
        memo.plan(listOf("a", "b", tail, -3f)) { planSmartTransition(tail, null) }
        assertEquals("a new gain is a new plan", 2, memo.runs)
        val again = envelope(155_000, 200_000, -10f to 300, -18f to 80, -70f to 70)
        memo.plan(listOf("a", "b", again, -3f)) { planSmartTransition(again, null) }
        assertEquals("a re-read analysis is a new plan, even with the same levels", 3, memo.runs)
    }
}
