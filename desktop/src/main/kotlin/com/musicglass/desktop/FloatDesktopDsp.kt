package com.musicglass.desktop

import com.musicglass.desktop.audio.DesktopDspControls
import com.musicglass.desktop.audio.DesktopSoundEffects
import com.musicglass.desktop.audio.FloatNightMode
import com.musicglass.desktop.audio.FloatSpatialBinaural
import com.musicglass.desktop.audio.FloatVocalPresence
import com.musicglass.desktop.audio.NightModePreset
import com.musicglass.desktop.audio.VocalClarityLevel
import kotlin.math.*

/**
 * The output stage: optional Riff+ effects (Vocal clarity presence, headphones-only 3D binaural, Night mode compressor),
 * smoothed gain and volume, then the peak limiter. The equalizer is [CanonicalFloatEqualizer].
 *
 * AUDIO-13: the Riff+ controls come from the worker's own `SetCanonicalDSP` frame ([applyControls]) instead of the
 * host process's preferences, so Night mode, Vocal clarity and Spatial audio run on this Float32 thread in production.
 */
internal class FloatDesktopDsp(private val rate: Int = 48000, private val channels: Int = 2) {
    var gain = 1f
    var volume = .8f
    private var limit = 1.0
    private var gainState = 1f
    private var volumeState = .8f
    private val nightMode = FloatNightMode(rate)
    private val vocalPresence = FloatVocalPresence(rate)
    private val spatial = FloatSpatialBinaural(rate)

    private var spatialMix = 0f
    private var dryCopy = FloatArray(0)
    private fun spatialDry(samples: FloatArray, count: Int): FloatArray {
        if (dryCopy.size < count) dryCopy = FloatArray(count)
        System.arraycopy(samples, 0, dryCopy, 0, count)
        return dryCopy
    }

    /** The controls the render thread obeys. Replaced whole by [applyControls]; never mutated in place. */
    @Volatile var appliedControls = DesktopDspControls()
        private set
    private var controlsGeneration = 0L

    /**
     * Applies [value] only when [generation] is newer than the last applied one, so a late frame from an older
     * settings change can never undo a newer one. The mixer calls this on its own thread; the guard keeps the
     * ordering guarantee explicit for any other caller.
     */
    @Synchronized fun applyControls(value: DesktopDspControls, generation: Long) {
        if (generation <= controlsGeneration) return
        controlsGeneration = generation
        appliedControls = value
        DesktopSoundEffects.apply(value)
    }

    fun reset() {
        limit = 1.0; gainState = gain; volumeState = volume
        nightMode.reset(rate)
        vocalPresence.reset(rate)
        spatial.reset(rate)
        spatialMix = if (appliedControls.spatialAudioEnabled && appliedControls.headphonesActive && channels == 2) 1f else 0f
    }

    fun process(samples: FloatArray, frames: Int) {
        require(gain.isFinite() && gain in 0f..3f && volume.isFinite() && volume in 0f..1f)
        val controls = appliedControls
        val vcLevel = controls.vocalClarity
        vocalPresence.level = vcLevel
        // M7: each effect is always asked, so that it fades in and out itself; skipping it when off made a click.
        vocalPresence.process(samples, frames, channels, active = vcLevel != VocalClarityLevel.Off && !controls.singStemsActive, rate = rate)
        val wide = controls.spatialAudioEnabled && controls.headphonesActive && channels == 2
        if (wide || spatialMix > 0f) {
            val dry = if (wide && spatialMix >= 1f) null else spatialDry(samples, frames * channels)
            spatial.process(samples, frames, channels, active = true, rate = rate)
            if (dry != null) {
                val step = 1f / (rate * .03f)
                for (f in 0 until frames) {
                    spatialMix = if (wide) minOf(1f, spatialMix + step) else maxOf(0f, spatialMix - step)
                    for (ch in 0 until channels) { val i = f * channels + ch; samples[i] = dry[i] + (samples[i] - dry[i]) * spatialMix }
                }
                if (spatialMix <= 0f) spatial.reset(rate)
            }
        }
        val nmPreset = controls.nightMode
        nightMode.preset = nmPreset
        nightMode.process(samples, frames, channels, rate = rate)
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
