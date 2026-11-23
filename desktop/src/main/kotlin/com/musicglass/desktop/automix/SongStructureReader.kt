package com.musicglass.desktop.automix

import com.musicglass.desktop.FfmpegPcmDecoder
import com.musicglass.desktop.PcmDecoderFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Automix plan 2.8: whole-song structure reader and binary store (version 2, identical to Android 0.40.0).
 * Reads a downloaded track whole with Beat This! + loudness/low/chroma per bar, Foote checkerboard novelty,
 * 8-bar and 16-bar phrase lines, up to 8 cue candidates, outro start, and intro entry.
 */

internal const val STRUCTURE_VERSION = 2
internal const val STRUCTURE_KEEP = 3_000
internal const val SONG_MAX_MS = 12 * 60_000L
internal const val NOVELTY_BARS = 4
internal const val CUE_COUNT = 8
private const val CUE_REACH_BARS = 2
internal const val PHRASE_LONG_BARS = 8
internal const val PHRASE_LONGEST_BARS = 16
internal const val SECTION_CHANGE_DB = 2f
private const val OUTRO_FROM_SHARE = .6
private const val ENTRY_WITHIN_MS = ANALYSIS_HEAD_MS
private const val LEVEL_SCALE_DB = 4.0
internal const val SONG_DOWNBEAT_CONFIDENCE = .45f

internal class ChromaFrames(val startMs: Long, val frames: List<DoubleArray?>)

/** 2.8: [song]'s structure from its whole envelope (with model beats) and chroma frames. */
internal fun readStructure(song: TrackEnvelope, chroma: ChromaFrames, downbeatGate: Float = SONG_DOWNBEAT_CONFIDENCE): SongStructure {
    val none = SongStructure.none(song.durationMs)
    val grid = song.beats ?: return none
    val downs = grid.downbeatsMs
    if (grid.downbeatConfidence < downbeatGate || downs.size < PHRASE_LONG_BARS * 2 + 1) return none
    val bars = downs.size - 1
    val lane = song.kDb?.takeIf { it.size == song.loudnessDb.size } ?: song.loudnessDb
    val level = FloatArray(bars) { song.meanDb(lane, downs[it], downs[it + 1]) ?: -120f }
    val low = FloatArray(bars) { song.meanDb(song.lowDb, downs[it], downs[it + 1]) ?: -120f }
    val notes = Array(bars) { DoubleArray(12) }
    chroma.frames.forEachIndexed { i, c ->
        c ?: return@forEachIndexed
        val at = (chroma.startMs + CHROMA_CENTRE_MS + i * CHROMA_FRAME_MS).toLong()
        val k = barAt(downs, at)
        if (k in 0 until bars) for (n in 0 until 12) notes[k][n] += c[n]
    }
    notes.forEach { v -> val norm = sqrt(v.sumOf { it * it }); if (norm > 0) for (n in 0 until 12) v[n] /= norm }
    val novelty = novelty(bars) { i, j ->
        val harmony = (0 until 12).sumOf { notes[i][it] * notes[j][it] }
        val apart = sqrt(((level[i] - level[j]).let { it * it } + (low[i] - low[j]).let { it * it }) / 2.0)
        .6 * harmony + .4 * exp(-apart / LEVEL_SCALE_DB)
    }
    val phase = phraseOf(novelty, PHRASE_LONG_BARS)
    val longPhase = phase?.let { longPhraseOf(novelty, it) }
    fun linesOf(p: Int?, period: Int) = if (p == null) LongArray(0) else downs.indices.filter { it.mod(period) == p }.map { downs[it] }.toLongArray()
    val top = novelty.maxOrNull()?.takeIf { it > 0 } ?: return SongStructure(
        song.durationMs, grid.bpm, linesOf(phase, PHRASE_LONG_BARS),
        linesOf(longPhase, PHRASE_LONGEST_BARS), emptyList(), null, null,
    )
    fun mean(from: Int, to: Int) = (from.coerceAtLeast(0) until to.coerceAtMost(bars)).map { level[it] }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
    val peaks = (1 until bars).filter { k ->
        novelty[k] > 0 && (k - CUE_REACH_BARS..k + CUE_REACH_BARS).all { j -> j == k || j !in 1 until bars || novelty[j] < novelty[k] || novelty[j] == novelty[k] && j > k }
    }.map { k ->
        val score = novelty[k] / top + (if (phase != null && k.mod(PHRASE_LONG_BARS) == phase) .15f else 0f) +
            (if (longPhase != null && k.mod(PHRASE_LONGEST_BARS) == longPhase) .1f else 0f)
        k to SongCue(downs[k], score.coerceAtMost(1f), (mean(k, k + NOVELTY_BARS) ?: 0f) - (mean(k - NOVELTY_BARS, k) ?: 0f))
    }
    val outro = peaks.lastOrNull { (k, cue) ->
        cue.atMs >= song.durationMs * OUTRO_FROM_SHARE && cue.changeDb <= -SECTION_CHANGE_DB &&
            (k until bars).maxOf { level[it] } <= (mean(k - NOVELTY_BARS, k) ?: return@lastOrNull false) - SECTION_CHANGE_DB / 2
    }?.second?.atMs
    val entry = peaks.firstOrNull { (_, cue) -> cue.atMs <= ENTRY_WITHIN_MS && cue.changeDb >= SECTION_CHANGE_DB }?.second?.atMs
    return SongStructure(
        song.durationMs, grid.bpm, linesOf(phase, PHRASE_LONG_BARS), linesOf(longPhase, PHRASE_LONGEST_BARS),
        peaks.map { it.second }.sortedByDescending { it.score }.take(CUE_COUNT).sortedBy { it.atMs }, outro, entry,
    )
}

