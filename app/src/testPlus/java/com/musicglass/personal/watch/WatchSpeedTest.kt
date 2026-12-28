package com.musicglass.personal.watch

import androidx.compose.runtime.snapshots.Snapshot
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.ProviderTrack
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What keeps Watch quick: that work is done for what changed and not for everything, and that something shows before all of it is there. */
@RunWith(RobolectricTestRunner::class)
class WatchSpeedTest {
    private fun store() = WatchStore(ApplicationProvider.getApplicationContext(), null)
    private fun saw(store: WatchStore, id: String, placeMs: Long, at: Long) = store.watched("me", ProviderTrack(id, "Boats", "", null), placeMs, 600_000, at)
    private fun video(n: Int, title: String = "Video $n") = WatchVideo("video$n".padEnd(11, '0'), title, "Someone")
    private fun page(vararg n: Int, next: String? = null) = WatchPage(listOf(WatchShelf("", n.map { video(it) })), next)

    @Test fun onlyWhatWasReadCounts() { val store = store()
        val (_, places) = store.noting { places("me") }; val (_, both) = store.noting { hidden("me") to things("me", ThingKind.Mark) }
        store.keep("me", ThingKind.Data, "1", 1) { put("n", 1) }; store.follow("me", WatchChannel("UC1", "One"), 1); assertFalse(store.outdated(places)); assertFalse(store.outdated(both))
        store.keep("me", ThingKind.Mark, "1", 1) { put("n", 1) }; assertTrue(store.outdated(both)); assertFalse(store.outdated(places))
        saw(store, "aaaaaaaaaaa", 60_000, 1); assertTrue(store.outdated(places)) }
    @Test fun aVideoThatPlaysIsToldInSteps() { val store = store(); saw(store, "aaaaaaaaaaa", 20_000, 1_000)
        val (_, first) = store.noting { places("me") }; for (n in 1..5) saw(store, "aaaaaaaaaaa", 20_000 + n * 5_000L, 1_000 + n * 5_000L); assertFalse(store.outdated(first))
        // It is written down all the same, and told once it stands or another begins.
        assertEquals(45_000L, store.place("me", "aaaaaaaaaaa")); store.settle(); assertTrue(store.outdated(first))
        val (_, then) = store.noting { places("me") }; store.settle(); assertFalse(store.outdated(then)); saw(store, "bbbbbbbbbbb", 20_000, 40_000); assertTrue(store.outdated(then))
        val (_, last) = store.noting { places("me") }; saw(store, "bbbbbbbbbbb", 90_000, 110_000); assertTrue(store.outdated(last)) }
    @Test fun aPageFollowsWhatItReads() = runBlocking { val store = store(); val seen = mutableListOf<Int>()
        val job = launch { store.follows({ followed("me").size }) { seen += it ?: -1 } }; suspend fun until(n: Int) = withTimeout(5_000) { while (seen.size < n) { Snapshot.sendApplyNotifications(); kotlinx.coroutines.delay(10) } }
        until(1); store.follow("me", WatchChannel("UC1", "One"), 1); until(2); store.hide("me", "UC9", true); store.follow("me", WatchChannel("UC2", "Two"), 2); until(3); job.cancel(); assertEquals(listOf(0, 1, 2), seen) }

