package com.musicglass.desktop

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** PLAN.md Task 3.7: a slow worker can't freeze the app, and production code doesn't use `runBlocking`. */
class ActorNonBlockingTest {
    /**
     * A worker that takes 30 s to answer Play. The host runs on its production threads (actor and audio lane). While
     * the answer is outstanding, `dispatch` returns at once and other commands still change the state; when it comes,
     * it is applied.
     */
    @Test
    fun aWorkerThatSleepsThirtySecondsDoesNotFreezeTheHost() {
        val release = CountDownLatch(1)
        val asked = CountDownLatch(1)
        val bridge = DesktopAudioBridge(runtimeFactory = { emit -> DesktopAudioRuntime(emit, { TestPcmOutput() }, TestDecoderFactory) }, onCommand = { command ->
            if (command is AudioCommand.SetPlaying && command.isPlaying) {
                asked.countDown()
                release.await(30, TimeUnit.SECONDS)
            }
        })
        val entries = FixtureTracks.all.map { QueueEntry(song = it) }
        val directory = kotlin.io.path.createTempDirectory("riff-slow-worker-").toFile()
        val host = DesktopHost(audioBridge = bridge, directory = directory,
            initialState = HostSnapshot(currentTrack = entries.first().song, currentEntryId = entries.first().queueId, queueEntries = entries, libraryTracks = FixtureTracks.all),
            describeSource = { key, _ -> DurableAudioSource.Provider(key) }, enableDataLayer = false, searchProvider = { emptyList() })
        try {
            await("the host to start") { host.snapshot.initialized && !host.snapshot.busy }
            host.dispatch(DesktopCommand.SetPlaying(true))
            assertTrue(asked.await(10, TimeUnit.SECONDS), "the worker got Play")

            val started = System.nanoTime()
            host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library))
            host.dispatch(DesktopCommand.SetVolume(0.3f))
            host.dispatch(DesktopCommand.SetGlassQuality(GlassQuality.Frost))
            val dispatched = (System.nanoTime() - started) / 1_000_000
            assertTrue(dispatched < 500, "three dispatches took $dispatched ms")
            // The worker still holds Play, so the host isn't idle: wait for the actor only.
            val idle = host.awaitActor().get(2, TimeUnit.SECONDS)
            assertEquals(WorkspaceRoute.Library, idle.currentRoute, "the actor applied the route while the worker slept")
            assertEquals(0.3f, idle.volume)
            assertEquals(GlassQuality.Frost, idle.glassQuality)
            assertTrue(idle.playWhenReady, "Play is wanted")
            assertFalse(idle.isPlaying, "and not confirmed while the worker sleeps")

