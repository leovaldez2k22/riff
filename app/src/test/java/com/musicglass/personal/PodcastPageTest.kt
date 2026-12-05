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

/** 0.46.0, item 5: the Podcasts page, a show, and the player of an episode. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class PodcastPageTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var world: ProviderWorld
    private val model = ShellModel(); private val player = RecordingGateway(); private val notices = ArrayList<String>(); private var failure: FailureAction? = null
    @After fun close() { if (::world.isInitialized) world.close(); PlaybackModes.watch = false }

    private fun episode(id: Char, title: String, length: String = " • 28 min", show: String = "MPSPPLone") = EPISODE_ROW.replace("aaaaaaaaaaa", id.toString().repeat(11)).replace("The episode", title).replace(" • \"},{\"text\":\"28 min", length).replace("MPSPPLone", show)
    private fun page(vararg rows: String, next: String? = null) = ProviderWorld.Reply("""{"contents":{"musicShelfRenderer":{"contents":[${rows.joinToString(",")}]${next?.let { ""","continuations":[{"nextContinuationData":{"continuation":"$it"}}]""" }.orEmpty()}}}}""")
    private fun answers(answer: (ProviderWorld.Call) -> ProviderWorld.Reply?) { world = ProviderWorld(context).apply { route = { call -> answer(call) ?: ProviderWorld.Reply("{}") } } }
    private fun draw(content: @Composable () -> Unit) { compose.mainClock.autoAdvance = false
        compose.setContent { CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context), LocalMotionPolicy provides MotionPolicy(true, 1f)) { RiffTheme { Box(Modifier.fillMaxSize()) { content() } } } } }
    private fun until(what: String = "", done: () -> Boolean) = try { compose.waitUntil(WAIT_MS) { compose.mainClock.advanceTimeByFrame(); done() } } catch (e: ComposeTimeoutException) { throw AssertionError("$what: " + compose.onAllNodes(hasTestTag("podcast_show_list") or hasTestTag("podcast_list") or hasTestTag("episode_player")).printToString(), e) }
    private fun show() = draw { PodcastShowPage(model, 100.dp, "MPSPPLone", "The Show", world.provider, player.gateway) }
    private fun text(words: String) = compose.onAllNodesWithText(words, substring = true).fetchSemanticsNodes().size

    @Test fun aShowHasItsNewestLargeAndTheOthersUnderIt() {
        answers { if (it.browseId == "MPSPPLone") page(episode('a', "Newest one"), episode('b', "Second one"), episode('c', "Third one")) else null }
        show(); until("the rows") { compose.count("show_episode") == 2 }
        assertEquals(1, compose.count("show_newest")); compose.onNodeWithTag("show_title").assertTextEquals("The Show"); assertEquals(0, compose.count("load_more"))
        compose.onAllNodesWithTag("show_episode").onFirst().performClick(); until("the player opens") { model.sheet == "mini" }
        assertTrue(player.asked.toString(), player.asked.any { it.startsWith("playSong") })
        compose.onNodeWithTag("show_back").assertHasClickAction()
    }
    @Test fun oneEpisodeIsEnoughAndOneWithoutALengthIsThere() {
        answers { if (it.browseId == "MPSPPLone") page(episode('a', "Only one", "")) else null }
        show(); until("the newest") { compose.count("show_newest") == 1 }; assertEquals(0, compose.count("show_episode")); assertTrue(text("Only one") > 0)
    }
    @Test fun olderEpisodesComeWhenAskedForAndAFailureKeepsThePage() {
        var down = true
        answers { c -> if (c.continuation == "older") { if (down) ProviderWorld.Reply("", 500) else page(episode('c', "Third one")) } else if (c.browseId == "MPSPPLone") page(episode('a', "Newest one"), episode('b', "Second one"), next = "older") else null }
        show(); until("more") { compose.count("load_more") == 1 }
        compose.onNodeWithTag("load_more").performClick(); until("the problem") { compose.count("load_more_problem") == 1 }; assertEquals(1, compose.count("show_episode"))
        down = false; compose.onNodeWithTag("load_more").performClick(); until("the older one") { compose.count("show_episode") == 2 }; until("the end") { compose.count("load_more") == 0 }
    }
    @Test fun aShowThatCannotBeReadHasRetry() {
        var down = true
        answers { if (it.browseId == "MPSPPLone") { if (down) ProviderWorld.Reply("", 500) else page(episode('a', "Newest one")) } else null }
        show(); val retry = hasText("Try again") or hasText("Retry"); until("retry") { compose.onAllNodes(retry).fetchSemanticsNodes().isNotEmpty() }
        down = false; compose.onAllNodes(retry).onFirst().performClick(); until("the newest") { compose.count("show_newest") == 1 }
    }
    @Test fun aShowWithoutEpisodesSaysSo() { answers { null }; show(); until("empty") { text("Nothing here yet") > 0 }; assertEquals(0, compose.count("show_newest")) }

    private fun shelves() = answers { c -> when { c.endpoint == "browse" && c.browseId == "FEmusic_podcasts" || c.endpoint == "search" -> page(episode('a', "First show's"), episode('b', "Second show's", show = "MPSPPLtwo"), episode('c', "Third show's", show = "MPSPPLthree"))
        c.browseId?.startsWith("MPSP") == true -> page(episode('d', "Of a show", show = c.browseId!!)); else -> null } }
    private fun podcasts() = draw { PodcastPage(model, 100.dp, world.provider, player.gateway) }
    @Test fun thePageHasTheStageAndItsGenres() {
        shelves(); model.podcastGenre = "Tech"; podcasts(); until("the stage") { compose.count("podcast_loading") == 0 && compose.count("podcast_stage") > 0 }
        compose.onNodeWithTag("podcast_genre_tech").assertIsSelected(); compose.onNodeWithTag("podcast_genre_for_you").performClick(); compose.mainClock.advanceTimeByFrame(); assertEquals("For you", model.podcastGenre)
    }
    @Test fun withNothingReachedThereIsRetry() {
        answers { ProviderWorld.Reply("", 500) }; model.podcastGenre = "Tech"; podcasts()
        until("retry") { compose.onAllNodes(hasText("Try again") or hasText("Retry")).fetchSemanticsNodes().isNotEmpty() }
    }

    // ---- the player

    private val hour = 3_600_000L
    private val playing = PlaybackUiState(mediaId = "yt:aaaaaaaaaaa", title = "The episode", artist = "The Show", albumId = "MPSPPLone", playing = true, wantsPlayback = true, durationMs = hour, positionMs = 600_000)
    private fun open(state: PlaybackUiState = playing, about: String = "About it.\n\n0:00 Start\n10:00 Middle\n50:00 End") {
        answers { c -> if (c.endpoint == "player") ProviderWorld.Reply("""{"videoDetails":{"shortDescription":${kotlinx.serialization.json.JsonPrimitive(about)}}}""") else null }
        player.shown = state; model.sheet = "mini"
        compose.setContent { CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context), LocalMotionPolicy provides MotionPolicy(true, 1f)) { RiffTheme {
            val scope = rememberCoroutineScope(); val rooms = remember { RadioRooms(scope) }
            EpisodePlayerHost({ 1f }, model, rooms, player.gateway, world.provider, null, emptyMap(), { failure = it }, { notices += it }, { _, _ -> }, {}) } } }
    }
    @Test fun theEpisodeHasItsControlsAndNoSongs() {
        open(); listOf("episode_close", "episode_more", "episode_speed", "episode_back", "episode_play", "episode_forward", "episode_queue", "mode_listen", "mode_watch").forEach { compose.onNodeWithTag(it).assertIsDisplayed().assertHasClickAction() }
        compose.onNodeWithTag("episode_at").assertTextEquals("10:00"); compose.onNodeWithTag("episode_left").assertTextEquals("-50:00")
        compose.onNodeWithTag("episode_back").performClick(); compose.onNodeWithTag("episode_forward").performClick()
        assertTrue(player.asked.toString(), "seekTo(585000)" in player.asked && "seekTo(630000)" in player.asked)
        compose.onNodeWithTag("episode_play").performClick(); assertTrue(player.asked.any { it.startsWith("toggle") })
        compose.onNodeWithTag("episode_show").performClick(); compose.waitForIdle(); assertEquals("", model.sheet)
    }
    @Test fun aChapterGoesToItsTime() {
        open(); compose.waitUntil(WAIT_MS) { compose.count("episode_chapter_row") == 3 }; compose.onNodeWithTag("episode_chapter").assertTextEquals("Middle")
        compose.onAllNodesWithTag("episode_chapter_row")[2].performScrollTo().performClick(); assertTrue(player.asked.toString(), "seekTo(3000000)" in player.asked)
        compose.onNodeWithTag("episode_about").assertTextEquals("About it.")
    }
    @Test fun withoutChaptersThereIsNoList() { open(about = "Only words."); compose.waitUntil(WAIT_MS) { compose.count("episode_about") == 1 }; assertEquals(0, compose.count("episode_chapter_row")) }
    @Test fun changingTenTimesBetweenListenAndWatchEndsWhereItShould() {
        open(); repeat(10) { compose.onNodeWithTag(if (it % 2 == 0) "mode_watch" else "mode_listen").performClick() }
        compose.waitForIdle(); compose.onNodeWithTag("mode_listen").assertIsSelected(); assertFalse(PlaybackModes.watch)
    }
    @Test fun fullScreenGoesAndComesBack() {
        open(); compose.onNodeWithTag("mode_watch").performClick(); compose.waitForIdle(); compose.onNodeWithTag("episode_full_open").performClick(); compose.waitForIdle()
        compose.onNodeWithTag("episode_full").assertIsDisplayed(); assertEquals(0, compose.count("episode_play")); compose.onNodeWithTag("room_full_close").performClick(); compose.waitForIdle(); compose.onNodeWithTag("episode_play").assertIsDisplayed()
    }
    @Test fun theQueueLiesOverIt() { open(); compose.onNodeWithTag("episode_queue").performClick(); compose.waitForIdle(); assertEquals("queue", model.sheet) }
    @Test @Config(sdk = [36], qualifiers = "w360dp-h640dp", fontScale = 2f) fun onASmallPhoneWithLargeTextEveryControlCanBeReached() {
        open(); listOf("episode_close", "episode_more", "mode_listen", "mode_watch").forEach { compose.onNodeWithTag(it).assertIsDisplayed() }
        listOf("episode_back", "episode_play", "episode_forward", "episode_queue", "episode_speed").forEach { compose.onNodeWithTag(it).performScrollTo().assertIsDisplayed() }
    }
}
