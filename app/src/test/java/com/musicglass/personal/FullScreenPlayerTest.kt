package com.musicglass.personal

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Phase C (3.1, 4.2, 3.4, 4.1, 4.3): full-screen landscape player, gestures, lock, quality cap, and Radio Go live. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w873dp-h393dp-land")
class FullScreenPlayerTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @After fun reset() {
        PlaybackModes.watch = false
        PlaybackModes.quality = DEFAULT_VIDEO_QUALITY
        PlaybackModes.captions = false
    }

    @Test fun allVideoQualitiesAvailableOnMobileDataWithNo480pCap() {
        assertEquals(VideoQuality.entries, allowedQualities(metered = true, sharper = true))
        assertEquals(VideoQuality.entries - setOf(VideoQuality.P2160, VideoQuality.P1440), allowedQualities(metered = false))
        assertEquals(1920 to 1080, effectiveVideoSize(VideoQuality.P1080, metered = true))
        assertEquals(1280 to 720, effectiveVideoSize(VideoQuality.P720, metered = true))
        assertEquals(640 to 360, effectiveVideoSize(VideoQuality.P360, metered = true))
        assertEquals(1920 to 1080, effectiveVideoSize(VideoQuality.P1080, metered = false))
    }

    @Test fun radioGoLiveAppearsOnlyBeyond30SecondsPastNormalOffset() {
        // Normal station offset is 30 s (decision 53). 20 s extra behind => 50 s total liveOffset: no Go live button.
        assertFalse(shouldShowGoLive(LIVE_TARGET_OFFSET_MS + 20_000L))
        // 30 s extra behind => still not > 30 s.
        assertFalse(shouldShowGoLive(LIVE_TARGET_OFFSET_MS + 30_000L))
        // 45 s extra behind => 75 s total liveOffset: Go live button shown.
        assertTrue(shouldShowGoLive(LIVE_TARGET_OFFSET_MS + 45_000L))
        assertEquals("\u22120:45 behind live", formatBehindLive(LIVE_TARGET_OFFSET_MS + 45_000L))
        assertEquals(120_000L, clampLiveSeekMs(180_000L, 120_000L))
        assertEquals(0L, clampLiveSeekMs(-5_000L, 120_000L))
    }

    @Test fun doubleTapTotalsAccumulateLeftAndRight() {
        val tens = DoubleTapAccumulator(10, 10); assertEquals(10, tens.tap(forward = true, nowMs = 0)); assertEquals(20, tens.tap(forward = true, nowMs = 100)); assertEquals(-10, tens.tap(forward = false, nowMs = 200))
        val acc = DoubleTapAccumulator()
        assertEquals(-15, acc.tap(forward = false, nowMs = 1_000L))
        assertEquals(-30, acc.tap(forward = false, nowMs = 1_250L))
        assertEquals(-45, acc.tap(forward = false, nowMs = 1_500L))
        // Switching side resets total
        assertEquals(30, acc.tap(forward = true, nowMs = 1_650L))
        assertEquals(60, acc.tap(forward = true, nowMs = 1_850L))
        // After combo window expires, resets
        assertEquals(30, acc.tap(forward = true, nowMs = 5_000L))
    }

    @Test fun controlsAutoHideAfterThreeSecondsOfPlayingAndReappearOnTap() {
        val player = RecordingGateway(PlaybackUiState(mediaId = "yt:ep1", title = "Deep Dive", artist = "The Show", playing = true, wantsPlayback = true, durationMs = 3_600_000L, positionMs = 300_000L))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context), LocalMotionPolicy provides MotionPolicy(true, 1f)) {
                RiffTheme {
                    FullScreenPlayer(
                        title = "Deep Dive", subtitle = "The Show", isLive = false,
                        playback = player.gateway, film = null, chapters = listOf(Chapter(0L, "Intro"), Chapter(600_000L, "Main")),
                        metered = false, onSoundOnly = {}, onNotice = {}, onClose = {},
                    ) { Box(Modifier.fillMaxSize()) }
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.onNodeWithTag("fs_play").assertIsDisplayed()

        // Advance past 3 s auto-hide
        compose.mainClock.advanceTimeBy(3_500L)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeByFrame()
        assertEquals(0, compose.count("fs_play"))

        // Single tap in middle third brings controls back
        compose.onNodeWithTag("fs_gesture_surface").performTouchInput { click(center) }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(350L)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeByFrame()
        assertEquals(1, compose.count("fs_play"))
        compose.onNodeWithTag("fs_play").assertIsDisplayed()
    }

    /** Owner, 12 December 2026: pinch zooms from fit, the pill shows the level, and tapping it fits the picture again. */
    @Test fun pinchZoomsFromFitShowsThePillAndItsTapFitsAgain() {
        val player = RecordingGateway(PlaybackUiState(mediaId = "yt:ep1", title = "Deep Dive", artist = "The Show", playing = true, wantsPlayback = true, durationMs = 3_600_000L, positionMs = 300_000L))
        var shown: VideoZoom? = null
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context), LocalMotionPolicy provides MotionPolicy(true, 1f)) {
                RiffTheme {
                    FullScreenPlayer(
                        title = "Deep Dive", subtitle = "The Show", isLive = false,
                        playback = player.gateway, film = null, chapters = emptyList(),
                        metered = false, onSoundOnly = {}, onNotice = {}, onClose = {},
                    ) { zoom -> shown = zoom; androidx.compose.runtime.SideEffect { zoom.picture = androidx.compose.ui.geometry.Size(1000f, 562.5f) }; Box(Modifier.fillMaxSize()) }
                }
            }
        }
        fun settle() { compose.mainClock.advanceTimeByFrame(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.mainClock.advanceTimeByFrame() }
        settle()
        // The controls hide after 3 s of playing, so the pinch lands on the picture, not the play button.
        compose.mainClock.advanceTimeBy(3_500L); settle()
        assertEquals(0, compose.count("fs_play"))
        val zoom = checkNotNull(shown)
        assertEquals(1f, zoom.scale, 0f)
        // Pinching in at fit does nothing: fit is the smallest.
        compose.onNodeWithTag("fs_gesture_surface").performTouchInput {
            pinch(center - Offset(300f, 0f), center - Offset(50f, 0f), center + Offset(300f, 0f), center + Offset(50f, 0f), 400L)
        }
        settle()
        assertEquals(1f, zoom.scale, 0f)
        // Spreading the fingers zooms in, and the pill shows it.
        compose.onNodeWithTag("fs_gesture_surface").performTouchInput {
            pinch(center - Offset(80f, 0f), center - Offset(200f, 0f), center + Offset(80f, 0f), center + Offset(200f, 0f), 400L)
        }
        settle()
        assertTrue("zoomed in: ${zoom.scale}", zoom.zoomed)
        compose.onNodeWithTag("fs_zoom_pill").assertIsDisplayed()
        compose.onNodeWithTag("fs_zoom_pill").performClick()
        settle()
        assertEquals(1f, zoom.scale, 0f)
        assertEquals(Offset.Zero, zoom.offset)
    }

    @Test fun lockHidesControlsAndRequiresHoldToUnlock() {
        val player = RecordingGateway(PlaybackUiState(mediaId = "yt:ep1", title = "Deep Dive", artist = "The Show", playing = true, wantsPlayback = true, durationMs = 3_600_000L, positionMs = 600_000L))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context), LocalMotionPolicy provides MotionPolicy(true, 1f)) {
                RiffTheme {
                    FullScreenPlayer(
                        title = "Deep Dive", subtitle = "The Show", isLive = false,
                        playback = player.gateway, film = null, chapters = emptyList(),
                        metered = false, onSoundOnly = {}, onNotice = {}, onClose = {},
                    ) { Box(Modifier.fillMaxSize()) }
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.onNodeWithTag("fs_lock").performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(50L)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeByFrame()

        assertEquals(0, compose.count("fs_play"))
        compose.onNodeWithTag("fs_locked_line").assertExists()

        // Tapping locked surface shows unlock button; quick tap on unlock button does NOT unlock
        compose.onNodeWithTag("fs_gesture_surface").performTouchInput { click(center) }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(50L)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("fs_unlock").assertIsDisplayed()
        compose.onNodeWithTag("fs_unlock").performTouchInput { down(center) }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(100L)
        compose.onNodeWithTag("fs_unlock").performTouchInput { up() }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeByFrame()
        assertEquals("Quick tap must not unlock", 0, compose.count("fs_play"))

        // Holding unlock button >= 600 ms unlocks and restores controls
        compose.onNodeWithTag("fs_unlock").performTouchInput { down(center) }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(700L)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("fs_play").assertIsDisplayed()
    }

    @Test fun settingsPanelAllows1080pOnMobileDataAndSwitchesToSoundOnly() {
        val player = RecordingGateway(PlaybackUiState(mediaId = "yt:ep1", title = "Deep Dive", artist = "The Show", playing = true, wantsPlayback = true, durationMs = 3_600_000L, positionMs = 300_000L))
        var soundOnlyCalled = false
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context), LocalMotionPolicy provides MotionPolicy(true, 1f)) {
                RiffTheme {
                    FullScreenPlayer(
                        title = "Deep Dive", subtitle = "The Show", isLive = false,
                        playback = player.gateway, film = null, chapters = emptyList(),
                        metered = true, onSoundOnly = { soundOnlyCalled = true }, onNotice = {}, onClose = {},
                    ) { Box(Modifier.fillMaxSize()) }
                }
            }
        }
        compose.onNodeWithTag("fs_settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("fs_settings_panel").assertIsDisplayed()
        assertEquals("no mobile cap banner", 0, compose.count("fs_mobile_cap"))
        compose.onNodeWithTag("fs_quality_1080").assertIsDisplayed()
        compose.onNodeWithTag("fs_quality_720").assertIsDisplayed().performClick()
        assertEquals(VideoQuality.P720, PlaybackModes.quality)

        compose.onNodeWithTag("fs_sound_only").performScrollTo().performClick()
        assertTrue(soundOnlyCalled)
    }

    @Test fun radioFullScreenShowsGoLiveOnlyWhenMoreThan30sBehindNormalOffset() {
        val player = RecordingGateway(PlaybackUiState(mediaId = "yt:st1", title = "Lofi Radio", artist = "LofiGirl", playing = true, wantsPlayback = true, live = true, durationMs = 7_200_000L, positionMs = 7_100_000L))
        player.liveOffsetMs = LIVE_TARGET_OFFSET_MS + 20_000L
        player.seekableWindowMs = 7_200_000L
        var offsetState by mutableStateOf(LIVE_TARGET_OFFSET_MS + 20_000L)
        compose.setContent {
            player.liveOffsetMs = offsetState
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context), LocalMotionPolicy provides MotionPolicy(true, 1f)) {
                RiffTheme {
                    FullScreenPlayer(
                        title = "Lofi Radio", subtitle = "LofiGirl", isLive = true,
                        playback = player.gateway, film = null, chapters = emptyList(),
                        metered = false, onSoundOnly = {}, onNotice = {}, onClose = {},
                    ) { Box(Modifier.fillMaxSize()) }
                }
            }
        }
        compose.onNodeWithTag("fs_live_badge").assertIsDisplayed()
        assertEquals("20 s behind normal offset gives no Go live button", 0, compose.count("fs_go_live"))

        compose.runOnIdle { offsetState = LIVE_TARGET_OFFSET_MS + 45_000L }
        compose.waitForIdle()
        compose.onNodeWithTag("fs_go_live").assertIsDisplayed().performClick()
        assertTrue("Tapping Go live jumps to normal live offset", "seekToLive()" in player.asked)
    }

    @Test fun bottomUtilityControlsStayRightAlignedWithShortChapter() {
        val player = RecordingGateway(PlaybackUiState(mediaId = "yt:ep1", title = "Deep Dive", artist = "The Show", playing = true, wantsPlayback = true, durationMs = 3_600_000L, positionMs = 300_000L))
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context), LocalMotionPolicy provides MotionPolicy(true, 1f)) {
                RiffTheme {
                    FullScreenPlayer(
                        title = "Deep Dive", subtitle = "The Show", isLive = false,
                        playback = player.gateway, film = null, chapters = listOf(Chapter(0L, "Intro"), Chapter(600_000L, "Main")),
                        metered = false, onSoundOnly = {}, onNotice = {}, onClose = {},
                    ) { Box(Modifier.fillMaxSize()) }
                }
            }
        }
        compose.waitForIdle()
        val timelineRight = compose.onNodeWithTag("fs_timeline").fetchSemanticsNode().boundsInRoot.right
        val speedBounds = compose.onNodeWithTag("fs_speed").fetchSemanticsNode().boundsInRoot
        val chaptersBounds = compose.onNodeWithTag("fs_chapters").fetchSemanticsNode().boundsInRoot
        val lockBounds = compose.onNodeWithTag("fs_lock").fetchSemanticsNode().boundsInRoot
        val minimizeBounds = compose.onNodeWithTag("room_full_close").fetchSemanticsNode().boundsInRoot
        assertTrue("Speed < Chapters < Lock < Minimize left-to-right", speedBounds.left < chaptersBounds.left && chaptersBounds.left < lockBounds.left && lockBounds.left < minimizeBounds.left)
        assertEquals("Minimize button must be flush with the rightmost timeline edge", timelineRight, minimizeBounds.right, 2f)
    }
}
