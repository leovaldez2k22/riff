package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasTestTag
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.AccessibilitySettings
import com.musicglass.personal.LocalAudioTrack
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.PlaybackUiState
import com.musicglass.personal.ProviderStream
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.ProviderWorld
import com.musicglass.personal.ScriptedResolver
import com.musicglass.personal.fixtureStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Watch on a phone's screen, with recorded answers in place of YouTube and a player that only takes notes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    private val store by lazy { WatchStore(context, null) }
    private val player = NotedPlayer(); private var crossed = 0
    @After fun close() { world?.close(); store.close() }

    private fun fixture(name: String) = javaClass.getResource("/watch/$name.json")!!.readText()
    private fun show(topics: Boolean = true, signedIn: Boolean = false) {
        context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().clear().apply { if (topics) putStringSet("topics", setOf("Science", "Nature", "Space")) }.commit()
        val w = ProviderWorld(context, signedIn).also { world = it }
        w.route = { call -> when {
            call.endpoint == "search" -> ProviderWorld.Reply(fixture("search"))
            call.endpoint == "next" -> ProviderWorld.Reply(fixture(if (call.continuation == null) "next" else "comments"))
            call.endpoint == "browse" && call.field("params") != null -> ProviderWorld.Reply(fixture("channel_videos"))
            call.endpoint == "browse" -> ProviderWorld.Reply(fixture("channel"))
            call.endpoint.startsWith("reel") -> ProviderWorld.Reply(fixture("reel"))
            "suggestqueries" in call.host -> ProviderWorld.Reply("""x(["s",[["sailing storm",0]]])""")
            else -> ProviderWorld.Reply("{}", 404) } }
        repeat(4) { (w.runtime.resolver as ScriptedResolver).enqueue().complete(Result.success(fixtureStream())) }
        compose.setContent { WatchScreen(w.provider, player, AccessibilitySettings(context), store) { crossed++ } }
    }
    /** A tag as it is, or with ":*" any that begins so. */
    private fun some(tag: String) = if (!tag.endsWith(":*")) hasTestTag(tag) else SemanticsMatcher("tag begins with $tag") { node -> node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(tag.dropLast(1)) == true }
    private fun count(tag: String) = compose.onAllNodes(some(tag)).fetchSemanticsNodes().size
    private fun waitFor(tag: String) = compose.waitUntil(20_000) { count(tag) > 0 }

    @Test fun someoneNewPicksThreeTopicsAndThenHasAHome() {
        show(topics = false); waitFor("watch_pick_done"); compose.onNodeWithTag("watch_pick_done").assertIsNotEnabled()
        listOf("Science", "Nature").forEach { compose.onNodeWithTag("watch_pick:$it").performClick() }; compose.onNodeWithTag("watch_pick_done").assertIsNotEnabled()
        compose.onNodeWithTag("watch_pick:Space").performClick(); compose.onNodeWithTag("watch_pick_done").assertIsEnabled().performClick()
        waitFor("watch_card:*"); assertEquals(0, count("watch_pick_done")); assertEquals(3, chosenTopics(context).size)
    }

    @Test fun aVideoOpensItsPageShrinksToTheBarAndCloses() {
        show(); waitFor("watch_card:*"); compose.onAllNodes(some("watch_card:*")).onFirst().performClick()
        waitFor("watch_video"); waitFor("watch_about"); compose.onNodeWithTag("watch_video").assertIsDisplayed(); assertTrue("What played is silent while the video is looked up", player.pauses > 0)
        compose.waitUntil(5_000) { player.played != null }; assertTrue("Listen's queue and history leave it alone", player.played!!.watch)
        waitFor("watch_follow"); compose.onNodeWithTag("watch_follow").performClick(); compose.waitUntil(5_000) { store.followed(world!!.provider.storageScopeKey()).size == 1 }
        waitFor("watch_comments"); compose.onNodeWithTag("watch_comments").performScrollTo().performClick(); waitFor("watch_talk"); compose.onNodeWithTag("watch_talk_close").performClick()
        compose.waitUntil(5_000) { count("watch_talk") == 0 }; compose.onNodeWithTag("watch_picture").performClick(); waitFor("watch_shrink"); compose.onNodeWithTag("watch_shrink").performClick()
        compose.waitUntil(5_000) { count("watch_video") == 0 }; compose.onNodeWithTag("watch_mini").assertIsDisplayed(); compose.onNodeWithTag("watch_mini_close").performClick()
        compose.waitUntil(5_000) { count("watch_mini") == 0 }; compose.runOnIdle { assertEquals("", player.state.mediaId) }
    }

    @Test fun everyTabOpensAndSearchFinds() {
        show(); waitFor("watch_card:*")
        compose.onNodeWithTag("watch_tab:Subs").performClick(); waitFor("watch_subs_title")
        compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_you_title"); compose.onNodeWithTag("watch_open_history").performClick(); waitFor("watch_history"); compose.onNodeWithTag("watch_tab:You").performClick(); waitFor("watch_you")
        compose.onNodeWithTag("watch_tab:Search").performClick(); waitFor("watch_field"); compose.onNodeWithTag("watch_field").performTextInput("sailing storm"); compose.onNodeWithTag("watch_field").performImeAction()
        waitFor("watch_filter:Videos"); compose.waitUntil(20_000) { count("watch_card:*") + count("watch_channel:*") > 0 }; assertEquals(listOf("sailing storm"), recentWords(context))
        compose.onNodeWithTag("watch_tab:Shorts").performClick(); waitFor("watch_short_page:ToPuVvVi6Sg")
    }

    @Test fun theWayBackToListenIsOnHome() { show(); waitFor("watch_listen"); compose.onNodeWithTag("watch_listen").performClick(); compose.runOnIdle { assertEquals(1, crossed) } }
}

