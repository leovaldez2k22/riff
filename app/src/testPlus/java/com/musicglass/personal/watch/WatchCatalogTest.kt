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
        val w = ProviderWorld(context, signedIn).also { world = it; it.route = route }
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
}
