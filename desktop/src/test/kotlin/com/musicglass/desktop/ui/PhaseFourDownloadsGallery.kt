package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import com.musicglass.data.DownloadJob
import com.musicglass.data.DownloadState
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

/** Recovery R4.17 (vision 2.8): Downloads' header, chips, search and all four statuses. */
internal object PhaseFourDownloadsGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private val tracks = FixtureTracks.all
    private fun item(index: Int, state: DownloadState, bytes: Long, total: Long = -1L) =
        DesktopDownloadItem(DownloadJob("local", tracks[index].id, state, bytes, total),
            tracks[index].copy(id = "gal-${state.name}-$index"))
    private val rows = listOf(
        item(0, DownloadState.Complete, 4_200_000L),
        item(1, DownloadState.Transferring, 600_000L, 1_200_000L),
        item(2, DownloadState.Paused, 900_000L),
        item(3, DownloadState.Failed, 0L))

    private fun waitFrames(frames: Int = 24): (androidx.compose.ui.ImageComposeScene) -> Boolean {
        var count = 0
        return { _ -> count++ >= frames }
    }

    @androidx.compose.runtime.Composable
    private fun DownloadsDemo(cover: Int) {
        CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(true) {
                val glow = remember {
                    glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, null, Duration.ZERO, GlassQuality.Full)
                }
                RiffShellSurface({ tracks.first().copy(deckMesh = IntArray(36) { cover }) },
                    GlassQuality.Full, remember { mutableStateOf(glow) }) {
                    Box(Modifier.fillMaxSize()) {
                        DownloadsStage(rows, null, "C:/Users/Owner/Music/Riff", {}, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
    }

    fun render(): List<File> = listOf(
        OffscreenGallery.renderScreen("17-downloads/Downloads-Dark", IntSize(1440, 900), 1f, settled = waitFrames()) {
            DownloadsDemo(0xFF151823.toInt())
        },
        OffscreenGallery.renderScreen("17-downloads/Downloads-White", IntSize(1440, 900), 1f, settled = waitFrames()) {
            DownloadsDemo(0xFFFFFFFF.toInt())
        })
}
