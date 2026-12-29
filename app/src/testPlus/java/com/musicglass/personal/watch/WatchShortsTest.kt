package com.musicglass.personal.watch

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.AccessibilitySettings
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.ProviderWorld
import com.musicglass.personal.R
import com.musicglass.personal.ScriptedResolver
import com.musicglass.personal.fixtureStream
import com.musicglass.personal.screenMute
import java.time.Duration
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The Shorts tab with recorded answers: what stands over a Short, how it goes away, and how others come. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchShortsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    private val store by lazy { WatchStore(context, null) }
    private val player = NotedPlayer()
    private val outside = WatchExtras(client = OkHttpClient.Builder().addInterceptor { chain -> Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("")
        .body((if (chain.request().url.encodedPath == "/votes") """{"dislikes":1234}""" else "[]").toResponseBody()).build() }.build())
    @After fun close() { world?.close(); store.close(); screenMute.value = false }

    private fun fixture(name: String) = javaClass.getResource("/watch/$name.json")!!.readText()
    private fun count(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size
    /** Waits also move the phone's own clock, which stands still here, and tell of changes. */
    private fun until(what: () -> Boolean) = compose.waitUntil(20_000) { Snapshot.sendApplyNotifications(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); what() }
    private fun tap(tag: String) { until { count(tag) > 0 }; compose.onAllNodes(hasTestTag(tag)).onFirst().performClick() }
    private fun asked() = world!!.calls.count { it.endpoint.startsWith("reel") }
    /** Opens the tab and waits for its first Short to play. */
    private fun openShorts() {
        PlaybackModes.seen = true
        context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().clear().putStringSet("topics", setOf("Science", "Nature", "Space")).commit()
        val w = ProviderWorld(context, false).also { world = it }
        w.route = { call -> when {
            call.endpoint == "search" -> ProviderWorld.Reply(fixture("search"))
            call.endpoint == "next" -> ProviderWorld.Reply(fixture(if (call.continuation == null) "next" else "comments"))
            call.endpoint == "browse" -> ProviderWorld.Reply(fixture("channel"))
            call.endpoint.startsWith("reel") -> ProviderWorld.Reply(fixture("reel"))
            else -> ProviderWorld.Reply("{}", 404) } }
        repeat(12) { (w.runtime.resolver as ScriptedResolver).enqueue().complete(Result.success(fixtureStream())) }
        compose.setContent { WatchScreen(w.provider, player, AccessibilitySettings(context), store, outside) { } }
        tap("watch_tab:Shorts"); until { player.state.mediaId == "yt:$FIRST" }
    }

    @Test fun aWidePictureIsTheLastToBeTriedAndIsCut() {
        val stills = shortStills(WatchShort("abcdefghijk", "")); assertEquals(WatchShort("abcdefghijk", "").picture, stills.first().address)
        assertTrue("Those of its own shape come first", stills.dropLastWhile { it.wide }.none { it.wide }); assertTrue(stills.any { it.address.endsWith("/oar2.jpg") }); assertTrue(stills.any { it.address.endsWith("/frame0.jpg") })
        assertEquals(listOf(watchPicture("abcdefghijk"), watchPicture("abcdefghijk", large = false)), stills.filter { it.wide }.map { it.address }); assertEquals("Each once", stills.size, stills.distinctBy { it.address }.size)
    }

    @Test fun dislikesStandWithoutASignOfDoubt() {
        assertEquals(null, shortDislikes(null, "10", part = false)); assertEquals(shortNumber(1234), shortDislikes(1234, "10", part = false)); assertFalse(shortDislikes(1234, "10", part = false)!!.startsWith("~"))
        assertEquals("25%", shortDislikes(100, "300", part = true)); assertEquals("No likes to reckon with", shortNumber(100), shortDislikes(100, "", part = true))
    }

    @Test fun theDislikeStandsUnderTheLike() {
        openShorts(); until { count("watch_short_down") > 0 }
        val told = context.getString(R.string.watch_dislikes_x, shortNumber(1234)); until { runCatching { compose.onNodeWithTag("watch_short_down").assertContentDescriptionEquals(told) }.isSuccess }
        val like = compose.onNodeWithTag("watch_short_likes").fetchSemanticsNode().boundsInRoot; val down = compose.onNodeWithTag("watch_short_down").fetchSemanticsNode().boundsInRoot
        assertEquals("Right beneath it", like.bottom, down.top, 1f); assertEquals(like.left, down.left, 1f)
    }

    @Test fun aClearScreenHoldsNothingUntilBackBringsItAgain() {
        openShorts(); until { count("watch_short_down") > 0 }; tap("watch_short_more"); tap("watch_short_clear"); until { count("watch_short_uncover") == 1 && count("watch_short_search") == 0 }
        listOf("watch_short_down", "watch_short_share", "watch_short_line").forEach { assertEquals(it, 0, count(it)) }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; until { count("watch_short_uncover") == 0 && count("watch_short_down") > 0 }; assertEquals("Back only brought the buttons", 1, count("watch_shorts"))
        tap("watch_short_more"); tap("watch_short_clear"); tap("watch_short_uncover"); until { count("watch_short_search") > 0 }
    }

    @Test fun theSilenceOfShortsStaysWithThem() {
        openShorts(); assertEquals("Only while it stands", 0, count("watch_short_mute")); compose.runOnIdle { player.state = player.state.copy(playing = false, wantsPlayback = false) }
        tap("watch_short_mute"); until { screenMute.value }
        tap("watch_tab:Home"); until { count("watch_shorts") == 0 }; assertFalse("Nothing else is silent", screenMute.value)
        tap("watch_tab:Shorts"); until { screenMute.value }
    }

    @Test fun othersComeWithTheTabTappedAgainOrThePagePulled() {
        openShorts(); until { count("watch_short_down") > 0 }; val before = asked(); tap("watch_tab:Shorts"); until { asked() > before }
        repeat(5) { until { true } }; val then = asked(); compose.onNodeWithTag("watch_shorts").performTouchInput { swipeDown(startY = height * .3f, endY = height * .9f) }; until { asked() > then }
        assertTrue(compose.onAllNodes(SemanticsMatcher("a Short") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("watch_short_page:") == true }).fetchSemanticsNodes().isNotEmpty())
    }
    @Test fun aTapOnTheTitleOpensItsPageAndLeavesOnlyThePicture() {
        openShorts(); until { count("watch_short_title") > 0 }; tap("watch_short_title"); until { count("watch_short_info_text") == 1 }
        until { count("watch_short_down") == 0 }; listOf("watch_short_share", "watch_short_search").forEach { assertEquals(it, 0, count(it)) }
        tap("watch_short_info_close"); until { count("watch_short_info_text") == 0 && count("watch_short_down") > 0 }
        tap("watch_short_title"); until { count("watch_short_info_text") == 1 }; compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; until { count("watch_short_info_text") == 0 }; assertEquals("Back only closed the page", 1, count("watch_shorts"))
    }
    @Test fun theCardIsNearlyBlackAndTheWordsAreCutCleanly() {
        val red = shortCardOf(0xFF2020); assertTrue(red.red > red.green && red.red < .15f); val grey = shortCardOf(0x808080); assertEquals(grey.red, grey.blue, .01f)
        assertEquals(4, trimmed("Boat  school", 0, 6)); assertEquals("Never in the middle of a sign", 1, trimmed("a\uD83D\uDE00b", 0, 2)); assertEquals(3, trimmed("abc", 0, 9))
    }
    private companion object { const val FIRST = "ToPuVvVi6Sg" }
}
