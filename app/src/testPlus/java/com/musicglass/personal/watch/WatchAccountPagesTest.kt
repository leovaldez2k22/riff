package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.MotionPolicy
import com.musicglass.personal.ProviderWorld
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The pages an account has at YouTube besides its lists: clips, memberships, notification settings, the empty inbox. All answers are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchAccountPagesTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null; private val store by lazy { WatchStore(context, null) }
    @After fun close() { world?.close(); store.close() }
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)
    private fun set(id: String, value: String) = """{"commandMetadata":{"webCommandMetadata":{"apiUrl":"/youtubei/v1/account/set_setting"}},"setSettingEndpoint":{"settingItemId":"$id",$value}}"""
    private val settings = """{"contents":[{"settingsOptionsRenderer":{"title":{"runs":[{"text":"General"}]},"options":[
        {"settingsSwitchRenderer":{"title":{"runs":[{"text":"New videos"}]},"subtitle":{"runs":[{"text":"Of whom you follow"}]},"enabled":true,"enableServiceEndpoint":${set("1", "\"boolValue\":true")},"disableServiceEndpoint":${set("1", "\"boolValue\":false")}}},
        {"settingsSwitchRenderer":{"title":{"runs":[{"text":"Hints"}]},"enabled":false,"enableServiceEndpoint":${set("2", "\"boolValue\":false")},"disableServiceEndpoint":${set("2", "\"boolValue\":true")}}},
        {"settingsSwitchRenderer":{"title":{"simpleText":"In this browser"},"enabled":false,"enableServiceEndpoint":{"signalServiceEndpoint":{}},"disableServiceEndpoint":{"signalServiceEndpoint":{}}}},
        {"dropdownRenderer":{"label":"Letters","entries":[{"dropdownItemRenderer":{"isSelected":true,"label":{"simpleText":"Daily"},"onSelectCommand":${set("3", "\"stringValue\":\"D\"")}}},{"dropdownItemRenderer":{"isSelected":false,"label":{"simpleText":"Weekly"},"onSelectCommand":${set("3", "\"stringValue\":\"W\"")}}}]}}]}},
        {"settingsOptionsRenderer":{"hidden":true,"options":[{"settingsSwitchRenderer":{"title":{"simpleText":"Hidden"},"enabled":true,"enableServiceEndpoint":${set("9", "\"boolValue\":true")},"disableServiceEndpoint":${set("9", "\"boolValue\":false")}}}]}}]}"""

    @Test fun aSettingIsSentAsYouTubeSaysEvenWhenItIsTheOtherWayRound() { val parts = readNoticeSettings(json(settings)); assertEquals(listOf("General"), parts.map { it.title }); val all = parts.single().all; assertEquals(listOf("New videos", "Hints", "Letters"), all.map { it.title })
        assertEquals("""{"settingItemId":"2","newValue":{"boolValue":false}}""", all[1].on!!.body.toString()); assertEquals("account/set_setting", all[1].on!!.path); assertEquals("""{"settingItemId":"3","newValue":{"stringValue":"W"}}""", all[2].ways[1].command.body.toString()); assertEquals("Of whom you follow", all[0].help) }
    @Test fun clipsAreReadWithTheOnesThatAreGone() { val page = readClips(json("""{"contents":{"sortFilterSubMenuRenderer":{"subMenuItems":[{"title":"Newest","selected":true,"navigationEndpoint":{"browseEndpoint":{"browseId":"FEclips","params":"n"}}},{"title":"Oldest","selected":false,"navigationEndpoint":{"browseEndpoint":{"browseId":"FEclips","params":"o"}}}]},"items":[
        {"gridVideoRenderer":{"title":{"runs":[{"text":"A goal"}]},"navigationEndpoint":{"commandMetadata":{"webCommandMetadata":{"url":"/clip/UgAbCdEfGhIjKl"}}},"shortViewCountText":{"simpleText":"3 views"}}},
        {"gridVideoRenderer":{"title":{"runs":[{"text":"No more"}]},"navigationEndpoint":{"openPopupAction":{"popup":{"confirmDialogRenderer":{"title":{"simpleText":"Gone"},"dialogMessages":[{"simpleText":"The video was removed"}]}}}}}}]}}"""))
        assertEquals(listOf("UgAbCdEfGhIjKl", ""), page.all.map { it.id }); assertNull(page.all[0].gone); assertEquals("Gone The video was removed", page.all[1].gone); assertEquals(listOf("n", "o"), page.orders.map { it.token })
        assertEquals(ClipPart("v", 29_000, 39_700), readClipPart("v", json("""{"a":[{"loopCommand":{"loop":false}},{"loopCommand":{"startTimeMs":"29000","endTimeMs":"39700"}}]}"""))) }
    @Test fun aLinkToAClipOpensIt() { assertEquals(WatchLink.Clip("UgAbCdEfGhIjKl"), watchLinkOf("Look: https://youtube.com/clip/UgAbCdEfGhIjKl?si=x")); assertNull(clipIdOf("/clip/a b")); assertNull(clipIdOf("/watch?v=x")) }
    @Test fun membershipsShowChannelsVideosAndTheirChips() { val (page, _) = readPlace(json("""{"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
        {"chipsShelfViewModel":{"contents":[{"chipViewModel":{"text":"Music","selected":false,"tapCommand":{"innertubeCommand":{"continuationCommand":{"token":"T"}}}}}]}},
        {"horizontalShelfViewModel":{"header":{"sectionHeaderViewModel":{"headline":{"content":"For you"}}},"items":[{"lockupViewModel":{"contentId":"UCabcdefghijklmnopqrstuv","contentType":"LOCKUP_CONTENT_TYPE_TV_NETWORK","metadata":{"lockupMetadataViewModel":{"title":{"content":"A maker"},"metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"From 1 a month"}}]}]}}}}}}]}}]}}}}]}}}"""))
        assertEquals("For you", page.shelves.single().title); assertEquals("A maker", (page.items.single() as WatchChannel).name); assertEquals("From 1 a month", (page.items.single() as WatchChannel).subscribers); assertEquals(listOf("T"), page.topics.map { it.token }) }
    @Test fun whatTheInboxSaysOfItselfIsRead() { val page = readTold(json("""{"sections":[{"backgroundPromoRenderer":{"title":{"simpleText":"Nothing yet"},"bodyText":{"simpleText":"Follow somebody"}}}]}""")); assertEquals("Nothing yet" to "Follow somebody", page.notice); assertTrue(page.all.isEmpty()); assertNull(readTold(json("{}")).notice) }

    private fun show(route: (ProviderWorld.Call) -> ProviderWorld.Reply, notes: MutableList<String> = mutableListOf(), page: @Composable (WatchModel) -> Unit) { val w = ProviderWorld(context, true).also { world = it }; w.route = route; val model = WatchModel(context, w.provider, NotedPlayer(), store, CoroutineScope(Dispatchers.Unconfined)) { notes += it }
        compose.setContent { CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(true, 1f)) { page(model) } } }
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    @Test fun aSwitchGoesBackWhenYouTubeDidNotTakeIt() { var works = true; val notes = mutableListOf<String>(); show({ call -> if (call.endpoint == "browse") ProviderWorld.Reply(settings) else ProviderWorld.Reply("{}", if (works) 200 else 400) }, notes) { WatchNoticeSettingsScreen(it, WatchNav(), PaddingValues()) }
        waitFor("watch_notice:1"); val one = compose.onNodeWithTag("watch_notice:1"); one.assertIsOn(); one.performSemanticsAction(SemanticsActions.OnClick); one.assertIsOff(); compose.waitUntil(10_000) { world!!.calls.any { it.endpoint == "account/set_setting" } }; assertTrue(notes.isEmpty())
        works = false; compose.onNodeWithTag("watch_notice:2").performSemanticsAction(SemanticsActions.OnClick); compose.waitUntil(10_000) { notes.isNotEmpty() }; compose.onNodeWithTag("watch_notice:2").assertIsOff() }
}
