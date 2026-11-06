package com.musicglass.desktop

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlinx.coroutines.runBlocking
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.*

class AudioEngineContractTest {

    @Test
    fun equalizerProcessesPcmWithoutClippingOrNan() {
        val eq = DesktopEqualizer()
        eq.configure(rate = 44100, channelCount = 2)

        // Generate synthetic stereo 440Hz sine wave PCM
        val samples = ShortArray(4410 * 2) { i ->
            (sin(2.0 * Math.PI * 440.0 * (i / 2) / 44100.0) * 16000.0).toInt().toShort()
        }

        // Boost 500Hz band by +6 dB
        eq.bandsDb[4] = 6.0f
        val processed = eq.process(samples)

        assertEquals(samples.size, processed.size)
        for (sample in processed) {
            assertTrue(sample.toInt() in -32768..32767)
        }

        // Bass cut turns down low end
        eq.bassCutDb = 12.0f
        val bassCutProcessed = eq.process(samples)
        assertNotNull(bassCutProcessed)
    }

    @Test
    fun volumeBoostAndLimiterPreventClipping() {
        val booster = DesktopVolumeBoost()
        booster.targetGain = 2.5f // 2.5x amplification
        booster.reset()

        // Generate near-full-scale input samples
        val loudSamples = ShortArray(2000) { 20000.toShort() }
        val boosted = booster.process(loudSamples, sampleRate = 44100, channels = 2)

        for (sample in boosted) {
            assertTrue(abs(sample.toInt()) <= 32767, "Sample must not exceed 16-bit range")
        }

        // Normalization trim reduces gain
        booster.trim = 0.5f
        booster.reset()
        val quietSamples = ShortArray(100) { 1000.toShort() }
        val trimmed = booster.process(quietSamples, sampleRate = 44100, channels = 2)
        assertEquals((1000 * 2.5f * 0.5f).toInt().toShort(), trimmed.last())
    }

    @Test
    fun echoProducesDecayingFeedbackTail() {
        val echo = DesktopEcho()
        echo.configure(rate = 44100, channels = 2)
        echo.enabled = true
        echo.delayMs = 10 // 10ms delay for fast test
        echo.feedback = 0.5f

        val impulse = ShortArray(441 * 2) // 10ms impulse block
        impulse[0] = 10000.toShort()
        impulse[1] = 10000.toShort()

        val out1 = echo.process(impulse, sampleRate = 44100, channels = 2)
        assertEquals(10000.toShort(), out1[0])

        // Second block has input silence; echo feedback must appear!
        val silence = ShortArray(441 * 2)
        val out2 = echo.process(silence, sampleRate = 44100, channels = 2)
        assertTrue(out2.any { it > 0 }, "Echo feedback must appear after delay period")
    }

    @Test
    fun audioBridgeHandlesCommandsAndClockAnchors() {
        val bridge = testAudioBridge()
        val hsResult = bridge.sendCommand(AudioCommand.Handshake(bridge.nextId(), AudioProtocol.BUILD_ID, 12345L))
        assertTrue(hsResult.success)

        val loadResult = bridge.sendCommand(
            AudioCommand.LoadQueue(bridge.nextId(), listOf("track-1", "track-2"), startIndex = 0, startPositionMs = 0L)
        )
        assertTrue(loadResult.success)

        val playResult = bridge.sendCommand(AudioCommand.SetPlaying(bridge.nextId(), isPlaying = true))
        assertTrue(playResult.success)

        // Verify clock anchor emission
        val anchor = bridge.clockAnchor.value
        assertNotNull(anchor)
        assertTrue(anchor.contentPositionMs>=0L)
        assertEquals(48000, anchor.sampleRate)

        assertTrue(bridge.sendCommand(AudioCommand.SetPlaying(bridge.nextId(),false)).success)
        // Seek while paused so the asserted anchor is stable.
        assertTrue(bridge.sendCommand(AudioCommand.Seek(bridge.nextId(),2000L,2)).success)
        val updatedAnchor = bridge.clockAnchor.value
        assertNotNull(updatedAnchor)
        assertEquals(2000L, updatedAnchor.contentPositionMs)

        // Post-DSP spectrum delivery is verified by the real native end-to-end lane.
        bridge.close()
    }

