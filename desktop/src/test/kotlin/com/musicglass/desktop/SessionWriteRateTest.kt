package com.musicglass.desktop

import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * PLAN.md Task 2.13: playback no longer rewrites the whole queue. The queue checkpoint is written when the queue or a
 * setting changes; the playing tick writes only the small position row, at most every position interval.
 *
 * The test audio runs about 10 times faster than real time, so the rig shortens the timing by about the same factor:
 * a 100 ms tick stands for the 1 s tick, and a 400 ms interval for about 4 s of playback. 6 s of the rig is about 60 ticks.
 */
class SessionWriteRateTest {
    private class Rig(entries: Int, timing: SessionTiming) : AutoCloseable {
        val bridge = DesktopAudioBridge(runtimeFactory = { emit ->
            DesktopAudioRuntime(emit, { TestPcmOutput() }, PcmDecoderFactory { source -> TestDecoderFactory.open(source) })
        })
        val tracks = FixtureTracks.all
        val queue = List(entries) { QueueEntry("q$it", tracks[it % tracks.size]) }
        val directory = kotlin.io.path.createTempDirectory("riff-session-rate-").toFile()
        val host = DesktopHost(audioBridge = bridge, directory = directory,
            initialState = HostSnapshot(currentTrack = queue[0].song, currentEntryId = "q0", queueEntries = queue),
            describeSource = { key, _ -> DurableAudioSource.Provider(key) }, enableDataLayer = false, searchProvider = { emptyList() },
            sessionTiming = timing)
        fun await(what: String, condition: () -> Boolean) {
            val deadline = System.nanoTime() + 30_000_000_000
            while (!condition()) { check(System.nanoTime() < deadline) { "timed out waiting for $what" }; Thread.sleep(5) }
        }
        fun anchor() = checkNotNull(bridge.clockAnchor.value)
        fun repository() = checkNotNull(host.sessionRepository)
        fun start() {
            await("the host to start") { host.snapshot.initialized && !host.snapshot.busy }
            host.dispatch(DesktopCommand.SetPlaying(true))
            await("q0 to play") { bridge.clockAnchor.value?.currentEntryId == "q0" && host.snapshot.isPlaying && !host.snapshot.busy && anchor().contentPositionMs > 300 }
            host.awaitIdle().get(20, java.util.concurrent.TimeUnit.SECONDS)
        }
        /** What a new process would restore from the same directory now. */
        fun restoredNow(): JsonObject = DesktopSessionRepository(directory).use { checkNotNull(it.load()) }
        override fun close() { host.close(); directory.deleteRecursively() }
    }

    @Test
    fun sixtySecondsOfPlaybackWithALongQueueNeverWritesTheQueue() = Rig(5_000, SessionTiming(tickMs = 100, positionIntervalMs = 400)).use { rig ->
        rig.start()
        val queueWrites = rig.repository().queueWrites.get(); val positionWrites = rig.repository().positionWrites.get()
        assertTrue(queueWrites >= 1, "the queue was never saved")
        Thread.sleep(6_000)
        assertTrue(rig.host.snapshot.isPlaying)
        assertEquals(queueWrites, rig.repository().queueWrites.get(), "playback rewrote the 5,000-entry queue")
        val positions = rig.repository().positionWrites.get() - positionWrites
        assertTrue(positions in 5..(6_000 / 350 + 2), "$positions position writes in 6 s at one per 400 ms, written from the tick 50 ms early")
        val restored = rig.restoredNow()
        assertEquals(5_000, restored.getValue("queue").jsonArray.size)
        assertEquals("q0", restored.getValue("current").jsonPrimitive.content)
    }

    @Test
    fun aProcessDeathRestoresWithinFiveSecondsOfThePosition() = Rig(50, SessionTiming(tickMs = 50, positionIntervalMs = 250)).use { rig ->
        rig.start()
        repeat(12) {
            Thread.sleep(250 + it * 37L)
            // Bracket the durable read: the 10x player keeps advancing while opening/reading SQLite. The saved
            // position belongs to some instant in this window, not to the later time when deserialization finishes.
            val heardBeforeRead = rig.anchor().contentPositionMs
            val restored = rig.restoredNow()
            val heard = rig.anchor().contentPositionMs
            val saved = restored.getValue("position").jsonPrimitive.long
            assertEquals("q0", restored.getValue("current").jsonPrimitive.content)
            // The interval is 250 ms of the rig, about 2.5 s of content at its 10x speed. The rest of the 5 s allows for
            // scheduling delay on a loaded machine, which the 10x speed magnifies tenfold.
            assertTrue(saved <= heard && heardBeforeRead - saved <= 5_000, "restored $saved ms with $heardBeforeRead..$heard ms heard across the durable read")
        }
    }

