package com.musicglass.desktop.automix

import java.io.File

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
