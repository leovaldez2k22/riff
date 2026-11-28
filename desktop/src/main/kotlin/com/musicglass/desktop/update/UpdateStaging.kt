package com.musicglass.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URI
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.UUID

/** Download progress for the update notice; [total] is the signed size. */
internal data class DownloadProgress(val received: Long = 0, val total: Long = 0)

/**
 * Report F1: a downloaded installer whose bytes matched the signed offer. Only [VerifiedStagingStore] mints one, and
 * [VerifiedStagingStore.revalidate] re-reads the file before anything uses it, so a later swap on disk is caught.
 */
internal class StagedArtifact internal constructor(
    val file: File, val sizeBytes: Long, val sha256: String, val offerDigest: String, internal val identity: String,
)

/**
 * Task 11.4, staging: an app-owned folder of randomly named files. A remote path never names a file here. A partial
 * download keeps a small sidecar (offer digest, size, hash, validator) so it is resumed only into the same signed file.
 */
internal class VerifiedStagingStore(val directory: File) {
    init { check(directory.mkdirs() || directory.isDirectory) { "Cannot create update staging" } }

    internal class Partial(val file: File, val sidecar: File, val etag: String?)

    /** The partial download for [offerDigest], if one was left by an interrupted fetch of the same signed file. */
    internal fun partialFor(offerDigest: String, size: Long, sha256: String): Partial? {
        val sidecars = directory.listFiles { f -> f.name.endsWith(".partial.properties") }.orEmpty()
        for (sidecar in sidecars) {
            val fields = runCatching { readSidecar(sidecar) }.getOrNull() ?: continue
            if (fields["offer"] != offerDigest || fields["size"] != size.toString() || fields["sha256"] != sha256) continue
            val file = File(directory, sidecar.name.removeSuffix(".properties"))
            if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) || file.length() > size) { discard(file, sidecar); continue }
            return Partial(file, sidecar, fields["etag"]?.takeIf { it.isNotEmpty() })
        }
        return null
    }

    internal fun newPartial(offerDigest: String, size: Long, sha256: String, etag: String?): Partial {
        val name = UUID.randomUUID().toString() + ".partial"
        val file = File(directory, name).apply { createNewFile() }
        val sidecar = File(directory, "$name.properties")
        writeSidecar(sidecar, offerDigest, size, sha256, etag)
        return Partial(file, sidecar, etag)
    }

    /** The sidecar is a Properties file, so an ETag's quotes come back exactly as the server sent them. */
    internal fun writeSidecar(sidecar: File, offerDigest: String, size: Long, sha256: String, etag: String?) {
        val properties = java.util.Properties().apply {
            setProperty("offer", offerDigest); setProperty("size", size.toString()); setProperty("sha256", sha256)
            setProperty("etag", etag ?: "")
        }
        sidecar.outputStream().use { properties.store(it, null) }
    }

    private fun readSidecar(sidecar: File): Map<String, String> {
        val properties = java.util.Properties().apply { sidecar.inputStream().use { load(it) } }
        return properties.stringPropertyNames().associateWith { properties.getProperty(it) }
    }

    internal fun discard(file: File, sidecar: File) { file.delete(); sidecar.delete() }

    /** Re-hashes the whole partial file, renames it to its final random name and mints the [StagedArtifact]. */
    internal fun finish(partial: Partial, offerDigest: String, size: Long, sha256: String): StagedArtifact {
        val (length, digest) = measure(partial.file)
        if (length != size) { discard(partial.file, partial.sidecar); throw UpdateTransportException(UpdateTransportError.SIZE_MISMATCH) }
        if (digest != sha256) { discard(partial.file, partial.sidecar); throw UpdateTransportException(UpdateTransportError.HASH_MISMATCH) }
        val final = File(directory, UUID.randomUUID().toString() + ".msi")
        Files.move(partial.file.toPath(), final.toPath(), StandardCopyOption.ATOMIC_MOVE)
        partial.sidecar.delete()
        return StagedArtifact(final, length, digest, offerDigest, identityOf(final))
    }

    /** Before any use: still a regular file in this folder, the same file, the same size and the same bytes. */
    fun revalidate(staged: StagedArtifact) {
        val file = staged.file
        if (file.parentFile?.canonicalFile != directory.canonicalFile || !Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS))
            throw UpdateTransportException(UpdateTransportError.STAGE_CHANGED, "not a staged file")
        if (identityOf(file) != staged.identity) throw UpdateTransportException(UpdateTransportError.STAGE_CHANGED, "file replaced")
        val (length, digest) = measure(file)
        if (length != staged.sizeBytes || digest != staged.sha256) throw UpdateTransportException(UpdateTransportError.STAGE_CHANGED, "bytes changed")
    }

    /** Removes everything but [keep]: old installers and abandoned partials. */
    fun clean(keep: StagedArtifact? = null) {
        directory.listFiles().orEmpty().filter { it != keep?.file }.forEach { it.delete() }
    }

    private fun identityOf(file: File): String {
        val attributes = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        return "${attributes.fileKey() ?: ""}:${attributes.creationTime().toMillis()}:${attributes.size()}"
    }

    private fun measure(file: File): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256"); var length = 0L
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n); length += n }
        }
        return length to digest.digest().joinToString("") { "%02x".format(it) }
    }
}

