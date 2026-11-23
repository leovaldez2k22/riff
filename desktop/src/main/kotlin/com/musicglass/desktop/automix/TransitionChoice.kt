package com.musicglass.desktop.automix

/*
 * Automix plan 2.3: which kind of transition a pair of songs gets, as one small table instead of tests spread through
 * the planner. Ported from Android 0.40.0 settled Automix overhaul.
 */

/** 2.3: the kinds of transition the planner chooses between; SWEEP is 3.3's filter sweep. */
internal enum class Transition { SMART, FADE, BEAT, SHORT, ECHO, SWEEP }

/** 2.3: a short loudness blend, for tempos too far apart to align, is at most this long. */
internal const val SHORT_BLEND_MAX_MS = 5_000L

/**
 * 2.3's table. [onBeat]: Automix (beats are read); [echoFits]: echo-out finds a cut; [ending]: 2.4's reading of the
 * outgoing song's end; [tempoGap]: the folded gap between the two grids, null without both; [beatsSure]: both grids
 * pass 2.2's gates; [canSweep]: 3.3 filter sweep enabled; [keysClash]: 2.5 clashing keys.
 */
internal fun chooseTransition(
    onBeat: Boolean,
    echoFits: Boolean,
    ending: Ending?,
    tempoGap: Double?,
    beatsSure: Boolean,
    canSweep: Boolean = false,
    keysClash: Boolean = false,
): Transition = when {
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
