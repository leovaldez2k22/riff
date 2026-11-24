package com.musicglass.desktop.automix

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.musicglass.desktop.FfmpegPcmDecoder
import com.musicglass.desktop.PcmDecoderFactory
import com.musicglass.desktop.SongItem
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * PLAN.md Task 15.16 (Riff+ feature 3): "Sounds like this" and mood/energy tags on desktop,
 * matching phone `SimilarSongs.kt` + `YamnetAudioModel.kt` using Google Research YAMNet int8
 * (`models/yamnet-int8.onnx`, 4.75 MiB, Apache 2.0) in ONNX Runtime, with [AcousticFeatureEmbedding]
 * as the zero-cost fallback when raw audio is unavailable.
 */
internal const val YAMNET_MODEL_RESOURCE = "models/yamnet-int8.onnx"
internal const val YAMNET_SAMPLE_RATE = 16_000

internal data class SongAudioProfile(
    val mediaId: String,
    val vector: FloatArray,
    val energy: Float,
    val moodTags: Set<String>,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SongAudioProfile) return false
        return mediaId == other.mediaId && energy == other.energy && moodTags == other.moodTags && vector.contentEquals(other.vector)
    }

    override fun hashCode(): Int {
        var r = mediaId.hashCode()
        r = 31 * r + vector.contentHashCode()
        r = 31 * r + energy.hashCode()
        r = 31 * r + moodTags.hashCode()
        return r
    }
}

internal fun normalizeEmbedding(v: FloatArray): FloatArray {
    var sumSq = 0.0
    for (x in v) sumSq += x * x
    val norm = sqrt(sumSq).toFloat()
    if (norm < 1e-6f) return FloatArray(v.size)
    return FloatArray(v.size) { v[it] / norm }
}

internal fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
    val n = minOf(a.size, b.size)
    if (n == 0) return 0f
    var dot = 0.0; var na = 0.0; var nb = 0.0
    for (i in 0 until n) {
        dot += a[i] * b[i]
        na += a[i] * a[i]
        nb += b[i] * b[i]
    }
    val denom = sqrt(na * nb)
    return if (denom < 1e-9) 0f else (dot / denom).toFloat()
}

internal fun deriveMoodTags(bpm: Double, loudnessDb: Double, energy: Float, major: Boolean?): Set<String> = buildSet {
    when {
        energy <= 0.38f || (bpm <= 88.0 && loudnessDb <= -14.0) -> {
            add("calm"); add("chill")
            if (energy <= 0.34f && bpm <= 84.0) add("sleep")
        }
        energy >= 0.70f || (bpm >= 124.0 && loudnessDb >= -9.5) -> {
            add("energetic")
            if (bpm >= 120.0) add("workout")
            if (major != false) add("upbeat")
        }
        else -> {
            add("steady")
            if (major == true && bpm >= 100.0) add("upbeat")
            if (major == false && energy < 0.55f) add("mellow")
        }
    }
    if (major == false) add("moody")
    if (major == true && energy >= 0.50f) add("bright")
}

internal object AcousticFeatureEmbedding {
    fun embed(
        mediaId: String,
        bpm: Double?,
        keyNumber: Int?,
        major: Boolean?,
        loudnessDb: Double?,
        structure: SongStructure?,
    ): SongAudioProfile {
        val rawBpm = (bpm ?: structure?.bpm)?.takeIf { it in 35.0..240.0 } ?: 105.0
        val normBpm = ((rawBpm - 60.0) / 100.0).coerceIn(0.0, 1.5).toFloat()
        val lufs = (loudnessDb ?: -12.0).coerceIn(-30.0, -2.0)
        val normLoud = ((lufs + 26.0) / 20.0).coerceIn(0.0, 1.2).toFloat()
        val cueContrast = structure?.cues?.map { abs(it.changeDb) }?.average()?.takeIf { !it.isNaN() }?.div(12.0)?.coerceIn(0.0, 1.0)?.toFloat() ?: 0.35f
        val phraseDensity = if (structure != null && structure.durationMs > 0L) {
            (structure.phraseLinesMs.size.toFloat() / (structure.durationMs / 30_000f).coerceAtLeast(1f)).coerceIn(0f, 2f) * 0.5f
        } else 0.5f
        val keyAngle = ((keyNumber ?: 0) % 12) * (2.0 * PI / 12.0)
        val isMaj = if (major == false) 0f else 1f
        val energy = (0.45f * normLoud.coerceIn(0f, 1f) + 0.40f * normBpm.coerceIn(0f, 1f) + 0.15f * cueContrast).coerceIn(0f, 1f)

        val raw = floatArrayOf(
            normBpm,
            normLoud,
            energy,
            1f - energy,
            cueContrast,
            phraseDensity,
            cos(keyAngle).toFloat() * 0.5f,
            sin(keyAngle).toFloat() * 0.5f,
            isMaj * 0.6f,
            (1f - isMaj) * 0.6f,
            if (rawBpm <= 92.0) 0.8f else 0.1f,
            if (rawBpm >= 122.0) 0.8f else 0.1f,
        )
        return SongAudioProfile(mediaId, normalizeEmbedding(raw), energy, deriveMoodTags(rawBpm, lufs, energy, major))
    }
}

