package com.musicglass.desktop

import java.io.File
import java.io.InputStream
import java.net.URI
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A release of its own, that stays when Riff's own releases move on; the phone fetches the same file. */
internal const val SING_MODEL_URL = "https://github.com/leovaldez2k22/riff/releases/download/models-1/spleeter-2stems.onnx"

/** What stands between a song and its instrumental: [part] of the file has come, or [failure] says why none did. */
internal data class SingFetch(val part: Float, val failure: String? = null) { val running get() = failure == null }

internal const val SING_NO_SPACE = "There is not enough free space on this PC for Sing's file."
internal const val SING_UNREACHABLE = "Sing's file could not be fetched. Check your connection and try again."
internal const val SING_WRONG_FILE = "The file that came was not the right one, so it was not kept."

/**
 * 0.51.0 (owner, 27 December 2026): Sing's model was 79 MB of every installer, for everyone. It is fetched when Sing is
 * first used, gets its name only after its SHA-256 was checked, and goes when the user deletes it. Earlier versions
 * unpacked their own copy under the same name, so who has used Sing before fetches nothing.
 */
internal class SingModelStore(
    private val folder: File,
    private val size: Long = SING_MODEL_SIZE,
    private val sha: String = SING_MODEL_SHA,
    private val free: () -> Long = { folder.usableSpace },
    private val open: () -> InputStream = ::openSingModel,
) {
    private val file = File(folder, "spleeter-2stems-$sha.onnx")
    fun kept(): File? = file.takeIf { it.isFile && it.length() == size }
    fun delete(): Boolean = !file.exists() || file.delete()

    /** Null when the model is here; else what to tell. Stopping leaves nothing behind. */
    suspend fun fetch(progress: (Float) -> Unit): String? = withContext(Dispatchers.IO) {
        if (kept() != null) return@withContext null
        folder.mkdirs()
        folder.listFiles { found -> found.name.endsWith(".part") }.orEmpty().forEach { it.delete() }
        if (free() < size + SPARE_BYTES) return@withContext SING_NO_SPACE
        val part = File(folder, "${file.name}.part")
        try {
            val input = try { open() } catch (_: java.io.IOException) { ensureActive(); return@withContext SING_UNREACHABLE }
            val digest = MessageDigest.getInstance("SHA-256"); var got = 0L
            val heard = java.util.concurrent.atomic.AtomicLong(System.nanoTime())
            // A read that waits for the network ends only when the stream is closed: by a stop, or after a long silence.
            val watch = launch { try { while (System.nanoTime() - heard.get() < SILENCE_NANOS) delay(500) } finally { input.close() } }
            try {
                input.use { from -> part.outputStream().use { to ->
                    val bytes = ByteArray(65_536)
                    while (true) {
                        val n = from.read(bytes); if (n < 0) break
                        ensureActive(); heard.set(System.nanoTime()); got += n
                        if (got > size) return@withContext SING_WRONG_FILE
                        digest.update(bytes, 0, n); to.write(bytes, 0, n); progress(got.toFloat() / size)
                    }
                } }
            } catch (_: java.io.IOException) { ensureActive(); return@withContext if (free() < SPARE_BYTES) SING_NO_SPACE else SING_UNREACHABLE }
            finally { watch.cancel() }
            if (got != size) return@withContext SING_UNREACHABLE
            if (digest.digest().joinToString("") { "%02x".format(it) } != sha) return@withContext SING_WRONG_FILE
            Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            null
        } finally { part.delete() }
    }
    private companion object { const val SPARE_BYTES = 50L * 1024 * 1024; const val SILENCE_NANOS = 30_000_000_000L }
}

private fun openSingModel(): InputStream {
    val request = HttpRequest.newBuilder(URI(SING_MODEL_URL)).timeout(Duration.ofSeconds(30)).header("Accept", "application/octet-stream").GET().build()
    val answer = DesktopMediaHttp.client.send(request, HttpResponse.BodyHandlers.ofInputStream())
    if (answer.statusCode() != 200) { answer.body().close(); throw java.io.IOException("Sing model answered ${answer.statusCode()}") }
    return answer.body()
}
