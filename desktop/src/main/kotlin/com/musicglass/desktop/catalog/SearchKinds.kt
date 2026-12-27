package com.musicglass.desktop

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/*
 * Feature 29 (25 December 2026, replacing the owner's choice of 7 December): a kind pill on Search asks YouTube Music
 * for that kind and goes on as the page is scrolled, instead of picking out the few the mixed answer held.
 */

/** The search filters YouTube Music's own chips send (seen 24 December 2026). */
internal val SEARCH_KIND_PARAMS: Map<String, String> = mapOf(
    "Songs" to "EgWKAQIIAWoMEA4QChADEAQQCRAF",
    "Videos" to "EgWKAQIQAWoMEA4QChADEAQQCRAF",
    "Albums" to "EgWKAQIYAWoMEA4QChADEAQQCRAF",
    "Artists" to "EgWKAQIgAWoMEA4QChADEAQQCRAF",
    "Playlists" to "EgeKAQQoAEABahIQBBADEAUQCRAKEBAQFRAOEBE%3D",
    "Podcasts" to "EgWKAQJQAWoSEAQQAxAFEAkQChAQEBUQDhAR",
)
/** YouTube Music's own playlists: only a few, so they go first and are asked once. */
internal const val SEARCH_FEATURED_PLAYLISTS = "EgeKAQQoADgBahIQBBADEAUQCRAKEBAQFRAOEBE%3D"
/** The words exactly as typed, for "Search instead for". */
internal const val SEARCH_EXACT_PARAMS = "QgIIAQ%3D%3D"

/** One kind's answer so far. [query] and [kind] say what it answers; a page for other words is never shown. */
internal data class SearchKindPage(val kind: String = "All", val query: String = "", val cards: List<ProviderHomeCard> = emptyList(),
    val next: String? = null, val loading: Boolean = false, val failed: Boolean = false) {
    fun answers(kind: String, query: String) = this.kind == kind && this.query == query.trim()
}

/** [shown] was searched for (or, when [suggested], only proposed); [typed] are the words as typed. */
internal data class SearchCorrection(val shown: String, val typed: String?, val suggested: Boolean)

internal fun searchCorrection(root: JsonElement): SearchCorrection? {
    fun words(node: JsonObject, key: String) = catalogText(node[key]).trim().take(200).takeIf(String::isNotBlank)
    catalogRenderer(root, "showingResultsForRenderer")?.let { said ->
        val shown = words(said, "correctedQuery") ?: return null
        return SearchCorrection(shown, words(said, "originalQuery") ?: return null, suggested = false)
    }
    return catalogRenderer(root, "didYouMeanRenderer")?.let { words(it, "correctedQuery") }?.let { SearchCorrection(it, null, suggested = true) }
}

/** Problem 30: a music video is a video. "Videos" used to mean live streams only. */
internal fun isVideoResult(card: ProviderHomeCard) = card.kind == CatalogKind.Live || (card.kind == CatalogKind.Song && card.musicVideo)

/**
 * The songs of the mixed answer. Music videos stand under Videos, except one that leads the answer (some songs exist
 * only as a video), those that stand in for a missing song ([asSongs], see [songsOnlyAsVideos]), and except when there
 * are no other songs.
 */
internal fun searchSongCards(cards: List<ProviderHomeCard>, asSongs: Set<String> = emptySet()): List<ProviderHomeCard> {
    val songs = cards.filter { it.kind == CatalogKind.Song && it.videoId != null }
    val plain = songs.filterNot { it.musicVideo }
    return if (plain.isEmpty()) songs else songs.filter { !it.musicVideo || it === songs.first() || it.key() in asSongs }
}

/** What a kind's answer may hold: YouTube Music sometimes adds a row of another kind. */
internal fun ofSearchKind(kind: String, card: ProviderHomeCard): Boolean = when (kind) {
    "Songs" -> card.kind == CatalogKind.Song && card.videoId != null
    "Videos" -> card.videoId != null && card.kind in setOf(CatalogKind.Song, CatalogKind.Live)
    else -> kindLabel(card.kind) == kind
}
