package com.musicglass.personal

import android.content.Context
import android.net.Uri
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSink
import androidx.media3.datasource.DataSpec
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AnimatedArtworkRepositoryTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var indexFile: File

    @Before
    fun setUp() {
        AnimatedArtworkCache.resetForTests()
        indexFile = File(context.cacheDir, "test-animated-urls.tsv").apply { delete() }
    }

    @After
    fun tearDown() {
        AnimatedArtworkCache.resetForTests()
        indexFile.delete()
    }

    private fun testRuntime(
        network: () -> NetworkConditions = { NetworkConditions(wifi = true, unmetered = true, validated = true) },
        wallTime: () -> Long = { 1_700_000_000_000L },
        waitFn: suspend (Long) -> Unit = {},
    ): RuntimeDependencies = RuntimeDependencies(
        networkConditions = network,
        storageCapacity = { StorageCapacity(10L * 1024 * 1024 * 1024, 64L * 1024 * 1024 * 1024) },
        batteryPercent = { 90 },
        httpCalls = artworkHttpClient,
        clocks = object : AppClocks {
            override fun wallTimeMillis() = wallTime()
            override fun monotonicMillis() = wallTime()
        },
        dispatchers = AppDispatchers(io = Dispatchers.Unconfined, main = Dispatchers.Unconfined),
        wait = waitFn,
    )

    @Test
    fun disabledSettingOrLocalTrackMakesZeroProviderCalls() = runBlocking {
        val calls = AtomicInteger(0)
        val provider = object : AnimatedArtworkProvider {
            override suspend fun lookup(videoId: String, title: String, artist: String, album: String?): AnimatedCover? {
                calls.incrementAndGet()
                return null
            }
        }
        val repo = AnimatedArtworkRepository(
            app = context,
            runtime = testRuntime(),
            providers = listOf(provider),
            urlIndex = { AnimatedArtworkUrlIndex(indexFile) },
            hasCachedMedia = { false },
            isDataSaverOn = { false },
        )

        assertNull(repo.observe("vid1", "Song", "Artist", "Album", enabled = false, wifiOnly = true).first())
        assertNull(repo.observe("local:42", "Song", "Artist", "Album", enabled = true, wifiOnly = false).first())
        assertEquals(0, calls.get())
    }

    @Test
    fun uncachedLookupWaitsSettleDebounceAndFastPathSkipsWait() = runBlocking {
        val waits = mutableListOf<Long>()
        val calls = AtomicInteger(0)
        val cover = AnimatedCover(
            videoId = "vid1",
            source = AnimatedCoverSource.AppleMusic,
            primaryUrl = "https://mvod.itunes.apple.com/vid1.m3u8",
            mimeType = MimeTypes.APPLICATION_M3U8,
        )
        val provider = object : AnimatedArtworkProvider {
            override suspend fun lookup(videoId: String, title: String, artist: String, album: String?): AnimatedCover {
                calls.incrementAndGet()
                return cover
            }
        }
        val index = AnimatedArtworkUrlIndex(indexFile)
        val repo = AnimatedArtworkRepository(
            app = context,
            runtime = testRuntime(waitFn = { waits += it }),
            providers = listOf(provider),
            urlIndex = { index },
            hasCachedMedia = { false },
            isDataSaverOn = { false },
        )

        // First lookup waits 350ms settle debounce and queries provider once.
        val first = repo.observe("yt:vid1", "Song", "Artist", "Album", enabled = true, wifiOnly = true).first()
        assertEquals(cover, first)
        assertEquals(listOf(ANIMATED_ARTWORK_SETTLE_MS), waits)
        assertEquals(1, calls.get())

        // Re-observing hits memory cache at 0ms with zero additional provider calls.
        waits.clear()
        val second = repo.observe("yt:vid1", "Song", "Artist", "Album", enabled = true, wifiOnly = true).first()
        assertEquals(cover, second)
        assertTrue(waits.isEmpty())
        assertEquals(1, calls.get())

        // Clearing memory still hits the TSV URL index at 0ms.
        repo.clearMemory()
        val third = repo.observe("yt:vid1", "Song", "Artist", "Album", enabled = true, wifiOnly = true).first()
        assertEquals(cover, third)
        assertTrue(waits.isEmpty())
        assertEquals(1, calls.get())
    }

    @Test
    fun cancellationDuringDebounceMakesZeroProviderCalls() = runBlocking {
        val calls = AtomicInteger(0)
        val provider = object : AnimatedArtworkProvider {
            override suspend fun lookup(videoId: String, title: String, artist: String, album: String?): AnimatedCover? {
                calls.incrementAndGet()
                return null
            }
        }
        val repo = AnimatedArtworkRepository(
            app = context,
            runtime = testRuntime(waitFn = { throw CancellationException("skip") }),
            providers = listOf(provider),
            urlIndex = { AnimatedArtworkUrlIndex(indexFile) },
            hasCachedMedia = { false },
            isDataSaverOn = { false },
        )

        val cancelled = runCatching {
            repo.observe("vidSkip", "Song", "Artist", null, enabled = true, wifiOnly = false).first()
        }.exceptionOrNull()
        assertTrue(cancelled is CancellationException)
        assertEquals(0, calls.get())
    }

    @Test
    fun provisionalAlbumLessMissUpgradesWhenAlbumArrives() = runBlocking {
        val calls = AtomicInteger(0)
        val hit = AnimatedCover(
            videoId = "vid2",
            source = AnimatedCoverSource.Tidal,
            primaryUrl = "https://resources.tidal.com/videos/11/22/1280x1280.mp4",
            mimeType = MimeTypes.VIDEO_MP4,
        )
        val provider = object : AnimatedArtworkProvider {
            override suspend fun lookup(videoId: String, title: String, artist: String, album: String?): AnimatedCover? {
                calls.incrementAndGet()
                return if (!album.isNullOrBlank()) hit else null
            }
        }
        val repo = AnimatedArtworkRepository(
            app = context,
            runtime = testRuntime(),
            providers = listOf(provider),
            urlIndex = { AnimatedArtworkUrlIndex(indexFile) },
            hasCachedMedia = { false },
            isDataSaverOn = { false },
        )

        // Miss without album is cached provisionally.
        assertNull(repo.observe("vid2", "Song", "Artist", null, enabled = true, wifiOnly = false).first())
        assertEquals(1, calls.get())
        // Repeat without album hits negative LRU (no extra call).
        assertNull(repo.observe("vid2", "Song", "Artist", null, enabled = true, wifiOnly = false).first())
        assertEquals(1, calls.get())
        // Once album metadata arrives, provisional miss upgrades and finds cover.
        assertEquals(hit, repo.observe("vid2", "Song", "Artist", "Real Album", enabled = true, wifiOnly = false).first())
        assertEquals(2, calls.get())
    }

    @Test
    fun dataSaverAndWifiOnlyBlockOnlineLookupsWhileCachedClipsStillPlayOffline() = runBlocking {
        var net = NetworkConditions(wifi = false, unmetered = false, validated = true)
        var saver = false
        var cachedOnDisk = false
        val calls = AtomicInteger(0)
        val cover = AnimatedCover(
            videoId = "vid3",
            source = AnimatedCoverSource.AppleMusic,
            primaryUrl = "https://mvod.itunes.apple.com/vid3.m3u8",
            mimeType = MimeTypes.APPLICATION_M3U8,
        )
        val provider = object : AnimatedArtworkProvider {
            override suspend fun lookup(videoId: String, title: String, artist: String, album: String?): AnimatedCover {
                calls.incrementAndGet()
                return cover
            }
        }
        val index = AnimatedArtworkUrlIndex(indexFile)
        val repo = AnimatedArtworkRepository(
            app = context,
            runtime = testRuntime(network = { net }),
            providers = listOf(provider),
            urlIndex = { index },
            hasCachedMedia = { cachedOnDisk },
            isDataSaverOn = { saver },
        )

        // Metered with wifiOnly = true blocks lookup.
        assertNull(repo.observe("vid3", "Song", "Artist", "Album", enabled = true, wifiOnly = true).first())
        assertEquals(0, calls.get())

        // Data Saver blocks lookup even on Wi-Fi.
        net = NetworkConditions(wifi = true, unmetered = true, validated = true)
        saver = true
        assertNull(repo.observe("vid3", "Song", "Artist", "Album", enabled = true, wifiOnly = true).first())
        assertEquals(0, calls.get())

        // Wi-Fi with Data Saver off succeeds and persists to URL index.
        saver = false
        assertEquals(cover, repo.observe("vid3", "Song", "Artist", "Album", enabled = true, wifiOnly = true).first())
        assertEquals(1, calls.get())

        // Offline: uncached video bytes return null; cached video bytes play offline!
        net = NetworkConditions(wifi = false, unmetered = false, validated = false)
        cachedOnDisk = false
        assertNull(repo.observe("vid3", "Song", "Artist", "Album", enabled = true, wifiOnly = true).first())
        cachedOnDisk = true
        assertEquals(cover, repo.observe("vid3", "Song", "Artist", "Album", enabled = true, wifiOnly = true).first())
        assertEquals(1, calls.get())
    }

    @Test
    fun urlIndexExpiresStaleRowsAndClearUrlsRemovesStoredEntries() {
        var now = 1_700_000_000_000L
        val file = File(context.cacheDir, ANIMATED_ARTWORK_URLS_FILE)
        val cover = AnimatedCover(
            videoId = "vid4",
            source = AnimatedCoverSource.Tidal,
            primaryUrl = "https://resources.tidal.com/videos/aa/bb/1280x1280.mp4",
            mimeType = MimeTypes.VIDEO_MP4,
        )
        val index = AnimatedArtworkUrlIndex(file, wallClock = { now })
        index.put(cover)
        assertNotNull(index.get("vid4"))

        // Re-reading from disk after 15 days expires the row.
        now += 15L * 86_400_000L
        val reloaded = AnimatedArtworkUrlIndex(file, wallClock = { now })
        assertNull(reloaded.get("vid4"))

        // Fresh row is wiped by AnimatedArtworkCache.clearUrls (account delete hook).
        val fresh = AnimatedArtworkUrlIndex(file, wallClock = { now })
        fresh.put(cover)
        assertTrue(file.exists())
        var memCleared = false
        AnimatedArtworkCache.onCleared = { memCleared = true }
        AnimatedArtworkCache.clearUrls(context)
        assertFalse(file.exists())
        assertTrue(memCleared)
    }

    @androidx.annotation.OptIn(markerClass = [UnstableApi::class])
    @Test
    fun freeFloorDataSinkBlocksWritesBelowTwoGibHeadroom() {
        var writtenBytes = 0
        val delegate = object : DataSink {
            override fun open(dataSpec: DataSpec) {}
            override fun write(buffer: ByteArray, offset: Int, length: Int) { writtenBytes += length }
            override fun close() {}
        }
        val spec = DataSpec(Uri.parse("https://mvod.itunes.apple.com/test.m3u8"))

        val blocked = FreeFloorDataSink(delegate) { false }
        blocked.open(spec)
        blocked.write(ByteArray(32), 0, 32)
        blocked.close()
        assertEquals(0, writtenBytes)

        val allowed = FreeFloorDataSink(delegate) { true }
        allowed.open(spec)
        allowed.write(ByteArray(32), 0, 32)
        allowed.close()
        assertEquals(32, writtenBytes)
    }

    @Test
    fun daily4AmClearComputesBoundarySchedulesJobAndClearsMissedMorning() {
        val zone = java.time.ZoneId.of("UTC")
        // Before 4:00 AM -> next clear is today 04:00, latest boundary is yesterday.
        val before4 = java.time.ZonedDateTime.of(2026, 12, 5, 3, 30, 0, 0, zone)
        assertEquals(java.time.ZonedDateTime.of(2026, 12, 5, 4, 0, 0, 0, zone), nextDailyClearAt4Am(before4))
        assertEquals(java.time.LocalDate.of(2026, 12, 4), latestDailyClearBoundary(before4))

        // At/after 4:00 AM -> next clear is tomorrow 04:00, latest boundary is today.
        val after4 = java.time.ZonedDateTime.of(2026, 12, 5, 4, 0, 0, 0, zone)
        assertEquals(java.time.ZonedDateTime.of(2026, 12, 6, 4, 0, 0, 0, zone), nextDailyClearAt4Am(after4))
        assertEquals(java.time.LocalDate.of(2026, 12, 5), latestDailyClearBoundary(after4))

        // onAppStart initializes boundary on first launch, then clears once the next 4:00 AM passes.
        context.getSharedPreferences("animated_artwork_maintenance", Context.MODE_PRIVATE).edit().clear().commit()
        val urlFile = File(context.cacheDir, ANIMATED_ARTWORK_URLS_FILE).apply { writeText("cached-row") }
        assertFalse(AnimatedArtworkDailyClear.onAppStart(context, before4))
        assertTrue(urlFile.exists())

        assertTrue(AnimatedArtworkDailyClear.onAppStart(context, after4))
        assertFalse("Missed 4:00 AM clear must wipe animated cover cache", urlFile.exists())
        // Repeat on same day after 4:00 AM does not re-clear.
        urlFile.writeText("fresh-row")
        assertFalse(AnimatedArtworkDailyClear.onAppStart(context, after4.plusHours(2)))
        assertTrue(urlFile.exists())
    }
}
