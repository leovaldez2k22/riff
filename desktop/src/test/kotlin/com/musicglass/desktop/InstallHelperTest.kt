package com.musicglass.desktop

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import kotlin.test.*

/** Task 11.5 (report P5-04/P5-05, F3 steps 1-8, Appendix A): the helper's logic with test values only. No VM, no msiexec. */
class InstallHelperTest {
    private val dir: Path = Files.createTempDirectory("riff-helper-")
    @After fun clean() { dir.toFile().deleteRecursively() }

    private val previous = versionDirName("0.40.0", "a".repeat(64))
    private val candidateSha = "b".repeat(64)
    private val candidate = versionDirName("0.40.1", candidateSha)

    private class Script(var stops: Boolean = true, var exit: Int = 0, var stage: (() -> Unit)? = null, var receipt: ((String) -> HealthReceipt?)? = null) : InstallHelperPorts {
        val calls = mutableListOf<String>()
        override fun stopOwnedProcesses() = stops.also { calls += "stop" }
        override fun runInstaller() = exit.also { calls += "install"; stage?.invoke() }
        override fun launchCandidate(nonce: String) = receipt?.invoke(nonce).also { calls += "launch" }
    }

    private fun database(file: File, rows: Int = 3) {
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { c ->
            c.createStatement().use { it.execute("PRAGMA journal_mode=WAL"); it.execute("CREATE TABLE t(id INTEGER PRIMARY KEY, v TEXT)") }
            repeat(rows) { i -> c.createStatement().use { it.execute("INSERT INTO t(v) VALUES ('row$i')") } }
        }
    }

    private fun setUp(script: Script): Triple<InstallHelper, CompatibleDataGenerationStore, ActivationRequest> {
        val data = CompatibleDataGenerationStore(dir.resolve("data").toFile(), usableSpace = { Long.MAX_VALUE })
        listOf("live.db", "live.db-wal", "live.db-shm").forEach { dir.resolve(it).toFile().delete() }
        val source = dir.resolve("live.db").toFile().also { database(it) }
        val old = data.prepareCandidate(source, null, 7).let { data.accept(it.id) }
        val helper = InstallHelper(dir.resolve("helper"), data, script, MoveUpdateStatePublisher, nonce = { "n".repeat(64) })
        Files.createDirectories(helper.root.resolve("versions").resolve(previous))
        helper.receipt.write(InstallReceipt("1".repeat(32), previous, "a".repeat(64), old.id, "CN=Riff Test"))
        helper.pointer.write(ActivationPointer(previous, old.id))
        script.stage = script.stage ?: { Files.createDirectories(helper.root.resolve("versions").resolve(candidate)) }
        val next = data.prepareCandidate(source, old.id, 8)
        return Triple(helper, data, ActivationRequest("2".repeat(32), "c".repeat(64), "0.40.1", candidateSha, next.id, "CN=Riff Test", 3))
    }

    private fun healthy(data: () -> String) = { nonce: String -> HealthReceipt(nonce, "0.40.1", 3, data(), true, true, true) }
    private fun InstallHelper.current() = (pointer.read() as StateRead.Valid).value

    @Test fun aHealthyCandidateIsCommittedWithItsReceiptAndData() {
        val script = Script()
        val (helper, data, request) = setUp(script); script.receipt = healthy { request.candidateDataGeneration }
        assertEquals(HelperResult.Committed, helper.activate(request))
        assertEquals(ActivationPointer(candidate, request.candidateDataGeneration), helper.current())
        val receipt = (helper.receipt.read() as StateRead.Valid).value
        assertEquals(candidate, receipt.versionPath); assertEquals(1, receipt.successfulStarts)
        assertEquals(CompatibleDataGenerationStore.State.Accepted, data.find(request.candidateDataGeneration)!!.state)
        assertEquals(listOf("stop", "install", "launch"), script.calls)
    }

    @Test fun candidateCrashRestoresBinaryAndCompatibleData() {
        val script = Script(receipt = { null })
        val (helper, data, request) = setUp(script)
        val before = helper.current()
        assertEquals(HelperResult.RolledBack("HEALTH_TIMEOUT"), helper.activate(request))
        assertEquals(before, helper.current(), "the previous binary and its own data generation")
        assertFalse(Files.exists(helper.root.resolve("versions").resolve(candidate)))
        assertTrue(Files.list(helper.root.resolve("quarantine")).use { it.toList() }.single().fileName.toString().startsWith(candidate))
        assertEquals(CompatibleDataGenerationStore.State.Quarantined, data.find(request.candidateDataGeneration)!!.state)
        assertEquals(ActivationState.RolledBack, (helper.journal.read() as StateRead.Valid).value.state)
    }