internal data class YamnetOutput(val embedding: FloatArray, val scores: FloatArray)

/** Maps YAMNet's 521 AudioSet class probabilities into mood/energy/style tags (exact phone indices). */
internal fun yamnetMoodTags(scores: FloatArray, acousticFallbackTags: Set<String> = emptySet()): Pair<Float, Set<String>> {
    if (scores.size < 280) return 0.5f to acousticFallbackTags
    fun maxOf(vararg ids: Int): Float = ids.maxOf { idx -> if (idx in scores.indices) scores[idx] else 0f }

    val calmScore = maxOf(241, 248, 266, 273, 138, 148, 232, 228)
    val energeticScore = maxOf(269, 240, 235, 236, 238, 242, 214, 215, 216, 212, 271, 274)
    val moodyScore = maxOf(272, 275, 276, 246, 222, 230)
    val energy = (energeticScore * 1.4f - calmScore * 0.9f + 0.5f).coerceIn(0f, 1f)

    val tags = buildSet {
        addAll(acousticFallbackTags)
        if (calmScore >= 0.08f || energy <= 0.35f) {
            add("calm"); add("chill")
            if (scores[266] >= 0.04f || scores[241] >= 0.08f || scores[248] >= 0.08f || energy <= 0.28f) add("sleep")
        }
        if (energeticScore >= 0.10f || energy >= 0.68f) {
            add("energetic")
            if (maxOf(269, 240, 235, 236, 238, 215, 216) >= 0.08f) add("workout")
            if (scores[271] >= 0.05f || scores[274] >= 0.05f) add("upbeat")
        }
        if (moodyScore >= 0.08f) add("moody")
        if (scores[272] >= 0.06f) add("sad")
        if (scores[138] >= 0.10f || scores[148] >= 0.12f) add("acoustic")
        if (maxOf(234, 235, 236, 238, 240, 242) >= 0.12f) add("electronic")
        if (maxOf(214, 215, 216) >= 0.12f) add("rock")
        if (scores[212] >= 0.12f) add("hiphop")
        if (scores[230] >= 0.12f) add("jazz")
        if (scores[232] >= 0.12f) add("classical")
    }
    return energy to tags
}

/** Runs `models/yamnet-int8.onnx` in desktop's bundled ONNX Runtime. */
internal class DesktopYamnetRunner(modelBytes: ByteArray) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession = env.createSession(
        modelBytes,
        OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) },
    )

    fun run(waveform16k: FloatArray): YamnetOutput? {
        if (waveform16k.size < YAMNET_SAMPLE_RATE / 2) return null
        val shape = longArrayOf(waveform16k.size.toLong())
        OnnxTensor.createTensor(env, FloatBuffer.wrap(waveform16k), shape).use { input ->
            session.run(mapOf("waveform" to input), setOf("output_0", "output_1")).use { outputs ->
                val rawScores = outputs.get("output_0").orElse(null)?.value as? Array<*> ?: return null
                val rawEmb = outputs.get("output_1").orElse(null)?.value as? Array<*> ?: return null
                val meanScores = meanPool2d(rawScores) ?: return null
                val meanEmb = meanPool2d(rawEmb) ?: return null
                return YamnetOutput(normalizeEmbedding(meanEmb), meanScores)
            }
        }
    }

    override fun close() {
        runCatching { session.close() }
    }

    companion object {
        fun loadFromResources(): DesktopYamnetRunner? {
            val stream = DesktopYamnetRunner::class.java.classLoader?.getResourceAsStream(YAMNET_MODEL_RESOURCE) ?: return null
            val bytes = stream.use { it.readBytes() }
            return runCatching { DesktopYamnetRunner(bytes) }.getOrNull()
        }
    }
}

private fun meanPool2d(rows: Array<*>): FloatArray? {
    if (rows.isEmpty()) return null
    val first = rows[0] as? FloatArray ?: return null
    val dim = first.size
    if (dim == 0) return null
    val sum = DoubleArray(dim)
    var count = 0
    for (r in rows) {
        val f = r as? FloatArray ?: continue
        if (f.size != dim) continue
        for (i in 0 until dim) sum[i] += f[i].toDouble()
        count++
    }
    if (count == 0) return null
    return FloatArray(dim) { (sum[it] / count).toFloat() }
}

