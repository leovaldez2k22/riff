package com.musicglass.personal.watch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.ProviderTrack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What Watch keeps on the phone, how its lists grow, and where the user is in it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val store by lazy { WatchStore(context, null) }
    @After fun close() = store.close()
    private fun track(id: String, live: Boolean = false) = ProviderTrack(id, "Title $id", "Channel", null, "UC$id", isLive = live)

    @Test fun aVideoIsKeptOnceWithItsNewestPlaceAndWrongTapsAreNot() {
        store.watched("a", track("aaaaaaaaaaa"), 4_000, 600_000, 1); assertTrue(store.places("a").isEmpty())
        store.watched("a", track("aaaaaaaaaaa"), 60_000, 600_000, 2); store.watched("a", track("bbbbbbbbbbb"), 30_000, 600_000, 3); store.watched("a", track("aaaaaaaaaaa"), 300_000, 600_000, 4)
        store.watched("a", track("ccccccccccc", live = true), 300_000, 600_000, 5)
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), store.places("a").map { it.video.id }); assertEquals(50, store.places("a").first().video.watched)
        assertEquals(300_000, store.place("a", "aaaaaaaaaaa")); assertTrue("Another account sees none of it", store.places("b").isEmpty()); assertEquals(0, store.place("b", "aaaaaaaaaaa"))
    }
    @Test fun aFinishedVideoStartsOver() {
        store.watched("a", track("aaaaaaaaaaa"), 595_000, 600_000, 1)
        assertTrue(store.places("a").single().finished); assertEquals(0, store.place("a", "aaaaaaaaaaa"))
    }
    @Test fun clearingAndFollowingAndHidingStayWithTheirAccount() {
        listOf("a", "b").forEach { store.watched(it, track("aaaaaaaaaaa"), 60_000, 600_000, 1); store.follow(it, WatchChannel("UC1", "One"), 1); store.hide(it, "UC9", true) }
        val before = store.revision; store.clear("a"); store.unfollow("a", "UC1"); store.hide("a", "UC9", false); assertEquals(before + 3, store.revision)
        assertTrue(store.places("a").isEmpty() && store.followed("a").isEmpty() && store.hidden("a").isEmpty())
        assertEquals(1, store.places("b").size); assertEquals("One", store.followed("b").single().name); assertEquals(setOf("UC9"), store.hidden("b"))
    }

    private fun page(vararg ids: String, next: String? = null) = WatchPage(listOf(WatchShelf("", ids.map { WatchVideo(it, it) })), next)
    private fun WatchFeed.ids() = page?.videos?.map { it.id }
    @Test fun aListGrowsWithoutRepeatsAndStopsWhenNothingNewComes() {
        val asked = mutableListOf<String?>()
        val feed = WatchFeed(CoroutineScope(Dispatchers.Unconfined)) { token -> asked += token; Result.success(when (token) { null -> page("1", "2", "1", next = "t1"); "t1" -> page("2", "3", next = "t2"); else -> page("3", next = "t2") }) }
        feed.start(); feed.start(); feed.more(); assertEquals(listOf("1", "2", "3"), feed.ids())
        feed.more(); feed.more(); feed.more(); assertEquals(listOf(null, "t1", "t2"), asked); assertNull(feed.page?.next)
    }
    @Test fun aFailedPageKeepsWhatWasThereAndIsAskedAgainOnlyWhenTheUserSays() {
        var works = false; var calls = 0
        val feed = WatchFeed(CoroutineScope(Dispatchers.Unconfined)) { token -> calls++; if (token == null) Result.success(page("1", next = "t")) else if (works) Result.success(page("2")) else Result.failure(IllegalStateException("no")) }
        feed.start(); feed.more(); feed.more(); assertEquals(2, calls); assertEquals("no", feed.failure?.message); assertEquals(listOf("1"), feed.ids())
        works = true; feed.retry(); assertEquals(listOf("1", "2"), feed.ids()); assertNull(feed.failure)
    }
    @Test fun aNewerRequestReplacesAnOlderOne() {
        val slow = CompletableDeferred<Result<WatchPage>>(); var first = true
        val feed = WatchFeed(CoroutineScope(Dispatchers.Unconfined)) { if (first) { first = false; slow.await() } else Result.success(page("new")) }
        feed.start(); feed.start(again = true); slow.complete(Result.success(page("old"))); assertEquals(listOf("new"), feed.ids()); assertFalse(feed.loading)
    }
    @Test fun hiddenVideosAndChannelsAreLeftOutAndTopicsTakeTurns() {
        val page = WatchPage(listOf(WatchShelf("", listOf(WatchVideo("1", "1", channelId = "UC1"), WatchVideo("2", "2", channelId = "UC2"), WatchShort("3", "3", channelId = "UC1")))))
        assertEquals(listOf("v:2"), page.without(setOf("UC1")).items.map { it.key }.map { "v:" + it.takeLast(1) }); assertTrue(page.without(setOf("1", "2", "3")).shelves.isEmpty())
        assertEquals(listOf(1, 4, 2, 3), interleaved(listOf(listOf(1, 2, 3), listOf(4))))
    }

    @Test fun eachTabKeepsItsPagesAndTheyComeBackAfterTheAppWasClosed() {
        val nav = WatchNav(); nav.open(WatchRoute.Channel("UC1", "One: two")); nav.open(WatchRoute.Playlist("PL1", "List")); nav.choose(WatchRoot.You); nav.open(WatchRoute.History)
        val saved = with(WatchNav.Saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(nav) }!!; val back = WatchNav.Saver.restore(saved)!!
        assertEquals(WatchRoot.You, back.root); assertEquals(WatchRoute.History, back.route); back.back(); assertNull(back.route); back.back()
        assertEquals(WatchRoot.Home, back.root); assertEquals(WatchRoute.Playlist("PL1", "List"), back.route); back.back(); assertEquals(WatchRoute.Channel("UC1", "One: two"), back.route)
        back.choose(WatchRoot.Home); assertNull("The open tab tapped again goes to its root", back.route); val was = back.again; back.choose(WatchRoot.Home); assertEquals(was + 1, back.again); assertFalse(back.canGoBack)
    }

    @Test fun linksTimesAndAgesAreRead() {
        listOf("https://youtu.be/aqz-KE-bpKQ?si=x", "https://www.youtube.com/watch?list=PL1&v=aqz-KE-bpKQ", "youtube.com/shorts/aqz-KE-bpKQ", "https://m.youtube.com/live/aqz-KE-bpKQ").forEach { assertEquals(it, "aqz-KE-bpKQ", linkedVideo(it)) }
        assertNull(linkedVideo("sailing storm")); assertNull(linkedVideo("https://www.youtube.com/@channel"))
        assertEquals(listOf(83, 3723), timesIn("at 1:23 and 1:02:03, not 12:345 or 1.23").map { it.second })
        assertEquals(listOf("5 minutes ago", "3 hours ago", "Streamed 2 days ago", "1 year ago"), listOf("1 year ago", "3 hours ago", "Streamed 2 days ago", "5 minutes ago").sortedBy(::ageOf))
    }
    @Test fun theLastSearchesAreKeptOnceNewestFirst() {
        keepWords(context, "one", listOf("Storm", "storm", " two\nlines ") + (1..20).map { "w$it" })
        assertEquals(listOf("Storm", "two lines", "w1"), recentWords(context, "one").take(3)); assertEquals(12, recentWords(context, "one").size); assertTrue("Another account knows nothing of them", recentWords(context, "two").isEmpty())
    }
    @Test fun oldHistoryGoesAndWhatIsWatchedAgainStays() {
        store.watched("a", track("aaaaaaaaaaa"), 60_000, 600_000, 1); store.watched("a", track("bbbbbbbbbbb"), 60_000, 600_000, 2); store.watched("b", track("ccccccccccc"), 60_000, 600_000, 1); store.watched("a", track("aaaaaaaaaaa"), 90_000, 600_000, 9)
        store.forgetBefore("a", 5); assertEquals(setOf("aaaaaaaaaaa"), store.places("a").map { it.video.id }.toSet()); assertEquals("Another account keeps its own", setOf("ccccccccccc"), store.places("b").map { it.video.id }.toSet())
    }
}
