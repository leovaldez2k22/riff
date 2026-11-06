package com.musicglass.desktop

import kotlinx.coroutines.*
import kotlin.test.*

/** PLAN.md Task 3.1: clock anchors move [DesktopHost.clock] and leave [DesktopHost.state] alone within a track. */
class PlaybackClockTest {
    private class Rig : AutoCloseable {
        val bridge = DesktopAudioBridge(runtimeFactory = { emit ->
            DesktopAudioRuntime(emit, { TestPcmOutput() }, PcmDecoderFactory { source -> TestDecoderFactory.open(source) })
        })
        val queue = FixtureTracks.all.mapIndexed { i, song -> QueueEntry("q$i", song) }
        val directory = kotlin.io.path.createTempDirectory("riff-clock-").toFile()
        val host = DesktopHost(audioBridge = bridge, directory = directory,
            initialState = HostSnapshot(currentTrack = queue[0].song, currentEntryId = "q0", queueEntries = queue),
            describeSource = { key, _ -> DurableAudioSource.Provider(key) }, enableDataLayer = false, searchProvider = { emptyList() })
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        @Volatile var snapshots = 0
        @Volatile var clocks = 0
        init {
            scope.launch { host.state.collect { snapshots++ } }
            scope.launch { host.clock.collect { clocks++ } }
        }
        fun await(what: String, condition: () -> Boolean) {
            val deadline = System.nanoTime() + 30_000_000_000
            while (!condition()) { check(System.nanoTime() < deadline) { "timed out waiting for $what" }; Thread.sleep(2) }
        }
        fun idle() = host.awaitIdle().get(20, java.util.concurrent.TimeUnit.SECONDS)
        fun start() {
            await("the host to start") { host.snapshot.initialized && !host.snapshot.busy }
            host.dispatch(DesktopCommand.SetPlaying(true))
            await("q0 to play") { bridge.clockAnchor.value?.currentEntryId == "q0" && host.snapshot.isPlaying && !host.snapshot.busy && host.clock.value.positionMs > 300 }
            Thread.sleep(300); idle()
        }
        /** Waits for [count] new anchors and returns how many the host has applied to its clock meanwhile. */
        fun anchors(count: Int) {
            var seen = 0; var last: Any? = null
            await("$count clock anchors") { val anchor = bridge.clockAnchor.value; if (anchor != null && anchor !== last) { last = anchor; seen++ }; seen >= count }
            idle()
        }
        override fun close() { scope.cancel(); host.close(); directory.deleteRecursively() }
    }

    @Test
    fun aHundredAnchorsInOneTrackPublishNoSnapshotButMoveTheClock() = Rig().use { rig ->
        rig.start()
        val snapshots = rig.snapshots; val clocks = rig.clocks; val state = rig.host.snapshot
        val before = rig.host.clock.value
        rig.anchors(100)
        assertEquals("q0", rig.host.clock.value.entryId)
        assertEquals(snapshots, rig.snapshots, "clock anchors published snapshots")
        assertSame(state, rig.host.snapshot)
        assertTrue(rig.clocks - clocks >= 50, "only ${rig.clocks - clocks} clock updates for 100 anchors")
        val after = rig.host.clock.value
        assertTrue(after.playing && after.positionMs > before.positionMs + 3_000, "the clock did not move: $before -> $after")
        assertTrue(rig.host.liveSnapshot.playbackPositionMs >= after.positionMs, "the live snapshot is behind the clock")
        val now = System.nanoTime(); assertTrue(after.positionAt(now) >= after.positionMs)
    }

    @Test
    fun theHostsOwnChangesMoveTheClockAndCommandsSeeItsPosition() = Rig().use { rig ->
        rig.start()
        rig.anchors(20)
        // A command reads the clock's position, not the stale checkpoint: past 3 s, Previous restarts the track.
        assertTrue(rig.host.clock.value.positionMs > 3_000)
        rig.host.dispatch(DesktopCommand.PreviousTrack); rig.idle()
        rig.await("the restart") { rig.host.clock.value.let { it.entryId == "q0" && it.positionMs < 2_000 } && !rig.host.snapshot.busy }
        // A seek moves the clock at once, before any anchor.
        rig.host.dispatch(DesktopCommand.SeekTo(60_000)); rig.idle()
        assertTrue(rig.host.clock.value.positionMs >= 60_000, "${rig.host.clock.value}")
        rig.await("the seek to play on") { !rig.host.snapshot.busy && rig.host.clock.value.positionMs > 61_000 }
        // A pause stops the clock; a pick moves it to the new entry.
        rig.host.dispatch(DesktopCommand.SetPlaying(false))
        rig.await("the pause") { !rig.host.snapshot.isPlaying && !rig.host.clock.value.playing }
        val paused = rig.host.clock.value; Thread.sleep(100)
        assertEquals(paused.positionAt(System.nanoTime()), paused.positionMs)
        rig.host.dispatch(DesktopCommand.PlayQueueEntry("q2", rig.host.snapshot.queueRevision))
        rig.await("q2 on the clock") { rig.host.clock.value.entryId == "q2" && rig.host.snapshot.currentEntryId == "q2" }
    }

