package com.musicglass.desktop

import java.io.*
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

/**
 * A worker like the real one in the two ways that matter here: it refuses everything before its handshake ("Handshake
 * required", as `AudioWorkerMain` does), and when started with RIFF_FIXTURE_HANG it never answers QueryDiagnostics,
 * standing for a command still in flight when the worker is restarted. No native runtime, window or device.
 */
internal object BridgeRestartFixture {
    @JvmStatic fun main(args: Array<String>) {
        val input = DataInputStream(BufferedInputStream(System.`in`)); val output = DataOutputStream(BufferedOutputStream(System.out))
        val hang = System.getenv("RIFF_FIXTURE_HANG") == "1"
        var shaken = false
        while (true) {
            val command = try { AudioIpcTransport.readCommand(input) } catch (_: EOFException) { break }
            if (command is AudioCommand.QueryDiagnostics && hang) continue
            val result = when {
                command is AudioCommand.Handshake -> { shaken = true; AudioResult(command.requestId, true, 0) }
                !shaken -> AudioResult(command.requestId, false, 0, "Handshake required")
                else -> AudioResult(command.requestId, true, 0)
            }
            AudioIpcTransport.writeResult(output, result)
            if (command is AudioCommand.Shutdown) break
        }
    }
}

/**
 * Owner, 21 November 2026: playback was "sketchy, sometimes saying handshake required". The worker is restarted from
 * more than one thread, so a command can meet a worker that has not shaken hands yet, or be waiting on one that another
 * thread just replaced.
 */
class BridgeRestartTest {
    private fun bridge(hangFirst: Boolean, launches: AtomicInteger): DesktopAudioBridge {
        if (System.getProperty("riff.native.dir") == null) System.setProperty("riff.native.dir", File("build/native").absolutePath)
        return DesktopAudioBridge(
            workerClassPath = File(checkNotNull(System.getProperty("riff.test.runtime.classpath.file"))).readText(),
            workerMainClass = BridgeRestartFixture::class.java.name,
            inspectLaunch = { builder ->
                val first = launches.incrementAndGet() == 1
                builder.environment()["RIFF_FIXTURE_HANG"] = if (hangFirst && first) "1" else "0"
            })
    }

    @Test fun aCommandAfterARestartFromAnotherThreadIsNeverRefusedForTheHandshake() {
        val launches = AtomicInteger()
        bridge(hangFirst = false, launches).use { bridge ->
            assertTrue(bridge.sendCommand(AudioCommand.QueryDiagnostics(bridge.nextId()), 15).success)
            // Another thread (the Music session's checks) restarts the worker; nobody shakes hands with the new one.
            Executors.newSingleThreadExecutor().submit { bridge.restartWorker() }.get(15, TimeUnit.SECONDS)
            val result = bridge.sendCommand(AudioCommand.QueryDiagnostics(bridge.nextId()), 15)
            assertTrue(result.success, "refused: ${result.error}")
            assertEquals(2, launches.get())
        }
    }

    @Test fun aCommandWaitingWhenAnotherThreadRestartsTheWorkerIsSentAgainAtOnce() {
        val launches = AtomicInteger()
        bridge(hangFirst = true, launches).use { bridge ->
            val waiting = Executors.newSingleThreadExecutor().submit<AudioResult> {
                bridge.sendCommand(AudioCommand.QueryDiagnostics(bridge.nextId()), 60)
            }
            // The first worker never answers; give the command time to be written to it.
            Thread.sleep(1500)
            assertFalse(waiting.isDone, "the first worker should still be holding the command")
            val restartedAt = System.nanoTime()
            bridge.restartWorker()
            // Before the fix the command sat out its whole timeout (60 s here, 120 s in the app).
            val result = waiting.get(15, TimeUnit.SECONDS)
            val seconds = (System.nanoTime() - restartedAt) / 1e9
            assertTrue(result.success, "the command went again on the new worker: ${result.error}")
            assertTrue(seconds < 15, "answered ${"%.1f".format(seconds)} s after the restart")
            assertEquals(2, launches.get())
        }
    }
}
