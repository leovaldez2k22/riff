package com.musicglass.desktop

import com.musicglass.desktop.audio.DesktopDspControls
import com.musicglass.desktop.audio.NightModePreset
import com.musicglass.desktop.audio.VocalClarityLevel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Wave D, audio worker and IPC hardening (Riff Desktop 0.50.0): protocol 2.26's Riff+ DSP frame and live-edge command
 * (T9.1/AUDIO-13/BOOT-05), the queue, blend, seek, restart and shutdown failures (T9.2/AUDIO-06/07/09/10/12/21/24), the
 * account-switch `AccountAudioUnavailable` retry (T9.3/AUDIO-08/HOST-04), the device-open, idle and crossfade fixes
 * (AUDIO-03/14/17). Everything is headless: no device, window or child process beyond the existing bridge fixture.
 */
class WaveDAudioWorkerHardeningTest {

    private fun tempDir(prefix: String): File = kotlin.io.path.createTempDirectory(prefix).toFile()

    private fun await(what: String, seconds: Long = 20, condition: () -> Boolean) {
        val deadline = System.nanoTime() + seconds * 1_000_000_000
        while (!condition()) {
            check(System.nanoTime() < deadline) { "timed out waiting for $what" }
            Thread.sleep(5)
        }
    }

    private fun diagnostics(runtime: DesktopAudioRuntime, id: Long = 1): kotlinx.serialization.json.JsonObject =
        Json.parseToJsonElement(checkNotNull(runtime.execute(AudioCommand.QueryDiagnostics(id)).details)).jsonObject

    // --- T9.1 / AUDIO-13: the Riff+ output controls travel to the worker's Float32 thread ---------------------------

    @Test
    fun dspControlsRoundTripOnTheWireAndReachTheWorker() {
        val root = tempDir("wave-d-dsp-")
        try {
            val command = AudioCommand.SetCanonicalDSP(7L, EqualizerConfig(), 1f, 1f, false,
                nightMode = "strong", vocalClarity = "6",
                spatialAudioEnabled = true, headphonesActive = true, singStemsActive = true)
            val bytes = ByteArrayOutputStream().also { AudioIpcTransport.writeCommand(DataOutputStream(it), command) }.toByteArray()
            val read = AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(bytes)))
            assertEquals(command, read, "the 2.26 DSP frame must round-trip every Riff+ field")

            // A 2.26 frame cannot carry an unknown preset key: corrupt is refused, never silently "off".
            assertFailsWith<IllegalArgumentException> {
                AudioCommand.SetCanonicalDSP(1L, EqualizerConfig(), nightMode = "sleepy")
            }
            assertFailsWith<IllegalArgumentException> {
                AudioCommand.SetCanonicalDSP(1L, EqualizerConfig(), vocalClarity = "loud")
            }

