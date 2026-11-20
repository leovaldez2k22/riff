package com.musicglass.desktop.automix

import com.musicglass.desktop.*
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * A song's shape for the full player's record (owner, 19 November, picks 6 and 8): its loudness second by second, its
 * tempo when the beat is clear, and where the energy clearly changes, with a guessed name for each part. Measured once
 * per song, silently, after the whole song has loaded; nothing here changes the sound.
 */
internal data class SongShape(val durationMs: Long, val bpm: Double?, val loudnessDb: FloatArray, val sections: List<SongSection>) {
    /** Each second's loudness from 0 (the song's quiet parts) to 1 (its loudest). */
    fun loudnessShare(): FloatArray {
        if (loudnessDb.isEmpty()) return loudnessDb
        val sorted = loudnessDb.sorted()
        val floor = sorted[(sorted.size * .1f).toInt().coerceAtMost(sorted.lastIndex)]
        val top = sorted.last()
        val span = (top - floor).coerceAtLeast(1f)
        return FloatArray(loudnessDb.size) { ((loudnessDb[it] - floor) / span).coerceIn(0f, 1f) }
    }
    override fun equals(other: Any?) = other is SongShape && durationMs == other.durationMs && bpm == other.bpm &&
        loudnessDb.contentEquals(other.loudnessDb) && sections == other.sections
    override fun hashCode() = (durationMs.hashCode() * 31 + loudnessDb.contentHashCode()) * 31 + sections.hashCode()
}

internal data class SongSection(val startMs: Long, val name: String)

internal const val SHAPE_BIN_MS = 1_000L
/** Two seconds of each side are averaged; a part must last this long; a change must be this many dB. */
private const val SHAPE_SMOOTH = 2
private const val SHAPE_WINDOW = 8
private const val SHAPE_MIN_SECTION_MS = 12_000L
private const val SHAPE_EDGE_MS = 6_000L
private const val SHAPE_CHANGE_DB = 2.5f
private const val SHAPE_MAX_SECTIONS = 12
private const val SHAPE_LOUD_DB = .75f
private const val SHAPE_QUIET_DB = 1.5f
private const val SHAPE_SHORT_EDGE_MS = 25_000L

/**
 * Splits a song where its smoothed loudness steps up or down by [SHAPE_CHANGE_DB] or more, and names the parts by a best
 * guess from their place and loudness: a quiet or short opening is the Intro, a quiet or short ending the Outro, louder
 * parts are the Chorus, the quietest part late in the song the Bridge, and the rest Verses.
 */
internal fun songSections(loudnessDb: FloatArray, durationMs: Long): List<SongSection> {
    val n = loudnessDb.size
    if (n == 0 || durationMs <= 0) return emptyList()
    val smooth = FloatArray(n) { i ->
        var sum = 0f; var count = 0
        for (j in (i - SHAPE_SMOOTH).coerceAtLeast(0)..(i + SHAPE_SMOOTH).coerceAtMost(n - 1)) { sum += loudnessDb[j]; count++ }
        sum / count
    }
    fun mean(from: Int, to: Int): Float { var s = 0f; for (j in from until to) s += smooth[j]; return s / (to - from).coerceAtLeast(1) }
    val novelty = FloatArray(n) { i ->
        if (i < SHAPE_WINDOW || i + SHAPE_WINDOW > n) 0f else abs(mean(i, i + SHAPE_WINDOW) - mean(i - SHAPE_WINDOW, i))
    }
    val candidates = (0 until n).filter { i ->
        novelty[i] >= SHAPE_CHANGE_DB && (maxOf(0, i - 6)..minOf(n - 1, i + 6)).all { novelty[it] <= novelty[i] }
    }.sortedByDescending { novelty[it] }
    val bounds = mutableListOf<Long>()
    for (i in candidates) {
        val at = i * SHAPE_BIN_MS
        if (at < SHAPE_EDGE_MS || at > durationMs - SHAPE_EDGE_MS) continue
        if (at < SHAPE_MIN_SECTION_MS / 2 || durationMs - at < SHAPE_MIN_SECTION_MS / 2) continue
        if (bounds.any { abs(it - at) < SHAPE_MIN_SECTION_MS }) continue
        bounds += at
        if (bounds.size >= SHAPE_MAX_SECTIONS - 1) break
    }
    val starts = listOf(0L) + bounds.sorted()
    if (starts.size < 2) return listOf(SongSection(0, "Song"))
    val ends = starts.drop(1) + durationMs
    val levels = starts.indices.map { k ->
        val from = (starts[k] / SHAPE_BIN_MS).toInt().coerceIn(0, n - 1)
        val to = (ends[k] / SHAPE_BIN_MS).toInt().coerceIn(from + 1, n)
        var s = 0f; for (j in from until to) s += loudnessDb[j]; s / (to - from)
    }
    val lengths = starts.indices.map { ends[it] - starts[it] }
    val average = starts.indices.sumOf { levels[it].toDouble() * lengths[it] }.toFloat() / durationMs
    val names = MutableList(starts.size) { k -> if (levels[k] >= average + SHAPE_LOUD_DB) "Chorus" else "Verse" }
    val last = starts.lastIndex
    if (starts.size >= 3) {
        if (levels[0] < average - SHAPE_QUIET_DB || lengths[0] < SHAPE_SHORT_EDGE_MS && levels[0] < average) names[0] = "Intro"
        if (levels[last] < average - SHAPE_QUIET_DB || lengths[last] < SHAPE_SHORT_EDGE_MS && levels[last] < average) names[last] = "Outro"
        val firstChorus = names.indexOf("Chorus")
        val bridge = (1 until last).filter { k ->
            firstChorus in 0 until k && names[k] == "Verse" && starts[k] >= durationMs * .5 && starts[k] <= durationMs * .85 &&
                levels[k] < average - 1f
        }.minByOrNull { levels[it] }
        if (bridge != null) names[bridge] = "Bridge"
    }
    return starts.indices.map { SongSection(starts[it], names[it]) }
}

