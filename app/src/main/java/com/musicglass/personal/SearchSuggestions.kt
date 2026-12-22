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
internal fun searchWords(text: String) = SEARCH_WORD.findAll(text.lowercase()).map { it.value }.toSet()

private const val SUGGESTION_PREFS = "search_history"
internal fun searchSuggestionsOn(context: Context) = context.applicationContext
    .getSharedPreferences(SUGGESTION_PREFS, Context.MODE_PRIVATE).getBoolean("suggestions", true)
internal fun setSearchSuggestionsOn(context: Context, on: Boolean) {
    context.applicationContext.getSharedPreferences(SUGGESTION_PREFS, Context.MODE_PRIVATE).edit().putBoolean("suggestions", on).apply()
}