            DesktopAudioRuntime({}, { TestPcmOutput() }, TestDecoderFactory, analysisDirectory = File(root, "automix")).use { runtime ->
                assertTrue(runtime.execute(AudioCommand.Handshake(1, AudioProtocol.BUILD_ID, 0)).success)
                assertTrue(runtime.execute(read).success)
                val details = diagnostics(runtime, 2)
                assertEquals("strong", details.getValue("nightMode").jsonPrimitive.content)
                assertEquals("6", details.getValue("vocalClarity").jsonPrimitive.content)
                assertTrue(details.getValue("spatialAudioEnabled").jsonPrimitive.boolean)
                assertTrue(details.getValue("headphonesActive").jsonPrimitive.boolean)
                assertTrue(details.getValue("singStemsActive").jsonPrimitive.boolean)
                // BOOT-05 / AUDIO-06 / AUDIO-21 health keys exist even outside the real worker process.
                assertTrue(details.containsKey("workerReadyMs"))
                assertTrue(details.containsKey("droppedEvents"))
                assertTrue(details.containsKey("droppedCommands"))
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun anOlderDspFrameCanNeverUndoANewerOne() {
        val dsp = FloatDesktopDsp()
        dsp.applyControls(DesktopDspControls(nightMode = NightModePreset.Strong, vocalClarity = VocalClarityLevel.Plus9), 12)
        dsp.applyControls(DesktopDspControls(spatialAudioEnabled = true), 11)
        assertEquals(NightModePreset.Strong, dsp.appliedControls.nightMode, "an older generation was applied over a newer one")
        assertEquals(VocalClarityLevel.Plus9, dsp.appliedControls.vocalClarity)
        assertFalse(dsp.appliedControls.spatialAudioEnabled)
        // The worker-process mirror the DSP reads is kept in step for diagnostics.
        assertEquals(NightModePreset.Strong, com.musicglass.desktop.audio.DesktopSoundEffects.nightMode)
        com.musicglass.desktop.audio.DesktopSoundEffects.reset()
    }

    @Test
    fun seekToLiveRoundTripsAndAnswersCleanly() {
        val bytes = ByteArrayOutputStream().also { AudioIpcTransport.writeCommand(DataOutputStream(it), AudioCommand.SeekToLive(21L)) }.toByteArray()
        assertEquals(AudioCommand.SeekToLive(21L), AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(bytes))))
        val root = tempDir("wave-d-live-")
        try {
            DesktopAudioRuntime({}, { TestPcmOutput() }, TestDecoderFactory, analysisDirectory = File(root, "automix")).use { runtime ->
                assertTrue(runtime.execute(AudioCommand.Handshake(1, AudioProtocol.BUILD_ID, 0)).success)
                val result = runtime.execute(AudioCommand.SeekToLive(2))
                assertTrue(result.success, "a source with no live edge must answer cleanly: ${result.error}")
                val details = Json.parseToJsonElement(checkNotNull(result.details)).jsonObject
                assertFalse(details.getValue("live").jsonPrimitive.boolean)
                assertFalse(details.getValue("applied").jsonPrimitive.boolean)
            }
        } finally {
            root.deleteRecursively()
        }
    }

    // --- AUDIO-06: the worker's reliable queue never throws on the mixer or command threads -------------------------

    @Test
    fun aStalledWorkerQueueDropsOldEventsWithoutThrowing() {
        val queue = WorkerEventQueue(16)
        repeat(300) { index ->
            assertTrue(queue.offer(AudioIpcTransport.IpcMessage.Event(AudioEvent.BufferingState(index + 1L, 0, true, 0L))))
        }
        assertTrue(queue.droppedEvents.get() > 0, "a stalled writer must drop and count events")
        assertTrue(queue.size <= 16, "the queue kept more than its capacity")
        assertEquals(0L, queue.droppedResults.get(), "results must survive while events can be dropped")

        // Priority: a full queue of results drops its oldest result rather than a waiter's answer being silently lost
        // behind events (results are what blocked callers wait for; there were no events to drop here).
        val results = WorkerEventQueue(4)
        repeat(4) { index -> results.offer(AudioIpcTransport.IpcMessage.Result(AudioResult(index + 1L, true, 0))) }
        results.offer(AudioIpcTransport.IpcMessage.Event(AudioEvent.BufferingState(9L, 0, true, 0L)))
        assertEquals(1L, results.droppedResults.get())
        assertEquals(0L, results.droppedEvents.get())
    }

    @Test
    fun anIdleWorkerQueueWakesOnDemandAndOnShutdown() {
        val queue = WorkerEventQueue(8)
        val woke = CompletableFuture.supplyAsync { queue.take() }
        Thread.sleep(100)
        assertFalse(woke.isDone, "take() must block, not poll")
        queue.wake()
        assertNull(woke.get(5, TimeUnit.SECONDS), "a wake carries no message")
        queue.offer(AudioIpcTransport.IpcMessage.Event(AudioEvent.BufferingState(1, 0, true, 0)))
        assertEquals(1L, queue.take()?.let { (it as AudioIpcTransport.IpcMessage.Event).event.sequenceNumber })
        assertTrue(queue.isEmpty)
    }

    // --- AUDIO-07: a blocked host never turns into a false WORKER_LOST ---------------------------------------------

    @Test
    fun manyBlockedRouteAndFaultEventsNeverReportWorkerLost() {
        var emit: (AudioEvent) -> Unit = {}
        DesktopAudioBridge(runtimeFactory = { sink ->
            emit = sink
            DesktopAudioRuntime(sink, { TestPcmOutput() }, TestDecoderFactory)
        }).use { bridge ->
            assertTrue(bridge.sendCommand(AudioCommand.Handshake(bridge.nextId(), AudioProtocol.BUILD_ID, 0)).success)
            // 129 = one more than the route buffer (replay 1 + 128). Before, this threw on the reader thread and the
            // bridge reported WORKER_LOST for a healthy worker.
            repeat(129) { index -> emit(AudioEvent.OutputRoute(index + 1L, 0, 1, "endpoint-$index", true, false, 0.5f)) }
            assertNull(bridge.faultEvent.value, "a blocked route collector must not produce a fault")
            assertEquals(0L, bridge.droppedFaultEvents)
            assertEquals(129L, bridge.outputRoutes.replayCache.first().sequenceNumber, "DROP_OLDEST keeps the newest route")

            // Faults: 70 = more than replay 1 + 64 with a blocked collector. Dropped and counted, never thrown.
            val collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val collectorStarted = CountDownLatch(1)
            val releaseCollector = CountDownLatch(1)
            val collectorJob = collectorScope.launch {
                bridge.faultEvents.collect {
                    collectorStarted.countDown()
                    releaseCollector.await(10, TimeUnit.SECONDS)
                }
            }
            try {
                emit(AudioEvent.Fault(1L, 0, "OUTPUT_MONITOR_FAILED", "blocked", false))
                assertTrue(collectorStarted.await(5, TimeUnit.SECONDS), "fault collector did not start")
                repeat(70) { index -> emit(AudioEvent.Fault(index + 2L, 0, "OUTPUT_MONITOR_FAILED", "blocked", false)) }
                assertTrue(bridge.droppedFaultEvents > 0, "a full fault buffer must be counted")
                assertEquals("OUTPUT_MONITOR_FAILED", bridge.faultEvent.value?.errorCode)
            } finally {
                releaseCollector.countDown()
                collectorJob.cancel()
                collectorScope.cancel()
            }
        }
    }

    // --- AUDIO-09: a short incoming block mid-blend keeps playing ---------------------------------------------------

    @Test
    fun aShortIncomingReadMidBlendDoesNotHaltPlayback() {
        val root = tempDir("wave-d-blend-")
        val anchors = CopyOnWriteArrayList<AudioEvent.ClockAnchor>()
        val transitions = CopyOnWriteArrayList<AudioEvent.TrackTransition>()
        val faults = CopyOnWriteArrayList<AudioEvent.Fault>()
        val duration = FixtureTracks.all.first().durationMs
        val mixer = DesktopDualDeckMixer(
            outputFactory = { TestPcmOutput() },
            decoderFactory = TestDecoderFactory,
            onClockAnchor = { anchors += it },
            onTrackTransition = { transitions += it },
            onFault = { faults += it },
            analysisDirectory = File(root, "automix"),
        )
        try {
            // An 8 s crossfade and a start 3 s before the end put the blend in its window at once, with room for
            // several clock anchors while the incoming deck returns short blocks.
            mixer.setCrossfade(true, 8_000)
            mixer.loadQueue(listOf("track-1", "track-2"), startIndex = 0, startPositionMs = duration - 3_000, crossfade = true)
            val incoming = checkNotNull(mixer.secondaryDeck()) { "the next deck was not prepared" }
            // AUDIO-09: the decoder returns fewer frames than the mixer asked for, as a concurrent seek can force.
            incoming.shortReadLimit = 1
            mixer.setPlaying(true)
            await("the incoming entry to be presented during the blend", 20) {
                anchors.any { it.secondaryEntryId == "track-2" }
            }
            // The blend may start before the 4,800-frame pre-roll has started the device; wait for sound, not just state.
            await("the output to keep running through the short reads", 20) { mixer.isPlaying() }
            assertEquals(emptyList(), faults.toList(), "a short read is not a fault")

            // The race is over: normal reads resume and the handoff to the incoming entry completes.
            incoming.shortReadLimit = 0
            await("the handoff to the next entry", 20) { transitions.any { it.nextTrackId == "track-2" } }
            await("the incoming entry playing", 20) {
                anchors.lastOrNull()?.let { it.currentEntryId == "track-2" && it.contentPositionMs > 200 } == true
            }
            assertTrue(mixer.isPlaying())
            assertEquals(emptyList(), faults.toList())
        } finally {
            mixer.close()
            root.deleteRecursively()
        }
    }

    // --- AUDIO-10: back-to-back seeks supersede cleanly -------------------------------------------------------------

    /** A decoder whose seek blocks until released, so a second seek arrives while the first is in flight. */
    private class GatedSeekDecoder(private val entered: CountDownLatch, private val gate: CountDownLatch) : PcmDecoder {
        override val durationMs = 60_000L
        private var frame = 0L
        @Volatile var seeks = 0
        override fun read(target: FloatArray, frames: Int): Int {
            val count = minOf(frames.toLong(), durationMs * 48 - frame).coerceAtLeast(0).toInt()
            for (i in 0 until count * 2) target[i] = .01f
            frame += count
            return count
        }
        override fun seek(frame: Long): Long {
            seeks++
            entered.countDown()
            gate.await(30, TimeUnit.SECONDS)
            this.frame = frame
            return frame
        }
        override fun close() {}
    }

    @Test
    fun backToBackSeeksSupersedeTheFirstCleanly() {
        val entered = CountDownLatch(1)
        val gate = CountDownLatch(1)
        val deck = BufferedAudioDeck("seek-supersede", PcmDecoderFactory { GatedSeekDecoder(entered, gate) })
        try {
            deck.durationMs
            val first = CompletableFuture.supplyAsync { runCatching { deck.seekTo(100) } }
            assertTrue(entered.await(10, TimeUnit.SECONDS), "the decoder never started the first seek")
            val second = CompletableFuture.supplyAsync { deck.seekTo(200) }
            TimeUnit.MILLISECONDS.sleep(50)
            gate.countDown()
            assertEquals(200L, second.get(30, TimeUnit.SECONDS), "the newest target did not win")
            val failure = first.get(30, TimeUnit.SECONDS).exceptionOrNull()
            assertNotNull(failure, "the superseded seek must not report success")
            assertTrue(generateSequence(failure) { it.cause }.any { it is SeekSuperseded },
                "the superseded seek did not carry the clean marker: $failure")
        } finally {
            gate.countDown()
            deck.close()
        }
    }

    @Test
    fun theWorkerReportsASupersededSeekAsACommandCodeNotAFailureText() {
        val root = tempDir("wave-d-seek-")
        val entered = CountDownLatch(1)
        val gate = CountDownLatch(1)
        val runtime = DesktopAudioRuntime({}, { TestPcmOutput() },
            PcmDecoderFactory { GatedSeekDecoder(entered, gate) }, analysisDirectory = File(root, "automix"))
        try {
            assertTrue(runtime.execute(AudioCommand.Handshake(1, AudioProtocol.BUILD_ID, 0)).success)
            assertTrue(runtime.execute(AudioCommand.LoadQueue(2, listOf("gated-seek"))).success)
            val first = CompletableFuture.supplyAsync { runtime.execute(AudioCommand.Seek(3, 1_000, 2)) }
            assertTrue(entered.await(10, TimeUnit.SECONDS))
            val second = CompletableFuture.supplyAsync { runtime.execute(AudioCommand.Seek(4, 2_000, 3)) }
            TimeUnit.MILLISECONDS.sleep(80)
            gate.countDown()
            val superseded = first.get(30, TimeUnit.SECONDS)
            assertFalse(superseded.success)
            val code = Json.parseToJsonElement(checkNotNull(superseded.details)).jsonObject.getValue("errorCode").jsonPrimitive.content
            assertEquals("SEEK_SUPERSEDED", code, "PlaybackController recognises this as a clean no-op")
            assertTrue(second.get(30, TimeUnit.SECONDS).success)
        } finally {
            gate.countDown()
            runtime.close()
            root.deleteRecursively()
        }
    }

    // --- AUDIO-12: restarting never holds the lifecycle lock while the old worker dies ------------------------------

    @Test
    fun restartWorkerStopsTheOldProcessOutsideTheLifecycleLock() {
        val classpath = System.getProperty("riff.test.runtime.classpath.file") ?: return
        val stopping = CountDownLatch(1)
        val release = CountDownLatch(1)
        try {
            DesktopAudioBridge(
                workerClassPath = File(classpath).readText(),
            workerMainClass = BridgeRestartFixture::class.java.name,
            workerNativeDirectory = { null },
            stopWorkerProcess = { process ->
                stopping.countDown()
                release.await(30, TimeUnit.SECONDS)
                process.destroyForcibly()
                process.waitFor(10, TimeUnit.SECONDS)
            },
        ).use { bridge ->
            assertTrue(bridge.sendCommand(AudioCommand.Handshake(bridge.nextId(), AudioProtocol.BUILD_ID, 0), 20).success)
            val restart = CompletableFuture.supplyAsync { runCatching { bridge.restartWorker() } }
            assertTrue(stopping.await(30, TimeUnit.SECONDS), "the old process was never stopped")
            // While the old process is being stopped, the lifecycle lock must be free: a reader on another thread
            // (here, connectionGeneration) returns at once instead of waiting for the process to die.
            val started = System.nanoTime()
            bridge.connectionGeneration
            val waited = (System.nanoTime() - started) / 1_000_000
            assertTrue(waited < 2_000, "the lifecycle lock was held for ${waited}ms by the old process's waitFor")
            release.countDown()
            assertNull(restart.get(60, TimeUnit.SECONDS).exceptionOrNull(), "the restart failed")
            assertTrue(bridge.sendCommand(AudioCommand.Handshake(bridge.nextId(), AudioProtocol.BUILD_ID, 0), 20).success,
                "the replacement connection does not answer")
        }
        } finally {
            release.countDown()
        }
    }

    // --- AUDIO-21: a full command queue counts Automix completions instead of discarding them silently --------------

    @Test
    fun aFullCommandQueueCountsDroppedCompletions() {
        val writing = CountDownLatch(1)
        val release = CountDownLatch(1)
        val output = object : PcmOutput {
            override val sampleRate = 48000
            override val channels = 2
            @Volatile private var presented = 0L
            private var submitted = 0L
            private var playing = false
            override fun write(samples: FloatArray, offsetFrames: Int, frames: Int): Int {
                writing.countDown()
                release.await(30, TimeUnit.SECONDS)
                submitted += frames
                if (playing) presented = submitted
                return frames
            }
            override fun setPlaying(playing: Boolean) { this.playing = playing; if (playing) presented = submitted }
            override fun reset() { presented = 0; submitted = 0 }
            override fun presentedFrames() = presented
            override fun close() {}
        }
        val mixer = DesktopDualDeckMixer(outputFactory = { output }, decoderFactory = TestDecoderFactory)
        try {
            mixer.loadQueue(listOf("track-1"))
            mixer.requestPlaying(true)
            assertTrue(writing.await(10, TimeUnit.SECONDS), "the mixer never started rendering")
            // The mixer is stalled in the device write: 64 completions fill the queue, the next one has nowhere to go.
            repeat(65) { mixer.postWorkerCommand {} }
            assertTrue(mixer.droppedCommandCount() > 0, "a full queue must count its dropped completions")
            release.countDown()
            mixer.setPlaying(false)
            assertFalse(mixer.isPlaying())
        } finally {
            release.countDown()
            mixer.close()
        }
    }

    // --- AUDIO-24: a worker shutdown cancels in-flight Automix within the bridge's budget ---------------------------

    @Test
    fun workerShutdownCancelsInFlightAutomixWithinBudget() {
        val root = tempDir("wave-d-automix-")
        val runtime = DesktopAudioRuntime({}, { TestPcmOutput() }, TestDecoderFactory, analysisDirectory = File(root, "automix"))
        try {
            assertTrue(runtime.execute(AudioCommand.Handshake(1, AudioProtocol.BUILD_ID, 0)).success)
            assertTrue(runtime.execute(AudioCommand.SetBlend(2, com.musicglass.desktop.automix.BlendMode.Smart, 6_000, true)).success)
            assertTrue(runtime.execute(AudioCommand.LoadQueue(3, listOf("track-1", "track-2"), 0, 0, 0, true)).success)
            assertTrue(runtime.execute(AudioCommand.SetPlaying(4, true)).success)
            await("the Automix pass to be in flight") {
                val state = diagnostics(runtime, 5).getValue("blendAnalysis").jsonPrimitive.content
                state.contains("WaitingForAcquiredAudio") || state.contains("Analysing")
            }
            val started = System.nanoTime()
            assertTrue(runtime.execute(AudioCommand.Shutdown(6)).success)
            val shutdownMs = (System.nanoTime() - started) / 1_000_000
            assertTrue(shutdownMs < 1_000, "Shutdown took ${shutdownMs}ms; analysis was not cancelled first")
            assertEquals("Idle", diagnostics(runtime, 7).getValue("blendAnalysis").jsonPrimitive.content,
                "the in-flight Automix pass was not cancelled by Shutdown")
            runtime.close()
            val closeMs = (System.nanoTime() - started) / 1_000_000
            assertTrue(closeMs < 3_000, "the worker's exit path took ${closeMs}ms, beyond its 3 s analysis deadline")
        } finally {
            runtime.close()
            root.deleteRecursively()
        }
    }

    // --- AUDIO-08: same-scope rotation retries transparently, cross-scope stays refused -----------------------------

    private class RecordingAccountClient(private val label: String) : WorkerMusicSessions.AccountAudioClient {
        val opens = AtomicInteger()
        @Volatile var closed = false
        @Volatile var whileOpen: (() -> Unit)? = null
        override fun open(id: String): CachedByteSource {
            opens.incrementAndGet()
            whileOpen?.invoke()
            return emptyAccountBytes()
        }
        override fun close() { closed = true }
        override fun toString() = "RecordingAccountClient($label)"
    }

    private fun sessionsWithClients(clients: MutableList<RecordingAccountClient>): WorkerMusicSessions =
        WorkerMusicSessions({ secret, _ ->
            RecordingAccountClient(musicScopeFor(secret.syncId)).also { clients += it }
        })

    @Test
    fun aSameScopeRotationMidOpenRetriesTransparently() {
        val clients = CopyOnWriteArrayList<RecordingAccountClient>()
        val sessions = sessionsWithClients(clients)
        val scope = musicScopeFor("A")
        try {
            assertTrue(sessions.update(AudioCommand.MusicSessionUpdate(1, 1, fakeMusicSession("A", "one"))))
            // A cookie/session rotation for the same account lands while the decoder is opening.
            clients[0].whileOpen = { sessions.update(AudioCommand.MusicSessionUpdate(2, 2, fakeMusicSession("A", "two"))) }
            val source = sessions.open(scope, "fx000000001")
            try {
                assertEquals(2, clients.size, "the open did not retry against the newly installed client")
                assertEquals(1, clients[1].opens.get(), "the retry did not use the new client")
                assertTrue(clients[0].closed, "the rotated client is closed once its in-flight open returns")
                assertFalse(clients[1].closed, "the current client was closed")
            } finally {
                source.close()
            }
        } finally {
            sessions.close()
        }
    }

    @Test
    fun aCrossScopeRotationIsStillRefusedImmediately() {
        val clients = CopyOnWriteArrayList<RecordingAccountClient>()
        val sessions = sessionsWithClients(clients)
        val scope = musicScopeFor("A")
        assertTrue(sessions.update(AudioCommand.MusicSessionUpdate(1, 1, fakeMusicSession("A", "one"))))
        clients[0].whileOpen = { sessions.update(AudioCommand.MusicSessionUpdate(2, 2, fakeMusicSession("B", "other"))) }
        assertFailsWith<AccountAudioUnavailable> { sessions.open(scope, "fx000000001") }
        assertEquals(1, clients[0].opens.get(), "a cross-scope change must never open another account's client")
        assertEquals(2, clients.size)
        assertTrue(clients[0].closed, "the previous account's client was not retired")
        // Account A is gone: its scope cannot be served from account B's session.
        assertFailsWith<AccountAudioUnavailable> { sessions.open(scope, "fx000000001") }
        sessions.close()
    }

    @Test
    fun aRotatedClientStaysOpenUntilItsInFlightOpenReturns() {
        val clients = CopyOnWriteArrayList<RecordingAccountClient>()
        val sessions = sessionsWithClients(clients)
        val scope = musicScopeFor("A")
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        assertTrue(sessions.update(AudioCommand.MusicSessionUpdate(1, 1, fakeMusicSession("A", "one"))))
        clients[0].whileOpen = { entered.countDown(); release.await(20, TimeUnit.SECONDS) }
        val opening = CompletableFuture.supplyAsync { runCatching { sessions.open(scope, "fx000000001") } }
        assertTrue(entered.await(10, TimeUnit.SECONDS))
        assertTrue(sessions.update(AudioCommand.MusicSessionUpdate(2, 2, fakeMusicSession("A", "two"))))
        assertFalse(clients[0].closed, "the rotated client was closed while a decoder was still opening from it")
        release.countDown()
        val source = opening.get(30, TimeUnit.SECONDS).getOrThrow()
        try {
            assertTrue(clients[0].closed, "the deferred close never ran")
            assertEquals(2, clients.size)
        } finally {
            source.close()
            sessions.close()
        }
    }

    // --- HOST-04: ACCOUNT_SESSION_REQUIRED replays the queue once when the lease now matches ------------------------

    @Test
    fun aRequiredSessionFaultReplaysTheQueueOnceWhenTheLeaseMatches() = runBlocking {
        val root = tempDir("wave-d-required-")
        val loads = AtomicInteger()
        var emitEvent: ((AudioEvent) -> Unit)? = null
        val session = fakeMusicSession("HOST04")
        val owner = musicScopeFor(session.syncId)
        val track = FixtureTracks.all.first()
        val entry = QueueEntry("e1", track)
        val bridge = DesktopAudioBridge(
            runtimeFactory = { sink ->
                emitEvent = sink
                val workers = WorkerMusicSessions({ _, _ ->
                    object : WorkerMusicSessions.AccountAudioClient {
                        override fun open(id: String): CachedByteSource = emptyAccountBytes()
                        override fun close() = Unit
                    }
                })
                DesktopAudioRuntime(sink, { TestPcmOutput() }, TestDecoderFactory,
                    analysisDirectory = File(root, "automix"),
                    routeMonitorFactory = IdleTestOutputMonitor, musicSessions = workers)
            },
            onCommand = { if (it is AudioCommand.LoadQueue) loads.incrementAndGet() },
        )
        val host = DesktopHost(
            audioBridge = bridge, directory = root,
            executor = java.util.concurrent.Executor { it.run() },
            audioExecutor = java.util.concurrent.Executor { it.run() },
            initialState = HostSnapshot(currentTrack = track, currentEntryId = "e1", queueEntries = listOf(entry)),
            describeSource = { key, _ -> DurableAudioSource.Provider(key) },
            enableDataLayer = false, searchProvider = { emptyList() },
            accountRuntimeFactory = { dir, hostAccounts, hostScope ->
                DesktopAccountRuntime(dir, hostAccounts, hostScope, FakeMusicBrowser(), FakeMusicVault(),
                    MusicSessionProbe { MusicProbeResult.Accepted(fakeMusicProfile) }, healthWait = {}).also { rt ->
                    assertTrue(runBlocking { rt.sessions.accept(session) }, "the fixture session was not installed")
                }
            },
        )
        try {
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            val emit = checkNotNull(emitEvent)
            val startUpLoads = loads.get()
            assertTrue(startUpLoads >= 1, "the start-up load did not reach the worker")
            emit(AudioEvent.Fault(1, 0, "ACCOUNT_SESSION_REQUIRED", "The session was not installed yet", true, owner, 0))
            await("the bounded replay") { loads.get() > startUpLoads }
            assertEquals("e1", host.snapshot.currentEntryId, "the replay moved the entry")
            // A repeated required fault inside the window does not loop.
            val replays = loads.get()
            emit(AudioEvent.Fault(2, 0, "ACCOUNT_SESSION_REQUIRED", "The session was not installed yet", true, owner, 0))
            Thread.sleep(500)
            assertEquals(replays, loads.get(), "a repeated required fault was replayed again")
        } finally {
            host.close()
            root.deleteRecursively()
        }
    }

    // --- AUDIO-03: a slow device open never blocks a concurrent Pause ----------------------------------------------

    @Test
    fun aSlowDeviceOpenDoesNotBlockAConcurrentPause() {
        val opening = CountDownLatch(1)
        val release = CountDownLatch(1)
        val output = object : PcmOutput {
            override val sampleRate = 48000
            override val channels = 2
            @Volatile private var presented = 0L
            private var submitted = 0L
            private var playing = false
            override fun write(samples: FloatArray, offsetFrames: Int, frames: Int): Int {
                TimeUnit.MILLISECONDS.sleep(1)
                submitted += frames
                if (playing) presented = submitted
                return frames
            }
            override fun setPlaying(playing: Boolean) { this.playing = playing; if (playing) presented = submitted }
            override fun reset() { presented = 0; submitted = 0 }
            override fun presentedFrames() = presented
            override fun close() {}
        }
        val mixer = DesktopDualDeckMixer(outputFactory = {
            opening.countDown()
            release.await(30, TimeUnit.SECONDS) // stands for WASAPI's 2-10 s device open
            output
        }, decoderFactory = TestDecoderFactory)
        try {
            mixer.loadQueue(listOf("track-1"))
            val play = CompletableFuture.supplyAsync { mixer.requestPlaying(true) }
            assertTrue(opening.await(10, TimeUnit.SECONDS), "the device open never started")
            val started = System.nanoTime()
            val pause = mixer.requestPlaying(false)
            val pauseMs = (System.nanoTime() - started) / 1_000_000
            assertTrue(pauseMs < 1_000, "Pause waited ${pauseMs}ms behind the device open")
            pause.get(10, TimeUnit.SECONDS)
            release.countDown()
            play.get(30, TimeUnit.SECONDS)
            mixer.setPlaying(false)
            assertFalse(mixer.isPlaying())
        } finally {
            release.countDown()
            mixer.close()
        }
    }

    // --- AUDIO-14: the decode deck waits on a monitor, it does not poll ---------------------------------------------

    @Test
    fun aFullDecodeDeckWaitsOnAMonitorAndWakesForARead() {
        val before = Thread.getAllStackTraces().keys.filter { it.name == "RiffDecodeDeck" && it.isAlive }.toSet()
        val deck = BufferedAudioDeck("track-1", TestDecoderFactory)
        try {
            deck.durationMs
            val thread = checkNotNull(Thread.getAllStackTraces().keys.firstOrNull { it.name == "RiffDecodeDeck" && it.isAlive && it !in before }) {
                "the decode thread was not found"
            }
            // With Thread.sleep(2) the thread is nearly always TIMED_WAITING; a monitor wait is WAITING.
            await("the full deck to wait on its monitor", 10) { thread.state == Thread.State.WAITING }
            val available = deck.availableFrames
            val target = FloatArray(2048)
            assertTrue(deck.readInto(target, 1024) > 0)
            // The read frees room: the deck must be woken and refill to full, not sleep out a poll interval.
            await("the deck to refill after a read", 10) { deck.availableFrames >= available }
        } finally {
            deck.close()
        }
    }

    // --- AUDIO-17: crossfade gains are computed once per frame and shared by both channels --------------------------

    @Test
    fun crossfadeGainsMatchTheCosineCurveOnBothChannels() {
        val incoming = floatArrayOf(1f, 1f)
        for (step in 0..100) {
            val progress = step / 100.0
            val frame = floatArrayOf(1f, 1f)
            mixPlainCrossfadeFrame(frame, 0, incoming, 0, true, progress)
            assertEquals(frame[0], frame[1], 1e-6f, "the channels diverged at progress $progress")
            assertEquals((cos(progress * PI / 2) + sin(progress * PI / 2)).toFloat(), frame[0], 1e-6f,
                "the frame gain is not the cosine/sine pair at progress $progress")
        }
        val frame = floatArrayOf(1f, -1f)
        mixPlainCrossfadeFrame(frame, 0, incoming, 0, false, 0.0)
        assertEquals(1f, frame[0], 1e-6f)
        assertEquals(-1f, frame[1], 1e-6f)
    }
}