/** Downsamples 48 kHz stereo PCM decoded by [decoderFactory] into 16 kHz mono float PCM (3:1 decimation). */
internal fun decodeFileTo16kMono(
    file: File,
    maxSeconds: Int = 30,
    decoderFactory: PcmDecoderFactory = PcmDecoderFactory { FfmpegPcmDecoder(it) },
): FloatArray? = runCatching {
    decoderFactory.open(file.canonicalPath).use { pcm ->
        val durationMs = pcm.durationMs
        val windowMs = maxSeconds * 1_000L
        val startMs = if (durationMs > windowMs * 2) (durationMs * 0.25).toLong() else 0L
        if (startMs > 0L) pcm.seek(startMs * 48L)
        val out = FloatArray(maxSeconds * YAMNET_SAMPLE_RATE)
        var outCount = 0
        val block = FloatArray(4096 * 2)
        var stepAccum = 0
        while (outCount < out.size) {
            val frames = pcm.read(block, 4096)
            if (frames <= 0) break
            for (f in 0 until frames) {
                if (stepAccum == 0 && outCount < out.size) {
                    out[outCount++] = (0.5f * (block[f * 2] + block[f * 2 + 1])).coerceIn(-1f, 1f)
                }
                stepAccum = (stepAccum + 1) % 3
            }
        }
        if (outCount < YAMNET_SAMPLE_RATE / 2) null else out.copyOf(outCount)
    }
}.getOrNull()

/** Nearest-neighbour search over stored [profiles] by cosine similarity to [seedId] (seed excluded). */
internal fun findSimilarSongs(
    seedId: String,
    profiles: Collection<SongAudioProfile>,
    limit: Int = 25,
): List<Pair<SongAudioProfile, Float>> {
    val seed = profiles.firstOrNull { it.mediaId == seedId } ?: return emptyList()
    return profiles
        .asSequence()
        .filter { it.mediaId != seedId }
        .map { it to cosineSimilarity(seed.vector, it.vector) }
        .sortedByDescending { it.second }
        .take(limit)
        .toList()
}

/** Builds a "Sounds like this" queue from local/downloaded desktop songs with stored embeddings. */
internal fun buildSimilarSongQueue(
    seed: SongItem,
    candidates: List<SongItem>,
    store: SongEmbeddingStore,
    limit: Int = 25,
): List<SongItem> {
    val byId = candidates.filter { !it.isLive && !it.isEpisode }.associateBy { it.id }
    val profiles = store.all().filter { it.mediaId in byId || it.mediaId == seed.id }
    val neighbours = findSimilarSongs(seed.id, profiles, limit).mapNotNull { (p, _) -> byId[p.mediaId] }
    return if (neighbours.isEmpty()) emptyList() else listOf(seed) + neighbours
}

/** Persistent per-song profile store (`<desktopDir>/audio-tags`, same wire format as phone `AudioTagStore`). */
internal class SongEmbeddingStore(private val dir: File) {
    private fun fileFor(mediaId: String): File {
        val safe = mediaId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80)
        return File(dir, "$safe.tag")
    }

    @Synchronized
    fun write(profile: SongAudioProfile) {
        dir.mkdirs()
        val payload = buildString {
            appendLine(profile.mediaId)
            appendLine(profile.energy.toString())
            appendLine(profile.vector.joinToString(","))
            appendLine(profile.moodTags.sorted().joinToString(","))
        }
        val target = fileFor(profile.mediaId)
        val tmp = File(dir, "${target.name}.tmp")
        tmp.writeText(payload, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(payload, Charsets.UTF_8)
            tmp.delete()
        }
    }

    @Synchronized
    fun read(mediaId: String): SongAudioProfile? = parse(fileFor(mediaId))

    @Synchronized
    fun all(): List<SongAudioProfile> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".tag") }?.mapNotNull(::parse).orEmpty()

    private fun parse(file: File): SongAudioProfile? = runCatching {
        if (!file.isFile) return null
        val lines = file.readLines(Charsets.UTF_8)
        if (lines.size < 3) return null
        val id = lines[0].trim().ifEmpty { return null }
        val energy = lines[1].trim().toFloat()
        val vec = lines[2].split(",").filter { it.isNotBlank() }.map { it.toFloat() }.toFloatArray()
        val tags = lines.getOrNull(3).orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        SongAudioProfile(id, vec, energy, tags)
    }.getOrNull()
}
