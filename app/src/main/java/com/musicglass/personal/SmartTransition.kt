package com.musicglass.personal

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow

/*
 * Automix stage 1, the smart crossfade (engine report, section 6.2 stage B, without beats). From a song's loudness
 * in 100 ms blocks: where the sound really starts and ends, where the outro begins, where the intro has built up.
 * The planner places the blend from those, and the bass of the two songs is swapped at its midpoint.
 */

internal const val ENVELOPE_BLOCK_MS = 100
/** Below this a block is silence: the same line as Feature 9's. */
internal const val AUDIBLE_DBFS = SILENCE_DBFS.toFloat()
/** The outro starts where the level falls, for good, under 60 % of the song's body; the intro ends at 80 %. */
private val OUTRO_BELOW_DB = (20 * log10(.6)).toFloat()
private val INTRO_REACHES_DB = (20 * log10(.8)).toFloat()
/** The shortest blend: still room for the 1 s bass swap with a second either side (owner, 30 Oct: 3 s, was 4 s). */
internal const val SMART_MIN_BLEND_MS = 3_000L
internal const val SMART_MAX_BLEND_MS = 12_000L
/** A song whose outro can't be told from its body: the plain crossfade's default length. */
internal const val SMART_FALLBACK_BLEND_MS = 6_000L
/** The most of a quiet intro the incoming song may skip. */
internal const val SMART_MAX_INTRO_SKIP_MS = 8_000L
/** How deep the bass swap cuts, and how long each side takes to cross. */
internal const val BASS_SWAP_CUT_DB = -26f
internal const val BASS_SWAP_MS = 1_000L

/**
 * A stretch of a song as loudness: [loudnessDb] and [lowDb] (below 150 Hz) per [ENVELOPE_BLOCK_MS] block, the first
 * block starting at [startMs] into the song.
 */
internal class TrackEnvelope(val startMs: Long, val loudnessDb: FloatArray, val lowDb: FloatArray, val durationMs: Long,
    /** Automix stage 2: the beats in this stretch, when it has a pulse. */
    val beats: BeatGrid? = null,
    /**
     * Automix plan 1.2: loudness as heard, per block: BS.1770's K-weighting, each channel's power summed. The blend's
     * trim is predicted with it; [loudnessDb] (unweighted, of the mono mix) stays the measure of where sound is.
     */
    val kDb: FloatArray? = null,
    /** Automix plan 2.5: this stretch's key, when the edition reads one and it is sure (Riff+). */
    val key: KeyGuess? = null,
    /** Automix plan 2.6: the vocals' level per block (Riff+, where Sing kept the instrumental); see [sungSpans]. */
    val vocalDb: FloatArray? = null,
    /** Automix plan 3.2: each block's sample peak in dBFS, for the blend's headroom ([BlendPeaks]). */
    val peakDb: FloatArray? = null) {
    val endMs: Long get() = startMs + loudnessDb.size.toLong() * ENVELOPE_BLOCK_MS
    private fun timeOf(block: Int) = startMs + block.toLong() * ENVELOPE_BLOCK_MS

    /** The loud part of the song: the level three quarters of the audible blocks stay under. */
    val bodyDb: Float? get() = loudnessDb.filter { it > AUDIBLE_DBFS }.sorted().let { if (it.size < 10) null else it[it.size * 3 / 4] }
    /** Where the first sound is. */
    fun audibleStartMs(): Long? = loudnessDb.indexOfFirst { it > AUDIBLE_DBFS }.takeIf { it >= 0 }?.let(::timeOf)
    /** Just after the last sound, with 300 ms left for a reverb. */
    fun audibleEndMs(): Long? = loudnessDb.indexOfLast { it > AUDIBLE_DBFS }.takeIf { it >= 0 }?.let { minOf(timeOf(it + 1) + 300, durationMs) }
    /**
     * Automix plan 2.4: how the song ends, from its last audible 10 s. A fade-out falls at least
     * [FADE_DB_PER_S] dB a second over its last 4 s or more (the longest such stretch is the fade); a cold ending drops
     * [COLD_DROP_DB] from near the body to silence within [COLD_MS]; a ring-out takes longer than that but is no fade;
     * anything else is plain. Null without an audible end or a body.
     */
    fun ending(): Ending? {
        val end = audibleEndMs() ?: return null; val body = bodyDb ?: return null
        val last = loudnessDb.indexOfLast { it > AUDIBLE_DBFS }.takeIf { it >= 0 } ?: return null
        // The longest stretch ending at the last sound whose least-squares slope is a fade.
        var fadeBlocks = 0
        for (blocks in (FADE_MAX_MS / ENVELOPE_BLOCK_MS).toInt() downTo (FADE_MIN_MS / ENVELOPE_BLOCK_MS).toInt()) {
            val from = last + 1 - blocks
            if (from < 0) continue
            if (slopeDbPerS(from, last + 1) <= FADE_DB_PER_S) { fadeBlocks = blocks; break }
        }
        if (fadeBlocks > 0) {
            // A fitted stretch may take in a little of the level before the fall: the fade starts where the song last
            // stood within 1.5 dB of its body, inside the stretch and at least 4 s before the end.
            val fitted = last + 1 - fadeBlocks
            val stood = maxOf(loudnessDb.indexOfLast { it >= body - 1.5f } + 1, fitted)
            // A sudden drop near the end steepens a fitted stretch too; only a fall that itself lasts 4 s is a fade.
            if ((last + 1 - stood).toLong() * ENVELOPE_BLOCK_MS >= FADE_MIN_MS) return Ending.FadeOut(timeOf(stood))
        }
        // Where the song was last near its body: from there to silence is how it stops.
        val loud = loudnessDb.indexOfLast { it >= body + OUTRO_BELOW_DB }.takeIf { it >= 0 } ?: return Ending.Plain
        val stopMs = (last + 1 - loud).toLong() * ENVELOPE_BLOCK_MS
        val after = loudnessDb.getOrNull(last + 1) ?: AUDIBLE_DBFS
        return when {
            stopMs <= COLD_MS && loudnessDb[loud] - after >= COLD_DROP_DB -> Ending.Cold
            stopMs <= FADE_MIN_MS -> Ending.RingOut
            else -> Ending.Plain
        }
    }
    /** The least-squares slope of the loudness lane over blocks [from] until [to], in dB a second. */
    private fun slopeDbPerS(from: Int, to: Int): Double {
        val n = to - from; if (n < 2) return 0.0
        val meanX = (n - 1) / 2.0; val meanY = (from until to).sumOf { maxOf(loudnessDb[it], AUDIBLE_DBFS).toDouble() } / n
        var sxy = 0.0; var sxx = 0.0
        for (k in 0 until n) { val dx = k - meanX; sxy += dx * (maxOf(loudnessDb[from + k], AUDIBLE_DBFS) - meanY); sxx += dx * dx }
        return sxy / sxx * (1_000.0 / ENVELOPE_BLOCK_MS)
    }
    /** Automix plan 2.4: how long the song takes from [fromMs] (where it is entered) to reach its body; null without a build-up. */
    fun introLengthMs(fromMs: Long): Long? = introEndMs()?.let { (it - fromMs).coerceAtLeast(0) }
    /** Where the level last falls under 60 % of the body and stays there. */
    fun outroStartMs(body: Float? = bodyDb): Long? {
        body ?: return null
        val last = loudnessDb.indexOfLast { it >= body + OUTRO_BELOW_DB }.takeIf { it >= 0 } ?: return null
        return timeOf(last + 1)
    }
    /** Where the level first reaches 80 % of the body. */
    fun introEndMs(body: Float? = bodyDb): Long? {
        body ?: return null
        return loudnessDb.indexOfFirst { it >= body + INTRO_REACHES_DB }.takeIf { it >= 0 }?.let(::timeOf)
    }
}

