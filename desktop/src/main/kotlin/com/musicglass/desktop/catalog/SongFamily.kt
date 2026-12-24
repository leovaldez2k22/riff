package com.musicglass.desktop

import com.musicglass.data.BackgroundPayloadCache
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

/*
 * Feature 56: what a song samples, which songs sample it, who first sang it and who covered it. MusicBrainz knows the
 * relations; YouTube Music has to have the song too, checked by name, artist and length, or it is not shown. Tried on
 * 20 songs on 25 December 2026: samples are rare but right, covers are many and most by unknown names, so the artists
 * with the most recordings of the song come first.
 */
internal data class FamilySong(val title: String, val artist: String, val lengthMs: Long = 0)
internal data class SongFamily(val samples: List<FamilySong> = emptyList(), val sampledBy: List<FamilySong> = emptyList(),
    val original: FamilySong? = null, val covers: List<FamilySong> = emptyList(), val coverCount: Int = 0) {
    val isEmpty get() = samples.isEmpty() && sampledBy.isEmpty() && original == null && covers.isEmpty()
}

private const val FAMILY_COVERS = 14
private const val FAMILY_SAMPLED_BY = 8
/** Two recordings further apart than this are another version. */
internal const val FAMILY_LENGTH_MS = 8_000L
private val MB_ID = Regex("[0-9a-f-]{36}")

internal fun familyNorm(text: String) = java.text.Normalizer.normalize(text.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFKD).replace(Regex("\\p{M}+"), "")
    .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
