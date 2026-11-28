package com.musicglass.desktop

import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import org.junit.Test
import kotlin.test.*

/** Parity register, MusicPlaybackService (3): offline, a radio song waits for the connection instead of being skipped. */
class StreamRecoveryHostTest {
    private fun await(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!condition()) { check(System.nanoTime() < end) { "Timed out: $what" }; Thread.sleep(10) }
    }

    @Test fun anOfflineRadioSongIsHeldThenRetriedNotSkipped() {
        val root = kotlin.io.path.createTempDirectory("stream-recovery-").toFile()
        var emit: (AudioEvent) -> Unit = {}
        val bridge = DesktopAudioBridge(runtimeFactory = { sink -> emit = sink; DesktopAudioRuntime(sink, { TestPcmOutput() }, TestDecoderFactory) })
        val first = FixtureTracks.all.first().copy(id = "youtube:abcdefghijk", sourcePath = null)
        val second = FixtureTracks.all.first().copy(id = "youtube:bcdefghijkl", sourcePath = null)
        val entries = listOf(QueueEntry("e1", first, automatic = true), QueueEntry("e2", second, automatic = true))
        val host = DesktopHost(audioBridge = bridge, directory = root, executor = Executor { it.run() }, audioExecutor = Executor { it.run() },
            initialState = HostSnapshot(currentTrack = first, currentEntryId = "e1", queueEntries = entries, playWhenReady = true), enableDataLayer = false,
            describeSource = { key, _ -> DurableAudioSource.Provider(key) }, searchProvider = { emptyList() }, catalogGateway = { DesktopCatalogPage(emptyList(), null) })
        val context = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
        val online = java.util.concurrent.atomic.AtomicBoolean(false)
        context.streamOnline = { online.get() }
        try {
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.SetPlaying(true))
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            repeat(4) { emit(AudioEvent.Fault(10L + it, 0, "SOURCE_UNAVAILABLE", "No source", true)) }
            await("the waiting notice") { host.snapshot.notificationMessage == CONNECTION_LOST_WAITING }
            Thread.sleep(300)
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            assertEquals("e1", host.snapshot.currentEntryId, "offline, the radio song is held, not skipped")
            assertTrue(host.snapshot.playWhenReady, "the play intent is kept while waiting")
            assertNull(host.snapshot.playbackFailure)
            online.set(true)
            await("the retry once the connection is back") { !context.streamRecovery.active }
            assertEquals("e1", host.snapshot.currentEntryId, "the same song is loaded again")
        } finally { host.close(); bridge.close(); root.deleteRecursively() }
    }

    @Test fun pausingWhileWaitingDropsTheRetry() {
        val root = kotlin.io.path.createTempDirectory("stream-recovery-").toFile()
        var emit: (AudioEvent) -> Unit = {}
        val bridge = DesktopAudioBridge(runtimeFactory = { sink -> emit = sink; DesktopAudioRuntime(sink, { TestPcmOutput() }, TestDecoderFactory) })
        val track = FixtureTracks.all.first().copy(id = "youtube:abcdefghijk", sourcePath = null)
        val host = DesktopHost(audioBridge = bridge, directory = root, executor = Executor { it.run() }, audioExecutor = Executor { it.run() },
            initialState = HostSnapshot(currentTrack = track, currentEntryId = "e1", queueEntries = listOf(QueueEntry("e1", track)), playWhenReady = true),
            enableDataLayer = false, describeSource = { key, _ -> DurableAudioSource.Provider(key) }, searchProvider = { emptyList() },
            catalogGateway = { DesktopCatalogPage(emptyList(), null) })
        val context = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
        context.streamOnline = { false }
        try {
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.SetPlaying(true))
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            emit(AudioEvent.Fault(10, 0, "SOURCE_IO_FAILED", "The stream could not be read", true))
            await("waiting") { context.streamRecovery.active }
            host.dispatch(DesktopCommand.SetPlaying(false))
            await("the pause") { !context.streamRecovery.active && !host.snapshot.playWhenReady }
        } finally { host.close(); bridge.close(); root.deleteRecursively() }
    }

    /** Owner, offline check, 27 November 2026: the fault stops the engine, and every later command said "Check failed.". */
    @Test fun anEngineStoppedByASourceFaultIsReplacedBeforeTheRetry() {
        val root = kotlin.io.path.createTempDirectory("stream-recovery-").toFile()
        var emit: (AudioEvent) -> Unit = {}
        val runtimes = java.util.concurrent.CopyOnWriteArrayList<DesktopAudioRuntime>()
        val bridge = DesktopAudioBridge(runtimeFactory = { sink -> emit = sink; DesktopAudioRuntime(sink, { TestPcmOutput() }, TestDecoderFactory).also { runtimes += it } })
        val track = FixtureTracks.all.first().copy(id = "youtube:abcdefghijk", sourcePath = null)
        val host = DesktopHost(audioBridge = bridge, directory = root, executor = Executor { it.run() }, audioExecutor = Executor { it.run() },
            initialState = HostSnapshot(currentTrack = track, currentEntryId = "e1", queueEntries = listOf(QueueEntry("e1", track)), playWhenReady = true),
            enableDataLayer = false, describeSource = { key, _ -> DurableAudioSource.Provider(key) }, searchProvider = { emptyList() },
            catalogGateway = { DesktopCatalogPage(emptyList(), null) })
        val context = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
        val online = java.util.concurrent.atomic.AtomicBoolean(false)
        context.streamOnline = { online.get() }
        try {
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.SetPlaying(true))
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            val before = runtimes.size
            // As the mixer's producer loop does: the engine is gone, then the fault is reported.
            runtimes.last().close()
            emit(AudioEvent.Fault(10, 0, "SOURCE_IO_FAILED", "The stream could not be read", true))
            await("a fresh engine") { runtimes.size > before }
            await("the waiting notice") { host.snapshot.notificationMessage == CONNECTION_LOST_WAITING }
            assertEquals(EngineQueue.Restarted, context.engineView.engine)
            online.set(true)
            await("the retry") { !context.streamRecovery.active }
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            // The test source cannot be fetched, so the retry may fail, but on a live engine, not the stopped one.
            val message = host.snapshot.notificationMessage.orEmpty()
            assertFalse("Check failed" in message || "Audio engine closed" in message, "no command reached the stopped engine: $message")
        } finally { host.close(); bridge.close(); root.deleteRecursively() }
    }
}
