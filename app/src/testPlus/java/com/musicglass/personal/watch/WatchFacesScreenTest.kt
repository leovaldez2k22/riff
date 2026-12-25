package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.AccessibilitySettings
import com.musicglass.personal.ProviderWorld
import com.musicglass.personal.R
import com.musicglass.personal.string
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Every face and every name leads to its channel, the bell of one that is followed, and the pictures of a post seen large, on a phone's screen with made-up answers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchFacesScreenTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    private val store by lazy { WatchStore(context, null) }
    private val outside = WatchExtras(client = OkHttpClient.Builder().addInterceptor { chain -> Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("").body("[]".toResponseBody()).build() }.build())
    @After fun close() { world?.close(); store.close() }

    private fun find() {
        context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().clear().putStringSet("topics", setOf("Science", "Nature", "Space")).commit(); context.getSharedPreferences("watch_bells", Context.MODE_PRIVATE).edit().clear().commit()
        val w = ProviderWorld(context, false).also { world = it }
        w.route = { call -> when { call.endpoint == "search" -> ProviderWorld.Reply(FOUND); call.endpoint == "browse" && call.field("browseId") == ONE -> ProviderWorld.Reply(CHANNEL); else -> ProviderWorld.Reply("{}", 404) } }
        compose.setContent { WatchScreen(w.provider, NotedPlayer(), AccessibilitySettings(context), store, outside) {} }
        waitFor("watch_tab:Search"); compose.onNodeWithTag("watch_tab:Search").performClick(); waitFor("watch_field"); compose.onNodeWithTag("watch_field").performTextInput("boats"); compose.onNodeWithTag("watch_field").performImeAction(); waitFor("watch_card:*")
    }
    private fun some(tag: String) = if (!tag.endsWith(":*")) hasTestTag(tag) else SemanticsMatcher("tag begins with $tag") { node -> node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(tag.dropLast(1)) == true }
    private fun count(tag: String) = compose.onAllNodes(some(tag), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun waitFor(tag: String) = compose.waitUntil(20_000) { count(tag) > 0 }
    private fun to(tag: String) = compose.waitUntil(20_000) { runCatching { compose.onNodeWithTag("watch_search").performScrollToNode(hasTestTag(tag)) }.isSuccess }
    private fun doors(under: String) = compose.onAllNodes(SemanticsMatcher("leads to a channel") { it.config.getOrNull(SemanticsActions.OnClick)?.label == string(R.string.watch_open_channel) } and hasAnyAncestor(hasTestTag(under)), useUnmergedTree = true)

    @Test fun theFaceAndTheNameOnACardLeadToTheChannel() {
        find(); doors("watch_card:dQw4w9WgXcQ").assertCountEquals(2); doors("watch_card:dQw4w9WgXcQ")[1].performClick(); waitFor("watch_channel_page"); assertEquals("the video was not meant", 0, count("watch_video"))
    }
    @Test fun whoWroteAPostIsReachedByFaceAndName() { find(); to("watch_post:p2"); doors("watch_post:p2").assertCountEquals(2); doors("watch_post:p2")[0].performClick(); waitFor("watch_channel_page") }
    @Test fun aPictureOfAPostOpensLargeAndGoesBack() {
        find(); to("watch_post_picture:p2:0"); compose.onNodeWithTag("watch_post_picture:p2:0").performClick(); waitFor("watch_pictures"); waitFor("watch_picture:0"); compose.waitForIdle(); compose.onNodeWithTag("watch_pictures_count", useUnmergedTree = true).assertTextContains("1/2")
        compose.onNodeWithTag("watch_pictures").performTouchInput { swipeLeft() }; compose.waitForIdle(); compose.onNodeWithTag("watch_pictures_count", useUnmergedTree = true).assertTextContains("2/2")
        compose.onNodeWithTag("watch_pictures").performTouchInput { swipeDown() }; compose.waitUntil(10_000) { count("watch_pictures") == 0 }; assertEquals(1, count("watch_field"))
    }
    @Test fun theBellOfAFollowedChannelIsChosenInItsSheet() {
        find(); doors("watch_card:dQw4w9WgXcQ")[0].performClick(); waitFor("watch_follow"); compose.onNodeWithTag("watch_follow").performClick(); val owner = world!!.provider.storageScopeKey(); compose.waitUntil(10_000) { store.followed(owner).size == 1 }
        // The button shows its bell alone and still says what it is to whoever hears it.
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Subscribe").fetchSemanticsNodes().isEmpty() }; compose.onNodeWithTag("watch_follow").assertContentDescriptionEquals(string(R.string.watch_subscribed_quiet)); compose.onAllNodesWithText("Subscribed", useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithTag("watch_follow").performClick(); waitFor("watch_bell_sheet"); waitFor("watch_unfollow"); assertFalse(WatchBells.get(context).rings(owner, ONE))
        compose.onNodeWithTag("watch_unfollow").performClick(); compose.waitUntil(10_000) { store.followed(owner).isEmpty() }
    }
    private companion object {
        const val ONE = "UCaaaaaaaaaaaaaaaaaaaaaa"
        const val MAKER = """{"runs":[{"text":"A maker","navigationEndpoint":{"browseEndpoint":{"browseId":"$ONE"}}}]}"""
        const val CHANNEL = """{"header":{"c4TabbedHeaderRenderer":{"channelId":"$ONE","title":"A maker"}},"metadata":{"channelMetadataRenderer":{"title":"A maker","externalId":"$ONE"}},"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[]}}}"""
        const val FOUND = """{"contents":[{"videoRenderer":{"videoId":"dQw4w9WgXcQ","title":{"runs":[{"text":"Boats"}]},"ownerText":$MAKER,"lengthText":{"simpleText":"12:00"}}},
            {"backstagePostThreadRenderer":{"post":{"backstagePostRenderer":{"postId":"p2","authorText":$MAKER,"contentText":{"runs":[{"text":"Look"}]},"backstageAttachment":{"postMultiImageRenderer":{"images":[
            {"backstageImageRenderer":{"image":{"thumbnails":[{"url":"https://yt3.ggpht.com/a=s900-rw-nd-v1","width":900}]}}},{"backstageImageRenderer":{"image":{"thumbnails":[{"url":"https://yt3.ggpht.com/b=s900-rw-nd-v1","width":900}]}}}]}}}}}}]}"""
    }
}
