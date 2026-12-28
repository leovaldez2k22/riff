package com.musicglass.personal.keep

import kotlinx.coroutines.NonCancellable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** One file to fetch. What is not [needed] may be missing afterwards. [whole]: the address gives a file as it is, so a broken transfer goes on where it stopped. */
internal class KeepFile(val name: String, val url: String, val needed: Boolean = true, val whole: Boolean = true,
    /** For YouTube: its own headers, whether it is given in bounded pieces only, how long it is, and what pours it out when it has no address. */
    val headers: Map<String, String>? = null, val ranged: Boolean = false, val length: Long = 0, /** What comes now is written behind what is there already, and whatever there is of it is a whole one. */
    val grows: Boolean = false, val pour: (() -> Flow<ByteArray>)? = null)
internal class KeepPlan(val files: List<KeepFile>, val headers: Map<String, String> = emptyMap(), val words: List<KeptWords> = emptyList(),
    /** Told when a transfer broke, before the plan is asked for again: addresses grow old. */
    val broke: () -> Unit = {})
/** YouTube gave nothing to fetch: worth another try, and when that was the last one it says so. */
internal class KeepRefused(cause: Throwable) : IOException("Nothing given", cause)
/** The user stopped it for now, or took it off the list. */
private class KeepHeld : Exception("Held")
/** It cannot be had, and asking again by itself would not help. */
internal class KeepStopped(val trouble: KeepTrouble) : Exception(trouble.name)

/**
 * Fetches what waits in [store], one after another. [plan] says where the files are. It blocks nobody and stops when its
 * coroutine does; what was fetched by then is kept.
 */
