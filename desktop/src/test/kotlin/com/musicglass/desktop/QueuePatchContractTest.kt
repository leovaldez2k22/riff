package com.musicglass.desktop

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.*

/**
 * PLAN.md Task 2.1: a queue edit changes the queue around the audio that is playing. It must not reset the output,
 * start a new timeline epoch or pause, and the position must keep advancing on the same entry. Afterwards the
 * engine must still go on to the right next entry.
 *
 * Every edit goes through [Harness.edit]: new entries get `PrepareSource`, a changed order sends `PatchQueue` with
 * the next revision (Task 2.5), and repeat or crossfade changes send `SetRepeatMode` or `SetCrossfade` (Task 2.4).
 * `DesktopHost.syncAudioQueue` still reloads with `LoadQueue` until Task 2.9 moves the host onto these commands.
 *
 * Sources are the test-only [TestDecoderFactory] (a generated waveform); nothing here runs on a release path.
 */
class QueuePatchContractTest {
    /** The test decoder, but every open takes [openMs] (interruptible), and open decoders are counted so a leak shows. */
    private class SlowDecoders(private val openMs: Long) : PcmDecoderFactory {
        val live = AtomicInteger()
        val opened = AtomicInteger()
        override fun open(source: String): PcmDecoder {
            Thread.sleep(openMs)
            val decoder = TestDecoderFactory.open(source)
            opened.incrementAndGet(); live.incrementAndGet()
            val closed = AtomicBoolean()
            return object : PcmDecoder by decoder {
                override fun close() { if (closed.compareAndSet(false, true)) live.decrementAndGet(); decoder.close() }
            }
        }
    }

