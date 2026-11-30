package com.musicglass.desktop

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.*

/**
 * PLAN.md Task 2.11, the user-visible fix: queue actions through the real host and an in-process engine on test
 * audio. An edit that keeps the current entry is a patch: no reload, no cancel, no output reset, the same epoch, and
 * the position keeps advancing. A pick is a select. Only the planner's reload cases still reload.
 */
class HostQueueEditTest {
    private class Rig(entries: Int = 5, audioExecutor: java.util.concurrent.Executor? = null, slowSource: String? = null) : AutoCloseable {
        val sent = CopyOnWriteArrayList<AudioCommand>()
        val outputs = CopyOnWriteArrayList<TestPcmOutput>()
        val bridge = DesktopAudioBridge(runtimeFactory = { emit ->
            DesktopAudioRuntime(emit, { TestPcmOutput().also { outputs += it } }, PcmDecoderFactory { source -> if (source == slowSource) Thread.sleep(400); TestDecoderFactory.open(source) }, tempo = { decoder, rate -> SkippingTempo(decoder, rate) }, routeMonitorFactory = IdleTestOutputMonitor)
        }, onCommand = { sent += it })
        val tracks = FixtureTracks.all
        val queue = List(entries) { QueueEntry("q$it", tracks[it % tracks.size]) }
        val directory = kotlin.io.path.createTempDirectory("riff-host-queue-").toFile()
        val host = if (audioExecutor == null) DesktopHost(audioBridge = bridge, directory = directory,
            initialState = HostSnapshot(currentTrack = queue[0].song, currentEntryId = "q0", queueEntries = queue),
            describeSource = { key, _ -> DurableAudioSource.Provider(key) }, enableDataLayer = false, searchProvider = { emptyList() })
        else DesktopHost(audioBridge = bridge, directory = directory, audioExecutor = audioExecutor,
            initialState = HostSnapshot(currentTrack = queue[0].song, currentEntryId = "q0", queueEntries = queue),
            describeSource = { key, _ -> DurableAudioSource.Provider(key) }, enableDataLayer = false, searchProvider = { emptyList() })
        fun await(what: String, condition: () -> Boolean) {
            val deadline = System.nanoTime() + 20_000_000_000
            while (!condition()) {
                check(System.nanoTime() < deadline) { "timed out waiting for $what; anchor ${bridge.clockAnchor.value}; host ${host.snapshot.currentEntryId} busy ${host.snapshot.busy} playing ${host.snapshot.isPlaying}; sent ${sent.map { it.javaClass.simpleName }.takeLast(12)}" }
                Thread.sleep(5)
            }
        }
        // The lane may be held here, so this waits for the actor only.
        fun idle() { host.awaitActor().get(20, java.util.concurrent.TimeUnit.SECONDS) }
        fun anchor() = checkNotNull(bridge.clockAnchor.value)
        fun ids() = host.snapshot.queueEntries.map { it.queueId }
        fun count(type: Class<*>) = sent.count { type.isInstance(it) }
        fun playing(entry: String) {
            await("$entry to play") { anchor().currentEntryId == entry && host.snapshot.currentEntryId == entry && host.snapshot.isPlaying && !host.snapshot.busy }
        }
        fun start() {
            await("the queue to load") { count(AudioCommand.LoadQueue::class.java) == 1 && !host.snapshot.busy }
            host.dispatch(DesktopCommand.SetPlaying(true)); playing("q0")
            await("q0 to advance") { anchor().contentPositionMs > 300 }
        }
        /** Applies [command] and checks that playback went on untouched: the plan's patch contract, through the host. */
        fun patch(command: DesktopCommand, expected: (List<String>) -> List<String>?) {
            val before = ids(); val loads = count(AudioCommand.LoadQueue::class.java); val cancels = count(AudioCommand.CancelPendingOperation::class.java)
            val resets = outputs.sumOf { it.resetCount.get() }; val pauses = outputs.sumOf { o -> o.setPlayingCalls.count { !it } }
            val anchor = anchor(); val current = anchor.currentEntryId
            host.dispatch(command); idle()
            val wanted = expected(before)
            if (wanted != null) assertEquals(wanted, ids(), "$command") else assertEquals(before.toSet(), ids().toSet(), "$command")
            await("$command to reach the engine") { (sent.lastOrNull { it is AudioCommand.PatchQueue } as AudioCommand.PatchQueue?)?.entryIds == ids() || command is DesktopCommand.ToggleRepeat || command is DesktopCommand.SetCrossfadeEnabled || command is DesktopCommand.SetPlaybackSpeed }
            val later = anchor().contentPositionMs
            await("$command: the position to keep advancing") { anchor().contentPositionMs > later + 100 }
            assertEquals(loads, count(AudioCommand.LoadQueue::class.java), "$command reloaded the queue")
            assertEquals(cancels, count(AudioCommand.CancelPendingOperation::class.java), "$command cancelled an operation")
            assertEquals(resets, outputs.sumOf { it.resetCount.get() }, "$command reset the output")
            assertEquals(pauses, outputs.sumOf { o -> o.setPlayingCalls.count { !it } }, "$command paused the output")
            assertEquals(anchor.timelineEpoch, anchor().timelineEpoch, "$command started a new timeline")
            assertEquals(current, anchor().currentEntryId); assertEquals(current, host.snapshot.currentEntryId)
            assertFalse(host.snapshot.busy, "$command left the host busy"); assertTrue(host.snapshot.isPlaying)
            assertTrue(host.snapshot.notificationMessage in setOf(null, REMOVED_FROM_QUEUE), "no error notice; a removal's Undo notice is Feature 26")
        }
        /** Seeks near the end of the current entry and returns the entry that follows it. */
        fun playOn(): String {
            val current = anchor().currentEntryId
            host.dispatch(DesktopCommand.SeekTo(host.snapshot.currentTrack.durationMs - 1_500))
            await("$current to end") { anchor().currentEntryId != current && anchor().contentPositionMs > 200 }
            return checkNotNull(anchor().currentEntryId)
        }
        override fun close() { host.close(); directory.deleteRecursively() }
    }

