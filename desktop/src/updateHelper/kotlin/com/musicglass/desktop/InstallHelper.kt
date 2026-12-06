package com.musicglass.desktop

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom

/*
 * Task 11.5 (report P5-04/P5-05, F3 steps 3-8): the install helper's logic. It runs outside the folders it replaces,
 * owns the install after the app exits, and writes its journal before each step so a power cut at any point is
 * replayed by [InstallHelper.recover]. It has no access to the update freshness store: recovery never lowers a
 * sequence or version floor, it only returns to the pair the last accepted-install receipt names.
 *
 * Off by default: nothing in the shipped app starts it. Packaging it as a signed bootstrapper, the per-user MSI that
 * stages version folders side by side, and every check on a clean VM are later steps (Task 11.9), held for the owner.
 */

/** Report F3 step 3: a process Riff started, named by PID and start time so a reused PID is never mistaken for it. */
internal data class OwnedProcess(val pid: Long, val startedAtMs: Long)

/** Waits for owned processes to exit; never kills anything. A PID now running something else has exited. */
internal class OwnedProcessWaiter(private val startedAt: (Long) -> Long? = { pid ->
    ProcessHandle.of(pid).flatMap { it.info().startInstant() }.map { it.toEpochMilli() }.orElse(null) },
    private val sleep: (Long) -> Unit = Thread::sleep) {
    fun running(processes: List<OwnedProcess>): List<OwnedProcess> = processes.filter { startedAt(it.pid) == it.startedAtMs }
    fun await(processes: List<OwnedProcess>, timeoutMs: Long, pollMs: Long = 100): List<OwnedProcess> {
        var waited = 0L
        while (true) {
            val left = running(processes)
            if (left.isEmpty() || waited >= timeoutMs) return left
            sleep(pollMs); waited += pollMs
        }
    }
}

internal enum class MsiOutcome(val succeeded: Boolean) {
    Installed(true), InstalledRebootRequired(true), RebootStarted(true), Cancelled(false), AnotherInstallRunning(false), Failed(false)
}

/**
 * Report F3 step 4: the one installer command, built here from fixed arguments. Per-user scope, no UI, no restart; the
 * MSI path is the staged file the helper has just re-hashed. Windows Installer's own exit codes are kept apart.
 */
internal object MsiInstallPlan {
    fun msiexec(systemRoot: String = System.getenv("SystemRoot") ?: "C:\\Windows"): String = "$systemRoot\\System32\\msiexec.exe"
    fun command(msi: File, log: File, systemRoot: String = System.getenv("SystemRoot") ?: "C:\\Windows"): List<String> {
        require(msi.isAbsolute && log.isAbsolute) { "Installer paths must be absolute" }
        require(msi.name.endsWith(".msi", true)) { "Only a Windows Installer package" }
        return listOf(msiexec(systemRoot), "/i", msi.path, "/qn", "/norestart", "ALLUSERS=2", "MSIINSTALLPERUSER=1", "/l*v", log.path)
    }
    fun outcome(exitCode: Int): MsiOutcome = when (exitCode) {
        0 -> MsiOutcome.Installed
        3010 -> MsiOutcome.InstalledRebootRequired
        1641 -> MsiOutcome.RebootStarted
        1602 -> MsiOutcome.Cancelled
        1618 -> MsiOutcome.AnotherInstallRunning
        else -> MsiOutcome.Failed
    }
    /** The helper's own check of the staged bytes, independent of the app's: size and SHA-256 from the signed offer. */
    fun verifyStaged(msi: File, sizeBytes: Long, sha256: String): Boolean = msi.isFile && msi.length() == sizeBytes && helperSha256(msi) == sha256
}

// HealthReceipt and its pipe protocol live in update/HealthPipe.kt, shared with the candidate that sends it.

internal sealed interface HealthVerdict {
    data object Healthy : HealthVerdict
    data class Failed(val reason: String) : HealthVerdict
}

/** Report F3 step 6. A window existing is not health; only a receipt bearing this launch's nonce and identity is. */
internal object HealthCheck {
    const val TIMEOUT_MS = 30_000L
    /** Two good starts before the previous version's files and data may be cleaned up. */
    const val STARTS_BEFORE_CLEANUP = 2
    fun nonce(random: SecureRandom = SecureRandom()): String = ByteArray(32).also(random::nextBytes).joinToString("") { "%02x".format(it) }
    fun judge(nonce: String, version: String, nativeAbi: Int, dataGeneration: String, receipt: HealthReceipt?): HealthVerdict = when {
        receipt == null -> HealthVerdict.Failed("HEALTH_TIMEOUT")
        receipt.nonce != nonce -> HealthVerdict.Failed("HEALTH_NONCE")
        receipt.buildVersion != version -> HealthVerdict.Failed("HEALTH_WRONG_BUILD")
        receipt.nativeAbi != nativeAbi -> HealthVerdict.Failed("HEALTH_NATIVE_ABI")
        receipt.databaseGeneration != dataGeneration -> HealthVerdict.Failed("HEALTH_WRONG_DATA")
        !receipt.storageIntact -> HealthVerdict.Failed("HEALTH_STORAGE")
        !receipt.controllerReady || !receipt.uiResponsive -> HealthVerdict.Failed("HEALTH_NOT_READY")
        else -> HealthVerdict.Healthy
    }
}

