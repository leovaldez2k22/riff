package com.musicglass.personal.keep

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** One file to fetch. What is not [needed] may be missing afterwards. [whole]: the address gives a file as it is, so a broken transfer goes on where it stopped. */
internal class KeepFile(val name: String, val url: String, val needed: Boolean = true, val whole: Boolean = true)
internal class KeepPlan(val files: List<KeepFile>, val headers: Map<String, String> = emptyMap(), val words: List<KeptWords> = emptyList())
/** It cannot be had, and asking again by itself would not help. */
internal class KeepStopped(val trouble: KeepTrouble) : Exception(trouble.name)

/**
 * Fetches what waits in [store], one after another. [plan] says where the files are. It blocks nobody and stops when its
 * coroutine does; what was fetched by then is kept.
 */
internal class KeepRun(private val store: KeepStore, private val http: OkHttpClient, private val plan: suspend (Kept) -> KeepPlan, private val room: () -> Long, private val online: () -> Boolean, private val allowed: (Kept) -> Boolean = { true },
    private val retryMs: Long = 3_000, private val clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
    /** @return false when something still waits, for a connection or for a better one. */
    suspend fun run(onNow: (Kept) -> Unit = {}): Boolean {
        while (true) {
            coroutineContext.ensureActive(); store.settled()
            val one = store.next(allowed) ?: return store.next() == null
            store.change(one.id) { it.copy(state = KeepState.Running) }; onNow(one)
            val trouble = try { fetch(one); null } catch (e: KeepStopped) { e.trouble } catch (_: IOException) { coroutineContext.ensureActive(); if (!online()) { store.change(one.id) { it.copy(state = KeepState.Waiting) }; return false }; KeepTrouble.Server }
                finally { if (!coroutineContext[kotlinx.coroutines.Job]!!.isActive) store.change(one.id) { it.copy(state = KeepState.Waiting) } }
            if (trouble != null) store.change(one.id) { it.copy(state = KeepState.Failed, trouble = trouble) }
        }
    }

    private suspend fun fetch(one: Kept) {
        val files = plan(one); val folder = store.folder(one.id)
        for (file in files.files) { if (File(folder, file.name).isFile) continue
            var left = TRIES
            while (true) try { get(one, file, files.headers, folder); break } catch (e: IOException) { if (!file.needed) break; if (--left == 0 || !online()) throw e; delay(retryMs) } catch (e: KeepStopped) { if (file.needed) throw e; break } }
        if (!folder.isDirectory) return
        withContext(Dispatchers.IO) { File(folder, KeepStore.DONE).writeText("1") }; val size = File(folder, KeepStore.MEDIA).length()
        store.change(one.id) { it.copy(state = KeepState.Done, trouble = null, got = size, size = size, words = files.words.filter { word -> File(folder, word.file).isFile }) }
    }

    private suspend fun get(one: Kept, file: KeepFile, headers: Map<String, String>, folder: File) = runInterruptible(Dispatchers.IO) {
        val part = File(folder, "${file.name}.part"); if (!file.whole) part.delete(); val had = part.length()
        val request = Request.Builder().url(file.url).apply { headers.forEach { (k, v) -> header(k, v) }; if (had > 0) header("Range", "bytes=$had-") }.build()
        http.newCall(request).execute().use { said ->
            if (said.code == 416) { part.delete(); throw IOException("Another file now") }
            if (said.code == 401 || said.code == 403) throw KeepStopped(KeepTrouble.Refused)
            if (!said.isSuccessful) throw IOException("HTTP ${said.code}")
            val goesOn = said.code == 206; var got = if (goesOn) had else 0L; val length = said.body.contentLength(); val size = if (length >= 0) got + length else 0L; val main = file.name == KeepStore.MEDIA
            if (room() - maxOf(length, 0) < SPARE) throw KeepStopped(KeepTrouble.Space)
            if (main) store.change(one.id) { it.copy(got = got, size = size) }
            var told = clock(); var checked = got
            FileOutputStream(part, goesOn).use { out -> val input = said.body.byteStream(); val buffer = ByteArray(BUFFER)
                while (true) { val n = input.read(buffer); if (n < 0) break
                    try { out.write(buffer, 0, n) } catch (_: IOException) { throw KeepStopped(if (folder.isDirectory) KeepTrouble.Space else KeepTrouble.Server) }
                    got += n
                    if (Thread.interrupted()) throw InterruptedException()
                    if (got - checked > CHECK) { checked = got; if (store.of(one.id) == null) throw KeepStopped(KeepTrouble.Server); if (room() < SPARE) throw KeepStopped(KeepTrouble.Space) }
                    if (main && clock() - told > TELL_MS) { told = clock(); val now = got; store.change(one.id, keep = false) { it.copy(got = now) } } }
                out.fd.sync() }
            if (length >= 0 && got != size) throw IOException("Cut short"); if (got == 0L) throw IOException("Nothing came")
            if (!part.renameTo(File(folder, file.name))) throw KeepStopped(KeepTrouble.Space)
        }
    }

    companion object { private const val TRIES = 4; private const val BUFFER = 64 * 1024; private const val CHECK = 4L * 1024 * 1024; private const val TELL_MS = 500L; const val SPARE = 256L * 1024 * 1024
        fun client(from: OkHttpClient): OkHttpClient = from.newBuilder().callTimeout(0, TimeUnit.MILLISECONDS).readTimeout(60, TimeUnit.SECONDS).build() }
}
