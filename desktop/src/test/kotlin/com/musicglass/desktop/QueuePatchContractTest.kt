package com.musicglass.desktop

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.*

/**
 * PLAN.md Task 2.1: a queue edit changes the queue around the audio that is playing. It must not reset the output,
 * start a new timeline epoch or pause, and the position must keep advancing on the same entry. Afterwards the
 * engine must still go on to the right next entry.
 *
 * Every edit goes through [Harness.edit]. A repeat or crossfade change on an unchanged queue sends `SetRepeatMode`
 * or `SetCrossfade` (Task 2.4). Any other change still sends what `DesktopHost.syncAudioQueue` sends (cancel,
 * prepare sources, `LoadQueue` at the current position, play), which reloads, so those tests fail on their first
 * check and stay ignored until Task 2.5 replaces that path with `PatchQueue`.
 *
 * Sources are the test-only [TestDecoderFactory] (a generated waveform); nothing here runs on a release path.
 */
class QueuePatchContractTest {
    private class Harness : AutoCloseable {
        val output = TestPcmOutput()
        private val ids = AtomicLong()
        @Volatile var anchor: AudioEvent.ClockAnchor? = null
        val transitions = CopyOnWriteArrayList<AudioEvent.TrackTransition>()
        val faults = CopyOnWriteArrayList<AudioEvent.Fault>()
        private var created = 0
        val runtime = DesktopAudioRuntime({ event ->
            when (event) {
                is AudioEvent.ClockAnchor -> anchor = event
                is AudioEvent.TrackTransition -> transitions += event
                is AudioEvent.Fault -> faults += event
                else -> {}
            }
        }, { check(created++ == 0) { "The engine opened a second output" }; output }, TestDecoderFactory)
        /** Entry id to fixture track id, as the host prepares them. */
        private val sources = linkedMapOf<String, String>()
        private var order = emptyList<String>()
        var crossfade = false
            private set
        var repeat = RepeatMode.Off
            private set

        fun run(command: AudioCommand): AudioResult = runtime.execute(command).also { check(it.success) { "${command::class.simpleName}: ${it.error}" } }
        /** The engine's timeline epoch, read from a command that changes nothing (the volume stays at its default). */
        fun epoch(): Long = run(AudioCommand.SetVolume(ids.incrementAndGet(), .8f)).appliedStateRevision

        fun start(entries: List<Pair<String, String>>, current: String, positionMs: Long, crossfade: Boolean = false, repeat: RepeatMode = RepeatMode.Off) {
            entries.forEach { (entry, track) -> sources[entry] = track; run(AudioCommand.PrepareSource(ids.incrementAndGet(), entry, track, 0)) }
            this.crossfade = crossfade; this.repeat = repeat
            order = entries.map { it.first }
            run(AudioCommand.LoadQueue(ids.incrementAndGet(), order, order.indexOf(current), positionMs, 0, crossfade, repeat))
            run(AudioCommand.SetPlaying(ids.incrementAndGet(), true))
            awaitPosition(current, positionMs + 200)
        }

        /** The one place a queue edit is sent. See the class comment. */
        fun edit(order: List<String>, current: String, added: Map<String, String> = emptyMap(), crossfade: Boolean = this.crossfade, repeat: RepeatMode = this.repeat) {
            sources += added
            if (order == this.order && added.isEmpty() && checkNotNull(anchor).currentEntryId == current) {
                if (repeat != this.repeat) run(AudioCommand.SetRepeatMode(ids.incrementAndGet(), repeat))
                if (crossfade != this.crossfade) run(AudioCommand.SetCrossfade(ids.incrementAndGet(), crossfade))
                this.crossfade = crossfade; this.repeat = repeat
                return
            }
            this.order = order
            this.crossfade = crossfade; this.repeat = repeat
            val position = checkNotNull(anchor).also { check(it.currentEntryId == current) }.contentPositionMs
            run(AudioCommand.CancelPendingOperation(ids.incrementAndGet()))
            order.forEach { entry -> run(AudioCommand.PrepareSource(ids.incrementAndGet(), entry, checkNotNull(sources[entry]), 0)) }
            run(AudioCommand.LoadQueue(ids.incrementAndGet(), order, order.indexOf(current), position, 0, crossfade, repeat))
            run(AudioCommand.SetPlaying(ids.incrementAndGet(), true))
        }