    @Test
    fun editsThatKeepTheCurrentEntryArePatchesThroughTheHost() = Rig(6).use { rig ->
        rig.start()
        rig.patch(DesktopCommand.MoveQueueEntryToPosition("q4", 1)) { listOf("q0", "q4", "q1", "q2", "q3", "q5") }
        rig.patch(DesktopCommand.RemoveQueueEntry("q4")) { listOf("q0", "q1", "q2", "q3", "q5") }
        rig.patch(DesktopCommand.UndoQueueAction) { listOf("q0", "q4", "q1", "q2", "q3", "q5") }
        rig.patch(DesktopCommand.ReorderQueueByEntryId("q2", moveUp = true)) { listOf("q0", "q4", "q2", "q1", "q3", "q5") }
        rig.patch(DesktopCommand.RemoveQueueEntry("q3")) { listOf("q0", "q4", "q2", "q1", "q5") }
        rig.patch(DesktopCommand.ToggleRepeat) { it }
        rig.patch(DesktopCommand.SetCrossfadeEnabled(true)) { it }
        rig.patch(DesktopCommand.SetCrossfadeEnabled(false)) { it }
        // PLAN.md Task 2.12: speed is live too.
        rig.patch(DesktopCommand.SetPlaybackSpeed(1.5f)) { it }
        rig.await("the engine at 1.5x") { rig.anchor().playbackRate == 1.5f }
        rig.patch(DesktopCommand.SetPlaybackSpeed(1f)) { it }
        rig.await("the engine at 1x") { rig.anchor().playbackRate == 1f }
        // Shuffle keeps the current entry first and the same entries; the order is random.
        rig.patch(DesktopCommand.ToggleShuffle) { null }
        assertEquals("q0", rig.ids().first())
        rig.patch(DesktopCommand.ToggleShuffle) { listOf("q0", "q4", "q2", "q1", "q5") }
        assertEquals(1, rig.count(AudioCommand.LoadQueue::class.java))
        // The engine plays the host's order, not the one it was loaded with.
        assertEquals("q4", rig.playOn())
        assertEquals("q2", rig.playOn())
        assertEquals(1, rig.count(AudioCommand.LoadQueue::class.java))
    }

