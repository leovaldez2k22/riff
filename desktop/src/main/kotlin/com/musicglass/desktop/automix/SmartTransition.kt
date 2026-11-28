package com.musicglass.desktop.automix

import com.musicglass.desktop.LyricLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow

/*
 * Automix planner (ported from Android 0.40.0 settled Automix overhaul, Phases 1–4): envelope loudness & ending
 * analysis, beat/phrase alignment, vocal-clash avoidance, echo-out, key-clash cap, whole-song structure hooks,
 * K-weighted loudness trim, and blend peaks for headroom.
 */

internal const val ENVELOPE_BLOCK_MS = 100
internal const val AUDIBLE_DBFS = SILENCE_DBFS.toFloat()
private val OUTRO_BELOW_DB = (20 * log10(.6)).toFloat()
private val INTRO_REACHES_DB = (20 * log10(.8)).toFloat()
internal const val SMART_MIN_BLEND_MS = 3_000L
internal const val SMART_MAX_BLEND_MS = 12_000L
internal const val SMART_FALLBACK_BLEND_MS = 6_000L
internal const val SMART_MAX_INTRO_SKIP_MS = 8_000L
internal const val BASS_SWAP_CUT_DB = -26f
internal const val BASS_SWAP_MS = 1_000L

/**
 * A stretch of a song as loudness per [ENVELOPE_BLOCK_MS] block, from [startMs] into the song.
 */
internal class TrackEnvelope(
    val startMs: Long,
    val loudnessDb: FloatArray,
    val lowDb: FloatArray,
    val durationMs: Long,
    val beats: BeatGrid? = null,
    val kDb: FloatArray? = null,
    val key: KeyGuess? = null,
    val vocalDb: FloatArray? = null,
    val peakDb: FloatArray? = null,
) {
    val endMs: Long get() = startMs + loudnessDb.size.toLong() * ENVELOPE_BLOCK_MS
    private fun timeOf(block: Int) = startMs + block.toLong() * ENVELOPE_BLOCK_MS

    val bodyDb: Float? get() = loudnessDb.filter { it > AUDIBLE_DBFS }.sorted().let { if (it.size < 10) null else it[it.size * 3 / 4] }
    fun audibleStartMs(): Long? = loudnessDb.indexOfFirst { it > AUDIBLE_DBFS }.takeIf { it >= 0 }?.let(::timeOf)
    fun audibleEndMs(): Long? = loudnessDb.indexOfLast { it > AUDIBLE_DBFS }.takeIf { it >= 0 }?.let { minOf(timeOf(it + 1) + 300, durationMs) }

    /** Automix plan 2.4: how the song ends, from its last audible 10 s. */
    fun ending(): Ending? {
        audibleEndMs() ?: return null
        val body = bodyDb ?: return null
        val last = loudnessDb.indexOfLast { it > AUDIBLE_DBFS }.takeIf { it >= 0 } ?: return null
        var fadeBlocks = 0
        for (blocks in (FADE_MAX_MS / ENVELOPE_BLOCK_MS).toInt() downTo (FADE_MIN_MS / ENVELOPE_BLOCK_MS).toInt()) {
            val from = last + 1 - blocks
            if (from < 0) continue
            if (slopeDbPerS(from, last + 1) <= FADE_DB_PER_S) { fadeBlocks = blocks; break }
        }
        if (fadeBlocks > 0) {
            val fitted = last + 1 - fadeBlocks
            val stood = maxOf(loudnessDb.indexOfLast { it >= body - 1.5f } + 1, fitted)
            if ((last + 1 - stood).toLong() * ENVELOPE_BLOCK_MS >= FADE_MIN_MS) return Ending.FadeOut(timeOf(stood))
        }
        val loud = loudnessDb.indexOfLast { it >= body + OUTRO_BELOW_DB }.takeIf { it >= 0 } ?: return Ending.Plain
        val stopMs = (last + 1 - loud).toLong() * ENVELOPE_BLOCK_MS
        val after = loudnessDb.getOrNull(last + 1) ?: AUDIBLE_DBFS
        return when {
            stopMs <= COLD_MS && loudnessDb[loud] - after >= COLD_DROP_DB -> Ending.Cold
            stopMs <= FADE_MIN_MS -> Ending.RingOut
            else -> Ending.Plain
        }
    }

    private fun slopeDbPerS(from: Int, to: Int): Double {
        val n = to - from; if (n < 2) return 0.0
        val meanX = (n - 1) / 2.0
        val meanY = (from until to).sumOf { maxOf(loudnessDb[it], AUDIBLE_DBFS).toDouble() } / n
        var sxy = 0.0; var sxx = 0.0
        for (k in 0 until n) { val dx = k - meanX; sxy += dx * (maxOf(loudnessDb[from + k], AUDIBLE_DBFS) - meanY); sxx += dx * dx }
        return sxy / sxx * (1_000.0 / ENVELOPE_BLOCK_MS)
    }

    /** Automix plan 2.4: how long the song takes from [fromMs] to reach its body; null without a build-up. */
    fun introLengthMs(fromMs: Long): Long? = introEndMs()?.let { (it - fromMs).coerceAtLeast(0) }

    fun outroStartMs(body: Float? = bodyDb): Long? {
        body ?: return null
        val last = loudnessDb.indexOfLast { it >= body + OUTRO_BELOW_DB }.takeIf { it >= 0 } ?: return null
        return timeOf(last + 1)
    }

    fun introEndMs(body: Float? = bodyDb): Long? {
        body ?: return null
        return loudnessDb.indexOfFirst { it >= body + INTRO_REACHES_DB }.takeIf { it >= 0 }?.let(::timeOf)
    }
}

