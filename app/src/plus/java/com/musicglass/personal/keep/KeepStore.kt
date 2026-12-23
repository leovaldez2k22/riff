package com.musicglass.personal.keep

import android.content.Context
import com.musicglass.personal.sha256Hex
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject

internal enum class KeepState { Waiting, Running, Done, Failed }
internal enum class KeepTrouble { Space, Refused, Server }
/** Subtitles that came apart from the film; [file] is in the same folder. */
internal data class KeptWords(val file: String, val language: String?, val name: String, val first: Boolean)
/**
 * A song, a film or an episode kept on the phone. [by] is the artist or the series, [album] an album or which episode it is.
 * [placeMs] is where a film was left, and [unsent] that its server does not know yet.
 */
internal data class Kept(val id: String, val film: Boolean, val title: String, val by: String = "", val album: String = "", val seconds: Int = 0, val artwork: String? = null, val order: Int = 0, val state: KeepState = KeepState.Waiting,
    val trouble: KeepTrouble? = null, val got: Long = 0, val size: Long = 0, val at: Long = 0, val words: List<KeptWords> = emptyList(), val placeMs: Long = 0, val unsent: Boolean = false,
    /** For a video of YouTube's: how many lines tall it may be, 0 for its sound alone; and its channel. */
    val high: Int = 0, val source: String? = null) {
    /** How much of it is here, 0 to 100, or null while its length is not known. */
    val part: Int? get() = if (state == KeepState.Done) 100 else if (size > 0) (got * 100 / size).toInt().coerceIn(0, 99) else null
}

/**
 * What the user keeps on the phone besides YouTube Music's songs: a folder for each, holding the file and what is known
 * of it. The list is read once and every change goes through one thread, so the folders and the list agree.
 */
internal class KeepStore(private val root: File, private val disk: Executor = Executors.newSingleThreadExecutor { Thread(it, "keep").apply { isDaemon = true } }) {
    private val list = MutableStateFlow<List<Kept>>(emptyList())
    val all: StateFlow<List<Kept>> = list.asStateFlow()
    init { disk.execute { root.mkdirs(); list.value = root.listFiles().orEmpty().mapNotNull { folder -> read(folder) }.sortedBy { it.at } } }

    fun folder(id: String) = File(root, sha256Hex(id))
    /** The finished file of [id], or null. Asks the disk only, so it can be trusted before the list is read. */
    fun media(id: String): File? = File(folder(id), MEDIA).takeIf { it.isFile && File(folder(id), DONE).isFile }
    fun beside(id: String, name: String): File? = File(folder(id), name).takeIf { it.isFile }
    fun of(id: String): Kept? = list.value.firstOrNull { it.id == id }
    fun next(allowed: (Kept) -> Boolean = { true }): Kept? = list.value.firstOrNull { it.state == KeepState.Waiting && allowed(it) }

    /** Returns once everything asked for before is done, the first reading of the list included. */
    suspend fun settled() = suspendCancellableCoroutine { go -> disk.execute { go.resume(Unit) } }

    /** Adds what is not here yet, and lets what failed try again. [then] runs when they stand in the list. */
    fun add(what: List<Kept>, then: () -> Unit = {}) = disk.execute {
        val now = System.currentTimeMillis()
        what.forEachIndexed { at, one -> val old = of(one.id)
            if (old == null || old.state == KeepState.Failed) { folder(one.id).mkdirs(); put(one.copy(state = KeepState.Waiting, trouble = null, at = old?.at ?: (now + at))) } }
        then()
    }
    /** Changes [id] unless it was removed; [keep] writes it down, which a mere count of bytes does not need. */
    fun change(id: String, keep: Boolean = true, how: (Kept) -> Kept) = disk.execute { of(id)?.let { val next = how(it); if (next == it) return@execute; if (keep) put(next) else show(next) } }
    fun remove(ids: Collection<String>) = disk.execute { val gone = ids.toSet(); list.value = list.value.filterNot { it.id in gone }; gone.forEach { folder(it).deleteRecursively() } }
    /** Everything of one server, once the user signed out of it. */
    fun removeOf(mark: String) = disk.execute { val gone = list.value.filter { it.id.startsWith(mark) }.map { it.id }.toSet(); list.value = list.value.filterNot { it.id in gone }; gone.forEach { folder(it).deleteRecursively() } }
    /** Those Riff was stopped in wait again. */
    fun again(then: () -> Unit = {}) = disk.execute { list.value.filter { it.state == KeepState.Running }.forEach { put(it.copy(state = KeepState.Waiting)) }; then() }

