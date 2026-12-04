package com.musicglass.personal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone
import java.util.UUID

/** 0.46.0 item 9: what the lower half of the Encore page says, and what a running period is compared with. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EncoreFactsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val name = "encore-facts-${UUID.randomUUID()}.db"
    private lateinit var db: LibraryStateDb
    private lateinit var history: HistoryRepository
    private var now = 0L; private var serial = 0; private val before = TimeZone.getDefault()
    /** Its clocks change on 29 March and 25 October 2026. */
    private val zone = ZoneId.of("Europe/Berlin")
    private val repo get() = EncoreRepository(db, { zone })
    private val me = listOf("owner")

    @Before fun open() { TimeZone.setDefault(TimeZone.getTimeZone(zone)); db = LibraryStateDb(context, name); history = HistoryRepository(db, ScopeEpochs(db).also { it.warm() }, { now }) }
    @After fun close() { db.close(); context.deleteDatabase(name); TimeZone.setDefault(before) }

    private fun at(time: String) = LocalDateTime.parse(time).atZone(zone).toInstant().toEpochMilli()
    private fun play(time: String, song: String, artist: String, minutes: Long, ended: Int = EncoreEnded.FINISHED, album: String? = "$song album", art: String? = "https://x/$song") {
        now = at(time); val entry = HistoryEntry("yt:" + song.padEnd(11, 'A'), song, artist, art, now, true, "e-%06d".format(serial++), 240_000L, album = album.orEmpty(), albumId = album?.let { "MPRE$it" }, source = EncoreSource.STREAM)
        history.record(entry, history.ticket("owner")); history.addListened("owner", entry.eventId, minutes * 60_000L, now); history.markEnded("owner", entry.eventId, ended) }
    private fun period(range: EncoreRange, day: String) = EncorePeriod.containing(range, LocalDate.parse(day), DayOfWeek.MONDAY, null)
    private fun summary(range: EncoreRange, day: String, clock: String) = repo.summary(me, period(range, day), at(clock), DayOfWeek.MONDAY)
    private fun more(range: EncoreRange, day: String, clock: String) = summary(range, day, clock).let { repo.more(me, it, LocalDate.parse(clock.take(10)), at(clock)) }

    @Test fun aRunningWeekIsComparedWithTheSameTimeOfTheWeekBefore() {
        play("2026-11-23T10:00", "a", "A", 30); play("2026-11-25T09:00", "a", "A", 20); play("2026-11-25T18:00", "a", "A", 60); play("2026-11-27T10:00", "a", "A", 100)
        play("2026-11-30T10:00", "a", "A", 5)
        val running = summary(EncoreRange.Week, "2026-12-02", "2026-12-02T12:00")
        assertEquals("all of last week, as the stories say it", 210 * 60_000L, running.previousListenedMs)
        assertEquals("Monday, and Wednesday until noon", 50 * 60_000L, running.previousSoFarMs); assertTrue(running.running)
        assertEquals("half of the hour that is running", 80 * 60_000L, summary(EncoreRange.Week, "2026-12-02", "2026-12-02T18:30").previousSoFarMs)
        assertTrue("less than by now last week", encoreChange(running)?.second == false)
        assertNull("a month that began with the first play", encoreChange(summary(EncoreRange.Month, "2026-12-02", "2026-12-02T12:00")))
        val over = summary(EncoreRange.Week, "2026-11-30", "2026-12-20T12:00"); assertTrue(!over.running); assertEquals("a week that is over, with a whole one", over.previousListenedMs, over.previousSoFarMs)
    }

    @Test fun monthsOfUnequalLengthAndTheHourChange() {
        play("2026-02-10T10:00", "a", "A", 40); play("2026-02-28T23:00", "a", "A", 20); play("2026-03-30T08:00", "a", "A", 1)
        assertEquals("30 March is beyond the end of February", 60 * 60_000L, summary(EncoreRange.Month, "2026-03-30", "2026-03-30T09:00").previousSoFarMs)
        assertEquals("the same day of it before that", 40 * 60_000L, summary(EncoreRange.Month, "2026-03-27", "2026-03-27T09:00").previousSoFarMs)
        // The Sunday without an hour from two to three, and the Sunday before.
        play("2026-03-22T01:00", "a", "A", 7); play("2026-03-22T08:00", "a", "A", 9); play("2026-03-29T08:00", "a", "A", 1)
        assertEquals("by the clock, not by hours gone", 7 * 60_000L, summary(EncoreRange.Week, "2026-03-29", "2026-03-29T08:00").previousSoFarMs)
        assertEquals(16 * 60_000L, summary(EncoreRange.Week, "2026-03-29", "2026-03-29T09:00").previousSoFarMs)
    }

    @Test fun aLeapDayHasTheDayBeforeItToCompareWith() {
        play("2027-02-28T10:00", "a", "A", 12); play("2028-02-29T10:00", "a", "A", 1)
        assertEquals(12 * 60_000L, summary(EncoreRange.Year, "2028-02-29", "2028-02-29T12:00").previousSoFarMs)
    }

    @Test fun eachDayAndHourHasTheCoverPlayedMost() {
        play("2026-11-30T09:00", "a", "A", 10); play("2026-11-30T21:00", "b", "B", 30); play("2026-12-01T09:00", "c", "C", 5, album = null)
        val more = more(EncoreRange.Week, "2026-12-01", "2026-12-01T12:00")
        assertEquals("the album where it is known", EncoreKind.ALBUM to "b album", more.covers.getValue(LocalDate.parse("2026-11-30")).let { it.kind to it.title })
        assertEquals("the song where it is not", EncoreKind.SONG to "c", more.covers.getValue(LocalDate.parse("2026-12-01")).let { it.kind to it.title })
        val hour = encoreMost(listOf(ToyPlay(at("2026-11-30T09:00"), "yt:a", "a", "A", "An Album", 60_000L)))!!
        assertEquals("an album without an id has the key of its totals", encoreAlbumKey("An Album", null, "A"), hour.key)
        assertEquals("https://x/b", more.hours[21].most?.artwork); assertEquals(30 * 60_000L, more.hours[21].ms); assertNull(more.hours[3].most)
        assertEquals("no day by day in a week", emptyMap<LocalDate, EncoreItem>(), more.days)
        assertEquals("a year by month", setOf(LocalDate.parse("2026-11-01"), LocalDate.parse("2026-12-01")), more(EncoreRange.Year, "2026-12-01", "2026-12-01T12:00").covers.keys)
    }

    @Test fun theFactsOfAWeek() {
        play("2026-10-05T12:00", "old", "Old", 4)
        repeat(4) { play("2026-12-01T20:%02d".format(it * 5), "loop", "Old", 5) }
        play("2026-12-01T20:20", "last", "New", 5); play("2026-12-02T01:30", "night", "Old", 3)
        repeat(2) { play("2026-12-02T12:0$it", "nope", "Old", 0, EncoreEnded.SKIPPED) }
        val facts = more(EncoreRange.Week, "2026-12-02", "2026-12-02T20:00").facts
        facts.filterIsInstance<EncoreFact.Repeat>().single().let { assertEquals("loop" to 4, it.song.title to it.times) }
        assertEquals("01:30", facts.filterIsInstance<EncoreFact.Late>().single().time.toString())
        facts.filterIsInstance<EncoreFact.Session>().single().let { assertEquals(Triple(5, "loop", "last"), Triple(it.songs, it.first, it.last)) }
        facts.filterIsInstance<EncoreFact.Skipped>().single().let { assertEquals("nope" to 2, it.song.title to it.times) }
        facts.filterIsInstance<EncoreFact.Met>().single().let { assertEquals("New", it.artist.title) }
        assertEquals("6 of 8", 75, facts.filterIsInstance<EncoreFact.Finished>().single().percent)
        assertTrue("two days are no streak", facts.none { it is EncoreFact.Streak })
    }

    @Test fun fivePlaysSayLittle() {
        repeat(3) { play("2026-12-0${it + 1}T12:00", "s$it", "A", 3, EncoreEnded.STOPPED) }
        assertEquals("a first week is not all new artists", emptyList<EncoreFact>(), more(EncoreRange.Week, "2026-12-02", "2026-12-03T20:00").facts.filterNot { it is EncoreFact.Kind })
    }

    @Test fun coinsHaveTheDayTheyWereReached() {
        fun day(day: String, plays: Int, minutes: Long, artists: Int) = CoinDay(LocalDate.parse(day), plays, minutes * 60_000, artists)
        val coins = encoreCoins(listOf(day("2026-11-01", 60, 300, 6), day("2026-11-02", 39, 290, 3), day("2026-11-03", 1, 10, 1), day("2026-11-05", 0, 5, 0)))
        assertEquals(listOf("Hours 10", "Plays 100", "Artists 10", "Days 3").toSet(), coins.filter { it.reached != null }.map { "${it.kind} ${it.mark}" }.toSet())
        assertTrue("all on the third day", coins.filter { it.reached != null }.all { it.reached == LocalDate.parse("2026-11-03") })
        assertEquals("the next of each, the nearest first", listOf("Days 7", "Hours 100", "Plays 1000", "Artists 100").sorted(), coins.filter { it.reached == null }.map { "${it.kind} ${it.mark}" }.sorted())
        assertEquals(3, coins.first { it.kind == CoinKind.Days && it.reached == null }.value)
        assertEquals("nothing heard, nothing struck", 4, encoreCoins(emptyList()).count { it.reached == null && it.value == 0 })
    }

    @Test fun anEmptyPeriodKnowsTheWayToTheNearestOnes() {
        play("2026-10-07T12:00", "a", "A", 3); play("2026-12-01T12:00", "a", "A", 3)
        assertEquals(listOf("2026-10-07", "2026-12-01").map(LocalDate::parse), repo.nearestHeard(me, period(EncoreRange.Week, "2026-11-11")))
        assertEquals(emptyList<LocalDate>(), repo.nearestHeard(listOf("someone"), period(EncoreRange.Week, "2026-11-11")))
    }

    @Test fun monthsOfTheCalendarAreTheLatestFirstAndAtMostAYear() {
        val today = LocalDate.parse("2026-12-04"); val all = EncorePeriod(EncoreRange.All, LocalDate.parse("2024-01-05"), today.plusDays(1))
        assertEquals(12, encoreMonths(all, all.start, today).size); assertEquals("2026-12-01", encoreMonths(all, all.start, today).first().toString())
        assertEquals(listOf("2026-12-01", "2026-11-01"), encoreMonths(period(EncoreRange.Year, "2026-12-04"), LocalDate.parse("2026-11-20"), today).map { it.toString() })
    }
}
