package com.musicglass.personal

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 0.46.0, item 6: the building with its states, stepping into a room, and the rooms themselves. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class RadioPageTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var world: ProviderWorld
    @After fun close() { if (::world.isInitialized) world.close(); PlaybackModes.watch = false }
    private fun live(id: String, title: String, count: String) = """{"lockupViewModel":{"contentId":"$id","metadata":{"lockupMetadataViewModel":{"title":{"content":"$title"},"metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"$count watching"}}]}]}}}},"contentImage":{"thumbnailViewModel":{"overlays":[{"badge":{"text":"LIVE","badgeStyle":"THUMBNAIL_OVERLAY_BADGE_STYLE_LIVE"}}]}}}}"""
    private fun page(vararg streams: String) = ProviderWorld.Reply("{\"contents\":{\"twoColumnBrowseResultsRenderer\":{\"tabs\":[${streams.joinToString(",")}]}}}")
    private val resolver get() = world.runtime.resolver as ScriptedResolver
    private val model = ShellModel(); private val player = RecordingGateway(); private val notices = ArrayList<String>()
    private lateinit var rooms: RadioRooms

    private fun building(answer: (String) -> ProviderWorld.Reply) {
        world = ProviderWorld(context).apply { route = { call -> answer(radioChannels.firstOrNull { it.id == call.field("browseId") }?.handle ?: ("page of " + call.endpoint.substringAfter('@').substringBefore('/'))) } }; resolver.enqueue()
        compose.mainClock.autoAdvance = false
        compose.setContent { CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context), LocalMotionPolicy provides MotionPolicy(true, 1f)) { RiffTheme {
            val scope = rememberCoroutineScope(); rooms = remember { RadioRooms(scope) }
            CompositionLocalProvider(LocalRadioRooms provides rooms) { Box(Modifier.fillMaxSize()) { RadioPage(model, 100.dp, world.provider, player.gateway, { notices += it }, hour = 22) } } } } }
    }
    // The first test in a fresh Riff+ test process waits about 27 s for it to start, whichever test it is; a busy lane adds to that.
    private fun until(tag: String) { compose.waitUntil(FIRST_WAIT_MS) { compose.mainClock.advanceTimeByFrame(); compose.count(tag) > 0 }; repeat(5) { compose.mainClock.advanceTimeByFrame() } }
    private val lofi = page(live("aaaaaaaaaaa", "lofi hip hop radio", "12K"), live("bbbbbbbbbbb", "synthwave radio", "300"))

    @Test fun eachStationHasAWindowOnTheFloorItsTitleNames() {
        building { if (it == "LofiGirl") lofi else page() }
        until("radio_window")
        compose.waitUntil(WAIT_MS) { compose.mainClock.advanceTimeByFrame(); !RadioDirectory.get(context, world.provider).busy }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithContentDescription("lofi hip hop radio", substring = true).assertIsDisplayed()
            .assert(hasContentDescription("12K", substring = true)).assertHasClickAction()
        assertTrue("the other channels of the floor are dark", compose.count("radio_dark") > 0)
        compose.onAllNodesWithTag("radio_dark").onFirst().performClick()
        compose.mainClock.advanceTimeByFrame(); assertEquals(1, notices.size)
    }
    @Test fun aChannelThatDoesNotAnswerToItsIdIsAskedForItsPage() {
        building { when (it) { "page of LofiGirl" -> ProviderWorld.Reply("<script>var ytInitialData = ${lofi.body};</script>"); "LofiGirl" -> ProviderWorld.Reply("", 400); else -> page() } }
        until("radio_window")
        compose.onNodeWithContentDescription("lofi hip hop radio", substring = true).assertIsDisplayed()
    }
    @Test fun aTapStepsInAndTheOpenRoomKnowsItsWindow() {
        building { if (it == "LofiGirl") lofi else page() }
        until("radio_window")
        compose.onNodeWithContentDescription("lofi hip hop radio", substring = true).performClick(); compose.mainClock.advanceTimeByFrame()
        assertEquals("mini", model.sheet); assertEquals("aaaaaaaaaaa", rooms.here); assertNotNull(rooms.origin)
    }
    @Test fun withNothingReachedThereIsOneRetryAndTheShop() {
        var down = true
        building { if (down) ProviderWorld.Reply("", 500) else if (it == "LofiGirl") lofi else page() }
        compose.waitUntil(WAIT_MS) { compose.mainClock.advanceTimeByFrame(); compose.onAllNodesWithText("Try again").fetchSemanticsNodes().isNotEmpty() || compose.onAllNodesWithText("Retry").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, compose.count("radio_search")); down = false
        (compose.onAllNodesWithText("Try again").fetchSemanticsNodes().isNotEmpty()).let { compose.onNodeWithText(if (it) "Try again" else "Retry").performClick() }
        until("radio_window")
    }
    @Test fun theShopSearchesForMore() {
        building { if (it == "LofiGirl") lofi else page() }
        until("radio_window"); compose.waitUntil(WAIT_MS) { compose.mainClock.advanceTimeByFrame(); !RadioDirectory.get(context, world.provider).busy }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        compose.mainClock.autoAdvance = true
        compose.onNodeWithTag("radio_list").performScrollToNode(hasTestTag("radio_search")); compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("radio_search").performClick(); compose.mainClock.advanceTimeByFrame()
        assertEquals("Search", model.tab); assertTrue(model.searchQuery.isNotEmpty())
    }

    // ---- rooms

    private val stations = listOf("aaaaaaaaaaa" to LOFI, "bbbbbbbbbbb" to JAZZ, "ccccccccccc" to JAZZ).map { (id, floor) -> RadioStation(id, "Station ${id[0]}", "Channel", "LofiGirl", floor, 1200) }
    private var failure: FailureAction? = null
    private fun room(state: PlaybackUiState) {
        world = ProviderWorld(context).apply { route = { ProviderWorld.Reply("", 500) } }; repeat(3) { resolver.fail(FixtureFailure.entries.first()) }; player.shown = state; model.sheet = "mini"
        compose.setContent { CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context), LocalMotionPolicy provides MotionPolicy(true, 1f)) { RiffTheme {
            val scope = rememberCoroutineScope(); rooms = remember { RadioRooms(scope).also { it.order = stations } }
            RadioRoomHost({ 1f }, model, rooms, player.gateway, world.provider, null, { failure = it }, { notices += it }) } } }
    }
    private val playing = PlaybackUiState(mediaId = "yt:aaaaaaaaaaa", title = "Station a", artist = "Channel", playing = true, wantsPlayback = true, live = true)

    @Test fun aRoomSaysWhatItIsAndHasItsControls() {
        room(playing)
        compose.onAllNodesWithText("Station a").onFirst().assertIsDisplayed(); compose.onNodeWithText("1.2K", substring = true).assertIsDisplayed()
        listOf("room_back", "room_more", "room_keep", "room_above", "room_play", "room_below", "room_full", "mode_listen", "mode_watch").forEach { compose.onNodeWithTag(it).assertIsDisplayed().assertHasClickAction() }
        compose.onNodeWithTag("room_play").assert(hasAnyDescendant(hasContentDescription("Pause")) or hasContentDescription("Pause")).performClick()
        assertTrue(player.asked.toString(), player.asked.any { it.startsWith("toggle") })
        compose.onNodeWithTag("room_back").performClick(); compose.waitForIdle(); assertEquals("", model.sheet)
    }
    @Test fun theHeartKeepsTheRoom() {
        room(playing); compose.onNodeWithTag("room_keep").performClick(); compose.waitForIdle()
        assertEquals(listOf("Station a"), KeptRooms.get(context, world.provider).rooms.map { it.title }); assertEquals(1, notices.size)
        compose.onNodeWithTag("room_keep").performClick(); compose.waitForIdle(); assertTrue(KeptRooms.get(context, world.provider).rooms.isEmpty())
    }
    @Test fun theNextRoomIsTunedAndOneThatCannotBeHadSaysSo() {
        room(playing); compose.onNodeWithTag("room_below").performClick()
        compose.waitUntil(WAIT_MS) { rooms.here == "bbbbbbbbbbb" }
        compose.waitUntil(WAIT_MS) { rooms.trouble }; compose.waitForIdle()
        compose.onNodeWithText("reached", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("room_play").assert(hasAnyDescendant(hasContentDescription("Play")) or hasContentDescription("Play"))
    }
    @Test fun watchingIsKeptForTheNextStation() {
        room(playing); compose.onNodeWithTag("mode_watch").performClick(); compose.waitForIdle()
        compose.onNodeWithTag("mode_watch").assertIsSelected(); assertTrue(PlaybackModes.watch)
    }
    @Test fun fullScreenHasNothingOverThePictureAndATapReturns() {
        room(playing); compose.onNodeWithTag("room_full").performClick(); compose.waitForIdle()
        assertEquals(0, compose.count("room_play")); assertTrue(PlaybackModes.watch)
        compose.onNodeWithTag("room_full_close").performClick(); compose.waitForIdle(); compose.onNodeWithTag("room_play").assertIsDisplayed()
    }
    @Test @Config(sdk = [36], qualifiers = "w360dp-h640dp", fontScale = 2f) fun onASmallPhoneWithLargeTextEveryControlIsThere() {
        room(playing); listOf("room_back", "room_play", "room_keep", "room_full").forEach { compose.onNodeWithTag(it).assertIsDisplayed() }
    }
    @Test fun aSongFromElsewhereOpensItsOwnRoomFirst() {
        room(playing.copy(mediaId = "yt:zzzzzzzzzzz", title = "Other radio")); compose.onAllNodesWithText("Other radio").onFirst().assertIsDisplayed()
    }
    @Test fun listenDriftRunsSeventyFivePercentSlower() {
        assertEquals(0.0425f, RADIO_DRIFT_SPEED, 1e-6f)
        assertEquals(0.0425f, advanceDriftPhase(0f, 1_000_000_000L), 1e-6f)
        assertEquals(1.0f + 0.0425f * 2.5f, advanceDriftPhase(1.0f, 2_500_000_000L), 1e-6f)
    }
}
private const val FIRST_WAIT_MS = 120_000L
