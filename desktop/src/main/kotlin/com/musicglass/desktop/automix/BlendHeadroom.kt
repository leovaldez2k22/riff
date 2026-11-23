package com.musicglass.desktop.automix

import kotlin.math.log10
import kotlin.math.pow

/**
 * Automix plan 3.2 (AM-20): each song's sample peak through a blend, in dB at the level it plays (its normalization
 * gain added), one value per [ENVELOPE_BLOCK_MS] in its own time. Ported from Android 0.40.0 settled Automix overhaul.
 */
internal class BlendPeaks(val outgoingFromMs: Long, val outgoingDb: FloatArray, val incomingFromMs: Long, val incomingDb: FloatArray) {
    fun outgoingAt(ms: Long): Float = at(outgoingDb, outgoingFromMs, ms)
    fun incomingAt(ms: Long): Float = at(incomingDb, incomingFromMs, ms)
    /** Outside what was analysed the song is taken to reach full scale, so the guess never clips. */
    private fun at(lane: FloatArray, from: Long, ms: Long): Float =
        if (ms < from) 0f else lane.getOrNull(((ms - from) / ENVELOPE_BLOCK_MS).toInt()) ?: 0f
}

/** 3.2: the peaks of [plan]'s two songs, from [outgoing]'s and [incoming]'s analyses; null when either has none. */
internal fun blendPeaks(plan: SmartPlan, outgoing: TrackEnvelope?, incoming: TrackEnvelope?, outgoingGainDb: Float, incomingGainDb: Float): BlendPeaks? {
    val out = outgoing?.peakDb ?: return null; val inc = incoming?.peakDb ?: return null
    fun lane(e: TrackEnvelope, peaks: FloatArray, fromMs: Long, gainDb: Float): Pair<Long, FloatArray> {
        val first = ((fromMs - e.startMs) / ENVELOPE_BLOCK_MS).toInt().coerceIn(0, peaks.size)
        val blocks = ((plan.blendMs + 2 * HEADROOM_SMOOTH_MS) / ENVELOPE_BLOCK_MS + 2).toInt()
        val values = FloatArray(minOf(blocks, peaks.size - first)) { peaks[first + it] + gainDb }
        return e.startMs + first * ENVELOPE_BLOCK_MS to values
    }
    val (outFrom, outLane) = lane(outgoing, out, plan.startMs - HEADROOM_SMOOTH_MS, outgoingGainDb)
    val (inFrom, inLane) = lane(incoming, inc, plan.incomingStartMs, incomingGainDb)
    return BlendPeaks(outFrom, outLane, inFrom, inLane)
}

/** 3.2: the most the two decks' sum may reach: -0.3 dBFS, under -0.1 dBFS with room for rounding. */
internal const val HEADROOM_CEILING_DB = -.3f
/** 3.2: a cut for the sum is spread this far either side of where it is needed, so it is a dip and not a pump. */
internal const val HEADROOM_SMOOTH_MS = 200L

/**
 * 3.2: scales [outGain] and [inGain] (one value per [BLEND_LANE_STEP_MS] of the blend) where the two decks' peaks
 * would sum past [HEADROOM_CEILING_DB].
 */
internal fun applyHeadroom(outGain: FloatArray, inGain: FloatArray, outFromMs: Long, inFromMs: Long, peaks: BlendPeaks, boost: Float = 1f) {
    val n = outGain.size
    if (n == 0) return
    val ceiling = 10f.pow(HEADROOM_CEILING_DB / 20)
    val need = FloatArray(n) { k ->
        val at = k * BLEND_LANE_STEP_MS
        val a = minOf(1f, dbToGain(peaks.outgoingAt(outFromMs + at)) * boost * outGain[k])
        val b = minOf(1f, dbToGain(peaks.incomingAt(inFromMs + at)) * boost * inGain[k])
        if (a + b > ceiling) ceiling / (a + b) else 1f
    }
    if (need.all { it >= 1f }) return
    val r = (HEADROOM_SMOOTH_MS / BLEND_LANE_STEP_MS).toInt()
    val least = slidingMin(need, r)
    val sums = DoubleArray(n + 1); for (k in 0 until n) sums[k + 1] = sums[k] + least[k]
    for (k in 0 until n) {
        val from = k - r; val to = k + r
        val inside = sums[minOf(to, n - 1) + 1] - sums[maxOf(from, 0)]
        val outside = maxOf(0, -from) * least[0].toDouble() + maxOf(0, to - (n - 1)) * least[n - 1].toDouble()
        val s = ((inside + outside) / (2 * r + 1)).toFloat().coerceAtMost(1f)
        outGain[k] *= s; inGain[k] *= s
    }
}

/** The least of [values] within [r] either side of each index (a monotonic deque, linear time). */
private fun slidingMin(values: FloatArray, r: Int): FloatArray {
    val n = values.size
    val out = FloatArray(n)
    val deque = IntArray(n); var head = 0; var tail = 0
    var next = 0
    for (k in 0 until n) {
        while (next < n && next <= k + r) {
            while (tail > head && values[deque[tail - 1]] >= values[next]) tail--
            deque[tail++] = next++
        }
        while (deque[head] < k - r) head++
        out[k] = values[deque[head]]
    }
    return out
}

/** 3.2: a block's peak in dBFS from its largest sample's magnitude; -120 for silence. */
internal fun peakDb(largest: Int): Float = if (largest <= 0) -120f else (20 * log10(largest / 32768.0)).toFloat()