    @Test
    fun positionAtHoldsWhilePausedAndMovesAtTheRate() {
        val clock = PlaybackClock(epoch = 1, entryId = "e", positionMs = 1_000, anchorNanos = 5_000_000_000, rate = 1.5f, playing = true)
        assertEquals(1_000, clock.positionAt(5_000_000_000)); assertEquals(1_000, clock.positionAt(4_000_000_000))
        assertEquals(2_500, clock.positionAt(6_000_000_000))
        assertEquals(1_000, clock.copy(playing = false).positionAt(9_000_000_000))
        val snapshot = HostSnapshot(currentEntryId = "e", playbackPositionMs = 10)
        assertEquals(1_000, snapshot.withClock(clock).playbackPositionMs)
        assertEquals(10, snapshot.withClock(clock.copy(entryId = "other")).playbackPositionMs)
    }
}

/** PLAN.md Task 3.2: the UI reads time from the clock. No file with a composable reads the snapshot's position checkpoint. */
class PlaybackPositionReadersTest {
    @Test
    fun noComposableFileReadsTheSnapshotPosition() {
        val root = listOf(java.io.File("src/main/kotlin"), java.io.File("desktop/src/main/kotlin")).first { it.isDirectory }
        val files = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val composables = files.filter { "@Composable" in it.readText() }
        assertTrue(composables.size > 10, "found only ${composables.size} composable files under ${root.absolutePath}")
        val readers = composables.filter { "playbackPositionMs" in it.readText() }.map { it.name }
        assertEquals(emptyList(), readers, "composable files reading HostSnapshot.playbackPositionMs instead of the clock")
    }
}

/** PLAN.md Task 3.3: the catalog is built by the host when its lists change, not per tick or recomposition. */
class CatalogStabilityTest {
    @Test
    fun aHundredClockTicksBuildTheCatalogAtMostOnce() {
        val bridge = DesktopAudioBridge(runtimeFactory = { emit -> DesktopAudioRuntime(emit, { TestPcmOutput() }, PcmDecoderFactory { source -> TestDecoderFactory.open(source) }) })
        val queue = FixtureTracks.all.mapIndexed { i, song -> QueueEntry("q$i", song) }
        val directory = kotlin.io.path.createTempDirectory("riff-catalog-").toFile()
        val host = DesktopHost(audioBridge = bridge, directory = directory,
            initialState = HostSnapshot(currentTrack = queue[0].song, currentEntryId = "q0", queueEntries = queue, libraryTracks = FixtureTracks.all),
            describeSource = { key, _ -> DurableAudioSource.Provider(key) }, enableDataLayer = false, searchProvider = { emptyList() })
        fun await(what: String, condition: () -> Boolean) { val deadline = System.nanoTime() + 30_000_000_000; while (!condition()) { check(System.nanoTime() < deadline) { "timed out waiting for $what" }; Thread.sleep(2) } }
        try {
            await("the catalog") { host.catalog.value.all.size == FixtureTracks.all.size && host.snapshot.initialized && !host.snapshot.busy }
            host.dispatch(DesktopCommand.SetPlaying(true))
            await("playback") { host.snapshot.isPlaying && !host.snapshot.busy && host.clock.value.positionMs > 300 }
            Thread.sleep(300); host.awaitIdle().get(20, java.util.concurrent.TimeUnit.SECONDS)
            val built = DesktopCatalog.constructed.get(); val catalog = host.catalog.value
            var seen = 0; var last: Any? = null
            await("100 clock anchors") { val anchor = bridge.clockAnchor.value; if (anchor != null && anchor !== last) { last = anchor; seen++ }; seen >= 100 }
            assertTrue(DesktopCatalog.constructed.get() - built <= 1, "${DesktopCatalog.constructed.get() - built} catalog builds over 100 ticks")
            assertSame(catalog, host.catalog.value)
            // A snapshot change that touches none of its lists doesn't rebuild it either.
            host.dispatch(DesktopCommand.SetVolume(0.5f)); host.awaitIdle().get(20, java.util.concurrent.TimeUnit.SECONDS); Thread.sleep(200)
            assertSame(catalog, host.catalog.value, "a volume change rebuilt the catalog")
        } finally { host.close(); directory.deleteRecursively() }
    }

    @Test
    fun artistsListTheirOwnAlbums() {
        val catalog = DesktopCatalog(FixtureTracks.all)
        assertTrue(catalog.artists.isNotEmpty())
        for (artist in catalog.artists) assertEquals(catalog.albums.filter { it.artist == artist.name }.map { it.id }, artist.albums, artist.name)
    }
}
