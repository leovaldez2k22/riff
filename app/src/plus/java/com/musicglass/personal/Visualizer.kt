package com.musicglass.personal

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Feature 10 (Riff+, owner Q10): bars drawn from Riff's own decoded audio, never the microphone. The main player's
 * equalizer stage hands a mono copy of what it has just written to [VisualizerTap] while a visualizer is on screen;
 * it only reads, so the sound is the same with it on or off. During a blend the bars follow the main player (the
 * song coming in), so the two songs are never counted twice.
 */

/** The last [VisualizerTap.SIZE] mono samples, written by the audio thread, read by the bars' worker. */
internal object VisualizerTap {
    const val SIZE = 2048
    /** Null while no reader holds the tap: then the audio thread does nothing more than read this field. */
    @Volatile private var ring: FloatArray? = null
    @Volatile private var readers = 0
    @Volatile var sampleRate = 48_000; private set
    /** How many samples were ever written; a reader that sees the same count twice knows nothing new came. */
    @Volatile var written = 0L; private set

    val active get() = ring != null
    /** Acquires the tap (ref-counted so VisualizerStrip and ArtworkPulse never cancel each other). */
    @Synchronized fun acquire() {
        if (readers++ == 0) {
            ring = FloatArray(SIZE)
            written = 0
        }
    }
    /** Releases one tap reader; clears the ring only once the last reader lets go. */
    @Synchronized fun release() {
        if (readers <= 0) return
        if (--readers == 0) {
            ring = null
            written = 0
        }
    }
    fun start() = acquire()
    fun stop() = release()

    /** Called by the audio thread with what it has just output; [pcm] is read from its position to its limit, not moved. */
    fun feed(pcm: ByteBuffer, channels: Int, rate: Int) {
        val buffer = ring ?: return
        if (channels <= 0) return
        sampleRate = rate
        // 5.9.1: absolute reads of 16-bit little-endian samples; nothing is allocated on the audio thread and the
        // caller's position never moves.
        var i = pcm.position()
        val frames = (pcm.limit() - i) / (2 * channels)
        var at = (written % SIZE).toInt()
        for (f in 0 until frames) {
            var sum = 0
            for (c in 0 until channels) { sum += ((pcm.get(i).toInt() and 0xFF) or (pcm.get(i + 1).toInt() shl 8)).toShort().toInt(); i += 2 }
            buffer[at] = sum / (channels * 32768f)
            at = if (at + 1 == SIZE) 0 else at + 1
        }
        written += frames
    }

    /** Copies the newest [out].size samples into [out], oldest first. False when nothing has been written. */
    fun latest(out: FloatArray): Boolean {
        val buffer = ring ?: return false
        val end = written; if (end == 0L) return false
        val n = out.size.coerceAtMost(SIZE)
        var at = ((end - n) % SIZE + SIZE).toInt() % SIZE
        for (i in 0 until n) { out[i] = buffer[at]; at = if (at + 1 == SIZE) 0 else at + 1 }
        return true
    }
}

/**
 * Bar heights from a window of samples: a Hann window, a radix-2 FFT and [bands] bars spaced on a log scale from
 * 40 Hz to 16 kHz, each mapped from −60..0 dB to 0..1. Every array is made once.
 */
internal class SpectrumBars(val size: Int = 1024, val bands: Int = 24) {
    init { require(size >= 64 && size and (size - 1) == 0) }
    private val re = DoubleArray(size); private val im = DoubleArray(size)
    private val hann = DoubleArray(size) { 0.5 - 0.5 * cos(2 * PI * it / (size - 1)) }
    private val cosT = DoubleArray(size / 2) { cos(2 * PI * it / size) }; private val sinT = DoubleArray(size / 2) { -sin(2 * PI * it / size) }
    val levels = FloatArray(bands)
    private var cachedRate = -1
    private val bandFrom = IntArray(bands)
    private val bandTo = IntArray(bands)

    private fun ensureBins(sampleRate: Int) {
        if (sampleRate == cachedRate) return
        cachedRate = sampleRate
        val binHz = sampleRate.toDouble() / size
        for (b in 0 until bands) {
            val lo = 40.0 * Math.pow(400.0, b.toDouble() / bands)
            val hi = 40.0 * Math.pow(400.0, (b + 1.0) / bands)
            val from = (lo / binHz).toInt().coerceIn(1, size / 2 - 1)
            bandFrom[b] = from
            bandTo[b] = (hi / binHz).toInt().coerceIn(from, size / 2 - 1)
        }
    }

    fun compute(window: FloatArray, sampleRate: Int): FloatArray {
        ensureBins(sampleRate)
        for (i in 0 until size) { re[i] = window[i] * hann[i]; im[i] = 0.0 }
        fft()
        for (b in 0 until bands) {
            val from = bandFrom[b]; val to = bandTo[b]
            var peak = 0.0
            for (k in from..to) { val m = sqrt(re[k] * re[k] + im[k] * im[k]); if (m > peak) peak = m }
            // A full-scale sine through the Hann window peaks at size/4.
            val db = 20 * log10((peak / (size / 4.0)).coerceAtLeast(1e-9))
            levels[b] = ((db + 60) / 60).toFloat().coerceIn(0f, 1f)
        }
        return levels
    }

