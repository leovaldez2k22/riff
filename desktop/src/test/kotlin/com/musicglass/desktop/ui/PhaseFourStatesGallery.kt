package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import java.io.File

/** Recovery R4.22: the skeletons, empty, offline and failed states in the real page frames. */
internal object PhaseFourStatesGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private fun waitFrames(frames: Int = 26): (androidx.compose.ui.ImageComposeScene) -> Boolean {
        var count = 0
        return { _ -> count++ >= frames }
    }

    @androidx.compose.runtime.Composable
    private fun Shell(content: @androidx.compose.runtime.Composable () -> Unit) {
        CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(false) {
                val glow = androidx.compose.runtime.remember {
                    glowFor(java.time.LocalDateTime.of(2026, 11, 16, 21, 30), null, null,
                        java.time.Duration.ZERO, GlassQuality.Full)
                }
                RiffShellSurface({ FixtureTracks.all.first().copy(deckMesh = IntArray(36) { 0xFF151823.toInt() }) },
                    GlassQuality.Full, androidx.compose.runtime.remember { mutableStateOf(glow) }) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.fillMaxSize().padding(RiffSpace.screenEdge)) { content() }
                    }
                }
            }
        }
    }

    fun render(): List<File> = listOf(
        OffscreenGallery.renderScreen("22-states/Loading-Home", IntSize(1440, 900), 1f, settled = waitFrames()) {
            Shell { HomeSkeleton() }
        },
        OffscreenGallery.renderScreen("22-states/Loading-Library", IntSize(1440, 900), 1f, settled = waitFrames()) {
            Shell { LibrarySkeleton() }
        },
        OffscreenGallery.renderScreen("22-states/Loading-Collection", IntSize(1440, 900), 1f, settled = waitFrames()) {
            Shell { CollectionSkeleton() }
        },
        OffscreenGallery.renderScreen("22-states/Empty-Library-Songs", IntSize(1440, 900), 1f, settled = waitFrames()) {
            Shell {
                RiffEmptyState(RiffIcons.Library, "No songs yet", "Import a folder or save a song offline.",
                    "Import music", {})
            }
        },
        OffscreenGallery.renderScreen("22-states/Empty-Search", IntSize(1440, 900), 1f, settled = waitFrames()) {
            Shell {
                RiffEmptyState(RiffIcons.Search, "No results", "Try a different search or another filter.",
                    "Open Library", {})
            }
        },
        OffscreenGallery.renderScreen("22-states/Empty-Encore", IntSize(1440, 900), 1f, settled = waitFrames()) {
            Shell {
                RiffEmptyState(RiffIcons.Encore, "Your Encore is quiet",
                    "Play music to build your Encore. Episodes are not included.", "Open Home", {})
            }
        },
        OffscreenGallery.renderScreen("22-states/Offline", IntSize(1440, 900), 1f, settled = waitFrames()) {
            Shell { RiffOfflineState(onDownloads = {}) }
        },
        OffscreenGallery.renderScreen("22-states/Failed-Retry", IntSize(1440, 900), 1f, settled = waitFrames()) {
            Shell { RiffFailedState("Home", false, {}, {}) }
        },
        OffscreenGallery.renderScreen("22-states/Failed-SignIn", IntSize(1440, 900), 1f, settled = waitFrames()) {
            Shell { RiffFailedState("your account library", true, {}, {}) }
        })
}
