package com.musicglass.personal

import kotlin.math.PI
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

    @Test fun eachStepHoldsTheLawsVolumesAndTheBlendRunsItsLength() {
        val out = BlendFixtures.sine(440.0, 190_000, 10_000, -12.0)
        val inc = BlendFixtures.sine(1_000.0, 0, 10_000, -12.0)
        val result = renderer.render(out, inc, plan = null, blendMs = 3_000, endMs = 200_000)
        assertEquals(3_000.0, result.msOf(result.frames), .5)
        assertEquals("the handover's levels first", 1f to 0f, result.volumes.first())
        assertEquals(crossfadeGains(16f / 3_000).first, result.volumes[1].first, 1e-6f)
        assertTrue("the incoming is at full level by the end", result.volumes.last().second > .99f)
    }
}

internal fun ShortArray.toFloats() = FloatArray(size) { this[it] / 32768f }
