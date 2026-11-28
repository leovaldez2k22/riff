package com.musicglass.desktop

import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import org.junit.Test
import kotlin.test.assertEquals

/**
 * Owner, 27 November 2026: a song played from speed dial "sometimes" brought no more songs. It joined the end of the
 * queue, and radio seeds only a one-song queue. Now, as the phone's playSong, a tapped song replaces the queue.
 */
class PlayTrackReplacesQueueTest {
    @Test fun aTappedSongReplacesTheQueueSoItsRadioCanFillIt() {
        val root = kotlin.io.path.createTempDirectory("play-track-").toFile()
        val bridge = DesktopAudioBridge(runtimeFactory = { sink -> DesktopAudioRuntime(sink, { TestPcmOutput() }, TestDecoderFactory) })
        val songs = FixtureTracks.all.take(3)
        val entries = songs.take(2).map { QueueEntry(song = it) }
        val host = DesktopHost(audioBridge = bridge, directory = root, executor = Executor { it.run() }, audioExecutor = Executor { it.run() },
            initialState = HostSnapshot(currentTrack = songs[0], currentEntryId = entries[0].queueId, queueEntries = entries),
            enableDataLayer = false, searchProvider = { emptyList() }, catalogGateway = { DesktopCatalogPage(emptyList(), null) })
        try {
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.PlayTrack(songs[2]))
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            assertEquals(listOf(songs[2].id), host.snapshot.queueEntries.map { it.song.id }, "the queue is the tapped song alone")
            assertEquals(host.snapshot.queueEntries.single().queueId, host.snapshot.currentEntryId)
            // Tapping the song already playing keeps it (no restart, no new queue).
            val playing = host.snapshot.currentEntryId
            host.dispatch(DesktopCommand.PlayTrack(songs[2]))
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            assertEquals(playing, host.snapshot.currentEntryId)
        } finally { host.close(); bridge.close(); root.deleteRecursively() }
    }
}

/** Owner, 27 November 2026: a signed-in seed's radio was queued as guest songs and so played signed out. */
class RadioOwnerTest {
    private fun card(id: String) = ProviderHomeCard(id, "Artist", null, videoId = id)

    @Test fun aSignedInSeedsRadioPlaysUnderTheSameAccount() {
        val account = "account_" + "a".repeat(64)
        val seed = QueueEntry(song = FixtureTracks.all.first().copy(scope = account))
        assertEquals(account, radioOwner(seed))
        val songs = radioCandidates(listOf(card("abcdefghijk")), listOf(seed), owner = radioOwner(seed))
        assertEquals(listOf(account), songs.map { it.scope })
    }

    @Test fun aGuestSeedsRadioStaysGuest() {
        val seed = QueueEntry(song = FixtureTracks.all.first().copy(scope = com.musicglass.data.Scopes.GUEST))
        assertEquals(com.musicglass.data.Scopes.GUEST, radioOwner(seed))
        assertEquals(com.musicglass.data.Scopes.GUEST, radioCandidates(listOf(card("abcdefghijk")), listOf(seed), owner = radioOwner(seed)).single().scope)
    }
}
