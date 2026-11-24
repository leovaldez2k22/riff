package com.musicglass.personal

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

class SpatialAudioTest {
    private fun stereoTone(frames: Int, rate: Int, leftFreq: Double, rightFreq: Double, amp: Double): ShortArray =
        ShortArray(frames * 2).also { out ->
            for (f in 0 until frames) {
                out[f * 2] = (sin(2.0 * PI * leftFreq * f / rate) * amp * 32767.0).roundToInt().toShort()
                out[f * 2 + 1] = (sin(2.0 * PI * rightFreq * f / rate) * amp * 32767.0).roundToInt().toShort()
            }
        }

    @Test fun bypassedBitExactWhenInactiveOrNotStereo() {
        val engine = PcmSpatialBinaural().apply { reset(48_000) }
        val orig = stereoTone(2_048, 48_000, 440.0, 660.0, 0.5)
        val out = orig.copyOf()
        engine.process(out, 2_048, 2, active = false)
        assertArrayEquals(orig, out)

        val mono = ShortArray(1_024) { (it * 17).toShort() }
        val monoOut = mono.copyOf()
        engine.process(monoOut, 1_024, 1, active = true)
        assertArrayEquals(mono, monoOut)
    }

    @Test fun keepsVoiceCenteredAndWidensInstrumentalWithoutClipping() {
        val rate = 48_000
        val frames = 4_096
        val vocal = stereoTone(frames, rate, 500.0, 500.0, 0.25) // dead-center voice
        val inst = ShortArray(frames * 2).also { out ->
            for (f in 0 until frames) {
                // Hard-panned instrumental impulse/tone on left channel only
                out[f * 2] = (sin(2.0 * PI * 300.0 * f / rate) * 0.35 * 32767.0).roundToInt().toShort()
                out[f * 2 + 1] = 0
            }
        }
        val song = ShortArray(frames * 2) { (vocal[it] + inst[it]).coerceIn(-32768, 32767).toShort() }

        // Pure centered vocal (instrumental = 0) stays perfectly symmetric L == R.
        val voiceOnly = vocal.copyOf()
        val zeroInst = ShortArray(frames * 2)
        PcmSpatialBinaural().apply { reset(rate); process(voiceOnly, frames, 2, active = true, instrumental = zeroInst, rate = rate) }
        for (f in 0 until frames) {
            assertEquals("Centered voice must stay symmetric", voiceOnly[f * 2], voiceOnly[f * 2 + 1])
        }

        // Combined song + panned instrumental introduces contralateral binaural cue and never clips.
        val processed = song.copyOf()
        PcmSpatialBinaural().apply { reset(rate); process(processed, frames, 2, active = true, instrumental = inst, rate = rate) }
        val maxAbs = processed.maxOf { abs(it.toInt()) }
        assertTrue("Spatial output must not clip: $maxAbs", maxAbs <= 32767)
        // Contralateral right channel differs from raw vocal because head-shadowed delayed instrumental crosses over.
        val diff = (100 until frames).sumOf { f -> abs(processed[f * 2 + 1].toInt() - vocal[f * 2 + 1].toInt()) }
        assertTrue("Expected contralateral binaural crossfeed cue on headphones", diff > 10_000)
    }
}
