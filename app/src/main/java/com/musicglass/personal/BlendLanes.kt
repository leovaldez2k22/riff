package com.musicglass.personal

/**
 * Automix plan 3.1 (AM-24): one player's part of a blend, as lanes in its own song's time, read by its audio stages
 * frame by frame. Before, the blend loop wrote `player.volume` and the shelves every 16 ms on the clock, so each song's
 * fade followed the clock and not its audio: a song that came in 200 ms late came in 200 ms of fade too loud, and a
 * hard bass swap landed wherever the tick fell. A lane is read at the song's own position (each stage counts frames
 * from the position its last flush gave), so the fade follows the audio, whenever the seek delivers it, at any speed.
 *
 * [gain]: the player's level, the gain law and the loudness trim together (1 is the level it had before the blend);
 * [lowCutDb] and [aboveCutDb]: Riff+'s bass-swap shelves, null where the edition has none. One value every [stepUs]
 * from [startUs]; read between them in a straight line, and before or after them at the first or last. Immutable: built
 * once at the handover, off the audio thread, and swapped in or out whole.
 */
internal class BlendLanes(val startUs: Long, val stepUs: Long, val gain: FloatArray, val lowCutDb: FloatArray? = null,
    val aboveCutDb: FloatArray? = null,
    /** Automix plan 3.3 (Riff+): the outgoing song's high-pass cutoff in Hz; null where it is not swept. */
    val highPassHz: FloatArray? = null,
    /**
     * 4.2: the outgoing song's lane glides from 1 to its first gain over this much before [startUs]. With one output
     * the outgoing song is deck B's from the handover, seconds before the blend, and a cut at the lane's start (3.2's
     * headroom) read from there on was a step of up to 0.7 dB on loud songs. 0 for the incoming song, silent before.
     */
    val leadInUs: Long = 0) {
    init { require(stepUs > 0 && gain.isNotEmpty() && leadInUs >= 0) }
    val endUs: Long get() = startUs + (gain.size - 1) * stepUs
    fun gainAt(us: Double): Float {
        if (leadInUs == 0L || us >= startUs) return at(gain, us)
        val share = ((us - (startUs - leadInUs)) / leadInUs).coerceIn(0.0, 1.0).toFloat()
        return 1f + (gain[0] - 1f) * share
    }
    fun lowCutAt(us: Double): Float = lowCutDb?.let { at(it, us) } ?: 0f
    fun aboveCutAt(us: Double): Float = aboveCutDb?.let { at(it, us) } ?: 0f
    /** 3.3: the high-pass cutoff at [us], 0 when there is none. */
    fun highPassAt(us: Double): Float = highPassHz?.let { at(it, us) } ?: 0f
    private fun at(values: FloatArray, us: Double): Float {
        val x = (us - startUs) / stepUs
        val last = values.size - 1
        if (x <= 0 || last == 0) return values[0]
        if (x >= last) return values[last]
        val i = x.toInt()
        val f = (x - i).toFloat()
        return values[i] + (values[i + 1] - values[i]) * f
    }
}

/** 3.1: one value a millisecond, so a hard bass swap lands within a millisecond of its planned sample. */
internal const val BLEND_LANE_STEP_MS = 1L

/** 3.1: both players' lanes for one blend: the outgoing song's in its time, the incoming song's in its own. */
internal class BlendLanePair(val outgoing: BlendLanes, val incoming: BlendLanes)

/**
 * 3.1: the lanes of a blend of [overlapMs] of song ending at [endMs] of the outgoing song, the incoming song entering at
 * [entryMs], under [plan] (null: the plain crossfade). The law is the one the blend loop applied: an echo-out's
 * ([echoGains]), else equal power; with [shelved] (Riff+'s smart blend, no echo) each player at the louder of its body
 * and its bass, with the swap's shelves ([deckLevel]); the plan's loudness trim on both ([SmartPlan.trimsAt]); and
 * the headroom of their sum where the plan has both songs' peaks ([applyHeadroom], 3.2).
 */
