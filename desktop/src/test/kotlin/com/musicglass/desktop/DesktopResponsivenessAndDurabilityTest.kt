package com.musicglass.desktop

import com.musicglass.data.DownloadRepository
import com.musicglass.data.DownloadState
import com.musicglass.data.HistoryRepository
import com.musicglass.data.ListeningSpan
import com.musicglass.data.LocalRoot
import com.musicglass.data.PlaylistRepository
import com.musicglass.data.Scopes
import com.musicglass.data.SqliteLibraryRepository
import com.musicglass.data.TrackRecord
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopResponsivenessAndDurabilityTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `scoped library refresh skips playlist and download SQL queries on history-only writes`() {
        val dir = folder.newFolder("scoped-refresh")
        val bridge = DesktopAudioBridge(runtimeFactory = { DesktopAudioRuntime(emit = it, outputFactory = { TestPcmOutput() }) })
        bridge.use {
            DesktopLibraryController(dir, bridge, publish = {}, progress = {}).use { controller ->
                val store = controller.store
                val track = TrackRecord(Scopes.LOCAL, "local:t1", "Song One", artist = "Artist", sourceKind = "local")
                val ytTrack = TrackRecord(Scopes.GUEST, "youtube:dQw4w9WgXcQ", "YT Song", artist = "Artist", sourceKind = "youtube")
                store.upsert(track)
                store.upsert(ytTrack)
                val playlists = PlaylistRepository(store)
                val plId = playlists.create(Scopes.LOCAL, "Desk Mix")
                playlists.add(Scopes.LOCAL, plId, track)
                controller.refresh()

                val initialPlaylistQueries = controller.playlistQueryCount
                val initialDownloadQueries = controller.downloadQueryCount
                assertTrue(initialPlaylistQueries >= 1L)
                assertTrue(initialDownloadQueries >= 1L)

                // Record listening history only -> bumps store.revisions, must NOT re-query playlists or downloads.
                val history = HistoryRepository(store)
                history.record(ListeningSpan(Scopes.LOCAL, "span-1", "occ-1", track.id, 1_730_000_000_000L, 4_000L, true))
                controller.refresh()
                assertEquals(initialPlaylistQueries, controller.playlistQueryCount, "history write must not re-query playlists")
                assertEquals(initialDownloadQueries, controller.downloadQueryCount, "history write must not re-query downloads")

                // Mutating a playlist bumps playlistRevisions -> re-queries playlists, still skips downloads.
                playlists.rename(Scopes.LOCAL, plId, "Desk Mix Renamed")
                controller.refresh()
                assertEquals(initialPlaylistQueries + 1L, controller.playlistQueryCount)
                assertEquals(initialDownloadQueries, controller.downloadQueryCount)

                // Mutating download_job bumps downloadRevisions -> re-queries downloads, still skips playlists.
                val downloads = DownloadRepository(store)
                downloads.request(ytTrack)
                val job = checkNotNull(downloads.get(Scopes.GUEST, ytTrack.id))
                downloads.change(job.copy(state = DownloadState.Paused), setOf(DownloadState.Queued))
                controller.refresh()
                assertEquals(initialDownloadQueries + 1L, controller.downloadQueryCount)
            }
        }
    }

    @Test
    fun `LibraryScanner preserves existing file availability across transient probe errors and clears only when deleted`() = runBlocking {
        val dbDir = folder.newFolder("scanner-db")
        val musicDir = folder.newFolder("scanner-music")
        val audioFile = File(musicDir, "song.flac").apply { writeBytes(ByteArray(256) { it.toByte() }) }
        val root = LocalRoot("root-1", musicDir.absolutePath, recursive = true)
        var failProbe = false

        SqliteLibraryRepository(dbDir).use { store ->
            val scanner = LibraryScanner(store, probe = { file ->
                if (failProbe) throw IOException("transient file lock")
                val path = file.canonicalPath
                TrackRecord(
                    scope = Scopes.LOCAL,
                    id = path,
                    title = "Song",
                    artist = "Artist",
                    durationMs = 180_000L,
                    sourceKind = "local",
                    sourcePath = path,
                    fileIdentity = WindowsFileIdentity.of(file),
                    available = true,
                )
            })

            // 1. Initial scan imports track as available.
            scanner.scan(root).toList()
            val canonical = audioFile.canonicalPath
            assertEquals(true, store.get(Scopes.LOCAL, canonical)?.available)

            // 2. Modify file so scanner re-probes it, inject transient probe error -> track stays available!
            audioFile.writeBytes(ByteArray(300) { (it + 1).toByte() })
            audioFile.setLastModified(System.currentTimeMillis() + 5_000L)
            failProbe = true
            scanner.scan(root).toList()
            assertEquals(true, store.get(Scopes.LOCAL, canonical)?.available, "transient read/probe error must not mark an existing file unavailable")
            assertTrue(store.scanIssues().any { it.second.contains("transient file lock") })

            // 3. Actually delete the file -> reconcile marks it unavailable.
            failProbe = false
            assertTrue(audioFile.delete())
            scanner.scan(root).toList()
            assertEquals(false, store.get(Scopes.LOCAL, canonical)?.available, "deleted file must be marked unavailable")
        }
    }

    @Test
    fun `DesktopAudioBridge NeedSource burst never throws or reports WORKER_LOST`() {
        var emitEvent: ((AudioEvent) -> Unit)? = null
        val bridge = DesktopAudioBridge(
            runtimeFactory = { sink ->
                emitEvent = sink
                DesktopAudioRuntime(emit = sink, outputFactory = { TestPcmOutput() })
            },
        )
        bridge.use {
            val handshake = it.sendCommand(AudioCommand.Handshake(it.nextId(), AudioProtocol.BUILD_ID, 1L))
            assertTrue(handshake.success)
            val sink = checkNotNull(emitEvent)
            repeat(500) { idx ->
                sink(AudioEvent.NeedSource(idx.toLong() + 1L, 1L, "entry-$idx"))
            }
            assertNull(it.faultEvent.value, "burst of NeedSource events must not trigger WORKER_LOST fault")
        }
    }

    @Test
    fun `HostContext saveSettings retries writing the same settings after a transient disk failure`() {
        val dir = folder.newFolder("settings-retry")
        hosts.create(dir).use { host ->
            // Block atomic move to settings.json by replacing it with a non-empty directory.
            val settingsFile = File(dir, SettingsStore.FILE_NAME)
            if (settingsFile.exists()) assertTrue(settingsFile.delete())
            assertTrue(settingsFile.mkdirs())
            val blocker = File(settingsFile, "lock.tmp").apply { writeText("block") }

            host.dispatch(DesktopCommand.SetReducedMotion(true))
            val failDeadline = System.nanoTime() + 5_000_000_000L
            while (host.state.value.notificationMessage?.contains("Settings could not be saved") != true) {
                assertTrue(System.nanoTime() < failDeadline, "expected transient settings save failure notice")
                Thread.sleep(20)
            }

            // Clear the blocker and dispatch an unrelated command (settings unchanged) -> must retry saving reducedMotion=true!
            assertTrue(blocker.delete())
            assertTrue(settingsFile.delete())
            host.dispatch(DesktopCommand.DismissNotification())
            val saveDeadline = System.nanoTime() + 5_000_000_000L
            while (!settingsFile.isFile || !settingsFile.readText().contains("\"reducedMotion\":true")) {
                assertTrue(System.nanoTime() < saveDeadline, "expected saveSettings() to retry after transient failure")
                Thread.sleep(20)
            }
            val reloaded = SettingsStore(dir).load() as SettingsLoad.Loaded
            assertTrue(reloaded.settings.reducedMotion)
        }
    }
}
