package com.musicglass.desktop.automix

import com.musicglass.desktop.SingChain
import com.musicglass.desktop.SpectrogramMask
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.roundToInt

/*
 * Automix plan 4.4 & 2.6: transition-window vocal stem separation using desktop's bundled Spleeter (SingChain),
 * plus sample-level alignment and float32 real-time vocal subtraction inside [DesktopTransitionRenderer].
 * Ported from Android 0.40.0 settled BlendStems.kt (owner accepted 23 November 2026; STEM_INCOMING = false).
 */

internal const val STEM_PAD_MS = 1_000L
internal const val STEM_MAX_BLEND_MS = 24_000L
internal const val STEM_OUT_GONE = .4
internal const val STEM_IN_FROM = .5
internal const val STEM_IN_FULL = .9
/** Owner's blind listen (22 Nov): incoming song keeps its vocals; outgoing vocals fade out early. */
internal const val STEM_INCOMING = false
internal const val STEM_SETTLE_MS = 200L
internal const val STEM_ALIGN_REACH_MS = 5
internal const val STEM_MATCH_DB = -20.0
internal const val STEM_QUIET = 1e4
private const val STEM_ALIGN_FRAMES = 2_048

/** One song's window around a blend: decoded samples and their vocals (original less Spleeter's instrumental). */
internal class StemWindow(
    val mediaId: String,
    val rate: Int,
    val channels: Int,
    startMs: Long,
    val original: ShortArray,
    val vocals: ShortArray,
) {
    val startFrame = startMs * rate / 1_000
    val frames get() = original.size / channels
    val startUs get() = startFrame * 1_000_000 / rate
    val endUs get() = (startFrame + frames) * 1_000_000 / rate
}

/** How much of a song's vocals stays at [us] of its own time, in a blend over [lengthUs] from [startUs]. */
internal fun stemVocalGain(outgoing: Boolean, us: Double, startUs: Long, lengthUs: Long): Float {
    val share = (us - startUs) / lengthUs.coerceAtLeast(1)
    fun rise(x: Double) = (.5 - .5 * cos(PI * x.coerceIn(0.0, 1.0))).toFloat()
    return if (outgoing) 1f - rise(share / STEM_OUT_GONE) else rise((share - STEM_IN_FROM) / (STEM_IN_FULL - STEM_IN_FROM))
}

/**
 * The shift within ±[reach] frames at which [window]'s decoded samples best match [count] played samples (interleaved)
 * starting at [from], and the residual level in dB. Null when too quiet or outside the settled span.
 */
internal fun stemShift(window: StemWindow, played: ShortArray, count: Int, from: Long, reach: Int): Pair<Int, Double>? {
    val ch = window.channels
    val n = minOf(count / ch, STEM_ALIGN_FRAMES)
    if (n <= 0) return null
    if (from - reach < STEM_SETTLE_MS * window.rate / 1_000 || from + reach + n > window.frames) return null
    var energy = .0
    val mono = DoubleArray(n) { f -> var v = .0; for (c in 0 until ch) v += played[f * ch + c]; (v / ch).also { energy += it * it } }
    if (energy / n < STEM_QUIET) return null
    var best = 0; var bestE = Double.MAX_VALUE
    for (s in -reach..reach) {
        val base = from + s
        if (base < 0 || base + n > window.frames) continue
        var e = .0
        for (f in 0 until n) {
            val at = ((base + f) * ch).toInt()
            var v = .0
            for (c in 0 until ch) v += window.original[at + c]
            val d = mono[f] - v / ch
            e += d * d
            if (e >= bestE) break
        }
        if (e < bestE) { bestE = e; best = s }
    }
    if (bestE == Double.MAX_VALUE) return null
    return best to 10 * log10(maxOf(bestE, 1e-9) / energy)
}

/** A window armed for an active blend: its song's lane span, alignment state, and diagnostics. */
internal class StemArm(val window: StemWindow, val outgoing: Boolean, val startUs: Long, val lengthUs: Long) {
    @Volatile var shiftFrames: Int? = null
    @Volatile var residualDb: Double? = null
    @Volatile var failed: String? = null
    @Volatile var appliedFrames = 0L

    private var gain = 1f
    private var heardE = .0
    private var residualE = .0
    private var heardFrames = 0
    private var scratch = ShortArray(0)

    fun reset() {
        shiftFrames = null; residualDb = null; failed = null; appliedFrames = 0L
        gain = 1f; heardE = .0; residualE = .0; heardFrames = 0
    }