    private class Harness(decoders: PcmDecoderFactory = TestDecoderFactory) : AutoCloseable {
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
        }, { check(created++ == 0) { "The engine opened a second output" }; output }, decoders)
        /** Entry id to fixture track id, as the host prepares them. */
        private val sources = linkedMapOf<String, String>()
        private var order = emptyList<String>()
        private var revision = 0L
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
            added.forEach { (entry, track) -> sources[entry] = track; run(AudioCommand.PrepareSource(ids.incrementAndGet(), entry, track, 0)) }
            if (order != this.order || checkNotNull(anchor).currentEntryId != current) {
                val result = run(AudioCommand.PatchQueue(ids.incrementAndGet(), ++revision, order, current))
                check(result.details.orEmpty().contains("\"applied\":true")) { "the patch was not applied: ${result.details}" }
                this.order = order
            }
            if (repeat != this.repeat) run(AudioCommand.SetRepeatMode(ids.incrementAndGet(), repeat))
            if (crossfade != this.crossfade) run(AudioCommand.SetCrossfade(ids.incrementAndGet(), crossfade))
            this.crossfade = crossfade; this.repeat = repeat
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
    fun repeatOneDuringACrossfadeSmoothlyCancelsAndRepeatsTheOutgoingOccurrence() = Harness().use { h ->
        // A 12 s crossfade, starting 2 s after the test begins, so the change lands inside it.
        h.start(listOf("e1" to "track-1", "e2" to "track-2"), "e1", duration("track-1") - 14_000)
        h.run(AudioCommand.SetCrossfade(100, true, 12_000))
        val deadline = System.nanoTime() + 10_000_000_000
        while (h.anchor?.secondaryEntryId != "e2") { check(System.nanoTime() < deadline) { "the crossfade did not start" }; Thread.sleep(2) }
        val resets = h.output.resetCount.get()
        h.run(AudioCommand.SetRepeatMode(101, RepeatMode.One))
        // Android eligibility cancels the overlap smoothly; repeat-one keeps the current occurrence.
        h.assertNext("e1", "e1")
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

    @Test
    fun addAtEndKeepsPlaying() = Harness().use { h ->
        h.start(listOf("e1" to "track-1", "e2" to "track-2"), "e1", nearEnd("track-1"))
        h.assertUninterrupted("e1") { edit(listOf("e1", "e2", "e3"), "e1", mapOf("e3" to "track-3")) }
        h.assertNext("e1", "e2")
    }

    @Test
    fun addNextKeepsPlayingAndPlaysTheAddedEntryNext() = Harness().use { h ->
        h.start(listOf("e1" to "track-1", "e2" to "track-2"), "e1", nearEnd("track-1"))
        h.assertUninterrupted("e1") { edit(listOf("e1", "e3", "e2"), "e1", mapOf("e3" to "track-3")) }
        h.assertNext("e1", "e3")
    }

    @Test
    fun removingTheNextEntryKeepsPlayingAndSkipsIt() = Harness().use { h ->
        h.start(listOf("e1" to "track-1", "e2" to "track-2", "e3" to "track-3"), "e1", nearEnd("track-1"))
        h.assertUninterrupted("e1") { edit(listOf("e1", "e3"), "e1") }
        h.assertNext("e1", "e3")
    }

    @Test
    fun reorderingLaterEntriesKeepsPlayingAndFollowsTheNewOrder() = Harness().use { h ->
        h.start(listOf("e1" to "track-1", "e2" to "track-2", "e3" to "track-3", "e4" to "track-4"), "e1", nearEnd("track-1"))
        h.assertUninterrupted("e1") { edit(listOf("e1", "e4", "e2", "e3"), "e1") }
        h.assertNext("e1", "e4")
    }

    @Test
    fun duplicateOccurrencesStayDistinct() = Harness().use { h ->
        // e1, e3 and the added e5 are the same recording. The current entry is the second occurrence, e3.
        h.start(listOf("e1" to "track-1", "e2" to "track-2", "e3" to "track-1", "e4" to "track-3"), "e3", nearEnd("track-1"))
        // Remove the earlier occurrence and add a third one next: e3 keeps playing, then e5 (not e1, not e3 again).
        h.assertUninterrupted("e3") { edit(listOf("e2", "e3", "e5", "e4"), "e3", mapOf("e5" to "track-1")) }
        h.assertNext("e3", "e5")
    }

    @Test
    fun editsToAFiveThousandEntryQueueKeepPlaying() = Harness().use { h ->
        val tracks = FixtureTracks.all.map { it.id }
        val entries = (0 until 4_999).map { "e$it" to tracks[it % tracks.size] }
        h.start(entries, "e2000", 30_000)
        val order = entries.map { it.first }
        h.assertUninterrupted("e2000") { edit(order + "e4999", "e2000", mapOf("e4999" to "track-1")) }
        h.assertUninterrupted("e2000") { edit(order.take(2001) + "e4999" + order.drop(2001), "e2000") }
    }

    // --- PLAN.md Task 2.5: revisions, transitions and races ---

    private fun AudioResult.applied() = details.orEmpty().contains("\"applied\":true")

    @Test
    fun staleRevisionsAreIgnored() = Harness().use { h ->
        h.start(listOf("e1" to "track-1", "e2" to "track-2", "e3" to "track-3"), "e1", nearEnd("track-1"))
        h.assertUninterrupted("e1") {
            assertTrue(run(AudioCommand.PatchQueue(200, 5, listOf("e1", "e3", "e2"), "e1")).applied())
            // Older and equal revisions succeed as commands but change nothing.
            assertFalse(run(AudioCommand.PatchQueue(201, 4, listOf("e1", "e2", "e3"), "e1")).applied())
            assertFalse(run(AudioCommand.PatchQueue(202, 5, listOf("e1", "e2", "e3"), "e1")).applied())
        }
        val deadline = System.nanoTime() + 5_000_000_000
        while (h.anchor?.queueRevision != 5L) { check(System.nanoTime() < deadline) { "the clock anchor did not report revision 5" }; Thread.sleep(5) }
        h.assertNext("e1", "e3")
    }

    @Test
    fun aPatchBeforeAnyQueueIsRefused() = Harness().use { h ->
        val result = h.runtime.execute(AudioCommand.PatchQueue(1, 1, listOf("e1"), "e1"))
        assertFalse(result.success)
        assertTrue(result.error.orEmpty().contains("No queue is loaded"), result.error)
    }

    @Test
    fun aPatchDuringACrossfadeAppliesAfterTheHandoff() = Harness().use { h ->
        h.start(listOf("e1" to "track-1", "e2" to "track-2", "e3" to "track-3", "e4" to "track-4"), "e1", duration("track-1") - 14_000)
        h.run(AudioCommand.SetCrossfade(100, true, 12_000))
        val deadline = System.nanoTime() + 10_000_000_000
        while (h.anchor?.secondaryEntryId != "e2") { check(System.nanoTime() < deadline) { "the crossfade did not start" }; Thread.sleep(2) }
        val resets = h.output.resetCount.get()
        // Applied now, this would make e3 follow e1. The mixing transition keeps its plan, so e2 still follows e1.
        assertTrue(h.run(AudioCommand.PatchQueue(101, 1, listOf("e1", "e3", "e2", "e4"), "e1")).applied())
        h.assertNext("e1", "e2")
        assertEquals(resets, h.output.resetCount.get())
        // At the handoff the stored patch applied: e4 follows e2 (not e3, the old order).
        h.awaitPosition("e2", 0)
        h.run(AudioCommand.Seek(102, duration("track-2") - 3_000, h.epoch() + 1))
        h.assertNext("e2", "e4")
        assertEquals(emptyList(), h.faults.toList())
    }

    @Test
    fun aThousandPatchesDuringPlaybackWithSlowDecoders() {
        val decoders = SlowDecoders(20)
        Harness(decoders).use { h ->
            h.start(listOf("e1" to "track-1", "e2" to "track-2", "e3" to "track-3"), "e1", 30_000)
            val orders = listOf(listOf("e1", "e3", "e2"), listOf("e1", "e2", "e3"))
            h.assertUninterrupted("e1") { repeat(1_000) { run(AudioCommand.PatchQueue(10_000L + it, it + 1L, orders[it % 2], "e1")) } }
            // Every replaced next deck was closed: once the interrupted opens finish, only the current and next decoders are open.
            val settle = System.nanoTime() + 5_000_000_000
            while (decoders.live.get() > 2) { check(System.nanoTime() < settle) { "${decoders.live.get()} decoders open after the patches" }; Thread.sleep(10) }
            // The last patch (revision 1000) put e2 next. Each patch swapped the next deck, still opening or not.
            h.run(AudioCommand.Seek(20_000, duration("track-1") - 3_000, h.epoch() + 1))
            h.assertNext("e1", "e2")
            assertEquals(emptyList(), h.faults.toList())
            assertTrue(decoders.opened.get() < 1_010, "decoders opened: ${decoders.opened.get()}")
        }
        assertEquals(0, decoders.live.get(), "decoders left open after shutdown")
    }

    @Test
    fun aThousandPatchesAcrossAHandoffWithSlowDecoders() {
        val decoders = SlowDecoders(20)
        Harness(decoders).use { h ->
            // The boundary is about a third of a second away: the handoff lands in the middle of the patches. The
            // patches keep naming e1 as current, as a host that has not seen the handoff yet would.
            h.start(listOf("e1" to "track-1", "e2" to "track-2", "e3" to "track-3"), "e1", duration("track-1") - 3_000)
            val resets = h.output.resetCount.get()
            val epoch = h.epoch()
            val orders = listOf(listOf("e1", "e3", "e2"), listOf("e1", "e2", "e3"))
            repeat(1_000) { h.run(AudioCommand.PatchQueue(10_000L + it, it + 1L, orders[it % 2], "e1")) }
            val deadline = System.nanoTime() + 30_000_000_000
            while (h.transitions.none { it.completedTrackId == "e1" }) { check(System.nanoTime() < deadline) { "e1 did not end" }; Thread.sleep(5) }
            val next = h.transitions.first { it.completedTrackId == "e1" }.nextTrackId
            assertTrue(next == "e2" || next == "e3", "e1 handed over to $next")
            // A handoff to a deck that is still opening buffers (a pause is allowed); it must not reset or stop.
            h.awaitPosition(next, 2_000)
            assertEquals(resets, h.output.resetCount.get())
            assertEquals(epoch, h.epoch())
            assertEquals(emptyList(), h.faults.toList())
        }
        assertEquals(0, decoders.live.get(), "decoders left open after shutdown")
    }

    // --- PLAN.md Task 2.7: removing the entry that is fading in ---

    /**
     * Constant-level sources (`dc:<level>:<durationMs>`) and an output that keeps the left channel, so a level jump
     * shows up as a jump between two consecutive samples.
     */
    private class LevelRig : AutoCloseable {
        private val captured = java.util.ArrayList<Float>()
        private val lock = Any()
        val output = object : PcmOutput {
            override val sampleRate = 48000
            override val channels = 2
            @Volatile private var presented = 0L
            private var submitted = 0L
            private var playing = false
            override fun write(samples: FloatArray, offsetFrames: Int, frames: Int): Int {
                Thread.sleep(2)
                synchronized(lock) { for (frame in 0 until frames) captured += samples[(offsetFrames + frame) * 2] }
                submitted += frames; if (playing) presented = submitted
                return frames
            }
            override fun setPlaying(playing: Boolean) { this.playing = playing; if (playing) presented = submitted }
            override fun reset() { presented = 0; submitted = 0 }
            override fun presentedFrames() = presented
            override fun close() {}
        }
        val events = CopyOnWriteArrayList<AudioEvent>()
        val runtime = DesktopAudioRuntime({ events += it }, { output }, PcmDecoderFactory { source ->
            val (_, level, length) = source.split(":")
            object : PcmDecoder {
                override val durationMs = length.toLong()
                private var frame = 0L
                override fun read(target: FloatArray, frames: Int): Int {
                    val count = minOf(frames.toLong(), durationMs * 48 - frame).coerceAtLeast(0).toInt()
                    for (i in 0 until count * 2) target[i] = level.toFloat()
                    frame += count; return count
                }
                override fun seek(frame: Long): Long { this.frame = frame; return frame }
                override fun close() {}
            }
        })
        private val ids = AtomicLong()
        fun id() = ids.incrementAndGet()
        fun run(command: AudioCommand) = runtime.execute(command).also { check(it.success) { "${command::class.simpleName}: ${it.error}" } }
        fun samples(): FloatArray = synchronized(lock) { captured.toFloatArray() }
        fun anchor() = events.filterIsInstance<AudioEvent.ClockAnchor>().lastOrNull()
        fun await(what: String, condition: () -> Boolean) {
            val deadline = System.nanoTime() + 15_000_000_000
            while (!condition()) { check(System.nanoTime() < deadline) { "timed out waiting for $what; last anchor ${anchor()}" }; Thread.sleep(2) }
        }
        /** Plays [entries] (id to level) from 26 s into eligible 40 s sources, with a 12 s crossfade from 28 s, and waits until 3 s into it. */
        fun startMidFade(entries: List<Pair<String, Float>>) {
            entries.forEach { (entry, level) -> run(AudioCommand.PrepareSource(id(), entry, "dc:$level:40000", 0)) }
            run(AudioCommand.LoadQueue(id(), entries.map { it.first }, 0, 26_000, 0, false))
            run(AudioCommand.SetCrossfade(id(), true, 12_000))
            run(AudioCommand.SetPlaying(id(), true))
            await("3 s into the crossfade") { anchor()?.let { it.secondaryEntryId == entries[1].first && it.secondaryPositionMs >= 3_000 } == true }
        }
        override fun close() = runtime.close()
    }

    /** The level of [entry] at the output: the source level times the default volume (0.8). */
    private fun heard(level: Float) = level * .8f

    @Test
    fun removingTheEntryThatIsFadingInRampsBothDecksWithoutAJump() = LevelRig().use { rig ->
        rig.startMidFade(listOf("e1" to .5f, "e2" to -.4f, "e3" to .25f))
        assertTrue(rig.run(AudioCommand.PatchQueue(rig.id(), 1, listOf("e1", "e3"), "e1")).details.orEmpty().contains("\"applied\":true"))
        // About one second of audio after the patch, still well before e1 ends (it has about 11 s left).
        val after = rig.samples().size
        rig.await("a second of audio after the patch") { rig.samples().size > after + 48_000 }
        val samples = rig.samples()
        val anchorsBefore = rig.events.filterIsInstance<AudioEvent.ClockAnchor>().size
        check(rig.events.none { it is AudioEvent.TrackTransition }) { "e1 ended before the check" }
        // The patch landed mid-fade: the mix had moved well away from e1 alone (0.4) toward e2 (-0.32).
        assertTrue(samples.take(after).min() < heard(.5f) - .1f, "the crossfade had not started: lowest ${samples.take(after).min()}")
        // No jump: a hard cut of e2 here would change the level by about 0.1 in one sample.
        val jump = (1 until samples.size).maxOf { kotlin.math.abs(samples[it] - samples[it - 1]) }
        assertTrue(jump < .01f, "largest sample-to-sample change $jump")
        // Afterwards e1 is back at full level and e2 is gone.
        for (value in samples.takeLast(4_800)) assertEquals(heard(.5f), value, 1e-4f)
        // e1 then hands over to e3 at its end, without a fade (a new fade would enter part-way up).
        rig.await("e1 to end") { rig.events.any { it is AudioEvent.TrackTransition } }
        val transitions = rig.events.filterIsInstance<AudioEvent.TrackTransition>()
        assertEquals("e3", transitions.single().nextTrackId)
        // e2 never became current, and once the audio after the patch was out, it was no longer fading in either.
        val anchors = rig.events.filterIsInstance<AudioEvent.ClockAnchor>()
        assertTrue(anchors.none { it.currentEntryId == "e2" }, "e2 played")
        assertTrue(anchors.drop(anchorsBefore).none { it.secondaryEntryId == "e2" }, "e2 was still fading in")
        assertEquals(emptyList(), rig.events.filterIsInstance<AudioEvent.Fault>())
    }

    @Test
    fun removingTheOnlyEntryAfterTheFadeLetsTheCurrentOneFinish() = LevelRig().use { rig ->
        rig.startMidFade(listOf("e1" to .5f, "e2" to -.4f))
        rig.run(AudioCommand.PatchQueue(rig.id(), 1, listOf("e1"), "e1"))
        rig.await("playback to stop at the end of e1") { rig.events.filterIsInstance<AudioEvent.PlaybackStateChanged>().lastOrNull()?.isPlaying == false && rig.anchor()?.contentPositionMs?.let { it >= 39_000 } == true }
        assertEquals(emptyList(), rig.events.filterIsInstance<AudioEvent.TrackTransition>())
        assertEquals(emptyList(), rig.events.filterIsInstance<AudioEvent.Fault>())
        val samples = rig.samples()
        val jump = (1 until samples.size).maxOf { kotlin.math.abs(samples[it] - samples[it - 1]) }
        assertTrue(jump < .01f, "largest sample-to-sample change $jump")
    }
}
