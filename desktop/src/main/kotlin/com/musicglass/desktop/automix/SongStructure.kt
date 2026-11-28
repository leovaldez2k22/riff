package com.musicglass.desktop.automix

import kotlin.math.abs

/*
 * Automix plan 2.8 (AM-07, AM-08): a whole song's structure, read in the background from a download with the beat
 * model over the whole song, and kept per song (`<id>:song`, its own store and version). Ported from Android 0.40.0.
 */

/** 2.8: a section boundary, at a downbeat: [score] 0 to 1 (novelty, more on phrase lines); [changeDb] the level after it less before. */
internal class SongCue(val atMs: Long, val score: Float, val changeDb: Float)

/**
 * 2.8: what the whole song was read as. [phraseLinesMs]: the downbeats that start its eight-bar phrases;
 * [longLinesMs]: sixteen-bar ones; [cues]: up to eight, by time; [outroStartMs]: last boundary the song falls from and
 * stays below; [entryMs]: first it rises at, early on. [durationMs] ties the record to the file it was read from.
 */
internal class SongStructure(
    val durationMs: Long,
    val bpm: Double,
    val phraseLinesMs: LongArray,
    val longLinesMs: LongArray,
    val cues: List<SongCue>,
    val outroStartMs: Long?,
    val entryMs: Long?,
) {
    companion object {
        /** A song read without a structure (no sure beats): kept, so the job does not read it again. */
        fun none(durationMs: Long) = SongStructure(durationMs, 0.0, LongArray(0), LongArray(0), emptyList(), null, null)
    }
}

/** 2.8: a structure is used only for the file it was read from: within this of the window's length. */
internal const val SONG_LENGTH_SLACK_MS = 2_000L

private fun SongStructure.fits(window: TrackEnvelope) = abs(durationMs - window.durationMs) <= SONG_LENGTH_SLACK_MS

/**
 * 2.8: the outgoing song's outro start from its whole structure, when it lies in [tail] and leaves at least the
 * shortest blend before [endMs]; null otherwise (the window's own reading stands).
 */
internal fun songOutroMs(song: SongStructure?, tail: TrackEnvelope, endMs: Long): Long? =
    song?.takeIf { it.fits(tail) }?.outroStartMs?.takeIf { it >= tail.startMs && it <= endMs - SMART_MIN_BLEND_MS }

/** 2.8: where the incoming song is first worth mixing into, from its whole structure, when [head] covers it. */
internal fun songEntryMs(song: SongStructure?, head: TrackEnvelope): Long? =
    song?.takeIf { it.fits(head) }?.entryMs?.takeIf { it > 0 && it < head.startMs + head.loudnessDb.size * ENVELOPE_BLOCK_MS }

/**
 * 2.8: the four-bar phase of [grid] (the tail's downbeats, index mod [PHRASE_BARS]) from the whole song's eight-bar
 * phrase lines: the latest line that matches one of the tail's downbeats within a quarter of a beat.
 */
internal fun songPhrasePhase(song: SongStructure?, tail: TrackEnvelope, grid: BeatGrid): Int? {
    song?.takeIf { it.fits(tail) && it.phraseLinesMs.isNotEmpty() } ?: return null
    val reach = grid.beatMs / 4
    for (line in song.phraseLinesMs.reversed()) {
        val k = grid.downbeatsMs.indices.minByOrNull { abs(grid.downbeatsMs[it] - line) } ?: return null
        if (abs(grid.downbeatsMs[k] - line) <= reach) return k.mod(PHRASE_BARS)
    }
    return null
}
