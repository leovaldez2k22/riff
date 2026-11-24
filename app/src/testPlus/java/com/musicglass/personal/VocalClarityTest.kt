package com.musicglass.personal

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class VocalClarityTest {
    @Test fun stemMixRaisesVoiceByExpectedStepWithoutMovingInstrumental() {
        val inst: Short = 4_000
        val vocal = 2_000
        val song = (inst + vocal).toShort()
        val off = mixStemVocalClarity(song, inst, VocalClarityLevel.Off.linearVocalGain, 1f)
        val plus3 = mixStemVocalClarity(song, inst, VocalClarityLevel.Plus3.linearVocalGain, 1f)
        val plus6 = mixStemVocalClarity(song, inst, VocalClarityLevel.Plus6.linearVocalGain, 1f)
        val plus9 = mixStemVocalClarity(song, inst, VocalClarityLevel.Plus9.linearVocalGain, 1f)
        assertEquals(song, off)
        assertTrue("Expected monotonic vocal rise: $off < $plus3 < $plus6 < $plus9",
            off < plus3 && plus3 < plus6 && plus6 < plus9)
        // +6 dB doubles the vocal component (~2000 -> ~3990), so output should be close to 4000 + 3990 = 7990.
        assertTrue(kotlin.math.abs(plus6.toInt() - (4_000 + (2_000 * VocalClarityLevel.Plus6.linearVocalGain).roundToInt())) <= 3)
        // Pure instrumental (vocal == 0) is unchanged even at +9 dB.
        assertEquals(inst, mixStemVocalClarity(inst, inst, VocalClarityLevel.Plus9.linearVocalGain, 1f))
    }

    @Test fun midPresenceBoostsCenterPresenceAndGlidesWithoutStepClick() {
        val rate = 48_000
        val frames = 8_000
        fun centerSine(freqHz: Double): ShortArray = ShortArray(frames * 2).also { out ->
            for (f in 0 until frames) {
                val s = (sin(2.0 * PI * freqHz * f / rate) * 6_000.0).roundToInt().toShort()
                out[f * 2] = s; out[f * 2 + 1] = s
            }
        }
        fun rms(a: ShortArray, from: Int, to: Int): Double {
            var sum = 0.0
            for (f in from until to) {
                val v = a[f * 2] / 32768.0
                sum += v * v
            }
            return sqrt(sum / (to - from))
        }
        val dry = centerSine(2_400.0)
        val wet = dry.copyOf()
        val engine = PcmVocalPresence().apply { reset(rate); level = VocalClarityLevel.Plus6 }
        // Start with active = false, then toggle active = true mid-stream and verify no step jump.
        val firstHalf = dry.copyOfRange(0, frames)
        val secondHalf = dry.copyOfRange(frames, frames * 2)
        engine.process(firstHalf, frames / 2, 2, active = false, rate = rate)
        engine.process(secondHalf, frames / 2, 2, active = true, rate = rate)
        val boundaryJump = abs(secondHalf[0].toInt() - firstHalf[firstHalf.size - 2].toInt())
        val dryBoundaryJump = abs(dry[frames].toInt() - dry[frames - 2].toInt())
        assertTrue("Toggle boundary jump $boundaryJump should stay close to dry $dryBoundaryJump",
            boundaryJump <= dryBoundaryJump + 500)

        val steadyEngine = PcmVocalPresence().apply { level = VocalClarityLevel.Plus6; reset(rate) }
        steadyEngine.process(wet, frames, 2, active = true, rate = rate)
        val dryRms = rms(dry, frames / 2, frames)
        val wetRms = rms(wet, frames / 2, frames)
        assertTrue("Expected 2.4 kHz presence boost ($wetRms > $dryRms)", wetRms > dryRms * 1.35)
    }
}
