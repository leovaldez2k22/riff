package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Roadmap 4.6.4: small queues travel in the command; large ones still use a file. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QueueRequestTest {
    @get:Rule val folder = TemporaryFolder()

    private fun queue(size: Int) = PlaybackSnapshot((1..size).map { i ->
        SavedQueueItem("yt:" + i.toString().padStart(11, 'a'), "Song $i with a fairly long title for size", "Artist $i", "https://lh3.googleusercontent.com/$i", "Album $i", "artist$i", "album$i", false)
    }, 0, 0, false)

    @Test fun aOneSongTapFitsInTheCommandAndPlaysFromIt() {
        val text = encodePlaybackSnapshotBounded(queue(1))!!
        assertTrue(text.length <= INLINE_QUEUE_CHARS)
        assertEquals(1, readQueueRequest(text, null)!!.queue.size)
    }

    @Test fun aLargeQueueIsTooBigForTheCommandAndIsReadFromItsFileOnce() {
        val text = encodePlaybackSnapshotBounded(queue(2_000))!!
        assertTrue(text.length > INLINE_QUEUE_CHARS)
        val file = folder.newFile("queue-request-00000000-0000-0000-0000-000000000000.json").apply { writeText(text) }
        assertEquals(2_000, readQueueRequest(null, file)!!.queue.size)
        assertFalse("the service deletes the file it read", file.exists())
    }

    @Test fun anInlineQueueWinsAndLeavesAFileAlone() {
        val file = folder.newFile("other.json").apply { writeText(encodePlaybackSnapshotBounded(queue(3))!!) }
        assertEquals(1, readQueueRequest(encodePlaybackSnapshotBounded(queue(1))!!, file)!!.queue.size)
        assertTrue(file.exists())
    }

    @Test fun inProcessRegistryTransfersSnapshotOnceCapsAtFourAndPreservesFallbacks() {
        CatalogQueueRegistry.clear()
        val big = queue(2_000)
        val key = CatalogQueueRegistry.register(big)
        val received = resolveQueueRequest(key, null, null)
        assertEquals(2_000, received!!.queue.size)
        assertEquals("consumed once", null, resolveQueueRequest(key, null, null))

        // Bounded cap evicts oldest entry when more than MAX_ENTRIES are queued.
        val keys = (1..6).map { CatalogQueueRegistry.register(queue(it)) }
        assertEquals(CatalogQueueRegistry.MAX_ENTRIES, CatalogQueueRegistry.size())
        assertEquals(null, CatalogQueueRegistry.take(keys[0]))
        assertEquals(null, CatalogQueueRegistry.take(keys[1]))
        CatalogQueueRegistry.remove(keys[2])
        assertEquals(null, CatalogQueueRegistry.take(keys[2]))
        assertEquals(6, CatalogQueueRegistry.take(keys[5])!!.queue.size)
        CatalogQueueRegistry.clear()
    }

    @Test fun tapOverlapResolveSkipsDownloadAndCacheAndResolvesUncached() = kotlinx.coroutines.runBlocking {
        var calls = 0
        tapOverlapResolve(hasDownload = { true }, hasDiskCache = { false }, resolve = { calls++ })
        tapOverlapResolve(hasDownload = { false }, hasDiskCache = { true }, resolve = { calls++ })
        assertEquals(0, calls)
        tapOverlapResolve(hasDownload = { false }, hasDiskCache = { false }, resolve = { calls++ })
        assertEquals(1, calls)
        // Non-cancellation error is swallowed so DeferredProviderSource owns error surfacing.
        tapOverlapResolve(hasDownload = { false }, hasDiskCache = { false }, resolve = { throw java.io.IOException("net") })
        assertEquals(1, calls)
    }

    @Test fun podcastEpisodePreResolvesWithVideoWhenWatchIsActive() {
        val episode = ProviderTrack("fxep0000001", "Episode 1", "Podcast", isLive = false, isMusic = false)
        val song = ProviderTrack("fxsong00001", "Song 1", "Artist", isLive = false, isMusic = true)
        val live = ProviderTrack("fxlive00001", "Live", "Radio", isLive = true, isMusic = true)
        assertEquals(true, tapOverlapWantVideo(episode, watchPicture = true))
        assertEquals(false, tapOverlapWantVideo(episode, watchPicture = false))
        assertEquals(false, tapOverlapWantVideo(song, watchPicture = true))
        assertEquals(false, tapOverlapWantVideo(live, watchPicture = true))
    }
}