    @Test fun theLastPageStandsUntilTheNewOneCame() { val answer = CompletableDeferred<Result<WatchPage>>(); val kept = mutableListOf<WatchPage>()
        val feed = WatchFeed(CoroutineScope(Dispatchers.Unconfined), FeedMemory({ page(1, 2) }) { kept += it }) { answer.await() }; feed.start(); assertEquals(2, feed.page!!.items.size); assertTrue(feed.early && feed.loading)
        var renewed = 0; feed.renewed = { renewed++ }; answer.complete(Result.success(page(3, 1, next = "t"))); assertEquals(listOf(video(3), video(1)), feed.page!!.items); assertEquals(1, renewed); assertFalse(feed.early); assertEquals("t", kept.single().next) }
    @Test fun nothingChangesUnderAFinger() { val answer = CompletableDeferred<Result<WatchPage>>(); val feed = WatchFeed(CoroutineScope(Dispatchers.Unconfined), FeedMemory({ page(1, 2) }) {}) { answer.await() }; feed.goneDown = { true }; feed.start()
        answer.complete(Result.success(page(3, 1, next = "t"))); assertEquals(listOf(video(1), video(2), video(3)), feed.page!!.items); assertEquals("t", feed.page!!.next) }
    @Test fun withoutAnAnswerTheLastPageIsNotLeftStanding() { val answer = CompletableDeferred<Result<WatchPage>>(); val feed = WatchFeed(CoroutineScope(Dispatchers.Unconfined), FeedMemory({ page(1) }) { throw AssertionError() }) { answer.await() }; feed.start()
        answer.complete(Result.failure(IllegalStateException("offline"))); assertNull(feed.page); assertEquals("offline", feed.failure!!.message) }
    @Test fun whatIsAskedForAnewIsShownFromItsTopAndMakesRoomThere() { val answers = ArrayDeque(listOf(page(*IntArray(20) { it + 11 }, next = "t"), page(*IntArray(20) { it + 11 }, next = "t"), page(11, 12, 90)))
        val feed = WatchFeed(CoroutineScope(Dispatchers.Unconfined), mixes = true) { Result.success(answers.removeFirst()) }; var renewed = 0; feed.renewed = { renewed++ }; feed.goneDown = { true }; feed.start(); assertEquals(0, renewed); assertEquals(video(11), feed.page!!.items.first())
        feed.start(again = true); assertEquals(1, renewed); assertEquals("What was not at the top comes first", (23..30).toList() + (11..22), feed.page!!.items.map { one -> (11..90).first { video(it) == one } }); assertEquals("t", feed.page!!.next)
        feed.start(again = true); assertEquals(listOf(video(90)), feed.page!!.items.take(1)); assertEquals(3, feed.page!!.items.size) }
    @Test fun aListInAnOrderOfItsOwnKeepsIt() { val feed = WatchFeed(CoroutineScope(Dispatchers.Unconfined)) { Result.success(page(1, 2, 3)) }; feed.start(); feed.start(again = true); assertEquals(listOf(video(1), video(2), video(3)), feed.page!!.items) }
    @Test fun whatTheLastTimeShowedIsNotOnTopAgain() { val kept = mutableListOf<WatchPage>(); val feed = WatchFeed(CoroutineScope(Dispatchers.Unconfined), FeedMemory({ page(1, 2) }) { kept += it }, mixes = true) { Result.success(page(1, 2, 3)) }; feed.start()
        assertEquals(listOf(video(3), video(1), video(2)), feed.page!!.items); assertEquals("The next time goes by what was seen", feed.page!!.items, kept.single().items) }
    @Test fun aRefreshSaysThatItIsOnItsWayAndWhenItCameToNothing() { var answer = CompletableDeferred(Result.success(page(1))); val feed = WatchFeed(CoroutineScope(Dispatchers.Unconfined)) { answer.await() }; feed.start(); assertFalse(feed.refreshing)
        answer = CompletableDeferred(); val said = mutableListOf<String?>(); feed.refused = { said += it.message }; feed.start(again = true); assertTrue(feed.refreshing)
        answer.complete(Result.failure(IllegalStateException("offline"))); assertFalse(feed.refreshing); assertEquals(listOf<String?>("offline"), said); assertEquals(listOf(video(1)), feed.page!!.items); assertNull(feed.failure) }
    @Test fun comeBackToAfterAWhileItIsLoadedAnew() { var minutes = 0L; var asked = 0; val feed = WatchFeed(CoroutineScope(Dispatchers.Unconfined), now = { minutes * 60_000_000_000 }) { asked++; Result.success(page(1)) }; feed.startOld(); assertEquals(0, asked); feed.start()
        minutes = 10; feed.startOld(); assertEquals(1, asked); minutes = 40; feed.goneDown = { true }; feed.startOld(); assertEquals("They are reading further down", 1, asked); feed.goneDown = { false }; feed.startOld(); assertEquals(2, asked)
        feed.goneDown = { true }; minutes = 300; feed.startOld(); assertEquals(3, asked) }
    @Test fun whatComesLateIsNotShownOverTheNewPage() { val memory = CompletableDeferred<WatchPage>(); val feed = WatchFeed(CoroutineScope(Dispatchers.Unconfined), FeedMemory({ memory.await() }) {}) { Result.success(page(3)) }; feed.start(); memory.complete(page(1)); assertEquals(listOf(video(3)), feed.page!!.items) }

    @Test fun pagesAreKeptForTheirAccountAndNotForLong() { val folder = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "firsts"); var now = System.currentTimeMillis(); val firsts = FirstPages(folder) { now }
        val whole = video(1).copy(channelId = "UC1", avatar = "https://example.com/a", views = "1K views", age = "1 day ago", seconds = 61, watched = 5, marks = listOf("4K"), makers = listOf("UC1", "UC2"), verified = true)
        firsts.keep("me", "home", WatchPage(listOf(WatchShelf("", listOf(whole.copy(refuse = "x"), WatchShort("short000000", "S"), video(2).copy(live = true), WatchChannel("UC1", "One")))), next = "t"))
        assertEquals(WatchPage(listOf(WatchShelf("", listOf(whole, WatchShort("short000000", "S"))))), firsts.read("me", "home")); assertNull(firsts.read("you", "home")); assertNull(firsts.read("me", "subs"))
        now += 3 * 86_400_000L; assertNull(firsts.read("me", "home")); now -= 3 * 86_400_000L; firsts.drop("me", "home"); assertNull(firsts.read("me", "home")) }

    @Test fun theSlowestDoesNotHoldBackTheOthers() = runBlocking { val all = List(6) { CompletableDeferred<Result<List<Int>>>() }; val early = mutableListOf<List<List<Int>>>(); val whole = async { all.allOrSome { early += it } }; yield()
        all[4].complete(Result.success(listOf(4))); all[0].complete(Result.failure(IllegalStateException())); repeat(3) { yield() }; assertTrue(early.isEmpty()); all[1].complete(Result.success(listOf(1))); repeat(3) { yield() }; assertEquals(listOf(listOf(listOf(1), listOf(4))), early)
        listOf(2, 3, 5).forEach { all[it].complete(Result.success(listOf(it))) }; assertEquals(6, whole.await().size); assertEquals(1, early.size) }

    @Test fun aRestIsNoJump() { val undo = SeekUndo(); undo.at("a", 60_000, 0, 1f); undo.rested(100_000); assertFalse(undo.at("a", 60_500, 100_500, 1f)); undo.rested(200_000); assertTrue(undo.at("a", 200_000, 200_100, 1f)); assertEquals(60_500L, undo.from) }
    @Test fun manyKindsAreFoundInOneWalk() { val tree = Json.parseToJsonElement("""{"x":{"b":{"id":"1","a":{"id":"2"}}},"y":[{"a":{"id":"3"}},{"c":{"id":"4"}}]}"""); val found = tree.firsts(setOf("a", "b", "c", "d"))
        for (key in listOf("a", "b", "c", "d")) assertEquals(tree.first(key), found[key]) }
}
