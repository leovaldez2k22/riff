package com.musicglass.personal

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Automix plan 0.2: the offline renderer on Riff's plain law, against what the gain law says it should give. */
class BlendRenderTest {
    private val rate = 48_000
    private val renderer = BlendRenderer(rate, 2)

    @Test fun aPlainBlendOfTwoNoisesStaysWithin1LU() {
        val out = BlendFixtures.noise(1, 180_000, 20_000, -20.0)
        val inc = BlendFixtures.noise(2, 0, 20_000, -20.0)
        val result = renderer.render(out, inc, plan = null, blendMs = 6_000, endMs = 200_000)
        // Plan 7.1: short-term loudness, 3 s windows for a blend of 4 s or more, against the line between the songs' levels.
        val mix = BlendMetrics.shortTermLoudness(result.mix, rate, 2, windowMs = 3_000)
        val before = BlendMetrics.shortTermLoudness(BlendFixtures.noise(1, 0, 3_000, -20.0).samples.toFloats(), rate, 2, windowMs = 3_000).single()
        val deviation = mix.maxOf { kotlin.math.abs(it - before) }
        assertTrue("equal-power keeps two equal noises within 1 LU of their level: $deviation LU", deviation <= 1.0)
        // The faster 400 ms measure too: still well inside.
        val fast = BlendMetrics.shortTermLoudness(result.mix, rate, 2).maxOf { kotlin.math.abs(it - before) }
        assertTrue("400 ms windows: $fast LU", fast <= 1.0)
    }

    @Test fun thePlainBlendMatchesTheAnalyticEqualPowerSumWithinATenthOfADecibel() {
        // Two sines far apart in frequency: their powers add over a window, as two songs' do.
        val out = BlendFixtures.sine(440.0, 180_000, 20_000, -12.0)
        val inc = BlendFixtures.sine(1_000.0, 0, 20_000, -18.0)
        val result = renderer.render(out, inc, plan = null, blendMs = 6_000, endMs = 200_000)
        val outPower = Math.pow(10.0, -12.0 / 10); val inPower = Math.pow(10.0, -18.0 / 10)
        val window = rate * 400 / 1_000
        var worst = 0.0
        for (from in 0 until result.frames - window step window) {
            val rendered = BlendMetrics.rms(result.mix, from * 2, (from + window) * 2).let { it * it }
            // The continuous law over the same window: cos² and sin² of the share of the blend.
            var analytic = 0.0
            for (f in from until from + window) {
                val t = f.toDouble() / result.frames * PI / 2
                analytic += cos(t) * cos(t) * outPower + sin(t) * sin(t) * inPower
            }
            analytic /= window
            worst = maxOf(worst, kotlin.math.abs(10 * log10(rendered / analytic)))
        }
        assertTrue("rendered against analytic, worst window: $worst dB", worst <= .1)
    }

    @Test fun theLanesHoldTheLawAndTheBlendRunsItsLength() {
        val out = BlendFixtures.sine(440.0, 190_000, 10_000, -12.0)
        val inc = BlendFixtures.sine(1_000.0, 0, 10_000, -12.0)
        val result = renderer.render(out, inc, plan = null, blendMs = 3_000, endMs = 200_000)
        assertEquals(3_000.0, result.msOf(result.frames), .5)
        val lanes = result.lanes
        assertEquals("the outgoing lane is in its song's time", 197_000_000L, lanes.outgoing.startUs)
        assertEquals("the incoming lane is in its own", 0L, lanes.incoming.startUs)
        assertEquals("the handover's levels first", 1f, lanes.outgoing.gainAt(197_000_000.0), 0f)
        assertEquals(0f, lanes.incoming.gainAt(0.0), 0f)
        assertEquals(crossfadeGains(16f / 3_000).first, lanes.outgoing.gainAt(197_016_000.0), 1e-6f)
        assertTrue("the incoming is at full level by the end", lanes.incoming.gainAt(3_000_000.0) > .99f)
    }

    // Automix plan 1.2: Riff has no shelves, and its blends now carry the trim through the boosters.
    @Test fun theTrimIsAppliedWithoutShelves() {
        val out = BlendFixtures.noise(1, 180_000, 20_000, -20.0)
        val inc = BlendFixtures.noise(2, 0, 20_000, -20.0)
        val plan = SmartPlan(194_000, 200_000, 0)
        val blocks = (plan.blendMs / ENVELOPE_BLOCK_MS).toInt()
        val plain = renderer.render(out, inc, plan, shelved = false)
        val trimmed = renderer.render(out, inc, plan.copy(trimDb = FloatArray(blocks) { -3f }), shelved = false)
        // The middle second, well past the boosters' 30 ms ramp.
        val from = trimmed.frames / 2 - rate / 2; val to = trimmed.frames / 2 + rate / 2
        val db = 20 * log10(BlendMetrics.rms(trimmed.mix, from * 2, to * 2) / BlendMetrics.rms(plain.mix, from * 2, to * 2))
        assertEquals("−3 dB through the boosters", -3.0, db, .1)
        assertEquals("the plain lane has the law alone", crossfadeGains(.5f).second, plain.lanes.incoming.gainAt(3_000_000.0), 1e-6f)
    }

