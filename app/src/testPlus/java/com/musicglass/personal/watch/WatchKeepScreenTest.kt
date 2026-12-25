package com.musicglass.personal.watch

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.AccessibilitySettings
import com.musicglass.personal.ProviderWorld
import com.musicglass.personal.keep.KeepCopy
import com.musicglass.personal.keep.KeepState
import com.musicglass.personal.keep.KeepStore
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where a download goes is asked once, remembered, and seen on the downloads page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchKeepScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null; private val store by lazy { WatchStore(context, null) }
    private val outside = WatchExtras(client = OkHttpClient.Builder().addInterceptor { chain -> Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("").body("[]".toResponseBody()).build() }.build())
    @After fun close() { KeepStore.get(context).let { kept -> kept.remove(kept.all.value.map { it.id }) }; world?.close(); store.close() }
    private fun some(tag: String) = if (!tag.endsWith(":*")) hasTestTag(tag) else SemanticsMatcher("tag begins with $tag") { node -> node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(tag.dropLast(1)) == true }
    private fun count(tag: String) = compose.onAllNodes(some(tag), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun waitFor(tag: String) = compose.waitUntil(20_000) { count(tag) > 0 }
    private fun menu() { waitFor("watch_dots:*"); compose.onAllNodes(some("watch_dots:*")).onFirst().performClick(); waitFor("player_action_menu") }

    private fun show() {
        context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().clear().putStringSet("topics", setOf("Science", "Nature", "Space")).commit(); context.getSharedPreferences("kept", Context.MODE_PRIVATE).edit().clear().commit()
        val w = ProviderWorld(context, false).also { world = it }; w.route = { call -> if (call.endpoint == "search") ProviderWorld.Reply(javaClass.getResource("/watch/search.json")!!.readText()) else ProviderWorld.Reply("{}", 404) }
        compose.setContent { WatchScreen(w.provider, NotedPlayer(), AccessibilitySettings(context), store, outside) {} }
    }
    private fun sheet() { menu(); compose.onNodeWithTag("keep_add", useUnmergedTree = true).performClick(); waitFor("keep_sheet") }
    private fun pick(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()

    @Test fun theSoundAloneIsOneOfTwoChoicesAndStandsReadyTheNextTime() {
        show(); sheet(); compose.onNodeWithTag("keep_kind:video").assertIsSelected(); assertEquals("The rest is out of the way", 0, count("keep_quality:*")); pick("keep_kind:audio"); compose.waitUntil(5_000) { count("keep_quality_more") == 0 }
        pick("keep_go"); compose.waitUntil(5_000) { KeepStore.get(context).all.value.size == 1 }
        val one = KeepStore.get(context).all.value.single(); assertTrue(one.soundOnly); assertTrue(!one.phone); assertEquals(true, KeepCopy.sound(context)); KeepStore.get(context).remove(listOf(one.id)); compose.waitUntil(5_000) { KeepStore.get(context).all.value.isEmpty() && count("keep_sheet") == 0 }
        sheet(); compose.onNodeWithTag("keep_kind:audio").assertIsSelected()
    }
    @Test fun aVideoGoesToThePhoneItselfAndThatIsRemembered() {
        show(); sheet(); compose.onNodeWithTag("keep_place:riff").assertIsSelected(); pick("keep_place:phone")
        pick("keep_quality_more"); waitFor("keep_quality:720"); pick("keep_quality:720"); pick("keep_go"); compose.waitUntil(5_000) { KeepStore.get(context).all.value.size == 1 }
        val one = KeepStore.get(context).all.value.single(); assertTrue(one.phone); assertEquals(720, one.high); assertTrue(one.moving); assertTrue(KeepCopy.outside(context)); assertEquals(720, KeepCopy.high(context)); assertTrue(one.title.isNotEmpty())
        // The same button lets it go on, and the page of downloads shows that it stands still.
        KeepStore.get(context).pause(listOf(one.id)); menu(); waitFor("keep_go_on"); compose.onNodeWithTag("keep_go_on", useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) { count("player_action_menu") == 0 }; compose.waitUntil(5_000) { KeepStore.get(context).of(one.id)!!.state == KeepState.Waiting }; KeepStore.get(context).pause(listOf(one.id)); compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_open_kept"); compose.onNodeWithTag("watch_open_kept").performScrollTo().performClick()
        waitFor("watch_kept_state"); assertEquals(1, count("watch_kept_outside")); assertEquals(KeepState.Paused, KeepStore.get(context).of(one.id)!!.state)
    }
}
