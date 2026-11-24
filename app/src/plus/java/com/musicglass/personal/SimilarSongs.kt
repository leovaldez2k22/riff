package com.musicglass.personal

import android.content.Context
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Phase 5 (Riff+, feature 3): "Sounds like this" and mood/energy tags.
 * Stores one compact (~2 KB) normalized embedding vector and derived mood tags per analysed song in
 * [AudioTagStore], computed during Automix 2.7's idle analysis pass.
 *
 * Open Decision #3 ("small ~5 MiB model or none"): defaults to [AcousticFeatureEmbedding] (0 MiB, derived from
 * tempo, key, loudness, and song structure) behind the pluggable [AudioEmbeddingProvider] seam so a 5 MiB ONNX
 * model (PANNs MobileNet MIT / YAMNet Apache 2.0) can be dropped in without changing callers or storage.
 */
internal data class AudioProfile(
    val mediaId: String,
    val vector: FloatArray,
    val energy: Float,
    val moodTags: Set<String>,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioProfile) return false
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

internal interface AudioEmbeddingProvider {
    val name: String
    fun embed(mediaId: String, bpm: Double?, keyNumber: Int?, major: Boolean?, loudnessDb: Double?, structure: SongStructure?): AudioProfile
}

/**
 * Default 0 MiB acoustic feature embedder: maps tempo (including half/double fold), Camelot/chroma key circle,
 * loudness, phrase density, and dynamic cue contrast into a unit-normalized 12-D vector plus mood/energy tags.
 */
internal object AcousticFeatureEmbedding : AudioEmbeddingProvider {
    override val name = "acoustic-v1"

    override fun embed(
        mediaId: String,
        bpm: Double?,
        keyNumber: Int?,
        major: Boolean?,
        loudnessDb: Double?,
        structure: SongStructure?,
    ): AudioProfile {
        val rawBpm = (bpm ?: structure?.bpm)?.takeIf { it in 35.0..240.0 } ?: 105.0
        val normBpm = ((rawBpm - 60.0) / 100.0).coerceIn(0.0, 1.5).toFloat()
        val lufs = (loudnessDb ?: -12.0).coerceIn(-30.0, -2.0)
        val normLoud = ((lufs + 26.0) / 20.0).coerceIn(0.0, 1.2).toFloat()
        val cueContrast = structure?.cues?.map { kotlin.math.abs(it.changeDb) }?.average()?.takeIf { !it.isNaN() }?.div(12.0)?.coerceIn(0.0, 1.0)?.toFloat() ?: 0.35f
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
        val unit = normalizeVector(raw)
        val tags = deriveMoodTags(rawBpm, lufs, energy, major)
        return AudioProfile(mediaId, unit, energy, tags)
    }
}

internal fun normalizeVector(v: FloatArray): FloatArray {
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

/** Derives mood & energy tags used by Sleep queue (Phase 2.3) and Automix DJ order. */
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

/** Nearest-neighbour search over stored [profiles] by cosine similarity to [seedId] (seed excluded). */
internal fun findSimilarSongs(seedId: String, profiles: Collection<AudioProfile>, limit: Int = 25): List<Pair<AudioProfile, Float>> {
    val seed = profiles.firstOrNull { it.mediaId == seedId } ?: return emptyList()
    return profiles
        .asSequence()
        .filter { it.mediaId != seedId }
        .map { it to cosineSimilarity(seed.vector, it.vector) }
        .sortedByDescending { it.second }
        .take(limit)
        .toList()
}

/** Persistent per-song profile store (~2 KB/song) under `filesDir/audio_tags`. */
internal class AudioTagStore(private val dir: File) {
    private fun fileFor(mediaId: String): File {
        val safe = mediaId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80)
        return File(dir, "$safe.tag")
    }

    @Synchronized fun write(profile: AudioProfile) {
        dir.mkdirs()
        val payload = buildString {
            appendLine(profile.mediaId)
            appendLine(profile.energy.toString())
            appendLine(profile.vector.joinToString(","))
            appendLine(profile.moodTags.sorted().joinToString(","))
        }
        val target = fileFor(profile.mediaId)
        val tmp = File(dir, "${target.name}.tmp")
        tmp.writeText(payload)
        if (!tmp.renameTo(target)) {
            target.writeText(payload)
            tmp.delete()
        }
    }

    @Synchronized fun read(mediaId: String): AudioProfile? = parse(fileFor(mediaId))

    @Synchronized fun all(): List<AudioProfile> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".tag") }?.mapNotNull(::parse).orEmpty()

    private fun parse(file: File): AudioProfile? = runCatching {
        if (!file.isFile) return null
        val lines = file.readLines()
        if (lines.size < 3) return null
        val id = lines[0].trim().ifEmpty { return null }
        val energy = lines[1].trim().toFloat()
        val vec = lines[2].split(",").filter { it.isNotBlank() }.map { it.toFloat() }.toFloatArray()
        val tags = lines.getOrNull(3).orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        AudioProfile(id, vec, energy, tags)
    }.getOrNull()

    companion object {
        @Volatile private var instance: AudioTagStore? = null
        fun get(context: Context): AudioTagStore = instance ?: synchronized(this) {
            instance ?: AudioTagStore(File(context.applicationContext.filesDir, "audio_tags")).also { instance = it }
        }
    }
}

/** Builds a "Sounds like this" queue on the phone from downloaded songs with stored audio profiles. */
internal fun buildSimilarSongQueue(context: Context, seed: ProviderTrack, limit: Int = 25): List<ProviderTrack> {
    val store = OfflineMusicStore.get(context)
    val tags = AudioTagStore.get(context)
    val seedId = "yt:${seed.videoId}"
    val byId = store.rows(store.currentScope)
        .filter { it.status == DownloadState.Complete && !it.track.isLive }
        .associateBy { "yt:${it.track.videoId}" }
    val profiles = tags.all().filter { it.mediaId in byId || it.mediaId == seedId }
    val neighbours = findSimilarSongs(seedId, profiles, limit).mapNotNull { (p, _) -> byId[p.mediaId]?.track }
    return if (neighbours.isEmpty()) emptyList() else listOf(seed) + neighbours
}
