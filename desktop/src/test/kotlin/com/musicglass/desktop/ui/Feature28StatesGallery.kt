package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import com.musicglass.data.PageState
import java.io.File

/**
 * Features 28 and 29 (22 November 2026): the loading, empty, offline and failed states inside the real pages that show
 * them (Home, Podcasts, a collection), and the first-run release notes, so each can be checked against Android's.
 */
internal object Feature28StatesGallery {
    var output = File("../artifacts/desktop/gallery/feature28")

    private fun waitFrames(frames: Int = 26): (androidx.compose.ui.ImageComposeScene) -> Boolean {
        var count = 0
        return { _ -> count++ >= frames }
    }

    @Composable
    private fun Shell(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(false) {
                val glow = remember {
                    glowFor(java.time.LocalDateTime.of(2026, 11, 16, 21, 30), null, null, java.time.Duration.ZERO, GlassQuality.Full)
                }
                RiffShellSurface({ FixtureTracks.all.first().copy(deckMesh = IntArray(36) { 0xFF151823.toInt() }) },
                    GlassQuality.Full, remember { mutableStateOf(glow) }) {
                    Box(Modifier.fillMaxSize()) { content() }
                }
            }
        }
    }

    private val offline = PageState.Failed("Home feed unavailable (UnknownHostException)", true, offline = true)
    private val failed = PageState.Failed("Home feed unavailable (IOException)", true)

    private fun home(feed: PageState<ProviderHomeSection>, offlineFlag: Boolean = false) =
        HomeScreenState(feed, emptyList(), null, emptyList(), true, emptyList(), "guest", offline = offlineFlag)

    private fun shot(name: String, content: @Composable () -> Unit) =
        OffscreenGallery.renderScreen("28-states/$name", IntSize(1440, 900), 1f, settled = waitFrames()) { Shell(content) }

    private fun collection(page: PageState<SongItem>) =
        CollectionScreenState("album-1", "album", "Night Drive", "Riff Fixtures", emptyList(), page, 0, 0)

    fun render(): List<File> = listOf(
        shot("Home-Loading") { HomeStage(home(PageState.Loading), {}, null) },
        shot("Home-Empty") { HomeStage(home(PageState.Empty), {}, null) },
        shot("Home-Offline") { HomeStage(home(offline, true), {}, null) },
        shot("Home-Failed") { HomeStage(home(failed), {}, null) },
        shot("Podcasts-Loading") { PublicFeedStage("Podcasts", PageState.Loading, {}, DesktopCommand.LoadHome()) },
        shot("Podcasts-Empty") { PublicFeedStage("Podcasts", PageState.Empty, {}, DesktopCommand.LoadHome()) },
        shot("Podcasts-Offline") { PublicFeedStage("Podcasts", offline, {}, DesktopCommand.LoadHome()) },
        shot("Podcasts-Failed") { PublicFeedStage("Podcasts", failed, {}, DesktopCommand.LoadHome()) },
        shot("Collection-Loading") { Column(Modifier.padding(RiffSpace.screenEdge)) { CollectionStatus(collection(PageState.Loading)) {} } },
        shot("Collection-Empty") { Column(Modifier.padding(RiffSpace.screenEdge)) { CollectionStatus(collection(PageState.Empty)) {} } },
        shot("Collection-Offline") { Column(Modifier.padding(RiffSpace.screenEdge)) { CollectionStatus(collection(offline)) {} } },
        shot("FirstRun-LinksTip") {
            Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                LaunchPromptPanel(emptyList()) {}
            }
        },
        shot("Upgrade-WhatsNew") {
            Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                LaunchPromptPanel(desktopReleaseNotes()) {}
            }
        })
}
