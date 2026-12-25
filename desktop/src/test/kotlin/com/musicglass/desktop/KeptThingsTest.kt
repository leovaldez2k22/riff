package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.*

/** 23 December 2026, fourth search: kept songs that were removed, and pages that lost their rows. */
class KeptThingsTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    @get:Rule val temp = TemporaryFolder()
    private fun song(n: Int) = ProviderHomeCard("Song $n", "Band $n", null, videoId = "v" + n.toString().padStart(10, '0'), kind = CatalogKind.Song)
    private suspend fun DesktopHost.until(test: (HostSnapshot) -> Boolean) = withTimeout(10_000) { state.first(test) }

    private fun kept(root: File, name: Char, id: String, daysOld: Int, openedDaysAgo: Int = daysOld): File {
        val dir = File(root, name.toString().repeat(64)).apply { mkdirs() }
        val now = System.currentTimeMillis()
        File(dir, "0.block").apply { writeBytes(ByteArray(10)); setLastModified(now - daysOld * CACHE_DAY_MS) }
        DesktopCacheStore.writeTag(dir, CacheEntryTag("guest", id, "HIGH"))
        dir.setLastModified(now - openedDaysAgo * CACHE_DAY_MS)
        return dir
    }

    @Test fun aSongListenedToStaysForTheTimeChosenAndASkippedOneGoes() {
        val root = temp.newFolder("blocks"); val store = DesktopCacheStore(root)
        val heard = kept(root, 'a', "aaaaaaaaaaa", 10); val skipped = kept(root, 'b', "bbbbbbbbbbb", 10)
        assertEquals(1, store.markHeardAnywhere("aaaaaaaaaaa"))
        assertEquals(0, store.markHeardAnywhere("aaaaaaaaaaa"), "marked once")
        heard.setLastModified(System.currentTimeMillis() - 10 * CACHE_DAY_MS)
        store.sweep(maxAgeDays = 30, inUse = setOf("HIGH"), force = true)
        assertTrue(heard.isDirectory); assertFalse(skipped.exists())
    }

    @Test fun aSongFetchedLongAgoButPlayedTodayIsNotUnused() {
        val root = temp.newFolder("played"); val store = DesktopCacheStore(root)
        val dir = kept(root, 'c', "ccccccccccc", 40, openedDaysAgo = 0)
        assertTrue(System.currentTimeMillis() - store.entries().single().lastPlayedMs < CACHE_DAY_MS)
        store.markHeardAnywhere("ccccccccccc")
        store.sweep(maxAgeDays = 30, inUse = setOf("HIGH"), force = true)
        assertTrue(dir.isDirectory)
    }

    @Test fun halfAMinuteOfListeningIsReportedOncePerPlay() {
        val directory = temp.newFolder("listened"); val bridge = testAudioBridge(directory)
        try {
            DesktopLibraryController(directory, bridge, {}, {}).use { data ->
                val told = java.util.Collections.synchronizedList(mutableListOf<String>())
                data.onListened = { told += it.id }
                val long = FixtureTracks.all[0].copy(scope = Scopes.LOCAL, durationMs = 200_000)
                fun at(second: Long) = AudioEvent.ClockAnchor(second * 48_000, 1, second * 1000, System.nanoTime(), 48_000, second * 48_000, 0f, currentEntryId = "a",
                    presentation = AudioPresentation("a", second * 1000, 1f, 0, 0))
                for (second in 0L..29) data.presented(at(second), long)
                assertTrue(told.isEmpty(), "29 seconds is still a skip")
                for (second in 30L..90) data.presented(at(second), long)
                assertEquals(listOf(long.id), told.toList())
            }
        } finally { bridge.close() }
    }

    @Test fun lyricsKeptForStreamedSongsAreMeasuredAndCleared() {
        SqliteLibraryRepository(temp.newFolder("lyrics")).use { store ->
            val cache = LyricsCacheRepository(store)
            assertEquals(0, cache.networkBytes())
            cache.put(Scopes.GUEST, "youtube:aaaaaaaaaaa", "{\"v\":2,\"raw\":\"\u00e9\u00e9\"}")
            assertTrue(cache.networkBytes() > 10)
            SyncedLyricsRepository(store).clearCached()
            assertEquals(0, cache.networkBytes())
        }
    }

    @Test fun furtherRowsGoUnderTheOnesShownAndAFailureKeepsThem() = runBlocking {
        val offline = AtomicBoolean(true)
        val host = hosts.create(catalogGateway = { command ->
            if (command.cursor == null) DesktopCatalogPage((0 until 5).map(::song), "more")
            else if (offline.get()) error("offline") else DesktopCatalogPage((5 until 8).map(::song), null)
        })
        host.dispatch(DesktopCommand.BrowseProvider("FEmusic_moods"))
        host.until { (it.catalogPage as? PageState.Ready)?.cursor == "more" }
        val sizes = java.util.Collections.synchronizedList(mutableListOf<Int>())
        val watching = Thread { while (!Thread.currentThread().isInterrupted) { sizes += (host.snapshot.catalogPage as? PageState.Ready)?.items?.size ?: -1; try { Thread.sleep(1) } catch (_: InterruptedException) { break } } }.apply { start() }
        val before = host.snapshot.noticeSerial
        host.dispatch(host.snapshot.catalogRequest.copy(cursor = "more"))
        host.until { it.noticeSerial > before }
        assertEquals("more", (host.snapshot.catalogPage as PageState.Ready).cursor, "it can be asked for again")
        offline.set(false)
        host.dispatch(host.snapshot.catalogRequest.copy(cursor = "more"))
        host.until { (it.catalogPage as? PageState.Ready)?.items?.size == 8 }
        watching.interrupt(); watching.join()
        assertFalse(-1 in sizes, "the page never turned into a loading or an error page")
    }

    @Test fun homeKeepsItsRowsWhenTheNextOnesFail() = runBlocking {
        val asked = AtomicBoolean()
        val host = hosts.create(catalogGateway = { command ->
            if (command.cursor == null) DesktopCatalogPage(emptyList(), "more", sections = listOf(ProviderHomeSection("First", listOf(song(1)))))
            else { asked.set(true); throw java.net.UnknownHostException("offline") }
        })
        host.dispatch(DesktopCommand.LoadHome()); host.until { (it.homeFeed as? PageState.Ready)?.cursor == "more" }
        host.dispatch(DesktopCommand.LoadHome("more"))
        withTimeout(5_000) { while (!asked.get()) kotlinx.coroutines.delay(10) }
        Thread.sleep(300)
        assertEquals(listOf("First"), (host.snapshot.homeFeed as? PageState.Ready)?.items?.map { it.title })
    }

    @Test fun aQueueRefreshThatFailsPutsTheSuggestionsBack() = runBlocking {
        val offline = AtomicBoolean(false)
        val host = hosts.create(catalogGateway = { if (offline.get()) error("offline") else DesktopCatalogPage((1..30).map(::song), null) })
        host.dispatch(DesktopCommand.PlayCollection(listOf(song(0).song(Scopes.GUEST))))
        host.dispatch(DesktopCommand.RefreshSuggestions)
        val filled = host.until { it.queueEntries.size > 3 }.queueEntries.map { it.queueId }
        offline.set(true)
        host.dispatch(DesktopCommand.RefreshSuggestions)
        host.until { it.notificationMessage == QUEUE_REFRESH_FAILED }
        assertEquals(filled, host.snapshot.queueEntries.map { it.queueId })
    }

    @Test fun anAlbumWithASongThatCannotPlayStillGoesIntoTheQueue() = runBlocking {
        val host = hosts.create()
        val before = host.snapshot.queueEntries.size
        host.dispatch(DesktopCommand.AddTracksToQueue(listOf(song(1).song(Scopes.GUEST), song(2).song(Scopes.GUEST).copy(available = false))))
        assertEquals(before + 1, host.until { it.queueEntries.size > before }.queueEntries.size)
        assertTrue(host.until { it.notificationMessage != null }.notificationMessage.orEmpty().startsWith("Playing next; 1 skipped"))
    }

    /** O4: Back to an album shows its songs from the first moment, not an empty page. */
    @Test fun anAlbumOpenedAgainShowsItsSongsAtOnce() = runBlocking {
        val directory = temp.newFolder("albums")
        SqliteLibraryRepository(File(directory, "library")).use { store ->
            store.upsertAll((0 until 6).asSequence().map { TrackRecord(Scopes.LOCAL, "t$it", "Song $it", artist = "Band", album = "Album ${it / 3}", artistId = "band", albumId = "album-${it / 3}") })
        }
        val host = hosts.create(directory, enableDataLayer = true)
        host.until { it.initialized && !it.busy && it.libraryCount == 6L }
        suspend fun open(id: String) { host.dispatch(DesktopCommand.OpenAlbumDetail(id)); host.until { it.collectionId == id && it.collectionState is PageState.Ready && it.collectionTracks.size == 3 } }
        open("album-0"); open("album-1")
        val empty = AtomicBoolean()
        val watching = Thread { while (!Thread.currentThread().isInterrupted) { val now = host.snapshot; if (now.collectionId == "album-0" && now.collectionTracks.isEmpty()) empty.set(true) } }.apply { start() }
        open("album-0"); Thread.sleep(200)
        watching.interrupt(); watching.join()
        assertFalse(empty.get(), "the page was empty while its songs were read again")
        assertEquals(listOf("t0", "t1", "t2"), host.snapshot.collectionTracks.map { it.id })
    }

    /** O9: a long list of downloads is removed in one save. */
    @Test fun allDownloadsAreRemovedInOneSave() {
        SqliteLibraryRepository(temp.newFolder("downloads")).use { store ->
            val repository = DownloadRepository(store)
            repository.requestAll((0 until 40).map { TrackRecord(Scopes.GUEST, "youtube:song" + it.toString().padStart(7, '0'), "Song $it", sourceKind = "youtube") })
            assertEquals(40, repository.list().size)
            val before = store.revisions.value
            repository.removeAll()
            assertTrue(repository.list().all { it.state == DownloadState.Removing })
            assertEquals(1, store.revisions.value - before)
        }
    }
}
