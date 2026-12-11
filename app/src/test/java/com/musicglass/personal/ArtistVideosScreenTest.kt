package com.musicglass.personal

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Verifies Artist → On Screen → Videos → See all: Library field/list toggle and dedicated video player launch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp-xxhdpi")
class ArtistVideosScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setUp() {
        context.getSharedPreferences("music_collections", Context.MODE_PRIVATE).edit().clear().commit()
        PlaybackModes.watch = false
    }

    @After fun tearDown() {
        PlaybackModes.watch = false
        context.getSharedPreferences("music_collections", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun videosCollectionRouteEncodesAndDecodes() {
        val model = ShellModel()
        assertTrue(model.openArtistShelf(ProviderMoreEndpoint("VLOLAK5uy_videos"), "Videos · Daft Punk", videos = true))
        val route = model.current as Route.Collection
        assertTrue(route.videos)
        val decoded = Route.decode(Route.encode(route)) as Route.Collection
        assertEquals(route, decoded)
        assertTrue(decoded.videos)
    }

    @Test fun togglesBetweenLibraryFieldAndListAndLaunchesDedicatedVideoPlayer() {
        val model = ShellModel()
        val player = RecordingGateway(PlaybackUiState())
        val provider = YouTubeMusicProvider(context).also { it.close() }
        val page = CatalogPage(
            title = "Videos",
            cards = emptyList(),
            artistName = "Daft Punk",
            albumTracks = listOf(
                ProviderHomeCard("Around the World", "Daft Punk · 120M views", null, videoId = "vid12345678", kind = CatalogKind.Song, musicVideo = true, durationMs = 240_000L),
                ProviderHomeCard("Harder Better Faster Stronger", "Daft Punk · 98M views", null, videoId = "vid87654321", kind = CatalogKind.Song, musicVideo = true, durationMs = 225_000L),
            ),
        )
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context), LocalMotionPolicy provides MotionPolicy(true, 1f)) {
                RiffTheme {
                    ArtistVideosScreen(model, 0.dp, "VLOLAK5uy_videos", "Videos · Daft Punk", page, provider, player.gateway, onNotice = {})
                }
            }
        }
        compose.waitForIdle()

        // Default view matches Library's interactive cover field (grid).
        compose.onNodeWithTag("drift_field").assertIsDisplayed()
        compose.onNodeWithTag("artist_videos_list").assertDoesNotExist()

        // Toggle to list view.
        compose.onNodeWithTag("artist_videos_view").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("artist_videos_list").assertIsDisplayed()
        compose.onNodeWithTag("artist_video_row_0").assertIsDisplayed()

        // Clicking a video launches dedicated Watch video player mode and opens the sheet.
        compose.onNodeWithTag("artist_video_row_0").performClick()
        compose.waitForIdle()
        assertTrue("Expected dedicated Watch video mode", PlaybackModes.watch)
        assertEquals("mini", model.sheet)

        // Toggle back to Library field view.
        compose.onNodeWithTag("artist_videos_view").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("drift_field").assertIsDisplayed()
    }
}