        /** Applies [change] and checks the audio was not interrupted. */
        fun assertUninterrupted(current: String, change: Harness.() -> Unit) {
            val resets = output.resetCount.get()
            val calls = output.setPlayingCalls.size
            val epoch = epoch()
            val position = checkNotNull(anchor).contentPositionMs
            change()
            assertEquals(resets, output.resetCount.get(), "the queue edit reset the output")
            assertEquals(epoch, epoch(), "the queue edit started a new timeline epoch")
            assertEquals(emptyList(), output.setPlayingCalls.drop(calls).filter { !it }, "the queue edit paused the output")
            awaitPosition(current, position + 200)
            assertEquals(emptyList(), faults.toList())
        }

        fun awaitPosition(entry: String, beyondMs: Long) {
            val deadline = System.nanoTime() + 10_000_000_000
            while (System.nanoTime() < deadline) {
                val now = anchor
                if (now != null && now.currentEntryId == entry && now.contentPositionMs > beyondMs) return
                Thread.sleep(5)
            }
            fail("position did not pass $beyondMs ms on $entry; last anchor ${anchor?.currentEntryId} at ${anchor?.contentPositionMs} ms")
        }

        /** Waits for the current entry to end and checks which entry follows it. */
        fun assertNext(from: String, to: String) {
            val deadline = System.nanoTime() + 30_000_000_000
            while (System.nanoTime() < deadline) {
                transitions.firstOrNull { it.completedTrackId == from }?.let { assertEquals(to, it.nextTrackId, "entry after $from"); return }
                Thread.sleep(5)
            }
            fail("$from did not end; last anchor ${anchor?.currentEntryId} at ${anchor?.contentPositionMs} ms")
        }

        override fun close() = runtime.close()
    }

    private fun duration(track: String) = FixtureTracks.all.first { it.id == track }.durationMs
    /** Starts this far before the end of the current track, so the test reaches the next one in a second or two. */
    private fun nearEnd(track: String) = duration(track) - 15_000

    @Test
    fun repeatToggleKeepsPlayingAndRepeatsTheCurrentEntry() = Harness().use { h ->
        h.start(listOf("e1" to "track-1", "e2" to "track-2"), "e1", nearEnd("track-1"))
        h.assertUninterrupted("e1") { edit(listOf("e1", "e2"), "e1", repeat = RepeatMode.One) }
        h.assertNext("e1", "e1")
    }

    @Test
    fun crossfadeToggleKeepsPlaying() = Harness().use { h ->
        h.start(listOf("e1" to "track-1", "e2" to "track-2"), "e1", 30_000)
        h.assertUninterrupted("e1") { edit(listOf("e1", "e2"), "e1", crossfade = true) }
        h.assertUninterrupted("e1") { edit(listOf("e1", "e2"), "e1", crossfade = false) }
    }

    @Test
    fun repeatChangedDuringACrossfadeAppliesAfterTheHandoff() = Harness().use { h ->
        // A 12 s crossfade, starting 2 s after the test begins, so the change lands inside it.
        h.start(listOf("e1" to "track-1", "e2" to "track-2"), "e1", duration("track-1") - 14_000)
        h.run(AudioCommand.SetCrossfade(100, true, 12_000))
        val deadline = System.nanoTime() + 10_000_000_000
        while (h.anchor?.secondaryEntryId != "e2") { check(System.nanoTime() < deadline) { "the crossfade did not start" }; Thread.sleep(2) }
        val resets = h.output.resetCount.get()
        h.run(AudioCommand.SetRepeatMode(101, RepeatMode.One))
        // The mixing transition keeps its plan: e1 hands over to e2, not to itself.
        h.assertNext("e1", "e2")
        assertEquals(resets, h.output.resetCount.get())
        assertEquals(emptyList(), h.faults.toList())
    }

