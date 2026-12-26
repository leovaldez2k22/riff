package com.musicglass.personal.watch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.ProviderWorld
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Giving points to a video, and the account's earlier searches, against a made-up account and made-up answers. Nothing here reaches YouTube. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchHypeTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    @After fun close() { world?.close() }
    private fun json(text: String) = Json.parseToJsonElement(text)
    private fun world(sync: String = "fixture-sync-A", route: (ProviderWorld.Call) -> ProviderWorld.Reply) = ProviderWorld(context, true, sync).also { world = it; it.route = route }
    private val give = """{"commandMetadata":{"webCommandMetadata":{"apiUrl":"/youtubei/v1/hype/hype_video"}},"hypeVideoEndpoint":{"videoId":"v"}}"""
    private fun button(name: String, tap: String) = """{"buttonViewModel":{"title":"$name","onTap":{"innertubeCommand":$tap}}}"""
    private fun card(state: String, tap: String = give) = """{"x":{"hypeTeaserCarouselItemViewModel":{"title":{"content":"Hype this video"},"description":{"content":"3 left"},"hypeTeaserEntityKey":"k","hypeButton":${button("Hype", tap)},"hypeAgainButton":${button("Hype again", tap)},"leaderboardButton":${button("Leaderboard", """{"browseEndpoint":{"browseId":"FEhype_leaderboard"}}""")}}},
        "frameworkUpdates":{"entityBatchUpdate":{"mutations":[{"payload":{"hypeTeaserEntity":{"key":"other","buttonState":"HYPE_TEASER_BUTTON_STATE_LEADERBOARD"}}},{"payload":{"hypeTeaserEntity":{"key":"k","buttonState":"HYPE_TEASER_BUTTON_STATE_$state"}}},
        {"payload":{"hypePointsEntity":{"expandedRollToNumber":{"text":"10,850","value":"10850"},"hypePointsFactoidLabel":"Hype points"}}}]}}}"""

    @Test fun theButtonThatCountsIsTheOneItsStateNames() {
        val one = readHypeOffer(json(card("HYPE")))!!; assertEquals("Hype", one.button); assertEquals("3 left", one.help); assertTrue(one.open); assertEquals("hype/hype_video", one.give?.path); assertTrue(one.give!!.phone)
        assertEquals("Hype again", readHypeOffer(json(card("HYPE_AGAIN")))!!.button)
        val full = readHypeOffer(json(card("LEADERBOARD")))!!; assertFalse(full.open); assertNull(full.give); assertEquals("Leaderboard", full.button); assertNull(readHypeOffer(json("{}")))
    }
    @Test fun aButtonMayOnlyNameThePanelThatHoldsTheCommand() {
        val open = """{"showEngagementPanelEndpoint":{"identifier":{"tag":"PAhype_give"},"globalConfiguration":{"params":"G"}}}"""; val one = readHypeOffer(json(card("HYPE", open)))!!; assertNull(one.give); assertEquals("PAhype_give", one.ask!!.body["panelId"].string); assertEquals("G", one.ask!!.body["params"].string)
        assertEquals("T", asksHype(json("""{"continuationCommand":{"token":"T","request":"CONTINUATION_REQUEST_TYPE_GET_PANEL"}}"""))!!.body["continuation"].string); assertNull(asksHype(json("""{"showEngagementPanelEndpoint":{"identifier":{"tag":"comments"}}}""")))
    }
    @Test fun nothingThatCostsMoneyIsEverSent() { listOf("hype/purchase_hype", "hype/buy", "payments/hype", "hype/get_order").forEach { assertNull(it, givesHype(json("""{"commandMetadata":{"webCommandMetadata":{"apiUrl":"/youtubei/v1/$it"}},"hypeVideoEndpoint":{"videoId":"v"}}"""))) } }
    @Test fun theWayToGivePointsIsFollowedThroughThePanelsAndGoesWhereItCameFrom() = runBlocking {
        val open = """{"showEngagementPanelEndpoint":{"identifier":{"tag":"PAhype_give"},"globalConfiguration":{"params":"G"}}}"""
        val w = world { call -> ProviderWorld.Reply(when (call.endpoint) { "next" -> card("HYPE", open); "get_panel" -> """{"content":{"go":$give}}"""; "hype/hype_video" -> """{"actionResult":{"status":"STATUS_SUCCEEDED"}}"""; else -> "{}" }) }
        val acts = WatchActs(w.provider.sessionManager); val hypes = WatchHypes(acts, WatchExtras.shared) { true }; val details = WatchDetails(WatchVideo("dQw4w9WgXcQ", "Knots", "Boats", age = "2 days ago"), channel = null)
        val panel = hypes.panel(details).getOrThrow(); assertEquals("hype/hype_video", panel.give?.path); assertEquals("10,850 hype points", panel.points); assertNotNull(hypes.of("dQw4w9WgXcQ"))
        assertTrue(w.calls.none { it.endpoint.startsWith("hype/") }); assertTrue(acts.hype(panel.give!!).isSuccess); val sent = w.calls.last(); assertEquals("hype/hype_video", sent.endpoint); assertEquals("m.youtube.com", sent.host); assertEquals("v", sent.body["videoId"].string)
    }
    @Test fun aVideoThatIsTooOldOrTooLargeIsNotAskedAbout() {
        fun of(age: String, fans: String = "12K subscribers") = mayHype(WatchDetails(WatchVideo("dQw4w9WgXcQ", "K", "B", age = age), channel = WatchChannel("UC1", "B", subscribers = fans)))
        assertTrue(of("3 hours ago")); assertTrue(of("7 days ago")); assertFalse(of("2 weeks ago")); assertFalse(of("3 hours ago", "1.2M subscribers")); assertFalse(of("3 hours ago", "500K subscribers")); assertTrue(of("3 hours ago", ""))
    }

    private val site = """<html>"DELEGATED_SESSION_ID":"123","SBOX_SETTINGS":{"PSUGGEST_TOKEN":"TOK","VISITOR_DATA":"V","SESSION_INDEX":"2"},"x":{}"""
    @Test fun thePagesKeysForItsFieldAreFoundOnceTheyAreWhole() {
        assertEquals(FieldKeys("TOK", "V", "2", "123"), readFieldKeys(Json, site)); assertNull(readFieldKeys(Json, site.take(60))); assertNull(readFieldKeys(Json, "<html>")); assertNull(readFieldKeys(Json, """"SBOX_SETTINGS":{"A":1}""")!!.token)
    }
    @Test fun earlierSearchesAreAskedForWithThePagesTokenAndTheSecondPlaceHelpsTheFirst() = runBlocking {
        val own = """x(["",[["Sails",35,[39]],["boats",0,[512]]]])"""
        val w = world("123") { call -> ProviderWorld.Reply(if (call.endpoint.endsWith("search")) (if (call.host == "m.youtube.com") own else """x(["",[],{}])""") else site.replace("DELEGATED_SESSION_ID", "DATASYNC_ID").replace("\"2\"", "\"0\"")) }; val past = WatchPast(w.provider.sessionManager)
        assertEquals(listOf("Sails"), past.asked().map { it.words }); assertEquals("Sails", past.last.single().words); val asked = w.calls.filter { it.endpoint.endsWith("search") }; assertEquals(List(4) { "TOK" }, asked.map { it.query["tok"] }); assertEquals(List(4) { "0" }, asked.map { it.query["authuser"] })
        assertTrue("only Google's own places hear of the account", w.calls.all { it.host.endsWith("youtube.com") }); val before = w.calls.size; past.asked(); assertEquals("the page is not asked again", before + 4, w.calls.size)
    }
    @Test fun theLogCountsAndTellsNoWord() { val shape = searchedShape(Json, """x(["",[["Sails to Rome",35,[39]],["boats",0,[512]]]])"""); assertTrue(shape, shape.startsWith("lines=2")); assertFalse("Rome" in shape || "boats" in shape) }
}
