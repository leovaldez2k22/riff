package com.musicglass.desktop

import androidx.compose.runtime.Immutable
import com.musicglass.data.BackgroundPayloadCache
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

/** Feature 59: one picture of an album's sleeve besides its front, from the Cover Art Archive. */
@Immutable
internal data class SleevePage(val kind: String, val small: String, val large: String)
internal data class SleeveRelease(val id: String, val date: String, val tracks: Int)

private fun plain(text: String) = text.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
/** "(Deluxe Edition)" and the like: another record with other pages, but the same name on YouTube Music. */
private fun sleeveTitle(title: String) = plain(title.replace(Regex("(?i)\\s*[(\\[](deluxe|expanded|remaster|bonus|explicit|anniversary)[^)\\]]*[)\\]]"), ""))
private fun JsonObject.word(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
private fun JsonObject.rows(key: String) = (this[key] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

internal fun sleeveSearch(title: String, artist: String): String {
    fun quoted(text: String) = "\"" + text.replace(Regex("[\"\\\\]"), " ").trim() + "\""
    val name = title.replace(Regex("(?i)\\s*[(\\[](deluxe|expanded|remaster|bonus|explicit|anniversary)[^)\\]]*[)\\]]"), "").trim().ifBlank { title }
    return "https://musicbrainz.org/ws/2/release/?query=" + URLEncoder.encode("release:${quoted(name)} AND artist:${quoted(artist)}", Charsets.UTF_8) + "&limit=25&fmt=json"
}
/** The releases that are this album: same name, same artist and as many songs, the oldest first. */
internal fun sleeveReleases(answer: String, title: String, artist: String, tracks: Int): List<SleeveRelease> =
    (Json.parseToJsonElement(answer) as? JsonObject)?.rows("releases").orEmpty().filter { r ->
        (r.word("score").toIntOrNull() ?: 0) >= 90 && sleeveTitle(r.word("title")) == sleeveTitle(title) &&
            r.rows("artist-credit").any { plain((it["artist"] as? JsonObject)?.word("name").orEmpty()) == plain(artist) } && r.word("track-count").toIntOrNull() == tracks &&
            r.word("id").matches(Regex("[0-9a-f-]{36}"))
    }.map { SleeveRelease(it.word("id"), it.word("date").ifBlank { "9999" }, tracks) }.sortedBy { it.date }

private val SLEEVE_KINDS = listOf("Booklet", "Back", "Medium", "Tray", "Liner", "Poster", "Sticker", "Obi", "Spine", "Track")
/** The sleeve's pages in reading order; the front is the cover the album page shows already. */
internal fun sleevePages(answer: String): List<SleevePage> = (Json.parseToJsonElement(answer) as? JsonObject)?.rows("images").orEmpty().mapNotNull { image ->
    val kinds = (image["types"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    if ("Front" in kinds && "Booklet" !in kinds && "Back" !in kinds || image.word("approved") == "false") return@mapNotNull null
    val kind = SLEEVE_KINDS.firstOrNull { it in kinds } ?: return@mapNotNull null
    val thumbs = image["thumbnails"] as? JsonObject ?: return@mapNotNull null
    fun address(vararg keys: String) = keys.firstNotNullOfOrNull { key -> thumbs.word(key).takeIf(String::isNotBlank) }
        ?.replaceFirst(Regex("^http://"), "https://")?.takeIf { url -> runCatching { isArchiveHost(URI(url).host) }.getOrDefault(false) }
    SleevePage(if (kind == "Medium") "Disc" else kind, address("500", "large", "250", "small") ?: return@mapNotNull null, address("1200", "500", "large") ?: return@mapNotNull null)
}.sortedBy { page -> listOf("Booklet", "Back").indexOf(page.kind).let { if (it < 0) 9 else it } }.take(60)

/** Looks an album's sleeve up once a month at most; [mb] waits its turn at MusicBrainz. */
internal class AlbumBooklets(directory: File, private val mb: suspend (URI) -> String, private val covers: suspend (String) -> String?) {
    private val cache = BackgroundPayloadCache(directory)
    suspend fun find(title: String, artist: String, tracks: Int): List<SleevePage> = withContext(Dispatchers.IO) {
        if (title.isBlank() || artist.isBlank() || tracks < 3) return@withContext emptyList()
        val key = "sleeve\u0000${plain(title)}\u0000${plain(artist)}\u0000$tracks"
        cache.get(key)?.let { kept -> decode(kept)?.let { return@withContext it } }
        var best = emptyList<SleevePage>()
        for (release in sleeveReleases(mb(URI(sleeveSearch(title, artist))), title, artist, tracks).take(5)) {
            val pages = covers("https://coverartarchive.org/release/${release.id}")?.let(::sleevePages).orEmpty()
            if (pages.size > best.size) best = pages
            if (pages.count { it.kind == "Booklet" } >= 2) break
        }
        runCatching { cache.put(key, encode(best)) }
        best
    }
    private fun encode(pages: List<SleevePage>) = JsonArray(pages.map { p -> JsonArray(listOf(p.kind, p.small, p.large).map(::JsonPrimitive)) }).toString()
    private fun decode(text: String): List<SleevePage>? = runCatching { Json.parseToJsonElement(text).jsonArray.map { row -> row.jsonArray.map { it.jsonPrimitive.content }.let { (kind, small, large) ->
        require(isArchiveHost(URI(small).host) && isArchiveHost(URI(large).host)); SleevePage(kind, small, large) } } }.getOrNull()
}