private fun firstArtist(value: String) = value.split(", ", " & ", " feat. ", " ft. ", " feat ", " x ", " with ").firstOrNull(String::isNotBlank)?.trim() ?: value
private fun JsonObject.word(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
private fun JsonObject.rows(key: String) = (this[key] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
private fun JsonObject.credits() = rows("artist-credit")
private fun JsonObject.creditLine() = credits().joinToString("") { it.word("name") + it.word("joinphrase") }.trim()
private fun JsonObject.lead() = (credits().firstOrNull()?.get("artist") as? JsonObject)?.word("name").orEmpty()
private fun JsonObject.marks() = (this["attributes"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
private fun JsonObject.song() = FamilySong(word("title"), creditLine(), word("length").toLongOrNull() ?: 0)

private fun mbAddress(path: String, vararg query: Pair<String, String>) = "https://musicbrainz.org/ws/2/$path?" +
    (query.toList() + ("fmt" to "json")).joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, Charsets.UTF_8) }
internal fun familySearch(title: String, artist: String): String {
    fun quoted(text: String) = "\"" + text.replace(Regex("[\"\\\\]"), " ").trim() + "\""
    return mbAddress("recording", "query" to "recording:${quoted(backgroundTitle(title))} AND artist:${quoted(firstArtist(artist))}", "limit" to "25")
}
/** The recordings that are this song in this length, the most released first. */
internal fun familyRecordings(search: String, title: String, artist: String, lengthMs: Long): List<String> =
    (Json.parseToJsonElement(search) as? JsonObject)?.rows("recordings").orEmpty().filter { r ->
        (r.word("score").toIntOrNull() ?: 0) >= 90 && familyNorm(r.word("title")) == familyNorm(backgroundTitle(title)) && r.word("id").matches(MB_ID) &&
            r.credits().any { familyNorm((it["artist"] as? JsonObject)?.word("name").orEmpty()) == familyNorm(firstArtist(artist)) } &&
            r.word("length").toLongOrNull()?.let { kotlin.math.abs(it - lengthMs) <= FAMILY_LENGTH_MS } == true
    }.sortedByDescending { it.rows("releases").size }.map { it.word("id") }

internal data class FamilyLinks(val samples: List<FamilySong>, val sampledBy: List<FamilySong>, val work: String?, val isCover: Boolean)
/** One recording's own relations. */
internal fun familyLinks(recording: String): FamilyLinks {
    val relations = (Json.parseToJsonElement(recording) as? JsonObject)?.rows("relations").orEmpty()
    fun sampled(way: String) = relations.filter { it.word("type") == "samples material" && it.word("direction") == way }
        .mapNotNull { (it["recording"] as? JsonObject)?.song() }.filter { it.title.isNotBlank() && it.artist.isNotBlank() }.distinctBy { familyNorm(it.title) + "|" + familyNorm(it.artist) }
    val work = relations.firstOrNull { it.word("type") == "performance" }
    return FamilyLinks(sampled("forward"), sampled("backward").take(FAMILY_SAMPLED_BY), (work?.get("work") as? JsonObject)?.word("id")?.takeIf(MB_ID::matches), "cover" in work?.marks().orEmpty())
}
/** Who else recorded the same work: the original, asked only for a cover, then the covers, once per artist. */
internal fun familyCovers(work: String, artist: String, isCover: Boolean): Triple<FamilySong?, List<FamilySong>, Int> {
    val mine = familyNorm(firstArtist(artist))
    val rows = (Json.parseToJsonElement(work) as? JsonObject)?.rows("relations").orEmpty().filter { it.word("type") == "performance" }
        .mapNotNull { rel -> (rel["recording"] as? JsonObject)?.takeIf { it.lead().isNotBlank() && !it.lead().startsWith("[") && it.word("title").isNotBlank() }?.let { rel.marks() to it } }
        .filter { (marks, _) -> marks.none { it == "karaoke" || it == "medley" || it == "partial" } }
    // A name is taken for the first singer only when it has clearly more own recordings than any other.
    val first = if (!isCover) null else rows.filter { (marks, r) -> "cover" !in marks && familyNorm(r.lead()) != mine }
        .groupBy { (_, r) -> familyNorm(r.lead()) }.values.sortedByDescending { it.size }.let { groups ->
            groups.firstOrNull()?.takeIf { it.size >= 2 && it.size >= 2 * (groups.getOrNull(1)?.size ?: 0) }
        }
    fun named(r: JsonObject) = !r.word("title").startsWith("[") // a hidden track is only "[untitled]" there
    val original = first?.let { group -> (group.filter { (marks, r) -> "live" !in marks && named(r) && r.word("length").isNotBlank() }.ifEmpty { group }).first().second.song() }
    val firstName = first?.first()?.second?.lead()?.let(::familyNorm)
    val covers = rows.filter { (marks, r) -> "cover" in marks && familyNorm(r.lead()) != mine && familyNorm(r.lead()) != firstName }.groupBy { (_, r) -> familyNorm(r.lead()) }.values
        .sortedByDescending { it.size }
    val songs = covers.map { group -> (group.firstOrNull { (marks, r) -> "live" !in marks && named(r) && r.word("length").isNotBlank() } ?: group.first()).second.song() }
    return Triple(original, songs.take(FAMILY_COVERS), covers.size)
}

/** The found song on YouTube Music, or null: the same name, the same artist, and within 8 seconds where the length is known. */
internal fun familyMatch(wanted: FamilySong, found: List<SongItem>): SongItem? {
    val name = familyNorm(backgroundTitle(wanted.title)); val artist = familyNorm(firstArtist(wanted.artist))
    if (name.isEmpty() || artist.isEmpty()) return null
    return found.firstOrNull { song ->
        !song.isEpisode && !song.isLive && familyNorm(backgroundTitle(song.title)) == name && " ${familyNorm(song.artist)} ".contains(" $artist ") &&
            (wanted.lengthMs <= 0 || song.durationMs <= 0 || kotlin.math.abs(wanted.lengthMs - song.durationMs) <= FAMILY_LENGTH_MS)
    }
}

/** Reads a song's relations; one answer is kept for 30 days. [read] waits its turn at MusicBrainz. */
internal class SongFamilies(directory: File, private val read: suspend (URI) -> String) {
    private val cache = BackgroundPayloadCache(directory)
    suspend fun find(title: String, artist: String, lengthMs: Long): SongFamily = withContext(Dispatchers.IO) {
        if (title.isBlank() || artist.isBlank() || lengthMs <= 0) return@withContext SongFamily()
        val key = "family\u0000${familyNorm(title)}\u0000${familyNorm(artist)}\u0000${lengthMs / 1000}"
        cache.get(key)?.let { kept -> decode(kept)?.let { return@withContext it } }
        // The relations hang on one recording of several alike; the first with any samples decides, else the first.
        val links = ArrayList<FamilyLinks>()
        for (id in familyRecordings(read(URI(familySearch(title, artist))), title, artist, lengthMs).take(3)) {
            links += familyLinks(read(URI(mbAddress("recording/$id", "inc" to "recording-rels+work-rels+artist-credits"))))
            if (links.last().samples.isNotEmpty()) break
        }
        val best = links.firstOrNull { it.samples.isNotEmpty() } ?: links.firstOrNull { it.sampledBy.isNotEmpty() } ?: links.firstOrNull { it.work != null }
        val work = links.firstNotNullOfOrNull { l -> l.work?.let { l } }
        val others = work?.let { familyCovers(read(URI(mbAddress("work/${it.work}", "inc" to "recording-rels+artist-credits"))), artist, it.isCover) }
        val family = SongFamily(best?.samples.orEmpty(), best?.sampledBy.orEmpty(), others?.first, others?.second.orEmpty(), others?.third ?: 0)
        runCatching { cache.put(key, encode(family)) }
        family
    }
    private fun JsonArrayBuilder.songs(list: List<FamilySong>) = add(JsonArray(list.map { s -> JsonArray(listOf(JsonPrimitive(s.title), JsonPrimitive(s.artist), JsonPrimitive(s.lengthMs))) }))
    private fun encode(f: SongFamily) = buildJsonArray { songs(f.samples); songs(f.sampledBy); songs(listOfNotNull(f.original)); songs(f.covers); add(f.coverCount) }.toString()
    private fun decode(text: String): SongFamily? = runCatching {
        val a = Json.parseToJsonElement(text).jsonArray
        fun songs(at: Int) = a[at].jsonArray.map { row -> row.jsonArray.let { FamilySong(it[0].jsonPrimitive.content, it[1].jsonPrimitive.content, it[2].jsonPrimitive.long) } }
        SongFamily(songs(0), songs(1), songs(2).firstOrNull(), songs(3), a[4].jsonPrimitive.int)
    }.getOrNull()
}