    @Test
    fun picksAndNextAreSelectsAndTheHostNeverShowsTheOldEntryAgain() = Rig(5).use { rig ->
        rig.start()
        fun pick(command: DesktopCommand, target: String) {
            val loads = rig.count(AudioCommand.LoadQueue::class.java); val selects = rig.count(AudioCommand.SelectEntry::class.java)
            val seen = CopyOnWriteArrayList<String?>()
            rig.host.dispatch(command); rig.idle()
            val deadline = System.nanoTime() + 20_000_000_000
            while (!(rig.anchor().currentEntryId == target && rig.anchor().contentPositionMs > 300 && rig.host.snapshot.isPlaying)) {
                check(System.nanoTime() < deadline) { "timed out picking $target; anchor ${rig.bridge.clockAnchor.value}" }
                seen += rig.host.snapshot.currentEntryId; Thread.sleep(2)
            }
            seen += rig.host.snapshot.currentEntryId
            assertEquals(listOf(target), seen.distinct(), "the host showed another entry after $command")
            assertEquals(loads, rig.count(AudioCommand.LoadQueue::class.java), "$command reloaded the queue")
            assertEquals(selects + 1, rig.count(AudioCommand.SelectEntry::class.java))
            // Once the engine has the pick, the host follows its anchors again.
            rig.await("the host to follow $target") { rig.host.snapshot.currentEntryId == target && rig.host.liveSnapshot.playbackPositionMs > 300 }
            assertTrue(rig.host.snapshot.notificationMessage in setOf(null, REMOVED_FROM_QUEUE), "no error notice; a removal's Undo notice is Feature 26")
        }
        pick(DesktopCommand.PlayQueueEntry("q3", rig.host.snapshot.queueRevision), "q3")
        pick(DesktopCommand.NextTrack, "q4")
        pick(DesktopCommand.PlayQueueEntry("q1", rig.host.snapshot.queueRevision), "q1")
        // A pick while paused starts playback, as a reload did.
        // PLAN.md Task 3.7: the engine's answer comes back through the audio lane, after the actor is idle.
        rig.host.dispatch(DesktopCommand.SetPlaying(false)); rig.await("the pause") { !rig.host.snapshot.isPlaying }
        pick(DesktopCommand.PlayQueueEntry("q2", rig.host.snapshot.queueRevision), "q2")
        // Removing the playing entry selects the first one, as before, without a reload.
        rig.patchless { rig.host.dispatch(DesktopCommand.RemoveQueueEntry("q2")) }
        rig.await("q0 to play") { rig.anchor().currentEntryId == "q0" && rig.host.snapshot.currentEntryId == "q0" && rig.anchor().contentPositionMs > 300 }
        assertEquals(listOf("q0", "q1", "q3", "q4"), rig.ids())
        assertEquals(1, rig.count(AudioCommand.LoadQueue::class.java))
        // Picking the entry that is playing restarts it, as the reload did: a select, so a new timeline.
        val epoch = rig.anchor().timelineEpoch; val selects = rig.count(AudioCommand.SelectEntry::class.java)
        rig.host.dispatch(DesktopCommand.PlayQueueEntry("q0", rig.host.snapshot.queueRevision)); rig.idle()
        rig.await("q0 to restart") { rig.anchor().timelineEpoch > epoch && rig.anchor().currentEntryId == "q0" }
        assertEquals(selects + 1, rig.count(AudioCommand.SelectEntry::class.java))
        assertTrue(rig.anchor().contentPositionMs < 2_000, "${rig.anchor()}")
        assertEquals(1, rig.count(AudioCommand.LoadQueue::class.java))
        // Playing a collection replaces the queue: a patch and a select, still no reload.
        rig.host.dispatch(DesktopCommand.PlayCollection(FixtureTracks.all.take(3), 1))
        rig.await("the collection to play") { rig.host.snapshot.queueEntries.size == 3 && rig.anchor().currentEntryId == rig.host.snapshot.queueEntries[1].queueId && rig.anchor().contentPositionMs > 300 }
        assertEquals(1, rig.count(AudioCommand.LoadQueue::class.java))
        assertTrue(rig.host.snapshot.notificationMessage in setOf(null, REMOVED_FROM_QUEUE), "no error notice; a removal's Undo notice is Feature 26")
    }

