package com.musicglass.personal

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/*
 * Automix plan 2.8 (Riff+): a download read whole, inside 2.7's idle job: the beat model over all of it (7 to 9 of its
 * 30 s chunks), the loudness and bass lanes, and twelve note classes per chroma frame. Then, per bar (downbeat to
 * downbeat), a feature of its harmony and its levels; a self-similarity novelty curve on the downbeats (Foote's
 * checkerboard, four bars either side); which downbeats start the eight- and sixteen-bar phrases; up to eight cue
 * candidates with scores; and from those the outro's start and the first entry worth mixing into (the engine report's
 * 2.6, the research report's 2.2 and 2.6). Everything after the decode is plain arithmetic, tested on the JVM.
 */

/** 2.8: the structure store's own version: raise it when the reading changes, and the old records are read as missing. */
internal const val STRUCTURE_VERSION = 2
/** 2.8: the most songs whose structure is kept (owner, section 9 Q4: a cap of their own); about 1 KB each. */
internal const val STRUCTURE_KEEP = 3_000
/** 2.8: the longest song read whole; a longer one is kept as read without a structure. */
internal const val SONG_MAX_MS = 12 * 60_000L
/** 2.8: bars either side of a boundary the novelty compares. */
internal const val NOVELTY_BARS = 4
/** 2.8: the most cue candidates kept per song. */
internal const val CUE_COUNT = 8
/** 2.8: a cue is the highest novelty within this many bars either side. */
private const val CUE_REACH_BARS = 2
/** 2.8: bars of eight and of sixteen to a phrase. */
internal const val PHRASE_LONG_BARS = 8
internal const val PHRASE_LONGEST_BARS = 16
/** 2.8: a section is louder or quieter than the one before by at least this, for an entry or an outro. */
internal const val SECTION_CHANGE_DB = 2f
/** 2.8: the outro is sought in the song's last 40 %, the entry in its first 30 s. */
private const val OUTRO_FROM_SHARE = .6
private const val ENTRY_WITHIN_MS = ANALYSIS_HEAD_MS
/** 2.8: how far apart two bars' levels are for their similarity to halve, roughly. */
private const val LEVEL_SCALE_DB = 4.0

/**
 * 2.8: how sure a whole song's downbeats must be for its structure to be read. Lower than the windows' gate
 * ([PHRASE_DOWNBEAT_CONFIDENCE], 0.58): the owner's marks on 33 songs (14 November) kept 95 % of cues at 0.58 or more,
 * and all 40 cues of five songs at 0.46 to 0.50, steady songs whose beats were sure. Two songs at 0.27 stay out: on one
 * of them the owner's own marks met only half its cues.
 */
internal const val SONG_DOWNBEAT_CONFIDENCE = .45f

/** 2.8: chroma frames by index; frame i is centred at [startMs] + [CHROMA_CENTRE_MS] + i × [CHROMA_FRAME_MS]. */
internal class ChromaFrames(val startMs: Long, val frames: List<DoubleArray?>)

/**
 * 2.8: [song]'s structure from its whole envelope (with the model's beats) and its chroma frames; none where the
 * downbeats are less sure than [downbeatGate].
 */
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
    val top = novelty.maxOrNull()?.takeIf { it > 0 } ?: return SongStructure(song.durationMs, grid.bpm, linesOf(phase, PHRASE_LONG_BARS),
        linesOf(longPhase, PHRASE_LONGEST_BARS), emptyList(), null, null)
    fun mean(from: Int, to: Int) = (from.coerceAtLeast(0) until to.coerceAtMost(bars)).map { level[it] }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
    val peaks = (1 until bars).filter { k ->
        novelty[k] > 0 && (k - CUE_REACH_BARS..k + CUE_REACH_BARS).all { j -> j == k || j !in 1 until bars || novelty[j] < novelty[k] || novelty[j] == novelty[k] && j > k }
    }.map { k ->
        val score = novelty[k] / top + (if (phase != null && k.mod(PHRASE_LONG_BARS) == phase) .15f else 0f) +
            (if (longPhase != null && k.mod(PHRASE_LONGEST_BARS) == longPhase) .1f else 0f)
        k to SongCue(downs[k], score.coerceAtMost(1f), (mean(k, k + NOVELTY_BARS) ?: 0f) - (mean(k - NOVELTY_BARS, k) ?: 0f))
    }
    // The outro: the last boundary in the song's last 40 % that the song falls from and never climbs back over.
    val outro = peaks.lastOrNull { (k, cue) ->
        cue.atMs >= song.durationMs * OUTRO_FROM_SHARE && cue.changeDb <= -SECTION_CHANGE_DB &&
            (k until bars).maxOf { level[it] } <= (mean(k - NOVELTY_BARS, k) ?: return@lastOrNull false) - SECTION_CHANGE_DB / 2
    }?.second?.atMs
    // The entry: the first boundary early on that the song rises at, out of its intro.
    val entry = peaks.firstOrNull { (_, cue) -> cue.atMs <= ENTRY_WITHIN_MS && cue.changeDb >= SECTION_CHANGE_DB }?.second?.atMs
    return SongStructure(song.durationMs, grid.bpm, linesOf(phase, PHRASE_LONG_BARS), linesOf(longPhase, PHRASE_LONGEST_BARS),
        peaks.map { it.second }.sortedByDescending { it.score }.take(CUE_COUNT).sortedBy { it.atMs }, outro, entry)
}