    @Test fun aReceiptFromAnotherLaunchOrBuildIsNotHealth() {
        for ((receipt, reason) in listOf<Pair<(String, String) -> HealthReceipt, String>>(
            { _: String, d: String -> HealthReceipt("x".repeat(64), "0.40.1", 3, d, true, true, true) } to "HEALTH_NONCE",
            { n: String, d: String -> HealthReceipt(n, "0.40.0", 3, d, true, true, true) } to "HEALTH_WRONG_BUILD",
            { n: String, d: String -> HealthReceipt(n, "0.40.1", 2, d, true, true, true) } to "HEALTH_NATIVE_ABI",
            { n: String, _: String -> HealthReceipt(n, "0.40.1", 3, "g999999", true, true, true) } to "HEALTH_WRONG_DATA",
            { n: String, d: String -> HealthReceipt(n, "0.40.1", 3, d, true, false, true) } to "HEALTH_NOT_READY",
            { n: String, d: String -> HealthReceipt(n, "0.40.1", 3, d, true, true, false) } to "HEALTH_STORAGE")) {
            dir.resolve("helper").toFile().deleteRecursively(); dir.resolve("data").toFile().deleteRecursively()
            val script = Script(); val (helper, _, request) = setUp(script)
            script.receipt = { n -> receipt(n, request.candidateDataGeneration) }
            assertEquals(HelperResult.RolledBack(reason), helper.activate(request))
        }
    }

    @Test fun lockedWorkerBlocksSafeActivation() {
        val script = Script(stops = false)
        val (helper, data, request) = setUp(script)
        val before = helper.current()
        assertEquals(HelperResult.Retryable("PROCESSES_RUNNING"), helper.activate(request))
        assertEquals(listOf("stop"), script.calls, "the installer never runs while Riff still holds its files")
        assertEquals(before, helper.current())
        assertEquals(CompatibleDataGenerationStore.State.Quarantined, data.find(request.candidateDataGeneration)!!.state)
    }

    @Test fun installerCodesAreNotAllSuccess() {
        for ((code, expected) in listOf(1602 to HelperResult.Retryable("INSTALL_CANCELLED"), 1618 to HelperResult.Retryable("OTHER_INSTALL_RUNNING"),
            1603 to HelperResult.RolledBack("INSTALLER_FAILED"))) {
            dir.resolve("helper").toFile().deleteRecursively(); dir.resolve("data").toFile().deleteRecursively()
            val script = Script(exit = code); val (helper, _, request) = setUp(script)
            assertEquals(expected, helper.activate(request), "msiexec $code")
            assertEquals(previous, helper.current().versionPath)
        }
        assertEquals(MsiOutcome.InstalledRebootRequired, MsiInstallPlan.outcome(3010))
        assertEquals(MsiOutcome.RebootStarted, MsiInstallPlan.outcome(1641))
    }

    @Test fun powerBoundaryJournalReplay() {
        for (state in ActivationState.entries.filterNot { it.final }) {
            dir.resolve("helper").toFile().deleteRecursively(); dir.resolve("data").toFile().deleteRecursively()
            val (helper, data, request) = setUp(Script())
            val entry = ActivationJournal(request.transactionId, request.offerDigest, previous, candidate,
                (helper.receipt.read() as StateRead.Valid).value.dataGeneration, request.candidateDataGeneration, state)
            if (state >= ActivationState.Installed) Files.createDirectories(helper.root.resolve("versions").resolve(candidate))
            if (state >= ActivationState.PointerPublished) helper.pointer.write(ActivationPointer(candidate, request.candidateDataGeneration))
            helper.journal.write(entry)
            val result = helper.recover()
            assertTrue(result is HelperResult.Retryable || result is HelperResult.RolledBack, "$state recovers: $result")
            assertEquals(previous, helper.current().versionPath, "$state ends on the accepted build")
            assertNotEquals(CompatibleDataGenerationStore.State.Accepted, data.find(request.candidateDataGeneration)!!.state)
            assertNull(helper.recover(), "$state: a second replay has nothing left to do")
        }
    }

    @Test fun corruptOrMissingStateStopsAtRecoveryRequired() {
        val (helper, _, request) = setUp(Script())
        Files.writeString(helper.root.resolve("activation.journal"), "kind=journal\nformat=1\nstate=Installed\nsha256=0\n")
        assertEquals(HelperResult.RecoveryRequired("JOURNAL_CORRUPT"), helper.recover())
        helper.journal.delete()
        val text = Files.readString(helper.root.resolve("accepted.receipt")).replace("starts=0", "starts=9")
        Files.writeString(helper.root.resolve("accepted.receipt"), text)
        assertEquals(StateRead.Corrupt, helper.receipt.read(), "a changed byte fails the digest")
        assertEquals(HelperResult.RecoveryRequired("NO_ACCEPTED_RECEIPT"), helper.activate(request))
    }

