package com.musicglass.personal

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class RingtoneClipMakerTest {
    @Test fun pickChorusStartPrefersStrongestStructureCueThenRepeatedLyric() {
        val durationMs = 200_000L
        val structure = SongStructure(
            durationMs = durationMs,
            bpm = 120.0,
            phraseLinesMs = longArrayOf(),
            longLinesMs = longArrayOf(),
            cues = listOf(
                SongCue(atMs = 10_000L, score = 1.0f, changeDb = 6f), // too early (<15%)
                SongCue(atMs = 52_000L, score = 0.85f, changeDb = 4.5f),
                SongCue(atMs = 110_000L, score = 0.55f, changeDb = 2.0f),
            ),
            outroStartMs = null,
            entryMs = null,
        )
        assertEquals(52_000L, pickChorusStartMs(durationMs, structure, lyrics = null))

        // Without structure, picks the first occurrence of the most repeated lyric line inside 15%..70%.
        val lyrics = LyricsDocument(
            source = "test",
            sourceUrl = "",
            lines = listOf(
                LyricLine(35_000L, 40_000L, "First verse unique line"),
                LyricLine(58_000L, 63_000L, "Dancing under midnight lights!"),
                LyricLine(92_000L, 97_000L, "Second verse unique line"),
                LyricLine(118_000L, 123_000L, "Dancing under midnight lights"),
            ),
        )
        assertEquals(58_000L, pickChorusStartMs(durationMs, structure = null, lyrics = lyrics))
        val cut = chorusRingtoneCut(durationMs, structure = null, lyrics = lyrics)!!
        assertEquals(58_000L, cut.startMs)
        assertEquals(88_000L, cut.endMs)
    }

    @Test fun applyClipFadeProducesSmoothSymmetricEnvelope() {
        val frames = 1_000
        val channels = 2
        val samples = ShortArray(frames * channels) { 20_000 }
        applyClipFadePcm(samples, frames, channels, fadeFrames = 200)

        // Exact zero at both edges.
        assertEquals(0, samples[0].toInt())
        assertEquals(0, samples[1].toInt())
        assertEquals(0, samples[(frames - 1) * channels].toInt())
        assertEquals(0, samples[(frames - 1) * channels + 1].toInt())

        // Unity in the middle.
        assertEquals(20_000, samples[500 * channels].toInt())
        // Monotonic rise during fade-in and symmetric with fade-out.
        assertTrue(samples[50 * channels] < samples[100 * channels])
        assertTrue(samples[100 * channels] < samples[150 * channels])
        assertTrue(abs(samples[100 * channels] - samples[(frames - 1 - 100) * channels]) <= 1)
    }
}
