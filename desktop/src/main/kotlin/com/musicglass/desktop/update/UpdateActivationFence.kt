package com.musicglass.desktop

import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE

/**
 * Report Appendix A.1 (Task 11.5): the exact offer an activation was authorised for, written before the app exits.
 * Fields are the signed envelope's: its digest, sequence, version and artifact digest.
 */
internal data class ActivationFence(val payloadSha256: String, val sequence: Long, val version: String, val artifactSha256: String) {
    init {
        require(SHA.matches(payloadSha256) && SHA.matches(artifactSha256)) { "Fence digests are SHA-256" }
        require(sequence in 1..UPDATE_MAX_SEQUENCE) { "Fence sequence out of range" }
        require(UpdateVersion.parse(version) != null) { "Fence version invalid" }
    }
    fun encode(): String = "fence=1\npayload=$payloadSha256\nsequence=$sequence\nversion=$version\nartifact=$artifactSha256\n"

    companion object {
        private val SHA = Regex("[0-9a-f]{64}")
        fun of(offer: EligibleUpdate) = ActivationFence(offer.manifest.payloadSha256, offer.manifest.releaseSequence,
            offer.manifest.version.toString(), offer.manifest.artifact.sha256)
        fun decode(text: String): ActivationFence? = runCatching {
            val fields = text.lines().filter { it.isNotEmpty() }.associate { it.substringBefore('=') to it.substringAfter('=') }
            if (fields["fence"] != "1") return null
            ActivationFence(fields.getValue("payload"), fields.getValue("sequence").toLong(), fields.getValue("version"), fields.getValue("artifact"))
        }.getOrNull()
    }
}

/** Lost the race: another activation holds the lease, or the offer is no longer the newest accepted one. */
internal class ActivationRefused(val reason: String) : IOException(reason)

/**
 * The install lease (report F3 step 1) and the activation fence (Appendix A.1) in one API, so installer code never
 * touches store files or locks itself. Lock order is fixed: install lease, then the scope's freshness transaction,
 * then the caller's journal. Downloads happen before this call, never under it.
 */
internal class UpdateActivationCoordinator(private val root: Path, private val store: UpdateFreshnessStore,
    private val publisher: UpdateStatePublisher = WindowsUpdateStatePublisher, private val leaseTimeoutMs: Long = 0) {
    init { Files.createDirectories(root) }

    private fun scopeId(scope: UpdateScope): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest("${scope.appId}\u0000${scope.channel}\u0000${scope.target}".toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
    fun fencePath(scope: UpdateScope): Path = root.resolve("${scopeId(scope)}.fence")

    /** The fence an unfinished activation left, for crash recovery to reconcile with the helper's journal. */
    fun pendingFence(scope: UpdateScope): ActivationFence? = fencePath(scope).takeIf { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
        ?.let { runCatching { Files.readString(it) }.getOrNull() }?.let(ActivationFence::decode)

    /**
     * Takes the scope's install lease (refusing at once if another activation holds it), rechecks inside the freshness
     * transaction that [offer] is still exactly the accepted record, writes the fence, then runs [action]. A newer
     * offer seen meanwhile refuses this activation rather than silently replacing it. The fence stays for the helper;
     * [clearFence] removes it once the helper commits or rolls back.
     */
    suspend fun <T> withActivationLease(offer: EligibleUpdate, action: suspend (ActivationFence) -> T): T {
        val scope = offer.scope
        val lockPath = root.resolve("${scopeId(scope)}.install.lock")
        FileChannel.open(lockPath, CREATE, WRITE, LinkOption.NOFOLLOW_LINKS).use { channel ->
            val started = System.nanoTime()
            var lock: FileLock? = null
            while (lock == null) {
                lock = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null }
                if (lock == null) {
                    if ((System.nanoTime() - started) / 1_000_000 >= leaseTimeoutMs) throw ActivationRefused("INSTALL_IN_PROGRESS")
                    Thread.sleep(20)
                }
            }
            lock.use {
                val fence = ActivationFence.of(offer)
                store.transaction(scope) { record, _ ->
                    if (record == null || record.sequence != fence.sequence || record.digest != fence.payloadSha256)
                        throw ActivationRefused("OFFER_SUPERSEDED")
                    val existing = pendingFence(scope)
                    if (existing != null && existing != fence) throw ActivationRefused("OTHER_ACTIVATION_PENDING")
                    val temporary = Files.createTempFile(root, "fence", ".tmp")
                    FileChannel.open(temporary, WRITE).use { it.write(java.nio.ByteBuffer.wrap(fence.encode().toByteArray(Charsets.US_ASCII))); it.force(true) }
                    publisher.replace(temporary, fencePath(scope))
                }
                return action(fence)
            }
        }
    }

    /** Called with the helper's final journal state; never lowers any freshness value. */
    fun clearFence(scope: UpdateScope, fence: ActivationFence) {
        if (pendingFence(scope) == fence) Files.deleteIfExists(fencePath(scope))
    }
}
