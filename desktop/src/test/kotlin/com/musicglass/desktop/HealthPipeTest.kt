package com.musicglass.desktop

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.test.*

/** Task 11.5 / report F3 step 6 over a real local pipe, with a child JVM as the candidate (night of 23 November). */
class HealthPipeTest {
    private val windows = System.getProperty("os.name").startsWith("Windows")
    private val java = File(System.getProperty("java.home"), "bin/java").path
    private fun child(mode: String) = listOf(java, "-cp", System.getProperty("java.class.path"), HealthPipeChild::class.java.name, mode)
    private fun withOutput(block: (File) -> Unit) { val f = File.createTempFile("riff-health-child-", ".log"); try { block(f) } finally { f.delete() } }

    @Test fun theProtocolCarriesExactlyTheSevenCheckedFields() {
        val nonce = HealthCheck.nonce()
        val receipt = HealthReceipt(nonce, "0.40.1-rc2", 3, "g000002", controllerReady = true, uiResponsive = false, storageIntact = true)
        assertEquals(receipt, HealthPipeProtocol.decode(HealthPipeProtocol.encode(receipt)))
        assertEquals(nonce, HealthPipeProtocol.readChallenge(HealthPipeProtocol.challenge(nonce)))
        assertNull(HealthPipeProtocol.readChallenge("challenge=abc\n"))
        val text = HealthPipeProtocol.encode(receipt)
        assertNull(HealthPipeProtocol.decode(text.replace("build=", "version=")))
        assertNull(HealthPipeProtocol.decode(text.replace("ui=0", "ui=yes")))
        assertNull(HealthPipeProtocol.decode(text.removeSuffix("\n")))
        assertNull(HealthPipeProtocol.decode("extra=1\n" + text))
        assertNull(HealthPipeProtocol.decode(text.replace("g000002", "g000002/../x")))
        assertTrue(HealthPipeProtocol.validName(HealthPipeProtocol.freshName()))
        assertNotEquals(HealthPipeProtocol.freshName(), HealthPipeProtocol.freshName())
        assertFalse(HealthPipeProtocol.validName("""\server\pipe\riff-health-00000000000000000000000000000000"""))
    }

    @Test fun theLaunchedCandidateAnswersTheChallengeAndTheNonceStaysOffTheCommandLineAndLogs() {
        assumeTrue(windows)
        withOutput { log ->
            val nonce = HealthCheck.nonce()
            val launcher = WindowsHealthCandidateLauncher(child("good"), log, timeoutMs = 20_000)
            val receipt = launcher.launch(nonce)
            assertEquals(HealthVerdict.Healthy, HealthCheck.judge(nonce, "0.40.1", 3, "g000002", receipt))
            Thread.sleep(300)
            val output = log.readText()
            assertTrue(output.contains("challenge received"), output)
            assertFalse(output.contains(nonce), "the nonce never reaches the candidate's output")
            assertFalse(child("good").joinToString(" ").contains(nonce))
            assertEquals(0, launcher.lastRejectedPeers)
        }
    }

    @Test fun aWrongNonceOrBadStorageIsReceivedButJudgedForRollback() {
        assumeTrue(windows)
        val nonce = HealthCheck.nonce()
        val wrong = WindowsHealthCandidateLauncher(child("badnonce"), timeoutMs = 20_000).launch(nonce)
        assertEquals(HealthVerdict.Failed("HEALTH_NONCE"), HealthCheck.judge(nonce, "0.40.1", 3, "g000002", wrong))
        val storage = WindowsHealthCandidateLauncher(child("badstorage"), timeoutMs = 20_000).launch(nonce)
        assertEquals(HealthVerdict.Failed("HEALTH_STORAGE"), HealthCheck.judge(nonce, "0.40.1", 3, "g000002", storage))
    }

    @Test fun aPeerThatIsNotTheLaunchedProcessGetsNoChallenge() {
        assumeTrue(windows)
        HealthPipeServer.open().use { server ->
            withOutput { log ->
                val process = ProcessBuilder(child("good") + "--riff-health-pipe=${server.name}").redirectErrorStream(true).redirectOutput(log).start()
                try {
                    // Expect this test's own JVM instead: the child that connects is someone else.
                    val me = HealthPipeNative.processIdentity(ProcessHandle.current().pid())!!
                    val result = server.await(me, HealthCheck.nonce(), timeoutMs = 3_000) { true }
                    assertEquals(HealthPipeResult.Failed("HEALTH_TIMEOUT"), result)
                    assertTrue(server.rejectedPeers >= 1)
                    assertFalse(log.readText().contains("challenge received"))
                } finally { process.destroyForcibly().waitFor() }
            }
        }
    }

    @Test fun aSilentCandidateTimesOutAndAnExitedOneIsSeenAtOnce() {
        assumeTrue(windows)
        val silent = WindowsHealthCandidateLauncher(child("silent"), timeoutMs = 4_000)
        val started = System.nanoTime()
        assertNull(silent.launch(HealthCheck.nonce()))
        assertEquals(HealthPipeResult.Failed("HEALTH_TIMEOUT"), silent.lastResult)
        assertTrue((System.nanoTime() - started) / 1_000_000 < 15_000)
        val exited = WindowsHealthCandidateLauncher(child("exit"), timeoutMs = 20_000)
        val began = System.nanoTime()
        assertNull(exited.launch(HealthCheck.nonce()))
        assertEquals(HealthPipeResult.Failed("HEALTH_EXITED"), exited.lastResult)
        assertTrue((System.nanoTime() - began) / 1_000_000 < 10_000, "an exit is not waited out")
        assertEquals(HealthVerdict.Failed("HEALTH_TIMEOUT"), HealthCheck.judge("x", "0.40.1", 3, "g000002", null))
    }
}