internal fun blendLanes(endMs: Long, overlapMs: Long, entryMs: Long, plan: SmartPlan?, shelved: Boolean,
    /** 3.2: the booster's gain (Boost), which the sum's headroom must allow for. */
    boost: Float = 1f): BlendLanePair {
    val overlap = overlapMs.coerceAtLeast(1)
    val outFrom = endMs - overlap
    val echo = plan?.echo
    val echoCut = echo?.let { ((it.cutMs - outFrom).toFloat() / overlap).coerceIn(0f, 1f) }
    // 3.3: a sweep filters the outgoing song away in place of the bass swap, under the equal-power law.
    val sweep = shelved && plan?.sweep == true && echo == null
    val withShelves = shelved && echo == null && !sweep
    val swap = plan?.swap ?: BassSwap(endMs - overlap / 2, BASS_SWAP_MS)
    val count = (overlap / BLEND_LANE_STEP_MS).toInt() + 1
    val highPass = if (sweep) FloatArray(count) else null
    val outGain = FloatArray(count); val inGain = FloatArray(count)
    val outLow = if (withShelves) FloatArray(count) else null; val outAbove = if (withShelves) FloatArray(count) else null
    val inLow = if (withShelves) FloatArray(count) else null; val inAbove = if (withShelves) FloatArray(count) else null
    for (k in 0 until count) {
        val songAt = outFrom + k * BLEND_LANE_STEP_MS
        val progress = (k * BLEND_LANE_STEP_MS).toFloat() / overlap
        val (a, b) = echoCut?.let { echoGains(progress, it, ECHO_ENTRY_MS.toFloat() / overlap) } ?: crossfadeGains(progress)
        var out = a; var inc = b
        if (withShelves) {
            val share = bassShare(songAt, swap)
            val o = deckLevel(a, 1 - share); val i = deckLevel(b, share)
            out = o.volume; inc = i.volume
            outLow!![k] = o.shelves.lowCutDb; outAbove!![k] = o.shelves.aboveCutDb
            inLow!![k] = i.shelves.lowCutDb; inAbove!![k] = i.shelves.aboveCutDb
        }
        if (highPass != null) highPass[k] = sweepCutoffHz(progress)
        plan?.trimsAt(songAt)?.let { (o, i) -> out *= dbToGain(o); inc *= dbToGain(i) }
        outGain[k] = out; inGain[k] = inc
    }
    // 3.2: where the two songs' peaks would sum past full scale, both are turned down together.
    plan?.peaks?.let { applyHeadroom(outGain, inGain, outFrom, entryMs, it, boost) }
    val step = BLEND_LANE_STEP_MS * 1_000
    return BlendLanePair(BlendLanes(outFrom * 1_000, step, outGain, outLow, outAbove, highPass, LANE_LEAD_IN_US), BlendLanes(entryMs * 1_000, step, inGain, inLow, inAbove))
}

/** 4.2: how long before its blend the outgoing song's gain glides to its lane's first value ([BlendLanes.leadInUs]). */
internal const val LANE_LEAD_IN_US = 1_000_000L

/** Automix plan 1.2 (AM-25): how far down an echo-out's incoming song comes in, while the first echoes ring. */
internal const val ECHO_ENTRY_TRIM_DB = -1.5f

/** The incoming song's trim at [atMs] of the outgoing song in [echo]: down until the cut, back to 0 a bar later. */
internal fun echoEntryTrim(atMs: Long, echo: EchoOut): Float {
    val bar = (echo.cutMs - echo.sendFromMs).coerceAtLeast(1)
    return ECHO_ENTRY_TRIM_DB * (1 - ((atMs - echo.cutMs).toFloat() / bar).coerceIn(0f, 1f)) + 0f
}

/** 3.3: a sweep's high-pass runs from this cutoff at the blend's start ... */
internal const val SWEEP_FROM_HZ = 30f
/** ... to this at its end, evenly on a log scale. */
internal const val SWEEP_TO_HZ = 2_000f

/** 3.3: the sweep's cutoff at [progress] (0 to 1) of the blend. */
internal fun sweepCutoffHz(progress: Float): Float =
    SWEEP_FROM_HZ * Math.pow((SWEEP_TO_HZ / SWEEP_FROM_HZ).toDouble(), progress.coerceIn(0f, 1f).toDouble()).toFloat()

/**
 * An echo-out (report 4.5): over the bar before [cutMs] the outgoing song is fed into a delay of [delayMs] (one of its
 * beats); at [cutMs] it stops and only the echoes ring on; the incoming song comes in there, on its own downbeat.
 */
internal data class EchoOut(val cutMs: Long, val delayMs: Long, val sendFromMs: Long)