    // Automix plan 1.2: the envelope's K-weighted lane is the meter's own measure.
    @Test fun theEnvelopesKWeightedLaneIsTheMeters() {
        // At 48 kHz the filters designed from the analog prototypes are the standard's published coefficients.
        val shelf = KWeighting.shelf(48_000); val reference = Biquad(1.53512485958697, -2.69169618940638, 1.19839281085285, -1.69065929318241, .73248077421585)
        val high = KWeighting.highPass(48_000); val referenceHigh = Biquad(1.0, -2.0, 1.0, -1.99004745483398, .99007225036621)
        val noise = java.util.Random(5)
        repeat(4_800) { val x = noise.nextGaussian() * .1; assertEquals(reference.next(x), shelf.next(x), 1e-9); assertEquals(referenceHigh.next(x), high.next(x), 1e-9) }
        // A tone and a noise, 3 s each: the lane's blocks, as power, match the meter over the same 3 s (less its -0.691).
        for (pcm in listOf(BlendFixtures.sine(5_000.0, 0, 3_000, -12.0), BlendFixtures.noise(7, 0, 3_000, -20.0))) {
            val envelope = EnvelopeBuilder(rate, 2, 0, beats = false).apply { add(pcm.samples) }.build(3_000)
            val lane = 10 * log10(envelope.kDb!!.map { Math.pow(10.0, it / 10.0) }.average())
            val meter = BlendMetrics.shortTermLoudness(pcm.samples.toFloats(), rate, 2, windowMs = 3_000).single() + .691
            assertEquals(meter, lane, .05)
        }
        // The shelf: a 5 kHz tone reads about 4 dB louder than its unweighted level.
        val tone = BlendFixtures.sine(5_000.0, 0, 1_000, -12.0)
        val e = EnvelopeBuilder(rate, 2, 0, beats = false).apply { add(tone.samples) }.build(1_000)
        assertTrue("${e.kDb!![5] - e.loudnessDb[5]} dB over (stereo sums 3 dB more)", e.kDb[5] - e.loudnessDb[5] in 6.5f..7.5f)
    }

    // Automix plan 1.10's acceptance: two click tracks 3 % apart, aligned by the planner and rendered.
    private fun clicks(bpm: Double, startMs: Long, ms: Long): Pair<BlendRenderer.Pcm, BeatGrid> {
        val beat = 60_000.0 / bpm
        val samples = ShortArray((ms * rate / 1_000).toInt() * 2)
        val times = generateSequence(0.0) { it + beat }.takeWhile { it < ms - 10 }.toList()
        for (t in times) { val from = (t * rate / 1_000).toInt(); for (i in 0 until rate / 200) { val v = (16_000 * sin(2 * PI * 2_000 * i / rate)).toInt().toShort(); samples[(from + i) * 2] = v; samples[(from + i) * 2 + 1] = v } }
        val beats = LongArray(times.size) { startMs + times[it].toLong() }
        return BlendRenderer.Pcm(startMs, samples) to BeatGrid(bpm, beats, LongArray((beats.size + 3) / 4) { beats[it * 4] }, .9f, .9f)
    }
    /** Where each click starts in [share] (one player's output in the blend), in ms of the blend. */
    private fun onsets(share: FloatArray): List<Double> {
        val quiet = rate / 100 // 10 ms of silence before a click
        var silent = quiet; val out = ArrayList<Double>()
        for (f in 0 until share.size / 2) { if (share[f * 2] != 0f) { if (silent >= quiet) out += f * 1_000.0 / rate; silent = 0 } else silent++ }
        return out
    }
    private fun worstDrift(plan: SmartPlan, out: Pair<BlendRenderer.Pcm, BeatGrid>, inc: Pair<BlendRenderer.Pcm, BeatGrid>): Double {
        val result = renderer.render(out.first, inc.first, plan)
        val a = onsets(result.outgoing); val b = onsets(result.incoming)
        // Only clicks both players sound, past the incoming player's first step at level 0.
        return a.filter { it >= 50 && it <= result.msOf(result.frames) - 50 }.maxOf { t -> b.minOf { abs(it - t) } }
    }

    @Test fun clicksThreePercentApartStayWithinAQuarterBeat() {
        val out = clicks(120.0, 150_000, 50_000); val inc = clicks(123.6, 0, 30_000)
        val plan = alignToBeats(SmartPlan(188_000, 200_000, 0), out.second, inc.second)!!
        val drift = worstDrift(plan, out, inc)
        assertTrue("the planned ${plan.blendMs} ms blend: clicks at most $drift ms apart", drift <= 125.0)
        // Before 1.10: the stage 1 length, the downbeats meeting at the start.
        val before = SmartPlan(188_000, 200_000, inc.second.downbeatsMs.first(), onBeat = true)
        val old = worstDrift(before, out, inc)
        assertTrue("the 12 s blend drifted past a quarter beat: $old ms", old > 125.0)
    }

    @Test fun anEchoOutsIncomingSongComesInDownAndIsLetGoOverABar() {
        val echo = EchoOut(cutMs = 198_000, delayMs = 500, sendFromMs = 196_000)
        val plan = SmartPlan(196_000, 200_000, 0, echo = echo)
        assertEquals(0f to ECHO_ENTRY_TRIM_DB, plan.trimsAt(197_000))
        assertEquals(0f to ECHO_ENTRY_TRIM_DB, plan.trimsAt(198_000))
        assertEquals(ECHO_ENTRY_TRIM_DB / 2, plan.trimsAt(199_000).second, 1e-6f)
        assertEquals(0f to 0f, plan.trimsAt(200_000))
        assertEquals("a plain plan trims both alike", -2f to -2f, SmartPlan(194_000, 200_000, 0, trimDb = FloatArray(1_000) { -2f }).trimsAt(197_000))
    }
}

internal fun ShortArray.toFloats() = FloatArray(size) { this[it] / 32768f }
