package com.musicglass.personal.keep

import java.text.BreakIterator
import com.musicglass.personal.m4aCover
import com.musicglass.personal.Mp4Tags
import com.musicglass.personal.Mp4Tag
import androidx.media3.container.Mp4TimestampData
import android.content.Intent
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.MediaExtractorCompat
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.Mp4Muxer
import com.musicglass.personal.R
import com.musicglass.personal.convertToAac
import com.musicglass.personal.m4aNeedsConversion
import com.musicglass.personal.string
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * A download as one ordinary file, for other apps and other devices: a video in Movies/Riff, a sound in Music/Riff, or both in
 * a folder the user chose. Picture and sound are put together as they are, nothing is made smaller or worse. No permission is
 * asked for: Android lets an app add files of its own there.
 */
internal object KeepCopy {
    const val USUAL = "Movies / Riff"; const val USUAL_SOUND = "Music / Riff"
    private const val HALF = "copy-"
    private fun prefs(context: Context) = context.getSharedPreferences("kept", Context.MODE_PRIVATE)
    fun folder(context: Context): Uri? = prefs(context).getString("copy_folder", null)?.let(Uri::parse)
    fun folder(context: Context, to: Uri?) = prefs(context).edit().putString("copy_folder", to?.toString()).apply()
    fun folderName(context: Context, sound: Boolean = false): String = folder(context)?.let { uri -> uri.lastPathSegment?.substringAfter(':')?.ifBlank { null }?.replace("/", " / ") ?: string(R.string.keep_copy_chosen) } ?: if (sound) USUAL_SOUND else USUAL
    /** Whether the last download was to stand outside Riff. */
    fun outside(context: Context) = prefs(context).getBoolean("outside", false)
    fun outside(context: Context, on: Boolean) = prefs(context).edit().putBoolean("outside", on).apply()
    /** What was downloaded last, so that it stands first the next time: the sound alone or not, and how many lines tall. Null before the first one. */
    fun sound(context: Context): Boolean? = prefs(context).let { if (it.contains("sound")) it.getBoolean("sound", false) else null }
    fun sound(context: Context, on: Boolean) = prefs(context).edit().putBoolean("sound", on).apply()
    fun high(context: Context): Int? = prefs(context).getInt("high", 0).takeIf { it > 0 }
    fun high(context: Context, lines: Int) = prefs(context).edit().putInt("high", lines).apply()

