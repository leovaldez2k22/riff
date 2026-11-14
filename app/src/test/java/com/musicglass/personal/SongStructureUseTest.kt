package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Automix plan 2.8: how the planner uses a whole song's structure, where Riff+ has read one. */
class SongStructureUseTest {
    private fun envelope(startMs: Long, durationMs: Long, vararg runs: Pair<Float, Int>): TrackEnvelope {
        val levels = runs.flatMap { (db, blocks) -> List(blocks) { db } }.toFloatArray()
        return TrackEnvelope(startMs, levels, FloatArray(levels.size) { levels[it] - 6f }, durationMs)
    }
    private fun structure(durationMs: Long, outro: Long? = null, entry: Long? = null, lines: LongArray = LongArray(0)) =
        SongStructure(durationMs, 120.0, lines, LongArray(0), emptyList(), outro, entry)

    // A 10 s outro at -20 dB under a -10 dB body, then silence: the window reads the outro from 189 s.
    private val tail = envelope(155_000, 200_000, -10f to 340, -20f to 100, -80f to 10)
    private val longIntro = envelope(0, 180_000, -30f to 120, -10f to 180)

    @Test fun theWholeSongsOutroMovesTheBlend() {
        val window = planSmartTransition(tail, longIntro, onBeat = false)!!
        val whole = planSmartTransition(tail, longIntro, onBeat = false, outgoingSong = structure(200_000, outro = 193_000))!!
        assertTrue("the window's outro: ${window.startMs}", window.startMs < 190_000)
        assertEquals(193_000L, whole.startMs)
        assertEquals(window.endMs, whole.endMs)
    }

    @Test fun aStructureOfAnotherFileOrOutsideTheWindowIsIgnored() {
        val window = planSmartTransition(tail, longIntro, onBeat = false)!!
        assertEquals(window.startMs, planSmartTransition(tail, longIntro, onBeat = false, outgoingSong = structure(190_000, outro = 193_000))!!.startMs)
        assertNull("before the window", songOutroMs(structure(200_000, outro = 120_000), tail, 199_000))
        assertNull("too near the end for a blend", songOutroMs(structure(200_000, outro = 197_500), tail, 199_000))
    }

    @Test fun theWholeSongsEntryIsUsedInTheHead() {
        val head = envelope(0, 180_000, -30f to 40, -10f to 260)
        assertEquals(6_000L, songEntryMs(structure(180_000, entry = 6_000), head))
        assertNull("past the head", songEntryMs(structure(180_000, entry = 40_000), head))
        val plain = planSmartTransition(tail, head, onBeat = false)!!
        val whole = planSmartTransition(tail, head, onBeat = false, incomingSong = structure(180_000, entry = 6_000))!!
        assertEquals("entered a second before the window's own build", 3_000L, plain.incomingStartMs)
        assertEquals("entered a second before the song's", 5_000L, whole.incomingStartMs)
    }

    @Test fun eightBarLinesSetTheFourBarPhase() {
        val grid = BeatGrid(120.0, LongArray(80) { 160_000L + it * 500 }, LongArray(20) { 160_000L + it * 2_000 }, .9f, .9f)
        assertEquals("a line at the tail's sixth downbeat", 1, songPhrasePhase(structure(200_000, lines = longArrayOf(100_000, 170_000)), tail, grid))
        assertEquals("the latest line wins", 2, songPhrasePhase(structure(200_000, lines = longArrayOf(170_000, 180_000)), tail, grid))
        assertNull("no line on the grid", songPhrasePhase(structure(200_000, lines = longArrayOf(171_000)), tail, grid))
        assertNull("none", songPhrasePhase(null, tail, grid))
    }
}
