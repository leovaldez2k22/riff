package com.musicglass.desktop

import kotlin.math.*

/** The output stage: smoothed gain and volume, then the peak limiter. The equalizer is [CanonicalFloatEqualizer]. */
internal class FloatDesktopDsp(private val rate: Int = 48000, private val channels: Int = 2) {
    var gain = 1f
    var volume = .8f
    private var limit = 1.0
    private var gainState = 1f
    private var volumeState = .8f
    fun reset() { limit = 1.0;gainState=gain;volumeState=volume }
    fun process(samples: FloatArray, frames: Int) {
        require(gain.isFinite() && gain in 0f..3f && volume.isFinite() && volume in 0f..1f)
        for (f in 0 until frames) {
            gainState+=(gain-gainState).coerceIn(-2f/(rate*.03f),2f/(rate*.03f))
            volumeState+=(volume-volumeState).coerceIn(-1f/(rate*.005f),1f/(rate*.005f))
            var peak = 0.0
            for (ch in 0 until channels) {
                val idx = f * channels + ch
                var value = samples[idx].toDouble()
                if(!value.isFinite())throw StreamCorruptedException(java.io.IOException("Non-finite decoder PCM"))
                value *= gainState * volumeState
                samples[idx] = value.toFloat(); peak = max(peak, abs(value))
            }
            limit = min(1.0, limit + 1.0 / (rate * .1))
            if (peak * limit > .9765625) limit = .9765625 / peak
            for (ch in 0 until channels) samples[f * channels + ch] = (samples[f * channels + ch] * limit).toFloat().coerceIn(-.9765625f, .9765625f)
        }
    }
}