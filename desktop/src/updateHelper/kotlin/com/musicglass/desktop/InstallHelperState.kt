package com.musicglass.desktop

import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption.WRITE
import java.security.MessageDigest

/*
 * Task 11.5 (report P5-04/P5-05, F3 and Appendix A.2): the install helper's durable state. Everything here is small,
 * versioned, digest-checked text in the helper's own folder. A file that is missing a field, too long, or whose digest
 * does not match reads as corrupt, and corrupt state means RecoveryRequired, never a guess. The digest catches torn or
 * damaged writes; as the threat model already says, it does not stop a same-user attacker who rewrites the folder.
 */

internal enum class ActivationState {
    Prepared, ProcessesStopped, Installed, PointerPublished, HealthPending, Committed, RollingBack, RolledBack, RecoveryRequired;
    val final get() = this == Committed || this == RolledBack || this == RecoveryRequired
}

/** Version folders are `versions/<version>-<artifact digest>`; only names of that shape are ever stored or resolved. */
internal val VERSION_DIR = Regex("""\d{1,4}\.\d{1,4}\.\d{1,4}(?:-rc\d{1,4})?-[0-9a-f]{64}""")
internal fun versionDirName(version: String, artifactSha256: String): String =
    "$version-$artifactSha256".also { require(VERSION_DIR.matches(it)) { "Not a version folder name" } }

internal data class ActivationJournal(
    val transactionId: String, val offerDigest: String,
    val previousVersionPath: String, val candidateVersionPath: String,
    val previousDataGeneration: String, val candidateDataGeneration: String,
    val state: ActivationState, val reason: String? = null,
) {
    init {
        require(TRANSACTION.matches(transactionId) && SHA.matches(offerDigest)) { "Journal identity invalid" }
        require(VERSION_DIR.matches(previousVersionPath) && VERSION_DIR.matches(candidateVersionPath)) { "Journal version folder invalid" }
        require(CompatibleDataGenerationStore.ID.matches(previousDataGeneration) && CompatibleDataGenerationStore.ID.matches(candidateDataGeneration)) { "Journal data generation invalid" }
        require(reason == null || REASON.matches(reason)) { "Journal reason invalid" }
    }
    internal fun fields() = linkedMapOf("transaction" to transactionId, "offer" to offerDigest, "previous" to previousVersionPath,
        "candidate" to candidateVersionPath, "previousData" to previousDataGeneration, "candidateData" to candidateDataGeneration,
        "state" to state.name) + (reason?.let { mapOf("reason" to it) } ?: emptyMap())

    companion object {
        internal val TRANSACTION = Regex("[0-9a-f]{32}")
        internal val SHA = Regex("[0-9a-f]{64}")
        internal val REASON = Regex("[A-Z_]{1,48}")
        internal fun from(fields: Map<String, String>): ActivationJournal = ActivationJournal(fields.getValue("transaction"), fields.getValue("offer"),
            fields.getValue("previous"), fields.getValue("candidate"), fields.getValue("previousData"), fields.getValue("candidateData"),
            ActivationState.valueOf(fields.getValue("state")), fields["reason"])
    }
}

/**
 * Appendix A.2: the last accepted install, the only pair rollback may return to. It records the binary folder and
 * digest, its data generation, the publisher decision that admitted it and the transaction that installed it.
 */
internal data class InstallReceipt(val transactionId: String, val versionPath: String, val binaryDigest: String,
    val dataGeneration: String, val publisher: String, val successfulStarts: Int = 0) {
    init {
        require(ActivationJournal.TRANSACTION.matches(transactionId) && VERSION_DIR.matches(versionPath)) { "Receipt identity invalid" }
        require(ActivationJournal.SHA.matches(binaryDigest) && CompatibleDataGenerationStore.ID.matches(dataGeneration)) { "Receipt binding invalid" }
        require(PUBLISHER.matches(publisher) && successfulStarts in 0..1000) { "Receipt decision invalid" }
    }
    internal fun fields() = linkedMapOf("transaction" to transactionId, "version" to versionPath, "binary" to binaryDigest,
        "data" to dataGeneration, "publisher" to publisher, "starts" to successfulStarts.toString())
    companion object {
        private val PUBLISHER = Regex("[A-Za-z0-9 .,_:=-]{1,128}")
        internal fun from(fields: Map<String, String>) = InstallReceipt(fields.getValue("transaction"), fields.getValue("version"),
            fields.getValue("binary"), fields.getValue("data"), fields.getValue("publisher"), fields.getValue("starts").toInt())
    }
}

