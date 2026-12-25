package com.musicglass.personal.watch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What Watch counts and says by itself, and the settings behind it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchHabitsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>(); private val choices = WatchChoices(context); private val minute = 60_000L

    @Test fun aBreakIsDueAfterThatMuchWatching() { val rest = RestClock(); rest.begins(0); assertFalse(rest.goes(14 * minute, 15)); assertTrue(rest.goes(minute, 15)); rest.again(); assertFalse(rest.goes(minute, 15)); assertFalse("Never when it is off", rest.goes(900 * minute, 0)) }
    @Test fun tenMinutesWithoutAVideoAreABreak() { val rest = RestClock(); rest.begins(0); rest.goes(14 * minute, 15); rest.stops(14 * minute); rest.begins(20 * minute); assertEquals(14, rest.minutes)
        rest.stops(20 * minute); rest.stops(29 * minute); rest.begins(30 * minute); assertEquals("Counted from the first stop", 0, rest.minutes) }
    @Test fun aNightGoesOverMidnight() { val day = LocalDate.of(2026, 12, 25); fun at(hour: Int, minute: Int = 0) = day.atTime(hour, minute)
        assertEquals(day, bedNight(at(23), 23 * 60, 5 * 60)); assertEquals("Still the evening's", day.minusDays(1), bedNight(at(2), 23 * 60, 5 * 60)); assertNull(bedNight(at(5), 23 * 60, 5 * 60)); assertNull(bedNight(at(22, 59), 23 * 60, 5 * 60))
        assertEquals(day, bedNight(at(1), 30, 6 * 60)); assertNull(bedNight(at(7), 30, 6 * 60)); assertNull("No time at all", bedNight(at(1), 60, 60)) }
    @Test fun bedtimeWaitsForTheVideoAndIsSaidOnce() { val night = LocalDate.of(2026, 12, 25); var waits = true; val bed = BedClock { waits }
        assertFalse(bed.asks(night, 0, "a", ended = false, short = false)); assertFalse(bed.asks(night, 0, "a", ended = false, short = false)); assertTrue("The next one", bed.asks(night, 0, "b", ended = false, short = false)); assertTrue("Or its end", bed.asks(night, 0, "a", ended = true, short = false))
        assertTrue("No Short is waited for", bed.asks(night, 0, "a", ended = false, short = true)); assertFalse("Said already", bed.asks(night, night.toEpochDay(), "b", ended = true, short = false)); assertFalse("By day", bed.asks(null, 0, "b", ended = true, short = false))
        waits = false; assertTrue(bed.asks(night, 0, "c", ended = false, short = false)) }
    @Test fun aWeekOfWatchingIsKept() { val time = WatchTime(context); time.add(5 * minute, 100); time.add(5 * minute, 100); time.add(minute, 103); assertEquals(listOf(0L, 0L, 0L, 10 * minute, 0L, 0L, minute), time.week(103)); time.add(minute, 110); assertEquals("Older days go", listOf(0L, 0L, 0L, 0L, 0L, 0L, minute), time.week(110)); assertEquals("59 min", timeWords(59 * minute)); assertEquals("1 h 5 min", timeWords(65 * minute)) }
    @Test fun sparingDataCountsOnlyOffWifi() {
        choices.set(WatchPick.QualityMobile, 1080); assertEquals(1080, choices.lines(metered = true, short = false)); choices.set(WatchSwitch.Saver, true)
        assertEquals(480, choices.lines(metered = true, short = false)); assertEquals(choices.pick(WatchPick.QualityWifi), choices.lines(metered = false, short = false)); assertEquals(1, choices.previews); assertFalse(choices.saves(metered = false))
        choices.set(WatchPick.QualityMobile, 360); assertEquals("Less stays less", 360, choices.lines(metered = true, short = false)); choices.set(WatchPick.QualityMobile, 0); assertEquals(480, choices.lines(metered = true, short = false))
        val asked = choices.wishes(emptySet(), bright = true, "en", saves = true); assertTrue(asked.small); assertFalse(asked.hdr)
    }
    @Test fun controlsStayAsLongAsAsked() { assertEquals(3_000L, choices.controlsMs); choices.set(WatchPick.Controls, 10); assertEquals(10_000L, choices.controlsMs); choices.set(WatchPick.Controls, 0); assertNull(choices.controlsMs) }
    @Test fun oldHistoryGoesOnlyWhenAsked() { val now = LocalDateTime.of(2026, 12, 25, 12, 0); assertNull(choices.historyFrom(now)); choices.set(WatchPick.KeepHistory, 3); assertEquals(LocalDateTime.of(2026, 9, 25, 12, 0), choices.historyFrom(now)) }
}
