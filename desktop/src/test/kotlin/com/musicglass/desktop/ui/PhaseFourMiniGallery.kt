package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import java.io.File

/**
 * Recovery R4.10: the mini player's images. The compact window over three cover colours, the expanded lyrics layout, and
 * the compact-to-expanded cross-fade (M29). Offscreen at 2x so the small window is readable; no OS window.
 */
internal object PhaseFourMiniGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private fun waitFrames(frames: Int = 20): (ImageComposeScene) -> Boolean {
        var count = 0
        return { _ -> (count++ >= frames) }
    }

    fun render(host: DesktopHost): List<File> {
        val files = mutableListOf<File>()
        val tracks = FixtureTracks.all
        val compact = IntSize(360, 132)
        for ((name, index) in listOf("Bright" to 0, "Dark" to 1, "White" to 2)) {
            files += OffscreenGallery.renderScreen("10-mini-tray/Mini-Compact-$name", compact, 2f, settled = waitFrames()) {
                MiniDemo(host, tracks[index % tracks.size], expanded = false)
            }
        }
        files += OffscreenGallery.renderScreen("10-mini-tray/Mini-Expanded", IntSize(360, 460), 2f, settled = waitFrames()) {
            MiniDemo(host, host.state.value.currentTrack, expanded = true)
        }
        files += PhaseFourGallery.renderMotionStrip("M29-mini", IntSize(360, 200), durationMs = 420,
            folder = "10-mini-tray") { trigger -> MiniExpandDemo(trigger) }
        return files
    }

    @androidx.compose.runtime.Composable
    private fun MiniDemo(host: DesktopHost, track: SongItem, expanded: Boolean) {
        RiffTheme(false) {
            CompositionLocalProvider(LocalDesktopHost provides host,
                LocalArtworkRepository provides host.artworkRepository,
                LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                Box(Modifier.fillMaxSize()) {
                    MiniPlayerContent(track, true, false, remember { mutableStateOf(42_000L) }, .5f, expanded,
                        isAlwaysOnTop = true,
                        onTogglePlay = {}, onNext = {}, onPrevious = {}, onToggleExpand = {}, onRestoreMain = {})
                }
            }
        }
    }

    /** M29: the compact contents cross-fading into the expanded ones; the window's size is not animated. */
    @androidx.compose.runtime.Composable
    private fun MiniExpandDemo(trigger: Boolean) {
        androidx.compose.runtime.LaunchedEffect(trigger) { }
        RiffTheme(false) {
            Box(Modifier.fillMaxSize()) {
                MiniPlayerContent(FixtureTracks.all.first(), true, false,
                    remember { mutableStateOf(42_000L) }, .5f, isExpanded = trigger,
                    onTogglePlay = {}, onNext = {}, onPrevious = {}, onToggleExpand = {}, onRestoreMain = {})
            }
        }
    }
}
