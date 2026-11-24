package com.musicglass.desktop.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * PLAN.md Task 15.12 (Riff+ feature 9): desktop port of the phone's Vocal clarity
 * (`app/src/plus/java/com/musicglass/personal/VocalClarity.kt`).
 * - Prepared songs (kept Sing instrumental): raises `(song - instrumental)` by +3, +6, or +9 dB.
 * - Other songs: applies a 2.4 kHz (Q=0.9) mid-channel presence peaking boost with a 30 ms click-free glide.
 */
internal enum class VocalClarityLevel(
    val key: String,
    val label: String,
    val boostDb: Float,
    val presenceDb: Float,
) {
    Off("off", "Off", 0f, 0f),
    Plus3("3", "+3 dB", 3f, 2.5f),
    Plus6("6", "+6 dB", 6f, 4.5f),
    Plus9("9", "+9 dB", 9f, 6.5f);

    val linearVocalGain: Float get() = if (boostDb <= 0f) 1f else 10.0.pow(boostDb / 20.0).toFloat()

    companion object {
        fun of(key: String?): VocalClarityLevel = entries.firstOrNull { it.key == key } ?: Off
    }
}

/**
 * Frame-level float stem mix: given original sample [song] and kept Sing [instrumental] sample in `[-1, 1]`,
 * boosts `(song - instrumental)` by [vocalGain] smoothly via [mix] in `0..1`, soft-limiting above 0.90 FS.
 */
internal fun mixStemVocalClarityFloat(song: Float, instrumental: Float, vocalGain: Float, mix: Float): Float {
    if (mix <= 0f || vocalGain <= 1f) return song
    val vocals = song - instrumental
    val boosted = instrumental + vocals * (1f + (vocalGain - 1f) * mix)
    val limit = 0.90f
    return when {
        boosted > limit -> limit + (0.999f - limit) * tanh(((boosted - limit) / 0.183f).toDouble()).toFloat()
        boosted < -limit -> -limit + (0.999f - limit) * tanh(((boosted + limit) / 0.183f).toDouble()).toFloat()
        else -> boosted
    }.coerceIn(-1f, 1f)
}

/** 16-bit PCM overload matching phone `mixStemVocalClarity`. */
internal fun mixStemVocalClarity(song: Short, instrumental: Short, vocalGain: Float, mix: Float): Short {
    if (mix <= 0f || vocalGain <= 1f) return song
    val out = mixStemVocalClarityFloat(song / 32768f, instrumental / 32768f, vocalGain, mix)
    return (out * 32768f).roundToInt().coerceIn(-32768, 32767).toShort()
}

/** Applies stem-based vocal clarity in place over interleaved float frames when a Sing instrumental is present. */
internal fun applySingVocalClarity(
    songBuffer: FloatArray,
    instrumentalBuffer: FloatArray,
    frames: Int,
    channels: Int,
    level: VocalClarityLevel,
    mix: Float = 1f,
) {
    if (level == VocalClarityLevel.Off || mix <= 0f || frames <= 0 || channels <= 0) return
    val gain = level.linearVocalGain
    val count = minOf(frames * channels, songBuffer.size, instrumentalBuffer.size)
    for (i in 0 until count) {
        songBuffer[i] = mixStemVocalClarityFloat(songBuffer[i], instrumentalBuffer[i], gain, mix)
    }
}

/**
 * Mid-channel presence peaking filter (~2.4 kHz, Q=0.9) for songs without a Sing instrumental.
 * Wet/dry [mix] glides over 30 ms so toggling produces zero clicks.
 */
internal class FloatVocalPresence(initialRate: Int = 48_000) {
    @Volatile var level: VocalClarityLevel = VocalClarityLevel.Off
    private var sampleRate = initialRate.coerceAtLeast(8_000)
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0
    private var builtDb = 0f
    private var mix = 0f

    fun reset(rate: Int = sampleRate) {
        sampleRate = rate.coerceAtLeast(8_000)
        x1 = 0.0; x2 = 0.0; y1 = 0.0; y2 = 0.0
        mix = if (level != VocalClarityLevel.Off) 1f else 0f
        rebuild(level.presenceDb)
    }

    private fun rebuild(gainDb: Float) {
        builtDb = gainDb
        if (gainDb <= 0.01f) { b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0; return }
        val fc = 2_400.0.coerceAtMost(sampleRate * 0.42)
        val q = 0.9
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * fc / sampleRate
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha / a
        b0 = (1.0 + alpha * a) / a0
        b1 = (-2.0 * cosW0) / a0
        b2 = (1.0 - alpha * a) / a0
        a1 = (-2.0 * cosW0) / a0
        a2 = (1.0 - alpha / a) / a0
    }

    fun process(samples: FloatArray, frames: Int, channels: Int = 2, active: Boolean = true, rate: Int = sampleRate) {
        if (frames <= 0 || channels <= 0) return
        if (rate != sampleRate) { sampleRate = rate.coerceAtLeast(8_000); rebuild(level.presenceDb) }
        val want = if (active && level != VocalClarityLevel.Off) 1f else 0f
        if (want == 0f && mix <= 0f) return
        val db = level.presenceDb
        if (db > 0f && db != builtDb) rebuild(db)
        val step = 1f / (0.03f * sampleRate)

        for (f in 0 until frames) {
            mix = if (mix < want) minOf(want, mix + step) else maxOf(want, mix - step)
            val base = f * channels
            if (channels >= 2) {
                val l = samples[base].toDouble()
                val r = samples[base + 1].toDouble()
                val mid = 0.5 * (l + r)
                val side = 0.5 * (l - r)
                val filtered = b0 * mid + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1; x1 = mid; y2 = y1; y1 = filtered
                val outMid = mid + (filtered - mid) * mix
                samples[base] = (outMid + side).toFloat().coerceIn(-1f, 1f)
                samples[base + 1] = (outMid - side).toFloat().coerceIn(-1f, 1f)
            } else {
                val m = samples[base].toDouble()
                val filtered = b0 * m + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1; x1 = m; y2 = y1; y1 = filtered
                samples[base] = (m + (filtered - m) * mix).toFloat().coerceIn(-1f, 1f)
            }
        }
    }
}
