package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.MotionPolicy
import com.musicglass.personal.ProviderWorld
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonArray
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/** What a live chat has besides its lines, with made-up answers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchChatMoreTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null; private val store by lazy { WatchStore(context, null) }
    @After fun close() { world?.close(); store.close() }
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)
    private fun chat(vararg actions: String, panel: String = "{}", more: String = "", root: String = "") = checkNotNull(readChat(json("""{"continuationContents":{"liveChatContinuation":{"actionPanel":$panel$more,"actions":[${actions.joinToString(",")}]}}$root}""")))
    private fun feed() = ChatFeed("t", own = "write") { Result.success(ChatPart(emptyList(), emptySet(), null, 0)) }
    private var now = 0L; private fun extras() = ChatExtras { now }
    private fun line(id: String, more: String = "") = """{"addChatItemAction":{"item":{"liveChatTextMessageRenderer":{"id":"$id","authorName":{"simpleText":"@$id"},"authorExternalChannelId":"UC$id","message":{"runs":[{"text":"$id"}]}$more}}}}"""
    private fun tick(id: String, left: Int, full: Int = 100) = """{"addLiveChatTickerItemAction":{"item":{"liveChatTickerPaidMessageItemRenderer":{"id":"$id","startBackgroundColor":4293271831,"durationSec":$left,"fullDurationSec":$full,"authorExternalChannelId":"UC$id","showItemEndpoint":{"showLiveChatItemEndpoint":{"renderer":{"liveChatPaidMessageRenderer":{"id":"$id","authorName":{"simpleText":"@$id"},"purchaseAmountText":{"simpleText":"€5.00"}}}}}}}}}"""
    private val poll = """{"showLiveChatActionPanelAction":{"panelToShow":{"liveChatActionPanelRenderer":{"id":"panel","contents":{"pollRenderer":{"liveChatPollId":"poll","header":{"pollHeaderRenderer":{"pollQuestion":{"simpleText":"Which?"},"metadataText":{"simpleText":"3 votes"}}},"choices":[${choice("One", "v1")},${choice("Two", "v2")}]}}}}}}"""
    private fun choice(text: String, vote: String) = """{"text":{"simpleText":"$text"},"selectServiceEndpoint":{"commandMetadata":{"webCommandMetadata":{"apiUrl":"/youtubei/v1/live_chat/send_live_chat_vote"}},"sendLiveChatVoteEndpoint":{"params":"$vote"}}}"""
    private fun update(first: String) = """{"updateLiveChatPollAction":{"pollToUpdate":{"pollRenderer":{"liveChatPollId":"poll","choices":[{"text":{"simpleText":"One"},"voteRatio":$first,"votePercentage":{"simpleText":"x"}},{"text":{"simpleText":"Two"},"voteRatio":0.5}]}}}}"""
    private val picker = """{"liveChatMessageInputRenderer":{"pickers":[{"emojiPickerRenderer":{"categories":[{"emojiPickerCategoryRenderer":{"title":{"simpleText":"Theirs"},"emojiIds":["UCx/wave","UCx/crown","UCx/unknown"]}},{"emojiPickerCategoryRenderer":{"title":{"simpleText":"People"},"emojiData":[{"emojiId":"😀"},{"emojiId":"🚀"}]}}]}}]}}"""
    private val emojis = ""","emojis":[{"emojiId":"UCx/wave","isCustomEmoji":true,"shortcuts":[":wave:"],"searchTerms":["hello"],"image":{"thumbnails":[{"url":"https://yt3.ggpht.com/w"}]}},{"emojiId":"UCx/crown","isCustomEmoji":true,"isLocked":true,"shortcuts":[":crown:"],"image":{"thumbnails":[{"url":"https://yt3.ggpht.com/c"}]}}]"""

    @Test fun aPaidMessageStaysOnTopForItsTimeOnly() { val more = extras(); more.take(chat(tick("a", 50), tick("b", 10)).more, 1000); assertEquals(listOf("€5.00", "€5.00"), more.ticks.map { it.tick.words }); assertEquals(.5f, more.left(more.ticks[0]), .001f)
        now = 11_000; more.tidy(); assertEquals(listOf("a"), more.ticks.map { it.tick.id }); more.take(chat(tick("a", 39)).more, 1000); assertEquals("it does not come twice", 1, more.ticks.size)
        more.take(ChatMore(), 1000, setOf("UCa")); assertTrue("it goes with whoever was sent away", more.ticks.isEmpty())
        repeat(3) { round -> more.take(chat(*(0 until 30).map { tick("$round-$it", 99) }.toTypedArray()).more, 1000) }; assertEquals(40, more.ticks.size) }
    @Test fun aPollComesMovesAndGoes() { val more = extras(); more.take(chat(poll).more, 0); val first = more.poll!!; assertEquals("Which?", first.question); assertEquals("live_chat/send_live_chat_vote", first.choices[0].vote!!.path)
        more.take(chat(update("0.25")).more, 0); assertEquals(.25f, more.poll!!.choices[0].part!!, .001f); assertEquals("its votes stay", first.choices[1].vote, more.poll!!.choices[1].vote); assertEquals("Which?", more.poll!!.question)
        more.take(chat("""{"closeLiveChatActionPanelAction":{"targetPanelId":"another"}}""").more, 0); assertTrue(more.poll != null); more.take(chat("""{"closeLiveChatActionPanelAction":{"targetPanelId":"panel"}}""").more, 0); assertNull(more.poll) }
    @Test fun onlyTheChatsOwnAddressesAreEverSent() { fun way(url: String) = chatCommand(json("""{"commandMetadata":{"webCommandMetadata":{"apiUrl":"$url"}},"someEndpoint":{"params":"p"}}"""))
        assertEquals("live_chat/moderate", way("/youtubei/v1/live_chat/moderate")!!.path); assertNull(way("/youtubei/v1/account/delete")); assertNull(way("https://elsewhere.example/youtubei/v1/live_chat/moderate")); assertNull(way("/youtubei/v1/live_chat/../account")) }
    @Test fun aLineIsReplacedAndNoticesAreSaid() { val feed = feed(); feed.take(chat(line("a"), line("b"))); feed.take(chat("""{"replaceChatItemAction":{"targetItemId":"a","replacementItem":{"liveChatTextMessageRenderer":{"id":"a","authorName":{"simpleText":"@a"},"message":{"runs":[{"text":"changed"}]}}}}}"""))
        assertEquals(listOf("changed", "b"), feed.lines.map { it.words }); feed.take(chat("""{"addChatItemAction":{"item":{"liveChatPlaceholderItemRenderer":{"id":"c"}}}}""", """{"replaceChatItemAction":{"targetItemId":"c","replacementItem":{"liveChatTextMessageRenderer":{"id":"c","authorName":{"simpleText":"@c"},"message":{"runs":[{"text":"late"}]}}}}}"""))
        assertEquals("late", feed.lines.last().words); feed.take(chat("""{"addChatItemAction":{"item":{"liveChatModeChangeMessageRenderer":{"id":"m","text":{"simpleText":"Slow mode is on"},"subtext":{"simpleText":"One a minute"}}}}}""")); assertEquals(ChatKind.Notice, feed.lines.last().kind); assertEquals("Slow mode is on\nOne a minute", feed.lines.last().said); feed.without("UCb"); assertEquals(3, feed.lines.size); assertTrue(feed.lines.none { it.authorId == "UCb" }) }
    @Test fun bannersComeAndGoWithoutTakingThePinnedMessageAlong() { val feed = feed()
        fun banner(id: String, inside: String) = """{"addBannerToLiveChatCommand":{"bannerRenderer":{"liveChatBannerRenderer":{"actionId":"$id","contents":{$inside}}}}}"""
        fun down(id: String) = """{"removeBannerForLiveChatCommand":{"targetActionId":"$id"}}"""
        feed.take(chat(banner("p", """"liveChatTextMessageRenderer":{"id":"x","authorName":{"simpleText":"@x"},"message":{"runs":[{"text":"pinned"}]}}"""), banner("s", """"liveChatBannerChatSummaryRenderer":{"chatSummary":{"runs":[{"text":"They speak of boats"}]}}""")))
        assertEquals("They speak of boats", feed.more.banners.single().text); feed.take(chat(down("s"))); assertTrue(feed.more.banners.isEmpty()); assertEquals("pinned", feed.pinned!!.words); feed.take(chat(down("p"))); assertNull(feed.pinned)
        feed.take(chat(banner("r", """"liveChatBannerRedirectRenderer":{"bannerMessage":{"runs":[{"text":"Another stream"}]},"inlineActionButton":{"buttonRenderer":{"text":{"simpleText":"Go"},"command":{"watchEndpoint":{"videoId":"dQw4w9WgXcQ"}}}}}"""))); assertEquals("dQw4w9WgXcQ", feed.more.banners.single().videoId)
        feed.more.hide(feed.more.banners.single()); assertTrue(feed.more.banners.isEmpty()) }
    @Test fun ownEmojiAreSentByTheirIds() { val faces = chat(panel = picker, more = emojis).more.faces!!; assertEquals(listOf(2, 2), faces.groups.map { it.second.size })
        assertEquals("""[{"text":"Hi "},{"emojiId":"UCx/wave"},{"text":" 😀 :nobody: :crown:"}]""", buildJsonArray { chatSegments("Hi :wave: 😀 :nobody: :crown:", faces) }.toString()); assertEquals("""[{"text":"plain"}]""", buildJsonArray { chatSegments("plain", null) }.toString())
        assertEquals("UCx/wave", findFaces(faces, "hello").single().id); assertEquals("🚀", findFaces(faces, "rocket").single().id); assertTrue(findFaces(faces, "zzz").isEmpty()) }
    @Test fun whatCanBeDoneAboutSomebodyIsReadFromTheirMenu() { val deeds = readChatMenu(json("""{"menuRenderer":{"items":[{"menuServiceItemRenderer":{"text":{"runs":[{"text":"Block"}]},"icon":{"iconType":"BLOCK"},"serviceEndpoint":{"commandMetadata":{"webCommandMetadata":{"apiUrl":"/youtubei/v1/live_chat/moderate"}},"moderateLiveChatEndpoint":{"params":"b"}}}},
            {"menuServiceItemRenderer":{"text":{"runs":[{"text":"Report"}]},"icon":{"iconType":"FLAG"},"serviceEndpoint":{"getReportFormEndpoint":{"params":"r"}}}},{"menuServiceItemRenderer":{"text":{"runs":[{"text":"Something else"}]},"serviceEndpoint":{"signalServiceEndpoint":{}}}}]}}"""))
        assertEquals(listOf("Block", "Report"), deeds.map { it.title }); assertTrue(deeds[0].blocks && deeds[0].sends); assertFalse(deeds[1].sends) }
    @Test fun reactionsAreCountedAndTheListOfPointsIsReadByWhatItHas() { val part = chat(root = ""","frameworkUpdates":{"m":[{"emojiFountainDataEntity":{"reactionBuckets":[{"reactionsData":[{"unicodeEmojiId":"❤","reactionCount":3}]},{"reactionsData":[{"unicodeEmojiId":"❤","reactionCount":2},{"unicodeEmojiId":"🎉","reactionCount":1}]}]}}]}""")
        assertEquals(mapOf("❤" to 5, "🎉" to 1), part.more.wave); val rows = readBoard(json("""{"a":[{"fooViewModel":{"title":{"content":"@one"},"avatar":{"sources":[{"url":"https://yt3.ggpht.com/1"}]},"subtitle":{"content":"900 XP"}}},{"fooViewModel":{"title":{"content":"No picture"}}}]}""")); assertEquals(listOf(BoardRow("1", "@one", "900 XP", "https://yt3.ggpht.com/1")), rows) }
    @Test fun aReplayShowsThePollAndThePaidMessagesOfItsPlace() { fun at(ms: Long, action: String) = """{"replayChatItemAction":{"videoOffsetTimeMsec":"$ms","actions":[$action]}}"""
        val part = readReplay(json("""{"continuationContents":{"liveChatContinuation":{"actions":[${at(1000, tick("a", 10))},${at(2000, poll)},${at(9000, """{"closeLiveChatActionPanelAction":{"targetPanelId":"panel"}}""")}]}}}"""))!!; val tape = ReplayTape().apply { start(0, part) }
        assertEquals(9_000L, tape.ticks(2_000).single().second); assertNull(tape.poll(1_500)); assertEquals("Which?", tape.poll(5_000)!!.question); assertNull(tape.poll(9_500)); assertTrue(tape.ticks(20_000).isEmpty()) }

    // ---- on the screen

    private fun count(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun act(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
    private fun show(feed: ChatFeed, route: (ProviderWorld.Call) -> ProviderWorld.Reply): MutableList<String> { val w = ProviderWorld(context, true).also { world = it }; w.route = route; val notes = mutableListOf<String>(); val model = WatchModel(context, w.provider, NotedPlayer(), store, CoroutineScope(Dispatchers.Unconfined)) { notes += it }
        compose.setContent { CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(true, 1f)) { WatchChat(feed, model, WatchNav(), androidx.compose.ui.Modifier) {} } }; return notes }
    @Test fun aVoteThatYouTubeRefusesGoesBack() { val feed = feed(); feed.take(chat(poll)); var works = false; val notes = show(feed) { ProviderWorld.Reply("{}", if (works) 200 else 400) }; compose.waitUntil(10_000) { count("watch_chat_vote:0") == 1 }
        act("watch_chat_vote:0"); compose.waitUntil(10_000) { notes.isNotEmpty() }; compose.runOnIdle { assertNull(feed.more.voted) }; works = true; act("watch_chat_vote:1"); compose.waitUntil(10_000) { world!!.calls.any { it.endpoint == "live_chat/send_live_chat_vote" && it.field("params") == "v2" } }; compose.runOnIdle { assertEquals("poll" to 1, feed.more.voted) } }
    @Test fun anEmojiFromThePickerIsWrittenAndSent() { val feed = feed(); feed.take(chat(line("a"), panel = picker, more = emojis)); val notes = show(feed) { ProviderWorld.Reply("{}") }; compose.waitUntil(10_000) { count("watch_chat_write_picker") == 1 }; act("watch_chat_write_picker"); compose.waitUntil(10_000) { count("watch_chat_face:UCx/wave") == 1 }
        act("watch_chat_face:UCx/crown"); compose.waitUntil(10_000) { notes.isNotEmpty() }; act("watch_chat_face:UCx/wave"); act("watch_chat_write_send"); compose.waitUntil(10_000) { world!!.calls.any { it.endpoint == "live_chat/send_message" } }; assertTrue("UCx/wave" in world!!.calls.last { it.endpoint == "live_chat/send_message" }.body.toString()) }
    @Test fun nothingIsDoneAboutAnyoneWithoutTheQuestion() { val feed = feed(); feed.take(chat(line("a", ""","contextMenuEndpoint":{"liveChatItemContextMenuEndpoint":{"params":"menu"}}"""), line("b"))); show(feed) { call -> ProviderWorld.Reply(if (call.endpoint == "live_chat/get_item_context_menu") """{"m":{"menuServiceItemRenderer":{"text":{"runs":[{"text":"Block"}]},"icon":{"iconType":"BLOCK"},"serviceEndpoint":{"commandMetadata":{"webCommandMetadata":{"apiUrl":"/youtubei/v1/live_chat/moderate"}},"moderateLiveChatEndpoint":{"params":"b"}}}}}""" else "{}") }
        compose.waitUntil(10_000) { count("watch_chat_line") == 2 }; compose.onAllNodesWithTag("watch_chat_line")[1].performSemanticsAction(SemanticsActions.OnLongClick); compose.waitUntil(10_000) { count("watch_chat_deed:0") == 1 }; act("watch_chat_deed:0"); compose.waitUntil(10_000) { count("watch_chat_sure_yes") == 1 }; assertFalse(world!!.calls.any { it.endpoint == "live_chat/moderate" })
        act("watch_chat_sure_yes"); compose.waitUntil(10_000) { world!!.calls.any { it.endpoint == "live_chat/moderate" } }; compose.waitUntil(10_000) { feed.lines.map { it.id } == listOf("b") } }
}
