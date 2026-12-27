package com.musicglass.desktop

import java.text.Normalizer
import java.util.Locale

/*
 * A search for everything can leave out the song asked for: "everything is romantic" came back with one song of that
 * name and without Charli xcx's. The answer under the Songs filter has it, so both are asked at the same time and read
 * as one. The phone's SearchTogether.kt (1.0), brought over on 27 December 2026. Until then a strong first song made
 * Riff drop the Songs answer, which is how the song went missing.
 */

/** How long the answer for everything waits for the songs, so that the best match is not replaced under the pointer. */
internal const val SEARCH_SONGS_GRACE_MS = 500L

private val ACCENTS = Regex("[\u0300-\u036f]+")
private val NO_LETTER = Regex("""[^\p{L}\p{N}]+""")
private val SEARCH_WORD = Regex("[\\p{L}\\p{N}]+")
/** What follows a song's own name: "(Live)", "[Remastered]", "（…）", " - 2011 Remaster". */
private val ADDITION = Regex("""\s*[(\[（【].*$|\s+[-–—]\s.*$""")
private val GUESTS = Regex("""^\s*[(\[]?\s*(feat|ft|with)\b""", RegexOption.IGNORE_CASE)

internal fun searchWords(text: String): Set<String> = SEARCH_WORD.findAll(text.lowercase()).map { it.value }.toSet()

/** A song's name without what is in brackets or after a dash. A name that starts with a bracket keeps all of it. */
internal fun bareName(title: String): String = title.replace(ADDITION, "").trim().ifEmpty { title.trim() }

/** T6.6: two results have the same name when this is the same; case, accents and punctuation do not count. */
internal fun searchNameKey(title: String): String {
    val plain = Normalizer.normalize(Normalizer.normalize(bareName(title), Normalizer.Form.NFD).replace(ACCENTS, ""), Normalizer.Form.NFC).lowercase(Locale.ROOT)
    return plain.replace(NO_LETTER, " ").trim().ifEmpty { title.trim() }
}

private fun artistsOf(card: ProviderHomeCard): List<String> =
    com.musicglass.desktop.automix.artistNames(playerArtistLabel(card.subtitle)).map { it.lowercase() }
/** Its own recording, not a version of it: "(feat. X)" after the name is no version. */
private fun plain(title: String): Boolean = title.trim().removePrefix(bareName(title)).let { it.isBlank() || GUESTS.containsMatchIn(it) }

/**
 * [all] and [songs] as one list for the words [query]:
 * an artist YouTube put first whose name holds the words, or an album called exactly that, stays on top;
 * then every song of that name: those this PC knows ([known] video ids) first, then those by artists in [mine] (small
 * letters), and a song before its versions; then the rest in YouTube's order. Where no song has the name, the best of
 * [songs] that holds every word goes first. The same list comes back when there is nothing to change.
 */
internal fun searchTogether(all: List<ProviderHomeCard>, songs: List<ProviderHomeCard>, query: String,
    mine: Set<String> = emptySet(), known: Set<String> = emptySet()): List<ProviderHomeCard> {
    val wanted = searchWords(query); if (wanted.isEmpty()) return all
    val asked = searchNameKey(query); val whole = lyricsNormalize(query)
    fun holds(card: ProviderHomeCard) = searchWords(card.title + " " + card.subtitle).containsAll(wanted)
    fun song(card: ProviderHomeCard) = card.videoId != null && card.kind == CatalogKind.Song && !card.musicVideo
    fun named(card: ProviderHomeCard): Boolean {
        if (!song(card)) return false
        val name = lyricsNormalize(bareName(card.title)); val by = lyricsNormalize(playerArtistLabel(card.subtitle))
        return searchNameKey(card.title) == asked || lyricsNormalize(card.title) == whole || by.isNotEmpty() && (name + by == whole || by + name == whole)
    }
    val top = all.firstOrNull()?.takeIf { first -> when (first.kind) {
        CatalogKind.Artist -> searchWords(first.title).containsAll(wanted)
        CatalogKind.Album -> lyricsNormalize(first.title) == whole
        else -> false
    } }
    val rest = if (top == null) all else all.drop(1)
    fun rank(card: ProviderHomeCard) = (when { card.videoId in known -> 0; artistsOf(card).any(mine::contains) -> 2; else -> 4 }) + if (plain(card.title)) 0 else 1
    val called = (rest.take(1) + songs + rest).filter(::named).distinctBy { it.videoId }.sortedBy(::rank)
    val first = called.ifEmpty { listOfNotNull(songs.take(3).firstOrNull { song(it) && holds(it) }) }
    val merged = (listOfNotNull(top) + first + rest + songs.filter { song(it) && holds(it) }).distinctBy { it.key() }
    return if (merged.map { it.key() } == all.map { it.key() }) all else merged
}

/**
 * Videos that stand in for a song YouTube Music does not have: they hold every word typed, and no song does.
 * They are shown among the songs with the word "Video".
 */
internal fun songsOnlyAsVideos(cards: List<ProviderHomeCard>, query: String): Set<String> {
    val wanted = searchWords(query); if (wanted.isEmpty()) return emptySet()
    fun holds(card: ProviderHomeCard) = searchWords(card.title + " " + card.subtitle).containsAll(wanted)
    if (cards.any { it.kind == CatalogKind.Song && !it.musicVideo && holds(it) } || cards.any { it.kind == CatalogKind.Artist && searchWords(it.title).containsAll(wanted) }) return emptySet()
    return cards.filter { it.kind == CatalogKind.Song && it.musicVideo && holds(it) }.mapTo(LinkedHashSet()) { it.key() }
}
