package com.musicglass.desktop

/**
 * Android ProviderCatalog.collectionSummary (Q18-093, owner layout A; Q18-095): "100 songs · 5 h 42 min" under a
 * collection's title. While pages load the count is the header's, when it states one, and the line ends "so far"; once
 * all are in it is the songs listed, plus how many the header counted that YouTube Music does not list.
 * [listed] is the collection's own count when it knows more songs than are loaded (a local collection's total).
 */
internal fun collectionSummary(headerCount: Int?, durationsMs: List<Long>, complete: Boolean, listed: Long = durationsMs.size.toLong()): String? {
    if (durationsMs.isEmpty()) return null
    val shown = maxOf(listed, durationsMs.size.toLong())
    val number = if (complete) shown else (headerCount?.toLong() ?: shown)
    val count = "$number ${if (number == 1L) "song" else "songs"}"
    val totalMs = durationsMs.filter { it > 0 }.sum()
    val minutes = ((totalMs + 30_000) / 60_000).toInt()
    val length = when {
        totalMs <= 0 -> null
        minutes < 60 -> "${maxOf(minutes, 1)} min"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
    val line = if (length == null) count else "$count \u00b7 $length"
    val missing = (headerCount ?: 0) - shown
    return when {
        !complete -> "$line so far"
        missing > 0 -> "$line \u00b7 $missing unavailable"
        else -> line
    }
}