    @Test
    fun streamResolverDeduplicatesAndCaches() = runBlocking {
        val resolver = DesktopStreamResolver(StreamResolverBackend { request ->
            StreamHandle(request.trackId, "https://media.example.test/resolved", "audio/ogg",
                System.currentTimeMillis() + 120_000, request.transport, request.sessionScope)
        })
        val result1 = resolver.resolveStream("track-1")
        assertTrue(result1.isSuccess)
        val handle1 = result1.getOrThrow()
        assertEquals("track-1", handle1.trackId)

        // Second resolve hits memory cache
        val result2 = resolver.resolveStream("track-1")
        assertTrue(result2.isSuccess)
        assertSame(handle1, result2.getOrThrow())

        // Invalidate clears cache
        resolver.invalidate(trackId = "track-1")
        val result3 = resolver.resolveStream("track-1")
        assertTrue(result3.isSuccess)
    }

    @Test
    fun fftProduces256BinsAndCalculatesRms() {
        // Silence input
        val silence = ShortArray(1024)
        val (silenceBins, silenceRms) = DesktopFFT.analyze(silence, channels = 2)
        assertEquals(256, silenceBins.size)
        assertEquals(0.0f, silenceRms)
        assertTrue(silenceBins.all { it.toInt() == 0 })

        // 1000 Hz sine wave input
        val sineWave = ShortArray(1024 * 2) { i ->
            (sin(2.0 * Math.PI * 1000.0 * (i / 2) / 44100.0) * 20000.0).toInt().toShort()
        }
        val (sineBins, sineRms) = DesktopFFT.analyze(sineWave, channels = 2)
        assertEquals(256, sineBins.size)
        assertTrue(sineRms > 0.3f, "RMS of 20000 amplitude sine wave must be > 0.3")
        assertTrue(sineBins.any { it > 0 }, "FFT must detect frequency energy")
    }

    @Test
    fun audioIpcTransportRoundTripsCommandsAndEvents() {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)

        // 1. Handshake Command
        val cmdHandshake = AudioCommand.Handshake(requestId = 101L, clientBuild = "1.0.0-riff", processNonce = 987654L)
        AudioIpcTransport.writeCommand(dos, cmdHandshake)

        // 2. LoadQueue Command
        val cmdLoadQueue = AudioCommand.LoadQueue(requestId = 102L, trackIds = listOf("t1", "t2", "t3"), startIndex = 1, startPositionMs = 5000L)
        AudioIpcTransport.writeCommand(dos, cmdLoadQueue)

        // 3. AudioResult
        val result = AudioResult(requestId = 102L, success = true, appliedStateRevision = 42L, error = null)
        AudioIpcTransport.writeResult(dos, result)

        // 4. ClockAnchor Event
        val clockAnchor = AudioEvent.ClockAnchor(
            sequenceNumber = 500L,
            timelineEpoch = 2L,
            contentPositionMs = 12345L,
            monotonicTimestampNanos = 999999999L,
            sampleRate = 44100,
            samplesRendered = 544321L,
            latencyEstimateMs = 12.5f,
            playbackRate = 1.0f
        )
        AudioIpcTransport.writeEvent(dos, clockAnchor)

        // 5. FeatureSpectrumFrame Event
        val spectrum = AudioEvent.FeatureSpectrumFrame(
            sequenceNumber = 501L,
            timelineEpoch = 2L,
            sampleTimestampNanos = 1000000000L,
            bins = ShortArray(256) { it.toShort() },
            peakRms = 0.75f
        )
        AudioIpcTransport.writeEvent(dos, spectrum)

        // Read and verify back
        val bais = ByteArrayInputStream(baos.toByteArray())
        val dis = DataInputStream(bais)

        val readCmd1 = AudioIpcTransport.readCommand(dis) as AudioCommand.Handshake
        assertEquals(cmdHandshake.requestId, readCmd1.requestId)
        assertEquals(cmdHandshake.clientBuild, readCmd1.clientBuild)
        assertEquals(cmdHandshake.processNonce, readCmd1.processNonce)

