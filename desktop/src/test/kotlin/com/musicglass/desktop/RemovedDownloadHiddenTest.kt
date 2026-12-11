package com.musicglass.desktop

import com.musicglass.data.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals

/** Owner, 11 December 2026: a removed download leaves the lists at once, even while its file is still in use. */
class RemovedDownloadHiddenTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun aDownloadWaitingForItsFileToBeFreedIsNotListed() {
        val bridge = DesktopAudioBridge(runtimeFactory = { DesktopAudioRuntime(emit = it, outputFactory = { TestPcmOutput() }) })
        bridge.use {
            var shown: List<DesktopDownloadItem>? = null
            DesktopLibraryController(folder.newFolder("removed"), bridge, publish = { shown = it.downloads }, progress = {}).use { controller ->
                val store = controller.store
                val kept = TrackRecord(Scopes.GUEST, "youtube:dQw4w9WgXcQ", "Kept", artist = "Artist", sourceKind = "youtube")
                val gone = TrackRecord(Scopes.GUEST, "youtube:aaaaaaaaaaa", "Gone", artist = "Artist", sourceKind = "youtube")
                val downloads = DownloadRepository(store)
                downloads.request(kept); downloads.request(gone)
                val job = checkNotNull(downloads.get(Scopes.GUEST, gone.id))
                downloads.change(job.copy(state = DownloadState.Removing), setOf(DownloadState.Queued))
                controller.refresh()
                assertEquals(listOf(kept.id), shown!!.map { it.job.trackId })
            }
        }
    }
}
