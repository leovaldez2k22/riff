package com.musicglass.desktop

import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Owner, 21 November 2026: music played while the player stayed at 0:00 and -0:00. A new worker numbers its timeline
 * from 1 and its queue revisions from 0, and the host kept the old worker's higher numbers after a restart that was not
 * its own recovery path (the Music session's), so it threw every new clock anchor away.
 */
class ClockAfterRestartTest {
    private class MovingOutput : PcmOutput {
        override val sampleRate = 48000; override val channels = 2
        val presented = AtomicLong()
        override fun write(samples: FloatArray, offsetFrames: Int, frames: Int): Int = frames
        override fun setPlaying(playing: Boolean) {}
        override fun reset() { presented.set(0) }
        override fun presentedFrames(): Long = presented.get()
        override fun close() {}
    }

    @Test fun theClockMovesAfterAWorkerRestartFromAnotherPath() {
        val root = kotlin.io.path.createTempDirectory("riff-clock-restart-").toFile()
        val outputs = CopyOnWriteArrayList<MovingOutput>()
        val bridge = DesktopAudioBridge(runtimeFactory = { emit ->
            DesktopAudioRuntime(emit, decoderFactory = TestDecoderFactory, analysisDirectory = File(root, "analysis"),
                deviceOutputFactory = { MovingOutput().also { outputs += it } }, routeMonitorFactory = IdleTestOutputMonitor)
        })
        val songs = FixtureTracks.all.take(2)
        val host = DesktopHost(bridge, root, describeSource = { key, _ -> DurableAudioSource.Provider(key) },
            enableDataLayer = false, searchProvider = { emptyList() })
        fun idle() = host.awaitIdle().get(25, TimeUnit.SECONDS)
        fun await(what: String, condition: () -> Boolean) {
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            while (!condition()) { check(System.nanoTime() < until) { "Timed out $what: clock=${host.clock.value}" }; Thread.sleep(5) }
        }
        try {
            host.dispatch(DesktopCommand.PlayCollection(songs, 0)); idle()
            // Several seeks take the first worker's timeline well past where a new worker starts.
            repeat(6) { host.dispatch(DesktopCommand.SeekTo(1000L * (it + 1))); idle() }
            await("the first worker's clock") { host.clock.value.entryId != null }

            // Another path (the Music session's checks) restarts the worker; the host's own recovery does not run.
            bridge.restartWorker()
            host.dispatch(DesktopCommand.PlayCollection(songs, 1)); idle()
            await("an output on the new worker") { outputs.size >= 2 }
            val output = outputs.last()
            val start = host.clock.value.positionMs
            output.presented.addAndGet(48000L * 3)
            await("the clock to move on the new worker") {
                val clock = host.clock.value
                clock.entryId != null && clock.positionMs >= start + 2000
            }
            assertEquals(host.snapshot.currentEntryId, host.clock.value.entryId)
            assertTrue(host.snapshot.currentTrack.title == songs[1].title, "the second song is current")
        } finally { host.close(); root.deleteRecursively() }
    }
}