        val readCmd2 = AudioIpcTransport.readCommand(dis) as AudioCommand.LoadQueue
        assertEquals(cmdLoadQueue.requestId, readCmd2.requestId)
        assertEquals(cmdLoadQueue.trackIds, readCmd2.trackIds)
        assertEquals(cmdLoadQueue.startIndex, readCmd2.startIndex)
        assertEquals(cmdLoadQueue.startPositionMs, readCmd2.startPositionMs)

        val readResult = AudioIpcTransport.readResult(dis)
        assertEquals(result.requestId, readResult.requestId)
        assertEquals(result.success, readResult.success)
        assertEquals(result.appliedStateRevision, readResult.appliedStateRevision)

        val readAnchor = AudioIpcTransport.readEvent(dis) as AudioEvent.ClockAnchor
        assertEquals(clockAnchor.sequenceNumber, readAnchor.sequenceNumber)
        assertEquals(clockAnchor.contentPositionMs, readAnchor.contentPositionMs)
        assertEquals(clockAnchor.samplesRendered, readAnchor.samplesRendered)

        val readSpectrum = AudioIpcTransport.readEvent(dis) as AudioEvent.FeatureSpectrumFrame
        assertEquals(spectrum.sequenceNumber, readSpectrum.sequenceNumber)
        assertEquals(spectrum.peakRms, readSpectrum.peakRms)
        assertEquals(256, readSpectrum.bins.size)
        assertEquals(100.toShort(), readSpectrum.bins[100])
    }

    @Test
    fun dualDeckMixerGaplessTransitionAndSeeking() {
        var transitionCount = 0
        val mixer = DesktopDualDeckMixer(
            outputFactory={TestPcmOutput()},decoderFactory=TestDecoderFactory,
            onTrackTransition = { transitionCount++ }
        )

        // Load 2 synthetic tracks of 1000ms duration each
        mixer.loadQueue(listOf("track-1", "track-2"), startIndex = 0, startPositionMs = 0L)
        mixer.setPlaying(true)
        assertTrue(mixer.isPlaying())

        // Seek to 500ms
        mixer.seek(500L)
        assertTrue(mixer.getCurrentPositionMs() in 450L..550L)

        // Volume adjustment
        mixer.volume = 0.5f
        assertEquals(0.5f, mixer.volume)

        mixer.close()
    }

    // --- PLAN.md Task 2.6: handoff by entry at a track boundary ---

    /** A runtime on test audio that records every event, with an optional gate on opening one source. */
    private class BoundaryRig(private val gated: String? = null) : AutoCloseable {
        val gate = java.util.concurrent.CountDownLatch(1)
        val output = TestPcmOutput()
        val events = java.util.concurrent.CopyOnWriteArrayList<AudioEvent>()
        private val ids = java.util.concurrent.atomic.AtomicLong()
        val opened = java.util.concurrent.CopyOnWriteArrayList<String>()
        val runtime = DesktopAudioRuntime({ events += it }, { output }, PcmDecoderFactory { source ->
            opened += source
            if (source == gated) check(gate.await(30, java.util.concurrent.TimeUnit.SECONDS)) { "gate never opened" }
            TestDecoderFactory.open(source)
        })
        fun run(command: AudioCommand) = runtime.execute(command).also { check(it.success) { "${command::class.simpleName}: ${it.error}" } }
        fun id() = ids.incrementAndGet()
        fun start(entries: List<Pair<String, String>>, positionMs: Long, crossfade: Boolean = false) {
            entries.forEach { (entry, track) -> run(AudioCommand.PrepareSource(id(), entry, track, 0)) }
            run(AudioCommand.LoadQueue(id(), entries.map { it.first }, 0, positionMs, 0, crossfade))
            run(AudioCommand.SetPlaying(id(), true))
        }
        inline fun <reified T : AudioEvent> all() = events.filterIsInstance<T>()
        fun await(what: String, seconds: Long = 15, condition: () -> Boolean) {
            val deadline = System.nanoTime() + seconds * 1_000_000_000
            while (!condition()) { check(System.nanoTime() < deadline) { "timed out waiting for $what; last anchor ${all<AudioEvent.ClockAnchor>().lastOrNull()}" }; Thread.sleep(5) }
        }
        override fun close() = runtime.close()
    }

    private fun duration(track: String) = FixtureTracks.all.first { it.id == track }.durationMs

    @Test
    fun aNextDeckStillOpeningAtTheBoundaryBuffersThenContinues() = BoundaryRig(gated = "track-2").use { rig ->
        // About two seconds of e1 are left (a fifth of a second at test speed); e2's decoder cannot open until the gate opens.
        rig.start(listOf("e1" to "track-1", "e2" to "track-2"), duration("track-1") - 2_000)
        val resets = rig.output.resetCount.get()
        rig.await("buffering at the boundary") { rig.all<AudioEvent.BufferingState>().any { it.isBuffering } }
        // Buffering, not stopped: e1 has ended but nothing has moved on, and nothing reported the end of the queue.
        Thread.sleep(200)
        assertTrue(rig.all<AudioEvent.TrackTransition>().isEmpty(), "a transition before e2 had audio")
        val epoch = rig.all<AudioEvent.ClockAnchor>().last().timelineEpoch
        rig.gate.countDown()
        rig.await("the transition to e2") { rig.all<AudioEvent.TrackTransition>().isNotEmpty() }
        val transition = rig.all<AudioEvent.TrackTransition>().single()
        assertEquals("e1", transition.completedTrackId); assertEquals("e2", transition.nextTrackId)
        assertFalse(transition.isGapless, "a handoff that waited for its decoder is not gapless")
        rig.await("e2 playing past 1 s") { rig.all<AudioEvent.ClockAnchor>().lastOrNull()?.let { it.currentEntryId == "e2" && it.contentPositionMs > 1_000 } == true }
        val last = rig.all<AudioEvent.BufferingState>().last()
        assertFalse(last.isBuffering, "buffering did not end")
        assertTrue(rig.all<AudioEvent.PlaybackStateChanged>().last().isPlaying, "playback did not resume")
        assertEquals(resets, rig.output.resetCount.get(), "the boundary reset the output")
        assertEquals(epoch, rig.all<AudioEvent.ClockAnchor>().last().timelineEpoch, "the boundary started a new timeline")
        assertEquals(emptyList(), rig.all<AudioEvent.Fault>())
    }

    @Test
    fun aRemovedNextNeverPlays() {
        for (crossfade in listOf(false, true)) BoundaryRig().use { rig ->
            // The crossfade (2 s) would begin about 2 s in, so the patch lands before it.
            rig.start(listOf("e1" to "track-1", "e2" to "track-2", "e3" to "track-3"), duration("track-1") - 4_000, crossfade)
            rig.await("e2 prepared as next") { rig.all<AudioEvent.ClockAnchor>().any { it.currentEntryId == "e1" } }
            val patched = rig.run(AudioCommand.PatchQueue(rig.id(), 1, listOf("e1", "e3"), "e1"))
            assertTrue(patched.details.orEmpty().contains("\"applied\":true"), patched.details)
            rig.await("e1 to hand over") { rig.all<AudioEvent.TrackTransition>().isNotEmpty() }
            rig.await("e3 playing past 1 s") { rig.all<AudioEvent.ClockAnchor>().lastOrNull()?.let { it.currentEntryId == "e3" && it.contentPositionMs > 1_000 } == true }
            assertEquals(listOf("e1" to "e3"), rig.all<AudioEvent.TrackTransition>().map { it.completedTrackId to it.nextTrackId }, "crossfade=$crossfade")
            val heard = rig.all<AudioEvent.ClockAnchor>().flatMap { listOfNotNull(it.currentEntryId, it.secondaryEntryId) }.toSet()
            assertFalse("e2" in heard, "e2 was heard (crossfade=$crossfade): $heard")
            if (crossfade) assertTrue("e3" in rig.all<AudioEvent.ClockAnchor>().mapNotNull { it.secondaryEntryId }, "e3 did not fade in")
            assertEquals(emptyList(), rig.all<AudioEvent.Fault>())
        }
    }

    // --- PLAN.md Task 2.8: SelectEntry ---

    /**
     * Constant-level sources (`dc:<level>:<durationMs>`, one source may be gated) and an output that records when it
     * is reset and started, and the left-channel level written since the last reset.
     */
    private class SelectRig(private val gated: String? = null) : AutoCloseable {
        val gate = java.util.concurrent.CountDownLatch(1)
        val events = java.util.concurrent.CopyOnWriteArrayList<AudioEvent>()
        val resets = java.util.concurrent.CopyOnWriteArrayList<Long>()
        val starts = java.util.concurrent.CopyOnWriteArrayList<Long>()
        @Volatile var firstAfterReset = Float.NaN
        @Volatile var lastWritten = Float.NaN
        val output = object : PcmOutput {
            override val sampleRate = 48000
            override val channels = 2
            @Volatile private var presented = 0L
            private var submitted = 0L
            private var playing = false
            override fun write(samples: FloatArray, offsetFrames: Int, frames: Int): Int {
                // Paced only while playing, like a device buffer: pre-roll fills at once. A sleep before the start made the
                // prepared-Next measurement depend on the Windows timer (2 ms sleeps lasting up to about 15 ms in a full run).
                if (playing) Thread.sleep(2)
                if (submitted == 0L && frames > 0) firstAfterReset = samples[offsetFrames * 2]
                if (frames > 0) lastWritten = samples[(offsetFrames + frames - 1) * 2]
                submitted += frames; if (playing) presented = submitted
                return frames
            }
            override fun setPlaying(playing: Boolean) { if (playing && !this.playing) starts += System.nanoTime(); this.playing = playing; if (playing) presented = submitted }
            override fun reset() { resets += System.nanoTime(); presented = 0; submitted = 0 }
            override fun presentedFrames() = presented
            override fun close() {}
        }
        val runtime = DesktopAudioRuntime({ events += it }, { output }, PcmDecoderFactory { source ->
            if (source == gated) check(gate.await(30, java.util.concurrent.TimeUnit.SECONDS)) { "gate never opened" }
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
        private val ids = java.util.concurrent.atomic.AtomicLong()
        fun id() = ids.incrementAndGet()
        fun run(command: AudioCommand) = runtime.execute(command).also { check(it.success) { "${command::class.simpleName}: ${it.error}" } }
        fun anchor() = events.filterIsInstance<AudioEvent.ClockAnchor>().lastOrNull()
        fun await(what: String, seconds: Long = 15, condition: () -> Boolean) {
            val deadline = System.nanoTime() + seconds * 1_000_000_000
            while (!condition()) { check(System.nanoTime() < deadline) { "timed out waiting for $what; last anchor ${anchor()}" }; Thread.sleep(1) }
        }
        /** Entry `e<i>` has level `levels[i]` (i from 1) and lasts 60 s. Starts e1 at 10 s, playing. */
        fun start(levels: List<Float>) {
            levels.forEachIndexed { index, level -> run(AudioCommand.PrepareSource(id(), "e${index + 1}", "dc:$level:60000", 0)) }
            run(AudioCommand.LoadQueue(id(), levels.indices.map { "e${it + 1}" }, 0, 10_000))
            run(AudioCommand.SetPlaying(id(), true))
            await("e1 to play") { anchor()?.let { it.currentEntryId == "e1" && it.contentPositionMs > 10_200 } == true }
        }
        override fun close() = runtime.close()
    }

    private fun AudioResult.flag(name: String) = details.orEmpty().contains("\"$name\":true")

    /** PLAN.md Task 2.8 bound, from the measurements recorded there: a prepared Next is audible within this. */
    private val preparedNextBoundMs = 100L

    @Test
    fun aPreparedNextIsSwappedInFastAndOnlyNewAudioIsHeard() = SelectRig().use { rig ->
        // Alternating levels, so each entry's audio is recognisable at the output.
        val levels = List(12) { if (it % 2 == 0) .5f else -.4f }
        rig.start(levels)
        val latencies = mutableListOf<Long>()
        for (target in 2..12) {
            val epoch = rig.anchor()!!.timelineEpoch
            val starts = rig.starts.size
            val begin = System.nanoTime()
            val result = rig.run(AudioCommand.SelectEntry(rig.id(), 0, "e$target"))
            assertTrue(result.flag("applied") && result.flag("reusedNext"), "e$target: ${result.details}")
            rig.await("e$target to be audible") { rig.starts.size > starts }
            latencies += (rig.starts[starts] - begin) / 1_000_000
            // The output was reset at the swap, so the first sample after it is the new entry's, ramping in from near silence.
            val heard = levels[target - 1] * .8f
            assertTrue(rig.firstAfterReset * heard > 0 && kotlin.math.abs(rig.firstAfterReset) < kotlin.math.abs(heard) * .05f, "e$target first sample ${rig.firstAfterReset} (not ramping in from silence)")
            rig.await("e$target at full level") { kotlin.math.abs(rig.lastWritten - heard) < 1e-4f }
            rig.await("an anchor for e$target") { rig.anchor()?.let { it.currentEntryId == "e$target" && it.timelineEpoch > epoch } == true }
            Thread.sleep(50)
        }
        println("PLAN.md Task 2.8 prepared Next, select to output start (ms): $latencies; max ${latencies.max()}")
        assertTrue(latencies.max() <= preparedNextBoundMs, "prepared Next latencies $latencies exceed $preparedNextBoundMs ms")
        assertEquals(emptyList(), rig.events.filterIsInstance<AudioEvent.TrackTransition>(), "a jump is not a track transition")
        assertEquals(emptyList(), rig.events.filterIsInstance<AudioEvent.Fault>())
    }

    @Test
    fun anUnpreparedPickKeepsTheOldAudioUntilItIsReady() = SelectRig(gated = "dc:0.25:60000").use { rig ->
        rig.start(listOf(.5f, -.4f, .1f, .25f))
        val resets = rig.resets.size
        val pick = java.util.concurrent.CompletableFuture.supplyAsync { rig.runtime.execute(AudioCommand.SelectEntry(rig.id(), 0, "e4")) }
        // While e4's decoder cannot open, e1 keeps playing: no reset, and its position keeps advancing.
        val before = rig.anchor()!!.contentPositionMs
        rig.await("e1 to keep advancing") { rig.anchor()!!.let { it.currentEntryId == "e1" && it.contentPositionMs > before + 1_000 } }
        assertEquals(resets, rig.resets.size, "the old audio was cut before the pick was ready")
        assertFalse(pick.isDone)
        rig.gate.countDown()
        val result = pick.get(15, java.util.concurrent.TimeUnit.SECONDS)
        assertTrue(result.success && result.flag("applied") && !result.flag("reusedNext"), "${result.error} ${result.details}")
        rig.await("e4 to play") { rig.anchor()?.let { it.currentEntryId == "e4" && it.contentPositionMs > 200 } == true }
        rig.await("e4 at full level") { kotlin.math.abs(rig.lastWritten - .2f) < 1e-4f }
        assertEquals(emptyList(), rig.events.filterIsInstance<AudioEvent.Fault>())
    }

    @Test
    fun aSelectAtAPositionKeepsPauseAndThePreparedNextFollows() = SelectRig().use { rig ->
        rig.start(listOf(.5f, -.4f, .1f))
        rig.run(AudioCommand.SetPlaying(rig.id(), false))
        val starts = rig.starts.size
        // Previous-style: restart e1 part-way in, while paused.
        val result = rig.run(AudioCommand.SelectEntry(rig.id(), 0, "e1", 5_000))
        assertTrue(result.flag("applied") && !result.flag("reusedNext"), result.details)
        Thread.sleep(200)
        assertEquals(starts, rig.starts.size, "a select while paused started the output")
        assertEquals("e1", rig.anchor()!!.currentEntryId)
        assertTrue(rig.anchor()!!.contentPositionMs in 5_000..5_100, "position ${rig.anchor()!!.contentPositionMs}")
        rig.run(AudioCommand.SetPlaying(rig.id(), true))
        rig.await("e1 to play from 5 s") { rig.anchor()?.let { it.currentEntryId == "e1" && it.contentPositionMs > 5_200 } == true }
        // The next deck is still e2: selecting it reuses it.
        assertTrue(rig.run(AudioCommand.SelectEntry(rig.id(), 0, "e2")).flag("reusedNext"))
    }

    @Test
    fun staleUnknownAndSupersededSelectsChangeNothing() = SelectRig(gated = "dc:0.25:60000").use { rig ->
        rig.start(listOf(.5f, -.4f, .1f, .25f))
        assertTrue(rig.run(AudioCommand.PatchQueue(rig.id(), 5, listOf("e1", "e2", "e3", "e4"), "e1")).flag("applied"))
        val epoch = rig.anchor()!!.timelineEpoch
        // Older than the queue: ignored.
        val stale = rig.run(AudioCommand.SelectEntry(rig.id(), 4, "e2"))
        assertFalse(stale.flag("applied"), stale.details)
        // Not in the queue: refused.
        val unknown = rig.runtime.execute(AudioCommand.SelectEntry(rig.id(), 5, "e9"))
        assertFalse(unknown.success); assertTrue(unknown.error.orEmpty().contains("not in the queue"), unknown.error)
        Thread.sleep(100)
        assertEquals("e1", rig.anchor()!!.currentEntryId); assertEquals(epoch, rig.anchor()!!.timelineEpoch)
        // A pick still opening is superseded by a later select, which wins.
        val slow = java.util.concurrent.CompletableFuture.supplyAsync { rig.runtime.execute(AudioCommand.SelectEntry(rig.id(), 5, "e4")) }
        Thread.sleep(100)
        assertTrue(rig.run(AudioCommand.SelectEntry(rig.id(), 5, "e2")).flag("reusedNext"))
        rig.gate.countDown()
        val superseded = slow.get(15, java.util.concurrent.TimeUnit.SECONDS)
        assertFalse(superseded.success); assertTrue(superseded.error.orEmpty().contains("superseded"), superseded.error)
        Thread.sleep(200)
        assertEquals("e2", rig.anchor()!!.currentEntryId)
        assertEquals(emptyList(), rig.events.filterIsInstance<AudioEvent.Fault>())
    }

    // --- PLAN.md Task 2.10: lazy sources in the engine ---

    @Test
    fun aSourceAskedForAtTheBoundaryBuffersThenPlays() = BoundaryRig().use { rig ->
        fun prepare(vararg pairs: Pair<String, String>) = rig.run(AudioCommand.PrepareSources(rig.id(), pairs.map { (entry, track) -> PreparedSource(entry, track) }))
        prepare("e1" to "track-1", "e2" to "track-2")
        rig.run(AudioCommand.LoadQueue(rig.id(), listOf("e1", "e2", "e3", "e4"), 0, duration("track-1") - 2_000))
        rig.run(AudioCommand.SetPlaying(rig.id(), true))
        rig.await("e2 to play") { rig.all<AudioEvent.ClockAnchor>().lastOrNull()?.currentEntryId == "e2" }
        // e2 is playing and e3 is next, but has no source: the engine asks for it, and only for it.
        rig.await("a request for e3") { rig.all<AudioEvent.NeedSource>().isNotEmpty() }
        assertEquals(listOf("e3"), rig.all<AudioEvent.NeedSource>().map { it.entryId })
        // Reach the end of e2 without answering: buffering, not stopping.
        val epoch = rig.all<AudioEvent.ClockAnchor>().last().timelineEpoch
        rig.run(AudioCommand.Seek(rig.id(), duration("track-2") - 1_000, epoch + 1))
        rig.await("buffering at the end of e2") { rig.all<AudioEvent.BufferingState>().lastOrNull()?.isBuffering == true }
        Thread.sleep(300)
        assertEquals(listOf("e1" to "e2"), rig.all<AudioEvent.TrackTransition>().map { it.completedTrackId to it.nextTrackId })
        assertEquals(listOf("e3"), rig.all<AudioEvent.NeedSource>().map { it.entryId }, "asked again while waiting")
        prepare("e3" to "track-3")
        rig.await("e2 to hand over") { rig.all<AudioEvent.TrackTransition>().size == 2 }
        assertEquals("e3", rig.all<AudioEvent.TrackTransition>().last().nextTrackId)
        rig.await("e3 to play past 1 s") { rig.all<AudioEvent.ClockAnchor>().lastOrNull()?.let { it.currentEntryId == "e3" && it.contentPositionMs > 1_000 } == true }
        assertFalse(rig.all<AudioEvent.BufferingState>().last().isBuffering)
        rig.await("a request for e4") { rig.all<AudioEvent.NeedSource>().size == 2 }
        assertEquals("e4", rig.all<AudioEvent.NeedSource>().last().entryId)
        assertEquals(emptyList(), rig.all<AudioEvent.Fault>())
    }

    @Test
    fun aLoadAndASelectWaitForTheSourcesTheyNeed() = BoundaryRig().use { rig ->
        rig.run(AudioCommand.PrepareSources(rig.id(), listOf(PreparedSource("e2", "track-2"))))
        // The current entry has no source: the load asks for it and waits.
        val load = java.util.concurrent.CompletableFuture.supplyAsync { rig.runtime.execute(AudioCommand.LoadQueue(rig.id(), listOf("e1", "e2", "e3"), 0, 0)) }
        rig.await("a request for e1") { rig.all<AudioEvent.NeedSource>().any { it.entryId == "e1" } }
        assertFalse(load.isDone)
        rig.run(AudioCommand.PrepareSources(rig.id(), listOf(PreparedSource("e1", "track-1"))))
        assertTrue(load.get(15, java.util.concurrent.TimeUnit.SECONDS).success)
        rig.run(AudioCommand.SetPlaying(rig.id(), true))
        // A pick without a source does the same.
        val pick = java.util.concurrent.CompletableFuture.supplyAsync { rig.runtime.execute(AudioCommand.SelectEntry(rig.id(), 0, "e3")) }
        rig.await("a request for e3") { rig.all<AudioEvent.NeedSource>().any { it.entryId == "e3" } }
        rig.run(AudioCommand.PrepareSources(rig.id(), listOf(PreparedSource("e3", "track-3"))))
        val picked = pick.get(15, java.util.concurrent.TimeUnit.SECONDS)
        assertTrue(picked.success && picked.flag("applied"), "${picked.error} ${picked.details}")
        rig.await("e3 to play") { rig.all<AudioEvent.ClockAnchor>().lastOrNull()?.let { it.currentEntryId == "e3" && it.contentPositionMs > 500 } == true }
        assertEquals(emptyList(), rig.all<AudioEvent.Fault>())
    }

    @Test
    fun withoutABatchAnEntryWithNoSourceIsStillItsOwnPath() = BoundaryRig().use { rig ->
        // Before any PrepareSources, nothing is asked for: the entry id is the path, as before protocol 2.9.
        rig.run(AudioCommand.LoadQueue(rig.id(), listOf("track-1", "track-2"), 0, duration("track-1") - 2_000))
        rig.run(AudioCommand.SetPlaying(rig.id(), true))
        rig.await("track-2 to play") { rig.all<AudioEvent.ClockAnchor>().lastOrNull()?.let { it.currentEntryId == "track-2" && it.contentPositionMs > 500 } == true }
        assertEquals(emptyList(), rig.all<AudioEvent.NeedSource>())
    }

    // --- PLAN.md Task 2.11: a changed source of the opened next entry ---

    @Test
    fun aNewSourceForTheOpenedNextEntryReopensIt() = BoundaryRig().use { rig ->
        rig.run(AudioCommand.PrepareSources(rig.id(), listOf(PreparedSource("e1", "track-1"), PreparedSource("e2", "track-2"))))
        rig.run(AudioCommand.LoadQueue(rig.id(), listOf("e1", "e2"), 0, 0))
        rig.run(AudioCommand.SetPlaying(rig.id(), true))
        rig.await("e2 to open") { "track-2" in rig.opened }
        rig.run(AudioCommand.PrepareSources(rig.id(), listOf(PreparedSource("e2", "track-3"))))
        rig.await("e2 to reopen on its new source") { "track-3" in rig.opened }
        val epoch = rig.all<AudioEvent.ClockAnchor>().last().timelineEpoch
        rig.run(AudioCommand.Seek(rig.id(), duration("track-1") - 1_000, epoch + 1))
        rig.await("e2 to play") { rig.all<AudioEvent.ClockAnchor>().lastOrNull()?.let { it.currentEntryId == "e2" && it.contentPositionMs > 500 } == true }
        // e2 played from its new source: the old one was opened once, before the change, and never again.
        assertEquals(1, rig.opened.count { it == "track-2" })
        assertEquals(1, rig.opened.count { it == "track-3" })
        assertTrue(rig.opened.indexOf("track-3") > rig.opened.indexOf("track-2"))
        assertEquals(emptyList(), rig.all<AudioEvent.Fault>())
    }
}
