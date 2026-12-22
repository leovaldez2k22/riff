package com.musicglass.desktop

import com.musicglass.desktop.automix.SongStructure
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * PLAN.md Task 15.14 (Riff+ feature 20): Save a clip on desktop (Windows has no phone ringtone).
 * - Downloads only.
 * - Chorus-first default cut (from [SongStructure] cues or repeated synced lyric lines).
 * - Raised-cosine fade in/out (1.5 s default).
 * - Opus is saved as Ogg (`.ogg`) and AAC (or faded clips) as `.m4a`, matching the phone's fixed path.
 */
internal data class ClipCut(val startMs: Long, val endMs: Long) {
    val lengthMs: Long get() = endMs - startMs
}

internal const val CLIP_MIN_MS = 5_000L
internal const val CLIP_MAX_MS = 60_000L
internal const val CLIP_FADE_MS = 1_500L

internal fun clipCut(durationMs: Long, startMs: Long, endMs: Long): ClipCut? {
    if (durationMs < CLIP_MIN_MS) return null
    val start = startMs.coerceIn(0L, durationMs - CLIP_MIN_MS)
    val end = endMs.coerceIn(start + CLIP_MIN_MS, minOf(durationMs, start + CLIP_MAX_MS))
    return ClipCut(start, end)
}

internal fun clipFirstCut(durationMs: Long): ClipCut? =
    clipCut(durationMs, if (durationMs >= 90_000L) 30_000L else 0L, if (durationMs >= 90_000L) 60_000L else 30_000L)

/** Picks a chorus-first start time inside `[15%, 70%]` of [durationMs] from [structure] cues or repeated [lyrics]. */
internal fun pickChorusStartMs(durationMs: Long, structure: SongStructure?, lyrics: LyricsDocument?): Long? {
    if (durationMs < CLIP_MIN_MS) return null
    val minStart = (durationMs * 0.15).toLong()
    val maxStart = (durationMs * 0.70).toLong().coerceAtLeast(minStart)

    structure?.cues
        ?.filter { it.atMs in minStart..maxStart && it.changeDb >= 0f }
        ?.maxByOrNull { it.score + (it.changeDb / 12f).coerceIn(0f, 0.5f) }
        ?.let { return it.atMs }

    val timed = lyrics?.lines?.filter { it.startMs in minStart..maxStart && it.text.trim().length >= 8 }.orEmpty()
    if (timed.isNotEmpty()) {
        val grouped = timed.groupBy { line ->
            line.text.lowercase().replace(Regex("[^a-z0-9 ]"), "").replace(Regex("\\s+"), " ").trim()
        }.filterKeys { it.length >= 8 }
        val repeated = grouped.values.filter { it.size >= 2 }
            .maxWithOrNull(compareBy<List<LyricLine>> { it.size }.thenBy { -it.first().startMs })
        repeated?.firstOrNull()?.let { return it.startMs }
    }
    return null
}

internal fun chorusClipCut(durationMs: Long, structure: SongStructure?, lyrics: LyricsDocument?): ClipCut? {
    val start = pickChorusStartMs(durationMs, structure, lyrics) ?: return clipFirstCut(durationMs)
    return clipCut(durationMs, start, start + 30_000L)
}

/** Pure raised-cosine fade-in / fade-out envelope applied in place to interleaved 16-bit PCM [samples]. */
internal fun applyClipFadePcm(samples: ShortArray, frames: Int, channels: Int, fadeFrames: Int) {
    if (frames <= 0 || channels <= 0 || fadeFrames <= 0) return
    val span = minOf(fadeFrames, frames / 2)
    if (span <= 0) return
    for (f in 0 until span) {
        val gainIn = (0.5 * (1.0 - cos(PI * f / span))).toFloat()
        val inBase = f * channels
        val outFrame = frames - 1 - f
        val outBase = outFrame * channels
        for (c in 0 until channels) {
            samples[inBase + c] = (samples[inBase + c] * gainIn).roundToInt().coerceIn(-32768, 32767).toShort()
            samples[outBase + c] = (samples[outBase + c] * gainIn).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }
}

internal fun clipExtensionForCodec(codec: String, fade: Boolean): String =
    if (!fade && codec.contains("opus", ignoreCase = true)) "ogg" else "m4a"

internal fun clipFileName(title: String, artist: String, cut: ClipCut?, extension: String): String {
    val clean = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" - ")
        .map { if (it < ' ' || it in "/\\:*?\"<>|") ' ' else it }
        .joinToString("").replace(Regex("\\s+"), " ").trim().take(90)
    val part = cut?.let { " (${it.startMs / 1000}s)" }.orEmpty()
    return "${clean.ifBlank { "Riff clip" }}$part.$extension"
}

