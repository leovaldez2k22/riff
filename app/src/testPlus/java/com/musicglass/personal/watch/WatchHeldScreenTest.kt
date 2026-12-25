package com.musicglass.personal.watch

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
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

/** The kept speed through repeats, and a locked screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w873dp-h393dp-land")
class WatchHeldScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private class SpeedPlayer(val noted: NotedPlayer) : PlaybackGateway by noted { override fun setPlaybackSpeed(speed: Float) { noted.state = noted.state.copy(speed = speed) } }
    @After fun back() { PlaybackModes.watchSpeed = 1f }

    @Test fun theKeptSpeedOutlastsEveryRepeatAndEndsWithTheVideo() {
        val noted = NotedPlayer(); noted.state = PlaybackUiState(mediaId = "yt:aaaaaaaaaaa", watch = true, playing = true, wantsPlayback = true); val player = SpeedPlayer(noted); val hold = FastHold(); PlaybackModes.watchSpeed = 1.25f; player.setPlaybackSpeed(1.25f)
        compose.setContent { FastWhile(hold, player, 2f) }
        fun keep() { compose.runOnIdle { hold.press(); hold.moved(1f); hold.lift() }; compose.waitUntil(WAIT_MS) { compose.waitForIdle(); noted.state.speed == 2f } }
        keep(); assertTrue(hold.locked); assertEquals("What begins anew begins fast", 2f, PlaybackModes.watchSpeed, 0f)
        repeat(3) { compose.runOnIdle { noted.state = noted.state.copy(speed = 1.25f) }; compose.waitUntil(WAIT_MS) { compose.waitForIdle(); noted.state.speed == 2f }; assertTrue(hold.locked) }
        // Between two streams of the same video the player holds nothing.
        compose.runOnIdle { noted.state = noted.state.copy(mediaId = "", speed = 1f) }; compose.waitForIdle(); compose.runOnIdle { noted.state = noted.state.copy(mediaId = "yt:aaaaaaaaaaa") }; compose.waitUntil(WAIT_MS) { compose.waitForIdle(); noted.state.speed == 2f }; assertTrue(hold.locked)
        compose.runOnIdle { hold.end() }; compose.waitUntil(WAIT_MS) { compose.waitForIdle(); noted.state.speed == 1.25f }; assertEquals(1.25f, PlaybackModes.watchSpeed, 0f)
        keep(); compose.runOnIdle { PlaybackModes.watchSpeed = 1f; noted.state = noted.state.copy(mediaId = "yt:bbbbbbbbbbb", speed = 1f) }; compose.waitUntil(WAIT_MS) { compose.waitForIdle(); !hold.on }; compose.waitForIdle(); assertFalse(hold.locked); assertEquals("The next one keeps its own", 1f, noted.state.speed, 0f)
        keep(); compose.runOnIdle { hold.leaves(); player.setPlaybackSpeed(1.5f) }; compose.waitForIdle(); assertEquals("A speed that is picked holds", 1.5f, noted.state.speed, 0f)
    }

    @Test fun aLockedScreenOnlyLetsItselfBeUnlocked() {
        val lock = FullScreenLock().apply { close() }; var closed = 0; val player = RecordingGateway(PlaybackUiState(mediaId = "yt:aaaaaaaaaaa", title = "Boats", playing = true, wantsPlayback = true, durationMs = 3_600_000, positionMs = 300_000))
        compose.setContent { CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context), LocalMotionPolicy provides MotionPolicy(true, 1f)) { RiffTheme {
            FullScreenPlayer("Boats", "Maker", false, player.gateway, null, emptyList(), metered = false, onSoundOnly = {}, onNotice = {}, onClose = { closed++ }, lock = lock, unlock = { UnlockPill(it) }) { Box(Modifier.fillMaxSize()) } } } }
        compose.onNodeWithTag("fs_unlock").assertIsDisplayed(); assertEquals(0, compose.count("fs_play")); assertEquals("No line either", 0, compose.count("fs_locked_line")); compose.waitUntil(WAIT_MS) { compose.count("fs_unlock") == 0 }
        val asked = player.asked.size; compose.onNodeWithTag("fs_gesture_surface").performTouchInput { click(center) }; compose.waitUntil(WAIT_MS) { compose.count("fs_unlock") == 1 }; assertEquals("The tap did nothing else", asked, player.asked.size); assertEquals(0, compose.count("fs_play"))
        compose.runOnIdle { lock.asks = false }; compose.waitForIdle(); compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitUntil(WAIT_MS) { compose.count("fs_unlock") == 1 }; assertEquals(0, closed); assertTrue(lock.on)
        compose.onNodeWithTag("fs_unlock").performClick(); compose.waitUntil(WAIT_MS) { compose.count("fs_play") == 1 }; assertFalse(lock.on); assertFalse(lock.asks)
    }

    @Test fun pickedLanguagesAreKeptForTheLastVideos() {
        val prefs = context.getSharedPreferences("sounds_test", Context.MODE_PRIVATE); prefs.edit().clear().commit(); val kept = KeptSounds(prefs); fun id(at: Int) = "video%06d".format(at)
        repeat(103) { kept.keep(id(it), SoundTracks.Pick("de.10", it == 102)) }; val all = KeptSounds(prefs).all(); assertEquals(100, all.size); assertFalse(id(0) in all); assertEquals(SoundTracks.Pick("de.10", true), all[id(102)])
        kept.drop(id(102)); assertFalse(id(102) in kept.all())
    }
}