/** 2.8: the bar (downbeat index) that [atMs] falls in; -1 before the first downbeat. */
private fun barAt(downs: LongArray, atMs: Long): Int {
    val i = java.util.Arrays.binarySearch(downs, atMs)
    return if (i >= 0) i else -i - 2
}

/**
 * 2.8: Foote's novelty at each boundary k (the start of bar k): how much more alike the bars are on the same side of
 * it than across it, over [NOVELTY_BARS] either side (fewer near the ends, none under two). [similar] is 0 to 1.
 */
internal fun novelty(bars: Int, similar: (Int, Int) -> Double): FloatArray = FloatArray(bars) { k ->
    val reach = minOf(NOVELTY_BARS, k, bars - k)
    if (reach < 2) return@FloatArray 0f
    var within = 0.0; var withinCount = 0; var across = 0.0; var acrossCount = 0
    for (i in k - reach until k + reach) for (j in i + 1 until k + reach) {
        if ((i < k) == (j < k)) { within += similar(i, j); withinCount++ } else { across += similar(i, j); acrossCount++ }
    }
    (within / withinCount - across / acrossCount).toFloat()
}

/** 2.8: which downbeats (index mod [period]) start the phrases: the phase whose novelty stands out by [PHRASE_CONFIDENCE]. */
internal fun phraseOf(novelty: FloatArray, period: Int): Int? {
    if (novelty.size < period * 2) return null
    val scores = DoubleArray(period) { p -> novelty.indices.filter { it > 0 && it.mod(period) == p }.map { novelty[it].toDouble() }.average() }
    val mean = scores.average()
    val spread = sqrt(scores.sumOf { (it - mean) * (it - mean) } / period)
    val best = scores.indices.maxBy { scores[it] }
    return best.takeIf { spread > 1e-6 && (scores[best] - mean) / spread >= PHRASE_CONFIDENCE }
}

/** 2.8: the sixteen-bar phase that holds [phase]'s eight-bar lines: the half whose lines change more, when it leads by a quarter. */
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