/**
 * Pure-Kotlin RFC 3533 / RFC 7845 OggOpus container reader + writer so Opus downloads (`.ogg` or `.webm`)
 * can be cut losslessly to `.ogg` on Windows with zero changes to `riff_windows.dll`.
 */
internal object OggOpusCutter {
    private val CRC_TABLE = IntArray(256) { i ->
        var r = i shl 24
        repeat(8) { r = if ((r and Int.MIN_VALUE) != 0) (r shl 1) xor 0x04c11db7 else r shl 1 }
        r
    }

    private fun oggCrc(page: ByteArray): Int {
        var crc = 0
        for (b in page) {
            val idx = ((crc ushr 24) xor (b.toInt() and 0xFF)) and 0xFF
            crc = (crc shl 8) xor CRC_TABLE[idx]
        }
        return crc
    }

    /** Builds a single valid RFC 3533 Ogg page with proper CRC-32. */
    internal fun buildPage(
        packets: List<ByteArray>,
        granulePos: Long,
        serial: Int,
        sequence: Int,
        headerType: Int,
    ): ByteArray {
        val segments = mutableListOf<Byte>()
        var payloadSize = 0
        for (pkt in packets) {
            var remaining = pkt.size
            while (remaining >= 255) {
                segments += 255.toByte()
                remaining -= 255
            }
            segments += remaining.toByte()
            payloadSize += pkt.size
        }
        val page = ByteArray(27 + segments.size + payloadSize)
        page[0] = 'O'.code.toByte(); page[1] = 'g'.code.toByte(); page[2] = 'g'.code.toByte(); page[3] = 'S'.code.toByte()
        page[4] = 0 // stream structure version
        page[5] = headerType.toByte()
        val bb = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN)
        bb.putLong(6, granulePos)
        bb.putInt(14, serial)
        bb.putInt(18, sequence)
        bb.putInt(22, 0) // CRC placeholder
        page[26] = segments.size.toByte()
        for (i in segments.indices) page[27 + i] = segments[i]
        var offset = 27 + segments.size
        for (pkt in packets) {
            System.arraycopy(pkt, 0, page, offset, pkt.size)
            offset += pkt.size
        }
        bb.putInt(22, oggCrc(page))
        return page
    }

    internal data class OggPage(
        val headerType: Int,
        val granulePos: Long,
        val serial: Int,
        val sequence: Int,
        val packets: List<ByteArray>,
    )

    /** Reads all Ogg pages from an `.ogg` file. */
    internal fun readOggPages(bytes: ByteArray): List<OggPage> {
        val pages = mutableListOf<OggPage>()
        var pos = 0
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        while (pos + 27 <= bytes.size) {
            if (bytes[pos] != 'O'.code.toByte() || bytes[pos + 1] != 'g'.code.toByte() ||
                bytes[pos + 2] != 'g'.code.toByte() || bytes[pos + 3] != 'S'.code.toByte()
            ) break
            val headerType = bytes[pos + 5].toInt() and 0xFF
            val granule = bb.getLong(pos + 6)
            val serial = bb.getInt(pos + 14)
            val seq = bb.getInt(pos + 18)
            val segCount = bytes[pos + 26].toInt() and 0xFF
            if (pos + 27 + segCount > bytes.size) break
            var dataPos = pos + 27 + segCount
            val packets = mutableListOf<ByteArray>()
            val cur = ByteArrayOutputStream()
            for (s in 0 until segCount) {
                val len = bytes[pos + 27 + s].toInt() and 0xFF
                if (dataPos + len > bytes.size) return pages
                cur.write(bytes, dataPos, len)
                dataPos += len
                if (len < 255) {
                    packets += cur.toByteArray()
                    cur.reset()
                }
            }
            if (cur.size() > 0) packets += cur.toByteArray()
            pages += OggPage(headerType, granule, serial, seq, packets)
            pos = dataPos
        }
        return pages
    }

    /** Cuts an `.ogg` Opus file to [cut] (re-basing granule positions to start at 0) into [output]. */
    internal fun cutOgg(source: File, output: File, cut: ClipCut?): Boolean {
        val pages = readOggPages(source.readBytes())
        if (pages.size < 3) return false
        val headPage = pages[0]
        val tagsPage = pages[1]
        val serial = headPage.serial
        val startGranule = (cut?.startMs ?: 0L) * 48L
        val endGranule = cut?.endMs?.let { it * 48L } ?: Long.MAX_VALUE

        val dataPages = pages.drop(2)
        val kept = mutableListOf<OggPage>()
        var prevGranule = 0L
        for (p in dataPages) {
            if (p.granulePos >= startGranule && prevGranule <= endGranule) {
                kept += p
            }
            if (p.granulePos > prevGranule) prevGranule = p.granulePos
        }
        if (kept.isEmpty()) return false
        val baseGranule = (kept.first().granulePos - 960L).coerceAtLeast(0L)

        BufferedOutputStream(FileOutputStream(output)).use { out ->
            out.write(buildPage(headPage.packets, 0L, serial, 0, 0x02))
            out.write(buildPage(tagsPage.packets, 0L, serial, 1, 0x00))
            kept.forEachIndexed { idx, p ->
                val isLast = idx == kept.lastIndex
                val newGranule = (p.granulePos - baseGranule).coerceAtLeast(960L)
                out.write(buildPage(p.packets, newGranule, serial, idx + 2, if (isLast) 0x04 else 0x00))
            }
        }
        return output.isFile && output.length() > 64L
    }

    /**
     * Extracts Opus packets from a WebM/Matroska file (`.webm` / `.mka`) in `[cut.startMs, cut.endMs]`
     * and writes them into a valid OggOpus `.ogg` container with `OpusHead` + `OpusTags`.
     */
    internal fun cutWebmOpusToOgg(source: File, output: File, cut: ClipCut?): Boolean {
        val data = source.readBytes()
        if (data.size < 16 || data[0] != 0x1A.toByte() || data[1] != 0x45.toByte() ||
            data[2] != 0xDF.toByte() || data[3] != 0xA3.toByte()
        ) return false
        var opusHead: ByteArray? = null
        var timecodeScaleNs = 1_000_000L
        val packets = mutableListOf<Pair<Long, ByteArray>>() // (timestampMs, opusPacket)

        fun readVint(pos: Int, maskFirst: Boolean): Pair<Long, Int>? {
            if (pos >= data.size) return null
            val first = data[pos].toInt() and 0xFF
            if (first == 0) return null
            var len = 1
            var mask = 0x80
            while ((first and mask) == 0 && len <= 8) { mask = mask ushr 1; len++ }
            if (len > 8 || pos + len > data.size) return null
            var value = if (maskFirst) (first and (mask - 1)).toLong() else first.toLong()
            for (i in 1 until len) value = (value shl 8) or (data[pos + i].toLong() and 0xFF)
            return value to (pos + len)
        }

        fun readUInt(start: Int, size: Int): Long {
            var v = 0L
            for (i in 0 until size.coerceAtMost(8)) v = (v shl 8) or (data[start + i].toLong() and 0xFF)
            return v
        }

        fun parseContainer(start: Int, end: Int, clusterTs: Long) {
            var pos = start
            var curClusterTs = clusterTs
            while (pos < end) {
                val (id, afterId) = readVint(pos, maskFirst = false) ?: break
                val (rawSize, afterSize) = readVint(afterId, maskFirst = true) ?: break
                val unknownSize = rawSize == ((1L shl (7 * (afterSize - afterId))) - 1L)
                val elemEnd = if (unknownSize) end else (afterSize + rawSize.toInt()).coerceAtMost(end)
                when (id) {
                    0x18538067L, 0x1549A966L, 0x1654AE6BL, 0xAEL, 0xA0L -> parseContainer(afterSize, elemEnd, curClusterTs)
                    0x1F43B675L -> parseContainer(afterSize, elemEnd, 0L) // Cluster
                    0x2AD7B1L -> timecodeScaleNs = readUInt(afterSize, elemEnd - afterSize).coerceAtLeast(1L)
                    0x63A2L -> { // CodecPrivate (OpusHead)
                        val priv = data.copyOfRange(afterSize, elemEnd)
                        if (priv.size >= 19 && String(priv, 0, 8, Charsets.US_ASCII) == "OpusHead") opusHead = priv
                    }
                    0xE7L -> curClusterTs = readUInt(afterSize, elemEnd - afterSize) // Cluster Timestamp
                    0xA3L, 0xA1L -> { // SimpleBlock or Block
                        val (_, afterTrack) = readVint(afterSize, maskFirst = true) ?: (0L to elemEnd)
                        if (afterTrack + 3 <= elemEnd) {
                            val relTs = ((data[afterTrack].toInt() shl 8) or (data[afterTrack + 1].toInt() and 0xFF)).toShort().toLong()
                            val tsMs = ((curClusterTs + relTs) * timecodeScaleNs) / 1_000_000L
                            val payload = data.copyOfRange(afterTrack + 3, elemEnd)
                            if (payload.isNotEmpty()) packets += tsMs to payload
                        }
                    }
                }
                pos = elemEnd
            }
        }

        parseContainer(0, data.size, 0L)
        val head = opusHead ?: return false
        val startMs = cut?.startMs ?: 0L
        val endMs = cut?.endMs ?: Long.MAX_VALUE
        val sliced = packets.filter { (ts, _) -> ts in startMs..endMs }
        if (sliced.isEmpty()) return false

        val tags = ByteArrayOutputStream().apply {
            write("OpusTags".toByteArray(Charsets.US_ASCII))
            val vendor = "Riff".toByteArray(Charsets.UTF_8)
            write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(vendor.size).array())
            write(vendor)
            write(ByteArray(4)) // 0 user comments
        }.toByteArray()

        val serial = 0x52494646 // "RIFF"
        BufferedOutputStream(FileOutputStream(output)).use { out ->
            out.write(buildPage(listOf(head), 0L, serial, 0, 0x02))
            out.write(buildPage(listOf(tags), 0L, serial, 1, 0x00))
            var granule = 0L
            var seq = 2
            val chunk = mutableListOf<ByteArray>()
            for (i in sliced.indices) {
                chunk += sliced[i].second
                granule += 960L // standard 20 ms Opus packet at 48 kHz
                val isLast = i == sliced.lastIndex
                if (chunk.size >= 50 || isLast) {
                    out.write(buildPage(chunk, granule, serial, seq++, if (isLast) 0x04 else 0x00))
                    chunk.clear()
                }
            }
        }
        return output.isFile && output.length() > 64L
    }
}