/** Builds a [TrackEnvelope] from 16-bit PCM, fed in pieces as it is decoded. */
internal class EnvelopeBuilder(
    private val sampleRate: Int,
    private val channels: Int,
    private val startMs: Long,
    private val model: BeatLogits? = null,
    /** Automix plan 1.8: false where nothing reads the beats (Smart, silence skip): no onsets, no light tracker. */
    beats: Boolean = true,
    /** Automix plan 2.5: optional key reader for the window. */
    private val key: KeyReader? = null,
    /** Automix plan 2.6: optional vocal reader for the window. */
    private val vocals: VocalReader? = null,
) {
    private val blockFrames = (sampleRate * ENVELOPE_BLOCK_MS / 1_000).coerceAtLeast(1)
    private val lowCoefficient = (1 - exp(-2 * PI * 150 / sampleRate)).toFloat()
    private var low1 = 0f; private var low2 = 0f
    private var frames = 0; private var sum = 0.0; private var lowSum = 0.0
    private val loudness = ArrayList<Float>(); private val low = ArrayList<Float>()
    private val onsets = if (beats) OnsetBuilder(sampleRate, channels, startMs) else null
    private val kShelf = Array(channels) { KWeighting.shelf(sampleRate) }
    private val kHigh = Array(channels) { KWeighting.highPass(sampleRate) }
    private var kSum = 0.0; private val kLoudness = ArrayList<Float>()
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

    /** The model's beats when there is a model and it found a pulse, else stage 2's. */
    var modelUsed = false; private set

    fun build(durationMs: Long): TrackEnvelope {
        val base = TrackEnvelope(startMs, loudness.toFloatArray(), low.toFloatArray(), durationMs, null, kLoudness.toFloatArray())
        return TrackEnvelope(
            startMs, base.loudnessDb, base.lowDb, durationMs,
            beats()?.let { bassChecked(it, base) },
            base.kDb, key?.key(),
            vocals?.levelsDb()?.let { it.copyOf(base.loudnessDb.size) },
            peaks.toFloatArray(),
        )
    }

    private fun beats(): BeatGrid? {
        val learned = model?.let { m ->
            try { modelBeats(window.copyOf(windowSize), sampleRate, startMs, m) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { null }
        }
        modelUsed = learned != null
        return learned ?: onsets?.beats()
    }
}

/** Where a smart blend goes: outgoing blends from [startMs] to [endMs]; incoming enters at [incomingStartMs]. */
internal data class SmartPlan(
    val startMs: Long,
    val endMs: Long,
    val incomingStartMs: Long,
    val onBeat: Boolean = false,
    val swap: BassSwap? = null,
    val echo: EchoOut? = null,
    val trimDb: FloatArray? = null,
    val phrase: Boolean = false,
    val vocalBeats: Double? = null,
    val why: String = "",
    val peaks: BlendPeaks? = null,
    val sweep: Boolean = false,
) {
    val blendMs: Long get() = endMs - startMs
    fun trimAt(atMs: Long): Float = trimDb?.getOrNull(((atMs - startMs) / ENVELOPE_BLOCK_MS).toInt().takeIf { atMs >= startMs } ?: -1) ?: 0f
    fun trimsAt(atMs: Long): Pair<Float, Float> = echo?.let { 0f to echoEntryTrim(atMs, it) } ?: trimAt(atMs).let { it to it }
}

/** The bass passes from one song to the other over [lengthMs] centred on [atMs] of the outgoing song; 0 is a hard swap. */
internal data class BassSwap(val atMs: Long, val lengthMs: Long)

/** Plans a transition from [outgoing]'s analysed tail and [incoming]'s analysed head. Null when end cannot be read. */
internal fun planSmartTransition(
    outgoing: TrackEnvelope?,
    incoming: TrackEnvelope?,
    fallbackMs: Long = SMART_FALLBACK_BLEND_MS,
    incomingIsMusic: Boolean = true,
    onBeat: Boolean = true,
    outgoingVocals: List<LongRange>? = null,
    incomingVocals: List<LongRange>? = null,
    outgoingGainDb: Float = 0f,
    incomingGainDb: Float = 0f,
    shelved: Boolean = false,
    outgoingSong: SongStructure? = null,
    incomingSong: SongStructure? = null,
    sweeps: Boolean = SWEEPS_PLAYED,
): SmartPlan? {
    val stage = (if (outgoing != null && incoming != null && gaplessJoin(outgoing, incoming)) gaplessPlan(outgoing) else null)
        ?: planStages(outgoing, incoming, fallbackMs, incomingIsMusic, onBeat, outgoingVocals, incomingVocals, outgoingSong, incomingSong, shelved && sweeps)
        ?: return null
    val head = incoming?.takeIf { it.startMs < ENVELOPE_BLOCK_MS }
    val peaks = blendPeaks(stage, outgoing, head, outgoingGainDb, incomingGainDb)
    if (stage.echo != null) return stage.copy(peaks = peaks)
    return stage.copy(
        trimDb = loudnessTrim(stage, outgoing!!, head, outgoingGainDb, incomingGainDb, if (shelved) shelvedGains(stage) else ::plainGains),
        peaks = peaks,
    )
}

/** Automix plan 1.11: outgoing plays to its very end and incoming starts at once, with no gap of silence. */
internal fun gaplessJoin(tail: TrackEnvelope, head: TrackEnvelope, oneAlbum: Boolean = false): Boolean {
    val tailBody = tail.bodyDb ?: return false; val headBody = head.bodyDb ?: return false
    if (head.startMs != 0L || (head.audibleStartMs() ?: return false) > GAPLESS_SILENCE_MS) return false
    val end = minOf(tail.endMs, tail.durationMs)
    if (end < tail.durationMs - GAPLESS_SILENCE_MS || (tail.audibleEndMs() ?: return false) < tail.durationMs - GAPLESS_SILENCE_MS) return false
    if (oneAlbum) return true
    val last = tail.meanDb(tail.loudnessDb, end - GAPLESS_EDGE_MS, end) ?: return false
    val first = head.meanDb(head.loudnessDb, 0, GAPLESS_EDGE_MS) ?: return false
    return last >= tailBody + GAPLESS_BELOW_BODY_DB && first >= headBody + GAPLESS_BELOW_BODY_DB
}
internal const val GAPLESS_EDGE_MS = 300L
internal const val GAPLESS_BELOW_BODY_DB = -6f
internal const val GAPLESS_SILENCE_MS = 100L

/** Owner Q8: two continuous songs not of the same album blend over 3 s, to the end. */
internal fun gaplessPlan(tail: TrackEnvelope): SmartPlan {
    val end = tail.durationMs
    return SmartPlan(end - SMART_MIN_BLEND_MS, end, 0, why = PlanWhy.GAPLESS)
}

/** Automix plan 1.11: the same album, by its title. */
internal fun sameAlbum(outgoing: String?, incoming: String?): Boolean =
    !outgoing.isNullOrBlank() && outgoing.trim().equals(incoming?.trim(), ignoreCase = true)

internal typealias GainLaw = (progress: Float, atMs: Long) -> Pair<Float, Float>

@Suppress("UNUSED_PARAMETER")
internal fun plainGains(progress: Float, atMs: Long): Pair<Float, Float> = crossfadeGains(progress)

internal fun shelvedGains(plan: SmartPlan): GainLaw {
    val swap = plan.swap ?: BassSwap(plan.endMs - plan.blendMs / 2, BASS_SWAP_MS)
    return { progress, atMs ->
        val (a, b) = crossfadeGains(progress); val share = bassShare(atMs, swap)
        deckLevel(a, 1 - share).volume to deckLevel(b, share).volume
    }
}

/** Automix plan 1.9: why the blend is placed as it is, for diagnostics. */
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
    const val FADE = "fade"
    const val SHORT = "short"
    const val GAPLESS = "gapless"
    const val SWEEP = "sweep"
}