/** 2.8: a download read whole on the phone; null when it could not be decoded or the model is missing. */
internal object SongStructureReader {
    fun read(context: Context, audio: File): SongStructure? {
        val model = BeatModel.get(context) ?: return null
        val durationMs = MediaMetadataRetriever().let { r ->
            try { r.setDataSource(audio.path); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() } catch (_: Exception) { null } finally { r.release() }
        } ?: return null
        if (durationMs <= 0) return null
        if (durationMs > SONG_MAX_MS) return SongStructure.none(durationMs)
        return try {
            var builder: EnvelopeBuilder? = null
            var mono = FloatArray(0); var n = 0; var startMs = 0L
            val frames = ArrayList<DoubleArray?>()
            val decoded = TrackAnalysis.window(context, Uri.fromFile(audio), 0.0, durationMs) { r, channels, at ->
                startMs = at
                val b = EnvelopeBuilder(r, channels, at, beats = false).also { builder = it }
                val chroma = ChromaBuilder(r, channels) { i, c -> while (frames.size < i) frames += null; frames += c }
                // M3 M8: downsample streaming to MODEL_RATE so a 12-min 48 kHz song holds ~63 MB instead of ~200 MB.
                mono = FloatArray((MODEL_RATE * (durationMs / 1_000.0)).toInt() + 1)
                val step = r.toDouble() / MODEL_RATE
                var pos = 0.0; var acc = 0f; var accCount = 0
                PcmSink { samples, count ->
                    b.add(samples, count); chroma.add(samples, count)
                    var i = 0
                    while (i + channels <= count && n < mono.size) {
                        var m = 0f
                        for (c in 0 until channels) m += samples[i + c] / 32768f
                        i += channels
                        acc += m / channels; accCount++
                        pos += 1.0
                        if (pos >= step) {
                            val avg = acc / accCount
                            acc = 0f; accCount = 0
                            while (pos >= step && n < mono.size) { pos -= step; mono[n++] = avg }
                        }
                    }
                }
            } ?: return null
            val envelope = builder?.build(decoded) ?: return null
            if (n < mono.size - MODEL_RATE) mono = mono.copyOf(n)
            val grid = modelBeats(mono, MODEL_RATE, startMs, model)?.let { bassChecked(it, envelope) }
            readStructure(TrackEnvelope(envelope.startMs, envelope.loudnessDb, envelope.lowDb, envelope.durationMs, grid, envelope.kDb, peakDb = envelope.peakDb), ChromaFrames(startMs, frames))
        } catch (_: OutOfMemoryError) {
            null
        }
    }
}

/** 2.8: each download's structure, one small file per song in Riff's own files, never backed up or sent anywhere. */
internal class SongStructureStore(private val dir: File, private val keep: Int = STRUCTURE_KEEP) {
    companion object {
        @Volatile private var instance: SongStructureStore? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: SongStructureStore(File(context.applicationContext.noBackupFilesDir, "automix-structure")).also { instance = it }
        }
    }

    private fun file(mediaId: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest("$mediaId:song".toByteArray(Charsets.UTF_8))
        return File(dir, digest.joinToString("") { "%02x".format(it) } + ".song")
    }

    fun read(mediaId: String): SongStructure? {
        val f = file(mediaId)
        val bytes = try { f.readBytes() } catch (_: IOException) { return null }
        val song = decodeStructure(bytes, mediaId) ?: run { f.delete(); return null }
        f.setLastModified(System.currentTimeMillis())
        return song
    }

    @Synchronized fun write(mediaId: String, song: SongStructure) {
        try {
            dir.mkdirs()
            val f = file(mediaId)
            val part = File(dir, f.name + ".part")
            part.writeBytes(encodeStructure(song, mediaId))
            if (!part.renameTo(f)) { f.delete(); if (!part.renameTo(f)) part.delete() }
            val files = dir.listFiles { x -> x.name.endsWith(".song") } ?: return
            if (files.size > keep) files.sortedBy { it.lastModified() }.take(files.size - keep).forEach { it.delete() }
        } catch (_: IOException) { } // Not kept: read again on the job's next run.
    }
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

/** Null for another version, another song (a hash clash) or a file cut short. */
internal fun decodeStructure(bytes: ByteArray, mediaId: String): SongStructure? = try {
    DataInputStream(ByteArrayInputStream(bytes)).use { input ->
        if (input.readInt() != STRUCTURE_MAGIC || input.readInt() != STRUCTURE_VERSION || input.readUTF() != "$mediaId:song") return null
        val duration = input.readLong(); val bpm = input.readDouble()
        fun lines() = input.readInt().takeIf { it in 0..10_000 }?.let { n -> LongArray(n) { input.readInt().toLong() } }
        val phrase = lines() ?: return null; val long = lines() ?: return null
        val cues = input.readInt().takeIf { it in 0..CUE_COUNT }?.let { n -> List(n) { SongCue(input.readInt().toLong(), input.readFloat(), input.readFloat()) } } ?: return null
        fun at() = if (input.readBoolean()) input.readInt().toLong() else null
        val outro = at(); val entry = at()
        SongStructure(duration, bpm, phrase, long, cues, outro, entry)
    }
} catch (_: IOException) { null }

/** 2.8: how far [atMs] is from the nearest of [cues], for the set evaluation. */
internal fun nearestCueMs(cues: List<SongCue>, atMs: Long): Long? = cues.minOfOrNull { abs(it.atMs - atMs) }
