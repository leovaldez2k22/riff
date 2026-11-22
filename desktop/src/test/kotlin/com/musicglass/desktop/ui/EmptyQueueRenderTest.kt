package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import org.junit.Test
import java.io.File
import kotlin.test.assertTrue

/**
 * Night plan 5B (23 November 2026): pictures of the empty queue's shared card for the owner's screen review, at the
 * queue pane's narrow and wide widths and at 150 %. Offscreen; no window opens.
 */
class EmptyQueueRenderTest {
    @Test fun theEmptyQueueCardRendersForReview() {
        val previous = OffscreenGallery.output
        OffscreenGallery.output = File("../artifacts/desktop/gallery/night-2026-11-23")
        try {
            for ((name, size, scale) in listOf(Triple("narrow", IntSize(360, 640), 1f), Triple("wide", IntSize(520, 760), 1f),
                Triple("narrow-150", IntSize(360, 640), 1.5f))) {
                val file = OffscreenGallery.renderScreen("Queue-Empty-$name", size, scale) {
                    RiffTheme(false) {
                        CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                            val only = remember { QueueEntry(song = FixtureTracks.all.first()) }
                            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).padding(RiffSpace.screenEdge)) {
                                QueueView(currentTrack = only.song, queueEntries = listOf(only), queueRevision = 1,
                                    currentEntryId = only.queueId, lastRemovedItem = null, position = remember { mutableStateOf(0L) },
                                    onPlayQueueEntry = { _, _ -> }, onReorder = { _, _ -> }, onReorderEntry = { _, _, _ -> },
                                    onMoveEntryToPosition = { _, _, _ -> }, onRemoveEntry = {}, onUndoRemove = {},
                                    onOpenAlbum = {}, onOpenArtist = {}, onShowHistory = {})
                            }
                        }
                    }
                }
                assertTrue(file.isFile && file.length() > 0, "rendered $file")
            }
        } finally { OffscreenGallery.output = previous }
    }
}
