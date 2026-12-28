package com.musicglass.personal.keep

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.inspector.MediaExtractorCompat
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.Mp4Muxer
import com.musicglass.personal.ChunkedStreamDataSource
import com.musicglass.personal.MediaHttpTransport
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient

/** Only from [fromMs] to [toMs] of a video; [moving] makes a picture that moves (GIF) of it. */
internal data class KeptCut(val fromMs: Long, val toMs: Long, val moving: Boolean = false) {
    val lengthMs: Long get() = toMs - fromMs
    val mark: String get() = "@$fromMs-$toMs" + if (moving) "g" else ""
}
/** Longer than this a moving picture is larger than the video it is of. */
internal const val GIF_MOST_MS = 15_000L
private const val GIF_WIDE = 480; private const val GIF_EVERY_MS = 100L

/** A file on the phone, or at an address that is read only where it is needed. */
internal class CutSource(val uri: Uri, val via: DataSource.Factory?)
@OptIn(UnstableApi::class)
internal fun cutSources(context: Context, http: OkHttpClient, plan: KeepPlan): List<CutSource>? { val files = plan.files.filter { it.name == KeepStore.MEDIA || it.name == KeepStore.SOUND }
    if (files.isEmpty() || files.any { it.pour != null || it.url.isEmpty() }) return null
    return files.map { file -> CutSource(Uri.parse(file.url), DataSource.Factory { val plain = MediaHttpTransport.createDataSource(context, http, file.headers ?: plan.headers); if (file.length > 0) ChunkedStreamDataSource(plain, file.length) else plain }) } }

/**
 * Writes what lies between the ends of [cut] into one MP4, as it is. A video can only begin at a whole picture, so the pictures from the
 * last of those on come along, before the file's beginning: whoever plays it starts at just the moment that was asked for.
 * @return how many microseconds of picture lie before that beginning.
 */
@OptIn(UnstableApi::class)
internal suspend fun cutInto(context: Context, from: List<CutSource>, cut: KeptCut, out: FileOutputStream, picture: Boolean, sound: Boolean, leads: Boolean, progress: (Float) -> Unit): Long {
    val first = cut.fromMs * 1000; val last = cut.toMs * 1000; var lead = 0L
    val readers = from.map { one -> if (one.via == null) MediaExtractorCompat(context).also { it.setDataSource(requireNotNull(one.uri.path)) } else MediaExtractorCompat(DefaultExtractorsFactory(), one.via).also { it.setDataSource(one.uri, 0) } }
    val muxer = Mp4Muxer.Builder(out).setAttemptStreamableOutputEnabled(false).build(); var closed = false
    try {
        val buffer = ByteBuffer.allocateDirect(CUT_SAMPLE)
        class Track(val reader: MediaExtractorCompat, val id: Int, val pictures: Boolean)
        val tracks = ArrayList<Track>()
        readers.forEach { reader ->
            // A file that holds both is read once for each.
            val wanted = (0 until reader.trackCount).filter { val mime = reader.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty(); picture && MimeTypes.isVideo(mime) || sound && MimeTypes.isAudio(mime) }.distinctBy { MimeTypes.isVideo(reader.getTrackFormat(it).getString(MediaFormat.KEY_MIME)) }
            wanted.forEach { index -> val pictures = MimeTypes.isVideo(reader.getTrackFormat(index).getString(MediaFormat.KEY_MIME)); reader.selectTrack(index); tracks += Track(reader, index, pictures) } }
        if (tracks.isEmpty()) throw IOException("Nothing to cut")
        readers.forEach { reader -> if (tracks.any { it.reader === reader }) reader.seekTo(first, MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC) }
        if (leads) tracks.firstOrNull { it.pictures }?.reader?.sampleTime?.let { if (it in 0 until first) lead = first - it }
        val base = if (leads) first - lead else first
        val ids = tracks.map { track -> var format = MediaFormatUtil.createFormatFromMediaFormat(track.reader.getTrackFormat(track.id))
            if (format.sampleMimeType == MimeTypes.VIDEO_VP9 && format.initializationData.isEmpty()) { buffer.clear(); val size = track.reader.readSampleData(buffer, 0); val head = ByteArray(minOf(size, 8).coerceAtLeast(0)); buffer.position(0); buffer.get(head); format = format.buildUpon().setInitializationData(listOf(vp9About(head, format))).build() }
            muxer.addTrack(format) }
        var written = 0
        while (true) { currentCoroutineContext().ensureActive()
            val reader = readers.filter { it.sampleTime in 0 until last }.minByOrNull { it.sampleTime } ?: break; val time = reader.sampleTime
            val at = tracks.indexOfFirst { it.reader === reader && it.id == reader.sampleTrackIndex }
            if (at >= 0 && (tracks[at].pictures || time >= first)) { buffer.clear(); val size = reader.readSampleData(buffer, 0); if (size < 0) break
                buffer.position(0).limit(size); muxer.writeSampleData(ids[at], buffer, BufferInfo(time - base, size, if (reader.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) C.BUFFER_FLAG_KEY_FRAME else 0)); written++ }
            progress(((time - first).toFloat() / (last - first)).coerceIn(0f, 1f)); reader.advance() }
        if (written == 0) throw IOException("Nothing lies there")
        closed = true; muxer.close()
    } finally { readers.forEach { it.release() }; if (!closed) try { muxer.close() } catch (_: Exception) { /* The file is thrown away. */ } }
    return lead
}
private const val CUT_SAMPLE = 8 * 1024 * 1024

