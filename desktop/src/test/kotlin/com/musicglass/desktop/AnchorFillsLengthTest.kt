package com.musicglass.desktop

import org.junit.Test
import kotlin.test.assertEquals

/** Owner, 22 November 2026: a playing song with no stated length showed a seek bar of 0:00 / -0:00. */
class AnchorFillsLengthTest {
    @Test fun theEngineLengthFillsAMissingOneAndLeavesAStatedOneAlone() {
        val base = FixtureTracks.all.first()
        val unknown = base.copy(id = "youtube:unknown", durationMs = 0)
        val stated = base.copy(id = "youtube:stated", durationMs = 180_000)
        val entries = listOf(QueueEntry("e0", unknown), QueueEntry("e1", stated))
        val directory = kotlin.io.path.createTempDirectory("riff-anchor-length-").toFile()
        val host = DesktopHost(directory = directory, lyricsLookup = LocalOnlyTestLyricsLookup, enableDataLayer = false, searchProvider = { emptyList() },
            initialState = HostSnapshot(searchSuggestionsEnabled = false, queueEntries = entries, currentEntryId = "e0", currentTrack = unknown))
        try {
            val context = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
            fun anchor(id: String, length: Long) = AudioEvent.ClockAnchor(1, 2, 3, 4, 48000, 5, 6f, lengthEntryId = id, lengthMs = length)
            context.fillLength(anchor("e0", 0))
            assertEquals(0, context.snapshot.queueEntries[0].song.durationMs, "no length known yet: nothing changes")
            context.fillLength(anchor("e0", 215_000))
            assertEquals(215_000, context.snapshot.queueEntries[0].song.durationMs)
            assertEquals(215_000, context.snapshot.currentTrack.durationMs, "the playing song's seek bar gets the length")
            context.fillLength(anchor("e1", 200_000))
            assertEquals(180_000, context.snapshot.queueEntries[1].song.durationMs, "a stated length is kept")
        } finally { host.close(); directory.deleteRecursively() }
    }
}