    /**
     * Makes the one file for [one] out of [from]. [begun] is told where it is before the first byte is written, so that a half
     * one can be found again. @return where it is, and how large.
     */
    suspend fun make(context: Context, one: Kept, from: List<File>, begun: (String) -> Unit, progress: (Float) -> Unit): Pair<String, Long> = withContext(Dispatchers.IO) {
        if (one.cut != null) return@withContext cut(context, one, from.map { CutSource(Uri.fromFile(it), null) }, begun, progress)
        // One that Riff was closed in left this behind.
        context.cacheDir.listFiles { _, name -> name.startsWith(HALF) }?.forEach { it.delete() }
        val parts = ArrayList<File>(); fun part() = File(context.cacheDir, "$HALF${UUID.randomUUID()}").also(parts::add)
        try { if (one.soundOnly) { val only = from.last(); val plain = part(); val tagged = part()
                if (m4aNeedsConversion(only) == true) convertToAac(only, plain, one.seconds * 1000L) { progress(it * .9f) } else FileOutputStream(plain).use { join(context, listOf(only), it) { part -> progress(part * .7f) } }
                // Music apps name a song by what is written in it. Without that it is still the song.
                val cover = KeepStore.get(context).let { it.beside(one.id, KeepStore.PICTURE) ?: it.beside(one.media, KeepStore.PICTURE) }
                val whole = try { Mp4Tags.write(plain, tagged, Mp4Tag(one.title, one.by, cover = m4aCover(cover))); tagged } catch (_: IOException) { plain }
                intoNewFile(context, one, "m4a", begun) { out -> pour(whole, out) { progress(.9f + it * .1f) } } }
            else if (from.size > 1) intoNewFile(context, one, "mp4", begun) { out -> join(context, from, out, progress) }
            else intoNewFile(context, one, shape(from.single()), begun) { out -> pour(from.single(), out, progress) }
        } finally { parts.forEach { it.delete() } }
    }
    /** Only a part of [one], out of [from]: a video, its sound alone, or a picture that moves. */
    suspend fun cut(context: Context, one: Kept, from: List<CutSource>, begun: (String) -> Unit, progress: (Float) -> Unit): Pair<String, Long> = withContext(Dispatchers.IO) { val part = requireNotNull(one.cut)
        if (!part.moving && !one.soundOnly) return@withContext intoNewFile(context, one, "mp4", begun) { out -> cutInto(context, from, part, out, picture = true, sound = true, leads = false, progress) }
        val half = File(context.cacheDir, "$HALF${UUID.randomUUID()}"); val plain = File(context.cacheDir, "$HALF${UUID.randomUUID()}")
        try { val lead = FileOutputStream(half).use { cutInto(context, from, part, it, picture = part.moving, sound = !part.moving, leads = part.moving) { far -> progress(far * .5f) } }
            if (part.moving) intoNewFile(context, one, "gif", begun) { out -> java.io.BufferedOutputStream(out).let { gifOf(half, lead, part.lengthMs, it) { far -> progress(.5f + far * .5f) } } }
            else { val whole = if (m4aNeedsConversion(half) == true) { convertToAac(half, plain, part.lengthMs) { progress(.5f + it * .4f) }; plain } else half; intoNewFile(context, one, "m4a", begun) { out -> pour(whole, out) { progress(.9f + it * .1f) } } }
        } finally { half.delete(); plain.delete() } }
    /** A picture named [name] among the phone's others, written by [fill]. */
    suspend fun picture(context: Context, name: String, fill: (FileOutputStream) -> Unit) { intoNewFile(context, Kept("picture", film = true, name), "png", {}) { fill(it) } }

    private suspend fun pour(from: File, to: FileOutputStream, progress: (Float) -> Unit) = from.inputStream().use { input -> val buffer = ByteArray(1 shl 20); val all = from.length().coerceAtLeast(1); var got = 0L
        while (true) { currentCoroutineContext().ensureActive(); val n = input.read(buffer); if (n < 0) break; to.write(buffer, 0, n); got += n; progress(got.toFloat() / all) } }

    /** Opens the new file where the user wants it, and takes it away again when [fill] fails. Until it is whole no other app sees it. */
    private suspend fun intoNewFile(context: Context, one: Kept, kind: String, begun: (String) -> Unit, fill: suspend (FileOutputStream) -> Unit): Pair<String, Long> {
        val type = when (kind) { "mp4" -> "video/mp4"; "m4a" -> "audio/mp4"; "mkv" -> "video/x-matroska"; "gif" -> "image/gif"; "png" -> "image/png"; else -> "video/mp2t" }; val resolver = context.contentResolver; val tree = folder(context); val name = copyName(one.title, one.by)
        val target = if (tree != null) DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), type, "$name.$kind")
            else { val sound = kind == "m4a"; val still = kind == "gif" || kind == "png"; val shelf = if (still) MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) else if (sound) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val path = (if (still) Environment.DIRECTORY_PICTURES else if (sound) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES) + "/Riff/"
                val taken = resolver.query(shelf, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), "${MediaStore.MediaColumns.RELATIVE_PATH}=?", arrayOf(path), null)?.use { c -> buildSet { while (c.moveToNext()) c.getString(0)?.let { add(it.lowercase()) } } }.orEmpty()
                resolver.insert(shelf, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, freeName(name, kind, taken)); put(MediaStore.MediaColumns.MIME_TYPE, type); put(MediaStore.MediaColumns.RELATIVE_PATH, path); put(MediaStore.MediaColumns.IS_PENDING, 1)
                    if (!sound) put(MediaStore.MediaColumns.DATE_TAKEN, System.currentTimeMillis()) }) }
        if (target == null) throw IOException("No file")
        var whole = false
        try { begun(target.toString()); (resolver.openFileDescriptor(target, "rw") ?: throw IOException("No file")).use { fd -> ParcelFileDescriptor.AutoCloseOutputStream(fd).use { fill(it) } }
            if (tree == null) resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            val size = resolver.openFileDescriptor(target, "r")?.use { it.statSize } ?: 0L; if (size <= 0) throw IOException("Empty"); whole = true; return target.toString() to size
        } finally { if (!whole) delete(context, target.toString()) }
    }

    /** Takes the file at [at] away; false when Android did not let Riff. */
    fun delete(context: Context, at: String): Boolean { val uri = Uri.parse(at)
        return try { if (uri.authority == MediaStore.AUTHORITY) context.contentResolver.delete(uri, null, null) > 0 else DocumentsContract.deleteDocument(context.contentResolver, uri) } catch (_: IOException) { false } catch (_: SecurityException) { false } catch (_: IllegalArgumentException) { false } catch (_: UnsupportedOperationException) { false } }
    /** Whether the file at [at] is there. While the card or the folder it is in cannot be reached nobody can say, and it counts as there. */
    fun stands(context: Context, at: String): Boolean { val uri = Uri.parse(at)
        fun seen(what: Uri): Boolean? = try { context.contentResolver.query(what, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { it.moveToFirst() } } catch (_: SecurityException) { false } catch (_: IllegalArgumentException) { null }
        if (uri.authority == MediaStore.AUTHORITY) return seen(uri) != false || Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED
        return seen(uri) == true || try { seen(DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))) != true } catch (_: IllegalArgumentException) { true } }

    /** Shows the file at [at] in whatever app plays it, or with [share] hands it on. */
    fun intent(context: Context, at: String, share: Boolean = false): Intent { val uri = Uri.parse(at); val type = context.contentResolver.getType(uri) ?: "video/*"
        val what = if (share) Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri) else Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
        what.clipData = ClipData.newRawUri(null, uri); what.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return (if (share) Intent.createChooser(what, null) else what).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
}

