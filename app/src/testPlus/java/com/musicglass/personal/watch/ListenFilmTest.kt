package com.musicglass.personal.watch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.musicglass.personal.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Watch's player over a film of Listen's: its gestures in the page, its controls over the whole screen, and Listen's own speed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class ListenFilmTest {
    @get:Rule val compose = createComposeRule()
    private val playing = PlaybackUiState(mediaId = "yt:aaaaaaaaaaa", title = "The film", artist = "The maker", playing = true, wantsPlayback = true, durationMs = 3_600_000, positionMs = 600_000, index = 1,
        queue = listOf("a", "b", "c").map { QueueEntry("yt:$it", it, "", null) })
    private val player = RecordingGateway(playing); private var full = 0
    @After fun letGo() { ListenFilm.hold.end(); ListenFilm.turned = false }
    private fun count(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun page() = compose.setContent { CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(LocalContext.current), LocalMotionPolicy provides MotionPolicy(true, 1f)) { RiffTheme { Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) { ListenOver(player.gateway) { full++ } } } } }

    @Test fun twoTapsSkipAndEachOneAfterThemGoesFurther() {
        page(); val over = compose.onNodeWithTag("listen_over")
        repeat(3) { over.performTouchInput { down(Offset(width * .9f, height * .5f)); advanceEventTime(30); up(); advanceEventTime(90) } }
        assertEquals(player.asked.toString(), 2, player.asked.count { it == "seekTo(610000)" })
        compose.onNodeWithTag("watch_skipped").assertIsDisplayed()
    }
    @Test fun aTapBringsTheControlsWithTheOnesBeforeAndAfter() {
        page(); assertEquals(0, count("listen_play")); compose.onNodeWithTag("listen_over").performTouchInput { down(Offset(width * .5f, height * .2f)); up() }; compose.waitForIdle()
        listOf("listen_play", "listen_captions", "watch_jump_back", "watch_jump_on", "watch_previous", "watch_next").forEach { compose.onNodeWithTag(it).assertIsDisplayed() }
        compose.onNodeWithTag("watch_next").performClick(); assertTrue(player.asked.toString(), player.asked.any { it.startsWith("next") })
        compose.onNodeWithTag("episode_full_open").performClick(); assertEquals(1, full)
    }
    @Test fun holdingAsksForTwiceTheSpeedAndLettingGoForTheOldOne() {
        page(); val over = compose.onNodeWithTag("listen_over"); compose.mainClock.autoAdvance = false
        over.performTouchInput { down(center) }; compose.mainClock.advanceTimeBy(900); assertTrue(ListenFilm.hold.on); assertTrue(player.asked.toString(), "setPlaybackSpeed(2.0)" in player.asked)
        over.performTouchInput { up() }; compose.waitForIdle(); compose.mainClock.advanceTimeBy(300); compose.waitForIdle(); assertFalse(ListenFilm.hold.on); assertEquals("setPlaybackSpeed(1.0)", player.asked.last { it.startsWith("setPlaybackSpeed") })
    }
    @Test fun theWholeScreenHasWatchsControlsAndNoneOfItsLikes() {
        compose.setContent { CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(LocalContext.current), LocalMotionPolicy provides MotionPolicy(true, 1f)) { RiffTheme {
            ListenFull(FullFilm("The film", "The maker", false, player.gateway, null, listOf(Chapter(0, "Start"), Chapter(300_000, "Middle")), {}, {}, { full++ })) {} } } }
        listOf("fs_play", "watch_jump_on", "listen_full_captions", "listen_full_quality", "fs_speed", "fs_lock", "fs_settings", "fs_clock").forEach { compose.onNodeWithTag(it, useUnmergedTree = true).assertExists() }
        assertEquals(0, count("watch_full_like")); compose.onNodeWithTag("room_full_close").performClick(); assertEquals(1, full)
    }
    @Test fun listenIsNeverAskedForMoreThanItsOwnSpeedGoes() {
        val choices = WatchChoices(androidx.test.core.app.ApplicationProvider.getApplicationContext()); choices.set(WatchPick.Fast, 400); assertEquals(200, listenFast(choices)); choices.set(WatchPick.Fast, 150); assertEquals(150, listenFast(choices)); choices.set(WatchPick.Fast, 200)
    }
}
