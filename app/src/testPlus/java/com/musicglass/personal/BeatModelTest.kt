package com.musicglass.personal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Automix stage 4: the Kotlin port of Beat This!'s front end and its chunking and peak picking against its own code
 * (scripts/automix/beat_model_fixture.py), so the model on the phone sees what it saw on the PC.
 */
class BeatModelTest {
    private val fixture: JsonObject = Json.parseToJsonElement(
        javaClass.classLoader!!.getResource("automix/beat-model-fixture.json")!!.readText()).jsonObject
    private fun floats(name: String) = fixture[name]!!.jsonArray.map { it.jsonPrimitive.float }.toFloatArray()

    @Test fun theLogMelIsBeatThisOwn() {
        val n = 66_150
        val x = FloatArray(n) { i ->
            (.5 * sin(2 * PI * 440 * i / 22_050) + .3 * sin(2 * PI * 3_000 * i / 22_050 + .5) + if (i % 11_025 == 0) .8 else 0.0).toFloat()
        }
        val mel = logMel(x)
        assertEquals(fixture["logMelFrames"]!!.jsonPrimitive.int, mel.size / MODEL_BANDS)
        for ((frame, values) in fixture["logMel"]!!.jsonObject) {
            val f = frame.toInt()
            val want = values.jsonArray.map { it.jsonPrimitive.float }
            for (b in 0 until MODEL_BANDS) {
                val got = mel[f * MODEL_BANDS + b]
                assertTrue("frame $f band $b: $got, Beat This! ${want[b]}", abs(got - want[b]) <= 1e-3f + 1e-4f * abs(want[b]))
            }
        }
    }

    /** A model that marks each frame's place in its chunk, as the fixture's fake does. */
    private val marker = BeatLogits { spect, frames ->
        FloatArray(frames) { spect[it * MODEL_BANDS] + .001f * it } to FloatArray(frames) { frames.toFloat() }
    }
    private fun fake(frames: Int) = FloatArray(frames * MODEL_BANDS) { sin((it / MODEL_BANDS) * .37 + it % MODEL_BANDS).toFloat() }

    @Test fun chunksOverlapAndKeepTheEarlierAsBeatThisDoes() {
        val (beat, downbeat) = predictChunks(fake(3_100), 3_100, marker)
        assertArrayEquals(floats("chunkedBeat"), beat, 1e-4f)
        assertArrayEquals(floats("chunkedDownbeat"), downbeat, 0f)
        val (short, _) = predictChunks(fake(1_000), 1_000, marker)
        assertArrayEquals("a piece shorter than a chunk", floats("shortBeat"), short, 1e-4f)
    }

    @Test fun peaksAreBeatThisMinimalOnes() {
        val grid = gridFromLogits(floats("peaksBeat"), floats("peaksDownbeat"), startMs = 0)
        assertNotNull(grid); grid!!
        // Automix plan 1.1 places each beat between frames, so each is within half a frame (10 ms) of Beat This!'s own.
        val want = floats("beatsS").map { Math.round(it * 1_000.0) }
        assertEquals(want.size, grid.beatsMs.size)
        want.zip(grid.beatsMs.toList()).forEach { (w, g) -> assertEquals(w.toDouble(), g.toDouble(), MODEL_FRAME_MS / 2) }
        val wantDown = floats("downbeatsS").map { Math.round(it * 1_000.0) }
        assertEquals(wantDown.size, grid.downbeatsMs.size)
        wantDown.zip(grid.downbeatsMs.toList()).forEach { (w, g) -> assertEquals(w.toDouble(), g.toDouble(), MODEL_FRAME_MS / 2) }
        assertEquals(120.0, grid.bpm, .5)
        assertTrue("steady and likely beats are sure", grid.confidence > .35f)
    }

    // Automix plan 1.1.
    @Test fun aPeakBetweenFramesIsPlacedBetweenThem() {
        // A logit peak whose true top is a third of a frame after frame 10: a parabola sampled at 9, 10 and 11.
        val top = 10 + 1.0 / 3
        val y = FloatArray(20) { (4 - (it - top) * (it - top)).toFloat() }
        assertEquals(top, refine(y, 10), 1e-6)
        assertEquals("an even peak stays on its frame", 10.0, refine(FloatArray(20) { (4 - (it - 10.0) * (it - 10.0)).toFloat() }, 10), 1e-9)
        assertEquals("a flat top is not moved", 5.0, refine(FloatArray(10) { 1f }, 5), 1e-9)
    }

    @Test fun tempoComesFromTheLineNotOneGap() {
        // 113 BPM: a beat every 530.97 ms, so on 20 ms frames the gaps are 520 or 540 and their median 111.1 or 115.4.
        val beatMs = 60_000 / 113.0
        val frames = 1_500
        val logits = FloatArray(frames) { -6f }
        var t = 100.0
        while (t / MODEL_FRAME_MS < frames - 2) {
            // Each beat's logit bump, sampled where the frames fall, as the model's sharp peaks are.
            val centre = t / MODEL_FRAME_MS
            for (f in (centre - 2).toInt()..(centre + 2).toInt()) if (f in 0 until frames) logits[f] = maxOf(logits[f], (4 - 6 * (f - centre) * (f - centre)).toFloat())
            t += beatMs
        }
        val grid = gridFromLogits(logits, FloatArray(frames) { -6f }, 0)!!
        assertEquals("the line through the beats, not one 20 ms-rounded gap", 113.0, grid.bpm, .2)
    }

    @Test fun aShortOrBrokenRunKeepsTheMedian() {
        assertNull("fewer than eight steady beats", fittedBeatMs(doubleArrayOf(0.0, 500.0, 1_000.0, 1_500.0), 500.0))
        assertEquals(500.0, fittedBeatMs(DoubleArray(12) { it * 500.0 }, 500.0)!!, 1e-9)
        // A run broken by a missed beat: the longer side is fitted.
        val broken = (0 until 4).map { it * 500.0 } + (0 until 10).map { 2_500.0 + it * 497.0 }
        assertEquals(497.0, fittedBeatMs(broken.toDoubleArray(), 500.0)!!, 1e-6)
    }

    @Test fun withoutAPulseThereIsNoGrid() {
        assertNull(gridFromLogits(FloatArray(400) { -4f }, FloatArray(400) { -4f }, 0))
    }

    @Test fun resamplingKeepsATonesPitchAndLevel() {
        val tone = FloatArray(48_000) { sin(2 * PI * 1_000 * it / 48_000).toFloat() }
        val out = resample(tone, 48_000, MODEL_RATE)
        assertEquals(MODEL_RATE, out.size)
        // Away from the edges it is the same tone at the new rate.
        for (i in 1_000 until 21_000 step 97) assertEquals(sin(2 * PI * 1_000 * i / MODEL_RATE).toFloat(), out[i], .01f)
        val high = FloatArray(48_000) { sin(2 * PI * 15_000 * it / 48_000).toFloat() }
        assertTrue("above the new Nyquist it is gone", resample(high, 48_000, MODEL_RATE).drop(1_000).dropLast(1_000).maxOf { abs(it) } < .01f)
    }
}