    private fun fft() {
        var j = 0
        for (i in 1 until size) {
            var bit = size shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= size) {
            val step = size / len
            for (start in 0 until size step len) for (k in 0 until len / 2) {
                val wr = cosT[k * step]; val wi = sinT[k * step]
                val a = start + k; val b = a + len / 2
                val xr = re[b] * wr - im[b] * wi; val xi = re[b] * wi + im[b] * wr
                re[b] = re[a] - xr; im[b] = im[a] - xi; re[a] += xr; im[a] += xi
            }
            len = len shl 1
        }
    }
}

/** Off until the listener turns it on (owner, Q10). */
internal object VisualizerSettings {
    /** Bumped on each change, so the strip and the menu follow it. */
    var revision by androidx.compose.runtime.mutableIntStateOf(0); private set
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("visualizer", Context.MODE_PRIVATE)
    fun shown(context: Context) = prefs(context).getBoolean("shown", false)
    fun setShown(context: Context, on: Boolean) { prefs(context).edit().putBoolean("shown", on).apply(); revision++ }
}

/** At most this many pictures a second; bars fall back this fast when nothing new comes (paused or buffering). */
private const val VISUALIZER_FRAME_MS = 33L
private const val VISUALIZER_FALL = .85f

/** The strip of bars above the seek bar, while it is on and Now Playing is on screen. */
@Composable internal fun VisualizerStrip(playback: PlaybackGateway, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val shown = remember(VisualizerSettings.revision) { VisualizerSettings.shown(context) }
    if (!shown) return
    val state = playback.state
    val motion = LocalMotionPolicy.current
    val strip = modifier.fillMaxWidth().height(RiffVisualizer.height).testTag("visualizer")
    if (state.remote) { Box(strip, contentAlignment = Alignment.Center) { Text(string(R.string.visualizer_cast), color = Muted, fontSize = RiffType.detail) }; return }
    if (motion.reduced) {
        // Reduced motion: a still picture, the same each time, so nothing moves.
        val still = remember { FloatArray(24) { i -> (.25f + .5f * sin(i / 23f * PI.toFloat()) * (.6f + .4f * cos(i * 1.7f))).coerceIn(.1f, .9f) } }
        Bars(still, strip.semantics { contentDescription = string(R.string.visualizer_still) }, .35f)
        return
    }
    // 5.9.1: the bars read [levels] while drawing; a new picture bumps [frame], which only the draw block reads, so
    // nothing is composed again 30 times a second. [levels] is written and read on the main thread only.
    val levels = remember { FloatArray(24) }
    val frame = remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        // Only while Now Playing is in front: off with the screen, in the background or when it is closed.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            VisualizerTap.start()
            val bars = SpectrumBars(); val window = FloatArray(bars.size); val shownLevels = FloatArray(bars.bands)
            var seen = -1L; var last = 0L
            try {
                while (true) {
                    // On vsync, at most one picture every VISUALIZER_FRAME_MS.
                    val now = withFrameMillis { it }
                    if (now - last < VISUALIZER_FRAME_MS) continue
                    last = now
                    val fresh = VisualizerTap.written != seen
                    seen = VisualizerTap.written
                    // Paused or buffering, once the bars have fallen to rest there is nothing to draw again.
                    if (!fresh && shownLevels.all { it < .001f }) { delay(120L); continue }
                    withContext(Dispatchers.Default) {
                        if (fresh && VisualizerTap.latest(window)) {
                            val target = bars.compute(window, VisualizerTap.sampleRate)
                            for (i in shownLevels.indices) shownLevels[i] = maxOf(target[i], shownLevels[i] * VISUALIZER_FALL)
                        } else for (i in shownLevels.indices) shownLevels[i] *= VISUALIZER_FALL
                    }
                    shownLevels.copyInto(levels); frame.intValue++
                }
            } finally { VisualizerTap.stop() }
        }
    }
    Bars(levels, strip.semantics { contentDescription = string(R.string.visualizer_label) }, 1f) { frame.intValue }
}

@Composable private fun Bars(levels: FloatArray, modifier: Modifier, alpha: Float, frame: () -> Int = { 0 }) {
    Canvas(modifier) {
        frame()
        val gap = RiffVisualizer.gap.toPx(); val width = (size.width - gap * (levels.size - 1)) / levels.size
        levels.forEachIndexed { i, level ->
            val h = (size.height * level).coerceAtLeast(RiffVisualizer.leastBar.toPx())
            drawRoundRect(Pink.copy(alpha = alpha * (.45f + .55f * level)), Offset(i * (width + gap), size.height - h), Size(width, h), CornerRadius(width / 2))
        }
    }
}
