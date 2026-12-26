package com.musicglass.personal.watch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.R
import java.time.LocalDateTime
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Groups, files of channels, what is narrowed, kept and explained: the rules, without a screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchCirclesTest {
    private val store = WatchStore(ApplicationProvider.getApplicationContext<Context>(), null)
    @After fun shut() = store.close()
    private fun id(n: Int) = "UC" + "$n".padStart(22, 'a')
    private fun video(id: String, title: String = "Title $id", channel: String? = null, seconds: Int = 0) = WatchVideo(id, title, channel.orEmpty(), channel, seconds = seconds)

    @Test fun aTakeoutFileIsRead() { val all = readChannelsFile("\uFEFFChannel Id,Channel Url,Channel Title\n${id(1)},http://www.youtube.com/channel/${id(1)},\"Maps, and \"\"more\"\"\"\n\n${id(2)},http://www.youtube.com/channel/${id(2)},Birds\n${id(1)},x,Again\n")
        assertEquals(listOf(id(1), id(2)), all.map { it.id }); assertEquals("Maps, and \"more\"", all[0].name); assertEquals("Birds", all[1].name) }

    @Test fun aNewPipeFileIsReadWithoutOtherSites() { val all = readChannelsFile("""{"app_version":"1","subscriptions":[{"service_id":0,"url":"https://www.youtube.com/channel/${id(3)}","name":"Trains"},{"service_id":1,"url":"https://other.example/${id(4)}","name":"No"}]}"""); assertEquals(listOf("Trains"), all.map { it.name }) }

    @Test fun aFeedReadersFileIsRead() { val all = readChannelsFile("""<opml><body><outline text="All"><outline text="Tea &amp; cake" type="rss" xmlUrl="https://www.youtube.com/feeds/videos.xml?channel_id=${id(5)}"/></outline></body></opml>"""); assertEquals(listOf(id(5) to "Tea & cake"), all.map { it.id to it.name }) }

    @Test fun whatIsNoSuchFileHasNoChannels() { assertTrue(readChannelsFile("hello").isEmpty()); assertTrue(readChannelsFile("{broken").isEmpty()); assertTrue(readChannelsFile("").isEmpty()) }

    @Test fun whatIsTakenAlongComesBackTheSame() { val all = listOf(WatchChannel(id(1), "One, \"two\""), WatchChannel(id(2), "Three")); for (text in listOf(channelsJson(all), channelsCsv(all))) assertEquals(all.map { it.id to it.name }, readChannelsFile(text).map { it.id to it.name }) }

    @Test fun aGroupIsKeptWithItsChannels() { val group = Circle("g", "News", emptyList()).with(WatchChannel(id(1), "A", "face"), true).with(WatchChannel(id(2), "B"), true).with(WatchChannel(id(1), "A"), false)
        store.keep("me", Thing(ThingKind.Group, group.id, group.body(), 5)); val back = store.circles("me").single(); assertEquals("News", back.name); assertEquals(listOf(id(2)), back.channels.map { it.id }); assertTrue(store.circles("other").isEmpty()) }

    @Test fun thePinnedStandFirstInTheirOrder() { val all = (1..4).map { WatchChannel(id(it), "$it") }; assertEquals(listOf("3", "1", "2", "4"), pinnedFirst(all, listOf(id(3), "gone", id(1))).map { it.name }); assertEquals(all, pinnedFirst(all, emptyList())) }

    @Test fun lengthAndWordsNarrowTheList() { val short = video("a", "Train ride", "Rails", 100); val middle = video("b", "Tea", "Kitchen", 600); val long = video("c", "Old trains", "Films", 5000); val live = video("d", "Live", "News")
        fun of(narrow: SubsNarrow) = listOf(short, middle, long, live).filter(narrow::keeps).map { it.id }
        assertEquals(listOf("a", "b", "c", "d"), of(SubsNarrow())); assertEquals(listOf("a"), of(SubsNarrow(1))); assertEquals(listOf("b"), of(SubsNarrow(2))); assertEquals(listOf("c"), of(SubsNarrow(3))); assertEquals(listOf("a", "b", "c"), of(SubsNarrow(words = "train, kitchen"))); assertEquals(listOf("c"), of(SubsNarrow(3, "TRAIN"))) }

    @Test fun whatIsCalledWatchedCanBeTakenBack() { store.callSeen("me", listOf("a", "b"), true); store.callSeen("me", listOf("b", "c"), true); assertEquals(setOf("a", "b", "c"), store.calledSeen("me").toSet()); store.callSeen("me", listOf("b"), false); assertEquals(setOf("a", "c"), store.calledSeen("me").toSet()) }

    @Test fun quietChannelsAreThoseNotWatchedForLong() { val day = 86_400_000L; val now = 200 * day; val all = (1..3).map { WatchChannel(id(it), "$it") }; val places = listOf(WatchPlace(video("x", channel = id(1)), 0, 0, now - 5 * day), WatchPlace(video("y", channel = id(2)), 0, 0, now - 120 * day), WatchPlace(video("z", channel = id(2)), 0, 0, now - 150 * day))
        assertEquals(listOf("3" to 0L, "2" to now - 120 * day), quietChannels(all, places, now).map { it.first.name to it.second }) }

    @Test fun aKeptSearchTellsOnlyWhatIsNew() { val first = KeptSearch("Old Maps", listOf("a", "b"), 0, 1); val then = first.after(listOf("c", "a")); assertEquals(1, then.fresh); assertEquals(1, then.after(listOf("c", "a")).fresh); assertEquals(0, then.looked().fresh)
        assertEquals("What was never looked at has nothing new", 0, KeptSearch("x", emptyList(), 0, 1).after(listOf("a")).fresh); store.keep("me", then.thing()); val back = store.searches("me").single(); assertEquals("Old Maps", back.words); assertEquals(then.known, back.known); assertEquals("old maps", back.id) }

    @Test fun theDailyLookComesAtItsHour() { assertEquals(LocalDateTime.of(2026, 3, 4, 9, 0), nextHour(9, LocalDateTime.of(2026, 3, 4, 8, 59))); assertEquals(LocalDateTime.of(2026, 3, 5, 9, 0), nextHour(9, LocalDateTime.of(2026, 3, 4, 9, 0))) }

    @Test fun reasonsSayOnlyWhatIsKnown() { val one = video("a", "Building wooden boats slowly", id(1)); val seen = listOf(WatchPlace(video("b", channel = id(1)), 0, 0, 1), WatchPlace(video("c", "Wooden boats of the north"), 0, 0, 1))
        assertEquals(listOf(R.string.watch_why_followed_x, R.string.watch_why_channel_x, R.string.watch_why_like_x), whySeen(one, true, seen, null, null, false).map { it.words }); assertEquals(listOf(R.string.watch_why_popular), whySeen(one, false, emptyList(), null, null, false).map { it.words })
        assertEquals(listOf(R.string.watch_why_youtube), whySeen(one, false, emptyList(), null, null, true).map { it.words }); assertEquals(listOf(R.string.watch_why_home_x), whySeen(one, false, emptyList(), "Boats", null, true).map { it.words }) }

    @Test fun thePhonesOwnVideosAreFoundOnceWhereTheyAreNearest() { val a = video("a", "Blue whales"); val b = video("b", "Whale song"); val all = foundHere("whale", emptyList(), listOf(WatchPlace(a, 0, 0, 1), WatchPlace(b, 0, 0, 1)), listOf(a), listOf(MomentMark(b, 5_000, "the deep call", 1)))
        assertEquals(listOf("b" to HereFrom.Marked, "a" to HereFrom.Past), all.map { it.video.id to it.from }); assertEquals(5_000L, all.first().atMs); assertEquals(1, foundHere("deep whale", emptyList(), listOf(WatchPlace(b, 0, 0, 1)), emptyList(), listOf(MomentMark(b, 5_000, "the deep call", 1))).size); assertTrue(foundHere("  ", emptyList(), listOf(WatchPlace(a, 0, 0, 1)), emptyList(), emptyList()).isEmpty()) }

    @Test fun aLimitCountsAChannelOrAWholeGroup() { val group = Circle("g", "Games", listOf(WatchChannel(id(1), "A"), WatchChannel(id(2), "B"))); val spent = mapOf(id(1) to 8 * 60_000L, id(2) to 7 * 60_000L); val limits = listOf(DayLimit("g", "Games", 15), DayLimit(id(1), "A", 10))
        assertEquals("g", limitReached(id(2), limits, listOf(group), spent)?.of); assertNull(limitReached(id(1), limits.drop(1), listOf(group), spent)); assertNull(limitReached(id(3), limits, listOf(group), spent)); assertNull(limitReached(id(1), listOf(DayLimit(id(1), "A", 0)), emptyList(), spent)) }

    @Test fun timeIsAddedUpByChannelAndDay() {
        val out = mutableListOf<SpentOn>()
        var day = 10L
        val clock = SpentClock({ out.add(it); store.addSpent("me", it) }, { day })
        repeat(5) { clock.add("a", "A", 5_000) }
        assertEquals(25_000L, clock.pending("a"))
        clock.add("b", "B", 5_000)
        assertEquals(listOf("a" to 25_000L), out.map { it.channel to it.ms })
        day = 11
        clock.add("b", "B", 5_000)
        clock.flush()
        assertEquals(listOf(10L, 10L, 11L), out.map { it.day })
        store.addSpent("me", SpentOn(10, "a", "", 1_000))
        val a = store.spent("me", 10).single { it.channel == "a" }
        assertEquals(26_000L, a.ms); assertEquals("A", a.name); assertEquals(1, store.spent("me", 11).size)
    }

    @Test fun onlyNewVideosAreDownloadedByThemselves() { val all = listOf(Upload("old", "", 50), Upload("new", "", 150), Upload("had", "", 160), Upload("short", "", 170, short = true), Upload("newer", "", 180)); assertEquals(listOf("newer", "new"), toFetch(all, 100, setOf("had")).map { it.id }) }

    @Test fun hiddenWordsHideCommentsToo() { val one = WatchComment("1", "@fan", null, null, "What a GREAT match"); assertTrue(one.names(listOf("great"))); assertTrue(one.names(listOf("FAN"))); assertFalse(one.names(listOf("goal"))); assertFalse(one.names(emptyList())) }

    @Test fun aWordAgainstAChannelIsOnlyTakenFromAMenuOfSuggestions() {
        fun item(sign: String, token: String) = """{"menuServiceItemRenderer":{"icon":{"iconType":"$sign"},"serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":"$token"}}}}"""
        fun page(items: String) = Json.parseToJsonElement("""{"videoRenderer":{"videoId":"aaaaaaaaaaa","title":{"simpleText":"T"},"menu":{"menuRenderer":{"items":[$items]}}}}""")
        val both = readPage(page(item("NOT_INTERESTED", "one") + "," + item("REMOVE", "two"))).videos.single()
        assertEquals("one" to "two", both.refuse to both.refuseMaker)
        assertNull(readPage(page(item("REMOVE", "two"))).videos.single().refuseMaker)
    }
}
