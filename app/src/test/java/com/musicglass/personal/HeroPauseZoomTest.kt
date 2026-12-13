package com.musicglass.personal

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HeroPauseZoomTest {
    @get:Rule val compose = createComposeRule()

    @Test fun pauseRuleOnlyZoomsOutWhenLoadedSettledAndPaused() {
        assertTrue(heroArtworkPaused(loaded = true, interactive = true, playing = false, wantsPlayback = false, queueOpen = false))
        assertFalse(heroArtworkPaused(loaded = true, interactive = true, playing = true, wantsPlayback = true, queueOpen = false))
        assertFalse("buffering while play was requested stays full size",
            heroArtworkPaused(loaded = true, interactive = true, playing = false, wantsPlayback = true, queueOpen = false))
        assertFalse("playing flag alone stays full size",
            heroArtworkPaused(loaded = true, interactive = true, playing = true, wantsPlayback = false, queueOpen = false))
        assertFalse("morphing player stays full size",
            heroArtworkPaused(loaded = true, interactive = false, playing = false, wantsPlayback = false, queueOpen = false))
        assertFalse("open queue stays full size",
            heroArtworkPaused(loaded = true, interactive = true, playing = false, wantsPlayback = false, queueOpen = true))
        assertFalse("unloaded player stays full size",
            heroArtworkPaused(loaded = false, interactive = true, playing = false, wantsPlayback = false, queueOpen = false))
    }

    @Test fun scaleAndCornerFractionTrackPauseAndRestore() {
        assertEquals(1f, heroArtworkScale(paused = false), 0f)
        assertEquals(PAUSED_HERO_SCALE, heroArtworkScale(paused = true), 0f)
        assertEquals(0f, heroArtworkCornerFraction(1f), .001f)
        assertEquals(1f, heroArtworkCornerFraction(PAUSED_HERO_SCALE), .001f)
        assertEquals(.5f, heroArtworkCornerFraction((1f + PAUSED_HERO_SCALE) / 2f), .001f)
        assertEquals(0f, heroArtworkCornerFraction(1.05f), .001f)
        assertEquals(1f, heroArtworkCornerFraction(.8f), .001f)
    }

    @Test fun motionSpecRespectsReducedMotion() {
        assertTrue(GlassMotion.artworkPause(MotionPolicy(reduced = false, scale = 1f)) is SpringSpec)
        assertTrue(GlassMotion.artworkPause(MotionPolicy(reduced = true, scale = 1f)) is SnapSpec)
    }

    @Test fun heroPauseZoomShrinksOnPauseAndRestoresOnPlayForVideoAndArtwork() {
        val gateway = FakePausePlayback(PlaybackUiState(mediaId = "yt:abc123", playing = true, wantsPlayback = true))
        var latestScale = -1f
        var latestCorner = -1f
        compose.setContent {
            CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(reduced = true, scale = 1f)) {
                HeroPauseZoom(
                    playback = gateway,
                    loaded = true,
                    interactive = true,
                    queueOpen = false,
                    nativeSurface = true,
                    modifier = Modifier.size(200.dp),
                ) { scale, cornerPx ->
                    latestScale = scale
                    latestCorner = cornerPx
                    Box(Modifier.size(200.dp))
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("player_hero_media").assertExists()
        assertEquals(1f, latestScale, .001f)
        assertEquals(0f, latestCorner, .001f)

        gateway.state = gateway.state.copy(playing = false, wantsPlayback = false)
        compose.waitForIdle()
        assertEquals(PAUSED_HERO_SCALE, latestScale, .001f)
        assertTrue("paused video receives soft corner radius", latestCorner > 1f)

        gateway.state = gateway.state.copy(playing = true, wantsPlayback = true)
        compose.waitForIdle()
        assertEquals(1f, latestScale, .001f)
        assertEquals(0f, latestCorner, .001f)
    }

    private class FakePausePlayback(initial: PlaybackUiState) : PlaybackGateway {
        override var state by mutableStateOf(initial)
        override val positionMs: Long = 0L
        override fun toggle() {}
        override fun setSleepTimer(minutes: Int) {}
        override fun pause() {}
        override fun resume() {}
        override fun next() {}
        override fun previous() {}
        override fun previousSong() {}
        override fun seekTo(positionMs: Long) {}
        override fun toggleShuffle() {}
        override fun cycleRepeat() {}
        override fun moveQueueItem(from: Int, to: Int) {}
        override fun seekQueueItem(index: Int) {}
        override fun enqueueProvider(track: ProviderTrack, stream: ProviderStream) {}
        override fun playSong(track: ProviderTrack) {}
        override fun restoreAudio(track: ProviderTrack, position: Long) {}
        override fun playAlbum(tracks: List<ProviderTrack>, index: Int) {}
        override fun playCollection(tracks: List<ProviderTrack>, index: Int, title: String, shuffle: Boolean) {}
        override fun stageLive(track: ProviderTrack) {}
        override fun replaceProvider(track: ProviderTrack, stream: ProviderStream, position: Long) {}
        override fun attachVideo(surface: android.view.SurfaceView?) {}
        override fun detachVideo(surface: android.view.SurfaceView) {}
        override fun removeQueueItem(index: Int) {}
        override fun dropTrack(videoId: String) {}
        override fun playProvider(track: ProviderTrack, stream: ProviderStream, startPositionMs: Long) {}
        override fun playLocal(track: LocalAudioTrack) {}
        override fun clearProviderPlayback() {}
        override fun close() {}
    }
}
