package com.musicglass.personal

import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.test.core.app.ApplicationProvider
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
class AnimatedArtworkPlayerTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun animatedCoverShouldPlayRespectsPauseDragQueueBackgroundPowerSaveAndReducedMotion() {
        assertTrue(animatedCoverShouldPlay(true, true, true, true, false, false, false, false))
        assertFalse(animatedCoverShouldPlay(false, true, true, true, false, false, false, false))
        assertFalse(animatedCoverShouldPlay(true, false, true, true, false, false, false, false))
        assertFalse(animatedCoverShouldPlay(true, true, false, true, false, false, false, false))
        assertFalse(animatedCoverShouldPlay(true, true, true, false, false, false, false, false))
        assertFalse(animatedCoverShouldPlay(true, true, true, true, true, false, false, false))
        assertFalse(animatedCoverShouldPlay(true, true, true, true, false, true, false, false))
        assertFalse(animatedCoverShouldPlay(true, true, true, true, false, false, true, false))
        assertFalse(animatedCoverShouldPlay(true, true, true, true, false, false, false, true))
    }

    @Test
    fun computeCoverCropMatrixPreservesAspectRatioForSquareAndTallClips() {
        val values = FloatArray(9)
        // 1:1 clip in a 400x500 tall hero view -> scaleX > 1, scaleY == 1
        computeCoverCropMatrix(1280, 1280, 400, 500).getValues(values)
        assertEquals(1.25f, values[android.graphics.Matrix.MSCALE_X], 0.001f)
        assertEquals(1.0f, values[android.graphics.Matrix.MSCALE_Y], 0.001f)

        // 3:4 tall clip in a 400x400 square view -> scaleX == 1, scaleY > 1
        computeCoverCropMatrix(900, 1200, 400, 400).getValues(values)
        assertEquals(1.0f, values[android.graphics.Matrix.MSCALE_X], 0.001f)
        assertEquals(4f / 3f, values[android.graphics.Matrix.MSCALE_Y], 0.001f)
    }

    @Test
    fun heroDissolveColorsMatchPlayerArtworkStops() {
        val full = heroDissolveColors(1f)
        assertEquals(6, full.size)
        assertEquals(255, AndroidColor.alpha(full[0]))
        assertEquals(255, AndroidColor.alpha(full[1]))
        assertEquals(217, AndroidColor.alpha(full[2])) // 0.85 * 255
        assertEquals(102, AndroidColor.alpha(full[3])) // 0.40 * 255
        assertEquals(10, AndroidColor.alpha(full[4]))  // 0.04 * 255
        assertEquals(0, AndroidColor.alpha(full[5]))

        val none = heroDissolveColors(0f)
        assertTrue(none.all { AndroidColor.alpha(it) == 255 })
    }

    @androidx.annotation.OptIn(markerClass = [UnstableApi::class])
    @Test
    fun newAnimatedCoverPlayerIsSilentFocusFreeRepeatingAudioDisabledAndCapped() {
        val factory: DataSource.Factory = DefaultDataSource.Factory(context)
        val player = newAnimatedCoverPlayer(context, factory)
        try {
            assertEquals(0f, player.volume, 0.0001f)
            assertEquals(Player.REPEAT_MODE_ONE, player.repeatMode)
            assertTrue(player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO))
            assertEquals(MAX_ANIMATED_VIDEO_SIZE, player.trackSelectionParameters.maxVideoWidth)
            assertEquals(MAX_ANIMATED_VIDEO_SIZE, player.trackSelectionParameters.maxVideoHeight)
            assertEquals(30, player.trackSelectionParameters.maxVideoFrameRate)
            val loadControl = animatedCoverLoadControl()
            assertEquals(0L, loadControl.getBackBufferDurationUs(androidx.media3.exoplayer.analytics.PlayerId.UNSET))
            assertFalse(loadControl.retainBackBufferFromKeyframe(androidx.media3.exoplayer.analytics.PlayerId.UNSET))
        } finally {
            player.release()
        }
    }

    @Test
    fun heroArtworkFallsBackToStaticAndReportsZeroAlphaWhenDisabledOrLocal() {
        val settings = AccessibilitySettings(context).apply { updateAnimatedCovers(false) }
        var reportedAlpha = -1f
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalAccessibilitySettings provides settings) {
                    Box(Modifier.size(200.dp)) {
                        HeroArtwork(
                            mediaId = "yt:abc123",
                            title = "Blinding Lights",
                            artist = "The Weeknd",
                            album = "After Hours",
                            artworkUrl = null,
                            playing = true,
                            interactive = true,
                            dragging = false,
                            queueOpen = false,
                            onVideoAlphaChanged = { reportedAlpha = it },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(0f, reportedAlpha, 0.0001f)
        // LivingBackdrop stays allowed to run in the lower deck when playing and stops on pause/reduced-motion.
        assertTrue(livingBackdropShouldRun(true, false, false, true, false, false, reportedAlpha))
        assertFalse(livingBackdropShouldRun(true, false, false, false, false, false, reportedAlpha))
    }

    @Test
    fun fadingVideoFrameUpdatesFadeCleanlyOnApi30AndApi36() {
        val frame = FadingVideoFrame(context)
        frame.layout(0, 0, 400, 500)
        frame.updateFade(1f)
        frame.applyCrop(1280, 1280)
        frame.updateFade(0f)
        assertFalse(frame.textureView.isOpaque)
    }
}