/** Writes a 16-bit PCM WAV file for feeding into [NativeAudio.exportConvertAac]. */
internal fun writePcmWav(file: File, samples: ShortArray, frames: Int, channels: Int, sampleRate: Int) {
    val dataBytes = frames * channels * 2
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray(Charsets.US_ASCII))
        putInt(36 + dataBytes)
        put("WAVE".toByteArray(Charsets.US_ASCII))
        put("fmt ".toByteArray(Charsets.US_ASCII))
        putInt(16)
        putShort(1) // PCM
        putShort(channels.toShort())
        putInt(sampleRate)
        putInt(sampleRate * channels * 2)
        putShort((channels * 2).toShort())
        putShort(16)
        put("data".toByteArray(Charsets.US_ASCII))
        putInt(dataBytes)
    }.array()
    val body = ByteArray(dataBytes)
    ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples, 0, frames * channels)
    FileOutputStream(file).use { out ->
        out.write(header)
        out.write(body)
    }
}

/**
 * Exports [cut] from downloaded [source] to [destination]:
 * - Lossless Opus -> `.ogg` via [OggOpusCutter] when `!fade` and source is Opus (`.ogg` or `.webm`).
 * - AAC or faded clips -> decodes slice with [decoderFactory], applies optional [CLIP_FADE_MS] raised-cosine fade,
 *   and encodes to `.m4a` via [aacEncoder] (defaults to [NativeAudio.exportConvertAac]).
 */