/**
 * The tempo the record spins to: one turn every two bars of four beats, held between 10 and 22 rpm; 15 when unknown.
 * Owner, 20 November: a bar a turn (33 rpm at 130 bpm) spun too fast to watch.
 */
internal fun turntableRpm(bpm: Double?): Float =
    if (bpm == null || !bpm.isFinite() || bpm <= 0) 15f else (bpm / 8.0).toFloat().coerceIn(10f, 22f)

/** The shape file's name for an engine source, or null for sources it does not keep (web addresses). */
internal fun songShapeKey(source: String): String? {
    if (source.startsWith("riff-music:")) return runCatching { accountAudioTicket(source)?.second }.getOrNull()?.let { "yt-$it" }
    if (source.startsWith("youtube:")) return source.removePrefix("youtube:").takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }?.let { "yt-$it" }
    if (source.startsWith("http:") || source.startsWith("https:") || source.startsWith("yt:")) return null
    val file = runCatching { (if (source.startsWith("file:")) File(java.net.URI(source)) else File(source)).canonicalFile }.getOrNull() ?: return null
    if (!file.isAbsolute) return null
    val digest = MessageDigest.getInstance("SHA-256").digest(file.path.lowercase().toByteArray(Charsets.UTF_8))
    return "file-" + digest.take(12).joinToString("") { "%02x".format(it) }
}

/** One small text file per song under the data folder's `song-shapes`. */
internal class SongShapeStore(private val directory: File) {
    fun file(key: String) = File(directory, "$key.txt")
    fun read(key: String): SongShape? = runCatching {
        val f = file(key); if (!f.isFile || f.length() > 262_144) return null
        val lines = f.readLines(Charsets.UTF_8)
        if (lines.firstOrNull() != HEADER) return null
        fun field(name: String) = lines.firstOrNull { it.startsWith("$name ") }?.removePrefix("$name ")
        val duration = field("duration")?.toLong() ?: return null
        val bpm = field("bpm")?.takeIf { it != "-" }?.toDouble()
        val loudness = field("loudness")?.takeIf { it.isNotBlank() }?.split(',')?.map { it.toInt() / 10f }?.toFloatArray() ?: FloatArray(0)
        val sections = lines.filter { it.startsWith("section ") }.map {
            val parts = it.split(' ', limit = 3); SongSection(parts[1].toLong(), parts[2])
        }
        require(duration in 1..14_400_000 && loudness.size <= 14_400 && sections.size <= SHAPE_MAX_SECTIONS)
        SongShape(duration, bpm, loudness, sections)
    }.getOrNull()
    fun write(key: String, shape: SongShape) {
        check(directory.mkdirs() || directory.isDirectory)
        val text = buildString {
            appendLine(HEADER)
            appendLine("duration ${shape.durationMs}")
            appendLine("bpm ${shape.bpm?.let { "%.2f".format(java.util.Locale.ROOT, it) } ?: "-"}")
            appendLine("loudness " + shape.loudnessDb.joinToString(",") { (it * 10).roundToInt().toString() })
            shape.sections.forEach { appendLine("section ${it.startMs} ${it.name}") }
        }
        val temp = File(directory, "$key.${System.nanoTime()}.tmp")
        temp.writeText(text, Charsets.UTF_8)
        java.nio.file.Files.move(temp.toPath(), file(key).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            java.nio.file.StandardCopyOption.ATOMIC_MOVE)
    }
    private companion object { const val HEADER = "riff-song-shape 1" }
}