internal class KeepRun(private val store: KeepStore, private val http: OkHttpClient, private val plan: suspend (Kept) -> KeepPlan, private val room: () -> Long, private val online: () -> Boolean, private val allowed: (Kept) -> Boolean = { true },
    private val retryMs: Long = 3_000, private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    /** Makes the one file that is to stand outside Riff, and takes a half one away. */
    private val make: suspend (Kept, List<File>, (String) -> Unit, (Float) -> Unit) -> Pair<String, Long> = { _, _, _, _ -> throw KeepStopped(KeepTrouble.File) }, private val drop: (String) -> Unit = {},
    /** Makes a part of a video straight from where it lies, so that no more is fetched than that; false where it cannot. */
    private val cuts: (KeepPlan) -> Boolean = { false }, private val cut: suspend (Kept, KeepPlan, (String) -> Unit, (Float) -> Unit) -> Pair<String, Long> = { _, _, _, _ -> throw KeepStopped(KeepTrouble.File) }) {
    /** @return false when something still waits, for a connection or for a better one. */
    suspend fun run(onOver: (Kept) -> Unit = {}, onNow: (Kept) -> Unit = {}): Boolean {
        while (true) {
            coroutineContext.ensureActive(); store.settled()
            val one = store.next(allowed) ?: return store.next() == null
            store.change(one.id) { if (it.state == KeepState.Paused) it else it.copy(state = KeepState.Running) }; onNow(one)
            val trouble = try { val done = fetch(one); if (done != null) onOver(done); null } catch (_: KeepHeld) { null } catch (e: KeepStopped) { e.trouble } catch (e: IOException) { coroutineContext.ensureActive(); if (!online()) { store.change(one.id, how = ::waits); return false }; if (e is KeepRefused) KeepTrouble.Refused else KeepTrouble.Server }
                finally { if (!coroutineContext[kotlinx.coroutines.Job]!!.isActive) store.change(one.id, how = ::waits) }
            if (trouble != null) { store.change(one.id) { it.copy(state = KeepState.Failed, trouble = trouble, saving = null) }; if (store.of(one.id) != null) onOver(one.copy(state = KeepState.Failed, trouble = trouble)) }
        }
    }

    /** One the user has paused meanwhile stays so. */
    private fun waits(one: Kept) = if (one.state == KeepState.Running) one.copy(state = KeepState.Waiting) else one

    /** @return it as it is now, or null when it went meanwhile. */
    private suspend fun fetch(one: Kept): Kept? {
        store.ready(one)?.let { return putOut(one, it) }
        val folder = store.folder(one.id); var left = TRIES; var files: KeepPlan? = null
        while (true) { try { val now = files ?: plan(one).also { files = it }
                if (one.cut != null && cuts(now)) return putOut(one, emptyList(), again = true) { begun, progress -> cut(one, now, begun, progress) }
                for (file in now.files) { if (File(folder, file.name).isFile) continue
                    try { if (file.pour != null || file.ranged || file.headers != null) bring(one, file, folder) else get(one, file, now.headers, folder) }
                    catch (e: IOException) { if (file.needed) throw e } catch (e: KeepStopped) { if (file.needed) throw e } }
                break }
            catch (e: IOException) { coroutineContext.ensureActive(); if (--left == 0 || !online()) throw e; files?.broke?.invoke(); files = null; delay(retryMs) } }
        if (!folder.isDirectory) return null
        withContext(Dispatchers.IO) { File(folder, KeepStore.DONE).writeText("1") }; val size = KeepStore.weight(folder)
        if (one.phone) return putOut(one, listOf(KeepStore.MEDIA, KeepStore.SOUND).mapNotNull { store.beside(one.id, it) })
        store.change(one.id) { it.copy(state = KeepState.Done, trouble = null, got = size, size = size, words = files?.words.orEmpty().filter { word -> File(folder, word.file).isFile }) }
        return store.of(one.id)?.copy(state = KeepState.Done, trouble = null)
    }

    /** Out of Riff's own files the one that every app can open. */
    private suspend fun putOut(one: Kept, from: List<File>, again: Boolean = false, work: suspend ((String) -> Unit, (Float) -> Unit) -> Pair<String, Long> = { begun, progress -> make(one, from, begun, progress) }): Kept? {
        one.out?.let { withContext(Dispatchers.IO) { drop(it) } }
        if (room() - from.sumOf { it.length() } < SPARE) throw KeepStopped(KeepTrouble.Space)
        store.change(one.id, keep = false) { it.copy(saving = 0) }; var told = 0; var begun: String? = null; var whole = false
        try { val (at, size) = work({ where -> begun = where; store.change(one.id) { it.copy(out = where) } }) { part -> val now = (part * 100).toInt().coerceIn(0, 99); if (now != told) { told = now; goesOn(one); store.change(one.id, keep = false) { it.copy(saving = now) } } }
            goesOn(one); store.placed(one.id, at, size); whole = true; return one.copy(state = KeepState.Done, trouble = null, out = at, got = size, size = size)
        } catch (e: CancellationException) { throw e } catch (e: KeepStopped) { throw e } catch (e: KeepHeld) { throw e }
        catch (e: Exception) { coroutineContext.ensureActive(); if (again && e is IOException) throw e; throw KeepStopped(if (room() < SPARE) KeepTrouble.Space else KeepTrouble.File) }
        finally { if (!whole) { begun?.let { withContext(NonCancellable + Dispatchers.IO) { drop(it) } }; store.change(one.id) { it.copy(out = null, saving = null) } } }
    }
    private fun goesOn(one: Kept) { store.of(one.id).let { if (it == null || it.state == KeepState.Paused) throw KeepHeld() } }

    /** A file of YouTube's: poured out by its own protocol, or asked for in pieces. */
    private suspend fun bring(one: Kept, file: KeepFile, folder: File) = withContext(Dispatchers.IO) {
        val part = File(folder, "${file.name}.part"); val main = file.name == KeepStore.MEDIA
        // Only a file of the same length can be the same one.
        if (!file.grows && (!main || file.pour != null || file.length <= 0 || store.of(one.id)?.size != file.length)) part.delete()
        var got = part.length(); var checked = got; var told = clock(); var looked = told; if (room() - file.length * (if (one.phone) 2 else 1) < SPARE) throw KeepStopped(KeepTrouble.Space); if (main) store.change(one.id) { it.copy(got = got, size = file.length) }
        FileOutputStream(part, true).use { out ->
            suspend fun writeOut(data: ByteArray, count: Int) { coroutineContext.ensureActive(); try { out.write(data, 0, count) } catch (_: IOException) { throw KeepStopped(if (folder.isDirectory) KeepTrouble.Space else KeepTrouble.Server) }
                got += count; if (got - checked > CHECK) { checked = got; if (room() < SPARE) throw KeepStopped(KeepTrouble.Space) }
                if (clock() - looked > TELL_MS) { looked = clock(); goesOn(one) }
                if (main && clock() - told > TELL_MS) { told = clock(); val now = got; store.change(one.id, keep = false) { it.copy(got = now) } } }
            if (file.pour != null) try { file.pour.invoke().collect { writeOut(it, it.size) } } catch (e: CancellationException) { throw e } catch (e: KeepStopped) { if (!file.grows || got == 0L) throw e } catch (e: IOException) { throw e } catch (e: RuntimeException) { throw IOException("Broken stream", e) }
            else { val buffer = ByteArray(BUFFER)
                while (true) { val end = got + PIECE - 1; val at = file.url.toHttpUrl().let { if (file.ranged) it.newBuilder().setQueryParameter("range", "$got-$end").build() else it }
                    val request = Request.Builder().url(at).apply { file.headers?.forEach { (k, v) -> header(k, v) }; if (!file.ranged) header("Range", "bytes=$got-$end") }.build(); val before = got
                    val all = http.newCall(request).execute().use { said -> if (said.code == 416 && got > 0) return@use got; if (!said.isSuccessful) throw IOException("HTTP ${said.code}")
                        val input = said.body.byteStream(); while (true) { val n = input.read(buffer); if (n < 0) break; writeOut(buffer, n) }
                        said.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: file.length.takeIf { it > 0 } ?: if (got - before < PIECE) got else Long.MAX_VALUE }
                    if (got >= all) break; if (got == before) throw IOException("Nothing came") } }
            out.fd.sync() }
        if (got == 0L || file.length > 0 && got != file.length) throw IOException("Cut short"); if (!part.renameTo(File(folder, file.name))) throw KeepStopped(KeepTrouble.Space)
    }

    private suspend fun get(one: Kept, file: KeepFile, headers: Map<String, String>, folder: File) = runInterruptible(Dispatchers.IO) {
        val part = File(folder, "${file.name}.part"); if (!file.whole) part.delete(); val had = part.length()
        val request = Request.Builder().url(file.url).apply { headers.forEach { (k, v) -> header(k, v) }; if (had > 0) header("Range", "bytes=$had-") }.build()
        http.newCall(request).execute().use { said ->
            if (said.code == 416) { part.delete(); throw IOException("Another file now") }
            if (said.code == 401 || said.code == 403) throw KeepStopped(KeepTrouble.Refused)
            if (!said.isSuccessful) throw IOException("HTTP ${said.code}")
            val goesOn = said.code == 206; var got = if (goesOn) had else 0L; val length = said.body.contentLength(); val size = if (length >= 0) got + length else 0L; val main = file.name == KeepStore.MEDIA
            if (room() - maxOf(length, 0) * (if (one.phone) 2 else 1) < SPARE) throw KeepStopped(KeepTrouble.Space)
            if (main) store.change(one.id) { it.copy(got = got, size = size) }
            var told = clock(); var looked = told; var checked = got
            FileOutputStream(part, goesOn).use { out -> val input = said.body.byteStream(); val buffer = ByteArray(BUFFER)
                while (true) { val n = input.read(buffer); if (n < 0) break
                    try { out.write(buffer, 0, n) } catch (_: IOException) { throw KeepStopped(if (folder.isDirectory) KeepTrouble.Space else KeepTrouble.Server) }
                    got += n
                    if (Thread.interrupted()) throw InterruptedException()
                    if (got - checked > CHECK) { checked = got; if (room() < SPARE) throw KeepStopped(KeepTrouble.Space) }
                    if (clock() - looked > TELL_MS) { looked = clock(); goesOn(one) }
                    if (main && clock() - told > TELL_MS) { told = clock(); val now = got; store.change(one.id, keep = false) { it.copy(got = now) } } }
                out.fd.sync() }
            if (length >= 0 && got != size) throw IOException("Cut short"); if (got == 0L) throw IOException("Nothing came")
            if (!part.renameTo(File(folder, file.name))) throw KeepStopped(KeepTrouble.Space)
        }
    }

    companion object { private const val TRIES = 4; private const val BUFFER = 64 * 1024; private const val PIECE = 8L * 1024 * 1024; private const val CHECK = 4L * 1024 * 1024; private const val TELL_MS = 500L; const val SPARE = 256L * 1024 * 1024
        fun client(from: OkHttpClient): OkHttpClient = from.newBuilder().callTimeout(0, TimeUnit.MILLISECONDS).readTimeout(60, TimeUnit.SECONDS).build() }
}
