package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * T5.1: Riff+ bass pulse, ported from the phone's `ArtworkPulse.kt`. It reads Riff's own post-EQ output, never a
 * microphone. [BassPulseReader] is the exact 45–160 Hz low-pass RMS/peak-EMA path for post-mix PCM; [bassBandRms] is the
 * same idea for desktop's 24-band visualizer frames, whose first six bands are the 40–185 Hz region.
 */
internal class BassPulseReader(private val windowSize: Int = PULSE_WINDOW_SIZE) {
    private var lpState = 0f
    private var rollingPeak = PulseShape.PEAK_FLOOR
    private var smoothed = 0f

    val value: Float get() = smoothed

    /** Processes [samples] at [sampleRate] Hz and returns the smoothed bass pulse in 0..1. */
    fun process(samples: FloatArray, sampleRate: Int): Float {
        val rate = sampleRate.coerceAtLeast(8_000).toFloat()
        val omega = 2f * PI.toFloat() * CUTOFF_HZ
        val alpha = omega / (omega + rate)
        val count = minOf(samples.size, windowSize)
        if (count <= 0) return decay()
        var sumSq = 0.0
        var lp = lpState
        for (i in 0 until count) {
            lp += alpha * (samples[i] - lp)
            sumSq += lp * lp
        }
        lpState = lp
        val rms = sqrt(sumSq / count).toFloat()
        rollingPeak = maxOf(rms, maxOf(rollingPeak * PulseShape.PEAK_DECAY, PulseShape.PEAK_FLOOR))
        val normalized = (rms / rollingPeak).coerceIn(0f, 1f)
        smoothed = if (normalized > smoothed) {
            smoothed + (normalized - smoothed) * PulseShape.ATTACK
        } else {
            smoothed * PulseShape.RELEASE
        }.coerceIn(0f, 1f)
        return smoothed
    }

    /** Decays smoothly toward 0 when paused or silent. */
    fun decay(): Float {
        smoothed = (smoothed * PulseShape.RELEASE).let { if (it < 0.002f) 0f else it }
        return smoothed
    }

    fun reset() {
        lpState = 0f
        rollingPeak = PulseShape.PEAK_FLOOR
        smoothed = 0f
    }

    private companion object {
        const val PULSE_WINDOW_SIZE = 1024
        const val CUTOFF_HZ = 140f
    }
}

/** Shared shape constants, so the PCM reader and the band reader react identically. */
private object PulseShape {
    const val PEAK_DECAY = 0.992f
    const val PEAK_FLOOR = 0.08f
    const val ATTACK = 0.35f
    const val RELEASE = 0.86f
}

/**
 * 45–160 Hz energy from desktop's 24 spectrum bands. Band b starts at 40 × 400^(b/24) Hz, so bands 0–5 cover
 * 40–185 Hz; the edge bands are weighted down so the pulse follows the 45–160 Hz core.
 */
internal fun bassBandRms(levels: FloatArray): Float {
    val weights = BASS_WEIGHTS
    var sum = 0.0
    var total = 0.0
    for (i in weights.indices) {
        val level = (levels.getOrNull(i) ?: 0f).coerceIn(0f, 1f)
        val weight = weights[i]
        sum += level * level * weight
        total += weight
    }
    return if (total <= 0.0) 0f else sqrt(sum / total).toFloat()
}
private val BASS_WEIGHTS = floatArrayOf(0.6f, 1f, 1f, 1f, 1f, 0.6f)

/** Peak EMA over [bassBandRms], matching [BassPulseReader]'s attack/release. */
internal class SpectralPulseSmoother {
    private var rollingPeak = PulseShape.PEAK_FLOOR
    private var smoothed = 0f

    val value: Float get() = smoothed

    fun process(levels: FloatArray): Float {
        val rms = bassBandRms(levels)
        rollingPeak = maxOf(rms, maxOf(rollingPeak * PulseShape.PEAK_DECAY, PulseShape.PEAK_FLOOR))
        val normalized = (rms / rollingPeak).coerceIn(0f, 1f)
        smoothed = if (normalized > smoothed) {
            smoothed + (normalized - smoothed) * PulseShape.ATTACK
        } else {
            smoothed * PulseShape.RELEASE
        }.coerceIn(0f, 1f)
        return smoothed
    }

    fun decay(): Float {
        smoothed = (smoothed * PulseShape.RELEASE).let { if (it < 0.002f) 0f else it }
        return smoothed
    }

    fun reset() {
        rollingPeak = PulseShape.PEAK_FLOOR
        smoothed = 0f
    }
}

/**
 * The audio-worker side reader. It holds the shared [DesktopVisualizerTap] through [acquire]/[release], so the
 * visualizer worker and the pulse can read the same ring without either stopping it for the other.
 */
internal class DesktopArtworkPulse(
    private val tap: DesktopVisualizerTap,
    private val sampleRate: () -> Int = { 48000 },
) : AutoCloseable {
    private val reader = BassPulseReader()
    private val window = FloatArray(1024)
    private var seen = -1L
    private var acquired = false

    val value: Float get() = reader.value

    fun acquire() {
        if (acquired) return
        acquired = true
        tap.acquire()
    }

    fun release() {
        if (!acquired) return
        acquired = false
        tap.release()
    }

    /** One 33 ms step; returns the smoothed 0..1 pulse. Safe to call from the pulse's own thread. */
    fun tick(): Float {
        val count = tap.latest(window)
        if (count == 0L || count == seen) return reader.decay()
        seen = count
        return reader.process(window, sampleRate())
    }

    override fun close() {
        release()
        reader.reset()
    }
}

/**
 * UI-side pulse for the living backdrop. It reads the same 29 Hz visualizer frames the strip already receives and
 * publishes at most one value per ~33 ms into a float state, which the backdrop reads in draw phase. Zero network, zero
 * microphone, and no composition on audio ticks.
 */
@Composable
internal fun rememberDesktopArtworkPulse(active: Boolean, bridge: DesktopAudioBridge?): () -> Float {
    val pulse = remember { mutableFloatStateOf(0f) }
    val demand = remember(bridge) { bridge?.let(::visualizerDemandFor) }
    LaunchedEffect(active, bridge, demand) {
        if (!active || bridge == null || demand == null) {
            pulse.floatValue = 0f
            return@LaunchedEffect
        }
        // T5.1: ref-counted, so the living backdrop can ask for post-EQ frames while the strip is off and neither
        // one silences the other when it closes.
        demand.acquire()
        try {
            val smoother = SpectralPulseSmoother()
            val levels = FloatArray(24)
            var last = 0L
            bridge.visualizer.collect { frame ->
                val now = System.nanoTime()
                val dt = if (last == 0L) Long.MAX_VALUE else (now - last) / 1_000_000L
                if (dt < 33L) return@collect
                last = now
                if (frame == null) {
                    pulse.floatValue = smoother.decay()
                } else {
                    for (i in levels.indices) levels[i] = frame.levels.getOrNull(i) ?: 0f
                    pulse.floatValue = smoother.process(levels)
                }
            }
        } finally {
            demand.release()
            pulse.floatValue = 0f
        }
    }
    return { pulse.floatValue }
}
