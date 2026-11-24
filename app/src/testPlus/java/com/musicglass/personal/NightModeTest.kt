package com.musicglass.personal

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class NightModeTest {
    private fun stereoTone(frames: Int, rate: Int, freqHz: Double, amplitude: Double): ShortArray =
        ShortArray(frames * 2).also { out ->
            for (f in 0 until frames) {
                val s = (sin(2.0 * PI * freqHz * f / rate) * amplitude * 32767.0).roundToInt().toShort()
                out[f * 2] = s
                out[f * 2 + 1] = s
            }
        }

    private fun rms(samples: ShortArray, fromFrame: Int, toFrame: Int, channels: Int = 2): Double {
        var sum = 0.0
        var count = 0
        for (f in fromFrame until toFrame) {
            for (c in 0 until channels) {
                val v = samples[f * channels + c] / 32768.0
                sum += v * v
                count++
            }
        }
        return sqrt(sum / count.coerceAtLeast(1))
    }

    @Test fun offIsBitExactBypass() {
        val engine = PcmNightMode().apply { preset = NightModePreset.Off }
        val original = stereoTone(4_096, 48_000, 440.0, 0.8)
        val processed = original.copyOf()
        engine.process(processed, 4_096, 2, 48_000)
        assertArrayEquals(original, processed)
    }

    @Test fun compressesLoudVersusQuietDynamicallyAcrossPresets() {
        val rate = 48_000
        val frames = rate // 1 second
        // Loud (-2 dBFS) vs quiet (-28 dBFS) ratio shrinks as preset goes Light -> Medium -> Strong.
        fun ratioFor(preset: NightModePreset): Double {
            val loud = stereoTone(frames, rate, 440.0, 0.8)
            val quiet = stereoTone(frames, rate, 440.0, 0.04)
            PcmNightMode().apply { this.preset = preset; reset(rate); process(loud, frames, 2, rate) }
            PcmNightMode().apply { this.preset = preset; reset(rate); process(quiet, frames, 2, rate) }
            return rms(loud, frames / 2, frames) / rms(quiet, frames / 2, frames)
        }
        val off = ratioFor(NightModePreset.Off)
        val light = ratioFor(NightModePreset.Light)
        val medium = ratioFor(NightModePreset.Medium)
        val strong = ratioFor(NightModePreset.Strong)
        assertTrue("Expected dynamic ratio to shrink: off=$off light=$light medium=$medium strong=$strong",
            off > light && light > medium && medium > strong)
    }

    @Test fun neverClipsAtFullScale() {
        val rate = 48_000
        val frames = 24_000
        for (preset in listOf(NightModePreset.Light, NightModePreset.Medium, NightModePreset.Strong)) {
            val samples = stereoTone(frames, rate, 1_000.0, 1.0)
            PcmNightMode().apply {
                this.preset = preset
                songPeakDb = 0f
                reset(rate)
                process(samples, frames, 2, rate)
            }
            val maxSample = samples.maxOf { abs(it.toInt()) }
            assertTrue("Preset $preset clipped at $maxSample", maxSample <= 32_000)
        }
    }
}
