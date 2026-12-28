package com.musicglass.personal.watch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.ProviderHttpException
import com.musicglass.personal.ProviderWorld
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchCatalogTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    @After fun close() { world?.close() }
    private fun fixture(name: String) = javaClass.getResource("/watch/$name.json")!!.readText()
    private fun watch(signedIn: Boolean = false, route: (ProviderWorld.Call) -> ProviderWorld.Reply): Pair<WatchCatalog, ProviderWorld> {
        val w = ProviderWorld(context, signedIn, "123").also { world = it; it.route = route }
        return WatchCatalog(w.provider.sessionManager) to w
    }

    @Test fun aSearchAsksTheOrdinaryYouTubeAndItsNextPageAsksForNothingTwice() = runBlocking {
        val (catalog, w) = watch { ProviderWorld.Reply(fixture("search")) }
        val page = catalog.search("sailing storm", WatchFilter.Videos).getOrThrow().page
        val asked = w.calls.last { it.endpoint == "search" }
        assertEquals("WEB", (asked.body["context"]["client"]["clientName"]).string); assertEquals("sailing storm", asked.field("query")); assertEquals(WatchFilter.Videos.params, asked.field("params"))
        catalog.search("sailing storm", WatchFilter.Videos, page.next).getOrThrow()
        val more = w.calls.last { it.endpoint == "search" }
        assertEquals(page.next, more.continuation); assertEquals("The token already says what was searched", null, more.field("query"))
    }

    private val begun = """{"replacementEndpoint":{"reelWatchEndpoint":{"videoId":"aqz-KE-bpKQ"}},"sequenceContinuation":"ROW"}"""
    private fun ProviderWorld.reels() = calls.filter { "reel_" in it.endpoint }
    private fun ProviderWorld.Call.says(name: String) = headers.firstOrNull { it.first.equals(name, ignoreCase = true) }?.second

    @Test fun shortsAreThoseOfWhoeverIsSignedIn() = runBlocking {
        val (catalog, w) = watch(signedIn = true) { call -> ProviderWorld.Reply(if ("reel_item_watch" in call.endpoint) begun else fixture("reel")) }
        val page = catalog.shorts().getOrThrow(); val (first, row) = w.reels()
        assertEquals("YouTube's first one leads", listOf("aqz-KE-bpKQ", "ToPuVvVi6Sg"), page.items.map { (it as WatchShort).id })
        assertEquals("REEL_WATCH_INPUT_TYPE_SEEDLESS", first.field("inputType")); assertEquals("ROW", row.field("sequenceParams"))
        listOf(first, row).forEach { assertTrue("Each says who asks", it.says("Authorization").orEmpty().startsWith("SAPISIDHASH ")); assertTrue(!it.says("Cookie").isNullOrBlank()) }
        catalog.shorts(page.next).getOrThrow(); val more = w.reels().last()
        assertEquals(page.next, more.field("continuation")); assertTrue(more.says("Authorization").orEmpty().startsWith("SAPISIDHASH "))
    }

    @Test fun shortsComeWithoutAnAccountAndWhenTheirBeginningIsRefused() = runBlocking {
        val (catalog, w) = watch { call -> if ("reel_item_watch" in call.endpoint) ProviderWorld.Reply("{}", 400) else ProviderWorld.Reply(fixture("reel")) }
        assertEquals(1, catalog.shorts().getOrThrow().items.size); assertEquals("CA8%3D", w.reels().last().field("sequenceParams"))
        w.reels().forEach { assertEquals(null, it.says("Authorization")); assertEquals(null, it.says("Cookie")) }
    }

    private val trials = "CMPJ" + "b".repeat(600)
    private fun ProviderWorld.Call.trials() = body["context"]["client"]["configInfo"]["appInstallData"].string
    @Test fun commentsAreAskedForAsTheSiteAsksSoThatTheyComeAsATree() = runBlocking {
        val (catalog, w) = watch { call -> if ("sw.js_data" in call.endpoint) ProviderWorld.Reply(")]}'\n[\"$trials\"]") else ProviderWorld.Reply(fixture("replies_tree")) }
        assertEquals(10, catalog.comments("T").getOrThrow().list.size); catalog.comments("U").getOrThrow()
        val asked = w.calls.filter { it.endpoint == "next" }; assertEquals(listOf(trials, trials), asked.map { it.trials() }); assertEquals("Once is enough", 1, w.calls.count { "sw.js_data" in it.endpoint })
    }
    @Test fun commentsComeAllTheSameWhenYouTubeWantsNoneOfIt() = runBlocking {
        val (catalog, w) = watch { call -> if ("sw.js_data" in call.endpoint) ProviderWorld.Reply("[\"$trials\"]") else if (call.trials() != null) ProviderWorld.Reply("{}", 400) else ProviderWorld.Reply(fixture("comments")) }
        assertTrue(catalog.comments("T").getOrThrow().list.isNotEmpty()); catalog.comments("U").getOrThrow()
        assertEquals("Asked with it once, and never again", listOf(trials, null, null), w.calls.filter { it.endpoint == "next" }.map { it.trials() })
    }

    @Test fun aRefusalIsAFailureAndNotAnEmptyPage() = runBlocking {
        val (catalog, _) = watch { ProviderWorld.Reply("{}", 429) }
        val failed = catalog.list(WatchList.Home).exceptionOrNull()
        assertTrue("$failed", generateSequence(failed) { it.cause }.any { it is ProviderHttpException } || failed != null)
        assertTrue(catalog.details("aqz-KE-bpKQ").isFailure)
    }

    @Test fun anAnswerForAnAccountThatLeftIsDropped() = runBlocking {
        lateinit var w: ProviderWorld
        val made = watch(signedIn = true) { call -> if (call.endpoint == "browse") w.provider.signOut(); ProviderWorld.Reply(fixture("channel_videos")) }
        w = made.second
        assertTrue(made.first.list(WatchList.Subscriptions).isFailure)
    }

    @Test fun theVideoPageAndItsCommentsComeFromTokens() = runBlocking {
        val (catalog, w) = watch { call -> ProviderWorld.Reply(fixture(if (call.continuation == null) "next" else "comments")) }
        val page = catalog.details("aqz-KE-bpKQ").getOrThrow()
        assertEquals("5,283", catalog.comments(page.comments!!).getOrThrow().count)
        assertEquals(page.comments, w.calls.last { it.endpoint == "next" }.continuation)
    }
    @Test fun earlierSearchesAreAskedForInTheAccountsNameAndAreMissedQuietly() = runBlocking {
        val own = """window.google.ac.h(["",[["Sails",35,[39],{"du":"/complete/deleteitems?delq=sails"}],["boats",0,[512]]]])"""
        val page = """<html>"DATASYNC_ID":"123||","SBOX_SETTINGS":{"PSUGGEST_TOKEN":"TOK","SESSION_INDEX":"0"},"x":{}"""
        var (catalog, w) = watch(signedIn = true) { ProviderWorld.Reply(if (it.endpoint == "/account") page else if (it.says("Authorization") == null) """x(["",[],{}])""" else own) }; assertEquals(listOf("Sails"), catalog.searched().map { it.words }); val asked = w.calls.last()
        assertEquals("www.youtube.com", asked.host); assertEquals("", asked.query["q"]); assertTrue(asked.says("Authorization").orEmpty().startsWith("SAPISIDHASH ")); assertTrue(!asked.says("Cookie").isNullOrBlank()); w.close()
        watch(signedIn = true) { ProviderWorld.Reply("<html>", 403) }.let { (c, other) -> assertEquals(emptyList<AskedBefore>(), c.searched()); other.close() }
        watch(signedIn = true) { ProviderWorld.Reply("not a list") }.let { (c, other) -> assertEquals(emptyList<AskedBefore>(), c.searched()); other.close() }
        context.getSharedPreferences("watch_searches", Context.MODE_PRIVATE).edit().clear().commit()
        watch(signedIn = true) { ProviderWorld.Reply(own) }.let { (c, other) -> assertEquals("Without a page that says whose they are nobody's are shown", emptyList<AskedBefore>(), c.searched()); other.close() }
        watch { error("asked") }.let { (c, other) -> assertEquals(emptyList<AskedBefore>(), c.searched()); assertTrue(other.calls.isEmpty()) }
    }
    @Test fun whoIsLiveComesFromTheListAtTheSide() = runBlocking {
        val guide = """{"items":[{"guideSubscriptionsSectionRenderer":{"items":[{"guideEntryRenderer":{"navigationEndpoint":{"browseEndpoint":{"browseId":"UCaaaaaaaaaaaaaaaaaaaaaa"}},"badges":{"liveBroadcasting":true}}},{"guideEntryRenderer":{"navigationEndpoint":{"browseEndpoint":{"browseId":"UCbbbbbbbbbbbbbbbbbbbbbb"}},"badges":{"liveBroadcasting":false}}}]}}]}"""
        val (catalog, w) = watch(signedIn = true) { ProviderWorld.Reply(guide) }; catalog.learnLive(); assertEquals("guide", w.calls.last().endpoint); assertEquals(true, catalog.live["UCaaaaaaaaaaaaaaaaaaaaaa"]); assertEquals(false, catalog.live["UCbbbbbbbbbbbbbbbbbbbbbb"])
    }
    @Test fun viewersAreCountedAgainWithWhatTheLastAnswerGave() = runBlocking {
        val (catalog, w) = watch { ProviderWorld.Reply("""{"continuation":{"timedContinuationData":{"timeoutMs":10000,"continuation":"N1"}},"actions":[{"updateViewershipAction":{"viewCount":{"videoViewCountRenderer":{"viewCount":{"simpleText":"4,857 watching now"}}}}}]}""") }
        assertEquals(Viewers("4,857 watching now", "N1", 10_000), catalog.viewers("dQw4w9WgXcQ", null).getOrThrow()); assertEquals("updated_metadata", w.calls.last().endpoint); assertEquals("dQw4w9WgXcQ", w.calls.last().field("videoId"))
        catalog.viewers("dQw4w9WgXcQ", "N1").getOrThrow(); assertEquals("N1", w.calls.last().continuation)
    }
}