    @Test
    fun pauseTrackChangeAndExitWriteThePositionAtOnce() = Rig(5, SessionTiming(tickMs = 60_000, positionIntervalMs = 60_000)).use { rig ->
        rig.start()
        val queueWrites = rig.repository().queueWrites.get()
        rig.host.dispatch(DesktopCommand.SetPlaying(false))
        rig.await("the pause") { !rig.host.snapshot.isPlaying }
        rig.host.awaitIdle().get(20, java.util.concurrent.TimeUnit.SECONDS)
        rig.await("the paused position to be saved") { rig.restoredNow().getValue("position").jsonPrimitive.long == rig.host.liveSnapshot.playbackPositionMs }
        assertTrue(rig.host.liveSnapshot.playbackPositionMs > 300)
        rig.host.dispatch(DesktopCommand.PlayQueueEntry("q2", rig.host.snapshot.queueRevision))
        rig.await("q2 to play") { rig.bridge.clockAnchor.value?.currentEntryId == "q2" && rig.host.snapshot.currentEntryId == "q2" && !rig.host.snapshot.busy }
        rig.await("the track change to be saved") { rig.restoredNow().getValue("current").jsonPrimitive.content == "q2" }
        assertEquals(queueWrites, rig.repository().queueWrites.get(), "a pause or a pick rewrote the queue")
        rig.await("q2 to advance") { rig.anchor().contentPositionMs > 2_000 }
        rig.host.close()
        val restored = rig.restoredNow()
        assertEquals("q2", restored.getValue("current").jsonPrimitive.content)
        assertTrue(restored.getValue("position").jsonPrimitive.long > 2_000, "exit did not save the position: $restored")
    }

    /**
     * The exit save holds the position the engine stopped at, not the clock's last anchor. Nothing saves after Quit,
     * so an anchor still queued behind it can't correct the file later. Five rounds, as the gap is one anchor interval.
     */
    @Test
    fun exitSavesWhereTheEngineStopped() = repeat(5) { round ->
        Rig(3, SessionTiming(tickMs = 60_000, positionIntervalMs = 60_000)).use { rig ->
            rig.start()
            rig.await("q0 to pass 1 s") { rig.anchor().contentPositionMs > 1_000 }
            rig.host.close()
            val stopped = rig.host.snapshot.playbackPositionMs
            assertTrue(stopped > 1_000, "round $round: the stop result carries the position ($stopped)")
            assertEquals(stopped, rig.restoredNow().getValue("position").jsonPrimitive.long, "round $round: the exit save holds the engine's stop position")
        }
    }

    @Test
    fun aSettingChangeStillWritesTheCheckpoint() = Rig(5, SessionTiming(tickMs = 100, positionIntervalMs = 400)).use { rig ->
        rig.start()
        val queueWrites = rig.repository().queueWrites.get()
        rig.host.dispatch(DesktopCommand.SetVolume(0.25f))
        rig.host.awaitIdle().get(20, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(queueWrites + 1, rig.repository().queueWrites.get())
        assertEquals(0.25f, rig.restoredNow().getValue("volume").jsonPrimitive.float)
        rig.host.dispatch(DesktopCommand.RemoveQueueEntry("q4"))
        rig.host.awaitIdle().get(20, java.util.concurrent.TimeUnit.SECONDS)
        rig.await("the edit to be saved") { rig.restoredNow().getValue("queue").jsonArray.size == 4 }
    }

    @Test
    fun thePositionRowIsLaidOverOnlyItsOwnRevisionAndOldSessionsStillLoad() {
        val directory = kotlin.io.path.createTempDirectory("riff-session-row-").toFile()
        try {
            fun checkpoint(revision: Long) = buildJsonObject { put("schema", 1); put("revision", revision); put("current", "a"); put("position", 100L); put("secondary", JsonNull); put("secondaryPosition", 0L) }
            DesktopSessionRepository(directory).use { repo ->
                repo.saveQueue(1, checkpoint(1))
                assertEquals(100L, repo.load()!!.getValue("position").jsonPrimitive.long, "a session with no position row")
                repo.savePosition(1, "b", 9_000, "c", 40)
                val laid = repo.load()!!
                assertEquals("b", laid.getValue("current").jsonPrimitive.content); assertEquals(9_000L, laid.getValue("position").jsonPrimitive.long)
                assertEquals("c", laid.getValue("secondary").jsonPrimitive.content); assertEquals(40L, laid.getValue("secondaryPosition").jsonPrimitive.long)
                repo.savePosition(0, "stale", 1, null, 0)
                assertEquals("b", repo.load()!!.getValue("current").jsonPrimitive.content, "a position for an older revision was kept")
                repo.saveQueue(2, checkpoint(2))
                assertEquals("a", repo.load()!!.getValue("current").jsonPrimitive.content, "a newer checkpoint kept an older position row")
                repo.savePosition(2, "b", 9_000, null, 0)
                repo.saveQueue(2, checkpoint(2))
                assertEquals("a", repo.load()!!.getValue("current").jsonPrimitive.content, "a checkpoint of the same revision kept the older position row")
                assertEquals(3, repo.queueWrites.get().toInt()); assertEquals(2, repo.positionWrites.get().toInt())
            }
            DesktopSessionRepository(directory).use { repo -> assertEquals(100L, repo.load()!!.getValue("position").jsonPrimitive.long) }
        } finally { directory.deleteRecursively() }
    }
}
