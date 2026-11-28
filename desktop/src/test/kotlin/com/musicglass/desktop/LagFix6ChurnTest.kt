package com.musicglass.desktop

import com.musicglass.data.ListeningSpan
import com.musicglass.data.Scopes
import com.musicglass.data.TrackRecord
import org.junit.Test
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Lag audit Fix 6 (27 November 2026):
 * 1) Real data-layer listening-history flushes (every 1 s during playback) must not rebuild DesktopCatalog or replace
 *    HostSnapshot.libraryTracks / libraryPlaylists identities.
 * 2) Unrelated commands (search, volume, route) must not copy the live playback clock into HostSnapshot.playbackPositionMs.
 */
class LagFix6ChurnTest {
    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 20_000_000_000L
        while (!condition()) {
            check(System.nanoTime() < deadline) { "timed out waiting for $what" }
            Thread.sleep(10)
        }
    }

    @Test
    fun listeningHistoryFlushesKeepLibraryTracksAndDesktopCatalogIdentityStable() {
        val bridge = DesktopAudioBridge(runtimeFactory = { emit ->
            DesktopAudioRuntime(emit, { TestPcmOutput() }, PcmDecoderFactory { source -> TestDecoderFactory.open(source) })
        })
        val directory = kotlin.io.path.createTempDirectory("riff-lagfix6-data-").toFile()
        val host = DesktopHost(
            audioBridge = bridge,
            directory = directory,
            describeSource = { key, _ -> DurableAudioSource.Provider(key) },
            enableDataLayer = true,
            searchProvider = { emptyList() },
            lyricsLookup = LocalOnlyTestLyricsLookup,
        )
        try {
            await("host initialized") { host.snapshot.initialized }
            val context = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
            val library = checkNotNull(context.library) { "enableDataLayer=true must initialize library" }

            // Seed local track into SQLite and let projection + DesktopCatalog settle.
            val trackId = "lagfix6-track-1"
            library.store.upsert(TrackRecord(Scopes.LOCAL, trackId, "Steady Track", "Artist", "Album", 180_000, "local"))
            await("track projected") { host.snapshot.libraryTracks.any { it.id == trackId } && host.catalog.value.all.any { it.id == trackId } }
            host.awaitIdle().get(15, TimeUnit.SECONDS)

            val tracksBefore = host.snapshot.libraryTracks
            val playlistsBefore = host.snapshot.libraryPlaylists
            val catalogBefore = host.catalog.value
            val buildsBefore = DesktopCatalog.constructed.get()

            // Simulate 5 one-second listening-history flushes (exactly what presented() does while playing).
            val epoch = library.history.epoch(Scopes.LOCAL)
            val occ = UUID.randomUUID().toString()
            repeat(5) { step ->
                library.history.record(
                    ListeningSpan(Scopes.LOCAL, UUID.randomUUID().toString(), occ, trackId, System.currentTimeMillis() + step * 1000L, 1000L),
                    epoch,
                )
                library.refresh()
                host.awaitIdle().get(15, TimeUnit.SECONDS)
            }

            // Encore summary updated for acceptance checks, while list identities and DesktopCatalog stayed identical!
            assertTrue((host.snapshot.encore?.listenedMs ?: 0L) >= 5000L, "encore summary should reflect heard spans: ${host.snapshot.encore}")
            assertSame(tracksBefore, host.snapshot.libraryTracks, "libraryTracks reference must stay stable across history flushes")
            assertSame(playlistsBefore, host.snapshot.libraryPlaylists, "libraryPlaylists reference must stay stable across history flushes")
            assertSame(catalogBefore, host.catalog.value, "DesktopCatalog instance must stay identical across history flushes")
            assertEquals(buildsBefore, DesktopCatalog.constructed.get(), "DesktopCatalog must not be rebuilt on history flushes")
        } finally {
            host.close()
            directory.deleteRecursively()
        }
    }

    @Test
    fun nonPlaybackCommandsDoNotCopyLiveClockIntoHostSnapshot() {
        val bridge = DesktopAudioBridge(runtimeFactory = { emit ->
            DesktopAudioRuntime(emit, { TestPcmOutput() }, PcmDecoderFactory { source -> TestDecoderFactory.open(source) })
        })
        val queue = FixtureTracks.all.mapIndexed { i, song -> QueueEntry("q$i", song) }
        val directory = kotlin.io.path.createTempDirectory("riff-lagfix6-cmd-").toFile()
        val host = DesktopHost(
            audioBridge = bridge,
            directory = directory,
            initialState = HostSnapshot(currentTrack = queue[0].song, currentEntryId = "q0", queueEntries = queue),
            describeSource = { key, _ -> DurableAudioSource.Provider(key) },
            enableDataLayer = false,
            searchProvider = { emptyList() },
            lyricsLookup = LocalOnlyTestLyricsLookup,
        )
        try {
            await("host ready") { host.snapshot.initialized && !host.snapshot.busy }
            host.dispatch(DesktopCommand.SetPlaying(true))
            await("playing past 1s") { host.snapshot.isPlaying && !host.snapshot.busy && host.clock.value.positionMs > 1_000 }
            host.awaitIdle().get(15, TimeUnit.SECONDS)

            val checkpointPosBefore = host.snapshot.playbackPositionMs
            assertTrue(host.clock.value.positionMs > checkpointPosBefore + 500, "clock moved ahead of checkpoint")

            // Dispatch non-playback commands while playing: snapshot.playbackPositionMs must NOT be rewritten.
            host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))
            host.dispatch(DesktopCommand.SetVolume(host.snapshot.volume)) // no-op volume
            host.awaitIdle().get(15, TimeUnit.SECONDS)
            assertEquals(checkpointPosBefore, host.snapshot.playbackPositionMs, "non-playback commands must not write live clock into HostSnapshot")

            // Yet PreviousTrack past 3 s still reads the live clock and restarts q0 at 0.
            await("past 3.1s") { host.clock.value.positionMs > 3_100 }
            host.dispatch(DesktopCommand.PreviousTrack)
            await("restarted to 0") { host.clock.value.entryId == "q0" && host.clock.value.positionMs < 1_500 && !host.snapshot.busy }
        } finally {
            host.close()
            directory.deleteRecursively()
        }
    }
}
