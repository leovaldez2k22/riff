package com.musicglass.personal

import org.junit.Assert.*
import org.junit.Test

class SleepQueueTest {
    private fun track(id: String, live: Boolean = false) = ProviderTrack(
        videoId = id, title = "Song $id", artist = "Artist", artworkUrl = "", isLive = live,
    )

    @Test fun ranksCalmSongsAheadOfFastLoudSongsAndUsesMoodTagsFirst() {
        val intense = CalmCandidate(track("hype"), bpm = 138.0, loudnessDb = -5.0, energy = 0.9f, playCount = 50, moodTags = setOf("energetic"))
        val mellow = CalmCandidate(track("mellow"), bpm = 74.0, loudnessDb = -16.0, energy = 0.2f, playCount = 10)
        val taggedSleep = CalmCandidate(track("sleep"), bpm = 80.0, loudnessDb = -14.0, energy = 0.3f, playCount = 4, moodTags = setOf("calm"))
        val unanalysed = CalmCandidate(track("unknown"))
        val live = CalmCandidate(track("live", live = true), bpm = 72.0, loudnessDb = -18.0)

        val ranked = rankCalmSongs(listOf(unanalysed, intense, live, mellow, taggedSleep))
        assertEquals(listOf("sleep", "mellow", "hype", "unknown"), ranked.map { it.track.videoId })
    }

    @Test fun naturalSleepFadePrefersPhraseEndThenLyricGapThenSongEnd() {
        val structure = SongStructure(
            durationMs = 180_000L,
            bpm = 80.0,
            phraseLinesMs = longArrayOf(48_000L, 80_000L),
            longLinesMs = longArrayOf(30_000L, 64_000L, 96_000L),
            cues = emptyList(),
            outroStartMs = 150_000L,
            entryMs = null,
        )
        val lyrics = LyricsDocument(
            source = "test",
            sourceUrl = "",
            lines = listOf(
                LyricLine(50_000L, 54_000L, "Soft night line"),
                LyricLine(60_000L, 64_000L, "After six second pause"),
            ),
        )

        // 1) Phrase end from structure wins when present.
        val phrase = naturalSleepFadeEndMs(
            positionMs = 45_000L, durationMs = 180_000L, earliestEndMs = 60_000L,
            fadeMs = 10_000L, structure = structure, lyrics = lyrics,
        )
        assertEquals(SleepFadeBreak.PhraseEnd, phrase.source)
        assertEquals(64_000L, phrase.endMs)

        // 2) Without structure, synced lyric gap wins (gap between 54_000 and 60_000 -> 55_500 >= floor 55_000).
        val gap = naturalSleepFadeEndMs(
            positionMs = 45_000L, durationMs = 180_000L, earliestEndMs = 54_000L,
            fadeMs = 10_000L, structure = null, lyrics = lyrics,
        )
        assertEquals(SleepFadeBreak.LyricGap, gap.source)
        assertTrue(gap.endMs in 55_000L..60_000L)

        // 3) Without structure or synced lyrics, falls back to song end.
        val end = naturalSleepFadeEndMs(
            positionMs = 45_000L, durationMs = 180_000L, earliestEndMs = 60_000L,
            fadeMs = 10_000L, structure = null, lyrics = null,
        )
        assertEquals(SleepFadeBreak.SongEnd, end.source)
        assertEquals(180_000L, end.endMs)
    }
}