/** What the helper needs from the machine; tests script each one. */
internal interface InstallHelperPorts {
    /** Step 3: ask the app and worker to finish, then wait for their owned handles. False: still running. */
    fun stopOwnedProcesses(): Boolean
    /** Step 4: run [MsiInstallPlan.command] and return its exit code. */
    fun runInstaller(): Int
    /** Step 6: start the bootstrapper on the published pointer with [nonce]; the receipt, or null on timeout or crash. */
    fun launchCandidate(nonce: String): HealthReceipt?
}

internal sealed interface HelperResult {
    data object Committed : HelperResult
    data class Retryable(val reason: String) : HelperResult
    data class RolledBack(val reason: String) : HelperResult
    data class RecoveryRequired(val reason: String) : HelperResult
}

/** One activation: the version and data to move to, the receipt's publisher decision, and what health must report. */
internal data class ActivationRequest(val transactionId: String, val offerDigest: String, val version: String,
    val artifactSha256: String, val candidateDataGeneration: String, val publisher: String, val nativeAbi: Int)

internal class InstallHelper(val root: Path, private val data: CompatibleDataGenerationStore, private val ports: InstallHelperPorts,
    publisher: UpdateStatePublisher = WindowsUpdateStatePublisher, private val nonce: () -> String = { HealthCheck.nonce() }) {
    init { Files.createDirectories(root.resolve("versions")); Files.createDirectories(root.resolve("quarantine")) }

    val journal = HelperRecordFile(root.resolve("activation.journal"), "journal", publisher, ActivationJournal::fields, ActivationJournal::from)
    val receipt = HelperRecordFile(root.resolve("accepted.receipt"), "receipt", publisher, InstallReceipt::fields, InstallReceipt::from)
    val pointer = HelperRecordFile(root.resolve("current.pointer"), "pointer", publisher, ActivationPointer::fields, ActivationPointer::from)

    /** Steps 1-7 for one offer. The caller holds the install lease and the activation fence for the whole call. */
    fun activate(request: ActivationRequest): HelperResult {
        val accepted = (receipt.read() as? StateRead.Valid)?.value ?: return HelperResult.RecoveryRequired("NO_ACCEPTED_RECEIPT")
        val current = (pointer.read() as? StateRead.Valid)?.value ?: return HelperResult.RecoveryRequired("NO_POINTER")
        if (current != ActivationPointer(accepted.versionPath, accepted.dataGeneration)) return HelperResult.RecoveryRequired("POINTER_NOT_ACCEPTED")
        val pending = journal.read()
        if (pending is StateRead.Corrupt) return HelperResult.RecoveryRequired("JOURNAL_CORRUPT")
        if (pending is StateRead.Valid && !pending.value.state.final) return HelperResult.Retryable("ACTIVATION_PENDING")
        val candidate = versionDirName(request.version, request.artifactSha256)
        if (candidate == accepted.versionPath) return HelperResult.Retryable("ALREADY_INSTALLED")
        var entry = ActivationJournal(request.transactionId, request.offerDigest, accepted.versionPath, candidate,
            accepted.dataGeneration, request.candidateDataGeneration, ActivationState.Prepared)
        journal.write(entry)

        if (!ports.stopOwnedProcesses()) return abandon(entry, "PROCESSES_RUNNING")
        entry = entry.copy(state = ActivationState.ProcessesStopped); journal.write(entry)

        when (MsiInstallPlan.outcome(ports.runInstaller())) {
            MsiOutcome.Cancelled -> return abandon(entry, "INSTALL_CANCELLED")
            MsiOutcome.AnotherInstallRunning -> return abandon(entry, "OTHER_INSTALL_RUNNING")
            MsiOutcome.Failed -> return rollBack(entry.copy(state = ActivationState.Installed), "INSTALLER_FAILED")
            else -> Unit
        }
        if (!Files.isDirectory(root.resolve("versions").resolve(candidate))) return rollBack(entry.copy(state = ActivationState.Installed), "VERSION_NOT_STAGED")
        entry = entry.copy(state = ActivationState.Installed); journal.write(entry)

        pointer.write(ActivationPointer(candidate, request.candidateDataGeneration))
        entry = entry.copy(state = ActivationState.PointerPublished); journal.write(entry)

        val launchNonce = nonce()
        entry = entry.copy(state = ActivationState.HealthPending); journal.write(entry)
        val verdict = HealthCheck.judge(launchNonce, request.version, request.nativeAbi, request.candidateDataGeneration, ports.launchCandidate(launchNonce))
        if (verdict is HealthVerdict.Failed) return rollBack(entry, verdict.reason)

        receipt.write(InstallReceipt(request.transactionId, candidate, request.artifactSha256, request.candidateDataGeneration, request.publisher, 1))
        data.accept(request.candidateDataGeneration)
        journal.write(entry.copy(state = ActivationState.Committed))
        return HelperResult.Committed
    }

    /**
     * Replays the journal after a crash or power cut. Before the installer ran nothing changed, so the candidate data is
     * dropped; after it, health was never proven, so the previous accepted pair is restored. Final states stay as they are.
     */
    fun recover(): HelperResult? = when (val read = journal.read()) {
        StateRead.Absent -> null
        StateRead.Corrupt -> HelperResult.RecoveryRequired("JOURNAL_CORRUPT")
        is StateRead.Valid -> when (read.value.state) {
            ActivationState.Committed, ActivationState.RolledBack, ActivationState.RecoveryRequired -> null
            ActivationState.Prepared, ActivationState.ProcessesStopped -> abandon(read.value, "INTERRUPTED")
            else -> rollBack(read.value, "INTERRUPTED")
        }
    }

    /** Step 7: back to the receipt's pair, candidate quarantined. Stops at RecoveryRequired when that pair is not provable. */
    private fun rollBack(entry: ActivationJournal, reason: String): HelperResult {
        journal.write(entry.copy(state = ActivationState.RollingBack, reason = reason))
        val accepted = (receipt.read() as? StateRead.Valid)?.value
        if (accepted == null || accepted.versionPath != entry.previousVersionPath || accepted.dataGeneration != entry.previousDataGeneration ||
            !Files.isDirectory(root.resolve("versions").resolve(accepted.versionPath)) || data.find(accepted.dataGeneration) == null) {
            journal.write(entry.copy(state = ActivationState.RecoveryRequired, reason = "PREVIOUS_PAIR_UNPROVEN"))
            return HelperResult.RecoveryRequired(reason)
        }
        pointer.write(ActivationPointer(accepted.versionPath, accepted.dataGeneration))
        quarantine(entry)
        journal.write(entry.copy(state = ActivationState.RolledBack, reason = reason))
        return HelperResult.RolledBack(reason)
    }

    private fun abandon(entry: ActivationJournal, reason: String): HelperResult {
        data.find(entry.candidateDataGeneration)?.let { data.quarantine(it.id) }
        journal.write(entry.copy(state = ActivationState.RolledBack, reason = reason))
        return HelperResult.Retryable(reason)
    }

    private fun quarantine(entry: ActivationJournal) {
        val staged = root.resolve("versions").resolve(entry.candidateVersionPath)
        if (Files.isDirectory(staged)) {
            val target = root.resolve("quarantine").resolve("${entry.candidateVersionPath}-${entry.transactionId.take(8)}")
            if (!Files.exists(target)) Files.move(staged, target)
        }
        data.find(entry.candidateDataGeneration)?.let { data.quarantine(it.id) }
    }

    /** The accepted build started again and reported healthy; returns the start count now on the receipt. */
    fun recordHealthyStart(): Int {
        val accepted = (receipt.read() as? StateRead.Valid)?.value ?: return 0
        val next = accepted.copy(successfulStarts = (accepted.successfulStarts + 1).coerceAtMost(1000))
        receipt.write(next); return next.successfulStarts
    }

    /**
     * Step 8: after [HealthCheck.STARTS_BEFORE_CLEANUP] good starts and with no owned process left, removes version
     * folders and data generations other than the accepted pair. Quarantined candidates are kept for diagnosis.
     */
    fun cleanup(running: List<OwnedProcess>): List<String> {
        val accepted = (receipt.read() as? StateRead.Valid)?.value ?: return emptyList()
        if (accepted.successfulStarts < HealthCheck.STARTS_BEFORE_CLEANUP || running.isNotEmpty()) return emptyList()
        val journalState = (journal.read() as? StateRead.Valid)?.value?.state
        if (journalState != null && !journalState.final) return emptyList()
        val removed = mutableListOf<String>()
        Files.list(root.resolve("versions")).use { it.toList() }.filter { it.fileName.toString() != accepted.versionPath && VERSION_DIR.matches(it.fileName.toString()) }
            // HOST-09: report only folders that are actually gone; a locked one stays and is retried next start.
            .forEach { file -> if (file.toFile().deleteRecursively()) removed += file.fileName.toString() }
        removed += data.cleanup(setOf(accepted.dataGeneration))
        return removed
    }
}
