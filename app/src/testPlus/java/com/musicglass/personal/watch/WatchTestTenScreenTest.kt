package com.musicglass.personal.watch

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasText
import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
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

/** Polls, live faces, earlier searches and pulling for new, on a phone's screen with made-up answers and a made-up account. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchTestTenScreenTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    private val store by lazy { WatchStore(context, null) }
    private val outside = WatchExtras(client = OkHttpClient.Builder().addInterceptor { chain -> Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("").body("[]".toResponseBody()).build() }.build())
    @After fun close() { world?.close(); store.close() }

    private fun show(signedIn: Boolean = true, votes: String = DONE, named: Boolean = true) {
        context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().clear().putStringSet("topics", setOf("Science", "Nature", "Space")).putString("searches", "knots").commit()
        val w = ProviderWorld(context, signedIn, "123").also { world = it }
        w.route = { call -> when {
            call.endpoint == "search" -> ProviderWorld.Reply(FOUND)
            call.endpoint == "comment/perform_comment_action" -> ProviderWorld.Reply(votes)
            call.endpoint == "guide" -> ProviderWorld.Reply(GUIDE)
            call.endpoint == "browse" && call.field("browseId") == "FEchannels" -> ProviderWorld.Reply(CHANNELS)
            call.endpoint == "browse" && call.field("browseId") == "FEsubscriptions" -> ProviderWorld.Reply(FOUND)
            call.endpoint == "/account" -> ProviderWorld.Reply(if (named) PAGE else PAGE.replace("123", "999"))
            call.endpoint.endsWith("complete/search") -> ProviderWorld.Reply(if (call.query["q"] == "") EARLIER else """x(["s",[]])""")
            else -> ProviderWorld.Reply("{}", 404) } }
        compose.setContent { WatchScreen(w.provider, NotedPlayer(), AccessibilitySettings(context), store, outside) {} }
    }
    private fun some(tag: String) = if (!tag.endsWith(":*")) hasTestTag(tag) else SemanticsMatcher("tag begins with $tag") { node -> node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(tag.dropLast(1)) == true }
    private fun count(tag: String) = compose.onAllNodes(some(tag), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun waitFor(tag: String) = compose.waitUntil(20_000) { count(tag) > 0 }
    private fun search() { waitFor("watch_tab:Search"); compose.onNodeWithTag("watch_tab:Search").performClick(); waitFor("watch_field") }
    private fun find() { search(); compose.onNodeWithTag("watch_field").performTextInput("boats"); compose.onNodeWithTag("watch_field").performImeAction(); waitFor("watch_card:*") }
    private fun toThePoll() { compose.waitUntil(20_000) { runCatching { compose.onNodeWithTag("watch_search").performScrollToNode(hasTestTag("watch_poll:p1")) }.isSuccess } }
    private fun acts() = world!!.calls.filter { it.endpoint.startsWith("comment/") }

    @Test fun aPostIsLikedWithATap() {
        show(); find(); compose.waitUntil(20_000) { runCatching { compose.onNodeWithTag("watch_search").performScrollToNode(hasTestTag("watch_post_like:p1")) }.isSuccess }
        // By its own action: where the list stops, the bar at the bottom may lie over it.
        compose.onNodeWithTag("watch_post_like:p1").assertIsOff().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(10_000) { acts().size == 1 }; compose.onNodeWithTag("watch_post_like:p1").assertIsOn(); assertEquals(1, compose.onAllNodes(hasText("42"), useUnmergedTree = true).fetchSemanticsNodes().size)
    }
    @Test fun aVoteShowsWhatEveryoneChoseAndAFailureTakesItBack() {
        show(votes = """{"actionResults":[{"status":"STATUS_FAILED"}]}"""); find(); toThePoll(); assertEquals("Nobody is told before the vote", 0, count("watch_vote_share:*"))
        compose.onNodeWithTag("watch_vote:p1:0").performClick(); compose.waitUntil(10_000) { acts().size == 1 }; compose.waitUntil(10_000) { count("watch_vote_share:*") == 0 }
    }
    @Test fun aVoteStaysOnceYouTubeTookIt() {
        show(); find(); toThePoll(); compose.onNodeWithTag("watch_vote:p1:0").performClick(); compose.waitUntil(10_000) { acts().size == 1 }; waitFor("watch_vote_share:p1:0")
        compose.onNodeWithTag("watch_vote:p1:0").assertIsSelected(); compose.onNodeWithTag("watch_vote_share:p1:0", useUnmergedTree = true).assertTextContains("61%"); assertEquals("take-tea", acts().single().body["actions"].list.single().string)
    }
    @Test fun signedOutAVoteAsksToSignInAndTellsNobody() {
        show(signedIn = false); find(); toThePoll(); compose.onNodeWithTag("watch_vote:p1:0").performClick(); compose.waitForIdle(); assertEquals(0, count("watch_vote_share:*")); assertTrue(acts().isEmpty())
    }
    @Test fun aCardSaysWhatItIsAndTheMatchingChapterStandsUnderIt() {
        show(); find(); assertEquals(1, count("watch_moment:dQw4w9WgXcQ")); assertEquals(1, count("watch_labels:dQw4w9WgXcQ"))
    }
    @Test fun theAccountsSearchesStandAmongTheOwnOnesAndLeaveWithoutBecomingRiffs() {
        show(); search(); waitFor("watch_words:Sails"); assertEquals(1, count("watch_words:knots")); assertEquals("Only what was searched here is kept here", listOf("knots"), recentWords(context, settledWords(context, world!!.provider.storageScopeKey(), world!!.provider.sessionManager)))
        compose.onNodeWithTag("watch_words:Sails").performTouchInput { longClick() }; waitFor("watch_forget:Sails"); compose.onNodeWithTag("watch_forget:Sails").performClick()
        compose.waitUntil(10_000) { count("watch_words:Sails") == 0 }; compose.waitUntil(10_000) { world!!.calls.any { "deleteitems" in it.endpoint } }
    }
    @Test fun whereYouTubeAnswersForSomebodyElseThePageSaysSoAndCanAskAgain() {
        show(named = false); search(); waitFor("watch_searches_missing"); assertEquals(0, count("watch_words:Sails")); assertEquals("Riff's own stay", 1, count("watch_words:knots")); assertFalse(world!!.calls.any { "complete" in it.endpoint })
        val before = world!!.calls.count { it.endpoint == "/account" }; compose.onNodeWithTag("watch_searches_again").performClick(); compose.waitUntil(10_000) { world!!.calls.count { it.endpoint == "/account" } > before }
    }
    @Test fun inPrivateModeTheAccountsSearchesAreNotEvenAskedFor() {
        show(); WatchChoices(context).set(WatchSwitch.Private, true); search(); waitFor("watch_words:knots"); compose.waitForIdle(); assertEquals(0, count("watch_words:Sails")); assertFalse(world!!.calls.any { "complete" in it.endpoint || it.endpoint == "/account" })
    }
    @Test fun onlyWhoIsFollowedStandsInSubscriptionsAndWhoIsLiveSaysSo() {
        show(); waitFor("watch_tab:Subs"); compose.onNodeWithTag("watch_tab:Subs").performClick(); waitFor("watch_sub:*"); waitFor("watch_live_face"); assertEquals(1, count("watch_sub:*"))
    }
    @Test fun pullingWhatWasFoundAsksAgain() {
        show(); find(); compose.waitForIdle(); val before = world!!.calls.count { it.endpoint == "search" }
        compose.onNodeWithTag("watch_search").performTouchInput { swipeDown(startY = height * .3f, endY = height * .95f, durationMillis = 600) }; compose.waitUntil(10_000) { world!!.calls.count { it.endpoint == "search" } > before }
    }
    private companion object {
        const val DONE = """{"actionResults":[{"status":"STATUS_SUCCEEDED"}]}"""
        const val PAGE = """<html>"DATASYNC_ID":"123||","SBOX_SETTINGS":{"PSUGGEST_TOKEN":"TOK","SESSION_INDEX":"0"},"x":{}"""
        const val EARLIER = """window.google.ac.h(["",[["Sails",35,[39],{"du":"/complete/deleteitems?delq=sails"}],["boats everywhere",0,[512]]]])"""
        const val ONE = "UCaaaaaaaaaaaaaaaaaaaaaa"; const val OTHER = "UCbbbbbbbbbbbbbbbbbbbbbb"
        const val GUIDE = """{"items":[{"guideEntryRenderer":{"navigationEndpoint":{"browseEndpoint":{"browseId":"$ONE"}},"badges":{"liveBroadcasting":true}}}]}"""
        const val CHANNELS = """{"contents":[{"channelRenderer":{"channelId":"$ONE","title":{"simpleText":"A maker"},"subscriptionButton":{"subscribed":true},"subscribeButton":{"subscribeButtonRenderer":{"subscribed":true,"channelId":"$ONE"}}}},
            {"channelRenderer":{"channelId":"$OTHER","title":{"simpleText":"Never followed"},"subscriptionButton":{"subscribed":false},"subscribeButton":{"subscribeButtonRenderer":{"subscribed":false,"channelId":"$OTHER"}}}}]}"""
        const val FOUND = """{"contents":[{"videoRenderer":{"videoId":"dQw4w9WgXcQ","title":{"runs":[{"text":"Boats"}]},"ownerText":{"runs":[{"text":"A maker","navigationEndpoint":{"browseEndpoint":{"browseId":"$ONE"}}}]},"ownerBadges":[{"metadataBadgeRenderer":{"style":"BADGE_STYLE_TYPE_VERIFIED"}}],"badges":[{"metadataBadgeRenderer":{"style":"BADGE_STYLE_TYPE_SIMPLE","label":"4K"}}],"publishedTimeText":{"simpleText":"2 days ago"},"lengthText":{"simpleText":"12:00"},
            "expandableMetadata":{"expandableMetadataRenderer":{"header":{"collapsedTitle":{"simpleText":"Matching chapter"}},"expandedContent":{"horizontalCardListRenderer":{"cards":[{"macroMarkersListItemRenderer":{"title":{"simpleText":"Mast"},"timeDescription":{"simpleText":"7:08"},"onTap":{"watchEndpoint":{"startTimeSeconds":428}},"isHighlighted":true}}]}}}}}},
            {"backstagePostThreadRenderer":{"post":{"backstagePostRenderer":{"postId":"p1","voteCount":{"simpleText":"41"},"actionButtons":{"commentActionButtonsRenderer":{"likeButton":{"toggleButtonRenderer":{"isToggled":false,"defaultServiceEndpoint":{"performCommentActionEndpoint":{"action":"up"}}}}}},"authorText":{"runs":[{"text":"A maker"}]},"contentText":{"runs":[{"text":"Which?"}]},"backstageAttachment":{"pollRenderer":{"totalVotes":{"simpleText":"1.2K votes"},"choices":[
            {"text":{"runs":[{"text":"Tea"}]},"votePercentageIfSelected":{"simpleText":"61%"},"votePercentageIfNotSelected":{"simpleText":"59%"},"selectServiceEndpoint":{"performCommentActionEndpoint":{"action":"take-tea"}},"deselectServiceEndpoint":{"performCommentActionEndpoint":{"action":"leave-tea"}}},
            {"text":{"runs":[{"text":"Coffee"}]},"votePercentageIfSelected":{"simpleText":"41%"},"votePercentageIfNotSelected":{"simpleText":"39%"},"selectServiceEndpoint":{"performCommentActionEndpoint":{"action":"take-coffee"}},"deselectServiceEndpoint":{"performCommentActionEndpoint":{"action":"leave-coffee"}}}]}}}}}}]}"""
    }
}
