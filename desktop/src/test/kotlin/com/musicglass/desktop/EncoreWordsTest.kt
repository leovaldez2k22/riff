package com.musicglass.desktop

import com.musicglass.data.encore.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 28 December 2026: Encore's cards said what the design's sample page said, and spoke of a week on every page. */
class EncoreWordsTest {
    private val hour = 3_600_000L
    private val today = LocalDate.of(2026, 12, 28)
    private fun period(range: EncoreRange, day: LocalDate = today) = EncorePeriod.containing(range, day, DayOfWeek.MONDAY, LocalDate.of(2026, 9, 1))
    private fun day(date: LocalDate) = EncorePeriod(EncoreRange.Day, date, date.plusDays(1))
    private val song = EncoreItem(EncoreKind.SONG, "s", "Yellow", "Coldplay", "a.jpg", 2, hour)

    private fun summary(period: EncorePeriod, bars: List<EncoreBar>, calendar: Map<LocalDate, Long> = emptyMap(), covers: Map<LocalDate, EncoreItem> = emptyMap(),
        habits: EncoreHabits = EncoreHabits(1, 0, 0L, null, null, null, 0, emptyMap()), golden: Int? = null, songs: List<EncoreItem> = listOf(song)) = EncoreSummary(
        period, 10 * hour, false, 5, 1, 1, 1, null, bars, LongArray(24), null,
        EncoreSort.entries.associateWith { mapOf(EncoreKind.SONG to songs) }, habits, calendar, golden, null, emptyList(), period.start, calendarCovers = covers)

    @Test fun aMonthsBiggestDayMayBeItsLast() {
        val month = period(EncoreRange.Month)
        val cards = encoreBarCards(summary(month, (0 until month.days).map { month.start.plusDays(it) }.map { EncoreBar(it, null, if (it == today) 2 * hour else 0, day(it)) }))
        assertEquals(31, cards.size)
        assertEquals("28 December" to "28", cards.single { it.selected }.let { it.fullName to it.shortName })
    }

    @Test fun aYearSpeaksOfMonthsAndADayOfNone() {
        val year = period(EncoreRange.Year)
        val months = (0 until 12).map { year.start.plusMonths(it.toLong()) }
        val value = summary(year, months.map { EncoreBar(it, null, if (it.monthValue == 12) hour else 0, EncorePeriod(EncoreRange.Month, it, it.plusMonths(1))) },
            calendar = mapOf(today to hour, today.minusDays(1) to 1L), covers = mapOf(today to song, today.minusDays(1) to song.copy(artwork = "b.jpg")))
        val top = encoreBarCards(value).single { it.selected }
        assertEquals("December", top.fullName)
        assertEquals("a.jpg", top.artworkKey, "the cover of its longest day")
        assertEquals("month", encoreBiggestWord(value))
        assertTrue(encoreBarCards(summary(period(EncoreRange.Day), listOf(EncoreBar(today, 3, hour, null)))).isEmpty())
    }

    @Test fun onlyWhatIsKnownIsSaid() {
        assertTrue(encoreFacts(summary(period(EncoreRange.Week), emptyList(), songs = listOf(song.copy(plays = 1)))).isEmpty(), "nothing repeated, no hour and no session")
        val told = encoreFacts(summary(period(EncoreRange.Week), emptyList(), habits = EncoreHabits(1, 7, 4 * hour, null, null, "Yellow", 3, emptyMap()), golden = 23))
        assertEquals(listOf("repeat", "night", "session"), told.map { it.kind })
        assertEquals(" 3 times.", told.first().suffix)
        assertEquals("Two things nobody else\u2019s month had", encoreFactsLine(2, EncoreRange.Month))
    }

    @Test fun theNextCoinIsNamedForWhatItCounts() {
        assertEquals("48 more plays" to "52 of 100 so far", EncoreCoin(CoinKind.Plays, 100, false, 52).let { encoreCoinToGo(it) to encoreCoinSoFar(it) })
        assertEquals("1 more hour", encoreCoinToGo(EncoreCoin(CoinKind.Hours, 10, false, 9)))
        assertEquals("2 more days in a row", encoreCoinToGo(EncoreCoin(CoinKind.Days, 3, false, 1)))
    }

    @Test fun theCalendarShowsTheMonthThePageIsAbout() {
        assertEquals(LocalDate.of(2026, 12, 1), encoreCalendarMonth(period(EncoreRange.Week), today))
        assertEquals(LocalDate.of(2026, 12, 1), encoreCalendarMonth(period(EncoreRange.Year), today))
        assertEquals(LocalDate.of(2026, 12, 1), encoreCalendarMonth(period(EncoreRange.All), today))
        assertEquals(LocalDate.of(2026, 11, 1), encoreCalendarMonth(period(EncoreRange.Month, LocalDate.of(2026, 11, 9)), today))
    }

    @Test fun anAlbumFromYouTubeMusicOpensThere() {
        val album = EncoreItem(EncoreKind.ALBUM, "MPREb_x", "Parachutes", "Coldplay", null, 1, hour)
        assertEquals("MPREb_x", encoreAlbumId(album))
        assertEquals("album:Parachutes:Coldplay", encoreAlbumId(album.copy(key = "local:1")))
        assertEquals("10%", encoreShare(album, summary(period(EncoreRange.Week), emptyList())))
        assertNull(encoreShare(album, null))
    }
}