/** Report F3 step 5: which version folder and data generation the bootstrapper starts. */
internal data class ActivationPointer(val versionPath: String, val dataGeneration: String) {
    init { require(VERSION_DIR.matches(versionPath) && CompatibleDataGenerationStore.ID.matches(dataGeneration)) { "Pointer invalid" } }
    internal fun fields() = linkedMapOf("version" to versionPath, "data" to dataGeneration)
    companion object { internal fun from(fields: Map<String, String>) = ActivationPointer(fields.getValue("version"), fields.getValue("data")) }
}

internal sealed interface StateRead<out T> {
    data object Absent : StateRead<Nothing>
    data object Corrupt : StateRead<Nothing>
    data class Valid<T>(val value: T) : StateRead<T>
}

/**
 * One digest-checked record file. Writes go to a forced temporary file in the same folder, then [publisher] replaces
 * the record in one step (MoveFileExW with write-through on Windows), so a power cut leaves the old or the new record.
 */
internal class HelperRecordFile<T>(private val file: Path, private val kind: String, private val publisher: UpdateStatePublisher,
    private val encode: (T) -> Map<String, String>, private val decode: (Map<String, String>) -> T) {
    fun read(): StateRead<T> {
        if (!Files.exists(file)) return StateRead.Absent
        return runCatching {
            if (Files.size(file) > MAX_BYTES) return StateRead.Corrupt
            val lines = Files.readAllLines(file, Charsets.US_ASCII)
            val body = lines.dropLast(1).joinToString("\n")
            if (lines.lastOrNull() != "sha256=${helperSha256(body)}") return StateRead.Corrupt
            val fields = lines.dropLast(1).associate { it.substringBefore('=') to it.substringAfter('=') }
            if (fields["kind"] != kind || fields["format"] != "1") return StateRead.Corrupt
            StateRead.Valid(decode(fields))
        }.getOrElse { StateRead.Corrupt }
    }
    fun write(value: T) {
        val body = (linkedMapOf("kind" to kind, "format" to "1") + encode(value)).entries.joinToString("\n") { "${it.key}=${it.value}" }
        val text = "$body\nsha256=${helperSha256(body)}\n"
        check(text.length <= MAX_BYTES) { "Record too large" }
        val temporary = Files.createTempFile(file.parent, file.fileName.toString(), ".tmp")
        try {
            FileChannel.open(temporary, WRITE).use { it.write(java.nio.ByteBuffer.wrap(text.toByteArray(Charsets.US_ASCII))); it.force(true) }
            publisher.replace(temporary, file)
        } finally { Files.deleteIfExists(temporary) }
    }
    fun delete() { Files.deleteIfExists(file) }
    companion object { const val MAX_BYTES = 4096 }
}

internal fun helperSha256(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.US_ASCII)).joinToString("") { "%02x".format(it) }
internal fun helperSha256(file: File): String = MessageDigest.getInstance("SHA-256").let { digest ->
    file.inputStream().use { input -> val buffer = ByteArray(64 * 1024); while (true) { val read = input.read(buffer); if (read < 0) break; digest.update(buffer, 0, read) } }
    digest.digest().joinToString("") { "%02x".format(it) }
}

/** Same-folder atomic replacement for tests and non-Windows hosts; production uses [WindowsUpdateStatePublisher]. */
internal object MoveUpdateStatePublisher : UpdateStatePublisher {
    override fun replace(temporary: Path, destination: Path) {
        Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}
