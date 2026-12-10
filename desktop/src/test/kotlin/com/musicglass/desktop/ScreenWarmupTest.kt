package com.musicglass.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Owner, 10 December 2026: first visits froze the window; the main screens are drawn once off-screen after start. */
class ScreenWarmupTest {
    @Test fun aWarmedSectionIsDrawnFromTheLiveStateWithOnlyItsRouteChanged() {
        val live = HostSnapshot(currentRoute = WorkspaceRoute.Home, playerOpen = true, radioCategory = "Lofi & chill")
        val shown = warmSnapshot(live, WorkspaceRoute.Radio)
        assertEquals(WorkspaceRoute.Radio, shown.currentRoute)
        assertEquals(WorkspaceRoute.Radio, shown.navigationEntry.route)
        assertFalse(shown.playerOpen, "a warmed section is drawn without the player over it")
        assertEquals("Lofi & chill", shown.radioCategory)
    }

    @Test fun aFeedIsAwaitedUntilItHasContentOrFailed() {
        val empty = HostSnapshot()
        assertFalse(warmFeedSettled(empty, WorkspaceRoute.Podcasts))
        assertFalse(warmFeedSettled(empty.copy(radioFeed = PageState.Loading), WorkspaceRoute.Radio))
        assertTrue(warmFeedSettled(empty.copy(radioFeed = PageState.Ready(emptyList())), WorkspaceRoute.Radio))
        assertTrue(warmFeedSettled(empty.copy(podcastFeed = PageState.Failed("offline", true)), WorkspaceRoute.Podcasts))
        assertTrue(warmFeedSettled(empty, WorkspaceRoute.Library), "Library has no feed to wait for")
    }

    @Test fun theWarmedPlayerIsAPausedPlainSongWithoutAnAnimatedCover() {
        val live = HostSnapshot(isPlaying = true, playWhenReady = true,
            currentTrack = EmptyDesktopTrack.copy(id = "youtube:abc", isVideo = true, isEpisode = true, isLive = true))
        val shown = warmPlayerSnapshot(live)
        assertTrue(shown.playerOpen)
        assertFalse(shown.animatedCovers, "the animated cover would fetch and decode a video")
        assertFalse(shown.isPlaying || shown.playWhenReady)
        assertFalse(shown.currentTrack.isVideo || shown.currentTrack.isEpisode || shown.currentTrack.isLive)
        assertEquals("youtube:abc", shown.currentTrack.id)
    }

    @Test fun theWarmAlbumPageDrawsOffScreenWithoutDispatching() {
        val sent = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1280, 800, Density(1f)) {
            RiffTheme(false) { CatalogBrowserStage(warmAlbumState(), { sent += it }) }
        }
        try { repeat(WARM_PLAYER_FRAMES) { scene.render(it * 16_666_667L).close() } } finally { scene.close() }
        assertEquals(emptyList(), sent)
    }
}