/** The pictures of [file] from [leadUs] on, ten a second, as one that moves. */
internal suspend fun gifOf(file: File, leadUs: Long, lengthMs: Long, out: OutputStream, progress: (Float) -> Unit) { val reader = MediaMetadataRetriever()
    try { reader.setDataSource(file.absolutePath); val wide = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: throw IOException("No picture"); val high = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: throw IOException("No picture")
        val w = minOf(GIF_WIDE, wide); val h = (w.toLong() * high / wide).toInt().coerceAtLeast(1); val gif = GifWriter(out, w, h, (GIF_EVERY_MS / 10).toInt()); val dots = IntArray(w * h); val all = minOf(lengthMs, GIF_MOST_MS); var at = 0L; var many = 0
        while (at < all) { currentCoroutineContext().ensureActive(); val one = reader.getScaledFrameAtTime(leadUs + at * 1000, MediaMetadataRetriever.OPTION_CLOSEST, w, h)
            if (one != null) { val fit = if (one.width == w && one.height == h) one else Bitmap.createScaledBitmap(one, w, h, true); fit.getPixels(dots, 0, w, 0, 0, w, h); gif.frame(dots); many++ }
            at += GIF_EVERY_MS; progress(at.toFloat() / all) }
        if (many == 0) throw IOException("No picture"); gif.end()
    } finally { reader.release() } }

/** Writes a GIF that goes round for ever. Each picture has 255 colours of its own; what did not change since the one before is left out. */
internal class GifWriter(private val out: OutputStream, private val width: Int, private val height: Int, private val hundredths: Int) {
    private val before = IntArray(width * height) { -1 }; private var begun = false
    private fun two(n: Int) { out.write(n and 255); out.write(n shr 8 and 255) }