/** What a file is, by how it begins; servers do not always say. */
internal fun shape(file: File): String { val head = ByteArray(12); file.inputStream().use { it.read(head) }
    return when { head[4] == 'f'.code.toByte() && head[5] == 't'.code.toByte() && head[6] == 'y'.code.toByte() && head[7] == 'p'.code.toByte() -> "mp4"; head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() -> "mkv"; else -> "ts" } }
/** A file name any system takes: the title, and behind it whose it is. File systems count bytes, and some letters have four. */
internal fun copyName(title: String, by: String = ""): String { val name = fitting(title, 100, 150).ifEmpty { "Riff" }; val whose = fitting(by, 40, 60); return if (whose.isEmpty() || name.contains(whose, ignoreCase = true)) name else "$name - $whose" }
private fun fitting(words: String, letters: Int, bytes: Int): String { val plain = words.map { if (it < ' ' || it in "/\\:*?\"<>|") ' ' else it }.joinToString("").replace(Regex("\\s+"), " ").trim(' ', '.')
    if (plain.length <= letters && plain.toByteArray().size <= bytes) return plain
    // Cut between two letters, never through one that is made of several signs.
    val at = BreakIterator.getCharacterInstance().apply { setText(plain) }; var end = 0; var next = at.next(); while (next != BreakIterator.DONE && next <= letters && plain.substring(0, next).toByteArray().size <= bytes) { end = next; next = at.next() }
    return plain.substring(0, end).trim(' ', '.') }
/** [name] with its [kind], numbered when that is [taken] (in small letters) already. */
internal fun freeName(name: String, kind: String, taken: Set<String>): String = generateSequence(1) { it + 1 }.map { if (it == 1) "$name.$kind" else "$name ($it).$kind" }.first { it.lowercase() !in taken }

