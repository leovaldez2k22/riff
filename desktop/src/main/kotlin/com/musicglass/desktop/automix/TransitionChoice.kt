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
