package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File

/** Recovery R4.21: the shared delete dialog, the notice pill and Sing's states. */
internal object PhaseFourDialogsGallery {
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
            RiffTheme(true) {
                RiffShellSurface({ FixtureTracks.all.first() }, GlassQuality.Full) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun SelectionDemo() {
        val songs = FixtureTracks.all.take(5)
        val keys = songs.indices.map { "row:$it" }
        CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(true) {
                RiffTrackSelectionScope(keys, keys.zip(songs).toMap(), dispatch = {}) {
                    val selection = LocalRowSelection.current!!
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        selection.toggle(keys[0]); selection.toggle(keys[2])
                    }
                    RiffShellSurface({ songs.first() }, GlassQuality.Full) {
                        Column(Modifier.fillMaxSize().padding(RiffSpace.screenEdge)) {
                            RiffText("Songs", style = RiffText.sectionHeading)
                            songs.forEachIndexed { index, song ->
                                TrackListRow(song, selectionKey = keys[index]) {}
                            }
                        }
                    }
                }
            }
        }
    }

    fun render(): List<File> = listOf(
        OffscreenGallery.renderScreen("21-dialogs-sheets/Dialog-Delete-Dark", IntSize(900, 700), 1f,
            settled = waitFrames()) {
            Shell {
                RiffGlassDialog("Delete playlist?", "The playlist leaves this PC. The songs stay in your library.",
                    "Delete", style = DialogStyle.Destructive, onConfirm = {}, onDismiss = {})
            }
        },
        OffscreenGallery.renderScreen("21-dialogs-sheets/Notice-Undo", IntSize(900, 500), 1f,
            settled = waitFrames()) {
            Shell {
                RiffNotice("Download removed", undoLabel = "Undo", onUndo = {}, onDismiss = {})
            }
        },
        OffscreenGallery.renderScreen("21-dialogs-sheets/Sing-1", IntSize(760, 560), 1f, settled = waitFrames()) {
            Shell {
                SingPanel(SingView(key = "g", title = "Cinnamon Girl", status = SingSongStatus.CanPrepare), {})
            }
        },
        OffscreenGallery.renderScreen("21-dialogs-sheets/Sing-2", IntSize(760, 560), 1f, settled = waitFrames()) {
            Shell {
                SingPanel(SingView(key = "g", title = "Cinnamon Girl", status = SingSongStatus.CanPrepare,
                    enabled = true, job = SingJob("g", .42f)), {})
            }
        },
        OffscreenGallery.renderScreen("21-dialogs-sheets/Sing-3", IntSize(760, 560), 1f, settled = waitFrames()) {
            Shell {
                SingPanel(SingView(key = "g", title = "Cinnamon Girl", status = SingSongStatus.Ready,
                    enabled = true, bytes = 120_000_000L), {})
            }
        },
        )

    /** The selection bar and ticked rows alone, for a quick re-render. */
    fun renderSelection(): List<File> = listOf(
        OffscreenGallery.renderScreen("21-dialogs-sheets/Selection", IntSize(1440, 900), 1f, settled = waitFrames()) {
            SelectionDemo()
        })
}