    @Test fun rollbackOnlyReturnsToTheAcceptedPair() {
        val script = Script(receipt = { null })
        val (helper, _, request) = setUp(script)
        helper.root.resolve("versions").resolve(previous).toFile().deleteRecursively()
        assertEquals(HelperResult.RecoveryRequired("HEALTH_TIMEOUT"), helper.activate(request))
        assertEquals(ActivationState.RecoveryRequired, (helper.journal.read() as StateRead.Valid).value.state)
    }

    @Test fun cleanupWaitsForTwoGoodStartsAndNoOwnedProcess() {
        val script = Script()
        val (helper, data, request) = setUp(script); script.receipt = healthy { request.candidateDataGeneration }
        assertEquals(HelperResult.Committed, helper.activate(request))
        assertEquals(emptyList(), helper.cleanup(emptyList()), "one start is not enough")
        assertEquals(2, helper.recordHealthyStart())
        assertEquals(emptyList(), helper.cleanup(listOf(OwnedProcess(42, 1))), "not while a Riff process runs")
        val removed = helper.cleanup(emptyList())
        assertTrue(previous in removed); assertTrue(Files.isDirectory(helper.root.resolve("versions").resolve(candidate)))
        assertEquals(listOf(request.candidateDataGeneration), data.all().map { it.id })
    }

    @Test fun ownedProcessesAreWaitedForNeverKilledAndAReusedPidHasExited() {
        val started = mutableMapOf(10L to 100L, 11L to 200L)
        val waiter = OwnedProcessWaiter({ started[it] }, sleep = { started.remove(10L) })
        assertEquals(listOf(OwnedProcess(11, 200)), waiter.running(listOf(OwnedProcess(11, 200), OwnedProcess(12, 5))))
        assertEquals(emptyList(), OwnedProcessWaiter({ 999L }).running(listOf(OwnedProcess(11, 200))), "PID 11 now runs something else")
        assertEquals(emptyList(), waiter.await(listOf(OwnedProcess(10, 100)), 1_000))
        assertEquals(listOf(OwnedProcess(11, 200)), waiter.await(listOf(OwnedProcess(11, 200)), 300), "still running: reported, not killed")
    }

    @Test fun theInstallerCommandIsFixedPerUserAndQuiet() {
        val msi = File(dir.toFile(), "Riff-0.40.1.msi").apply { writeBytes(ByteArray(10) { it.toByte() }) }
        val command = MsiInstallPlan.command(msi, File(dir.toFile(), "install.log"), "C:\\Windows")
        assertEquals(listOf("C:\\Windows\\System32\\msiexec.exe", "/i", msi.path, "/qn", "/norestart", "ALLUSERS=2", "MSIINSTALLPERUSER=1", "/l*v", File(dir.toFile(), "install.log").path), command)
        assertFailsWith<IllegalArgumentException> { MsiInstallPlan.command(File("relative.msi"), File(dir.toFile(), "l")) }
        assertFailsWith<IllegalArgumentException> { MsiInstallPlan.command(File(dir.toFile(), "Riff.exe"), File(dir.toFile(), "l")) }
        assertTrue(MsiInstallPlan.verifyStaged(msi, 10, helperSha256(msi)))
        assertFalse(MsiInstallPlan.verifyStaged(msi, 10, "0".repeat(64)), "artifactHashAndSizeMismatchNeverExecutes")
        assertFalse(MsiInstallPlan.verifyStaged(msi, 11, helperSha256(msi)))
    }

    @Test fun recordsRejectPathsThatAreNotVersionFolders() {
        assertFailsWith<IllegalArgumentException> { ActivationPointer("..\\..\\Windows", "g000001") }
        assertFailsWith<IllegalArgumentException> { versionDirName("0.40.1", "../x") }
        assertEquals(64, HealthCheck.nonce().length)
    }

    // Appendix A.1: the lease and fence, against the real policy with test keys.
    private val f = UpdatePolicyFixture
    private suspend fun offer(store: MemoryUpdateFreshnessStore) =
        assertIs<EligibleUpdate>(UpdateEligibilityPolicy.evaluate(f.manifest(), f.config(), store, f.clock(UpdatePolicyFixture.NOW)))

    @Test fun theFenceBindsTheExactOfferAndOnlyOneActivationRuns() = runBlocking<Unit> {
        val store = MemoryUpdateFreshnessStore(); val offer = offer(store)
        val coordinator = UpdateActivationCoordinator(dir.resolve("update"), store, MoveUpdateStatePublisher)
        val fence = coordinator.withActivationLease(offer) { fence ->
            assertEquals(fence, coordinator.pendingFence(offer.scope))
            val refused = assertFailsWith<ActivationRefused> { coordinator.withActivationLease(offer) { } }
            assertEquals("INSTALL_IN_PROGRESS", refused.reason, "installerLeaseExcludesConcurrentChecksAndActivation")
            fence
        }
        assertEquals(offer.manifest.payloadSha256, fence.payloadSha256); assertEquals(offer.manifest.artifact.sha256, fence.artifactSha256)
        coordinator.clearFence(offer.scope, fence); assertNull(coordinator.pendingFence(offer.scope))
    }

