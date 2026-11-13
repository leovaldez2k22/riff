package com.musicglass.personal

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow

/*
 * Measures read from a song's audio or its [TrackEnvelope] beside the Smart planner (SmartTransition.kt): BS.1770's
 * K-weighting (Automix plan 1.2), the bass-phase cross-check on downbeats (2.2), how a song ends (2.4), its key (2.5) and where it is sung (2.6).
 */

/** One second-order section, direct form I, in doubles. */
internal class KSection(private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double) {
    private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
    fun next(x: Double): Double {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x; y2 = y1; y1 = y
        return y
    }
}

/**
 * ITU-R BS.1770's K-weighting at any sample rate: its high shelf (+4 dB above about 1.7 kHz) and its high-pass (about
 * 38 Hz), from the analog prototypes the standard's 48 kHz coefficients come from.
 */
internal object KWeighting {
    fun shelf(rate: Int): KSection {
        val k = kotlin.math.tan(PI * 1681.974450955533 / rate); val q = .7071752369554196
        val vh = 10.0.pow(3.999843853973347 / 20); val vb = vh.pow(.4996667741545416)
        val a0 = 1 + k / q + k * k
        return KSection((vh + vb * k / q + k * k) / a0, 2 * (k * k - vh) / a0, (vh - vb * k / q + k * k) / a0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
    }
    fun highPass(rate: Int): KSection {
        val k = kotlin.math.tan(PI * 38.13547087602444 / rate); val q = .5003270373238773
        val a0 = 1 + k / q + k * k
        return KSection(1.0, -2.0, 1.0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
    }
}

/** Automix plan 2.2: how a beat's low band is read for [bassPhaseScores]. */
internal enum class BassPhaseMeasure {
    /** The low band's level at the beat (its block or the next, the kick's body). */
    Level,
    /** How far the low band rises into the beat from the block before. */
    Rise,
}

/**
 * Automix plan 2.2: for each phase k of the bar (0 is the grid's own downbeats, 1 the beat after them, and so on), the
 * mean low-band score of the beats at that phase, from [envelope]'s 100 ms low lane. Null for fewer than 16 beats or a
 * grid whose bars are not four beats.
 */
internal fun bassPhaseScores(grid: BeatGrid, envelope: TrackEnvelope, measure: BassPhaseMeasure): FloatArray? {
    val beats = grid.beatsMs; val downs = grid.downbeatsMs
    if (beats.size < 16 || downs.size < 2) return null
    val first = beats.indices.minBy { abs(beats[it] - downs[0]) }
    val perBar = downs.toList().zipWithNext { a, b -> beats.count { it in a until b } }.sorted().let { it[it.size / 2] }
    if (perBar != 4) return null
    val low = envelope.lowDb
    val sums = DoubleArray(4); val counts = IntArray(4)
    for (i in beats.indices) {
        val block = ((beats[i] - envelope.startMs) / ENVELOPE_BLOCK_MS).toInt()
        if (block < 1 || block + 1 >= low.size) continue
        val at = maxOf(low[block], low[block + 1], BASS_FLOOR_DB)
        val value = if (measure == BassPhaseMeasure.Level) at else at - maxOf(low[block - 1], BASS_FLOOR_DB)
        val k = (i - first).mod(4)
        sums[k] += value; counts[k]++
    }
    if (counts.any { it == 0 }) return null
    return FloatArray(4) { (sums[it] / counts[it]).toFloat() }
}
private const val BASS_FLOOR_DB = -70f

/**
 * Automix plan 2.2: a grid whose downbeats the bass contradicts, another phase of the bar louder in the low band by
 * [BASS_PHASE_MARGIN_DB], is half as sure of them. On the owner's set (13 November) this took windows passing the
 * downbeat gate from 91 % to 94 % right, flagging 4 wrong windows and 3 right ones (reading the bass's rise into each
 * beat did worse).
 */
internal fun bassChecked(grid: BeatGrid, envelope: TrackEnvelope): BeatGrid {
    val scores = bassPhaseScores(grid, envelope, BassPhaseMeasure.Level) ?: return grid
    if ((1..3).none { scores[it] > scores[0] + BASS_PHASE_MARGIN_DB }) return grid
    return BeatGrid(grid.bpm, grid.beatsMs, grid.downbeatsMs, grid.confidence, grid.downbeatConfidence / 2)
}
internal const val BASS_PHASE_MARGIN_DB = 2f

/** Automix plan 2.4: how a song ends. */
internal sealed interface Ending {
    /** It fades from [startMs] of the song to its end. */
    data class FadeOut(val startMs: Long) : Ending
    data object Cold : Ending
    data object RingOut : Ending
    data object Plain : Ending
}
/** Automix plan 2.4's thresholds for [TrackEnvelope.ending]. */
internal const val FADE_DB_PER_S = -1.5
internal const val FADE_MIN_MS = 4_000L
internal const val FADE_MAX_MS = 10_000L
internal const val COLD_DROP_DB = 20f
internal const val COLD_MS = 300L

/**
 * Automix plan 2.5: a window's key, [tonic] 0 (C) to 11 (B), major or [minor], found sure enough to use ([sureness] is
 * the key profile's correlation). Riff+ reads it ([KeyReader]); Riff has none.
 */
internal data class KeyGuess(val tonic: Int, val minor: Boolean, val sureness: Float) {
    /** The Camelot wheel's number, 1 to 12: neighbours a fifth apart, a key and its relative share one. */
    val camelot: Int get() = ((if (minor) tonic + 3 else tonic) * 7 % 12 + 7) % 12 + 1
    /** Steps apart on the Camelot wheel; changing between major and minor is one step more. */
    fun distance(other: KeyGuess): Int = kotlin.math.abs(camelot - other.camelot).let { minOf(it, 12 - it) } + if (minor != other.minor) 1 else 0
}

/** Automix plan 2.5: reads a window's key as it is decoded. Made by [EditionFeatures.keyReader]. */
internal interface KeyReader {
    fun add(samples: ShortArray, count: Int)
    fun key(): KeyGuess?
}

/** 2.5: two keys further apart than this on the circle of fifths clash. */
internal const val KEY_CLASH_DISTANCE = 2
/** 2.5: both songs' keys are known and clash; their blend is held to half the longest. */
internal fun keysClash(outgoing: KeyGuess?, incoming: KeyGuess?): Boolean =
    outgoing != null && incoming != null && outgoing.distance(incoming) > KEY_CLASH_DISTANCE

/**
 * Automix plan 2.6: a window's vocals, block by block, as they are decoded: in Riff+ the song less the instrumental Sing
 * kept for it. Made by [EditionFeatures.vocalReader]; a band heuristic was measured and not shipped (the plan's log).
 */
internal interface VocalReader {
    fun add(samples: ShortArray, count: Int)
    /** The vocals' level per [ENVELOPE_BLOCK_MS] block, in dB on [TrackEnvelope.loudnessDb]'s scale (the mono mix). */
    fun levelsDb(): FloatArray
}

/** 2.6: a block is sung where its vocals are within this of the song's body. */
internal const val VOCAL_BELOW_BODY_DB = 12f
private const val SUNG_GAP_BLOCKS = 5
private const val SUNG_MIN_BLOCKS = 3

/**
 * 2.6: where this stretch is sung, in the song's milliseconds, from its vocal lane: runs of sung blocks, gaps of up to
 * half a second closed, runs under 300 ms dropped. Null without a lane or a body; empty where nothing is sung.
 */
internal fun TrackEnvelope.sungSpans(): List<LongRange>? {
    val lane = vocalDb?.takeIf { it.size == loudnessDb.size } ?: return null
    val body = bodyDb ?: return null
    val spans = ArrayList<LongRange>()
    var from = -1; var last = -1
    fun close() { if (from >= 0 && last - from + 1 >= SUNG_MIN_BLOCKS) spans += (startMs + from * ENVELOPE_BLOCK_MS)..(startMs + (last + 1) * ENVELOPE_BLOCK_MS) }
    for (i in lane.indices) {
        if (lane[i] < body - VOCAL_BELOW_BODY_DB) continue
        if (from >= 0 && i - last > SUNG_GAP_BLOCKS + 1) { close(); from = -1 }
        if (from < 0) from = i
        last = i
    }
    close()
    return spans
}
