package com.musicglass.personal

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10

/** Automix plan 3.2 (AM-20): the two players' sum is kept under full scale. */
class BlendHeadroomTest {
    private val rate = 48_000
    private val renderer = BlendRenderer(rate, 2)

    private fun envelope(pcm: BlendRenderer.Pcm, durationMs: Long): TrackEnvelope =
        EnvelopeBuilder(rate, 2, pcm.startMs, beats = false).apply { add(pcm.samples) }.build(durationMs)

    // Uniform noise at -4.8 dB RMS: its samples reach full scale, so the two summed would pass it by up to 6 dB.
    private val out = BlendFixtures.noise(1, 180_000, 20_000, -4.8)
    private val inc = BlendFixtures.noise(2, 0, 20_000, -4.8)
    private val bare = SmartPlan(194_000, 200_000, 0)
    private val planned = planSmartTransition(envelope(out, 200_000), envelope(inc, 200_000), onBeat = false)

    @Test fun anEnvelopeKeepsEachBlocksPeak() {
        val e = envelope(BlendFixtures.sine(440.0, 0, 1_000, -6.0 - 3.01), 1_000)
        val peaks = e.peakDb!!
        assertEquals(e.loudnessDb.size, peaks.size)
        // A sine 3 dB under its peak in RMS: its peak is -6 dBFS.
        peaks.forEach { assertEquals(-6.0, it.toDouble(), .1) }
    }

    @Test fun thePeakLaneIsKeptToHalfADecibel() {
        val e = envelope(out, 200_000)
        val back = decodeEnvelope(encodeEnvelope(e, "yt:a:tail"), "yt:a:tail")!!
        val a = e.peakDb!!; val b = back.peakDb!!
        assertEquals(a.size, b.size)
        a.indices.forEach { assertEquals(a[it], b[it], .25f) }
    }

    @Test fun aPlanCarriesBothSongsPeaksWhenItHasThem() {
        assertNotNull(planned?.peaks)
        val noPeaks = TrackEnvelope(180_000, FloatArray(200) { -20f }, FloatArray(200) { -30f }, 200_000)
        assertNull(planSmartTransition(noPeaks, envelope(inc, 200_000), onBeat = false)?.peaks)
    }

    @Test fun twoFullScaleNoisesNeverClip() {
        val plan = bare.copy(peaks = blendPeaks(bare, envelope(out, 200_000), envelope(inc, 200_000), 0f, 0f))
        assertNotNull(plan.peaks)
        val held = renderer.render(out, inc, plan)
        val loose = renderer.render(out, inc, bare)
        assertTrue("without headroom the sum passes full scale: ${BlendMetrics.peak(loose.mix)}", BlendMetrics.peak(loose.mix) > 1f)
        val peakDb = 20 * log10(BlendMetrics.peak(held.mix).toDouble())
        assertTrue("the sum's peak: ${"%.2f".format(peakDb)} dBFS", peakDb <= -.1)
        // The dip: the held blend against the loose one, in 400 ms windows of loudness. Two songs at full scale meeting at
        // equal power (0.71 each) can only stay under the ceiling 3 dB down and then the ceiling's 0.3 dB: this fixture is
        // that worst case. The plan's "under 3 dB" is measured on the owner's set (AutomixBlendEvaluation).
        val a = BlendMetrics.shortTermLoudness(held.mix, rate, 2); val b = BlendMetrics.shortTermLoudness(loose.mix, rate, 2)
        val dip = a.indices.maxOf { b[it] - a[it] }
        assertTrue("the dip: ${"%.2f".format(dip)} dB", dip <= 3.0 - HEADROOM_CEILING_DB + .05)
    }

    @Test fun quietSongsAreLeftAlone() {
        val quietOut = BlendFixtures.noise(3, 180_000, 20_000, -20.0); val quietIn = BlendFixtures.noise(4, 0, 20_000, -20.0)
        val plan = bare.copy(peaks = blendPeaks(bare, envelope(quietOut, 200_000), envelope(quietIn, 200_000), 0f, 0f))
        val pair = blendLanes(200_000, 6_000, 0, plan, shelved = false)
        val plain = blendLanes(200_000, 6_000, 0, bare, shelved = false)
        assertArrayEquals(plain.outgoing.gain, pair.outgoing.gain, 0f)
        assertArrayEquals(plain.incoming.gain, pair.incoming.gain, 0f)
    }

    @Test fun theCutIsSmoothAndInPlaceBeforeThePeak() {
        // One loud moment at 3 s of a 6 s blend: the cut starts 200 ms before it and is never short of what it needs.
        val peaks = BlendPeaks(194_000, FloatArray(80) { if (it == 30) 0f else -20f }, 0, FloatArray(80) { if (it == 30) 0f else -20f })
        val outGain = FloatArray(6_001) { .7071f }; val inGain = FloatArray(6_001) { .7071f }
        applyHeadroom(outGain, inGain, 194_000, 0, peaks)
        val ceiling = dbToGain(HEADROOM_CEILING_DB)
        for (k in 3_000 until 3_100) assertTrue("at $k ms the sum is ${outGain[k] + inGain[k]}", outGain[k] + inGain[k] <= ceiling + 1e-4f)
        assertEquals("untouched well before", .7071f, outGain[2_500], 0f)
        val steps = outGain.toList().zipWithNext { a, b -> kotlin.math.abs(b - a) }
        assertTrue("no step: ${steps.max()}", steps.max() < .002f)
    }
}
