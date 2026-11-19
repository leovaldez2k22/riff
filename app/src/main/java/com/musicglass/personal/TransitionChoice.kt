package com.musicglass.personal

/*
 * Automix plan 2.3: which kind of transition a pair of songs gets, as one small table instead of tests spread through
 * the planner. The plan's first table, tuned by the owner's word: echo-outs keep today's rule (a tempo gap over 8 %,
 * both grids sure, a phrase-line cut that fits) until the owner's blind listen (section 9 Q1) says how to narrow them,
 * so they come first; then a fade-out is blended over its fade without beat work; unsure beats get Smart's blend;
 * tempos within 8 % a beat blend (1.10 shortens it with the gap; a cold ending's is 2.4's short one, on a downbeat);
 * further apart, a short loudness blend with no alignment. Riff (no beats) has only the rows that need none, which
 * 2.4's lengths already give. Gapless joins, albums in order and classical music are decided before the planner.
 */

/** 2.3: the kinds of transition the planner chooses between; SWEEP is 3.3's filter sweep (Riff+). */
internal enum class Transition { SMART, FADE, BEAT, SHORT, ECHO, SWEEP }

/** 2.3: a short loudness blend, for tempos too far apart to align, is at most this long. */
internal const val SHORT_BLEND_MAX_MS = 5_000L

/**
 * 2.3's table. [onBeat]: Automix (beats are read); [echoFits]: today's echo-out finds a cut; [ending]: 2.4's reading of
 * the outgoing song's end; [tempoGap]: the folded gap between the two grids, null without both; [beatsSure]: both
 * grids pass 2.2's gates. Automix plan 3.3: [canSweep], the edition has the filter sweep (Riff+); it takes the pairs
 * whose keys clash ([keysClash], 2.5) and those without usable beats, after the echo-out and the fade.
 */
internal fun chooseTransition(onBeat: Boolean, echoFits: Boolean, ending: Ending?, tempoGap: Double?, beatsSure: Boolean,
    canSweep: Boolean = false, keysClash: Boolean = false): Transition = when {
    !onBeat -> Transition.SMART
    echoFits -> Transition.ECHO
    ending is Ending.FadeOut -> Transition.FADE
    canSweep && (keysClash || !beatsSure || tempoGap == null) -> Transition.SWEEP
    !beatsSure || tempoGap == null -> Transition.SMART
    tempoGap <= ECHO_TEMPO_GAP -> Transition.BEAT
    else -> Transition.SHORT
}

/**
 * 2.3's narrower echo row, measured and not yet applied (owner's Q1: listen first): the outgoing song is loud at the
 * cut (the bar before it within 3 dB of its body) and percussive there (its low band swings 6 dB or more within each
 * beat, on average over that bar).
 */
internal fun echoLoudAndPercussive(outgoing: TrackEnvelope, cutMs: Long): Boolean {
    val grid = outgoing.beats ?: return false
    val body = outgoing.bodyDb ?: return false
    val bar = grid.beatMs.toLong() * 4
    val level = outgoing.meanDb(outgoing.loudnessDb, cutMs - bar, cutMs) ?: return false
    val beats = grid.beatsMs.filter { it >= cutMs - bar && it < cutMs }
    if (beats.isEmpty()) return false
    val swing = beats.map { at ->
        val from = ((at - outgoing.startMs) / ENVELOPE_BLOCK_MS).toInt().coerceAtLeast(0)
        val to = ((at + grid.beatMs.toLong() - outgoing.startMs) / ENVELOPE_BLOCK_MS).toInt().coerceAtMost(outgoing.lowDb.size)
        if (to - from < 2) 0f else outgoing.lowDb.slice(from until to).let { it.max() - it.min() }
    }.average()
    return level >= body - 3f && swing >= 6.0
}