/** Automix plan 3.3: no filter sweep is played; owner's blind listens (19 Nov) preferred the plain blend. */
internal const val SWEEPS_PLAYED = false

private fun planStages(
    outgoing: TrackEnvelope?,
    incoming: TrackEnvelope?,
    fallbackMs: Long,
    incomingIsMusic: Boolean,
    onBeat: Boolean,
    outgoingVocals: List<LongRange>?,
    incomingVocals: List<LongRange>?,
    outgoingSong: SongStructure?,
    incomingSong: SongStructure?,
    canSweep: Boolean = false,
): SmartPlan? {
    outgoing ?: return null
    val end = outgoing.audibleEndMs() ?: return null
    val outro = songOutroMs(outgoingSong, outgoing, end) ?: outgoing.outroStartMs()
    val start = outro ?: (end - fallbackMs)
    val firstSound = incoming?.takeIf { it.startMs < ENVELOPE_BLOCK_MS }?.audibleStartMs() ?: 0L
    val built = incoming?.takeIf { incomingIsMusic && it.startMs < ENVELOPE_BLOCK_MS }?.let { songEntryMs(incomingSong, it) ?: it.introEndMs() }
    val entry = if (built != null && built - firstSound in 1..SMART_MAX_INTRO_SKIP_MS) maxOf(firstSound, built - 1_000) else firstSound
    val clash = keysClash(outgoing.key, incoming?.key)
    val most = if (clash) SMART_MAX_BLEND_MS / 2 else SMART_MAX_BLEND_MS
    val ending = outgoing.ending()
    val blend = blendLengthMs(
        ending, end, end - start,
        incoming?.takeIf { incomingIsMusic && it.startMs < ENVELOPE_BLOCK_MS }?.let { it.introLengthMs(entry) ?: 0L },
        most,
    )
    val plan = SmartPlan((end - blend).coerceAtLeast(0), end, entry.coerceAtLeast(0))
    val head = incoming?.takeIf { it.startMs < ENVELOPE_BLOCK_MS }
    val sungOut = outgoingVocals?.takeIf { lyricsFitTheEnd(it, outgoing) } ?: outgoing.sungSpans()
    val sungIn = incomingVocals?.takeIf { head != null && lyricsFitTheStart(it, head) } ?: head?.sungSpans()
    if (!onBeat) return avoidVocals(plan, null, null, sungOut, sungIn).copy(why = PlanWhy.SMART)
    val grid = outgoing.beats
    val phase = grid?.let { songPhrasePhase(outgoingSong, outgoing, it) ?: phrasePhase(outgoing, it) }
    val echo = echoOut(plan, outgoing, head?.beats, phase, sungOut)
    val incomingGrid = head?.beats
    when (chooseTransition(
        true, echo != null, ending,
        if (grid != null && incomingGrid != null) foldedTempoGap(grid.bpm, incomingGrid.bpm) else null,
        grid != null && incomingGrid != null && beatsSure(grid, incomingGrid),
        canSweep, clash,
    )) {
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

/** Automix plan 2.4: blend length from ending type, outro, incoming intro, and key-clash cap. */
internal fun blendLengthMs(ending: Ending?, endMs: Long, outroMs: Long, introMs: Long?, mostMs: Long = SMART_MAX_BLEND_MS): Long = when (ending) {
    is Ending.FadeOut -> endMs - ending.startMs
    Ending.Cold -> SMART_MIN_BLEND_MS
    else -> if (introMs == null) outroMs else minOf(outroMs, maxOf(introMs, SMART_MIN_BLEND_MS))
}.coerceIn(SMART_MIN_BLEND_MS, mostMs)

private fun beatsSure(outgoing: BeatGrid, incoming: BeatGrid) =
    minOf(outgoing.confidence, incoming.confidence) >= BEAT_CONFIDENCE && minOf(outgoing.downbeatConfidence, incoming.downbeatConfidence) >= DOWNBEAT_CONFIDENCE

/** Automix plan 2.2 settled confidence gates. */
internal const val BEAT_CONFIDENCE = .84f
internal const val DOWNBEAT_CONFIDENCE = .58f
private const val BEAT_REACH_MS = 2_500L

/** Automix stage 2 + 1.10 tempo-aware alignment onto downbeats. */
internal fun alignToBeats(plan: SmartPlan, outgoing: BeatGrid?, incoming: BeatGrid?, phase: Int? = null, mostMs: Long = SMART_MAX_BLEND_MS): SmartPlan? {
    outgoing ?: return null; incoming ?: return null
    if (!beatsSure(outgoing, incoming)) return null
    val gap = foldedTempoGap(outgoing.bpm, incoming.bpm)
    val longest = maxOf((outgoing.beatMs / 4 / maxOf(gap, MIN_TEMPO_GAP)).toLong(), SMART_MIN_BLEND_MS).coerceAtMost(mostMs)
    val wanted = maxOf(plan.startMs, plan.endMs - longest)
    val fits = outgoing.downbeatsMs.withIndex().filter { (_, ms) ->
        abs(ms - wanted) <= BEAT_REACH_MS && plan.endMs - ms in SMART_MIN_BLEND_MS..longest
    }
    if (fits.isEmpty()) return null
    val phrase = phase?.let { p -> fits.filter { (it.index - p).mod(PHRASE_BARS) == 0 }.minByOrNull { abs(it.value - wanted) } }
    val start = phrase?.value ?: fits.minBy { abs(it.value - wanted) }.value
    val meet = if (gap > MEET_AT_SWAP_GAP) swapOnDownbeat(SmartPlan(start, plan.endMs, 0), outgoing, incoming)?.atMs else null
    val lead = (meet ?: start) - start
    val entry = incoming.downbeatsMs.firstOrNull { it - lead >= plan.incomingStartMs - 50 }?.let { it - lead } ?: return null
    if (entry - plan.incomingStartMs > SMART_MAX_INTRO_SKIP_MS) return null
    return SmartPlan(start, plan.endMs, entry.coerceAtLeast(0), onBeat = true)
}

private const val MIN_TEMPO_GAP = .005
internal const val MEET_AT_SWAP_GAP = .015
internal const val PHRASE_BARS = 4
internal const val PHRASE_CONFIDENCE = 1.5f
internal const val PHRASE_DOWNBEAT_CONFIDENCE = .58f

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

internal fun TrackEnvelope.meanDb(levels: FloatArray, fromMs: Long, toMs: Long): Float? {
    val from = ((fromMs - startMs) / ENVELOPE_BLOCK_MS).toInt(); val to = ((toMs - startMs) / ENVELOPE_BLOCK_MS).toInt()
    if (fromMs < startMs || to > levels.size || to <= from) return null
    var sum = 0.0
    for (i in from until to) sum += 10.0.pow(levels[i] / 10.0)
    return (10 * log10(sum / (to - from))).toFloat()
}

internal const val SWAP_DOWNBEAT_CONFIDENCE = .58f
internal const val HARD_SWAP_CONFIDENCE = .7f

internal fun swapOnDownbeat(plan: SmartPlan, outgoing: BeatGrid, incoming: BeatGrid?): BassSwap? {
    if (outgoing.downbeatConfidence < SWAP_DOWNBEAT_CONFIDENCE) return null
    val beat = outgoing.beatMs.toLong()
    val middle = (plan.startMs + plan.endMs) / 2
    val at = outgoing.downbeatsMs.filter { it - beat >= plan.startMs && it + beat <= plan.endMs }.minByOrNull { abs(it - middle) } ?: return null
    val hard = minOf(outgoing.downbeatConfidence, incoming?.downbeatConfidence ?: 0f) >= HARD_SWAP_CONFIDENCE
    return BassSwap(at, if (hard) 0 else beat)
}

internal fun bassShare(atMs: Long, swap: BassSwap): Float =
    if (swap.lengthMs <= 0) (if (atMs >= swap.atMs) 1f else 0f)
    else ((atMs - (swap.atMs - swap.lengthMs / 2)).toFloat() / swap.lengthMs).coerceIn(0f, 1f)

internal data class Shelves(val lowCutDb: Float = 0f, val aboveCutDb: Float = 0f)
internal data class DeckLevel(val volume: Float, val shelves: Shelves)
private val SWAP_FLOOR = 10.0.pow(BASS_SWAP_CUT_DB / 20.0).toFloat()

internal fun deckLevel(body: Float, bass: Float): DeckLevel {
    val volume = maxOf(body, bass)
    if (volume <= 0f) return DeckLevel(0f, Shelves())
    fun cut(part: Float) = (20 * log10(maxOf(part / volume, SWAP_FLOOR))).coerceIn(BASS_SWAP_CUT_DB, 0f) + 0f
    return DeckLevel(volume, Shelves(cut(bass), cut(body)))
}

internal const val VOCAL_CLASH_BEATS = 1.0
internal const val LYRIC_LINE_MAX_MS = 10_000L
internal const val LYRICS_SLACK_MS = 1_000L

internal fun vocalSpans(lines: List<LyricLine>): List<LongRange> = lines.filter { !it.gap && it.startMs >= 0 && it.text.isNotBlank() }.map { line ->
    val end = if (line.knownEnd) line.untilMs else minOf(line.untilMs, line.startMs + LYRIC_LINE_MAX_MS)
    line.startMs..maxOf(line.startMs, end)
}

private fun lyricsFitTheEnd(spans: List<LongRange>, tail: TrackEnvelope): Boolean {
    val end = tail.audibleEndMs() ?: return false
    return spans.isNotEmpty() && spans.last().first <= end + LYRICS_SLACK_MS
}
private fun lyricsFitTheStart(spans: List<LongRange>, head: TrackEnvelope): Boolean {
    val start = head.audibleStartMs() ?: return false
    return spans.isNotEmpty() && spans.first().first >= start - LYRICS_SLACK_MS
}

internal fun vocalOverlapBeats(plan: SmartPlan, outgoing: List<LongRange>, incoming: List<LongRange>, beatMs: Double): Double {
    val step = 50L; var sum = 0.0; var t = plan.startMs
    while (t < plan.endMs) {
        val x = (t - plan.startMs).toFloat() / plan.blendMs
        if (outgoing.any { t in it } && incoming.any { plan.incomingStartMs + t - plan.startMs in it }) {
            val (a, b) = crossfadeGains(x); sum += minOf(a, b) * step
        }
        t += step
    }
    return sum / beatMs
}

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

internal const val ECHO_TEMPO_GAP = .08
internal const val ECHO_RING_MS = 3_000L

/** Automix plan 1.1: folds 1/3, 1/2, 2/3, 1, 3/2, 2, 3. */
internal fun foldedTempoGap(outgoingBpm: Double, incomingBpm: Double): Double =
    listOf(1.0 / 3, .5, 2.0 / 3, 1.0, 1.5, 2.0, 3.0).minOf { abs(incomingBpm / (outgoingBpm * it) - 1) }

private fun echoOut(plan: SmartPlan, outgoing: TrackEnvelope, incoming: BeatGrid?, phase: Int?, vocals: List<LongRange>?): SmartPlan? {
    val grid = outgoing.beats ?: return null; incoming ?: return null
    if (minOf(grid.confidence, incoming.confidence) < BEAT_CONFIDENCE || grid.downbeatConfidence < PHRASE_DOWNBEAT_CONFIDENCE) return null
    if (foldedTempoGap(grid.bpm, incoming.bpm) <= ECHO_TEMPO_GAP) return null
    val beat = grid.beatMs.toLong(); val bar = beat * 4
    val end = outgoing.audibleEndMs() ?: return null
    val middle = (plan.startMs + plan.endMs) / 2
    val cuts = grid.downbeatsMs.withIndex().filter { (k, at) ->
        (phase == null || (k - phase).mod(PHRASE_BARS) == 0) && at - bar >= outgoing.startMs && at <= end && at + ECHO_RING_MS <= outgoing.durationMs
    }.sortedBy { abs(it.value - middle) }.map { it.value }
    val cut = cuts.firstOrNull { at -> vocals?.none { at in it } != false } ?: cuts.firstOrNull() ?: return null
    val entry = if (incoming.downbeatConfidence >= DOWNBEAT_CONFIDENCE) incoming.downbeatsMs.firstOrNull { it >= plan.incomingStartMs - 50 }
        ?.takeIf { it - plan.incomingStartMs <= SMART_MAX_INTRO_SKIP_MS } ?: plan.incomingStartMs else plan.incomingStartMs
    val preRoll = minOf(bar, entry)
    return SmartPlan(cut - preRoll, cut + ECHO_RING_MS, entry - preRoll, onBeat = true, echo = EchoOut(cut, beat, cut - bar))
}

internal const val TRIM_DOWN_DB = -3f
internal const val TRIM_UP_DB = 1f
private const val TRIM_SMOOTH_BLOCKS = 10

/** Automix plan 1.2: K-weighted predicted loudness trim against each song's own dynamic target. */
internal fun loudnessTrim(
    plan: SmartPlan,
    outgoing: TrackEnvelope,
    incoming: TrackEnvelope?,
    outgoingGainDb: Float,
    incomingGainDb: Float,
    gains: GainLaw = ::plainGains,
): FloatArray? {
    incoming ?: return null
    val blocks = (plan.blendMs / ENVELOPE_BLOCK_MS).toInt()
    if (blocks < 2) return null
    val reach = if (plan.blendMs < 4_000) 2 else 15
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
        val taper = minOf(1f, i.toFloat() / TRIM_SMOOTH_BLOCKS, (blocks - 1 - i).toFloat() / TRIM_SMOOTH_BLOCKS)
        (raw.slice(from until to).average().toFloat() * taper) + 0f
    }
}

internal class SmartBlend(val plan: SmartPlan?)

/** Automix plan 1.4: memoises the last plan against its input tuple so repeated polls avoid replanning. */
internal class PlanMemo {
    private var inputs: Any? = null
    private var plan: SmartPlan? = null
    var runs = 0; private set
    fun plan(inputs: Any, compute: () -> SmartPlan?): SmartPlan? {
        if (inputs == this.inputs) return plan
        this.inputs = inputs; runs++
        return compute().also { plan = it }
    }
}

internal data class AutomixNote(val mode: BlendMode, val blendMs: Long, val onBeat: Boolean)

internal fun classicalGenres(genres: List<String>): Boolean =
    genres.any { it.contains("classical", ignoreCase = true) || it.equals("opera", ignoreCase = true) }

internal fun artistNames(line: String?): List<String> =
    line.orEmpty().split(", ", " & ", " x ", " feat. ", " ft. ").map(String::trim).filter(String::isNotEmpty)

internal fun albumInOrder(outgoingAlbum: String?, outgoingTrack: Int?, incomingAlbum: String?, incomingTrack: Int?): Boolean =
    !outgoingAlbum.isNullOrBlank() && outgoingAlbum == incomingAlbum && outgoingTrack != null && incomingTrack == outgoingTrack + 1
