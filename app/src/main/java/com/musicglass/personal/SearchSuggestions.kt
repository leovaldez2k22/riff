package com.musicglass.personal

import android.content.Context
import androidx.compose.material.icons.rounded.Search
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Feature 24: what YouTube Music suggests for the words typed so far. Up to six searches to finish the words, and
 * up to three songs, artists or albums that match already. Asked 200 ms after the last key; each key cancels the
 * request before it. The setting "Search suggestions" turns them off (docs/privacy.md says what they send).
 */
internal data class SearchSuggestions(val queries: List<String> = emptyList(), val results: List<ProviderHomeCard> = emptyList()) {
    val isEmpty get() = queries.isEmpty() && results.isEmpty()
}

internal const val SEARCH_SUGGESTIONS_LIMIT = 6
internal const val SEARCH_QUICK_RESULTS_LIMIT = 3
internal const val SEARCH_SUGGESTIONS_DEBOUNCE_MS = 200L

/** Reads the suggestions response: the text section first, then the section of ready results. */
internal fun parseSearchSuggestions(root: JsonElement, typed: String): SearchSuggestions {
    val queries = linkedSetOf<String>()
    val resultNodes = mutableListOf<JsonElement>()
    fun visit(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                val suggestion = node["searchSuggestionRenderer"] as? JsonObject
                    ?: node["historySuggestionRenderer"] as? JsonObject
                if (suggestion != null) {
                    val query = catalogValue(suggestion["navigationEndpoint"], "query")
                        ?: catalogText(suggestion["suggestion"])
                    query.trim().takeIf { it.isNotEmpty() && !it.equals(typed.trim(), true) }?.let(queries::add)
                    return
                }
                if (node["musicResponsiveListItemRenderer"] != null) { resultNodes += node; return }
                node.values.forEach(::visit)
            }
            is JsonArray -> node.forEach(::visit)
            else -> Unit
        }
    }
    visit(root)
    return SearchSuggestions(queries.take(SEARCH_SUGGESTIONS_LIMIT),
        parseCatalogCards(JsonArray(resultNodes)).take(SEARCH_QUICK_RESULTS_LIMIT))
}

private val SEARCH_WORD = Regex("[\\p{L}\\p{N}]+")
private fun searchWords(text: String) = SEARCH_WORD.findAll(text.lowercase()).map { it.value }.toSet()

/**
 * An "All" search can miss the song asked for ("all the stars" without Kendrick Lamar's, 5 Nov), and the Songs filter
 * has it first. The first of the Songs answer's top rows that holds every word of the query goes first; an artist or
 * album that is exactly what was typed keeps the top. The same list comes back when there is nothing to change.
 */
/**
 * 5.6.2: the All answer already shows the song itself where [searchWithBestSong] would put the Songs answer's best one
 * (first, or second behind an exactly named artist or album), so the Songs request is skipped. "Itself" is strict: its
 * title, or its title and artist, is exactly the query. A cover or remix that merely contains the words does not
 * count, so the Songs answer can still put the original first.
 */
internal fun hasStrongSongMatch(all: List<ProviderHomeCard>, query: String): Boolean {
    val wanted = searchWords(query)
    if (wanted.isEmpty()) return true
    val first = all.firstOrNull() ?: return false
    val keepsTop = first.kind in setOf(CatalogKind.Artist, CatalogKind.Album) && lyricsNormalize(first.title) == lyricsNormalize(query)
    val song = (if (keepsTop) all.getOrNull(1) else first) ?: return false
    if (song.videoId == null) return false
    val asked = lyricsNormalize(query)
    return lyricsNormalize(song.title) == asked || lyricsNormalize(song.title + " " + song.subtitle) == asked
}

internal fun searchWithBestSong(all: List<ProviderHomeCard>, songs: List<ProviderHomeCard>, query: String): List<ProviderHomeCard> {
    val wanted = searchWords(query)
    if (wanted.isEmpty()) return all
    val song = songs.take(3).firstOrNull { it.videoId != null && searchWords(it.title + " " + it.subtitle).containsAll(wanted) } ?: return all
    val rest = all.filterNot { it.videoId == song.videoId }
    val keepsTop = all.firstOrNull()?.takeIf { it.kind in setOf(CatalogKind.Artist, CatalogKind.Album) && lyricsNormalize(it.title) == lyricsNormalize(query) } != null
    val merged = if (keepsTop) rest.take(1) + song + rest.drop(1) else listOf(song) + rest
    return if (merged.map { it.videoId to it.browseId } == all.map { it.videoId to it.browseId }) all else merged
}

private const val SUGGESTION_PREFS = "search_history"
internal fun searchSuggestionsOn(context: Context) = context.applicationContext
    .getSharedPreferences(SUGGESTION_PREFS, Context.MODE_PRIVATE).getBoolean("suggestions", true)
internal fun setSearchSuggestionsOn(context: Context, on: Boolean) {
    context.applicationContext.getSharedPreferences(SUGGESTION_PREFS, Context.MODE_PRIVATE).edit().putBoolean("suggestions", on).apply()
}
