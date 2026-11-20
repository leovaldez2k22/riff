package com.musicglass.desktop

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Owner, 20 November (bug 8): the player's lyric line follows the phone's rules. */
class PlayerLyricRowTest {
    private val lines = listOf(
        LyricLine(5_000, 7_000, "First", knownEnd = true),
        LyricLine(7_500, 9_000, "Second", knownEnd = true),
        // 9 s to 20 s: an instrumental break the source marked by the line's own end.
        LyricLine(20_000, 22_000, "Third", knownEnd = true),
    )
    private val lyrics = PlayerLyrics.of(LyricsDocument("fixture", "", lines))!!

    @Test fun anIntroAndABreakShowTheDotsFillingAsTheyPass() {
        val intro = assertIs<PlayerLyricRow.Gap>(lyrics.rowAt(2_500))
        assertEquals(.5f, intro.progress, .01f)
        assertIs<PlayerLyricRow.Gap>(lyrics.rowAt(15_000))
    }

    @Test fun aShortPauseHoldsTheLastLineDimmedUntilTheNextStarts() {
        assertEquals(PlayerLyricRow.Line("First", past = false), lyrics.rowAt(6_000))
        assertEquals(PlayerLyricRow.Line("First", past = true), lyrics.rowAt(7_200), "under 4 s: no dots, the line holds")
        assertEquals(PlayerLyricRow.Line("Second", past = false), lyrics.rowAt(7_600))
        assertEquals(PlayerLyricRow.Line("Third", past = true), lyrics.rowAt(30_000), "after the last line it stays")
    }

    @Test fun noLyricsOrAnInstrumentalSongHaveNoRowAndUntimedShowTheFirstLine() {
        assertNull(PlayerLyrics.of(null))
        assertNull(PlayerLyrics.of(LyricsDocument("fixture", "", lines, instrumental = true)))
        val untimed = PlayerLyrics.of(LyricsDocument("fixture", "", listOf(LyricLine(-1, 0, ""), LyricLine(-1, 0, "Only words"))))!!
        assertEquals(PlayerLyricRow.Line("Only words", past = false), untimed.rowAt(60_000))
        assertTrue(!untimed.timed)
    }
}
