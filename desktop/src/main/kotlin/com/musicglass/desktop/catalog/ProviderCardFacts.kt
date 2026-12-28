package com.musicglass.desktop

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * 0.50.0 Phase 2.3 (T4.3), ported from `app/src/main/java/com/musicglass/personal/ProviderCardFacts.kt`: what YouTube
 * says about a card beyond its title and artist. Everything can be missing. [count] is YouTube's own words
 * ("851M plays", "27M views"), [number] what they come to where that can be read safely: only then is a bar drawn.
 */
@Immutable
internal data class CardFacts(val count: String? = null, val number: Long? = null, val year: Int? = null, val explicit: Boolean = false,
    /** A 16:9 picture, not a square cover. */
    val wide: Boolean = false, val description: String? = null, val date: String? = null) {
    /** "851M" of "851M plays"; the whole words where they could not be read. */
    val short: String? get() = if (number == null) count else count?.trim()?.substringBefore(' ')
}

/** Where YouTube's own station for an artist starts. */
@Immutable
internal data class ProviderRadio(val videoId: String?, val playlistId: String, val params: String?)

/** An artist page's own facts: they have no place on an album or a playlist. */
@Immutable
internal data class ArtistHeader(val audience: String = "", val views: String = "", val radio: ProviderRadio? = null,
    /** "63.6M" */
    val subscribers: String = "")

private val shortCount = Regex("""^(\d+(?:[.,\u00A0\u202F]\d+)*)\s?([KMB]?)\+?\b""", RegexOption.IGNORE_CASE)
private val countWords = setOf("plays", "play", "views", "view", "streams", "stream", "listens", "listen", "subscribers", "subscriber", "monthly audience", "watching", "")
private val explicitPlayCountWords = setOf("plays", "play", "views", "view", "streams", "stream", "listens", "listen", "watching")

private val britishCount = Regex("""(?<=\d)(bn|[kmb])(?= (?:plays?|views?|streams?|listens?|subscribers?|monthly|watching)\b)""", RegexOption.IGNORE_CASE)
private val bareCount = Regex("""\d+(?:[.,]\d+)?(?:bn|[kmb])""", RegexOption.IGNORE_CASE)

/**
 * YouTube shortens in two ways, "3.3bn plays" and "3.3B plays", by the page asked for; the app writes and reads the
 * second. A card's count puts a non-breaking space before "plays" ("3.3bn\u00a0plays"): read as a space, or an artist's
 * Top songs kept saying "3.3bn" (28 December 2026).
 */
internal fun inRiffCounts(text: String): String {
    val spaced = text.replace('\u00A0', ' ').replace('\u202F', ' ')
    return if (bareCount.matches(spaced.trim())) spaced.trim().uppercase().replace("BN", "B")
    else britishCount.replace(spaced) { it.value.uppercase().replace("BN", "B") }
}

/** "851M plays", "4.5M views", "7,146,539,479 views". Null for words it does not know: other languages shorten in other ways. */
internal fun countNumber(text: String): Long? {
    val clean = inRiffCounts(text.replace('\u00A0', ' ').replace('\u202F', ' ').trim())
    val match = shortCount.find(clean) ?: return null
    val (digits, unitRaw) = match.destructured
    val unit = unitRaw.uppercase()
    val rest = clean.substring(match.value.length).trim().lowercase()
    if (rest !in countWords) return null
    val normalizedDigits = digits.replace(" ", "")
    return if (unit.isEmpty()) normalizedDigits.replace(",", "").replace(".", "").toLongOrNull()
        else normalizedDigits.replace(",", ".").toDoubleOrNull()?.let { (it * when (unit) { "K" -> 1e3; "M" -> 1e6; else -> 1e9 }).toLong() }
}