    @Test fun expiredOrSupersededOfferCannotActivate() = runBlocking<Unit> {
        val store = MemoryUpdateFreshnessStore(); val offer = offer(store)
        store.record = store.record!!.copy(sequence = store.record!!.sequence + 1, digest = "d".repeat(64))
        val coordinator = UpdateActivationCoordinator(dir.resolve("update"), store, MoveUpdateStatePublisher)
        assertEquals("OFFER_SUPERSEDED", assertFailsWith<ActivationRefused> { coordinator.withActivationLease(offer) { fail("must not run") } }.reason)
        assertNull(coordinator.pendingFence(offer.scope))
    }

    @Test fun rollbackNeverLowersFreshness() = runBlocking<Unit> {
        val store = MemoryUpdateFreshnessStore(); val offer = offer(store); val before = store.record
        val coordinator = UpdateActivationCoordinator(dir.resolve("update"), store, MoveUpdateStatePublisher)
        val script = Script(receipt = { null }); val (helper, _, request) = setUp(script)
        val result = coordinator.withActivationLease(offer) { helper.activate(request) }
        assertEquals(HelperResult.RolledBack("HEALTH_TIMEOUT"), result)
        assertEquals(before, store.record, "local recovery leaves sequence, version and digest floors as they were")
    }

    // P5-05: compatible data generations.
    @Test fun aCandidateGenerationIsAConsistentCopyIncludingTheLog() {
        val data = CompatibleDataGenerationStore(dir.resolve("gen").toFile(), usableSpace = { Long.MAX_VALUE })
        val source = dir.resolve("wal.db").toFile()
        DriverManager.getConnection("jdbc:sqlite:${source.absolutePath}").use { c ->
            c.createStatement().use { it.execute("PRAGMA journal_mode=WAL"); it.execute("PRAGMA wal_autocheckpoint=0"); it.execute("CREATE TABLE t(v)") }
            c.createStatement().use { it.execute("INSERT INTO t VALUES ('only in the log')") }
            val generation = data.prepareCandidate(source, null, 8)
            DriverManager.getConnection("jdbc:sqlite:${generation.database.absolutePath}").use { copy ->
                copy.createStatement().use { s -> s.executeQuery("SELECT v FROM t").use { assertTrue(it.next()); assertEquals("only in the log", it.getString(1)) } }
            }
            assertEquals(CompatibleDataGenerationStore.State.Candidate, generation.state)
        }
    }

    @Test fun aCandidateNeedsRoomFirst() {
        val data = CompatibleDataGenerationStore(dir.resolve("gen").toFile(), usableSpace = { 1L })
        val source = dir.resolve("small.db").toFile().also { database(it) }
        assertFailsWith<CompatibleDataGenerationStore.InsufficientSpace> { data.prepareCandidate(source, null, 8) }
        assertEquals(emptyList(), data.all())
    }

    // UpdateNotice (Android's rules on desktop's signed offers).
    @Test fun theNoticeIsOffByDefaultAndShowsEachVersionOnce() = runBlocking<Unit> {
        assertFalse(UpdateNoticePolicy.ENABLED_BY_DEFAULT)
        val eligible = UpdateCheckResult.Eligible(offer(MemoryUpdateFreshnessStore()))
        assertEquals(DesktopUpdateNotice.Disabled, UpdateNoticePolicy.notice(eligible, enabled = false, releaseBuild = true))
        assertNull(UpdateNoticePolicy.text(DesktopUpdateNotice.Disabled))
        val newer = assertIs<DesktopUpdateNotice.Newer>(UpdateNoticePolicy.notice(eligible, enabled = true, releaseBuild = true))
        assertEquals("Riff ${newer.version} is available", UpdateNoticePolicy.text(newer))
        assertNotNull(UpdateNoticePolicy.pending(newer, true, noticed = null))
        assertNull(UpdateNoticePolicy.pending(newer, true, noticed = newer.version), "one notice per version")
        assertNull(UpdateNoticePolicy.pending(newer, false, noticed = null), "never for a local build")
        assertEquals(DesktopUpdateNotice.LocalBuild, UpdateNoticePolicy.notice(UpdateCheckResult.UpToDate, true, releaseBuild = false))
        assertEquals(DesktopUpdateNotice.Current, UpdateNoticePolicy.notice(UpdateCheckResult.UpToDate, true, releaseBuild = true))
    }
}
