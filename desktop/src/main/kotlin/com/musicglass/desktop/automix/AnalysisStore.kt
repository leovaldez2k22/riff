package com.musicglass.desktop.automix

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

/**
 * Automix (engine report, stage A + 0.40.0 overhaul): each song's analysed end and start, kept in Riff's desktop data
 * directory so a song is analysed once. Versions 5 (light) and 6 (model) match Android 0.40.0's binary format.
 */
internal const val ANALYSIS_VERSION = 5
/** Automix plan 2.1: the key suffix of a head read from part of a stream, kept in memory only. */
internal const val PARTIAL_KEY_SUFFIX = ":partial"
internal const val ANALYSIS_VERSION_MODEL = 6
internal const val ANALYSIS_KEEP = 3_000

internal class AnalysisStore(
    private val dir: File,
    private val keep: Int = ANALYSIS_KEEP,
    private val version: Int = ANALYSIS_VERSION,
    private val keys: Boolean = false,
) {
    private fun file(key: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest(key.toByteArray(Charsets.UTF_8))
        return File(dir, digest.joinToString("") { "%02x".format(it) } + ".env")
    }

    fun read(key: String, beatModel: Boolean = true): TrackEnvelope? {
        val f = file(key)
        if (f.length() > 131072) return null
        val bytes = try { f.readBytes() } catch (_: IOException) { return null }
        val light = { decodeEnvelope(bytes, key, ANALYSIS_VERSION, keys) }
        val learned = { decodeEnvelope(bytes, key, ANALYSIS_VERSION_MODEL, keys) }
        val envelope = decodeEnvelope(bytes, key, version, keys) ?:
            (if (!beatModel && version == ANALYSIS_VERSION) learned()?.let {
                TrackEnvelope(it.startMs, it.loudnessDb, it.lowDb, it.durationMs, kDb = it.kDb, key = it.key, vocalDb = it.vocalDb, peakDb = it.peakDb)
            } else null) ?:
            (if (beatModel) null else light()) ?: run {
                if (decodeEnvelope(bytes, key, ANALYSIS_VERSION) == null && decodeEnvelope(bytes, key, ANALYSIS_VERSION_MODEL) == null) f.delete()
                return null
            }
        f.setLastModified(System.currentTimeMillis())
        return envelope
    }

    /** [beatModel]: [envelope]'s beats are the model's. Keys ending [PARTIAL_KEY_SUFFIX] are never persisted (2.1). */
    @Synchronized fun write(key: String, envelope: TrackEnvelope, beatModel: Boolean = true, current: () -> Unit = {}) {
        if (key.endsWith(PARTIAL_KEY_SUFFIX)) return
        synchronized(dir.canonicalPath.intern()) {
            try {
                dir.mkdirs()
                java.nio.channels.FileChannel.open(
                    File(dir, "analysis.lock").toPath(),
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.WRITE,
                ).use { lockFile ->
                    lockFile.lock().use {
                        current()
                        val f = file(key)
                        if (!beatModel && f.isFile && f.length() <= 131072 && decodeEnvelope(f.readBytes(), key, ANALYSIS_VERSION_MODEL, keys) != null) return
                        val part = File(dir, f.name + "." + java.util.UUID.randomUUID() + ".part")
                        try {
                            val encoded = encodeEnvelope(envelope, key, if (beatModel) version else ANALYSIS_VERSION, keys)
                            require(encoded.size <= 131072)
                            java.nio.channels.FileChannel.open(
                                part.toPath(),
                                java.nio.file.StandardOpenOption.CREATE_NEW,
                                java.nio.file.StandardOpenOption.WRITE,
                            ).use { channel ->
                                val bytes = java.nio.ByteBuffer.wrap(encoded)
                                while (bytes.hasRemaining()) { current(); channel.write(bytes) }
                                channel.force(true)
                            }
                            current()
                            java.nio.file.Files.move(
                                part.toPath(),
                                f.toPath(),
                                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                            )
                            prune()
                        } finally {
                            java.nio.file.Files.deleteIfExists(part.toPath())
                        }
                    }
                }
            } catch (_: IOException) {}
        }
    }

    private fun prune() {
        val files = dir.listFiles { f -> f.name.endsWith(".env") } ?: return
        if (files.size <= keep) return
        files.sortedBy { it.lastModified() }.take(files.size - keep).forEach { it.delete() }
    }

    fun clear() { dir.listFiles()?.forEach { it.delete() } }
}

private const val MAGIC = 0x52414E31 // "RAN1"

