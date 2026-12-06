package com.musicglass.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Density
import com.musicglass.data.EpisodeProgressRecord
import com.musicglass.data.EpisodeProgressRepository
import com.musicglass.data.Scopes
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Wave B4: UI-18, UI-09, T5.1 and T5.2. Every test here is offscreen or pure; no window opens and no provider is
 * contacted (the repository tests inject a fake provider and a fake decoder).
 */
class WaveBLivingAndAnimatedTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    @get:Rule val folder = TemporaryFolder()

    // --- UI-18 -----------------------------------------------------------------------------------------------

    @Test fun visualizerStripReadsLevelsOnlyInDrawAcrossFiftyUpdates() = withOffscreenUi { ui ->
        val levels = mutableStateOf(FloatArray(24), neverEqualPolicy())
        var compositions = 0
        RecompositionProbes.listener = { region -> if (region == "visualizer") compositions++ }
        val scene = ImageComposeScene(800, 200, Density(1f), ui) {
            RiffTheme(true) { VisualizerBars(levels, still = false) }
        }
        try {
            fun render() {
                Snapshot.sendApplyNotifications()
                scene.render(System.nanoTime()).close()
            }
            render()
            val before = compositions
            repeat(50) { frame ->
                val values = levels.value
                for (band in values.indices) values[band] = ((frame + band) % 24) / 24f
                levels.value = values
                render()
            }
            assertEquals(before, compositions, "50 level updates must redraw without recomposing the strip")
        } finally {
            RecompositionProbes.listener = null
            scene.close()
        }
    }

    // --- UI-09 / UI-10 ----------------------------------------------------------------------------------------

    @Test fun equalMeshContentsShareOneCrossfadeIdentity() {
        val first = IntArray(36) { index -> 0xFF000000.toInt() or (index * 7) }
        val second = IntArray(36) { index -> 0xFF000000.toInt() or (index * 7) }
        assertEquals(shellArtworkKey("queue:1", first), shellArtworkKey("queue:1", second))
        assertEquals(shellArtworkKey("queue:1", first).hashCode(), shellArtworkKey("queue:1", second).hashCode())
        assertNotEquals(shellArtworkKey("queue:1", first), shellArtworkKey("queue:2", second))
        val changed = first.copyOf().also { it[0] = it[0] xor 0x00FF00 }
        assertNotEquals(shellArtworkKey("queue:1", first), shellArtworkKey("queue:1", changed))
    }

    @Test fun glowDriftIsQuantizedToOneSecondTicks() {
        val from = LivingGlow(plumGlow, 1f, plumGlow)
        val to = LivingGlow(violetStormGlow, 1f, violetStormGlow)
        assertEquals(glowDriftSample(from, to, 300_100), glowDriftSample(from, to, 300_999), "sub-second drift must not move")
        assertNotEquals(glowDriftSample(from, to, 300_999), glowDriftSample(from, to, 310_000))
        val arrived = glowDriftSample(from, to, 600_000)
        assertEquals(to.source, arrived.source)
        assertTrue(kotlin.math.abs(arrived.palette.accent.red - to.palette.accent.red) < 0.02f)
    }

    // --- T5.1 -------------------------------------------------------------------------------------------------

    @Test fun livingMeshCompilesOrHasARadialFallback() {
        val effect = LivingMeshShaderFactory.effect()
        assertNotNull(effect, "Skia's SkSL runtime effect must compile on Windows")
        assertNotNull(LivingMeshRenderer.create(effect), "the compiled effect must build a renderer")
        val anchors = quadrantAnchors(IntArray(36) { 0xFF336699.toInt() }, 6)
        assertEquals(4, anchors.size)
        assertTrue(anchors.all { (it ushr 24) == 0xFF })
        assertNotNull(LivingFallbackPainter())
    }

    @Test fun livingBackdropSchedulesZeroFramesWhenItCannotBeSeen() {
        assertTrue(livingBackdropShouldRun(true, false, false, true))
        assertTrue(livingBackdropShouldRun(true, false, false, true, .5f))
        assertFalse(livingBackdropShouldRun(false, false, false, true), "disabled")
        assertFalse(livingBackdropShouldRun(true, true, false, true), "reduced motion")
        assertFalse(livingBackdropShouldRun(true, false, true, true), "minimised")
        assertFalse(livingBackdropShouldRun(true, false, false, false), "paused")
        assertFalse(livingBackdropShouldRun(true, false, false, true, .99f), "covered by an animated cover")
        assertFalse(livingBackdropShouldRun(true, false, false, true, 1f))
    }

    @Test fun visualizerTapAndVisualizerAreReferenceCounted() {
        val tap = DesktopVisualizerTap()
        tap.acquire()
        assertTrue(tap.active)
        assertEquals(1, tap.readerCount)
        tap.acquire()
        tap.release()
        assertTrue(tap.active, "the visualizer's hold is still open")
        tap.release()
        assertFalse(tap.active)

        val frames = java.util.concurrent.CopyOnWriteArrayList<AudioEvent.VisualizerFrame>()
        DesktopVisualizer(frames::add).use { visualizer ->
            visualizer.acquire()
            assertTrue(visualizer.tap.active, "an external pulse reader keeps the ring alive")
            visualizer.configure(AudioCommand.SetVisualizer(1, 1, true))
            assertTrue(visualizer.tap.active)
            visualizer.configure(AudioCommand.SetVisualizer(2, 2, false))
            assertTrue(visualizer.tap.active, "the external reader is not clobbered by the visualizer stopping")
            visualizer.release()
            assertFalse(visualizer.tap.active)
        }
    }

    @Test fun bassPulseFollowsLowFrequencyEnergyAndRejectsTreble() {
        val bass = BassPulseReader()
        val treble = BassPulseReader()
        val bassWave = FloatArray(1024) { i -> (sin(2 * PI * 100 * (i / 48_000.0)) * .8).toFloat() }
        val trebleWave = FloatArray(1024) { i -> (sin(2 * PI * 5_000 * (i / 48_000.0)) * .8).toFloat() }
        repeat(20) {
            bass.process(bassWave, 48_000)
            treble.process(trebleWave, 48_000)
        }
        assertTrue(bass.value > .5f, "100 Hz is inside the 45–160 Hz pulse: ${bass.value}")
        assertTrue(treble.value < bass.value * .5f, "5 kHz is outside it: ${treble.value} vs ${bass.value}")
        assertEquals(0f, bassBandRms(FloatArray(24)))
        val lowBands = FloatArray(24).also { it[0] = 1f; it[1] = 1f }
        val highBands = FloatArray(24).also { it[20] = 1f; it[21] = 1f }
        assertTrue(bassBandRms(lowBands) > bassBandRms(highBands))
        val smoother = SpectralPulseSmoother()
        repeat(20) { smoother.process(lowBands) }
        assertTrue(smoother.value > .5f)
    }

    private fun contextOf(host: DesktopHost): HostContext =
        DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext

    @Test fun livingBackdropAndEpisodeProgressRoundTripThroughPortableBackup() {
        val root = folder.newFolder()
        val host = hosts.create(File(root, "first"), enableDataLayer = true)
        host.awaitIdle().get(60, TimeUnit.SECONDS)
        host.dispatch(DesktopCommand.SetLivingBackdrop(false))
        host.awaitIdle().get(60, TimeUnit.SECONDS)
        val context = contextOf(host)
        val store = checkNotNull(context.library?.store) { "the first host's library" }
        val progress = EpisodeProgressRecord(
            scope = Scopes.GUEST,
            episodeId = "episode-1",
            showId = "show-1",
            positionMs = 120_000L,
            durationMs = 3_600_000L,
            completed = false,
            updatedMs = 1_700_000_000_000L,
        )
        EpisodeProgressRepository(store).save(progress)

        val records = context.backupExportDeviceRecords()
        assertTrue(records.any { it.type == "episode_progress" && it.value["episode"]?.jsonPrimitive?.content == "episode-1" })
        assertTrue(records.any {
            it.type == "setting" &&
                it.value["k"]?.jsonPrimitive?.content == LIVING_BACKDROP_BACKUP_SETTING &&
                it.value["v"]?.jsonPrimitive?.booleanOrNull == false
        })
        assertTrue(records.none { it.value.toString().contains("animatedCovers") }, "animated covers never travel")

        val second = hosts.create(File(root, "second"), enableDataLayer = true)
        second.awaitIdle().get(60, TimeUnit.SECONDS)
        val secondContext = contextOf(second)
        secondContext.applyBackupDeviceRecords(records)
        assertFalse(second.snapshot.livingBackdrop, "the living backdrop setting round-trips")
        val restored = EpisodeProgressRepository(checkNotNull(secondContext.library?.store)).get(Scopes.GUEST, "episode-1")
        assertEquals(progress, restored, "episode progress round-trips")

        val settings = DesktopSettings(livingBackdrop = false, animatedCovers = true, animatedCoversWifiOnly = true)
        val fileRoundTrip = DesktopSettings.fromJson(settings.toJson())
        assertFalse(fileRoundTrip.livingBackdrop)
        assertTrue(fileRoundTrip.animatedCovers)
        assertTrue(fileRoundTrip.animatedCoversWifiOnly)
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    // --- T5.2 -------------------------------------------------------------------------------------------------

    @Test fun animatedArtworkRedirectAllowlistRejectsForeignHosts() {
        assertTrue(isAllowedAnimatedArtworkHost("music.apple.com"))
        assertTrue(isAllowedAnimatedArtworkHost("amp-api.music.apple.com"))
        assertTrue(isAllowedAnimatedArtworkHost("a1.mzstatic.com"))
        assertTrue(isAllowedAnimatedArtworkHost("resources.tidal.com"))
        assertFalse(isAllowedAnimatedArtworkHost("evil.example"))
        assertFalse(isAllowedAnimatedArtworkHost("apple.com.evil.example"))
        assertFalse(isAllowedAnimatedArtworkHost(""))
        assertTrue(isAllowedAnimatedArtworkUrl("https://resources.tidal.com/videos/a/b/1280x1280.mp4"))
        assertFalse(isAllowedAnimatedArtworkUrl("https://evil.example/videos/a.mp4"))
        assertFalse(isAllowedAnimatedArtworkUrl("http://music.apple.com/v1/catalog"))
        assertFalse(isAllowedAnimatedArtworkUrl("https://user:pass@music.apple.com/v1/catalog"))

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/ok") { exchange ->
            val body = "ok".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/loop") { exchange ->
            exchange.responseHeaders.add("Location", "http://evil.example/steal")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.start()
        try {
            val http = AnimatedArtworkHttp(allowLoopbackForTests = true)
            val port = server.address.port
            assertEquals("ok", runBlocking { http.getText("http://127.0.0.1:$port/ok") })
            assertNull(runBlocking { http.getText("http://127.0.0.1:$port/loop") }, "a foreign redirect is refused")
        } finally {
            server.stop(0)
        }
    }

    @Test fun animatedCacheEvictsLeastRecentlyUsedAtItsBudget() {
        assertEquals("animated-artwork-v1", ANIMATED_ARTWORK_DIR)
        assertEquals("animated-artwork-urls-v1.tsv", ANIMATED_ARTWORK_URLS_FILE)
        assertEquals(150L * 1024 * 1024, ANIMATED_ARTWORK_MAX_BYTES)
        assertEquals(2L * 1024 * 1024 * 1024, ANIMATED_ARTWORK_KEEP_FREE_BYTES)
        var now = 1_000L
        val root = folder.newFolder()
        val cache = AnimatedArtworkCache(
            root = root,
            maxBytes = 1_000L,
            keepFreeBytes = 0L,
            freeBytes = { 1_000_000_000L },
            clock = { now },
        )
        fun cover(id: String) = AnimatedCover(
            videoId = id,
            source = AnimatedCoverSource.Tidal,
            primaryUrl = "https://resources.tidal.com/videos/$id/1280x1280.mp4",
            mimeType = ANIMATED_MIME_MP4,
        )
        fun store(id: String): AnimatedCover {
            now += 1_000L
            val value = cover(id)
            val file = File(cache.mediaDir().apply { mkdirs() }, "$id.media").apply { writeBytes(ByteArray(400)) }
            cache.registerMedia(value, file)
            return value
        }
        val first = store("a")
        store("b")
        store("c")
        assertEquals(2, cache.index.rowCount(), "the oldest row is evicted with its media")
        assertNull(cache.mediaFor(first.videoId))
        assertTrue(cache.mediaDir().listFiles()!!.sumOf { it.length() } <= 1_000L)
        assertEquals(0L, AnimatedArtworkCache(folder.newFolder(), maxBytes = 1_000L, keepFreeBytes = 100L,
            freeBytes = { 50L }, clock = { now }).let { it.register(cover("d")); it.mediaFor("d")?.length() ?: 0L },
            "the 2 GiB-style free-space floor refuses media writes")
    }

    @Test fun animatedCachePrunesAtFourLocalTime() {
        val beforeFour = ZonedDateTime.of(2026, 12, 7, 3, 59, 0, 0, ZoneId.systemDefault())
        assertEquals(LocalDate.of(2026, 12, 6), latestDailyClearBoundary(beforeFour))
        val afterFour = beforeFour.plusMinutes(2)
        assertEquals(LocalDate.of(2026, 12, 7), latestDailyClearBoundary(afterFour))
        assertEquals(4, nextDailyClearAt4Am(beforeFour).hour)
        assertEquals(LocalDate.of(2026, 12, 8), nextDailyClearAt4Am(afterFour).toLocalDate())

        val root = folder.newFolder()
        val cache = AnimatedArtworkCache(root = root, maxBytes = 10_000L, keepFreeBytes = 0L,
            freeBytes = { 1_000_000_000L }, clock = { 1_000L })
        assertFalse(cache.pruneIfDue(ZonedDateTime.of(2026, 12, 6, 5, 0, 0, 0, ZoneId.systemDefault())),
            "the first run records the boundary without clearing")
        val media = File(cache.mediaDir().apply { mkdirs() }, "x.media").apply { writeBytes(ByteArray(10)) }
        assertFalse(cache.pruneIfDue(beforeFour), "the same 04:00 boundary does not clear twice")
        assertTrue(media.isFile)
        assertTrue(cache.pruneIfDue(afterFour), "the next 04:00 boundary clears")
        assertFalse(media.isFile)
    }

    private fun animatedTrack() = FixtureTracks.all.first().copy(
        id = "youtube:abcdefghijk",
        title = "Night Drive",
        artist = "Chromatics",
        album = "Night Drive",
    )

    private object AvailableDecoder : DesktopVideoFrameDecoder {
        override val available: Boolean get() = true
        override fun open(
            source: String,
            maxSize: Int,
            maxFps: Int,
            onFrame: (ImageBitmap) -> Unit,
            onEnded: () -> Unit,
            onError: (Throwable) -> Unit,
        ): DesktopVideoFrameSession? = null
    }

    @Test fun animatedRepositoryDebouncesSettlesAndReplaysOfflineFromDisk() = runBlocking {
        val cache = AnimatedArtworkCache(root = folder.newFolder(), maxBytes = 150L * 1024 * 1024,
            keepFreeBytes = 0L, freeBytes = { 1_000_000_000L })
        val cover = AnimatedCover(
            videoId = "abcdefghijk",
            source = AnimatedCoverSource.AppleMusic,
            primaryUrl = "https://a1.mzstatic.com/us/r1000/cover.m3u8",
            mimeType = ANIMATED_MIME_HLS,
        )
        var lookups = 0
        val provider = object : AnimatedArtworkProvider {
            override suspend fun lookup(videoId: String, title: String, artist: String, album: String?): AnimatedCover {
                lookups++
                return cover
            }
        }
        fun repository(online: Boolean) = AnimatedArtworkRepository(
            cache = cache,
            providers = listOf(provider),
            videoDecoder = { AvailableDecoder },
            online = { online },
            unmetered = { true },
            dataSaver = { false },
            downloadMedia = { _, _ -> false },
        )
        val track = animatedTrack()
        val early = launch(start = CoroutineStart.DEFAULT) { repository(true).observe(track, true, false).collect {} }
        delay(100L)
        early.cancelAndJoin()
        assertEquals(0, lookups, "a skip before the 350 ms settle makes no provider request")

        val found = withTimeout(5_000L) { repository(true).observe(track, true, false).first() }
        assertEquals(cover, found)
        assertEquals(1, lookups)

        // Re-register the row with media, then go offline: the cached cover must replay with no provider call.
        val media = File(cache.mediaDir().apply { mkdirs() }, "cover.media").apply { writeBytes(ByteArray(64)) }
        cache.registerMedia(cover, media)
        assertTrue(cache.hasCachedBytes(cover.primaryUrl))
        val offline = withTimeout(1_000L) {
            AnimatedArtworkRepository(
                cache = cache,
                providers = listOf(provider),
                videoDecoder = { AvailableDecoder },
                online = { false },
                downloadMedia = { _, _ -> false },
            ).observe(track, true, false).first()
        }
        assertEquals(cover, offline)
        assertEquals(1, lookups, "offline replay must not search again")
    }

    @Test fun portableBackupExcludesAnimatedCovers() {
        val host = hosts.create(folder.newFolder(), enableDataLayer = true)
        host.awaitIdle().get(60, TimeUnit.SECONDS)
        host.dispatch(DesktopCommand.SetAnimatedCovers(false))
        host.dispatch(DesktopCommand.SetAnimatedCoversWifiOnly(true))
        host.awaitIdle().get(60, TimeUnit.SECONDS)
        assertEquals(false, host.snapshot.animatedCovers)
        assertEquals(true, host.snapshot.animatedCoversWifiOnly)
        val records = contextOf(host).backupExportDeviceRecords()
        assertTrue(records.none { record ->
            record.value.toString().contains("animatedCovers", ignoreCase = true) ||
                record.value.toString().contains("animated_covers", ignoreCase = true)
        }, "animated-cover toggles must never enter a portable backup")
        // The durable settings file still carries them for this PC.
        val json = DesktopSettings.from(host.snapshot).toJson().toString()
        assertTrue(json.contains("animatedCovers"))
        assertTrue(json.contains("animatedCoversWifiOnly"))
    }
}
