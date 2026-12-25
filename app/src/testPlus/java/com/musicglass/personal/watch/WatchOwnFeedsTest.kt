package com.musicglass.personal.watch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The feeds a user describes: what is understood of the words, what is let through, how searches are mixed, and that they are kept. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchOwnFeedsTest {
    private fun subjects(words: String) = feedPlanOf(words).subjects

    @Test fun aSubjectWithItsLimits() {
        val plan = feedPlanOf("calm woodworking without talking, under 20 minutes"); assertEquals(FeedPlan(listOf("calm woodworking"), longest = 1200, without = listOf("talking")), plan)
        assertEquals("calm woodworking no talking", plan.asks("calm woodworking")); assertEquals("tea -coffee -\"green tea\"", FeedPlan(without = listOf("coffee", "green tea")).asks("tea"))
    }
    @Test fun lengthsInTheirManyWords() {
        fun long(words: String) = feedPlanOf("tea $words").let { it.shortest to it.longest }
        assertEquals(0 to 600, long("no longer than 10 minutes")); assertEquals(0 to 300, long("5 minutes or less")); assertEquals(3600 to 0, long("over an hour")); assertEquals(1800 to 0, long("at least half an hour")); assertEquals(600 to 0, long("no less than 10 min"))
        assertEquals(300 to 900, long("between 5 and 15 minutes")); assertEquals(600 to 1200, long("10-20 minutes long")); assertEquals(600 to 0, long("longer than 10 minutes")); assertEquals(0 to 0, long("in 3 cups"))
    }
    @Test fun agesKindsAndWhoIsFollowed() {
        assertEquals(7, feedPlanOf("chess from this week").days); assertEquals(3, feedPlanOf("chess in the last 3 days").days); assertEquals(31, feedPlanOf("chess, past month").days); assertEquals(1, feedPlanOf("chess today").days); assertEquals(0, feedPlanOf("the last of us").days)
        assertTrue(feedPlanOf("only shorts about cats").shorts); assertFalse(feedPlanOf("cats, no shorts").shorts); assertTrue(feedPlanOf("cats, no shorts").without.isEmpty())
        val plan = feedPlanOf("chess, no live streams or music, only from channels I follow"); assertEquals(FeedPlan(listOf("chess"), noLive = true, followed = true, without = listOf("music")), plan)
        assertEquals(FeedPlan(followed = true), feedPlanOf("new videos from my subscriptions")); assertTrue(feedPlanOf("only channels I'm subscribed to").any); assertFalse(feedPlanOf("without music").any); assertFalse(feedPlanOf("  ").any)
    }
    @Test fun subjectsComeApartWhereTheyShould() {
        assertEquals(listOf("pottery", "glass blowing"), subjects("I want to see videos about pottery and glass blowing")); assertEquals(listOf("how planes take off and land"), subjects("how planes take off and land")); assertEquals(listOf("black and white photography"), subjects("Black and white photography").map { it.lowercase() })
        assertEquals(listOf("a1", "b2", "c3", "d4"), subjects("a1, b2; c3 or d4 plus e5")); assertEquals(listOf("music videos"), subjects("music videos")); assertEquals(listOf("tea"), subjects("tea, Tea")); assertEquals(listOf("No Man's Sky"), subjects("No Man's Sky")); assertEquals(listOf("rain"), subjects("rain without talking and without music"))
    }
    @Test fun onlyWhatFitsIsLetThrough() {
        val plan = feedPlanOf("tea, no talking, under 10 minutes, this week, no live"); fun video(title: String = "Tea", seconds: Int = 300, age: String = "2 days ago", live: Boolean = false, channel: String = "Rosa") = WatchVideo("aaaaaaaaaaa", title, channel, seconds = seconds, age = age, live = live)
        assertTrue(plan.keeps(video())); assertTrue(plan.keeps(video(age = "1 week ago"))); assertTrue(plan.keeps(video(seconds = 0, age = ""))); assertFalse(plan.keeps(video(seconds = 601))); assertFalse(plan.keeps(video(age = "2 weeks ago"))); assertFalse(plan.keeps(video(live = true, seconds = 0)))
        assertFalse(plan.keeps(video("Talking about tea"))); assertTrue(plan.keeps(video("Tea | No Talking"))); assertTrue(plan.keeps(video("Tea without music or talking"))); assertFalse(plan.keeps(video(channel = "Talking Tea"))); assertFalse(plan.keeps(video().copy(short = true)))
    }
    @Test fun theSearchesAreNarrowedOnlyWhereThatIsSafe() {
        assertEquals(mapOf(SiftPart.Type to 1), feedPlanOf("tea under 20 minutes").sift.given); assertEquals(mapOf(SiftPart.Type to 1, SiftPart.Length to 2, SiftPart.Date to 3), feedPlanOf("tea over 30 minutes this week").sift.given); assertEquals(mapOf(SiftPart.Type to 9), feedPlanOf("tea, only shorts").sift.given)
    }

    private fun video(id: String, seconds: Int = 60, watched: Int = 0) = WatchVideo(id.padEnd(11, 'x'), "Tea", seconds = seconds, watched = watched)
    private fun page(next: String?, vararg all: WatchVideo) = Result.success(WatchPage(listOf(WatchShelf("", all.toList())), next))
    @Test fun searchesAreMixedAndNothingComesTwice() = runBlocking {
        val asked = ArrayList<String?>(); val seen = setOf(video("s").id)
        val mixer = FeedMixer(FeedPlan(listOf("tea"), longest = 100), { seen }) { listOf(FeedSource { token -> asked += token; if (token == null) page("n", video("a"), video("b"), video("s"), video("w", watched = 40)) else page(null, video("e")) }, FeedSource { page(null, video("c"), video("a"), video("l", seconds = 900)) }) }
        val first = mixer.load(null).getOrThrow(); assertEquals(listOf("a", "c", "b"), first.videos.map { it.id.take(1) }); val more = mixer.load(first.next).getOrThrow(); assertEquals(listOf("e"), more.videos.map { it.id.take(1) }); assertNull(more.next); assertEquals(listOf(null, "n"), asked)
    }
    @Test fun aFeedThatFindsNothingStopsAsking() = runBlocking {
        var asked = 0; val mixer = FeedMixer(FeedPlan(listOf("tea"), longest = 10), { emptySet() }) { listOf(FeedSource { asked++; page("n$asked", video("a", seconds = 99)) }) }
        var token = mixer.load(null).getOrThrow().next; var pages = 1; while (token != null) { token = mixer.load(token).getOrThrow().next; pages++ }; assertEquals(2, pages); assertEquals(4, asked)
    }
    @Test fun oneSearchThatFailsDoesNotEndTheFeed() = runBlocking {
        val half = FeedMixer(FeedPlan(listOf("tea")), { emptySet() }) { listOf(FeedSource { Result.failure(IOException("away")) }, FeedSource { page(null, video("a")) }) }.load(null).getOrThrow(); assertEquals(1, half.videos.size); assertTrue(half.next != null)
        assertTrue(FeedMixer(FeedPlan(listOf("tea")), { emptySet() }) { listOf(FeedSource { Result.failure(IOException("away")) }) }.load(null).isFailure)
    }
    @Test fun feedsAreKeptForEachAccountInTheirOrder() {
        val context = ApplicationProvider.getApplicationContext<Context>(); prefs(context).edit().clear().commit(); val feeds = OwnFeeds(context, "one"); repeat(OwnFeeds.MOST) { assertTrue(feeds.put(OwnFeed("$it", "Feed \"$it\"", "tea, $it\nmore"))) }
        assertFalse("No room for a ninth", feeds.put(OwnFeed("9", "Nine", "tea"))); assertTrue(feeds.put(OwnFeed("0", "New", "coffee"))); feeds.move("0", 1); feeds.move("0", -9); feeds.drop("7")
        assertEquals(listOf("1", "0", "2", "3", "4", "5", "6"), feeds.all.map { it.id }); assertEquals(feeds.all, OwnFeeds(context, "one").all); assertTrue(OwnFeeds(context, "two").all.isEmpty()); assertEquals(emptyList<OwnFeed>(), readOwnFeeds("no list"))
    }
}