internal object ClipExporter {
    /** N5: saves beside [picked] with the type the sound really has (`.ogg` for Opus), under a free name. */
    fun exportNamed(source: File, picked: File, cut: ClipCut?, fade: Boolean = false,
        decoderFactory: PcmDecoderFactory = PcmDecoderFactory { FfmpegPcmDecoder(it) }): File {
        require(source.isFile) { "Downloaded audio file is unavailable" }
        val extension = clipExtensionForCodec(decoderFactory.open(source.canonicalPath).use { it.codecName }, fade)
        val name = if (picked.extension.lowercase() in LibraryScanner.SUPPORTED) picked.nameWithoutExtension else picked.name
        return export(source, freeFile(File(picked.absoluteFile.parentFile, "$name.$extension")), cut, fade, decoderFactory)
    }

    fun export(
        source: File,
        destination: File,
        cut: ClipCut?,
        fade: Boolean = false,
        decoderFactory: PcmDecoderFactory = PcmDecoderFactory { FfmpegPcmDecoder(it) },
        aacEncoder: (wavInput: File, m4aTarget: File) -> Unit = { wav, out ->
            NativeAudio.exportConvertAac(wav.absolutePath, out.absolutePath, M4aProgress { true })
        },
    ): File {
        require(source.isFile) { "Downloaded audio file is unavailable" }
        destination.parentFile?.mkdirs()
        val staged = Files.createTempFile(destination.parentFile.toPath(), ".riff-clip-", ".part").toFile()
        try {
            val codec = decoderFactory.open(source.canonicalPath).use { it.codecName.lowercase() }
            if (!fade && codec.contains("opus")) {
                val ok = OggOpusCutter.cutOgg(source, staged, cut) || OggOpusCutter.cutWebmOpusToOgg(source, staged, cut)
                if (!ok) throw IOException("Could not cut Opus stream into Ogg")
            } else {
                val (samples, frames, channels, rate) = decodeSlicePcm(source, cut, decoderFactory)
                if (fade) {
                    applyClipFadePcm(samples, frames, channels, (rate * CLIP_FADE_MS / 1_000L).toInt())
                }
                val wav = Files.createTempFile(destination.parentFile.toPath(), ".riff-clip-", ".wav").toFile()
                try {
                    writePcmWav(wav, samples, frames, channels, rate)
                    aacEncoder(wav, staged)
                } finally {
                    Files.deleteIfExists(wav.toPath())
                }
            }
            check(staged.isFile && staged.length() > 0L) { "Clip output is empty" }
            Files.move(staged.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            return destination
        } finally {
            Files.deleteIfExists(staged.toPath())
        }
    }

    private data class DecodedSlice(val samples: ShortArray, val frames: Int, val channels: Int, val rate: Int)

    private fun decodeSlicePcm(source: File, cut: ClipCut?, decoderFactory: PcmDecoderFactory): DecodedSlice =
        decoderFactory.open(source.canonicalPath).use { pcm ->
            val rate = 48_000
            val channels = 2
            val startFrame = ((cut?.startMs ?: 0L) * rate / 1_000L).coerceAtLeast(0L)
            val maxFrames = cut?.let { ((it.endMs - it.startMs) * rate / 1_000L).coerceAtLeast(1L) }
                ?: ((pcm.durationMs.coerceAtLeast(1_000L)) * rate / 1_000L)
            if (startFrame > 0L) pcm.seek(startFrame)
            val out = ShortArray((maxFrames * channels).toInt().coerceAtMost(rate * channels * 120))
            val block = FloatArray(8192)
            var writtenFrames = 0
            val capFrames = out.size / channels
            while (writtenFrames < capFrames) {
                val want = minOf(4096, capFrames - writtenFrames)
                val got = pcm.read(block, want)
                if (got <= 0) break
                for (i in 0 until got * channels) {
                    out[writtenFrames * channels + i] = (block[i] * 32768f).roundToInt().coerceIn(-32768, 32767).toShort()
                }
                writtenFrames += got
            }
            check(writtenFrames > 0) { "No audio frames decoded for clip" }
            DecodedSlice(out, writtenFrames, channels, rate)
        }
}