    @Test
    fun manyRepeatToggles() = Harness().use { h ->
        h.start(listOf("e1" to "track-1", "e2" to "track-2", "e3" to "track-3"), "e1", duration("track-1") - 40_000)
        val modes = RepeatMode.entries
        h.assertUninterrupted("e1") { repeat(200) { run(AudioCommand.SetRepeatMode(1000L + it, modes[it % modes.size])) }; run(AudioCommand.SetRepeatMode(2000, RepeatMode.One)) }
        // Only the last mode counts: One repeats e1.
        h.assertNext("e1", "e1")
    }

    @Test @Ignore("PLAN.md Task 2.1: fails until Task 2.5 (queue patches)")
    fun addAtEndKeepsPlaying() = Harness().use { h ->
        h.start(listOf("e1" to "track-1", "e2" to "track-2"), "e1", nearEnd("track-1"))
        h.assertUninterrupted("e1") { edit(listOf("e1", "e2", "e3"), "e1", mapOf("e3" to "track-3")) }
        h.assertNext("e1", "e2")
    }

    @Test @Ignore("PLAN.md Task 2.1: fails until Task 2.5 (queue patches)")
    fun addNextKeepsPlayingAndPlaysTheAddedEntryNext() = Harness().use { h ->
        h.start(listOf("e1" to "track-1", "e2" to "track-2"), "e1", nearEnd("track-1"))
        h.assertUninterrupted("e1") { edit(listOf("e1", "e3", "e2"), "e1", mapOf("e3" to "track-3")) }
        h.assertNext("e1", "e3")
    }

    @Test @Ignore("PLAN.md Task 2.1: fails until Task 2.5 (queue patches)")
    fun removingTheNextEntryKeepsPlayingAndSkipsIt() = Harness().use { h ->
        h.start(listOf("e1" to "track-1", "e2" to "track-2", "e3" to "track-3"), "e1", nearEnd("track-1"))
        h.assertUninterrupted("e1") { edit(listOf("e1", "e3"), "e1") }
        h.assertNext("e1", "e3")
    }

    @Test @Ignore("PLAN.md Task 2.1: fails until Task 2.5 (queue patches)")
    fun reorderingLaterEntriesKeepsPlayingAndFollowsTheNewOrder() = Harness().use { h ->
        h.start(listOf("e1" to "track-1", "e2" to "track-2", "e3" to "track-3", "e4" to "track-4"), "e1", nearEnd("track-1"))
        h.assertUninterrupted("e1") { edit(listOf("e1", "e4", "e2", "e3"), "e1") }
        h.assertNext("e1", "e4")
    }

    @Test @Ignore("PLAN.md Task 2.1: fails until Task 2.5 (queue patches)")
    fun duplicateOccurrencesStayDistinct() = Harness().use { h ->
        // e1, e3 and the added e5 are the same recording. The current entry is the second occurrence, e3.
        h.start(listOf("e1" to "track-1", "e2" to "track-2", "e3" to "track-1", "e4" to "track-3"), "e3", nearEnd("track-1"))
        // Remove the earlier occurrence and add a third one next: e3 keeps playing, then e5 (not e1, not e3 again).
        h.assertUninterrupted("e3") { edit(listOf("e2", "e3", "e5", "e4"), "e3", mapOf("e5" to "track-1")) }
        h.assertNext("e3", "e5")
    }

    @Test @Ignore("PLAN.md Task 2.1: fails until Task 2.5 (queue patches)")
    fun editsToAFiveThousandEntryQueueKeepPlaying() = Harness().use { h ->
        val tracks = FixtureTracks.all.map { it.id }
        val entries = (0 until 4_999).map { "e$it" to tracks[it % tracks.size] }
        h.start(entries, "e2000", 30_000)
        val order = entries.map { it.first }
        h.assertUninterrupted("e2000") { edit(order + "e4999", "e2000", mapOf("e4999" to "track-1")) }
        h.assertUninterrupted("e2000") { edit(order.take(2001) + "e4999" + order.drop(2001), "e2000") }
    }
}
