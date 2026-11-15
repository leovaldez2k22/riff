package com.musicglass.desktop

import kotlinx.serialization.json.*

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
    var nodes=0
    fun visit(node: JsonElement,depth:Int=0) {
        require(depth<=32&&++nodes<=10000){"Suggestions response exceeds bounds"}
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
                node.values.forEach{visit(it,depth+1)}
            }
            is JsonArray -> node.forEach{visit(it,depth+1)}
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
 * 5.6.2: an "All" search that already shows the song asked for needs no second, Songs-only request. The song must be
 * first, or directly behind an artist or album that is exactly the query; a cover that merely holds the words does not
 * count.
 */
internal fun hasStrongSongMatch(all:List<ProviderHomeCard>,query:String):Boolean {
    val wanted=searchWords(query)
    if(wanted.isEmpty())return true
    val first=all.firstOrNull()?:return false
    val keepsTop=first.kind in setOf(CatalogKind.Artist,CatalogKind.Album)&&lyricsNormalize(first.title)==lyricsNormalize(query)
    val song=(if(keepsTop)all.getOrNull(1)else first)?:return false
    if(song.videoId==null)return false
    val asked=lyricsNormalize(query)
    return lyricsNormalize(song.title)==asked||lyricsNormalize(song.title+" "+song.subtitle)==asked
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