    /**
     * Applies vocal attenuation in-place to interleaved stereo float32 [samples] ([frames] frames at [sourceFrame]).
     * Lines up once on the first non-quiet block inside the settled span; glides back over 30 ms if alignment drifts.
     */
    fun processFloat(samples: FloatArray, frames: Int, sourceFrame: Long) {
        if (frames <= 0 || window.channels != 2) return
        val ch = 2
        val rate = window.rate
        val from = sourceFrame - window.startFrame
        val n = frames * ch
        if (shiftFrames == null && failed == null) {
            if (scratch.size < n) scratch = ShortArray(n)
            for (i in 0 until n) scratch[i] = (samples[i] * 32768f).roundToInt().coerceIn(-32768, 32767).toShort()
            stemShift(window, scratch, n, from, STEM_ALIGN_REACH_MS * rate / 1_000)?.let { (s, db) ->
                residualDb = db
                if (db <= STEM_MATCH_DB) shiftFrames = s else failed = "mismatch"
            }
        }
        val usable = shiftFrames != null && failed == null
        if (!usable && gain >= 1f) return
        val step = 1f / (.03f * rate)
        val s = shiftFrames ?: 0
        for (f in 0 until frames) {
            val at = from + f + s
            val inside = at >= 0 && at < window.frames
            val target = if (usable) stemVocalGain(outgoing, (sourceFrame + f) * 1e6 / rate, startUs, lengthUs) else 1f
            gain = if (gain < target) minOf(target, gain + step) else maxOf(target, gain - step)
            val base = (at * ch).toInt()
            for (c in 0 until ch) {
                val p = samples[f * ch + c]
                if (usable && inside) {
                    val pShort = p * 32768.0
                    val d = pShort - window.original[base + c]
                    residualE += d * d; heardE += pShort * pShort
                }
                if (gain < 1f && inside) {
                    val voc = window.vocals[base + c] / 32768f
                    samples[f * ch + c] = (p - (1f - gain) * voc).coerceIn(-1f, 1f)
                }
            }
            if (gain < 1f && inside) appliedFrames++
            if (usable && inside && ++heardFrames >= rate / 5) judge(ch)
        }
    }

    private fun judge(channels: Int) {
        if (heardE / (heardFrames * channels) >= STEM_QUIET) {
            val db = 10 * log10(maxOf(residualE, 1e-9) / heardE)
            if (db > (residualDb ?: Double.NEGATIVE_INFINITY)) residualDb = db
            if (db > STEM_MATCH_DB) failed = "drift"
        }
        heardE = .0; residualE = .0; heardFrames = 0
    }
}

/** A growable array of 16-bit samples. */
internal class ShortList {
    private var data = ShortArray(1 shl 16)
    var size = 0; private set
    operator fun get(i: Int) = data[i]
    private fun room(n: Int) { if (size + n > data.size) data = data.copyOf(maxOf(data.size * 2, size + n)) }
    fun add(samples: ShortArray, count: Int) { room(count); System.arraycopy(samples, 0, data, size, count); size += count }
    fun addFloats(samples: FloatArray, count: Int) {
        room(count)
        for (i in 0 until count) data[size + i] = (samples[i] * 32768f).roundToInt().coerceIn(-32768, 32767).toShort()
        size += count
    }
    fun toArray(n: Int = size): ShortArray = data.copyOf(n)
}

/** Separates interleaved 16-bit PCM into a [StemWindow] via desktop's Spleeter [SpectrogramMask]. */
internal fun separateStemWindow(
    mediaId: String,
    rate: Int,
    channels: Int,
    startMs: Long,
    original: ShortArray,
    model: SpectrogramMask,
): StemWindow? {
    if (original.isEmpty() || channels !in 1..2) return null
    val instrumental = ShortList()
    val chain = SingChain(model, rate, channels) { pcm, n -> instrumental.addFloats(pcm, n) }
    val chunk = 8_192 * channels
    var off = 0
    while (off < original.size) {
        val take = minOf(chunk, original.size - off)
        val slice = if (off == 0 && take == original.size) original else original.copyOfRange(off, off + take)
        chain.feed(slice, take)
        off += take
    }
    chain.finish()
    val n = minOf(original.size, instrumental.size) / channels * channels
    if (n == 0) return null
    val samples = if (n == original.size) original else original.copyOf(n)
    val vocals = ShortArray(n) { i -> (samples[i] - instrumental[i]).coerceIn(-32768, 32767).toShort() }
    return StemWindow(mediaId, rate, channels, startMs, samples, vocals)
}

/**
 * Automix plan 2.6: reads per-block vocal levels by subtracting a pre-separated instrumental PCM array (from Sing)
 * from the song's decoded samples, on [TrackEnvelope.loudnessDb]'s mono scale.
 */
internal class SingVocalReader(
    private val sampleRate: Int,
    private val channels: Int,
    private val instrumental: ShortArray,
) : VocalReader {
    private val blockFrames = (sampleRate * ENVELOPE_BLOCK_MS / 1_000).coerceAtLeast(1)
    private var frames = 0; private var sum = 0.0; private var pos = 0
    private val levels = ArrayList<Float>()

    override fun add(samples: ShortArray, count: Int) {
        var i = 0
        while (i + channels <= count) {
            var mono = 0f
            for (c in 0 until channels) {
                val orig = samples[i + c].toInt()
                val inst = if (pos < instrumental.size) instrumental[pos].toInt() else 0
                pos++
                mono += (orig - inst) / 32768f
            }
            mono /= channels; i += channels
            sum += mono * mono
            if (++frames == blockFrames) {
                levels += if (sum / frames <= 1e-12) -120f else (10 * log10(sum / frames)).toFloat()
                frames = 0; sum = 0.0
            }
        }
    }

    override fun levelsDb(): FloatArray = levels.toFloatArray()
}

/** Checks whether a prepared [StemWindow] covers [lane] within 50 ms tolerance and constructs a [StemArm]. */
internal fun armStemWindow(window: StemWindow?, lane: BlendLanes?, outgoing: Boolean): StemArm? {
    if (window == null || lane == null) return null
    val length = (lane.gain.size - 1) * lane.stepUs
    val needed = lane.startUs + if (outgoing) length else (length * STEM_IN_FULL).toLong()
    if (lane.startUs < window.startUs || needed > window.endUs + 50_000) return null
    return StemArm(window, outgoing, lane.startUs, length)
}