/** Decodes a whole song once: each second's loudness, and the tempo from the same window the DJ analysis uses. */
internal fun measureSongShape(decoder: PcmDecoder, current: () -> Unit = {}): SongShape {
    val duration = decoder.durationMs
    require(duration in 1..14_400_000) { "SHAPE_DURATION" }
    val tempoFrom = (duration * DJ_WINDOW_AT).toLong() * 48
    val tempoTo = tempoFrom + minOf(DJ_WINDOW_MS, duration) * 48
    val onsets = OnsetBuilder(48000, 2, tempoFrom / 48)
    val bins = ArrayList<Float>(); var square = 0.0; var inBin = 0L
    val binFrames = SHAPE_BIN_MS * 48
    val block = FloatArray(8192); val shorts = ShortArray(8192); var frames = 0L
    while (true) {
        current()
        val count = decoder.read(block, 4096); if (count == 0) break
        var tempoCount = 0
        for (f in 0 until count) {
            val l = block[f * 2]; val r = block[f * 2 + 1]
            check(l.isFinite() && r.isFinite()) { "SHAPE_INVALID_PCM" }
            square += (l * l + r * r) / 2.0; inBin++
            if (inBin == binFrames) { bins += decibels(square / inBin); square = 0.0; inBin = 0 }
            val at = frames + f
            if (at in tempoFrom until tempoTo) {
                shorts[tempoCount * 2] = (l * 32768f).roundToInt().coerceIn(-32768, 32767).toShort()
                shorts[tempoCount * 2 + 1] = (r * 32768f).roundToInt().coerceIn(-32768, 32767).toShort()
                tempoCount++
            }
        }
        if (tempoCount > 0) onsets.add(shorts, tempoCount * 2)
        frames += count
    }
    if (inBin >= binFrames / 2) bins += decibels(square / inBin)
    check(frames > 0) { "SHAPE_EMPTY" }
    val loudness = bins.toFloatArray()
    val bpm = runCatching { onsets.beats() }.getOrNull()?.takeIf { it.confidence >= BEAT_CONFIDENCE && it.bpm.isFinite() }?.bpm
    return SongShape(duration, bpm, loudness, songSections(loudness, duration))
}

private fun decibels(meanSquare: Double): Float = if (meanSquare <= 1e-9) -90f else (10 * log10(meanSquare)).toFloat().coerceAtLeast(-90f)

/**
 * The worker's background recorder: it waits for each opened song to finish loading, then measures its shape once, at
 * the lowest priority, one song at a time. Local files are measured straight away; web streams after their last block
 * is cached. A song that is skipped before it loads is left for next time.
 */
internal class SongShapeRecorder(directory: File, private val pollMs: Long = 3_000, private val waitMs: Long = 30 * 60_000,
    private val open: (String) -> PcmDecoder = { FfmpegPcmDecoder(it) }) : AutoCloseable {
    private val store = SongShapeStore(directory)
    private val scratch = File(directory, "input")
    private val executor = ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(8),
        { r -> Thread(r, "RiffSongShape").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }, ThreadPoolExecutor.DiscardOldestPolicy())
    private val pending = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile private var closed = false

    fun watch(deck: BufferedAudioDeck, source: String) {
        if (closed) return
        val key = songShapeKey(source) ?: return
        if (store.file(key).isFile || !pending.add(key)) return
        executor.execute {
            try { record(deck, source, key) } catch (_: InterruptedException) { Thread.currentThread().interrupt() } catch (_: Exception) {}
            finally { pending.remove(key) }
        }
    }

    private fun record(deck: BufferedAudioDeck, source: String, key: String) {
        val local = djLocalPath(source)
        if (local != null) { open(local.path).use { store.write(key, measureSongShape(it) { live() }) }; return }
        check(scratch.mkdirs() || scratch.isDirectory)
        val deadline = System.nanoTime() + waitMs * 1_000_000
        while (true) {
            live()
            if (deck.isTerminated || System.nanoTime() > deadline) return
            val lease = deck.analysisInput(File(scratch, "analysis-input-${java.util.UUID.randomUUID()}.media"))
            if (lease != null) {
                lease.use { open(it.file.path).use { decoder -> store.write(key, measureSongShape(decoder) { live() }) } }
                return
            }
            Thread.sleep(pollMs)
        }
    }

    private fun live() { if (closed || Thread.currentThread().isInterrupted) throw InterruptedException("Song shape stopped") }

    override fun close() {
        closed = true; executor.shutdownNow(); executor.awaitTermination(5, TimeUnit.SECONDS)
        scratch.listFiles()?.forEach { if (it.name.startsWith("analysis-input-")) it.delete() }
    }
}

private fun djLocalPath(source: String): File? {
    if (source.startsWith("youtube:") || source.startsWith("riff-music:") || source.startsWith("http:") || source.startsWith("https:")) return null
    return runCatching { (if (source.startsWith("file:")) File(java.net.URI(source)) else File(source)).canonicalFile.takeIf { it.isFile } }.getOrNull()
}
