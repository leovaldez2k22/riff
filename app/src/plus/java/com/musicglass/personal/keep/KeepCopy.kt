package com.musicglass.personal.keep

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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * A download as one ordinary file, for other apps and other devices: in Download/Riff, or in a folder the user chose.
 * Picture and sound are put together as they are, nothing is made smaller or worse. The download itself stays as it was.
 */
internal object KeepCopy {
    /** How far the copy of each id is, 0 to 1; below 0 while it waits for another. */
    val going = MutableStateFlow<Map<String, Float>>(emptyMap())
    private const val HALF = "copy-"
    // One at a time: two would only make each other slower.
    private val gate = Mutex()
    private fun prefs(context: Context) = context.getSharedPreferences("kept", Context.MODE_PRIVATE)
    fun folder(context: Context): Uri? = prefs(context).getString("copy_folder", null)?.let(Uri::parse)
    fun folder(context: Context, to: Uri?) = prefs(context).edit().putString("copy_folder", to?.toString()).apply()
    fun folderName(context: Context): String = folder(context)?.let { uri -> uri.lastPathSegment?.substringAfter(':')?.ifBlank { null }?.replace("/", " / ") ?: string(R.string.keep_copy_chosen) } ?: "Download / Riff"

    /** @return false when it is being done already. */
    suspend fun save(context: Context, one: Kept): Result<Boolean> {
        if (one.id in going.value) return Result.success(false)
        going.update { it + (one.id to -1f) }
        return try { gate.withLock { going.update { it + (one.id to 0f) }; withContext(Dispatchers.IO) {
            // One that Riff was closed in left this behind.
            context.cacheDir.listFiles { _, name -> name.startsWith(HALF) }?.forEach { it.delete() }
            write(context.applicationContext, one) { part -> going.update { it + (one.id to part) } } } }; Result.success(true) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) } finally { going.update { it - one.id } }
    }

    private suspend fun write(context: Context, one: Kept, progress: (Float) -> Unit) {
        val store = KeepStore.get(context); val media = store.media(one.id) ?: throw IOException("Not here"); val sound = store.beside(one.id, KeepStore.SOUND)
        val alone = one.film && one.high == 0 && one.source != null || !one.film
        val kind = if (sound != null) "mp4" else if (alone) "m4a" else shape(media)
        val aac = if (alone && m4aNeedsConversion(media) == true) File(context.cacheDir, "$HALF${UUID.randomUUID()}") else null
        try { if (aac != null) convertToAac(media, aac, one.seconds * 1000L) { progress(it * .95f) }
            intoNewFile(context, copyName(one.title), kind) { out -> when {
                aac != null -> pour(aac, out) {}
                sound != null || alone -> join(context, listOfNotNull(media, sound), out, progress)
                else -> pour(media, out, progress) } }
        } finally { aac?.delete() }
    }
    private suspend fun pour(from: File, to: FileOutputStream, progress: (Float) -> Unit) = from.inputStream().use { input -> val buffer = ByteArray(1 shl 20); val all = from.length().coerceAtLeast(1); var got = 0L
        while (true) { currentCoroutineContext().ensureActive(); val n = input.read(buffer); if (n < 0) break; to.write(buffer, 0, n); got += n; progress(got.toFloat() / all) } }

    /** Opens the new file where the user wants it, and takes it away again when [fill] fails. */
    private suspend fun intoNewFile(context: Context, name: String, kind: String, fill: suspend (FileOutputStream) -> Unit) {
        val type = when (kind) { "mp4" -> "video/mp4"; "m4a" -> "audio/mp4"; "mkv" -> "video/x-matroska"; else -> "video/mp2t" }; val resolver = context.contentResolver; val tree = folder(context)
        val target = if (tree != null) DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), type, "$name.$kind")
            else resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.$kind"); put(MediaStore.MediaColumns.MIME_TYPE, type); put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Riff"); put(MediaStore.MediaColumns.IS_PENDING, 1) })
        if (target == null) throw IOException("No file")
        var whole = false
        try { (resolver.openFileDescriptor(target, "rw") ?: throw IOException("No file")).use { fd -> ParcelFileDescriptor.AutoCloseOutputStream(fd).use { fill(it) } }
            if (tree == null) resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null); whole = true
        } finally { if (!whole) try { if (tree != null) DocumentsContract.deleteDocument(resolver, target) else resolver.delete(target, null, null) } catch (_: Exception) { /* It says that it failed either way. */ } }
    }
}

/** What a file is, by how it begins; servers do not always say. */
internal fun shape(file: File): String { val head = ByteArray(12); file.inputStream().use { it.read(head) }
    return when { head[4] == 'f'.code.toByte() && head[5] == 't'.code.toByte() && head[6] == 'y'.code.toByte() && head[7] == 'p'.code.toByte() -> "mp4"; head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() -> "mkv"; else -> "ts" } }
/** A file name any system takes. */
internal fun copyName(title: String) = title.map { if (it < ' ' || it in "/\\:*?\"<>|") ' ' else it }.joinToString("").replace(Regex("\\s+"), " ").trim(' ', '.').take(100).trim().ifEmpty { "Riff" }

/** Puts the first track of each of [from] into one MP4, in the order in which they are played. */
@OptIn(UnstableApi::class)
internal suspend fun join(context: Context, from: List<File>, out: FileOutputStream, progress: (Float) -> Unit) {
    val readers = from.map { file -> MediaExtractorCompat(context).also { it.setDataSource(file.absolutePath) } }
    val muxer = Mp4Muxer.Builder(out).build(); var closed = false
    try {
        val buffer = ByteBuffer.allocateDirect(SAMPLE_MOST); var length = 0L
        val tracks = readers.map { reader -> val index = (0 until reader.trackCount).firstOrNull { reader.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME).orEmpty().let { mime -> MimeTypes.isVideo(mime) || MimeTypes.isAudio(mime) } } ?: throw IOException("No track")
            val described = reader.getTrackFormat(index); reader.selectTrack(index); if (described.containsKey(android.media.MediaFormat.KEY_DURATION)) length = maxOf(length, described.getLong(android.media.MediaFormat.KEY_DURATION))
            var format = MediaFormatUtil.createFormatFromMediaFormat(described)
            // YouTube's VP9 does not say in its header how it was made; the first picture does.
            if (format.sampleMimeType == MimeTypes.VIDEO_VP9 && format.initializationData.isEmpty()) { buffer.clear(); val size = reader.readSampleData(buffer, 0); val head = ByteArray(minOf(size, 8).coerceAtLeast(0)); buffer.position(0); buffer.get(head); format = format.buildUpon().setInitializationData(listOf(vp9About(head, format))).build() }
            muxer.addTrack(format) }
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
