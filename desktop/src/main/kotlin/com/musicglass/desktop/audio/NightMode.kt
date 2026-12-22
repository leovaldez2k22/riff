package com.musicglass.desktop.audio

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * PLAN.md Task 15.11 (Riff+ feature 18): desktop port of the phone's gentle dynamics compressor
 * (`app/src/plus/java/com/musicglass/personal/NightMode.kt`). Exact same presets, thresholds,
 * ratios, makeup gains, and attack/release constants so sound settings copy matches the phone.
 */
internal enum class NightModePreset(
    val key: String,
    val label: String,
    val thresholdDb: Float,
    val ratio: Float,
    val makeupDb: Float,
    val attackMs: Float,
    val releaseMs: Float,
) {
    Off("off", "Off", 0f, 1f, 0f, 0f, 0f),
    Light("light", "Light", -18f, 2.2f, 3.0f, 25f, 280f),
    Medium("medium", "Medium", -22f, 3.2f, 5.5f, 20f, 320f),
    Strong("strong", "Strong", -26f, 4.5f, 8.0f, 15f, 380f);

    companion object {
        fun of(key: String?): NightModePreset = entries.firstOrNull { it.key == key } ?: Off
    }
}

/**
 * Float-PCM compressor matching `PcmNightMode` on the phone. Bypassed bit-exact when [preset] is
 * [NightModePreset.Off]. Caps makeup gain by [songPeakDb] and enforces a -0.3 dBFS transient ceiling.
 */
internal class FloatNightMode(initialRate: Int = 48_000) {
    @Volatile var preset: NightModePreset = NightModePreset.Off
    /** Known track peak in dBFS (<= 0f); defaults to 0 dBFS so full-scale tracks never clip. */
    @Volatile var songPeakDb: Float = 0f

    private var envelope = 0f
    private var smoothedGain = 1f
    private var sampleRate = initialRate.coerceAtLeast(8_000)

    fun reset(rate: Int = sampleRate) {
        sampleRate = rate.coerceAtLeast(8_000)
        envelope = 0f
        smoothedGain = 1f
    }

    /** Effective make-up gain in dB, capped so [songPeakDb] + makeup never exceeds -0.3 dBFS. */
    fun effectiveMakeupDb(p: NightModePreset = preset): Float {
        if (p == NightModePreset.Off) return 0f
        val clampedPeak = songPeakDb.coerceIn(-40f, 0f)
        val headroom = (-0.3f - clampedPeak).coerceAtLeast(0f)
        val overThreshold = (clampedPeak - p.thresholdDb).coerceAtLeast(0f)
        val peakReduction = overThreshold * (1f - 1f / p.ratio)
        return p.makeupDb.coerceAtMost(headroom + peakReduction)
    }

    fun process(samples: FloatArray, frames: Int, channels: Int = 2, rate: Int = sampleRate) {
        val p = preset
        if (frames <= 0 || channels <= 0) return
        if (p == NightModePreset.Off) { fadeOut(samples, frames, channels, rate); return }
        if (rate != sampleRate) sampleRate = rate.coerceAtLeast(8_000)
        val attackCoeff = exp(-1.0 / (p.attackMs.coerceAtLeast(1f) * 0.001 * sampleRate)).toFloat()
        val releaseCoeff = exp(-1.0 / (p.releaseMs.coerceAtLeast(1f) * 0.001 * sampleRate)).toFloat()
        val glideCoeff = exp(-1.0 / (0.015 * sampleRate)).toFloat()
        val makeupLin = 10.0.pow(effectiveMakeupDb(p) / 20.0).toFloat()
        val ceiling = 0.966f // -0.3 dBFS
        val slope = 1f - 1f / p.ratio

        for (f in 0 until frames) {
            val base = f * channels
            var peak = 0f
            for (c in 0 until channels) {
                val a = abs(samples[base + c])
                if (a > peak) peak = a
            }
            val coeff = if (peak > envelope) attackCoeff else releaseCoeff
            envelope = coeff * envelope + (1f - coeff) * peak

            val envDb = if (envelope > 1e-6f) (20.0 * ln(envelope.toDouble()) / ln(10.0)).toFloat() else -120f
            val gainReductionDb = if (envDb > p.thresholdDb) (envDb - p.thresholdDb) * slope else 0f
            var targetGain = 10.0.pow(-gainReductionDb / 20.0).toFloat() * makeupLin
            if (peak * targetGain > ceiling && peak > 1e-6f) {
                targetGain = ceiling / peak
            }
            smoothedGain = if (targetGain < smoothedGain) targetGain else glideCoeff * smoothedGain + (1f - glideCoeff) * targetGain

            for (c in 0 until channels) {
                samples[base + c] = (samples[base + c] * smoothedGain).coerceIn(-ceiling, ceiling)
            }
        }
    }

    /** M7: switched off, the gain glides back to 1 over about 30 ms; it used to jump there, which was heard as a click. */
    private fun fadeOut(samples: FloatArray, frames: Int, channels: Int, rate: Int) {
        if (smoothedGain == 1f) return
        val glide = exp(-1.0 / (0.008 * rate.coerceAtLeast(8_000))).toFloat()
        for (f in 0 until frames) {
            smoothedGain = 1f + (smoothedGain - 1f) * glide
            if (abs(smoothedGain - 1f) < 1e-4f) { smoothedGain = 1f; envelope = 0f; return }
            val base = f * channels
            for (c in 0 until channels) samples[base + c] = (samples[base + c] * smoothedGain).coerceIn(-1f, 1f)
        }
    }

    /** 16-bit PCM convenience overload matching phone `PcmNightMode.process` tests. */
    fun process(samples: ShortArray, frames: Int, channels: Int = 2, rate: Int = sampleRate) {
        val p = preset
        if (p == NightModePreset.Off || frames <= 0 || channels <= 0) return
        val floats = FloatArray(frames * channels) { samples[it] / 32768f }
        process(floats, frames, channels, rate)
        for (i in floats.indices) {
            samples[i] = (floats[i] * 32768f).roundToInt().coerceIn(-32767, 32767).toShort()
        }
    }
}