    private fun put(one: Kept) { write(one); show(one) }
    private fun show(one: Kept) { list.value = if (list.value.any { it.id == one.id }) list.value.map { if (it.id == one.id) one else it } else list.value + one }
    private fun write(one: Kept) { val folder = folder(one.id); if (!folder.isDirectory) return
        val words = JSONArray().apply { one.words.forEach { put(JSONObject().put("file", it.file).put("language", it.language).put("name", it.name).put("first", it.first)) } }
        val text = JSONObject().put("id", one.id).put("film", one.film).put("title", one.title).put("by", one.by).put("album", one.album).put("seconds", one.seconds).put("artwork", one.artwork).put("order", one.order).put("state", one.state.name)
            .put("trouble", one.trouble?.name).put("size", one.size).put("at", one.at).put("words", words).put("place", one.placeMs).put("unsent", one.unsent).put("high", one.high).put("source", one.source).toString()
        val part = File(folder, "$ABOUT.part"); try { FileOutputStream(part).use { it.write(text.toByteArray()); it.fd.sync() }; Files.move(part.toPath(), File(folder, ABOUT).toPath(), StandardCopyOption.REPLACE_EXISTING) } catch (_: java.io.IOException) { part.delete() } }
    /** Without its note nobody can name what is in [folder] any more, so it goes. */
    private fun read(folder: File): Kept? = try { val j = JSONObject(File(folder, ABOUT).readText()); fun word(key: String) = j.optString(key).takeUnless { it.isEmpty() || it == "null" }
        val words = j.optJSONArray("words")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { KeptWords(it.getString("file"), it.optString("language").ifEmpty { null }, it.optString("name"), it.optBoolean("first")) } }.orEmpty()
        val media = File(folder, MEDIA); val done = media.isFile && File(folder, DONE).isFile
        val state = if (done) KeepState.Done else KeepState.entries.firstOrNull { it.name == word("state") }?.takeUnless { it == KeepState.Done || it == KeepState.Running } ?: KeepState.Waiting
        Kept(j.getString("id"), j.getBoolean("film"), j.getString("title"), j.optString("by"), j.optString("album"), j.optInt("seconds"), word("artwork"), j.optInt("order"), state, KeepTrouble.entries.firstOrNull { it.name == word("trouble") },
            if (done) weight(folder) else File(folder, "$MEDIA.part").length(), if (done) weight(folder) else j.optLong("size"), j.optLong("at"), words, j.optLong("place"), j.optBoolean("unsent"), j.optInt("high"), word("source"))
    } catch (_: java.io.IOException) { null } catch (_: org.json.JSONException) { folder.deleteRecursively(); null }

    companion object {
        const val MEDIA = "media"; /** The sound, where it came apart from the picture. */ const val SOUND = "sound"; const val PICTURE = "picture"; const val WIDE = "wide"; const val LYRICS = "lyrics.json"; const val DONE = "done"; private const val ABOUT = "about.json"
        @Volatile private var shared: KeepStore? = null
        /** Kept out of backups: it can be fetched again. */
        fun get(context: Context): KeepStore = shared ?: synchronized(this) { shared ?: KeepStore(File(context.applicationContext.noBackupFilesDir, "kept")).also { shared = it } }
        fun weight(folder: File) = File(folder, MEDIA).length() + File(folder, SOUND).length()
        /** Whether [id] is played from the phone. */
        fun here(id: String): Boolean = shared?.media(id) != null
        /** A picture that came with [id], for lists that have no internet; null when it is not kept here. */
        fun picture(id: String, wide: Boolean): String? = shared?.takeIf { it.of(id)?.state == KeepState.Done }?.let { it.beside(id, if (wide) WIDE else PICTURE) ?: it.beside(id, PICTURE) }?.let { android.net.Uri.fromFile(it).toString() }
        private fun prefs(context: Context) = context.getSharedPreferences("kept", Context.MODE_PRIVATE)
        /** Whether films wait for a connection that costs nothing. */
        fun wifiOnly(context: Context) = prefs(context).getBoolean("wifi_only", true)
        fun wifiOnly(context: Context, on: Boolean) = prefs(context).edit().putBoolean("wifi_only", on).apply()
    }
}
