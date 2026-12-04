package com.musicglass.personal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * 0.46.0: what YouTube says about a card beyond its title and artist. Everything can be missing. [count] is YouTube's own
 * words ("851M plays", "27M views"), [number] what they come to where that can be read safely: only then is a bar drawn.
 */
@androidx.compose.runtime.Immutable
internal data class CardFacts(val count: String? = null, val number: Long? = null, val year: Int? = null, val explicit: Boolean = false,
    /** A 16:9 picture, not a square cover. */
    val wide: Boolean = false, val description: String? = null, val date: String? = null) {
    /** "851M" of "851M plays"; the whole words where they could not be read. */
    val short: String? get() = if (number == null) count else count?.trim()?.substringBefore(' ')
}

/** Where YouTube's own station for an artist starts. */
@androidx.compose.runtime.Immutable
internal data class ProviderRadio(val videoId: String?, val playlistId: String, val params: String?)

/** An artist page's own facts: they have no place on an album or a playlist. */
@androidx.compose.runtime.Immutable
internal data class ArtistHeader(val audience: String = "", val views: String = "", val radio: ProviderRadio? = null)

private val shortCount = Regex("""^(\d+(?:[.,]\d+)*)\s?([KMB]?)\b""")
/** "851M plays", "4.5M views", "7,146,539,479 views". Null for words it does not know: other languages shorten in other ways. */
internal fun countNumber(text: String): Long? {
    val (digits, unit) = shortCount.find(text.trim())?.destructured ?: return null
    val rest = text.trim().substring(shortCount.find(text.trim())!!.value.length).trim().lowercase()
    if (rest !in setOf("plays", "play", "views", "view", "subscribers", "subscriber", "monthly audience", "watching", "")) return null
    return if (unit.isEmpty()) digits.replace(",", "").toLongOrNull()
        else digits.replace(",", ".").toDoubleOrNull()?.let { (it * when (unit) { "K" -> 1e3; "M" -> 1e6; else -> 1e9 }).toLong() }
}

private val yearWords = Regex("""(19|20)\d\d""")
private val lengthWords = Regex("""(\d{1,2}:)?\d{1,2}:\d{2}""")
private fun texts(node: JsonElement?): List<JsonObject> = ((node as? JsonObject)?.get("runs") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

/** Read by place and kind, never by English words: a count is a plain run with a digit that is no year, no length and no link. */
internal fun cardFacts(item: JsonObject): CardFacts? {
    val columns = (item["flexColumns"] as? JsonArray)?.drop(1)?.map { ((it as? JsonObject)?.get("musicResponsiveListItemFlexColumnRenderer") as? JsonObject)?.get("text") }.orEmpty()
    val plain = (texts(item["subtitle"]) + columns.flatMap(::texts)).filter { it["navigationEndpoint"] == null }
        .map { it["text"]?.textOrNull.orEmpty().trim() }.filter { it.any(Char::isDigit) }
    val year = plain.lastOrNull { yearWords.matches(it) }?.toInt()
    val count = plain.lastOrNull { it.first().isDigit() && !yearWords.matches(it) && !lengthWords.matches(it) }
    val explicit = (item["subtitleBadges"] ?: item["badges"])?.toString()?.contains("MUSIC_EXPLICIT_BADGE") == true
    val wide = item["aspectRatio"]?.textOrNull?.contains("16_9") == true
    val description = catalogText(item["description"]).trim().takeIf { it.isNotEmpty() }
    val facts = CardFacts(count, count?.let(::countNumber), year, explicit, wide, description)
    return facts.takeIf { it != CardFacts() }
}

/** The artist header's audience and station, and the total the biography carries. Null for a page without an artist's header. */
internal fun artistHeader(root: JsonElement): ArtistHeader? {
    val header = catalogRenderer(root, "musicImmersiveHeaderRenderer") ?: catalogRenderer(root, "musicVisualHeaderRenderer") ?: return null
    val watch = catalogRenderer(header["startRadioButton"], "watchEndpoint") ?: catalogRenderer(header["startRadioButton"], "watchPlaylistEndpoint")
    val radio = watch?.get("playlistId")?.textOrNull?.let { ProviderRadio(watch["videoId"]?.textOrNull?.takeIf { id -> id.matches(PLAYABLE_ID) }, it, watch["params"]?.textOrNull) }
    return ArtistHeader(catalogText(header["monthlyListenerCount"]), catalogText(catalogRenderer(root, "musicDescriptionShelfRenderer")?.get("subheader")), radio)
}

/** An artist page put in the order of 0.46.0. Told apart by what the cards are, so it works in every language. */
internal data class ArtistSections(val songs: ProviderHomeSection?, val albums: ProviderHomeSection?, val singles: ProviderHomeSection?,
    val videos: ProviderHomeSection?, val live: ProviderHomeSection?, val others: List<ProviderHomeSection>, val similar: ProviderHomeSection?)

internal fun artistSections(shelves: List<ProviderHomeSection>): ArtistSections {
    val records = shelves.filter { s -> s.cards.all { it.kind == CatalogKind.Album } }
    // YouTube writes the type before a single's year ("Single • 2025") and leaves it out for an album ("2024").
    val albums = records.firstOrNull { s -> s.cards.count { it.subtitle.trim().toIntOrNull() != null } * 2 >= s.cards.size }
    val singles = records.firstOrNull { it !== albums }
    val wide = shelves.filter { s -> s.cards.all { it.videoId != null && it.facts?.wide == true } }
    val songs = shelves.firstOrNull { s -> s !in wide && s.cards.all { it.kind == CatalogKind.Song } }
    val similar = shelves.lastOrNull { s -> s.cards.all { it.kind == CatalogKind.Artist } }
    val placed = setOfNotNull(albums, singles, wide.getOrNull(0), wide.getOrNull(1), songs, similar)
    return ArtistSections(songs, albums, singles, wide.getOrNull(0), wide.getOrNull(1), shelves.filterNot { it in placed }, similar)
}

/** The rows that can have a bar: how long each is beside the longest. Null without a count for every one of at least two. */
internal fun playShares(cards: List<ProviderHomeCard>): List<Float>? {
    val counts = cards.map { it.facts?.number ?: return null }
    val most = counts.maxOrNull()?.takeIf { it > 0 && counts.size > 1 } ?: return null
    return counts.map { it.toFloat() / most }
}

/** "4.8K watching" of a live stream on a channel's page: the first part of its second line that starts with a number. */
internal fun watchingCount(meta: JsonObject?): String? = (((meta?.get("metadata") as? JsonObject)?.get("contentMetadataViewModel") as? JsonObject)?.get("metadataRows") as? JsonArray).orEmpty()
    .flatMap { ((it as? JsonObject)?.get("metadataParts") as? JsonArray).orEmpty() }.mapNotNull { (((it as? JsonObject)?.get("text") as? JsonObject)?.get("content") as? kotlinx.serialization.json.JsonPrimitive)?.content }
    .firstOrNull { it.firstOrNull()?.isDigit() == true }