internal fun encodeEnvelope(e: TrackEnvelope, key: String, version: Int = ANALYSIS_VERSION, keys: Boolean = false): ByteArray = ByteArrayOutputStream().also { bytes ->
    DataOutputStream(bytes).use { out ->
        out.writeInt(MAGIC); out.writeInt(version); out.writeUTF(key)
        out.writeLong(e.startMs); out.writeLong(e.durationMs)
        out.writeInt(e.loudnessDb.size); e.loudnessDb.forEach(out::writeFloat); e.lowDb.forEach(out::writeFloat)
        val beats = e.beats
        out.writeBoolean(beats != null)
        if (beats != null) {
            out.writeDouble(beats.bpm); out.writeFloat(beats.confidence); out.writeFloat(beats.downbeatConfidence)
            out.writeInt(beats.beatsMs.size); beats.beatsMs.forEach(out::writeLong)
            out.writeInt(beats.downbeatsMs.size); beats.downbeatsMs.forEach(out::writeLong)
        }
        val k = e.kDb?.takeIf { it.size == e.loudnessDb.size }
        out.writeBoolean(k != null); k?.forEach(out::writeFloat)
        val p = e.peakDb?.takeIf { it.size == e.loudnessDb.size }
        out.writeBoolean(p != null); p?.forEach { out.writeByte(Math.round((it + 120f) * 2).coerceIn(0, 255)) }
        if (keys) e.key.let { g ->
            out.writeByte(if (g == null) 0 else 1)
            if (g != null) { out.writeByte(g.tonic); out.writeBoolean(g.minor); out.writeFloat(g.sureness) }
            val v = e.vocalDb?.takeIf { it.size == e.loudnessDb.size }
            out.writeByte(if (v == null) 0 else 1)
            v?.forEach { out.writeByte(Math.round((it + 120f) * 2).coerceIn(0, 255)) }
        }
    }
}.toByteArray()

internal fun decodeEnvelope(bytes: ByteArray, key: String, version: Int = ANALYSIS_VERSION, keys: Boolean = false): TrackEnvelope? = try {
    if (bytes.size > 131072) return null
    DataInputStream(ByteArrayInputStream(bytes)).use { input ->
        if (input.readInt() != MAGIC || input.readInt() != version || input.readUTF() != key) return null
        val start = input.readLong(); val duration = input.readLong()
        val n = input.readInt().takeIf { it in 0..100_000 } ?: return null
        val loudness = FloatArray(n) { input.readFloat() }; val low = FloatArray(n) { input.readFloat() }
        val beats = if (input.readBoolean()) {
            val bpm = input.readDouble(); val confidence = input.readFloat(); val downbeat = input.readFloat()
            val b = input.readInt().takeIf { it in 0..10_000 } ?: return null
            val beatsMs = LongArray(b) { input.readLong() }
            val d = input.readInt().takeIf { it in 0..10_000 } ?: return null
            BeatGrid(bpm, beatsMs, LongArray(d) { input.readLong() }, confidence, downbeat)
        } else null
        val k = if (input.readBoolean()) FloatArray(n) { input.readFloat() } else null
        val peak = if (input.readBoolean()) FloatArray(n) { input.readUnsignedByte() / 2f - 120f } else null
        val keyTag = input.read()
        val musicalKey: KeyGuess?
        val vocal: FloatArray?
        if (keyTag == -1) {
            if (keys) return null
            musicalKey = null
            vocal = null
        } else {
            musicalKey = when (keyTag) {
                1 -> KeyGuess(input.readByte().toInt().takeIf { it in 0..11 } ?: return null, input.readBoolean(), input.readFloat())
                0 -> null
                else -> return null
            }
            vocal = when (input.read()) {
                1 -> FloatArray(n) { input.readUnsignedByte() / 2f - 120f }
                0 -> null
                else -> return null
            }
        }
        if (input.available() != 0 || start < 0 || duration <= 0 || start > duration || loudness.any { !it.isFinite() } || low.any { !it.isFinite() }) return null
        if (k != null && k.any { !it.isFinite() }) return null
        if (musicalKey != null && !musicalKey.sureness.isFinite()) return null
        if (beats != null && (!beats.bpm.isFinite() || beats.bpm !in 20.0..400.0 || !beats.confidence.isFinite() || beats.confidence !in 0f..1f || !beats.downbeatConfidence.isFinite() || beats.downbeatConfidence !in 0f..1f || beats.beatsMs.any { it < start || it > duration } || beats.downbeatsMs.any { it < start || it > duration })) return null
        fun ordered(values: LongArray): Boolean { for (i in 1 until values.size) if (values[i] <= values[i - 1]) return false; return true }
        if (beats != null && (!ordered(beats.beatsMs) || !ordered(beats.downbeatsMs))) return null
        TrackEnvelope(start, loudness, low, duration, beats, k, musicalKey, vocal, peak)
    }
} catch (_: IOException) { null }

internal const val DJ_WINDOW_MS = 30_000L
internal const val DJ_WINDOW_AT = .4
internal const val DJ_KEEP = 3_000
internal const val DJ_ANALYSIS_VERSION = 1

internal data class DjRecord(
    val bpm: Double?,
    val bpmConfidence: Float,
    val key: MusicalKey?,
    val keyCorrelation: Double,
    val keyLead: Double,
    val atMs: Long,
    val tookMs: Long,
) {
    val facts: DjFacts get() = DjFacts(bpm, key)
}

internal class DjAnalysisStore(private val file: File, private val keep: Int = DJ_KEEP) {
    private var records: MutableMap<String, DjRecord>? = null

