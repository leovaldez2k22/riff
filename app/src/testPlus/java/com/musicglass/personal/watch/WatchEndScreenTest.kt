package com.musicglass.personal.watch

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.AccessibilitySettings
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.ProviderWorld
import com.musicglass.personal.ScriptedResolver
import com.musicglass.personal.fixtureStream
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

/** What lies over the end of a video, and the step before one is shared, on a phone's screen with recorded answers in place of YouTube. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchEndScreenTest {
    /** Takes notes, and stands where a test puts it. */
    private class PlacedPlayer(val noted: NotedPlayer) : PlaybackGateway by noted { var at by mutableLongStateOf(0L); override val positionMs: Long get() = at; override fun currentPositionMs(): Long = at }

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null; private val store by lazy { WatchStore(context, null) }; private val player = PlacedPlayer(NotedPlayer())
    private val outside = WatchExtras(client = OkHttpClient.Builder().addInterceptor { chain -> Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("").body("[]".toResponseBody()).build() }.build())
    @After fun close() { world?.close(); store.close() }

    private fun fixture(name: String) = javaClass.getResource("/watch/$name.json")!!.readText()
    private fun some(tag: String) = if (!tag.endsWith(":*")) hasTestTag(tag) else SemanticsMatcher("tag begins with $tag") { node -> node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(tag.dropLast(1)) == true }
    private fun count(tag: String) = compose.onAllNodes(some(tag), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun waitFor(tag: String) = compose.waitUntil(20_000) { count(tag) > 0 }
    private fun waitGone(tag: String) = compose.waitUntil(20_000) { count(tag) == 0 }

    /** Opens the first video that is found and says which one it is; it is ten minutes long. */
    private fun open(ends: Boolean = true): String {
        context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().clear().putStringSet("topics", setOf("Science", "Nature", "Space")).commit(); WatchChoices(context).set(WatchSwitch.Ends, ends)
        val w = ProviderWorld(context, false).also { world = it }
        w.route = { call -> when (call.endpoint) { "search" -> ProviderWorld.Reply(fixture("search")); "next" -> ProviderWorld.Reply(fixture(if (call.continuation == null) "next" else "comments")); else -> ProviderWorld.Reply("{}", 404) } }
        repeat(8) { (w.runtime.resolver as ScriptedResolver).enqueue().complete(Result.success(fixtureStream())) }
        compose.setContent { WatchScreen(w.provider, player, AccessibilitySettings(context), store, outside) {} }
        waitFor("watch_card:*"); compose.onAllNodes(some("watch_card:*")).onFirst().performClick(); waitFor("watch_picture"); compose.waitUntil(5_000) { compose.waitForIdle(); player.noted.played != null }
        return player.noted.played!!.videoId
    }
    private fun ends(id: String) = WatchEndings.learn(id, WatchEnding(listOf(EndElement(EndGoal.Video(NEXT), "Knots", "9 views", null, .1f, .25f, .3f, 16f / 9f, 585_000, 600_000))))
    private fun goTo(ms: Long) = compose.runOnIdle { player.at = ms }

    @Test fun theEndShowsInItsTimeAndKeepsOutOfTheWayOfTheControls() {
        ends(open()); goTo(570_000); compose.waitForIdle(); assertEquals("Not yet", 0, count(TILE)); goTo(590_000); waitFor(TILE); compose.onNodeWithTag(TILE).assertIsDisplayed()
        compose.onNodeWithTag("watch_picture").performTouchInput { click(Offset(width * .5f, height * .15f)) }; waitFor("watch_shrink"); waitGone(TILE)
        // The controls go by themselves, and it is there again.
        waitFor(TILE); goTo(300_000); waitGone(TILE)
    }
    @Test fun aTapOnAVideoPlaysIt() { ends(open()); goTo(590_000); waitFor(TILE); compose.onNodeWithTag(TILE).performClick(); compose.waitUntil(20_000) { compose.waitForIdle(); player.noted.played?.videoId == NEXT } }
    @Test fun putAwayItStaysAwayForThisVideo() {
        ends(open()); goTo(590_000); waitFor("watch_end_hide"); compose.onNodeWithTag("watch_end_hide").performClick(); waitGone(TILE); goTo(300_000); compose.waitForIdle(); goTo(591_000); compose.waitForIdle(); assertEquals(0, count(TILE))
    }
    @Test fun whatWasPutAwayIsBroughtBackAtOnceOrFromTheOptions() {
        ends(open()); goTo(590_000); waitFor("watch_end_hide"); compose.onNodeWithTag("watch_end_hide").performClick(); waitGone(TILE); waitFor("watch_end_undo"); compose.onNodeWithTag("watch_end_undo").performClick(); waitFor(TILE)
        compose.onNodeWithTag("watch_end_hide").performClick(); waitGone(TILE); compose.mainClock.advanceTimeBy(7_000); waitGone("watch_end_undo")
        compose.onNodeWithTag("watch_picture").performTouchInput { click(Offset(width * .5f, height * .15f)) }; waitFor("watch_options"); compose.onNodeWithTag("watch_options").performClick(); waitFor("watch_option_ends"); compose.onNodeWithTag("watch_option_ends").performClick(); waitFor(TILE)
    }
    @Test fun switchedOffNothingShowsAndNobodyIsAsked() {
        val id = open(ends = false); ends(id); goTo(590_000); compose.waitForIdle(); assertEquals(0, count(TILE)); assertFalse(world!!.calls.any { it.endpoint == "player" })
    }

    @Test fun theVideoThatPlaysIsSharedFromItsBeginningOrFromWhereItIs() {
        val id = open(); goTo(83_900); waitFor("watch_share"); compose.onNodeWithTag("watch_share").performScrollTo().performClick(); waitFor("watch_share_go")
        compose.onNodeWithTag("watch_share_from").assertIsOff(); compose.onNodeWithTag("watch_share_address").assertTextEquals("https://youtu.be/$id")
        compose.onNodeWithTag("watch_share_from").performClick().assertIsOn(); compose.onNodeWithTag("watch_share_address").assertTextEquals("https://youtu.be/$id?t=83")
        val shadow = shadowOf(ApplicationProvider.getApplicationContext<Application>()); while (shadow.nextStartedActivity != null) Unit
        compose.onNodeWithTag("watch_share_go").performClick(); compose.waitUntil(20_000) { shadow.peekNextStartedActivity() != null }; val sent = shadow.nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertTrue(sent.getStringExtra(Intent.EXTRA_TEXT)!!.endsWith("\nhttps://youtu.be/$id?t=83")); waitGone("watch_share_go")
    }

    private companion object { const val NEXT = "bbbbbbbbbbb"; const val TILE = "watch_end:$NEXT" }
}
