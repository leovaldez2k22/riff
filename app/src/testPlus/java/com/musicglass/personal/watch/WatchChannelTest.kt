package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeDown
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.AccessibilitySettings
import com.musicglass.personal.ProviderWorld
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import androidx.compose.ui.test.onFirst

/** A channel's page: its tabs under a finger, its bell at YouTube, what stands between its videos, and lists of others that are kept. All answers are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchChannelTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    private val store by lazy { WatchStore(context, null) }
    private val outside = WatchExtras(client = OkHttpClient.Builder().addInterceptor { chain -> Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("").body("[]".toResponseBody()).build() }.build())
    @After fun close() { world?.close(); store.close() }
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)
    private fun wait(what: () -> Boolean) { val end = System.nanoTime() + 5_000_000_000; while (!what() && System.nanoTime() < end) Thread.sleep(10); assertTrue(what()) }

    // ---- the tabs

    private fun open(page: String = channel()) {
        context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().clear().putStringSet("topics", setOf("Science", "Nature", "Space")).commit()
        val w = ProviderWorld(context, false).also { world = it }
        w.route = { call -> when { call.endpoint == "search" -> ProviderWorld.Reply(FOUND); call.endpoint == "browse" && call.field("browseId") == ONE -> ProviderWorld.Reply(if (call.field("params") == null) page else channel(call.field("params")!!)); else -> ProviderWorld.Reply("{}", 404) } }
        compose.setContent { WatchScreen(w.provider, NotedPlayer(), AccessibilitySettings(context), store, outside) {} }
        waitFor("watch_tab:Search"); compose.onNodeWithTag("watch_tab:Search").performClick(); waitFor("watch_field"); compose.onNodeWithTag("watch_field").performTextInput("boats"); compose.onNodeWithTag("watch_field").performImeAction(); waitFor("watch_card:findfindfin")
        compose.onNode(SemanticsMatcher("the name") { it.config.getOrNull(SemanticsActions.OnClick)?.label == com.musicglass.personal.string(com.musicglass.personal.R.string.watch_open_channel) && it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "A maker" } == true }, useUnmergedTree = true).performClick(); waitFor("watch_channel_tab:Home"); waitFor("watch_channel_list:Home")
    }
    private fun count(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size
    /** A list holds on to a row for a moment after it left the screen. */
    private fun seen(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().any { it.boundsInRoot.height > 0f }
    private fun waitFor(tag: String) = compose.waitUntil(20_000) { count(tag) > 0 }
    private fun opens(name: String) { compose.waitUntil(20_000) { runCatching { compose.onNodeWithTag("watch_channel_tab:$name").assertIsSelected() }.isSuccess }; compose.waitForIdle() }
    private fun asked(params: String) = world!!.calls.count { it.field("params") == params }

    @Test fun aSwipeTurnsTheTabAndOnlyWhereItRestsIsAnythingAsked() {
        open(); opens("Home"); assertEquals("nothing is asked ahead", 0, asked("vid")); compose.onNodeWithTag("watch_channel_pages").performTouchInput { swipeLeft() }; opens("Videos"); compose.waitUntil(10_000) { asked("vid") == 1 }; assertEquals(0, asked("posts"))
        compose.onNodeWithTag("watch_channel_pages").performTouchInput { swipeRight() }; opens("Home"); compose.onNodeWithTag("watch_channel_pages").performTouchInput { swipeRight() }; opens("Home"); assertEquals(1, asked("vid"))
        compose.onNodeWithTag("watch_channel_tab:Posts").performSemanticsAction(SemanticsActions.OnClick); opens("Posts"); compose.waitUntil(10_000) { asked("posts") == 1 }; assertEquals("the ones it passed were not asked", 1, asked("vid"))
    }
    @Test fun eachTabKeepsItsPlaceAndTheHeadGoesFirst() {
        open(); compose.onNodeWithTag("watch_channel_pages").performTouchInput { swipeLeft() }; opens("Videos"); compose.waitUntil(10_000) { count("watch_card:vid0000000a") + count("watch_row:vid0000000a") > 0 || asked("vid") == 1 }
        compose.onNodeWithTag("watch_channel_page").performTouchInput { swipeUp(startY = height * .75f, endY = height * .1f, durationMillis = 600) }; compose.waitUntil(10_000) { !seen("watch_channel_name") }
        compose.onNodeWithTag("watch_channel_list:Videos").performSemanticsAction(SemanticsActions.ScrollToIndex) { it(9) }; compose.waitForIdle()
        fun at() = compose.onNodeWithTag("watch_channel_list:Videos").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        val was = at(); assertTrue(was > 0f)
        compose.onNodeWithTag("watch_channel_tab:Posts").performSemanticsAction(SemanticsActions.OnClick); opens("Posts"); compose.onNodeWithTag("watch_channel_tab:Videos").performSemanticsAction(SemanticsActions.OnClick); opens("Videos"); assertEquals(was, at(), .5f)
        // Down again: first the tab goes to its top, and what is left over brings the head back.
        repeat(12) { compose.onNodeWithTag("watch_channel_page").performTouchInput { swipeDown(startY = height * .2f, endY = height * .8f, durationMillis = 200) } }; compose.waitUntil(10_000) { seen("watch_channel_name") }; assertEquals(0f, at(), .5f)
    }
    @Test fun aRowThatMovesSidewaysKeepsTheSwipe() {
        open(channel(shelf = SHORTS)); waitFor("watch_shelf"); val row = SemanticsMatcher("the shelf") { val range = it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange); range != null && range.maxValue() > 0f && it.boundsInRoot.height > 200f && it.config.getOrNull(SemanticsProperties.TestTag) != "watch_channel_pages" }
        fun at() = compose.onAllNodes(row, useUnmergedTree = true).onFirst().fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].value()
        compose.onAllNodes(row, useUnmergedTree = true).onFirst().performTouchInput { swipeLeft() }; opens("Home"); assertTrue(at() > 0f)
        // What is left over at its end does not turn the tab; one that begins there does.
        compose.onAllNodes(row, useUnmergedTree = true).onFirst().performTouchInput { swipeRight(startX = 1f, endX = width * 3f, durationMillis = 300) }; opens("Home"); assertEquals(0f, at(), .5f)
    }

    // ---- YouTube's bell

    @Test fun theBellIsReadInBothShapesAndByItsState() {
        val new = readYouTubeBell(json("""{"m":[${row("NOTIFICATIONS_ACTIVE", "a")},${row("NOTIFICATIONS_NONE", "s", ", \"isSelected\":true")},${row("NOTIFICATIONS_OFF", "n")}]}"""))!!
        assertEquals(BellLevel.Some, new.now); assertEquals(BellLevel.entries.toSet(), new.ways.keys)
        val told = readYouTubeBell(json("""{"subsNotificationStateKey":"k","m":[${row("NOTIFICATIONS_ACTIVE", "a")},${row("NOTIFICATIONS_NONE", "s")},${row("NOTIFICATIONS_OFF", "n")}]}"""), json("""{"frameworkUpdates":{"x":[{"subscriptionNotificationStateEntity":{"key":"other","state":"SUBSCRIPTION_NOTIFICATION_STATE_OFF"}},{"subscriptionNotificationStateEntity":{"key":"k","state":"SUBSCRIPTION_NOTIFICATION_STATE_ALL"}}]}}"""))!!
        assertEquals(BellLevel.All, told.now); assertNull(readYouTubeBell(json("{}")))
        assertEquals(BellTone.Rings, toneOf(false, BellLevel.All)); assertEquals(BellTone.Rings, toneOf(true, BellLevel.None)); assertEquals(BellTone.Some, toneOf(false, BellLevel.Some)); assertEquals(BellTone.Quiet, toneOf(false, null))
    }
    @Test fun aBellThatIsDrawnTwiceIsOneBell() { val rows = listOf("ACTIVE" to "a", "NONE" to "s", "OFF" to "n"); val twice = listOf("x", "y").flatMap { way -> rows.map { (sign, to) -> row("NOTIFICATIONS_$sign", to + way) } }
        assertEquals(BellLevel.entries.toSet(), readYouTubeBell(json("""{"m":[${twice.joinToString(",")}]}"""))!!.ways.keys) }
    @Test fun followedIsWhatThePartsOwnKeySays() { val root = json("""{"frameworkUpdates":{"x":[{"subscriptionStateEntity":{"key":"other","subscribed":true}},{"subscriptionStateEntity":{"key":"k","subscribed":false}}]}}""")
        assertEquals(false, json("""{"stateEntityStoreKey":"k"}""").followedIn(root)); assertEquals(true, json("""{"stateEntityStoreKey":"other"}""").followedIn(root)); assertNull("Several, and none of them named", json("{}").followedIn(root))
        assertEquals(true, json("""{"subscribeButtonRenderer":{"subscribed":true}}""").followedIn(root)) }
    private fun row(icon: String, params: String, more: String = "") = """{"listItemViewModel":{"title":{"content":"x"},"leadingImage":{"sources":[{"clientResource":{"imageName":"$icon"}}]}$more,"rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"modifyChannelNotificationPreferenceEndpoint":{"params":"$params"}}}}}}}"""
    @Test fun aBellThatYouTubeDidNotTakeGoesBack() {
        val w = ProviderWorld(context).also { world = it }; var works = true; w.route = { ProviderWorld.Reply("{}", if (works) 200 else 400) }; val notes = mutableListOf<String>(); val mine = WatchMine(WatchActs(w.provider.sessionManager), CoroutineScope(Dispatchers.Unconfined)) { notes += it }
        val bell = readYouTubeBell(json("""{"m":[${row("NOTIFICATIONS_ACTIVE", "a")},${row("NOTIFICATIONS_NONE", "s", ", \"isSelected\":true")},${row("NOTIFICATIONS_OFF", "n")}]}""")); val channel = WatchChannel(ONE, "A maker", null, subscribed = true).copy(bell = bell)
        mine.ring(channel, BellLevel.All); wait { w.calls.any { it.endpoint == "notification/modify_channel_preference" && it.field("params") == "a" } }; assertEquals(BellLevel.All, mine.levelOf(channel)); assertTrue(notes.isEmpty())
        works = false; mine.ring(channel, BellLevel.None); wait { notes.isNotEmpty() }; assertEquals(BellLevel.All, mine.levelOf(channel))
    }

    // ---- what stands between the videos

    @Test fun concertsAreReadWithTheirShops() {
        val found = readTickets(json("""{"title":{"simpleText":"On tour"},"events":[{"ticketEventRenderer":{"title":{"simpleText":"An evening"},"timeMonth":{"simpleText":"MAR"},"timeDay":{"simpleText":"4"},"subtitle1":{"simpleText":"20:00, The hall"},"linkText":{"simpleText":"A town"},"buttonText":{"simpleText":"Tickets"},
            "buttonCommand":{"urlEndpoint":{"url":"https://shop.example/1"}}}},{"ticketEventRenderer":{"title":{"simpleText":"Another"},"buttonCommand":{"urlEndpoint":{"url":"http://not.safe/2"}}}}]}"""))!!
        assertEquals(listOf("20:00, The hall", "A town"), found.all[0].lines); assertEquals("https://shop.example/1", found.all[0].offers.single().second); assertTrue("only secure addresses", found.all[1].offers.isEmpty()); assertNull(readTickets(json("""{"events":[]}""")))
    }
    @Test fun aSharedPostHoldsTheOneItPassesOn() {
        val page = readChannel(json(channel(shelf = """{"backstagePostThreadRenderer":{"post":{"sharedPostRenderer":{"postId":"outer","displayName":{"runs":[{"text":"A maker"}]},"content":{"runs":[{"text":"See this"}]},"originalPost":{"backstagePostRenderer":{"postId":"inner","authorText":{"runs":[{"text":"Another"}]},"contentText":{"runs":[{"text":"The words"}]}}}}}}}""")), ONE)!!
        val post = page.page.items.filterIsInstance<WatchPost>().single(); assertEquals("outer", post.id); assertEquals("The words", post.shared!!.text); assertEquals("Another", post.shared!!.author)
    }
    @Test fun thanksAndTheVideoOnTopAreShown() {
        open(channel(shelf = """{"channelVideoPlayerRenderer":{"videoId":"topvideo001","title":{"runs":[{"text":"Watch this first"}]},"viewCountText":{"simpleText":"5 views"},"description":{"runs":[{"text":"How it began"}]}}},{"recognitionShelfRenderer":{"title":{"simpleText":"Our members"},"subtitle":{"simpleText":"Thank you"},"avatars":[]}}"""))
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("watch_channel_list:Home").performScrollToNode(androidx.compose.ui.test.hasText("Our members", substring = true)) }.isSuccess }; compose.onNodeWithText("Thank you", substring = true, useUnmergedTree = true).assertExists()
    }

    // ---- lists of others

    @Test fun whetherAListIsKeptIsReadFromItsHead() {
        assertEquals(true, keptIn(json("""{"header":{"toggleButtonViewModel":{"isToggled":true,"d":{"iconName":"PLAYLIST_ADD_CHECK"}}}}"""))); assertEquals(false, keptIn(json("""{"header":{"toggleButtonRenderer":{"isToggled":false,"defaultIcon":{"iconType":"PLAYLIST_ADD"}}}}""")))
        assertNull(keptIn(json("""{"header":{"toggleButtonViewModel":{"d":{"iconName":"LIKE"}}}}""")))
    }
    @Test fun aListIsKeptAtYouTubeOrOnThePhone() {
        val w = ProviderWorld(context).also { world = it }; w.route = { ProviderWorld.Reply("{}") }; val mine = WatchMine(WatchActs(w.provider.sessionManager), CoroutineScope(Dispatchers.Unconfined)) {}
        mine.keep("PLsomebody", true); wait { w.calls.any { it.endpoint == "like/like" && "PLsomebody" in it.body.toString() } }; mine.keep("PLsomebody", false); wait { w.calls.any { it.endpoint == "like/removelike" } }; assertFalse(mine.keeps["PLsomebody"]!!)
    }

    private companion object {
        const val ONE = "UCaaaaaaaaaaaaaaaaaaaaaa"
        const val FOUND = """{"contents":[{"videoRenderer":{"videoId":"findfindfin","title":{"runs":[{"text":"Boats"}]},"ownerText":{"runs":[{"text":"A maker","navigationEndpoint":{"browseEndpoint":{"browseId":"$ONE"}}}]},"lengthText":{"simpleText":"12:00"}}}]}"""
        fun video(id: String, small: Boolean = false) = """{"${if (small) "gridVideoRenderer" else "videoRenderer"}":{"videoId":"$id","title":{"runs":[{"text":"Video $id"}]},"lengthText":{"simpleText":"1:00"}}}"""
        val HOME = """{"shelfRenderer":{"title":{"runs":[{"text":"Newest"}]},"content":{"horizontalListRenderer":{"items":[${(10..19).joinToString(",") { video("homehome0$it", small = true) }}]}}}}"""
        val SHORTS = """{"reelShelfRenderer":{"title":{"runs":[{"text":"Shorts"}]},"items":[${(10..21).joinToString(",") { """{"reelItemRenderer":{"videoId":"shortshor$it","headline":{"simpleText":"Short $it"}}}""" }}]}}"""
        fun channel(open: String = "home", shelf: String = HOME): String { val rows = if (open == "home") shelf else (10..39).joinToString(",") { video("${open.take(3)}000000$it") }
            fun tab(name: String, params: String) = """{"tabRenderer":{"title":"$name","endpoint":{"browseEndpoint":{"browseId":"$ONE","params":"$params"}},"selected":${params == open}${if (params == open) ""","content":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[$rows]}}]}}""" else ""}}}"""
            return """{"header":{"c4TabbedHeaderRenderer":{"channelId":"$ONE","title":"A maker"}},"metadata":{"channelMetadataRenderer":{"title":"A maker","externalId":"$ONE","description":"About boats"}},"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[${tab("Home", "home")},${tab("Videos", "vid")},${tab("Posts", "posts")}]}}}""" }
    }
}