            release.countDown()
            await("the late answer to be applied") { host.snapshot.isPlaying && !host.snapshot.busy }
        } finally {
            release.countDown()
            host.close()
            directory.deleteRecursively()
        }
    }

    /**
     * `awaitIdle` means settled, as before Task 3.7: it waits for the worker's answer and its continuation, not only for
     * the actor. The packaged acceptance (Task 3.8) found it returning before a file import had reached the queue.
     */
    @Test
    fun awaitIdleWaitsForTheWorkersAnswer() {
        val bridge = DesktopAudioBridge(runtimeFactory = { emit -> DesktopAudioRuntime(emit, { TestPcmOutput() }, TestDecoderFactory) }, onCommand = { command ->
            if (command is AudioCommand.SetPlaying && command.isPlaying) Thread.sleep(500)
        })
        withHost(bridge, inline = false) { host ->
            host.dispatch(DesktopCommand.SetPlaying(true))
            val idle = host.awaitIdle().get(10, TimeUnit.SECONDS)
            assertTrue(idle.isPlaying, "awaitIdle returned before Play's answer")
            assertFalse(idle.busy)
        }
    }

    /** A setting the engine refuses live still reaches it: the lane's refusal comes back to the actor, which reloads. */
    @Test
    fun aRefusedLiveSettingReloads() {
        val loads = java.util.concurrent.atomic.AtomicInteger()
        val bridge = DesktopAudioBridge(runtimeFactory = { emit -> DesktopAudioRuntime(emit, { TestPcmOutput() }, TestDecoderFactory) }, onCommand = { command ->
            if (command is AudioCommand.LoadQueue) loads.incrementAndGet()
            if (command is AudioCommand.SetCrossfade) error("refused")
        })
        withHost(bridge, inline = true) { host ->
            assertEquals(1, loads.get(), "the start-up load")
            host.dispatch(DesktopCommand.SetCrossfadeEnabled(true))
            assertEquals(2, loads.get(), "the refusal reloaded the queue")
            assertTrue(host.snapshot.crossfadeEnabled)
        }
    }

    /** R2.21: both opt-ins default off. A device fault restarts paused and never retries Play by itself. */
    @Test fun deviceLossRestartsPausedWithoutAnOptInOrAnUnboundedRetryLoop(){
        val emitters=java.util.concurrent.CopyOnWriteArrayList<(AudioEvent)->Unit>()
        val plays=java.util.concurrent.atomic.AtomicInteger()
        val bridge=DesktopAudioBridge(runtimeFactory={emit->emitters+=emit;DesktopAudioRuntime(emit,{TestPcmOutput()},TestDecoderFactory)},onCommand={if(it is AudioCommand.SetPlaying&&it.isPlaying)plays.incrementAndGet()})
        withHost(bridge,inline=false){host->
            host.dispatch(DesktopCommand.SetPlaying(true));await("playback"){host.snapshot.isPlaying&&!host.snapshot.busy}
            val before=plays.get();emitters.last()(AudioEvent.Fault(1,0,"AUDIO_DEVICE_LOST","The audio device was removed",true))
            await("paused restart"){emitters.size>=2&&!host.snapshot.busy&&!host.snapshot.isPlaying&&!host.snapshot.playWhenReady}
            Thread.sleep(2200);assertEquals(before,plays.get())
        }
    }

    private fun withHost(bridge: DesktopAudioBridge, inline: Boolean, test: (DesktopHost) -> Unit) {
        val entries = FixtureTracks.all.map { QueueEntry(song = it) }
        val directory = kotlin.io.path.createTempDirectory("riff-actor-lane-").toFile()
        val state = HostSnapshot(currentTrack = entries.first().song, currentEntryId = entries.first().queueId, queueEntries = entries, libraryTracks = FixtureTracks.all)
        val host = if (inline) DesktopHost(audioBridge = bridge, directory = directory, executor = java.util.concurrent.Executor { it.run() }, audioExecutor = java.util.concurrent.Executor { it.run() },
            initialState = state, describeSource = { key, _ -> DurableAudioSource.Provider(key) }, enableDataLayer = false, searchProvider = { emptyList() })
        else DesktopHost(audioBridge = bridge, directory = directory, initialState = state, describeSource = { key, _ -> DurableAudioSource.Provider(key) }, enableDataLayer = false, searchProvider = { emptyList() })
        try {
            await("the host to start") { host.snapshot.initialized && !host.snapshot.busy }
            test(host)
        } finally {
            host.close()
            directory.deleteRecursively()
        }
    }

    /** No `runBlocking` in production code, apart from the uses listed here, each with its reason. */
    @Test
    fun productionCodeDoesNotUseRunBlocking() {
        val root = listOf(File("src/main/kotlin"), File("desktop/src/main/kotlin")).first { it.isDirectory }
        val allowed = mapOf(
            // The worker process opens anonymous or account provider streams for a decoder, and (since 27 November 2026) a live
            // station's HLS route the same way. It runs on the worker's long-operation thread, not in the app.
            "AudioWorkerMain.kt" to 5, // + the signed-out retry of a failed account lookup (owner, 11 December 2026), on the decoder thread,
            // and an account song opened from the disk cache before any lookup (owner, 12 December 2026), on the same thread
            // A 403 renews the stream URL inside a synchronous byte-source read (worker decoder or download thread, never the actor),
            // a song opened from disk asks for its first address the same way (startup plan Phase 3: the decoder's read or the
            // whole-song fill thread), and the provider's two command-line probes (audio, and video since 9 December 2026).
            "DesktopProvider.kt" to 4,
            // Startup plan Phase 0: the timing probe's command-line entry point only.
            "DesktopStartupTimings.kt" to 1,
            // Shutdown joins in close(), bounded by a timeout.
            "DesktopDownloads.kt" to 1,
            "DesktopLibraryController.kt" to 1,
            // Wi-Fi sync's Ktor WebSocket FrameLink send/close run on dedicated RiffSyncConnection worker threads,
            // and bindAll runs when starting the listener; never on the host actor.
            "SyncListener.kt" to 3,
            // 10 December 2026: the off-screen first-visit warm-up renders on its own low-priority thread, confined to
            // that thread's event loop; never on the host actor or the UI thread. 11 December 2026: + the page warm-up
            // (warmPages), on the same thread, after the player and album warm-up's quiet wait.
            "ScreenWarmup.kt" to 2,
        )
        // Task 3.8 moved the harnesses to src/acceptance, so every file in main counts.
        val found = root.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .associate { file -> file.name to file.readLines().count { line -> "runBlocking" in line && !line.trimStart().startsWith("import ") } }
            .filterValues { it > 0 }
        assertEquals(allowed, found, "runBlocking outside the allowed list (or an allowed use was removed; update the list)")
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 20_000_000_000
        while (!condition()) {
            check(System.nanoTime() < deadline) { "timed out waiting for $what" }
            Thread.sleep(5)
        }
    }
}
