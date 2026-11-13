package com.musicglass.personal

import org.junit.Assert.*
import org.junit.Test

/** Q18-018: Add to queue says what the queue did; a song already queued moves to play next (owner, 13 Nov). */
class EnqueueNoticeTest {
    private val queue = listOf(
        QueueEntry("yt:fixtureA001", "First Song", "Artist One"),
        QueueEntry("yt:fixtureB002", "Second Song (Official Video)", "Artist Two"),
        QueueEntry("yt:fixtureC003", "Third Song", "Artist Three"),
    )
    private val fresh = ProviderTrack("fixtureD004", "Fourth Song", "Artist Four")
    private val queued = ProviderTrack("fixtureC003", "Third Song", "Artist Three")
    private val otherUpload = ProviderTrack("fixtureX999", "Second Song", "Artist Two")

    @Test fun aSongNotQueuedIsAdded() {
        assertEquals(EnqueueOutcome.Added, enqueueOutcome(queue, 0, fresh))
        assertEquals("Added to queue", enqueueNotice(EnqueueOutcome.Added))
    }

    @Test fun addToQueueOnAQueuedSongMovesItToPlayNext() {
        assertEquals(EnqueueOutcome.MovedNext, enqueueOutcome(queue, 0, queued))
        assertEquals("Moved to play next", enqueueNotice(EnqueueOutcome.MovedNext))
        assertEquals("Another upload of the same song counts as queued", EnqueueOutcome.MovedNext, enqueueOutcome(queue, 0, otherUpload))
        assertEquals("the song playing stays", EnqueueOutcome.Playing, enqueueOutcome(queue, 2, queued))
        assertEquals("Already playing", enqueueNotice(EnqueueOutcome.Playing))
    }

    @Test fun aQueuedSongLandsRightAfterTheCurrentOne() {
        // Media3 moveMediaItem targets: later songs go to current + 1; earlier ones to current, which shifts up one.
        assertEquals(3, playNextIndex(existing = 7, current = 2))
        assertEquals(3, playNextIndex(existing = 3, current = 2))
        assertEquals(4, playNextIndex(existing = 0, current = 4))
        assertNull(playNextIndex(existing = 2, current = 2))
        val after = mutableListOf("a", "b", "c", "d", "e").apply { add(playNextIndex(existing = 0, current = 3)!!, removeAt(0)) }
        assertEquals("the moved song plays right after the current one (d)", listOf("b", "c", "d", "a", "e"), after)
    }

    @Test fun theServiceAndTheNoticeUseOneRule() {
        assertTrue(sameRecording("yt:fixtureC003", "Anything", "Anyone", queued))
        assertTrue(sameRecording("yt:other", "Second Song (Official Video)", "Artist Two feat. Guest", otherUpload))
        assertFalse(sameRecording("yt:other", "Second Song", "Somebody Else", otherUpload))
        val coordinator = java.io.File("src/main/java/com/musicglass/personal/QueueCoordinator.kt").readText()
        assertTrue(coordinator.substringAfter("private fun indexOfRecording").substringBefore("}").contains("sameRecording("))
    }
}
