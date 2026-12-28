package com.musicglass.personal.watch

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.random.Random
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The lock, kids mode, simple mode, colours, battery, data and the numbers of a year, without any page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WatchPrivateTest {
    private val context: Context = ApplicationProvider.getApplicationContext(); private val store = WatchStore(context, null); private val me = "guest"
    private val prefs = context.getSharedPreferences("watch", Context.MODE_PRIVATE); private val choices = WatchChoices(context)
    @Before fun clean() { prefs.edit().clear().commit(); WatchLock.forget() }
    @After fun close() { store.close(); Unlock.stands = null; WatchLock.forget(); KidsMode.end(context); WatchLock.forget() }
    private fun day(month: Int, day: Int) = LocalDate.of(2026, month, day).toEpochDay()

    @Test fun theLockClosesAfterAWhile() { WatchLock.opens(); WatchLock.left(1_000); WatchLock.back(60, 30_000); assertTrue(WatchLock.opened); WatchLock.left(40_000); WatchLock.back(60, 101_000); assertFalse(WatchLock.opened)
        WatchLock.opens(); WatchLock.left(1_000); WatchLock.back(WatchLock.EACH_TIME, 1_001); assertFalse(WatchLock.opened) }
    @Test fun aPhoneWithoutALockIsNotLocked() { choices.set(WatchPick.Lock, 1); assertFalse(WatchLock.wanted(context)); Unlock.stands = { it(true) }; assertTrue(WatchLock.wanted(context)); assertTrue(WatchWidgets.hides(context)) }

    @Test fun modesAnswerWithoutForgetting() { choices.set(WatchSwitch.Glow, true); choices.set(WatchSwitch.Simple, true); assertFalse(choices.on(WatchSwitch.ShowShorts)); assertFalse(choices.on(WatchSwitch.Glow)); assertEquals(115, choices.size); assertEquals(listOf(true), choices.buttonsNow.filter { it.first == PlayerButton.Save }.map { it.second }); assertTrue(choices.buttonsNow.none { it.first == PlayerButton.Thanks && it.second }); assertTrue(choices.buttons.any { it.first == PlayerButton.Thanks && it.second })
        choices.set(WatchSwitch.Simple, false); assertTrue(choices.on(WatchSwitch.Glow)); assertTrue(choices.on(WatchSwitch.ShowShorts)); assertEquals(100, choices.size)
        KidsMode.begin(context); assertTrue(WatchChoices(context).on(WatchSwitch.Private)); assertFalse(keepsHistory(context)); assertEquals(AppSide.Watch, firstSide(context)); KidsMode.end(context); assertTrue(keepsHistory(context)) }
    @Test fun everythingGrows() { val large = sized(Density(2f, 1.2f), 150); assertEquals(3f, large.density); assertEquals(1.2f, large.fontScale) }

    @Test fun aChildsTime() { var today = 100L; val clock = KidsClock(context) { today }; clock.add(20 * 60_000L); assertEquals(10, minutesLeft(30, clock.spent, clock.extra)); clock.add(15 * 60_000L); assertEquals(0, minutesLeft(30, clock.spent, clock.extra)); clock.more(30); assertEquals(15, minutesLeft(30, clock.spent, clock.extra))
        assertEquals(35 * 60_000L, KidsClock(context) { today }.spent); today = 101; assertEquals(0L, KidsClock(context) { today }.spent) }
    @Test fun whatAChildMayWatch() { store.kidPick(me, KidPick("UCa", "A", null), true, 1); store.kidPick(me, KidPick("list:phone:1", "L", null), true, 2); assertEquals(listOf(false, true), store.kidPicks(me).map { it.list }); store.kidPick(me, KidPick("UCa", "A", null), false, 3); assertEquals(1, store.kidPicks(me).size)
        val all = listOf(WatchVideo("a", "a"), WatchVideo("b", "b", live = true), WatchVideo("c", "c", short = true), WatchVideo("d", "d", members = true), WatchVideo("e", "e")); assertEquals(listOf("a"), kidSafe(all, setOf("e")).map { it.id }) }
    @Test fun theSumHasOneRightAnswer() { repeat(50) { val sum = KidsSum.new(Random(it)); assertEquals(1, sum.answers.count { one -> one == sum.a * sum.b }); assertEquals(sum.answers.size, sum.answers.toSet().size) } }

    @Test fun colours() { assertNull(sightMatrix(0)); for (kind in 1..3) { val m = sightMatrix(kind)!!; for (row in 0..2) assertEquals("grey stays grey", 1f, m[row * 5] + m[row * 5 + 1] + m[row * 5 + 2], .01f); assertEquals(1f, m[18]) }
        val plain = FloatArray(20) { if (it % 6 == 0) 1f else 0f }; val some = colourMatrix(.1f, .2f, .3f, .1f); assertTrue(chained(plain, some)!!.zip(some).all { (a, b) -> kotlin.math.abs(a - b) < .0001f }); assertTrue(chained(some, plain)!!.zip(some).all { (a, b) -> kotlin.math.abs(a - b) < .0001f }); assertNull(seenBy(null, 0)) }
    @Test fun theBatteryIsSpared() { fun spares(mode: Int, seconds: Int = 60, percent: Int = 80, charging: Boolean = false, saver: Boolean = false) = sparesBattery(mode, seconds, false, percent, charging, saver)
        assertFalse(spares(0, percent = 5)); assertFalse(spares(1)); assertTrue(spares(1, percent = 15)); assertTrue(spares(1, saver = true)); assertFalse(spares(1, percent = 15, charging = true)); assertTrue(spares(2, seconds = 3600)); assertFalse(spares(2)); assertTrue(spares(3)); assertEquals(480, sparedLines(10)); assertEquals(720, sparedLines(60)) }

    @Test fun dataByDay() { store.keep(DATA_SCOPE, Thing(ThingKind.Data, "past|2026", kotlinx.serialization.json.JsonObject(emptyMap()), 1)); assertEquals(0L, passedSince(-1, 5)); assertEquals(5L, passedSince(10, 15)); assertEquals(3L, passedSince(10, 3)); store.addData(DATA_SCOPE, DataDay(500, 10, 0)); val sum = store.addData(DATA_SCOPE, DataDay(500, 5, 300_000_000)); assertEquals(DataDay(500, 15, 300_000_000), sum); assertTrue(overData(sum, 200)); assertFalse(overData(sum, 500)); assertFalse(overData(sum, 0))
        store.addData(DATA_SCOPE, DataDay(1000, 1, 1)); assertEquals(listOf(1000L), store.dataDays(DATA_SCOPE, 0).map { it.day }); assertTrue(store.thing(DATA_SCOPE, ThingKind.Data, "past|2026") != null); assertEquals(7, everyDay(emptyList(), 1000, 7).size)
        choices.set(WatchPick.DataMost, 200); choices.dataOver = LocalDate.now().toEpochDay(); assertTrue(choices.saves(metered = true)); assertFalse(choices.saves(metered = false)) }

    @Test fun whoHadTheMost() { val spent = listOf(SpentOn(1, "UCa", "Old", 10), SpentOn(2, "UCa", "New", 30), SpentOn(2, "UCb", "B", 50), SpentOn(2, "topic:Music", "Music", 90)); assertEquals(listOf("B", "New"), shares(spent, false).map { it.name }); assertEquals(listOf(90L), shares(spent, true).map { it.ms }); assertEquals(90L, wholeTime(spent)); assertEquals(listOf(50L, 40L), shares(spent, false, 2).map { it.ms }); assertEquals(3, longestRow(listOf(1L, 2L, 3L, 7L, 8L))) }
    @Test fun aVideosSubject() { VideoTopics.learn(Json.parseToJsonElement("""{"videoDetails":{"videoId":"fxtopic0001"},"microformat":{"playerMicroformatRenderer":{"category":"Gaming"}}}""").jsonObject); assertEquals("Gaming", VideoTopics.of("fxtopic0001")); assertNull(VideoTopics.of("fxtopic0002"))
        VideoTopics.learn(Json.parseToJsonElement("""{"videoDetails":{"videoId":"fxtopic0003"},"microformat":{"microformatDataRenderer":{"category":"Education"}}}""")); assertEquals("Education", VideoTopics.of("fxtopic0003"))
        val said = mutableListOf<Pair<String, Long>>(); val clock = TopicClock { topic, ms -> said += topic to ms }; clock.goes("a", "", 5); clock.goes("a", "Gaming", 5); clock.goes("a", "Gaming", 5); clock.goes("b", "", 7); clock.goes("c", "Music", 1); assertEquals(listOf("Gaming" to 10L, "Gaming" to 5L, "" to 7L, "Music" to 1L), said) }

    @Test fun aYear() { val spent = listOf(SpentOn(day(3, 1), "UCa", "A", 3_600_000), SpentOn(day(3, 2), "UCb", "B", 60_000), SpentOn(day(3, 2), "topic:Music", "Music", 60_000), SpentOn(LocalDate.of(2025, 12, 31).toEpochDay(), "UCz", "Z", 9_000_000)); val at = day(3, 2) * 86_400_000L + 1000
        val tale = yearOf(2026, spent, listOf(WatchPlace(WatchVideo("fxvideo0001", "First"), 1, 2, at)), zone = ZoneOffset.UTC); assertEquals(3_660_000L, tale.wholeMs); assertEquals(listOf("A", "B"), tale.channels.map { it.name }); assertEquals(LocalDate.of(2026, 3, 1), tale.best!!.first); assertEquals(2, tale.row); assertEquals(3_660_000L, tale.months[2]); assertEquals("First", tale.first!!.title)
        val card = yearCard(tale); assertEquals(1080, card.width); assertEquals(Bitmap.Config.ARGB_8888, card.config) }
    @Test fun aYearWithYouTubesHistory() { val today = LocalDate.of(2026, 3, 10); val past = PastSum().with(listOf(PastDay("Today", listOf(PastEntry(WatchVideo("fxvideo0001", "x", "A", "UCa", seconds = 100, watched = 100)))), PastDay("Yesterday", listOf(PastEntry(WatchVideo("fxvideo0002", "y", "A", "UCa", seconds = 200, watched = 50))))), 2026, until = day(3, 10), today)
        assertEquals("what this phone counted itself is not counted twice", mapOf(day(3, 9) to 100_000L), past.days); assertEquals(1, past.videos); assertEquals(past, PastSum.of(past.body())); val tale = yearOf(2026, listOf(SpentOn(day(3, 10), "UCa", "A", 60_000)), emptyList(), past, ZoneId.of("UTC")); assertEquals(160_000L, tale.wholeMs); assertEquals(160_000L, tale.channels.single().ms); assertTrue(tale.fromPast) }
}
