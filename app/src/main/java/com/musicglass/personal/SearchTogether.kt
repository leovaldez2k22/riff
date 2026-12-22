package com.musicglass.personal

import android.content.Context
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * A search for everything can leave out the song asked for: "everything is romantic" came back with one song of that
 * name and without Charli xcx's, "all the stars" without Kendrick Lamar's. The answer under the Songs filter has them,
 * so both are asked at the same time and read as one (22 December 2026).
 */

/** How long the answer for everything waits for the songs, so that the best match is not replaced under the finger. */
internal const val SEARCH_SONGS_GRACE_MS = 500L

private fun artistsOf(card: ProviderHomeCard): List<String> = encoreArtists(playerArtistLabel(card.subtitle), null).map { it.second.lowercase() }
private val GUESTS = Regex("""^\s*[(\[]?\s*(feat|ft|with)\b""", RegexOption.IGNORE_CASE)
/** Its own recording, not a version of it: "(feat. X)" after the name is no version. */
private fun plain(title: String): Boolean = title.trim().removePrefix(bareName(title)).let { it.isBlank() || GUESTS.containsMatchIn(it) }

/**
 * [all] and [songs] as one list for the words [query]:
 * an artist YouTube put first whose name holds the words, or an album called exactly that, stays on top;
 * then every song of that name, those by artists in [mine] (small letters) first and a song before its versions;
 * then the rest in YouTube's order. Where no song has the name, the best of [songs] that holds every word goes first.
 * The same list comes back when there is nothing to change.
 */
internal fun searchTogether(all: List<ProviderHomeCard>, songs: List<ProviderHomeCard>, query: String, mine: Set<String> = emptySet()): List<ProviderHomeCard> {
    val wanted = searchWords(query); if (wanted.isEmpty()) return all
    val asked = nameKey(query); val whole = lyricsNormalize(query)
    fun holds(card: ProviderHomeCard) = searchWords(card.title + " " + card.subtitle).containsAll(wanted)
    fun song(card: ProviderHomeCard) = card.videoId != null && shelfOf(card) == SearchShelf.Songs
    fun named(card: ProviderHomeCard): Boolean {
        if (!song(card)) return false
        val name = lyricsNormalize(bareName(card.title)); val by = lyricsNormalize(playerArtistLabel(card.subtitle))
        return nameKey(card.title) == asked || lyricsNormalize(card.title) == whole || by.isNotEmpty() && (name + by == whole || by + name == whole)
    }
    val top = all.firstOrNull()?.takeIf { first -> when (first.kind) {
        CatalogKind.Artist -> searchWords(first.title).containsAll(wanted)
        CatalogKind.Album -> lyricsNormalize(first.title) == whole
        else -> false
    } }
    val rest = if (top == null) all else all.drop(1)
    val called = (rest.take(1) + songs + rest).filter(::named).distinctBy { it.videoId }
        .sortedBy { card -> (if (artistsOf(card).any(mine::contains)) 0 else 2) + (if (plain(card.title)) 0 else 1) }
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
    if (cards.any { shelfOf(it) == SearchShelf.Songs && holds(it) } || cards.any { it.kind == CatalogKind.Artist && searchWords(it.title).containsAll(wanted) }) return emptySet()
    return cards.filter { it.kind == CatalogKind.Song && it.musicVideo && holds(it) }.mapTo(LinkedHashSet()) { it.key() }
}

private const val MINE_PLAYS = 3
private const val MINE_LIMIT = 300
/** The artists this listener comes back to, in small letters; empty without listening history. Never sent anywhere. */
internal suspend fun listenedArtists(context: Context, provider: YouTubeMusicProvider): Set<String> = withContext(Dispatchers.IO) {
    suspendCatching {
        val container = AppContainer.get(context); container.stateReady.await()
        val scopes = encoreScopes(provider.storageScopeKey())
        val ever = EncorePeriod.containing(EncoreRange.All, LocalDate.now(), java.time.DayOfWeek.MONDAY, container.encore.historyStart(scopes))
        container.encore.top(scopes, ever, EncoreKind.ARTIST, EncoreSort.Plays, MINE_LIMIT).filter { it.plays >= MINE_PLAYS }.mapTo(HashSet()) { it.title.lowercase() }
    }.getOrDefault(emptySet())
}
