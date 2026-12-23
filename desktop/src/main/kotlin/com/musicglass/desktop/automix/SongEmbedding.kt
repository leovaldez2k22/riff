package com.musicglass.desktop.automix

import com.musicglass.desktop.SongItem
import java.io.File
import kotlin.math.sqrt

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