/**
 * Task 11.4, the downloader: fetches the signed offer's installer into [staging]. It never accepts more bytes than the
 * signed size, hashes as it goes and re-hashes the finished file. An interrupted download resumes only into the same
 * signed file, with Range and If-Range on a strong validator, and only on a matching 206; a 200 starts again from zero.
 * Cancelling removes the partial file; a network failure leaves it to be resumed; a full disk removes it.
 */
internal class BoundedArtifactDownloader(private val http: UpdateHttpClient, private val staging: VerifiedStagingStore,
    /** Writes one chunk at [written]; tests replace it to make the disk fill up part way. */
    private val writeChunk: (RandomAccessFile, ByteArray, Int, Long) -> Unit = { out, bytes, count, _ -> out.write(bytes, 0, count) }) {
    suspend fun stage(offer: EligibleUpdate, progress: MutableStateFlow<DownloadProgress>): StagedArtifact {
        val artifact = offer.manifest.artifact
        return stage(URI(artifact.url), artifact.sizeBytes, artifact.sha256, offer.manifest.payloadSha256, progress)
    }

    internal suspend fun stage(url: URI, size: Long, sha256: String, offerDigest: String,
        progress: MutableStateFlow<DownloadProgress>): StagedArtifact = withContext(Dispatchers.IO) {
        var partial = staging.partialFor(offerDigest, size, sha256)
        val resumeFrom = partial?.takeIf { it.etag != null && it.file.length() in 1 until size }?.file?.length() ?: 0L
        if (partial != null && resumeFrom == 0L) { staging.discard(partial.file, partial.sidecar); partial = null }
        val headers = if (resumeFrom > 0) mapOf("Range" to "bytes=$resumeFrom-", "If-Range" to partial!!.etag!!) else emptyMap()
        var completed = false
        var cancelled = false
        try {
            http.get(url, headers).use { response ->
                val etag = response.headers["etag"]?.takeIf { !it.startsWith("W/") } // strong validators only
                val append = when (response.status) {
                    206 -> {
                        val range = response.headers["content-range"]
                        val match = range?.let { Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(it.trim()) }
                        if (resumeFrom == 0L || match == null || match.groupValues[1].toLong() != resumeFrom ||
                            match.groupValues[3].toLong() != size || match.groupValues[2].toLong() != size - 1)
                            throw UpdateTransportException(UpdateTransportError.PROTOCOL, "unexpected range $range")
                        true
                    }
                    200 -> false
                    else -> throw UpdateTransportException(UpdateTransportError.HTTP_STATUS, "HTTP ${response.status}")
                }
                val expected = if (append) size - resumeFrom else size
                response.contentLength?.let { if (it != expected) throw UpdateTransportException(UpdateTransportError.SIZE_MISMATCH, "length $it") }
                if (!append) {
                    partial?.let { staging.discard(it.file, it.sidecar) }
                    partial = staging.newPartial(offerDigest, size, sha256, etag)
                } else staging.writeSidecar(partial!!.sidecar, offerDigest, size, sha256, partial!!.etag)
                val target = partial!!
                // A blocking socket read ignores cancellation, so a cancel closes the connection to end it at once. The close
                // runs on the cancelling thread (unconfined, started at once): waiting for a free IO thread could take as
                // long as the read timeout when the pool is busy, which the full desktop suite showed.
                val watcher = launch(Dispatchers.Unconfined, start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                    try { awaitCancellation() } finally { response.close() }
                }
                try { RandomAccessFile(target.file, "rw").use { out ->
                    var written = if (append) resumeFrom else 0L
                    out.setLength(written); out.seek(written)
                    progress.value = DownloadProgress(written, size)
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        try { ensureActive() } catch (error: kotlinx.coroutines.CancellationException) { cancelled = true; throw error }
                        val n = response.body.read(buffer)
                        if (n < 0) break
                        if (written + n > size) throw UpdateTransportException(UpdateTransportError.SIZE_LIMIT)
                        try { writeChunk(out, buffer, n, written) } catch (error: IOException) {
                            if (diskFull(error)) { staging.discard(target.file, target.sidecar); throw UpdateTransportException(UpdateTransportError.DISK_FULL, cause = error) }
                            throw error
                        }
                        written += n
                        progress.value = DownloadProgress(written, size)
                    }
                    out.fd.sync()
                    if (written != size) throw UpdateTransportException(UpdateTransportError.SIZE_MISMATCH, "got $written of $size")
                } } finally { watcher.cancel() }
            }
            val staged = staging.finish(partial!!, offerDigest, size, sha256)
            completed = true
            staged
        } catch (error: kotlinx.coroutines.CancellationException) {
            cancelled = true; throw error
        } catch (error: UpdateTransportException) {
            if (!isActive) { cancelled = true; throw kotlinx.coroutines.CancellationException("update download cancelled").apply { initCause(error) } }
            // Size or protocol faults mean these bytes are not the signed file: never keep them for a resume.
            if (error.code != UpdateTransportError.NETWORK) partial?.let { staging.discard(it.file, it.sidecar) }
            throw error
        } finally {
            if (!completed && cancelled) partial?.let { staging.discard(it.file, it.sidecar) }
        }
    }

    private fun diskFull(error: IOException): Boolean {
        val text = (error.message ?: "").lowercase()
        return "not enough space" in text || "no space" in text || "disk full" in text || "there is not enough space" in text
    }
}
