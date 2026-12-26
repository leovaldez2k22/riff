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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal enum class KeepState { Waiting, Running, Done, Failed, Paused }
/** [Live]: a stream that has no end yet. [File]: the phone did not take the finished file. */
internal enum class KeepTrouble { Space, Refused, Server, Live, File, Over }
/** Subtitles that came apart from the film; [file] is in the same folder. */
internal data class KeptWords(val file: String, val language: String?, val name: String, val first: Boolean)
/**
 * A song, a film or an episode kept on the phone. [by] is the artist or the series, [album] an album or which episode it is.
 * [placeMs] is where a film was left, and [unsent] that its server does not know yet.
 */
internal data class Kept(val id: String, val film: Boolean, val title: String, val by: String = "", val album: String = "", val seconds: Int = 0, val artwork: String? = null, val order: Int = 0, val state: KeepState = KeepState.Waiting,
    val trouble: KeepTrouble? = null, val got: Long = 0, val size: Long = 0, val at: Long = 0, val words: List<KeptWords> = emptyList(), val placeMs: Long = 0, val unsent: Boolean = false,
    /** For a video of YouTube's: how many lines tall it may be, 0 for its sound alone; and its channel. */
    val high: Int = 0, val source: String? = null,
    /** Where the file is that stands outside Riff ([phone]); until it is whole, the half of it. [saving]: how much of it is written, 0 to 100. */
    val out: String? = null, val saving: Int? = null,
    /** Only this part of it, as a file of its own. */
    val cut: KeptCut? = null,
    /** Its files lie on the SD card. */
    val card: Boolean = false,
    /** A live stream that is written down as it comes. */
    val tape: Boolean = false) {
    /** An ordinary file on the phone, for every app, instead of one that only Riff has. */
    val phone: Boolean get() = id.startsWith(PHONE)
    /** The video or song itself, whichever of the two this is. */
    val media: String get() = if (phone) id.removePrefix(PHONE).substringAfter(':') else id
    /** YouTube's videos can be kept without their picture; a film of a server says nothing of its height. */
    val soundOnly: Boolean get() = !film || high == 0 && media.startsWith("yt:")
    val moving: Boolean get() = state == KeepState.Waiting || state == KeepState.Running
    /** The same video as a file of its own on the phone, at most [high] lines tall. Each height is another file. */
    fun outside(high: Int = this.high, cut: KeptCut? = null) = copy(id = "$PHONE$high${cut?.mark.orEmpty()}:$media", cut = cut, high = high, state = KeepState.Waiting, trouble = null, got = 0, size = 0, at = 0, words = emptyList(), placeMs = 0, unsent = false, out = null, saving = null)
    /** How much of it is here, 0 to 100, or null while its length is not known. */
    val part: Int? get() = if (state == KeepState.Done) 100 else if (size > 0) (got * 100 / size).toInt().coerceIn(0, 99) else null
}

private const val PHONE = "phone:"

/**
 * What the user keeps on the phone besides YouTube Music's songs: a folder for each, holding the file and what is known
 * of it. The list is read once and every change goes through one thread, so the folders and the list agree.
 */