    @Test
    fun clearingTheQueueStillReloads() = Rig(2).use { rig ->
        rig.start()
        rig.ids().forEach { rig.host.dispatch(DesktopCommand.RemoveQueueEntry(it)) }
        rig.idle(); rig.await("the empty load") { !rig.host.snapshot.busy }
        assertEquals(2, rig.count(AudioCommand.LoadQueue::class.java))
        assertEquals(emptyList(), (rig.sent.last { it is AudioCommand.LoadQueue } as AudioCommand.LoadQueue).trackIds)
        assertFalse(rig.host.snapshot.isPlaying)
    }

    @Test
    fun anExtraPatchTaskCostsNothing() {
        // PLAN.md Task 3.7: the audio lane runs every task in order and drops none (before, it kept two and dropped the
        // oldest). Two edits queue two patch tasks; the first applies the newest queue, and the second finds nothing to do.
        val held = java.util.ArrayDeque<Runnable>()
        val operations = java.util.concurrent.Executor { synchronized(held) { held.add(it) } }
        fun runAll() { while (true) { val next = synchronized(held) { held.pollFirst() } ?: break; next.run() } }
        /** Runs the lane and the actor until neither has work left. */
        fun Rig.settle() { do { runAll(); idle() } while (synchronized(held) { held.isNotEmpty() }) }
        Rig(5, operations).use { rig ->
            rig.await("the load to be queued") { synchronized(held) { held.isNotEmpty() } }
            rig.settle(); rig.await("the load") { !rig.host.snapshot.busy }; rig.settle()
            rig.host.dispatch(DesktopCommand.MoveQueueEntryToPosition("q4", 1)); rig.idle()
            rig.host.dispatch(DesktopCommand.RemoveQueueEntry("q2")); rig.idle()
            assertEquals(2, synchronized(held) { held.size })
            rig.settle()
            val patch = rig.sent.last { it is AudioCommand.PatchQueue } as AudioCommand.PatchQueue
            assertEquals(listOf("q0", "q4", "q1", "q3"), patch.entryIds)
            assertEquals(rig.ids(), patch.entryIds)
            assertEquals(1, rig.sent.count { it is AudioCommand.PatchQueue }, "the first task applies the newest queue once; the second sends nothing")
            // A patch whose task runs while a seek is pending is skipped; the seek applies it when it completes.
            rig.host.dispatch(DesktopCommand.MoveQueueEntryToPosition("q3", 1)); rig.idle()
            rig.host.dispatch(DesktopCommand.SeekTo(1_000)); rig.idle()
            assertEquals(2, synchronized(held) { held.size })
            rig.settle()
            assertEquals(listOf("q0", "q3", "q4", "q1"), rig.ids())
            assertEquals(rig.ids(), (rig.sent.last { it is AudioCommand.PatchQueue } as AudioCommand.PatchQueue).entryIds)
            assertEquals(1, rig.count(AudioCommand.LoadQueue::class.java))
        }
    }

    @Test
    fun aSlowPickNeverShowsTheOldEntryAgain() = Rig(4, slowSource = "track-4").use { rig ->
        // q3's source takes 400 ms to open, so the engine keeps sending anchors for q0 while the select is in flight.
        rig.start()
        rig.host.dispatch(DesktopCommand.PlayQueueEntry("q3", rig.host.snapshot.queueRevision)); rig.idle()
        val seen = CopyOnWriteArrayList<String?>()
        rig.await("q3 to play") { seen += rig.host.snapshot.currentEntryId; rig.anchor().currentEntryId == "q3" && rig.host.liveSnapshot.playbackPositionMs > 300 }
        assertEquals(listOf("q3"), seen.distinct(), "the host went back to the old entry while the pick was opening")
        assertEquals(1, rig.count(AudioCommand.LoadQueue::class.java))
    }

    private fun Rig.patchless(action: () -> Unit) { val loads = count(AudioCommand.LoadQueue::class.java); action(); idle(); assertEquals(loads, count(AudioCommand.LoadQueue::class.java)) }
}