/** Builds a [TrackEnvelope] from 16-bit PCM, fed in pieces as it is decoded. */
internal class EnvelopeBuilder(private val sampleRate: Int, private val channels: Int, private val startMs: Long,
    /** Automix stage 4: when there is one, the beats are the model's, from the window kept here as one channel. */
    private val model: BeatAnalysis? = null,
    /** Automix plan 1.8: false where nothing reads the beats (Smart, the silence skip): no onsets, no light tracker. */
    beats: Boolean = true,
    /** Automix plan 2.5: the window's key, where the edition reads one. */
    private val key: KeyReader? = null,
    /** Automix plan 2.6: the window's vocals, where the edition can read them. */
    private val vocals: VocalReader? = null) {
    private val blockFrames = (sampleRate * ENVELOPE_BLOCK_MS / 1_000).coerceAtLeast(1)
    // Two one-pole low-passes at 150 Hz: a gentle split, enough to tell where the kick and bass are.
    private val lowCoefficient = (1 - exp(-2 * PI * 150 / sampleRate)).toFloat()
    private var low1 = 0f; private var low2 = 0f
    private var frames = 0; private var sum = 0.0; private var lowSum = 0.0
    private val loudness = ArrayList<Float>(); private val low = ArrayList<Float>()
    private val onsets = if (beats) OnsetBuilder(sampleRate, channels, startMs) else null
    // Automix plan 1.2: each channel through BS.1770's two K-weighting stages, for loudness as heard.
    private val kShelf = Array(channels) { KWeighting.shelf(sampleRate) }
    private val kHigh = Array(channels) { KWeighting.highPass(sampleRate) }
    private var kSum = 0.0
    private val kLoudness = ArrayList<Float>()
    // Automix plan 3.2: each block's largest sample, any channel.
    private var largest = 0; private val peaks = ArrayList<Float>()
    private var window = FloatArray(if (model != null) sampleRate * 8 else 0); private var windowSize = 0

    fun add(samples: ShortArray, count: Int = samples.size) {
        onsets?.add(samples, count); key?.add(samples, count); vocals?.add(samples, count)
        var i = 0
        while (i + channels <= count) {
            var mono = 0f
            for (c in 0 until channels) {
                val s = samples[i + c].toInt()
                if (s > largest) largest = s else if (-s > largest) largest = -s
                val x = s / 32768.0
                mono += x.toFloat()
                val k = kHigh[c].next(kShelf[c].next(x)); kSum += k * k
            }
            mono /= channels; i += channels
            if (model != null) { if (windowSize == window.size) window = window.copyOf(windowSize * 2); window[windowSize++] = mono }
            low1 += (mono - low1) * lowCoefficient; low2 += (low1 - low2) * lowCoefficient
            sum += mono * mono; lowSum += low2 * low2
            if (++frames == blockFrames) {
                loudness += db(sum / frames); low += db(lowSum / frames); kLoudness += db(kSum / frames); peaks += peakDb(largest)
                frames = 0; sum = 0.0; lowSum = 0.0; kSum = 0.0; largest = 0
            }
        }
    }
    private fun db(power: Double) = if (power <= 1e-12) -120f else (10 * log10(power)).toFloat()
    fun build(durationMs: Long): TrackEnvelope {
        val envelope = TrackEnvelope(startMs, loudness.toFloatArray(), low.toFloatArray(), durationMs, null, kLoudness.toFloatArray())
        return TrackEnvelope(startMs, envelope.loudnessDb, envelope.lowDb, durationMs, beats()?.let { bassChecked(it, envelope) }, envelope.kDb,
            key?.key(), vocals?.levelsDb()?.let { it.copyOf(envelope.loudnessDb.size) }, peaks.toFloatArray())
    }

    /** The model's beats when there is a model and it found a pulse, else stage 2's. */
    private fun beats(): BeatGrid? = model?.let { m ->
        try { m.beats(window.copyOf(windowSize), sampleRate, startMs) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
    } ?: onsets?.beats()
}

/**
 * Where a smart blend goes. The outgoing song blends from [startMs] to [endMs], its audible end; the incoming one
 * enters at [incomingStartMs].
 */
internal data class SmartPlan(val startMs: Long, val endMs: Long, val incomingStartMs: Long,
    /** Automix stage 2: the blend starts on the outgoing song's downbeat and the incoming one enters on its own. */
    val onBeat: Boolean = false,
    /** Research report 31 Oct, 1.3: the bass swap on a downbeat; null, the 1 s swap at the blend's midpoint. */
    val swap: BassSwap? = null,
    /** Report 1.5: tempos too far apart to blend, so the outgoing song echoes out instead. */
    val echo: EchoOut? = null,
    /** Report 1.6: the trim of both songs' level, in dB, per [ENVELOPE_BLOCK_MS] of the outgoing song from [startMs]. */
    val trimDb: FloatArray? = null,
    /** Report 1.2: the outgoing song's phrase phase was found, so the start is on a phrase line. For the event log. */
    val phrase: Boolean = false,
    /** Report 1.4: beats of both songs singing at once, when both have synced lyrics. For the event log. */
    val vocalBeats: Double? = null,
    /** Automix plan 1.9: why the blend is placed as it is ([PlanWhy]), for the event log. */
    val why: String = "",
    /** Automix plan 3.2: both songs' peaks through the blend, for the headroom of their sum; null without them. */
    val peaks: BlendPeaks? = null,
    /** Automix plan 3.3 (Riff+): the outgoing song is high-passed from 30 Hz to 2 kHz over the blend, in place of the swap. */
    val sweep: Boolean = false) {
    val blendMs: Long get() = endMs - startMs
    /** The trim at [atMs] of the outgoing song: 0 outside the lane. */
    fun trimAt(atMs: Long): Float = trimDb?.getOrNull(((atMs - startMs) / ENVELOPE_BLOCK_MS).toInt().takeIf { atMs >= startMs } ?: -1) ?: 0f
    /**
     * Automix plan 1.2: each song's trim in dB at [atMs] of the outgoing song, (outgoing, incoming). An echo-out leaves
     * the outgoing song alone and brings the incoming one in [ECHO_ENTRY_TRIM_DB] down, let go over a bar (AM-25).
     */
    fun trimsAt(atMs: Long): Pair<Float, Float> = echo?.let { 0f to echoEntryTrim(atMs, it) } ?: trimAt(atMs).let { it to it }
}

/** The bass passes from one song to the other over [lengthMs] centred on [atMs] of the outgoing song; 0 is a hard swap. */
internal data class BassSwap(val atMs: Long, val lengthMs: Long)

/**
 * The blend for [outgoing]'s analysed end and [incoming]'s analysed start, set by the song alone: it starts at the
 * outro, or [fallbackMs] before the audible end when there is none, and lasts 3 to 12 s. The crossfade slider is
 * for the plain crossfade only (owner, phone check 30 Oct: with the slider at 3 s, every smart blend came out 4 s). The incoming song
 * enters at its first sound, past a quiet intro of up to 8 s when it is music. Null when the end could not be read.
 */
internal fun planSmartTransition(outgoing: TrackEnvelope?, incoming: TrackEnvelope?, fallbackMs: Long = SMART_FALLBACK_BLEND_MS, incomingIsMusic: Boolean = true,
    /** Automix (beta): stage 2 may move the blend onto the beat. Smart keeps stage 1's timing. */
    onBeat: Boolean = true,
    /** Report 1.4: where each song is sung, from its synced lyrics, when it has them. */
    outgoingVocals: List<LongRange>? = null, incomingVocals: List<LongRange>? = null,
    /** Report 1.6: each song's normalization gain, so the predicted levels are the ones heard. */
    outgoingGainDb: Float = 0f, incomingGainDb: Float = 0f,
    /** Automix plan 1.2: Riff+'s shelved law plays the blend, so the trim is predicted with its gains. */
    shelved: Boolean = false, outgoingSong: SongStructure? = null, incomingSong: SongStructure? = null,
    /** Automix plan 3.3: Riff+ may choose the filter sweep; off ([SWEEPS_PLAYED]), on only to render it. */ sweeps: Boolean = SWEEPS_PLAYED): SmartPlan? {
    // Automix plan 1.11 and owner, section 9 Q8: two songs that run into each other get a 3 s blend; on the same
    // album the coordinator plays them without one.
    val stage = (if (outgoing != null && incoming != null && gaplessJoin(outgoing, incoming)) gaplessPlan(outgoing) else null)
        ?: planStages(outgoing, incoming, fallbackMs, incomingIsMusic, onBeat, outgoingVocals, incomingVocals, outgoingSong, incomingSong, shelved && sweeps) ?: return null
    val head = incoming?.takeIf { it.startMs < ENVELOPE_BLOCK_MS }
    val peaks = blendPeaks(stage, outgoing, head, outgoingGainDb, incomingGainDb)
    if (stage.echo != null) return stage.copy(peaks = peaks)
    return stage.copy(trimDb = loudnessTrim(stage, outgoing!!, head, outgoingGainDb, incomingGainDb,
        if (shelved) shelvedGains(stage) else ::plainGains), peaks = peaks)
}

/**
 * Automix plan 1.11: the outgoing song plays to its very end and the incoming one starts at once, with no gap of silence;
 * and, unless they are of [oneAlbum], both loud there: the last and first [GAPLESS_EDGE_MS] within [GAPLESS_BELOW_BODY_DB]
 * of each song's body. One album's songs may meet quietly (phone, 20 Nov: most of The Dark Side of the Moon's joins).
 */
internal fun gaplessJoin(tail: TrackEnvelope, head: TrackEnvelope, oneAlbum: Boolean = false): Boolean {
    val tailBody = tail.bodyDb ?: return false; val headBody = head.bodyDb ?: return false
    if (head.startMs != 0L || (head.audibleStartMs() ?: return false) > GAPLESS_SILENCE_MS) return false
    val end = minOf(tail.endMs, tail.durationMs)
    if (end < tail.durationMs - GAPLESS_SILENCE_MS || (tail.audibleEndMs() ?: return false) < tail.durationMs - GAPLESS_SILENCE_MS) return false
    if (oneAlbum) return true
    val last = tail.meanDb(tail.loudnessDb, end - GAPLESS_EDGE_MS, end) ?: return false; val first = head.meanDb(head.loudnessDb, 0, GAPLESS_EDGE_MS) ?: return false
    return last >= tailBody + GAPLESS_BELOW_BODY_DB && first >= headBody + GAPLESS_BELOW_BODY_DB
}
internal const val GAPLESS_EDGE_MS = 300L
internal const val GAPLESS_BELOW_BODY_DB = -6f; internal const val GAPLESS_SILENCE_MS = 100L

/** Owner, section 9 Q8: a song that runs into another not of its album blends over 3 s, to its end. */
internal fun gaplessPlan(tail: TrackEnvelope): SmartPlan {
    val end = tail.durationMs
    return SmartPlan(end - SMART_MIN_BLEND_MS, end, 0, why = PlanWhy.GAPLESS)
}

/** Automix plan 1.11: the same album, by its title. */
internal fun sameAlbum(outgoing: String?, incoming: String?): Boolean =
    !outgoing.isNullOrBlank() && outgoing.trim().equals(incoming?.trim(), ignoreCase = true)

/** Automix plan 1.2: the gains a blend plays at [progress], at [atMs] of the outgoing song: (outgoing, incoming). */
internal typealias GainLaw = (progress: Float, atMs: Long) -> Pair<Float, Float>

/** Riff's law, and Riff+'s plain and echo blends: equal power. */
@Suppress("UNUSED_PARAMETER")
internal fun plainGains(progress: Float, atMs: Long): Pair<Float, Float> = crossfadeGains(progress)

/** Riff+'s smart law: each player at the louder of its body and its bass ([deckLevel]), with [plan]'s swap. */
internal fun shelvedGains(plan: SmartPlan): GainLaw {
    val swap = plan.swap ?: BassSwap(plan.endMs - plan.blendMs / 2, BASS_SWAP_MS)
    return { progress, atMs ->
        val (a, b) = crossfadeGains(progress); val share = bassShare(atMs, swap)
        deckLevel(a, 1 - share).volume to deckLevel(b, share).volume
    }
}

/**
 * Automix plan 1.9: the reason a plan is placed as it is. Smart blends say [SMART]; an Automix blend says what it had to
 * work with, so a blend that fell back to stage 1's timing says which fact was missing.
 */
internal object PlanWhy {
    const val SMART = "smart"
    const val NO_HEAD = "no_head"
    const val NO_BEATS_OUT = "no_beats_out"
    const val NO_BEATS_IN = "no_beats_in"
    const val UNSURE = "unsure"
    const val NO_DOWNBEAT_IN_REACH = "no_downbeat_in_reach"
    const val ECHO = "echo"
    const val ALIGNED = "aligned"
    const val ALIGNED_PHRASE = "aligned_phrase"
    /** Automix plan 2.3: a fade-out, blended over its fade without beat work. */
    const val FADE = "fade"
    /** 2.3: tempos too far apart to align and no echo-out: a short loudness blend. */
    const val SHORT = "short"
    /** Automix plan 1.11: the songs run into each other; 3 s to the end. */
    const val GAPLESS = "gapless"
    /** Automix plan 3.3: keys that clash or beats that cannot be used: the outgoing song is filtered away. */
    const val SWEEP = "sweep"
}

/** Automix plan 3.3: no filter sweep is played; the owner's blind listens (19 Nov) preferred the plain blend. */ internal const val SWEEPS_PLAYED = false

private fun planStages(outgoing: TrackEnvelope?, incoming: TrackEnvelope?, fallbackMs: Long, incomingIsMusic: Boolean, onBeat: Boolean,
    outgoingVocals: List<LongRange>?, incomingVocals: List<LongRange>?, outgoingSong: SongStructure?, incomingSong: SongStructure?,
    canSweep: Boolean = false): SmartPlan? {
    outgoing ?: return null
    val end = outgoing.audibleEndMs() ?: return null
    // Automix plan 2.8: the whole song's outro start, entry and phrase lines where Riff+ has read them.
    val outro = songOutroMs(outgoingSong, outgoing, end) ?: outgoing.outroStartMs()
    val start = outro ?: (end - fallbackMs)
    val firstSound = incoming?.takeIf { it.startMs < ENVELOPE_BLOCK_MS }?.audibleStartMs() ?: 0L
    val built = incoming?.takeIf { incomingIsMusic && it.startMs < ENVELOPE_BLOCK_MS }?.let { songEntryMs(incomingSong, it) ?: it.introEndMs() }
    // A quiet intro is skipped to a moment before the song has built up; a long one is played as it is.
    val entry = if (built != null && built - firstSound in 1..SMART_MAX_INTRO_SKIP_MS) maxOf(firstSound, built - 1_000) else firstSound
    // Automix plan 2.5: two keys that clash are heard together for half as long at most.
    val clash = keysClash(outgoing.key, incoming?.key)
    val most = if (clash) SMART_MAX_BLEND_MS / 2 else SMART_MAX_BLEND_MS
    val ending = outgoing.ending()
    val blend = blendLengthMs(ending, end, end - start,
        incoming?.takeIf { incomingIsMusic && it.startMs < ENVELOPE_BLOCK_MS }?.let { it.introLengthMs(entry) ?: 0L }, most)
    val plan = SmartPlan((end - blend).coerceAtLeast(0), end, entry.coerceAtLeast(0))
    val head = incoming?.takeIf { it.startMs < ENVELOPE_BLOCK_MS }
    val sungOut = outgoingVocals?.takeIf { lyricsFitTheEnd(it, outgoing) }
    val sungIn = incomingVocals?.takeIf { head != null && lyricsFitTheStart(it, head) }
    if (!onBeat) return avoidVocals(plan, null, null, sungOut, sungIn).copy(why = PlanWhy.SMART)
    val grid = outgoing.beats
    val phase = grid?.let { songPhrasePhase(outgoingSong, outgoing, it) ?: phrasePhase(outgoing, it) }
    // Automix plan 2.3: the kind of transition, from its table.
    val echo = echoOut(plan, outgoing, head?.beats, phase, sungOut)
    val incomingGrid = head?.beats
    when (chooseTransition(true, echo != null, ending, if (grid != null && incomingGrid != null) foldedTempoGap(grid.bpm, incomingGrid.bpm) else null,
        grid != null && incomingGrid != null && beatsSure(grid, incomingGrid), canSweep, clash)) {
        Transition.ECHO -> return echo!!.copy(phrase = phase != null, why = PlanWhy.ECHO)
        Transition.SWEEP -> return avoidVocals(plan, null, null, sungOut, sungIn).copy(sweep = true, why = PlanWhy.SWEEP)
        Transition.FADE -> return avoidVocals(plan, null, null, sungOut, sungIn).copy(why = PlanWhy.FADE)
        Transition.SHORT -> return avoidVocals(plan.copy(startMs = maxOf(plan.startMs, plan.endMs - SHORT_BLEND_MAX_MS)), null, null, sungOut, sungIn)
            .copy(why = PlanWhy.SHORT)
        else -> Unit
    }
    val aligned = alignToBeats(plan, grid, head?.beats, phase, most)?.copy(phrase = phase != null) ?: plan
    val sung = avoidVocals(aligned, grid?.takeIf { aligned.onBeat }, phase, sungOut, sungIn)
    return sung.copy(swap = grid?.let { swapOnDownbeat(sung, it, head?.beats) }, why = when {
        aligned.onBeat -> if (aligned.phrase) PlanWhy.ALIGNED_PHRASE else PlanWhy.ALIGNED
        head == null -> PlanWhy.NO_HEAD
        grid == null -> PlanWhy.NO_BEATS_OUT
        head.beats == null -> PlanWhy.NO_BEATS_IN
        !beatsSure(grid, head.beats) -> PlanWhy.UNSURE
        else -> PlanWhy.NO_DOWNBEAT_IN_REACH
    })
}

/**
 * Automix plan 2.4: the blend's length. A fade-out blends over its fade; a cold ending gets the shortest blend, ending
 * on its last block; otherwise the outro, but no longer than the incoming song's intro (from where it is entered) when
 * that is longer than 3 s, so the incoming body does not arrive under a long outro. Always 3 s to [mostMs] (12 s, or
 * 2.5's 6 s for keys that clash). [introMs] is null when the incoming song's start is not known.
 */
internal fun blendLengthMs(ending: Ending?, endMs: Long, outroMs: Long, introMs: Long?, mostMs: Long = SMART_MAX_BLEND_MS): Long = when (ending) {
    is Ending.FadeOut -> endMs - ending.startMs
    Ending.Cold -> SMART_MIN_BLEND_MS
    else -> if (introMs == null) outroMs else minOf(outroMs, maxOf(introMs, SMART_MIN_BLEND_MS))
}.coerceIn(SMART_MIN_BLEND_MS, mostMs)

/** Both songs' beats and downbeats are sure enough for stage 2 to move the blend onto them. */
private fun beatsSure(outgoing: BeatGrid, incoming: BeatGrid) =
    minOf(outgoing.confidence, incoming.confidence) >= BEAT_CONFIDENCE && minOf(outgoing.downbeatConfidence, incoming.downbeatConfidence) >= DOWNBEAT_CONFIDENCE

/** Stage 2 asks this much of both songs' beats and downbeats (engine report, section 5.4, DJ-assisted). */
// Automix plan 2.2: each gate where the owner's set (13 November, the model's Kotlin path after 1.1) has 90 % of the
// windows passing it right: beats right at 0.84 (0.35 passed 80 % right), downbeats at 0.58 (0.30 passed 82 %).
internal const val BEAT_CONFIDENCE = .84f
internal const val DOWNBEAT_CONFIDENCE = .58f
/** How far a downbeat may move the blend's start from where stage 1 put it. */
private const val BEAT_REACH_MS = 2_500L

/**
 * Automix stage 2, DJ-assisted: moves [plan]'s start onto the outgoing song's downbeat nearest to it, preferring a
 * phrase line ([phase], from [phrasePhase]), and lets the incoming song enter on its first downbeat at or after its
 * stage 1 entry. Both songs keep their speed; the downbeats meet as the blend begins. Null when either song's beats
 * are not sure enough, or no downbeat fits: then stage 1's timing stands.
 */
internal fun alignToBeats(plan: SmartPlan, outgoing: BeatGrid?, incoming: BeatGrid?, phase: Int? = null, mostMs: Long = SMART_MAX_BLEND_MS): SmartPlan? {
    outgoing ?: return null; incoming ?: return null
    if (!beatsSure(outgoing, incoming)) return null
    // Automix plan 1.10: two tempos apart drift by the gap's share of each beat, so the blend is no longer than it
    // takes them to drift a quarter beat (at least 3 s); the start moves later to fit.
    val gap = foldedTempoGap(outgoing.bpm, incoming.bpm)
    val longest = maxOf((outgoing.beatMs / 4 / maxOf(gap, MIN_TEMPO_GAP)).toLong(), SMART_MIN_BLEND_MS).coerceAtMost(mostMs)
    val wanted = maxOf(plan.startMs, plan.endMs - longest)
    val fits = outgoing.downbeatsMs.withIndex().filter { (_, ms) ->
        abs(ms - wanted) <= BEAT_REACH_MS && plan.endMs - ms in SMART_MIN_BLEND_MS..longest }
    if (fits.isEmpty()) return null
    // Report 1.2: the phrase test was `index % 4 == 0`, counted from wherever the analysed window happened to begin,
    // so it hit the song's real phrase lines about one time in four.
    val phrase = phase?.let { p -> fits.filter { (it.index - p).mod(PHRASE_BARS) == 0 }.minByOrNull { abs(it.value - wanted) } }
    val start = phrase?.value ?: fits.minBy { abs(it.value - wanted) }.value
    // 1.10: past 1.5 % the downbeats meet at the swap, the blend's middle, so they are half the drift apart at either end.
    val meet = if (gap > MEET_AT_SWAP_GAP) swapOnDownbeat(SmartPlan(start, plan.endMs, 0), outgoing, incoming)?.atMs else null
    val lead = (meet ?: start) - start
    val entry = incoming.downbeatsMs.firstOrNull { it - lead >= plan.incomingStartMs - 50 }?.let { it - lead } ?: return null
    if (entry - plan.incomingStartMs > SMART_MAX_INTRO_SKIP_MS) return null
    return SmartPlan(start, plan.endMs, entry.coerceAtLeast(0), onBeat = true)
}

/** Automix plan 1.10: the smallest tempo gap the blend's length is drawn from (a 0.5 % gap allows 50 beats). */
private const val MIN_TEMPO_GAP = .005
/** Automix plan 1.10: above this gap the two songs' downbeats meet at the swap instead of the start. */
internal const val MEET_AT_SWAP_GAP = .015

/** Report 2.3: bars to a phrase, and how sure the phase must be (its best score in standard deviations above the mean). */
internal const val PHRASE_BARS = 4
internal const val PHRASE_CONFIDENCE = 1.5f
/** Below this the downbeats themselves may be wrong, and a phrase counted from them with them (report 2.3). */
internal const val PHRASE_DOWNBEAT_CONFIDENCE = .58f

/**
 * Report 1.2 and 2.3: which of the outgoing song's downbeats (index mod [PHRASE_BARS]) start its four-bar phrases.
 * Each downbeat scores how much the music changes across it: the bass and the loudness, bar against bar before
 * (the report also weighs harmony and novelty, which Riff doesn't compute yet), plus a bonus for the outro's start and
 * the last downbeat before the sound ends, which are nearly always on phrase lines. The phase whose downbeats score
 * best wins when it stands out by [PHRASE_CONFIDENCE]; failing that, the phrase is counted back from the outro's start.
 * Null when the downbeats are unsure, or nothing anchors the count.
 */
internal fun phrasePhase(envelope: TrackEnvelope, grid: BeatGrid): Int? {
    val downbeats = grid.downbeatsMs
    if (grid.downbeatConfidence < PHRASE_DOWNBEAT_CONFIDENCE || downbeats.size < 2) return null
    val outro = envelope.outroStartMs()?.let { at -> downbeats.indices.minBy { abs(downbeats[it] - at) }.takeIf { abs(downbeats[it] - at) <= grid.beatMs * 2 } }
    val end = envelope.audibleEndMs()?.let { at -> downbeats.indexOfLast { it <= at } }?.takeIf { it >= 0 }
    if (downbeats.size >= PHRASE_BARS * 2) {
        val evidence = FloatArray(downbeats.size) { k ->
            val bar = if (k > 0) downbeats[k] - downbeats[k - 1] else downbeats[1] - downbeats[0]
            val at = downbeats[k]
            fun change(levels: FloatArray): Float {
                val before = envelope.meanDb(levels, at - bar, at) ?: return 0f
                val after = envelope.meanDb(levels, at, at + bar) ?: return 0f
                return abs(after - before)
            }
            .6f * change(envelope.lowDb) + .4f * change(envelope.loudnessDb)
        }
        val bonus = evidence.sorted()[evidence.size * 9 / 10]
        listOfNotNull(outro, end).forEach { evidence[it] += bonus }
        val scores = FloatArray(PHRASE_BARS) { p -> evidence.filterIndexed { k, _ -> k % PHRASE_BARS == p }.average().toFloat() }
        val mean = scores.average().toFloat()
        val spread = kotlin.math.sqrt(scores.map { (it - mean) * (it - mean) }.average()).toFloat()
        val best = scores.indices.maxBy { scores[it] }
        if (spread > 1e-3f && (scores[best] - mean) / spread >= PHRASE_CONFIDENCE) return best
    }
    return outro?.mod(PHRASE_BARS)
}

/** The mean power, in dB, of [levels] (one of this envelope's lanes) from [fromMs] to [toMs]; null outside the envelope. */
internal fun TrackEnvelope.meanDb(levels: FloatArray, fromMs: Long, toMs: Long): Float? {
    val from = ((fromMs - startMs) / ENVELOPE_BLOCK_MS).toInt(); val to = ((toMs - startMs) / ENVELOPE_BLOCK_MS).toInt()
    if (fromMs < startMs || to > levels.size || to <= from) return null
    var sum = 0.0
    for (i in from until to) sum += 10.0.pow(levels[i] / 10.0)
    return (10 * log10(sum / (to - from))).toFloat()
}

/** Report 1.3: the outgoing song's downbeats are this sure before the swap goes on one; both this sure, and it is hard. */
/** Automix plan 2.2: 0.58 as the other downbeat gates; a hard swap keeps 0.70 (91 % right), since fix 0.2 found its low-end hole. */
internal const val SWAP_DOWNBEAT_CONFIDENCE = .58f
internal const val HARD_SWAP_CONFIDENCE = .7f

/**
 * Report 1.3: the bass swap on the outgoing song's downbeat nearest the blend's midpoint, one beat long, instead of
 * 1 s at the exact midpoint; a hard swap when both songs' downbeats are sure. Null when they aren't sure enough.
 */
internal fun swapOnDownbeat(plan: SmartPlan, outgoing: BeatGrid, incoming: BeatGrid?): BassSwap? {
    if (outgoing.downbeatConfidence < SWAP_DOWNBEAT_CONFIDENCE) return null
    val beat = outgoing.beatMs.toLong()
    val middle = (plan.startMs + plan.endMs) / 2
    val at = outgoing.downbeatsMs.filter { it - beat >= plan.startMs && it + beat <= plan.endMs }.minByOrNull { abs(it - middle) } ?: return null
    val hard = minOf(outgoing.downbeatConfidence, incoming?.downbeatConfidence ?: 0f) >= HARD_SWAP_CONFIDENCE
    return BassSwap(at, if (hard) 0 else beat)
}

/** How much of the bass the incoming song carries at [atMs] of the outgoing song: 0 to 1, in amplitude. */
internal fun bassShare(atMs: Long, swap: BassSwap): Float =
    if (swap.lengthMs <= 0) (if (atMs >= swap.atMs) 1f else 0f)
    else ((atMs - (swap.atMs - swap.lengthMs / 2)).toFloat() / swap.lengthMs).coerceIn(0f, 1f)

/** How far one player's equalizer cuts the bass, and everything above it, in dB. */
internal data class Shelves(val lowCutDb: Float = 0f, val aboveCutDb: Float = 0f)

/** One player in a smart blend: its volume, and its shelves. */
internal data class DeckLevel(val volume: Float, val shelves: Shelves)

private val SWAP_FLOOR = 10.0.pow(BASS_SWAP_CUT_DB / 20.0).toFloat()

/**
 * Report 1.1: one song's player in a smart blend, where its body follows the equal-power fade ([body]) and its bass
 * the swap ([bass]), both as levels. The player plays at the louder of the two and its equalizer cuts the other part
 * down to its level. Before, the bass followed the fade too, and both songs' shelves met at −13 dB mid-swap: the low
 * end fell about 10 dB for half a second, and 3 dB either side of it.
 */
internal fun deckLevel(body: Float, bass: Float): DeckLevel {
    val volume = maxOf(body, bass)
    if (volume <= 0f) return DeckLevel(0f, Shelves())
    fun cut(part: Float) = (20 * log10(maxOf(part / volume, SWAP_FLOOR))).coerceIn(BASS_SWAP_CUT_DB, 0f) + 0f // + 0f: never −0 dB
    return DeckLevel(volume, Shelves(cut(bass), cut(body)))
}

/** Report 1.4: how many beats of a blend both songs may sing at once. */
internal const val VOCAL_CLASH_BEATS = 1.0
/** A lyric line without its own end lasts at most this long: an instrumental break between two lines isn't sung. */
internal const val LYRIC_LINE_MAX_MS = 10_000L
/** How far synced lyrics may be from the sound before they are taken to be for another edit of the song. */
internal const val LYRICS_SLACK_MS = 1_000L

/** Report 1.4: where a song is sung, from its synced lyric lines; instrumental gaps and untimed lines are left out. */
internal fun vocalSpans(lines: List<LyricLine>): List<LongRange> = lines.filter { !it.gap && it.startMs >= 0 && it.text.isNotBlank() }.map { line ->
    val end = if (line.knownEnd) line.untilMs else minOf(line.untilMs, line.startMs + LYRIC_LINE_MAX_MS)
    line.startMs..maxOf(line.startMs, end)
}

/** The outgoing song's lyrics end before its sound does: else they're for another edit (report 2.7). */
private fun lyricsFitTheEnd(spans: List<LongRange>, tail: TrackEnvelope): Boolean {
    val end = tail.audibleEndMs() ?: return false
    return spans.isNotEmpty() && spans.last().first <= end + LYRICS_SLACK_MS
}
/** The incoming song's lyrics start after its sound does. */
private fun lyricsFitTheStart(spans: List<LongRange>, head: TrackEnvelope): Boolean {
    val start = head.audibleStartMs() ?: return false
    return spans.isNotEmpty() && spans.first().first >= start - LYRICS_SLACK_MS
}

/**
 * Report 2.7: beats of [plan] in which both songs are audibly sung: the smaller of their two equal-power levels where
 * both sing, summed. A last line fading under an instrumental intro barely counts; two choruses on top of each other do.
 */
internal fun vocalOverlapBeats(plan: SmartPlan, outgoing: List<LongRange>, incoming: List<LongRange>, beatMs: Double): Double {
    val step = 50L
    var sum = 0.0
    var t = plan.startMs
    while (t < plan.endMs) {
        val x = (t - plan.startMs).toFloat() / plan.blendMs
        if (outgoing.any { t in it } && incoming.any { plan.incomingStartMs + t - plan.startMs in it }) {
            val (a, b) = crossfadeGains(x)
            sum += minOf(a, b) * step
        }
        t += step
    }
    return sum / beatMs
}

/**
 * Report 1.4: when both songs would sing over each other for more than [VOCAL_CLASH_BEATS], the blend starts elsewhere:
 * on another downbeat in reach (phrase lines first), or later, which shortens it. The first start that keeps the voices
 * apart is taken; when none does, the one with the least overlap. [grid] set: starts stay on its downbeats.
 */
private fun avoidVocals(plan: SmartPlan, grid: BeatGrid?, phase: Int?, outgoing: List<LongRange>?, incoming: List<LongRange>?): SmartPlan {
    outgoing ?: return plan; incoming ?: return plan
    val beat = grid?.beatMs ?: 500.0
    fun at(start: Long) = plan.copy(startMs = start).let { it.copy(vocalBeats = vocalOverlapBeats(it, outgoing, incoming, beat)) }
    val first = at(plan.startMs)
    if (first.vocalBeats!! <= VOCAL_CLASH_BEATS) return first
    fun fits(start: Long) = plan.endMs - start in SMART_MIN_BLEND_MS..SMART_MAX_BLEND_MS
    val starts = if (grid != null) {
        val near = grid.downbeatsMs.withIndex().filter { abs(it.value - plan.startMs) <= BEAT_REACH_MS && it.value != plan.startMs && fits(it.value) }
        val (lines, others) = near.partition { phase != null && (it.index - phase).mod(PHRASE_BARS) == 0 }
        lines.sortedBy { abs(it.value - plan.startMs) }.map { it.value } + others.sortedBy { abs(it.value - plan.startMs) }.map { it.value } +
            grid.downbeatsMs.filter { it > plan.startMs + BEAT_REACH_MS && fits(it) }
    } else generateSequence(plan.startMs + 500) { it + 500 }.takeWhile { fits(it) }.toList()
    var best = first
    for (start in starts) {
        val candidate = at(start)
        if (candidate.vocalBeats!! <= VOCAL_CLASH_BEATS) return candidate
        if (candidate.vocalBeats < best.vocalBeats!!) best = candidate
    }
    return best
}

/** Report 1.5: tempos further apart than this, after folding half and double time, don't blend. */
internal const val ECHO_TEMPO_GAP = .08
/** How long the echoes ring after the outgoing song stops: at a feedback of 0.55, about 30 dB down at 128 BPM. */
internal const val ECHO_RING_MS = 3_000L

/**
 * Report 3.1: how far apart two tempos are, after folding a third, half, two-thirds, three-halves, double and triple time
 * (Automix plan 1.1 added the thirds; it is also the light tracker's comparison, which had its own copy).
 */
internal fun foldedTempoGap(outgoingBpm: Double, incomingBpm: Double): Double =
    listOf(1.0 / 3, .5, 2.0 / 3, 1.0, 1.5, 2.0, 3.0).minOf { abs(incomingBpm / (outgoingBpm * it) - 1) }

/**
 * Report 1.5 and the worked example in 4.5: when the two tempos can't be matched (more than [ECHO_TEMPO_GAP] apart),
 * the outgoing song is cut on one of its phrase downbeats, nearest where stage 1's blend would cross, and echoes out
 * (one beat of delay) while the incoming song starts on its own downbeat at the cut. The cut avoids a sung line, since
 * an echoed half-word sounds like a glitch. Null when the tempos are close enough to blend, or either song's beats are
 * unsure.
 */
private fun echoOut(plan: SmartPlan, outgoing: TrackEnvelope, incoming: BeatGrid?, phase: Int?, vocals: List<LongRange>?): SmartPlan? {
    val grid = outgoing.beats ?: return null; incoming ?: return null
    if (minOf(grid.confidence, incoming.confidence) < BEAT_CONFIDENCE || grid.downbeatConfidence < PHRASE_DOWNBEAT_CONFIDENCE) return null
    if (foldedTempoGap(grid.bpm, incoming.bpm) <= ECHO_TEMPO_GAP) return null
    val beat = grid.beatMs.toLong(); val bar = beat * 4
    val end = outgoing.audibleEndMs() ?: return null
    val middle = (plan.startMs + plan.endMs) / 2
    val cuts = grid.downbeatsMs.withIndex().filter { (k, at) ->
        (phase == null || (k - phase).mod(PHRASE_BARS) == 0) && at - bar >= outgoing.startMs && at <= end && at + ECHO_RING_MS <= outgoing.durationMs }
        .sortedBy { abs(it.value - middle) }.map { it.value }
    val cut = cuts.firstOrNull { at -> vocals?.none { at in it } != false } ?: cuts.firstOrNull() ?: return null
    val entry = if (incoming.downbeatConfidence >= DOWNBEAT_CONFIDENCE) incoming.downbeatsMs.firstOrNull { it >= plan.incomingStartMs - 50 }
        ?.takeIf { it - plan.incomingStartMs <= SMART_MAX_INTRO_SKIP_MS } ?: plan.incomingStartMs else plan.incomingStartMs
    // The incoming song plays muted for at most a bar before the cut, so its downbeat [entry] lands at [cut].
    val preRoll = minOf(bar, entry)
    return SmartPlan(cut - preRoll, cut + ECHO_RING_MS, entry - preRoll, onBeat = true, echo = EchoOut(cut, beat, cut - bar))
}

/** Report 6.3: how far the predicted trim may turn the blend down or up, and how smooth it is. */
internal const val TRIM_DOWN_DB = -3f
/** Automix plan 1.2: +1 dB until heard, as the booster's limiter may pump on a larger lift. */
internal const val TRIM_UP_DB = 1f
private const val TRIM_SMOOTH_BLOCKS = 10

/**
 * Report 1.6 and 6.3: the blend's level, predicted from both songs' envelopes and the gains it plays, against each
 * song's own level at that moment crossed over in dB by the blend's progress. The difference is the trim, between
 * [TRIM_DOWN_DB] and [TRIM_UP_DB], smoothed over a second either way (the plan is known ahead, so the smoothing doesn't
 * lag). It takes away what summing two songs adds and leaves the songs' own dynamics alone: owner, 13 November 2026,
 * after the set's evaluation (Automix plan 1.2's log) found that the earlier target, a straight line from the outgoing
 * song's level at the start to the incoming one's at the end, lifted outros that fade by design. Null without both songs.
 */
internal fun loudnessTrim(plan: SmartPlan, outgoing: TrackEnvelope, incoming: TrackEnvelope?, outgoingGainDb: Float, incomingGainDb: Float,
    /** Automix plan 1.2: the gains the blend is played with; before, equal power whatever played. */
    gains: GainLaw = ::plainGains): FloatArray? {
    incoming ?: return null
    val blocks = (plan.blendMs / ENVELOPE_BLOCK_MS).toInt()
    if (blocks < 2) return null
    // Short-term loudness (3 s), or momentary (400 ms) for a blend too short for it (report 6.3).
    val reach = if (plan.blendMs < 4_000) 2 else 15
    // Automix plan 1.2: loudness as heard (K-weighted) when both songs have it, else both unweighted.
    val weighted = outgoing.kDb?.size == outgoing.loudnessDb.size && incoming.kDb?.size == incoming.loudnessDb.size
    fun level(envelope: TrackEnvelope, atMs: Long, gainDb: Float): Float? {
        val lane = if (weighted) envelope.kDb!! else envelope.loudnessDb
        val block = ((atMs - envelope.startMs) / ENVELOPE_BLOCK_MS).toInt()
        if (block < 0 || block >= lane.size) return null
        val from = (block - reach).coerceAtLeast(0); val to = (block + reach + 1).coerceAtMost(lane.size)
        var sum = 0.0
        for (i in from until to) sum += 10.0.pow(maxOf(lane[i], -70f) / 10.0)
        return (10 * log10(sum / (to - from))).toFloat() + gainDb
    }
    val a = FloatArray(blocks) { level(outgoing, plan.startMs + it * ENVELOPE_BLOCK_MS, outgoingGainDb) ?: return null }
    val b = FloatArray(blocks) { level(incoming, plan.incomingStartMs + it * ENVELOPE_BLOCK_MS, incomingGainDb) ?: return null }
    val raw = FloatArray(blocks) { i ->
        val x = i.toFloat() / (blocks - 1)
        val (ga, gb) = gains(x, plan.startMs + i * ENVELOPE_BLOCK_MS)
        val mix = 10 * log10(ga * ga * 10.0.pow(a[i] / 10.0) + gb * gb * 10.0.pow(b[i] / 10.0) + 1e-12).toFloat()
        val target = a[i] * (1 - x) + b[i] * x
        (target - mix).coerceIn(TRIM_DOWN_DB, TRIM_UP_DB)
    }
    return FloatArray(blocks) { i ->
        val from = (i - TRIM_SMOOTH_BLOCKS / 2).coerceAtLeast(0); val to = (i + TRIM_SMOOTH_BLOCKS / 2 + 1).coerceAtMost(blocks)
        // The ends stay at 0, so the trim comes in and goes out with the blend.
        val taper = minOf(1f, i.toFloat() / TRIM_SMOOTH_BLOCKS, (blocks - 1 - i).toFloat() / TRIM_SMOOTH_BLOCKS)
        (raw.slice(from until to).average().toFloat() * taper) + 0f
    }
}

/** A smart blend: [plan] when the outgoing song's end could be read, else only the bass swap on the plain timing. */
internal class SmartBlend(val plan: SmartPlan?)

/**
 * Automix plan 1.4: the last plan with the inputs it was made from. The crossfade's monitor asks for the plan five times
 * a second until the blend is prepared; it is planned again only when an input changed. [inputs] compares the songs'
 * analyses by identity (TrackEnvelope has no equals), so a re-read analysis counts as a change.
 */
internal class PlanMemo {
    private var inputs: Any? = null
    private var plan: SmartPlan? = null
    /** How many times the planner ran, for tests. */
    var runs = 0; private set
    fun plan(inputs: Any, compute: () -> SmartPlan?): SmartPlan? {
        if (inputs == this.inputs) return plan
        this.inputs = inputs; runs++
        return compute().also { plan = it }
    }
}

/** The last smart blend that played, for the stats panel. */
internal data class AutomixNote(val mode: BlendMode, val blendMs: Long, val onBeat: Boolean)

/** Classical music blends plainly (plan, Feature 20): its quiet ends and long builds are the music, not padding. */
internal fun classicalGenres(genres: List<String>): Boolean =
    genres.any { it.contains("classical", ignoreCase = true) || it.equals("opera", ignoreCase = true) }

/** The artist names in a song's artist line ("A, B & C"), as Encore keeps genres for each. */
internal fun artistNames(line: String?): List<String> =
    line.orEmpty().split(", ", " & ", " x ", " feat. ", " ft. ").map(String::trim).filter(String::isNotEmpty)

/** Apple leaves an album played in order alone: consecutive tracks of the same album blend plainly. */
internal fun albumInOrder(outgoingAlbum: String?, outgoingTrack: Int?, incomingAlbum: String?, incomingTrack: Int?): Boolean =
    !outgoingAlbum.isNullOrBlank() && outgoingAlbum == incomingAlbum && outgoingTrack != null && incomingTrack == outgoingTrack + 1