    @Synchronized private fun loaded(): MutableMap<String, DjRecord> = records ?: LinkedHashMap<String, DjRecord>().also { map ->
        try { file.forEachLine { line -> parse(line)?.let { (id, record) -> map[id] = record } } } catch (_: IOException) { }
        if (map.size > keep) map.entries.sortedBy { it.value.atMs }.take(map.size - keep).forEach { map.remove(it.key) }
        records = map
    }

    @Synchronized fun read(mediaId: String): DjRecord? = loaded()[mediaId]

    @Synchronized fun write(mediaId: String, record: DjRecord) {
        val map = loaded()
        map.remove(mediaId); map[mediaId] = record
        if (map.size > keep) map.entries.sortedBy { it.value.atMs }.take(map.size - keep).forEach { map.remove(it.key) }
        try {
            file.parentFile?.mkdirs()
            val part = File(file.parentFile, file.name + ".part")
            part.writeText(map.entries.joinToString("") { (id, r) -> line(id, r) + "\n" })
            java.nio.file.Files.move(part.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        } catch (_: IOException) { }
    }

    @Synchronized fun clear() { records = LinkedHashMap(); file.delete() }

    private fun line(id: String, r: DjRecord) = listOf(
        DJ_ANALYSIS_VERSION.toString(), id.replace('\t', ' '), r.bpm?.let { "%.2f".format(Locale.ROOT, it) }.orEmpty(),
        "%.3f".format(Locale.ROOT, r.bpmConfidence), r.key?.tonic?.toString().orEmpty(), r.key?.let { if (it.minor) "m" else "M" }.orEmpty(),
        "%.4f".format(Locale.ROOT, r.keyCorrelation), "%.4f".format(Locale.ROOT, r.keyLead), r.atMs.toString(), r.tookMs.toString(),
    ).joinToString("\t")

    private fun parse(line: String): Pair<String, DjRecord>? {
        val f = line.split('\t')
        if (f.size != 10 || f[0] != DJ_ANALYSIS_VERSION.toString() || f[1].isEmpty()) return null
        val tonic = f[4].toIntOrNull()
        val key = if (tonic != null && tonic in 0..11 && f[5] in setOf("m", "M")) MusicalKey(tonic, f[5] == "m") else null
        if (f[2].isNotEmpty() && f[2].toDoubleOrNull()?.let { it.isFinite() && it > 0 } != true) return null
        return f[1] to DjRecord(
            f[2].toDoubleOrNull(), f[3].toFloatOrNull() ?: return null, key, f[6].toDoubleOrNull() ?: return null,
            f[7].toDoubleOrNull() ?: return null, f[8].toLongOrNull() ?: return null, f[9].toLongOrNull() ?: return null,
        )
    }
}

/** DJ reuses confident beats without changing Smart/silence envelope readers or their LRU. */
internal fun cachedDjTempos(directory: File): Map<String, Double> = cachedSongMeasures(directory).mapNotNull { (sha, m) -> m.bpm?.let { sha to it } }.toMap()

/** What Automix has already worked out about a file's sound: its tempo when that is certain, and how loud its body is. */
internal data class SongMeasures(val bpm: Double?, val loudnessDb: Double?)

/** Every measured file by its SHA-256. The song's end says more than its start, so it wins for either value. */
internal fun cachedSongMeasures(directory: File): Map<String, SongMeasures> {
    val tempos = mutableMapOf<String, Pair<Int, Double>>()
    val levels = mutableMapOf<String, Pair<Int, Double>>()
    fun MutableMap<String, Pair<Int, Double>>.keep(sha: String, rank: Int, value: Double) {
        if (this[sha]?.first?.let { it <= rank } != true) this[sha] = rank to value
    }
    for (file in directory.listFiles { f -> f.name.endsWith(".env") }?.sortedByDescending { it.lastModified() }?.take(ANALYSIS_KEEP).orEmpty()) {
        if (file.length() > 131072) continue
        val bytes = try { file.readBytes() } catch (_: IOException) { continue }
        val key = try { DataInputStream(ByteArrayInputStream(bytes)).use { it.readInt(); it.readInt(); it.readUTF() } } catch (_: IOException) { continue }
        val rank = when { key.endsWith(":windows-f32-s16-v1:tail") -> 0; key.endsWith(":windows-f32-s16-v1:head") -> 1; else -> continue }
        val record = decodeEnvelope(bytes, key, ANALYSIS_VERSION_MODEL) ?: decodeEnvelope(bytes, key, ANALYSIS_VERSION) ?: continue
        val sha = key.substringBefore(':')
        record.beats?.takeIf { it.confidence >= BEAT_CONFIDENCE }?.let { tempos.keep(sha, rank, it.bpm) }
        record.bodyDb?.let { levels.keep(sha, rank, it.toDouble()) }
    }
    return (tempos.keys + levels.keys).associateWith { SongMeasures(tempos[it]?.second, levels[it]?.second) }
}
internal fun cachedDjTempo(directory: File, sha: String): Double? = cachedDjTempos(directory)[sha]