private fun barAt(downs: LongArray, atMs: Long): Int {
    val i = java.util.Arrays.binarySearch(downs, atMs)
    return if (i >= 0) i else -i - 2
}

internal fun novelty(bars: Int, similar: (Int, Int) -> Double): FloatArray = FloatArray(bars) { k ->
    val reach = minOf(NOVELTY_BARS, k, bars - k)
    if (reach < 2) return@FloatArray 0f
    var within = 0.0; var withinCount = 0; var across = 0.0; var acrossCount = 0
    for (i in k - reach until k + reach) for (j in i + 1 until k + reach) {
        if ((i < k) == (j < k)) { within += similar(i, j); withinCount++ } else { across += similar(i, j); acrossCount++ }
    }
    (within / withinCount - across / acrossCount).toFloat()
}

internal fun phraseOf(novelty: FloatArray, period: Int): Int? {
    if (novelty.size < period * 2) return null
    val scores = DoubleArray(period) { p -> novelty.indices.filter { it > 0 && it.mod(period) == p }.map { novelty[it].toDouble() }.average() }
    val mean = scores.average()
    val spread = sqrt(scores.sumOf { (it - mean) * (it - mean) } / period)
    val best = scores.indices.maxBy { scores[it] }
    return best.takeIf { spread > 1e-6 && (scores[best] - mean) / spread >= PHRASE_CONFIDENCE }
}

internal fun longPhraseOf(novelty: FloatArray, phase: Int): Int? {
    if (novelty.size < PHRASE_LONGEST_BARS * 2) return null
    fun score(p: Int) = novelty.indices.filter { it > 0 && it.mod(PHRASE_LONGEST_BARS) == p }.map { novelty[it].toDouble() }.average()
    val a = score(phase); val b = score(phase + PHRASE_LONG_BARS)
    return when {
        a >= b * 1.25 && a > 0 -> phase
        b >= a * 1.25 && b > 0 -> phase + PHRASE_LONG_BARS
        else -> null
    }
}

/** 2.8: desktop whole-song structure reader using FFmpeg PCM decoder + streaming downsample to [MODEL_RATE]. */
internal class DesktopSongStructureReader(
    private val decoderFactory: PcmDecoderFactory = PcmDecoderFactory { FfmpegPcmDecoder(it) },
) {
    fun read(audio: File, model: BeatLogits, current: () -> Unit = {}): SongStructure? = try {
        decoderFactory.open(audio.path).use { decoder ->
            val durationMs = decoder.durationMs
            if (durationMs <= 0) return null
            if (durationMs > SONG_MAX_MS) return SongStructure.none(durationMs)
            val rate = 48_000
            val channels = 2
            val builder = EnvelopeBuilder(rate, channels, 0L, beats = false)
            val frames = ArrayList<DoubleArray?>()
            val chroma = ChromaBuilder(rate, channels) { i, c -> while (frames.size < i) frames += null; frames += c }
            var mono = FloatArray((MODEL_RATE * (durationMs / 1_000.0)).toInt() + 1)
            val step = rate.toDouble() / MODEL_RATE
            var pos = 0.0; var acc = 0f; var accCount = 0; var n = 0
            val block = FloatArray(8192); val pcm = ShortArray(8192)
            while (true) {
                current()
                val read = decoder.read(block, 4096)
                if (read <= 0) break
                val count = read * 2
                for (i in 0 until count) pcm[i] = (block[i] * 32768f).roundToInt().coerceIn(-32768, 32767).toShort()
                builder.add(pcm, count); chroma.add(pcm, count)
                var i = 0
                while (i + 1 < count && n < mono.size) {
                    val m = (pcm[i] + pcm[i + 1]) / 2f / 32768f
                    i += 2
                    acc += m; accCount++
                    pos += 1.0
                    if (pos >= step) {
                        val avg = acc / accCount; acc = 0f; accCount = 0
                        while (pos >= step && n < mono.size) { pos -= step; mono[n++] = avg }
                    }
                }
            }
            current()
            val envelope = builder.build(durationMs)
            if (n < mono.size - MODEL_RATE) mono = mono.copyOf(n)
            val grid = modelBeats(mono, MODEL_RATE, 0L, model)?.let { bassChecked(it, envelope) }
            readStructure(
                TrackEnvelope(envelope.startMs, envelope.loudnessDb, envelope.lowDb, envelope.durationMs, grid, envelope.kDb, peakDb = envelope.peakDb),
                ChromaFrames(0L, frames),
            )
        }
    } catch (_: OutOfMemoryError) {
        null
    }
}