internal class NotedPlayer : PlaybackGateway {
    override var state by mutableStateOf(PlaybackUiState()); override val positionMs = 0L; var pauses = 0; var played: ProviderTrack? = null
    override fun toggle() { state = state.copy(playing = !state.playing, wantsPlayback = !state.wantsPlayback) } ; override fun setSleepTimer(minutes: Int) {} ; override fun pause() { pauses++; state = state.copy(playing = false, wantsPlayback = false) } ; override fun resume() {} ; override fun next() {} ; override fun previous() {} ; override fun previousSong() {}
    override fun seekTo(positionMs: Long) {} ; override fun toggleShuffle() {} ; override fun cycleRepeat() {} ; override fun moveQueueItem(from: Int, to: Int) {} ; override fun seekQueueItem(index: Int) {}
    override fun enqueueProvider(track: ProviderTrack, stream: ProviderStream) {} ; override fun playSong(track: ProviderTrack) {} ; override fun restoreAudio(track: ProviderTrack, position: Long) {}
    override fun playAlbum(tracks: List<ProviderTrack>, index: Int) {} ; override fun playCollection(tracks: List<ProviderTrack>, index: Int, title: String, shuffle: Boolean) {} ; override fun stageLive(track: ProviderTrack) {}
    override fun replaceProvider(track: ProviderTrack, stream: ProviderStream, position: Long) {} ; override fun attachVideo(surface: android.view.SurfaceView?) {} ; override fun detachVideo(surface: android.view.SurfaceView) {}
    override fun removeQueueItem(index: Int) {} ; override fun dropTrack(videoId: String) {} ; override fun playProvider(track: ProviderTrack, stream: ProviderStream, startPositionMs: Long) { played = track; state = PlaybackUiState(mediaId = "yt:${track.videoId}", title = track.title, artist = track.artist, watch = track.watch, playing = true, wantsPlayback = true, durationMs = 600_000) }
    override fun playLocal(track: LocalAudioTrack) {} ; override fun clearProviderPlayback() { state = PlaybackUiState() } ; override fun close() {}
}