/** Puts the first track of each of [from] into one MP4, in the order in which they are played. */
@OptIn(UnstableApi::class)
internal suspend fun join(context: Context, from: List<File>, out: FileOutputStream, progress: (Float) -> Unit) {
    val readers = from.map { file -> MediaExtractorCompat(context).also { it.setDataSource(file.absolutePath) } }
    // Its list of contents goes to the end: kept at the start it is written anew for every second of video, more than half of the work.
    val muxer = Mp4Muxer.Builder(out).setAttemptStreamableOutputEnabled(false).build(); var closed = false; val now = Mp4TimestampData.unixTimeToMp4TimeSeconds(System.currentTimeMillis())
    try {
        val buffer = ByteBuffer.allocateDirect(SAMPLE_MOST); var length = 0L
        val tracks = readers.map { reader -> val index = (0 until reader.trackCount).firstOrNull { reader.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME).orEmpty().let { mime -> MimeTypes.isVideo(mime) || MimeTypes.isAudio(mime) } } ?: throw IOException("No track")
            val described = reader.getTrackFormat(index); reader.selectTrack(index); if (described.containsKey(android.media.MediaFormat.KEY_DURATION)) length = maxOf(length, described.getLong(android.media.MediaFormat.KEY_DURATION))
            var format = MediaFormatUtil.createFormatFromMediaFormat(described)
            // YouTube's VP9 does not say in its header how it was made; the first picture does.
            if (format.sampleMimeType == MimeTypes.VIDEO_VP9 && format.initializationData.isEmpty()) { buffer.clear(); val size = reader.readSampleData(buffer, 0); val head = ByteArray(minOf(size, 8).coerceAtLeast(0)); buffer.position(0); buffer.get(head); format = format.buildUpon().setInitializationData(listOf(vp9About(head, format))).build() }
            muxer.addTrack(format) }
        // Galleries sort by this.
        muxer.addMetadataEntry(Mp4TimestampData(now, now))
        while (true) {
            currentCoroutineContext().ensureActive()
            val at = readers.indices.filter { readers[it].sampleTime >= 0 }.minByOrNull { readers[it].sampleTime } ?: break; val reader = readers[at]
            buffer.clear(); val size = reader.readSampleData(buffer, 0); if (size < 0) break; val time = reader.sampleTime
            buffer.position(0).limit(size); muxer.writeSampleData(tracks[at], buffer, BufferInfo(time, size, if (reader.sampleFlags and android.media.MediaExtractor.SAMPLE_FLAG_SYNC != 0) C.BUFFER_FLAG_KEY_FRAME else 0))
            if (length > 0) progress((time.toFloat() / length).coerceIn(0f, 1f)); reader.advance()
        }
        closed = true; muxer.close()
    } finally { readers.forEach { it.release() }; if (!closed) try { muxer.close() } catch (_: Exception) { /* The file is thrown away. */ } }
}
/** The largest a single picture may be; 4K key frames stay well under it. */
private const val SAMPLE_MOST = 8 * 1024 * 1024

/** Profile, level, depth and colour of a VP9 video from its first frame, written as WebM's CodecPrivate. */
@OptIn(UnstableApi::class)
internal fun vp9About(frame: ByteArray, format: Format): ByteArray {
    if (frame.isEmpty() || frame[0].toInt() and 0xC0 != 0x80) throw IOException("Not VP9")
    val first = frame[0].toInt(); val profile = (first shr 5 and 1) or (first shr 4 and 1 shl 1); val depth = if (profile < 2) 8 else if (frame.size > 4 && frame[4].toInt() and 0x80 != 0) 12 else 10
    val size = format.width.toLong() * format.height; val rate = size * (if (format.frameRate > 0) format.frameRate.toDouble() else 30.0)
    val level = VP9_LEVELS.firstOrNull { size <= it.second && rate <= it.third }?.first ?: 62
    return byteArrayOf(1, 1, profile.toByte(), 2, 1, level.toByte(), 3, 1, depth.toByte(), 4, 1, 1)
}
/** Level, largest picture, most points in a second. */
private val VP9_LEVELS = listOf(Triple(10, 36_864L, 829_440.0), Triple(11, 73_728L, 2_764_800.0), Triple(20, 122_880L, 4_608_000.0), Triple(21, 245_760L, 9_216_000.0), Triple(30, 552_960L, 20_736_000.0), Triple(31, 983_040L, 36_864_000.0),
    Triple(40, 2_228_224L, 83_558_400.0), Triple(41, 2_228_224L, 160_432_128.0), Triple(50, 8_912_896L, 311_951_360.0), Triple(51, 8_912_896L, 588_251_136.0), Triple(52, 8_912_896L, 1_176_502_272.0), Triple(60, 35_651_584L, 1_176_502_272.0), Triple(61, 35_651_584L, 2_353_004_544.0))