private fun isExplicitCount(text: String): Boolean {
    val clean = inRiffCounts(text.replace('\u00A0', ' ').replace('\u202F', ' ').trim())
    val match = shortCount.find(clean) ?: return false
    val (_, unitRaw) = match.destructured
    val rest = clean.substring(match.value.length).trim().lowercase()
    return rest in explicitPlayCountWords || (unitRaw.isNotEmpty() && rest in countWords)
}

private val yearWords = Regex("""(19|20)\d\d""")
private val lengthWords = Regex("""(\d{1,2}:)?\d{1,2}:\d{2}""")
private val bulletSplit = Regex("""\s*[•·]\s*""")
private fun plainSegments(node: JsonElement?): List<String> {
    val obj = node as? JsonObject ?: return emptyList()
    val raw = buildList {
        obj["simpleText"]?.textOrNull?.let(::add)
        (obj["runs"] as? JsonArray)?.mapNotNull { it as? JsonObject }
            ?.filter { it["navigationEndpoint"] == null }
            ?.mapNotNull { it["text"]?.textOrNull }
            ?.forEach(::add)
    }
    return raw.flatMap { it.split(bulletSplit) }.map(String::trim).filter { it.isNotEmpty() && it.any(Char::isDigit) }
}

/** Read by place and kind across subtitle, flexColumns, fixedColumns, and view-count fields without dropping counts. */
internal fun cardFacts(item: JsonObject): CardFacts? {
    val flex = (item["flexColumns"] as? JsonArray)?.drop(1)?.map { ((it as? JsonObject)?.get("musicResponsiveListItemFlexColumnRenderer") as? JsonObject)?.get("text") }.orEmpty()
    val fixed = (item["fixedColumns"] as? JsonArray)?.map { ((it as? JsonObject)?.get("musicResponsiveListItemFixedColumnRenderer") as? JsonObject)?.get("text") }.orEmpty()
    val extraNodes = listOf(item["subtitle"], item["secondTitle"], item["shortViewCountText"], item["viewCountText"])
    val plain = (extraNodes + flex + fixed).flatMap(::plainSegments)
    val year = plain.lastOrNull { yearWords.matches(it) }?.toInt()
    val count = plain.lastOrNull { isExplicitCount(it) && !yearWords.matches(it) && !lengthWords.matches(it) }
        ?: plain.lastOrNull { it.first().isDigit() && !yearWords.matches(it) && !lengthWords.matches(it) }
    val explicit = (item["subtitleBadges"] ?: item["badges"])?.toString()?.contains("MUSIC_EXPLICIT_BADGE") == true
    val wide = item["aspectRatio"]?.textOrNull?.contains("16_9") == true
    val description = catalogText(item["description"]).trim().takeIf { it.isNotEmpty() }
    val facts = CardFacts(count?.let(::inRiffCounts), count?.let(::countNumber), year, explicit, wide, description)
    return facts.takeIf { it != CardFacts() }
}

/** The artist header's audience and station, and the total the biography carries. Null for a page without an artist's header. */
internal fun artistHeader(root: JsonElement): ArtistHeader? {
    val header = catalogRenderer(root, "musicImmersiveHeaderRenderer") ?: catalogRenderer(root, "musicVisualHeaderRenderer") ?: return null
    val watch = catalogRenderer(header["startRadioButton"], "watchEndpoint") ?: catalogRenderer(header["startRadioButton"], "watchPlaylistEndpoint")
    val playlistId = watch?.get("playlistId")?.textOrNull
    val radio = playlistId?.let {
        ProviderRadio(watch?.get("videoId")?.textOrNull?.takeIf { id -> id.matches(PLAYABLE_ID) }, it, watch?.get("params")?.textOrNull)
    }
    return ArtistHeader(inRiffCounts(catalogText(header["monthlyListenerCount"])), catalogText(catalogRenderer(root, "musicDescriptionShelfRenderer")?.get("subheader")), radio,
        inRiffCounts(catalogText(catalogRenderer(header["subscriptionButton"], "subscribeButtonRenderer")?.get("subscriberCountText"))))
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