    fun frame(argb: IntArray) {
        if (!begun) { begun = true; out.write("GIF89a".toByteArray()); two(width); two(height); out.write(0x70); out.write(0); out.write(0); out.write(byteArrayOf(0x21, 0xFF.toByte(), 11)); out.write("NETSCAPE2.0".toByteArray()); out.write(byteArrayOf(3, 1, 0, 0, 0)) }
        val short = IntArray(argb.size) { val c = argb[it]; (c shr 19 and 31 shl 10) or (c shr 11 and 31 shl 5) or (c shr 3 and 31) }
        val counts = IntArray(1 shl 15); short.forEachIndexed { at, c -> if (c != before[at]) counts[c]++ }
        val colours = gifColours(counts); val nearest = ByteArray(1 shl 15); counts.indices.forEach { c -> if (counts[c] > 0) nearest[c] = near(colours, c).toByte() }
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 0b0000_0101)); two(hundredths); out.write(CLEAR); out.write(0)
        out.write(0x2C); two(0); two(0); two(width); two(height); out.write(0x87)
        for (at in 0 until 256) { val c = colours.getOrElse(at) { 0 }; out.write(c shr 16 and 255); out.write(c shr 8 and 255); out.write(c and 255) }
        lzw(ByteArray(short.size) { if (short[it] == before[it]) CLEAR.toByte() else nearest[short[it]] })
        short.copyInto(before)
    }
    fun end() { out.write(0x3B); out.flush() }

    private fun near(colours: IntArray, c: Int): Int { val r = (c shr 10 and 31) * 255 / 31; val g = (c shr 5 and 31) * 255 / 31; val b = (c and 31) * 255 / 31; var best = 0; var far = Int.MAX_VALUE
        colours.forEachIndexed { at, one -> val dr = (one shr 16 and 255) - r; val dg = (one shr 8 and 255) - g; val db = (one and 255) - b; val d = 2 * dr * dr + 4 * dg * dg + 3 * db * db; if (d < far) { far = d; best = at } }; return best }

    private fun lzw(data: ByteArray) {
        out.write(8); val block = ByteArray(255); var held = 0; var bits = 0; var count = 0
        fun put(code: Int, size: Int) { bits = bits or (code shl count); count += size; while (count >= 8) { block[held++] = bits.toByte(); bits = bits ushr 8; count -= 8; if (held == 255) { out.write(255); out.write(block); held = 0 } } }
        val next = HashMap<Int, Int>(8192); var size = 9; var free = 258; put(256, size); var now = data[0].toInt() and 255
        for (at in 1 until data.size) { val byte = data[at].toInt() and 255; val key = now shl 8 or byte; val known = next[key]
            if (known != null) { now = known; continue }
            put(now, size); now = byte
            if (free < 4096) { next[key] = free++; if (free - 1 == 1 shl size && size < 12) size++ } else { put(256, size); next.clear(); size = 9; free = 258 } }
        put(now, size); put(257, size); if (count > 0) { block[held++] = bits.toByte() }; if (held > 0) { out.write(held); out.write(block, 0, held) }; out.write(0)
    }
    private companion object { const val CLEAR = 255 }
}
/** At most 255 colours for what [counts] says how often each of 32768 is there: the fullest box is parted in its middle again and again. */
internal fun gifColours(counts: IntArray): IntArray { class Box(val all: List<Int>) { val many = all.sumOf { counts[it].toLong() }
        fun part(c: Int, of: Int) = c shr (10 - 5 * of) and 31
        val side = (0..2).maxByOrNull { of -> all.maxOf { part(it, of) } - all.minOf { part(it, of) } } ?: 0; val wide = all.maxOf { part(it, side) } - all.minOf { part(it, side) }
        fun colour(): Int { fun mean(of: Int) = (all.sumOf { part(it, of).toLong() * counts[it] } * 255 / 31 / many.coerceAtLeast(1)).toInt().coerceIn(0, 255)
            return mean(0) shl 16 or (mean(1) shl 8) or mean(2) } }
    val seen = counts.indices.filter { counts[it] > 0 }; if (seen.isEmpty()) return intArrayOf(0); val boxes = java.util.PriorityQueue<Box>(compareByDescending { if (it.wide == 0) -1L else it.many * it.wide }); boxes += Box(seen)
    while (boxes.size < 255) { val most = boxes.peek(); if (most == null || most.wide == 0) break; boxes.poll(); val sorted = most.all.sortedBy { most.part(it, most.side) }; var sum = 0L
        val cut = (sorted.indexOfFirst { sum += counts[it]; sum * 2 >= most.many } + 1).coerceIn(1, sorted.size - 1)
        boxes += Box(sorted.subList(0, cut)); boxes += Box(sorted.subList(cut, sorted.size)) }
    return boxes.map { it.colour() }.toIntArray() }