/** 2.8: each download's structure, one small file per song in Riff's desktop data directory, never backed up or sent. */
internal class SongStructureStore(private val dir: File, private val keep: Int = STRUCTURE_KEEP) {
    private fun file(mediaId: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest("$mediaId:song".toByteArray(Charsets.UTF_8))
        return File(dir, digest.joinToString("") { "%02x".format(it) } + ".song")
    }

    fun read(mediaId: String): SongStructure? {
        val f = file(mediaId)
        if (f.length() > 131072) return null
        val bytes = try { f.readBytes() } catch (_: IOException) { return null }
        val song = decodeStructure(bytes, mediaId) ?: run { f.delete(); return null }
        f.setLastModified(System.currentTimeMillis())
        return song
    }

    @Synchronized fun write(mediaId: String, song: SongStructure) {
        try {
            dir.mkdirs()
            val f = file(mediaId)
            val part = File(dir, f.name + "." + java.util.UUID.randomUUID() + ".part")
            try {
                part.writeBytes(encodeStructure(song, mediaId))
                java.nio.file.Files.move(
                    part.toPath(), f.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                )
            } finally {
                java.nio.file.Files.deleteIfExists(part.toPath())
            }
            val files = dir.listFiles { x -> x.name.endsWith(".song") } ?: return
            if (files.size > keep) files.sortedBy { it.lastModified() }.take(files.size - keep).forEach { it.delete() }
        } catch (_: IOException) { }
    }

    fun clear() { dir.listFiles()?.forEach { it.delete() } }
}

private const val STRUCTURE_MAGIC = 0x52535331 // "RSS1"

internal fun encodeStructure(s: SongStructure, mediaId: String): ByteArray = ByteArrayOutputStream().also { bytes ->
    DataOutputStream(bytes).use { out ->
        out.writeInt(STRUCTURE_MAGIC); out.writeInt(STRUCTURE_VERSION); out.writeUTF("$mediaId:song")
        out.writeLong(s.durationMs); out.writeDouble(s.bpm)
        for (lines in listOf(s.phraseLinesMs, s.longLinesMs)) { out.writeInt(lines.size); lines.forEach { out.writeInt(it.toInt()) } }
        out.writeInt(s.cues.size); s.cues.forEach { out.writeInt(it.atMs.toInt()); out.writeFloat(it.score); out.writeFloat(it.changeDb) }
        for (at in listOf(s.outroStartMs, s.entryMs)) { out.writeBoolean(at != null); if (at != null) out.writeInt(at.toInt()) }
    }
}.toByteArray()

internal fun decodeStructure(bytes: ByteArray, mediaId: String): SongStructure? = try {
    if (bytes.size > 131072) return null
    DataInputStream(ByteArrayInputStream(bytes)).use { input ->
        if (input.readInt() != STRUCTURE_MAGIC || input.readInt() != STRUCTURE_VERSION || input.readUTF() != "$mediaId:song") return null
        val duration = input.readLong(); val bpm = input.readDouble()
        fun lines() = input.readInt().takeIf { it in 0..10_000 }?.let { n -> LongArray(n) { input.readInt().toLong() } }
        val phrase = lines() ?: return null; val long = lines() ?: return null
        val cues = input.readInt().takeIf { it in 0..CUE_COUNT }?.let { n -> List(n) { SongCue(input.readInt().toLong(), input.readFloat(), input.readFloat()) } } ?: return null
        fun at() = if (input.readBoolean()) input.readInt().toLong() else null
        val outro = at(); val entry = at()
        if (input.available() != 0) return null
        SongStructure(duration, bpm, phrase, long, cues, outro, entry)
    }
} catch (_: IOException) { null }

internal fun nearestCueMs(cues: List<SongCue>, atMs: Long): Long? = cues.minOfOrNull { abs(it.atMs - atMs) }
