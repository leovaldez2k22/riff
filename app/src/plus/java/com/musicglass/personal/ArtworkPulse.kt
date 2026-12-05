package com.musicglass.personal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Riff+ audio-reactive bass pulse (45–160 Hz post-EQ PCM energy from [VisualizerTap], never the microphone).
 * Runs a zero-allocation 1st-order low-pass filter (fc = 140 Hz) over a mono sample window, computes RMS energy,
 * normalizes against a slow rolling peak, and smooths with fast attack / gentle release into 0..1.
 */
internal class BassPulseReader(private val windowSize: Int = PULSE_WINDOW_SIZE) {
    private var lpState = 0f
    private var rollingPeak = PEAK_FLOOR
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
        rollingPeak = maxOf(rms, rollingPeak * PEAK_DECAY, PEAK_FLOOR)
        val normalized = (rms / rollingPeak).coerceIn(0f, 1f)
        smoothed = if (normalized > smoothed) {
            smoothed + (normalized - smoothed) * ATTACK
        } else {
            smoothed * RELEASE
        }.coerceIn(0f, 1f)
        return smoothed
    }

    /** Decays smoothly toward 0 when paused or silent. */
    fun decay(): Float {
        smoothed = (smoothed * RELEASE).let { if (it < 0.002f) 0f else it }
        return smoothed
    }

    fun reset() {
        lpState = 0f
        rollingPeak = PEAK_FLOOR
        smoothed = 0f
    }

    private companion object {
        const val PULSE_WINDOW_SIZE = 1024
        const val CUTOFF_HZ = 140f
        const val PEAK_DECAY = 0.992f
        const val PEAK_FLOOR = 0.08f
        const val ATTACK = 0.35f
        const val RELEASE = 0.86f
    }
}

private const val PULSE_FRAME_MS = 33L

/**
 * Riff+ composable seam: samples post-EQ bass energy from [VisualizerTap] at most 30 fps while [active] && ![remote]
 * and the lifecycle is RESUMED. Returns a draw-phase getter so recomposition never fires on audio ticks.
 */
@Composable
internal fun rememberPlusArtworkPulse(active: Boolean, remote: Boolean): () -> Float {
    val pulse = remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, active, remote) {
        if (!active || remote) {
            pulse.floatValue = 0f
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            VisualizerTap.acquire()
            val reader = BassPulseReader()
            val window = FloatArray(1024)
            var seen = -1L
            var last = 0L
            try {
                while (true) {
                    val now = withFrameMillis { it }
                    if (now - last < PULSE_FRAME_MS) continue
                    last = now
                    val fresh = VisualizerTap.written != seen
                    seen = VisualizerTap.written
                    if (!fresh && pulse.floatValue <= 0f) {
                        delay(120L)
                        continue
                    }
                    val next = withContext(Dispatchers.Default) {
                        if (fresh && VisualizerTap.latest(window)) reader.process(window, VisualizerTap.sampleRate)
                        else reader.decay()
                    }
                    pulse.floatValue = next
                }
            } finally {
                VisualizerTap.release()
                pulse.floatValue = 0f
            }
        }
    }
    return { pulse.floatValue }
}
