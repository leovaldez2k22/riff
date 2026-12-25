package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.AccessibilitySettings
import com.musicglass.personal.ProviderWorld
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
import org.robolectric.annotation.Config

/** Explore, the places it leads to, a hashtag, and the feeds a user describes, on a phone's screen with made-up answers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchPlacesScreenTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    private val store by lazy { WatchStore(context, null) }
    private val outside = WatchExtras(client = OkHttpClient.Builder().addInterceptor { chain -> Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("").body("[]".toResponseBody()).build() }.build())
    /** What YouTube says of Gaming; anything but 200 is a failure. */
    @Volatile private var gaming = 200
    @After fun close() { WatchInbox.value = null; world?.close(); store.close() }

    private fun show(vararg feeds: OwnFeed) {
        WatchInbox.value = null; context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().clear().putStringSet("topics", setOf("Science", "Nature", "Space")).commit()
        val w = ProviderWorld(context, false).also { world = it }; val own = OwnFeeds(context, w.provider.storageScopeKey()); feeds.forEach { own.put(it) }
        w.route = { call -> when {
            call.endpoint == "search" -> ProviderWorld.Reply(FOUND)
            call.endpoint == "guide" -> ProviderWorld.Reply(GUIDE)
            call.endpoint == "browse" && call.field("browseId") == "UCgaming" -> ProviderWorld.Reply(PLACE, gaming)
            call.endpoint == "browse" && call.field("browseId") == HASHTAG_PAGE -> ProviderWorld.Reply(PLACE)
            call.endpoint == "browse" && call.field("browseId") == "FEcharts" -> ProviderWorld.Reply("{}")
            else -> ProviderWorld.Reply("{}", 404) } }
        compose.setContent { WatchScreen(w.provider, NotedPlayer(), AccessibilitySettings(context), store, outside) {} }
    }
    private fun some(tag: String) = if (!tag.endsWith(":*")) hasTestTag(tag) else SemanticsMatcher("tag begins with $tag") { node -> node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(tag.dropLast(1)) == true }
    private fun count(tag: String) = compose.onAllNodes(some(tag), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun waitFor(tag: String) = compose.waitUntil(20_000) { count(tag) > 0 }
    private fun gone(tag: String) = compose.waitUntil(10_000) { count(tag) == 0 }
    /** While one page takes the place of another, both have their way back: it is tapped once only one is left. */
    private fun tap(tag: String) { compose.waitUntil(20_000) { count(tag) == 1 }; compose.onNodeWithTag(tag).performClick() }
    /** The guide's own place is there once the guide was read, and with it the ids the other places have here. */
    private fun explore() { tap("watch_home_explore"); waitFor("watch_place:FEcharts") }
    private fun kept() = OwnFeeds(context, world!!.provider.storageScopeKey()).all

    @Test fun exploreLeadsToAPlaceWithItsShelvesAndItsOtherWords() {
        show(); explore(); PlaceKind.entries.forEach { assertEquals(it.name, 1, count("watch_place:${it.name}")) }
        tap("watch_place:Gaming"); waitFor("watch_shelf"); waitFor("watch_place_tabs:Live"); compose.waitUntil(10_000) { count("watch_place_title") == 1 }; compose.onNodeWithTag("watch_place_title", useUnmergedTree = true).assertTextContains(com.musicglass.personal.string(PlaceKind.Gaming.label))
        tap("watch_place_tabs:Live"); compose.waitUntil(10_000) { compose.waitForIdle(); world!!.calls.any { it.field("browseId") == "UCgaming" && it.field("params") == "two" } }
        tap("watch_back"); waitFor("watch_explore")
    }
    @Test fun aPlaceYouTubeDoesNotHaveHereIsSearchedForAndSaysSo() {
        show(); explore(); tap("watch_place:News"); waitFor("watch_place_instead"); assertTrue(count("watch_card:*") > 0)
    }
    @Test fun anEmptyPlaceSaysSoAndAFailedOneIsTriedAgain() {
        show(); explore(); tap("watch_place:FEcharts"); waitFor("content_empty"); assertEquals(0, count("content_problem")); assertEquals("Nothing was searched for in its place", 0, count("watch_place_instead"))
        tap("watch_back"); gaming = 500; tap("watch_place:Gaming"); waitFor("content_problem"); assertEquals(0, count("content_empty"))
        gaming = 200; tap("content_problem_action"); waitFor("watch_shelf"); assertEquals(0, count("content_problem"))
    }
    @Test fun aLinkToAHashtagOpensItsPageWithItsShorts() {
        show(); waitFor("watch_home_explore"); compose.runOnIdle { WatchInbox.value = watchLinkOf("https://www.youtube.com/hashtag/tea") }
        waitFor("watch_hashtag_page"); compose.onNodeWithTag("watch_hashtag_page_title", useUnmergedTree = true).assertTextContains("#tea"); tap("watch_hashtag_page_tabs:Shorts")
        compose.waitUntil(10_000) { compose.waitForIdle(); world!!.calls.any { it.field("browseId") == HASHTAG_PAGE && it.field("params") == hashtagRef("tea", shorts = true).params } }
    }
    @Test fun aFeedIsDescribedChangedAndDeleted() {
        show(); tap("watch_home_explore"); tap("watch_explore_new"); waitFor("watch_feed_editor"); compose.onNodeWithTag("watch_feed_save").assertIsNotEnabled()
        compose.onNodeWithTag("watch_feed_words").performTextInput("without music"); waitFor("watch_feed_understood"); compose.onNodeWithTag("watch_feed_save").assertIsNotEnabled()
        compose.onNodeWithTag("watch_feed_words").performTextReplacement("boats, under 20 minutes"); compose.onNodeWithTag("watch_feed_name").performTextInput("Calm boats"); compose.onNodeWithTag("watch_feed_save").performScrollTo().assertIsEnabled().performClick()
        waitFor("watch_feed"); waitFor("watch_card:*"); assertEquals(listOf("Calm boats" to "boats, under 20 minutes"), kept().map { it.name to it.words })
        tap("watch_feed_more"); tap("watch_feed_edit"); waitFor("watch_feed_editor"); compose.onNodeWithTag("watch_feed_words").performTextReplacement("boats, under 5 minutes"); compose.onNodeWithTag("watch_feed_save").performScrollTo().performClick()
        waitFor("watch_feed"); waitFor("content_empty"); assertEquals("What is too long is left out", 0, count("watch_card:*")); assertEquals(1, kept().size)
        gone("player_action_menu"); tap("watch_feed_more"); tap("watch_feed_delete"); tap("watch_feed_delete_yes"); waitFor("watch_explore"); assertTrue(kept().isEmpty())
    }
    @Test fun feedsStandOverHomeInTheOrderTheyArePutIn() {
        show(OwnFeed("one", "Boats", "boats"), OwnFeed("two", "Tea", "tea")); waitFor("watch_own:two"); tap("watch_own:one"); waitFor("watch_feed"); tap("watch_feed_more"); waitFor("watch_feed_later"); assertEquals("It is the first already", 0, count("watch_feed_earlier"))
        tap("watch_feed_later"); compose.waitUntil(10_000) { compose.waitForIdle(); kept().map { it.id } == listOf("two", "one") }; tap("watch_back"); waitFor("watch_home_explore"); assertFalse(count("watch_own:one") == 0)
    }
    @Test fun thereIsRoomForEightFeedsAndNoMore() {
        show(*Array(OwnFeeds.MOST) { OwnFeed("$it", "F$it", "tea $it") }); waitFor("watch_own:0"); compose.onNodeWithTag("watch_topic").performScrollToNode(hasTestTag("watch_topic:Space")); compose.waitForIdle(); assertEquals(0, count("watch_home_new_feed"))
        compose.onNodeWithTag("watch_topic").performScrollToNode(hasTestTag("watch_home_explore")); tap("watch_home_explore"); waitFor("watch_explore"); compose.onNodeWithTag("watch_explore").performScrollToNode(hasTestTag("watch_explore_new")); tap("watch_explore_new")
        waitFor("watch_feed_editor"); compose.onNodeWithTag("watch_feed_words").performTextInput("coffee"); compose.waitForIdle(); compose.onNodeWithTag("watch_feed_save").assertIsNotEnabled()
    }
    private companion object {
        fun place(title: String, sign: String, id: String) = """{"guideEntryRenderer":{"formattedTitle":{"simpleText":"$title"},"icon":{"iconType":"$sign"},"navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}}}}"""
        val GUIDE = """{"items":[{"guideSectionRenderer":{"items":[${place("Gaming", "GAMING_LOGO_CAIRO", "UCgaming")},${place("News", "NEWS_CAIRO", "FEnews")},${place("Charts", "TRENDING_UP", "FEcharts")}]}}]}"""
        const val BOATS = """{"videoRenderer":{"videoId":"aaaaaaaaaaa","title":{"runs":[{"text":"Boats"}]},"ownerText":{"runs":[{"text":"A maker","navigationEndpoint":{"browseEndpoint":{"browseId":"UCaaaaaaaaaaaaaaaaaaaaaa"}}}]},"publishedTimeText":{"simpleText":"2 days ago"},"lengthText":{"simpleText":"12:00"}}}"""
        const val FOUND = """{"contents":[$BOATS]}"""
        const val PLACE = """{"header":{"pageHeaderRenderer":{"pageTitle":"A place"}},"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[
            {"tabRenderer":{"title":"Browse","selected":true,"endpoint":{"browseEndpoint":{"browseId":"UCgaming","params":"one"}},"content":{"sectionListRenderer":{"contents":[{"shelfRenderer":{"title":{"runs":[{"text":"New here"}]},"content":{"items":[$BOATS]}}}]}}}},
            {"tabRenderer":{"title":"Live","endpoint":{"browseEndpoint":{"browseId":"UCgaming","params":"two"}}}}]}}}"""
    }
}