internal class KeepStore(private val root: File, private val disk: Executor = Executors.newSingleThreadExecutor { Thread(it, "keep").apply { isDaemon = true } },
    /** Where downloads lie on an SD card; null without one. */
    private val card: () -> File? = { null }) {
    private val list = MutableStateFlow<List<Kept>>(emptyList())
    val all: StateFlow<List<Kept>> = list.asStateFlow()
    init { disk.execute { root.mkdirs(); list.value = root.listFiles().orEmpty().mapNotNull { folder -> read(folder) }.sortedBy { it.at } } }

    fun folder(id: String) = File(root, sha256Hex(id))
    private fun onCard(id: String) = card()?.let { File(it, sha256Hex(id)) }
    /** The finished file of [id], or null. Asks the disk only, so it can be trusted before the list is read. */
    fun media(id: String): File? = File(folder(id), MEDIA).takeIf { it.isFile && File(folder(id), DONE).isFile } ?: if (File(folder(id), CARD).isFile) onCard(id)?.let { File(it, MEDIA) }?.takeIf { it.isFile } else null
    fun beside(id: String, name: String): File? = File(folder(id), name).takeIf { it.isFile } ?: if (name == SOUND && File(folder(id), CARD).isFile) onCard(id)?.let { File(it, name) }?.takeIf { it.isFile } else null
    fun of(id: String): Kept? = list.value.firstOrNull { it.id == id }
    /** The files Riff has already that [one] can be made of, so that nothing is loaded twice; null when there are none. */
    fun ready(one: Kept): List<File>? { if (!one.phone) return null
        if (File(folder(one.id), DONE).isFile) return listOf(MEDIA, SOUND).mapNotNull { beside(one.id, it) }.ifEmpty { null }
        val from = of(one.media)?.takeIf { it.state == KeepState.Done } ?: return null; val media = media(from.id) ?: return null; val sound = beside(from.id, SOUND)
        return when { from.soundOnly == one.soundOnly && (one.soundOnly || from.high == one.high) -> listOfNotNull(media, sound); one.soundOnly && sound != null -> listOf(sound); else -> null } }
    fun next(allowed: (Kept) -> Boolean = { true }): Kept? = list.value.firstOrNull { it.state == KeepState.Waiting && allowed(it) }

    /** Returns once everything asked for before is done, the first reading of the list included. */
    suspend fun settled() = suspendCancellableCoroutine { go -> disk.execute { go.resume(Unit) } }

    /** Adds what is not here yet, and lets what failed try again. [then] runs when they stand in the list. */
    fun add(what: List<Kept>, then: () -> Unit = {}) = disk.execute {
        val now = System.currentTimeMillis()
        what.forEachIndexed { at, one -> val old = of(one.id)
            if (old == null || old.state == KeepState.Failed || old.state == KeepState.Paused) { folder(one.id).mkdirs(); put(one.copy(state = KeepState.Waiting, trouble = null, out = old?.out, saving = null, at = old?.at ?: (now + at))) } }
        then()
    }
    /** Changes [id] unless it was removed; [keep] writes it down, which a mere count of bytes does not need. */
    fun change(id: String, keep: Boolean = true, how: (Kept) -> Kept) = disk.execute { of(id)?.let { val next = how(it); if (next == it) return@execute; if (keep) put(next) else show(next) } }
    fun remove(ids: Collection<String>) = disk.execute { val gone = ids.toSet(); list.value = list.value.filterNot { it.id in gone }; gone.forEach(::clear) }
    private fun clear(id: String) { folder(id).deleteRecursively(); onCard(id)?.deleteRecursively() }
    /** Whether there is a card that downloads can go to. */
    val hasCard: Boolean get() = card() != null
    /**
     * Takes the video and its sound to the SD card, or back. The old files go only once the new ones are whole, and what is
     * known of it stays on the phone. False when it did not work; then everything is as it was.
     */
    suspend fun toCardOrBack(id: String, card: Boolean): Boolean = withContext(Dispatchers.IO) { val one = of(id)?.takeIf { it.state == KeepState.Done && !it.phone && it.card != card } ?: return@withContext false; val far = onCard(id) ?: return@withContext false; val near = folder(id); val (from, to) = if (card) near to far else far to near
        val files = listOf(MEDIA, SOUND).map { File(from, it) }.filter { it.isFile }; if (files.isEmpty() || !to.isDirectory && !to.mkdirs() || to.usableSpace < files.sumOf { it.length() } + SPARE) return@withContext false
        val parts = files.map { File(to, "${it.name}.part") }
        try { files.zip(parts).forEach { (a, b) -> a.inputStream().use { input -> FileOutputStream(b).use { out -> val buffer = ByteArray(1 shl 20); while (true) { ensureActive(); val n = input.read(buffer); if (n < 0) break; out.write(buffer, 0, n) }; out.fd.sync() } }; if (b.length() != a.length()) throw java.io.IOException("Cut short") }
            parts.zip(files).forEach { (part, was) -> if (!part.renameTo(File(to, was.name))) throw java.io.IOException("Not renamed") }
        } catch (_: java.io.IOException) { parts.forEach { it.delete() }; files.forEach { File(to, it.name).delete() }; return@withContext false }
        // It may have been removed meanwhile; then nothing of it stays.
        suspendCancellableCoroutine { go -> disk.execute { val now = of(id); if (now == null) clear(id) else { if (card) File(near, CARD).writeText("1") else File(near, CARD).delete(); put(now.copy(card = card)); files.forEach { it.delete() } }; go.resume(now != null) } } }
    /** The file of [id] stands outside Riff now, at [out]: what it was made of is not needed any more. */
    fun placed(id: String, out: String, size: Long) = disk.execute { of(id)?.let { put(it.copy(state = KeepState.Done, trouble = null, out = out, saving = null, got = size, size = size)); folder(id).listFiles { file -> file.name !in setOf(ABOUT, PICTURE, WIDE) }?.forEach { file -> file.delete() } } }
    /** Those of [ids] that wait or run stand still until they are asked for again. */
    fun pause(ids: Collection<String>) = disk.execute { list.value.filter { it.id in ids && it.moving }.forEach { put(it.copy(state = KeepState.Paused, saving = null)) } }
    /** Those that stood still, or failed, are fetched again. */
    fun goOn(which: (Kept) -> Boolean) = disk.execute { list.value.filter { (it.state == KeepState.Paused || it.state == KeepState.Failed) && which(it) }.forEach { put(it.copy(state = KeepState.Waiting, trouble = null, saving = null)) } }
    /** Everything of one server, once the user signed out of it. */
    fun removeOf(mark: String) = disk.execute { val gone = list.value.filter { it.id.startsWith(mark) }.map { it.id }.toSet(); list.value = list.value.filterNot { it.id in gone }; gone.forEach(::clear) }
    /** Those Riff was stopped in wait again. */
    fun again(then: () -> Unit = {}) = disk.execute { list.value.filter { it.state == KeepState.Running }.forEach { put(it.copy(state = KeepState.Waiting)) }; then() }

    private fun put(one: Kept) { write(one); show(one) }
    private fun show(one: Kept) { list.value = if (list.value.any { it.id == one.id }) list.value.map { if (it.id == one.id) one else it } else list.value + one }
    private fun write(one: Kept) { val folder = folder(one.id); if (!folder.isDirectory) return
        val words = JSONArray().apply { one.words.forEach { put(JSONObject().put("file", it.file).put("language", it.language).put("name", it.name).put("first", it.first)) } }
        val text = JSONObject().put("id", one.id).put("film", one.film).put("title", one.title).put("by", one.by).put("album", one.album).put("seconds", one.seconds).put("artwork", one.artwork).put("order", one.order).put("state", one.state.name)
            .put("trouble", one.trouble?.name).put("size", one.size).put("at", one.at).put("words", words).put("place", one.placeMs).put("unsent", one.unsent).put("high", one.high).put("source", one.source).put("out", one.out).put("card", one.card).put("tape", one.tape)
            .apply { one.cut?.let { put("cut_from", it.fromMs).put("cut_to", it.toMs).put("cut_moving", it.moving) } }.toString()
        val part = File(folder, "$ABOUT.part"); try { FileOutputStream(part).use { it.write(text.toByteArray()); it.fd.sync() }; Files.move(part.toPath(), File(folder, ABOUT).toPath(), StandardCopyOption.REPLACE_EXISTING) } catch (_: java.io.IOException) { part.delete() } }
    /** Without its note nobody can name what is in [folder] any more, so it goes. */
    private fun read(folder: File): Kept? = try { val j = JSONObject(File(folder, ABOUT).readText()); fun word(key: String) = j.optString(key).takeUnless { it.isEmpty() || it == "null" }
        val words = j.optJSONArray("words")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { KeptWords(it.getString("file"), it.optString("language").ifEmpty { null }, it.optString("name"), it.optBoolean("first")) } }.orEmpty()
        val out = word("out"); val phone = j.getString("id").startsWith(PHONE); val media = File(folder, MEDIA); val done = if (phone) out != null && word("state") == KeepState.Done.name else (media.isFile || File(folder, CARD).isFile) && File(folder, DONE).isFile; val far = File(folder, CARD).isFile
        val state = if (done) KeepState.Done else KeepState.entries.firstOrNull { it.name == word("state") }?.takeUnless { it == KeepState.Done || it == KeepState.Running } ?: KeepState.Waiting
        Kept(j.getString("id"), j.getBoolean("film"), j.getString("title"), j.optString("by"), j.optString("album"), j.optInt("seconds"), word("artwork"), j.optInt("order"), state, KeepTrouble.entries.firstOrNull { it.name == word("trouble") },
            if (done) { if (phone || far) j.optLong("size") else weight(folder) } else File(folder, "$MEDIA.part").length(), if (done && !phone && !far) weight(folder) else j.optLong("size"), j.optLong("at"), words, j.optLong("place"), j.optBoolean("unsent"), j.optInt("high"), word("source"), out, cut = if (j.has("cut_to")) KeptCut(j.optLong("cut_from"), j.optLong("cut_to"), j.optBoolean("cut_moving")) else null, card = far, tape = j.optBoolean("tape"))
    } catch (_: java.io.IOException) { null } catch (_: org.json.JSONException) { folder.deleteRecursively(); null }

    companion object {
        const val MEDIA = "media"; /** The sound, where it came apart from the picture. */ const val SOUND = "sound"; const val PICTURE = "picture"; const val WIDE = "wide"; const val LYRICS = "lyrics.json"; const val DONE = "done"; /** The files themselves are on the card. */ private const val CARD = "card"; private const val SPARE = 64L * 1024 * 1024; private const val ABOUT = "about.json"
        @Volatile private var shared: KeepStore? = null
        /** Kept out of backups: it can be fetched again. */
        fun get(context: Context): KeepStore = shared ?: synchronized(this) { shared ?: KeepStore(File(context.applicationContext.noBackupFilesDir, "kept"), card = { cardOf(context.applicationContext) }).also { shared = it } }
        fun weight(folder: File) = File(folder, MEDIA).length() + File(folder, SOUND).length()
        /** Whether [id] is played from the phone. */
        fun here(id: String): Boolean = shared?.media(id) != null
        /** A picture that came with [id], for lists that have no internet; null when it is not kept here. */
        fun picture(id: String, wide: Boolean): String? = shared?.takeIf { it.of(id)?.state == KeepState.Done }?.let { it.beside(id, if (wide) WIDE else PICTURE) ?: it.beside(id, PICTURE) }?.let { android.net.Uri.fromFile(it).toString() }
        /** Riff's own place on an SD card that is in the phone. */
        private fun cardOf(app: Context): File? = app.getExternalFilesDirs(null).drop(1).firstOrNull { it != null && android.os.Environment.getExternalStorageState(it) == android.os.Environment.MEDIA_MOUNTED }?.let { File(it, "kept") }
        /** Whether new downloads go on to the card. */
        fun toCard(context: Context) = prefs(context).getBoolean("to_card", false)
        fun toCard(context: Context, on: Boolean) = prefs(context).edit().putBoolean("to_card", on).apply()
        private fun prefs(context: Context) = context.getSharedPreferences("kept", Context.MODE_PRIVATE)
        /** Whether films wait for a connection that costs nothing. */
        fun wifiOnly(context: Context) = prefs(context).getBoolean("wifi_only", true)
        fun wifiOnly(context: Context, on: Boolean) = prefs(context).edit().putBoolean("wifi_only", on).apply()
    }
}
