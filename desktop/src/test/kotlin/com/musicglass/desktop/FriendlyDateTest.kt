package com.musicglass.desktop

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Test
import kotlin.test.assertEquals

/** Recovery R3.7: "Added" reads Today, Yesterday, a weekday, this year's date, or a full date. */
class FriendlyDateTest {
    private val zone = ZoneId.of("Europe/London")
    private val now = ZonedDateTime.of(LocalDate.of(2026, 11, 15), LocalTime.of(14, 30), zone)
    private fun at(date: LocalDate, hour: Int = 9) = ZonedDateTime.of(date, LocalTime.of(hour, 0), zone).toInstant().toEpochMilli()

    @Test fun todayAndYesterday() {
        assertEquals("Today", friendlyDate(at(LocalDate.of(2026, 11, 15)), now))
        assertEquals("Yesterday", friendlyDate(at(LocalDate.of(2026, 11, 14), 23), now))
    }

    @Test fun aDateWithinTheLastWeekIsItsWeekday() {
        // 15 November 2026 is a Sunday, so three days earlier is Thursday.
        assertEquals("Thursday", friendlyDate(at(LocalDate.of(2026, 11, 12)), now))
        assertEquals("Monday", friendlyDate(at(LocalDate.of(2026, 11, 9)), now))
    }

    @Test fun aWeekOrMoreThisYearShowsTheDayAndMonth() {
        assertEquals("16 Oct", friendlyDate(at(LocalDate.of(2026, 10, 16)), now))
        assertEquals("3 Nov", friendlyDate(at(LocalDate.of(2026, 11, 3)), now))
        assertEquals("1 Jan", friendlyDate(at(LocalDate.of(2026, 1, 1)), now))
    }

    @Test fun earlierYearsShowTheYear() {
        assertEquals("12 Nov 2025", friendlyDate(at(LocalDate.of(2025, 11, 12)), now))
        assertEquals("31 Dec 2025", friendlyDate(at(LocalDate.of(2025, 12, 31)), now))
    }

    @Test fun acrossAYearBoundaryNewYearsDayIsStillYesterday() {
        val newYear = ZonedDateTime.of(LocalDate.of(2027, 1, 1), LocalTime.of(9, 0), zone)
        assertEquals("Yesterday", friendlyDate(at(LocalDate.of(2026, 12, 31), 23), newYear))
        assertEquals("Today", friendlyDate(at(LocalDate.of(2027, 1, 1), 8), newYear))
        assertEquals("Tuesday", friendlyDate(at(LocalDate.of(2026, 12, 29)), newYear))
    }
}
