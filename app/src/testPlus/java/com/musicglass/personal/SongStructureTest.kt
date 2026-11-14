package com.musicglass.personal

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Automix plan 2.8: whole-song structure, on synthetic songs built from repeated bars (plan 7.2). */
class SongStructureTest {
    private val rate = 22_050
    private val barMs = 2_000L // 120 BPM, four beats

    private class Section(val bars: Int, val notesHz: DoubleArray, val level: Double, val kick: Boolean)

    private val cMajor = doubleArrayOf(261.63, 329.63, 392.0)
    private val aMinor = doubleArrayOf(220.0, 261.63, 329.63)
    private val fMajor = doubleArrayOf(174.61, 220.0, 261.63)

    /** The song as the reader sees it: its envelope with a sure grid on the true bars, and its chroma frames. */
    private fun song(vararg sections: Section): Pair<TrackEnvelope, ChromaFrames> {
        val bars = sections.sumOf { it.bars }
        val durationMs = bars * barMs
        val frames = (rate * durationMs / 1_000).toInt()
        val pcm = ShortArray(frames * 2)
        var bar = 0; var at = 0
        for (s in sections) {
            val end = ((bar + s.bars) * barMs * rate / 1_000).toInt()
            while (at < end) {
                val t = at.toDouble() / rate
                var x = s.notesHz.sumOf { sin(2 * PI * it * t) } * s.level / s.notesHz.size
                if (s.kick) { val sinceBeat = t % .5; x += .3 * exp(-sinceBeat * 30) * sin(2 * PI * 60 * sinceBeat) }
                val v = (x * 32767).toInt().coerceIn(-32768, 32767).toShort()
                pcm[at * 2] = v; pcm[at * 2 + 1] = v; at++
            }
            bar += s.bars
        }
        val chroma = ArrayList<DoubleArray?>()
        val builder = EnvelopeBuilder(rate, 2, 0, beats = false)
        val notes = ChromaBuilder(rate, 2) { _, c -> chroma += c }
        builder.add(pcm); notes.add(pcm)
        val e = builder.build(durationMs)
        val beats = LongArray(bars * 4) { it * 500L }
        val grid = BeatGrid(120.0, beats, LongArray(bars) { it * barMs }, .95f, .9f)
        return TrackEnvelope(e.startMs, e.loudnessDb, e.lowDb, e.durationMs, grid, e.kDb) to ChromaFrames(0, chroma)
    }

    private fun near(cues: List<SongCue>, atMs: Long) = cues.any { abs(it.atMs - atMs) <= barMs }

    @Test fun sectionsGiveCuesPhrasesTheOutroAndTheEntry() {
        val (envelope, chroma) = song(Section(8, cMajor, .03, false), Section(16, aMinor, .1, true), Section(16, fMajor, .2, true),
            Section(16, aMinor, .1, true), Section(16, fMajor, .2, true), Section(8, cMajor, .05, false))
        val s = readStructure(envelope, chroma)
        // Boundaries at bars 8, 24, 40, 56 and 72: 16, 48, 80, 112 and 144 s.
        for (at in listOf(16_000L, 48_000, 80_000, 112_000, 144_000)) assertTrue("a cue near $at: ${s.cues.map { it.atMs }}", near(s.cues, at))
        assertTrue("at most eight cues", s.cues.size <= CUE_COUNT)
        assertTrue("eight-bar lines on the boundaries: ${s.phraseLinesMs.toList()}", s.phraseLinesMs.contains(48_000) && s.phraseLinesMs.contains(144_000))
        assertTrue("sixteen-bar lines on them too: ${s.longLinesMs.toList()}", s.longLinesMs.contains(48_000) && !s.longLinesMs.contains(64_000))
        assertEquals("the outro starts where the last section falls", 144_000.0, s.outroStartMs!!.toDouble(), barMs.toDouble())
        assertEquals("the entry is where the intro ends", 16_000.0, s.entryMs!!.toDouble(), barMs.toDouble())
    }

    @Test fun aBreakdownBeforeTheLastChorusIsNotTheOutro() {
        val (envelope, chroma) = song(Section(8, cMajor, .15, true), Section(16, aMinor, .15, true), Section(16, fMajor, .2, true),
            Section(16, aMinor, .15, true), Section(8, cMajor, .03, false), Section(16, fMajor, .2, true))
        val s = readStructure(envelope, chroma)
        assertTrue("the breakdown is a cue: ${s.cues.map { it.atMs }}", near(s.cues, 112_000))
        assertNull("the song climbs back after it, and ends at full: no outro", s.outroStartMs)
        assertNull("an intro as loud as the verse: no entry to skip to", s.entryMs)
    }

    @Test fun unsureDownbeatsGiveNoStructure() {
        val (envelope, chroma) = song(Section(16, aMinor, .1, true), Section(16, fMajor, .2, true))
        val g = envelope.beats!!
        val unsure = TrackEnvelope(envelope.startMs, envelope.loudnessDb, envelope.lowDb, envelope.durationMs,
            BeatGrid(g.bpm, g.beatsMs, g.downbeatsMs, g.confidence, .3f), envelope.kDb)
        val s = readStructure(unsure, chroma)
        assertTrue(s.cues.isEmpty() && s.phraseLinesMs.isEmpty() && s.outroStartMs == null)
        assertEquals(envelope.durationMs, s.durationMs)
        val steadier = TrackEnvelope(envelope.startMs, envelope.loudnessDb, envelope.lowDb, envelope.durationMs,
            BeatGrid(g.bpm, g.beatsMs, g.downbeatsMs, g.confidence, .5f), envelope.kDb)
        assertTrue("a whole song's gate is lower than a window's", readStructure(steadier, chroma).cues.isNotEmpty())
    }

    @Test fun thePhraseIsThePhaseWhoseNoveltyStandsOut() {
        val spikes = FloatArray(64) { if (it.mod(8) == 3) 1f else .05f }
        assertEquals(3, phraseOf(spikes, PHRASE_LONG_BARS))
        assertNull("flat: no phase", phraseOf(FloatArray(64) { .2f }, PHRASE_LONG_BARS))
        val long = FloatArray(64) { if (it.mod(16) == 11) 1f else if (it.mod(8) == 3) .4f else 0f }
        assertEquals(11, longPhraseOf(long, 3))
        assertNull("both halves alike", longPhraseOf(spikes, 3))
    }

    @Test fun theRecordRoundTrips() {
        val s = SongStructure(200_000, 123.5, longArrayOf(4_000, 20_000), longArrayOf(4_000), listOf(SongCue(20_000, .8f, -3.5f)), 180_000, null)
        val back = decodeStructure(encodeStructure(s, "yt:a"), "yt:a")!!
        assertEquals(200_000L, back.durationMs); assertEquals(123.5, back.bpm, 0.0)
        assertEquals(listOf(4_000L, 20_000L), back.phraseLinesMs.toList()); assertEquals(listOf(4_000L), back.longLinesMs.toList())
        assertEquals(20_000L, back.cues.single().atMs); assertEquals(-3.5f, back.cues.single().changeDb, 0f)
        assertEquals(180_000L, back.outroStartMs); assertNull(back.entryMs)
        assertNull("another song's record", decodeStructure(encodeStructure(s, "yt:a"), "yt:b"))
        assertNotNull(decodeStructure(encodeStructure(SongStructure.none(1_000), "yt:c"), "yt:c"))
    }
}
