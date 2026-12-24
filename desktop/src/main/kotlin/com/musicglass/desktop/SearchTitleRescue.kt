package com.musicglass.desktop

/*
 * Owner, 11 December 2026: a song's title alone often misses the song ("after dark" without Mr.Kitty's, "everything is
 * romantic" without Charli XCX's), on YouTube Music itself too. When nothing in the answer carries the title typed,
 * YouTube Music's own suggestions name the artist that goes with it ("after dark mr kitty"), and that search is asked;
 * failing that, the Videos answer, where some songs exist only as an official audio or music video. Title matches go
 * first, songs this PC already knows first among them. Nothing is dropped, and nothing goes anywhere new: the same
 * words go to the same YouTube Music the search box already asks.
 *
 * The phone's SearchTitleRescue.kt (phone-0.46.0), with the same rules, and two differences the owner's brief asks for:
 * accents are left out when titles are compared, and a search makes at most two extra requests.
 */

/** How many of the answer's first rows are read for the title. */
internal const val TITLE_RESCUE_DEPTH = 8

/** At most this many extra requests for one search (the suggestions count as one). */
internal const val TITLE_RESCUE_REQUESTS = 2

private val BRACKETED = Regex("\\s*[\\[(][^\\])]*[\\])]")
private val FEATURING = Regex("\\s+(?:feat\\.?|ft\\.?|featuring)\\s.*$", RegexOption.IGNORE_CASE)
private val TITLE_WORD = Regex("[\\p{L}\\p{N}]+")
private val MARKS = Regex("\\p{M}+")

/** Lower case, accents taken off ("Beyoncé" → "beyonce"). */
private fun plain(text: String): String =
    MARKS.replace(java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKD), "").lowercase(java.util.Locale.ROOT)

/** A title as compared: brackets ("(Official Audio)", "[feat. …]") and a trailing "feat. …" left out, then only letters and digits. */
internal fun titleKey(text: String): String = lyricsNormalize(plain(text.replace(BRACKETED, "").replace(FEATURING, ""))).ifEmpty { lyricsNormalize(plain(text)) }

private fun titleWords(text: String): List<String> = TITLE_WORD.findAll(plain(text)).map { it.value }.toList()

/**
 * The row is what was typed: its title is the query, or the words the two do not share are all words of its second
 * line, the artist ("after dark mr kitty" for After Dark by Mr.Kitty; "Charli xcx - Everything is romantic" for
 * "everything is romantic"), with at least half the query's words in the title. Any kind counts, so an artist or album
 * typed by name never sets off the rescue.
 */
internal fun matchesTitle(card: ProviderHomeCard, query: String): Boolean {
    val asked = titleKey(query)
    val title = titleKey(card.title)
    if (asked.isEmpty() || title.isEmpty()) return false
    if (title == asked) return true
    val queryWords = titleWords(query)
    val titleWords = titleWords(card.title.replace(BRACKETED, "").replace(FEATURING, ""))
    val shared = queryWords.count { it in titleWords }
    if (shared * 2 < queryWords.size || shared == 0) return false
    val second = titleWords(card.subtitle).toSet()
    return (queryWords - titleWords.toSet()).all { it in second } && (titleWords - queryWords.toSet()).all { it in second }
}

internal fun hasTitleMatch(cards: List<ProviderHomeCard>, query: String): Boolean =
    cards.take(TITLE_RESCUE_DEPTH).any { it.videoId != null && matchesTitle(it, query) }

/** Words that make a suggestion another version of the song rather than the song's artist. */
private val VERSION_WORDS = setOf("lyrics", "lyric", "remix", "slowed", "sped", "reverb", "live", "cover", "karaoke",
    "instrumental", "hour", "tiktok", "edit", "version", "acoustic", "nightcore", "8d", "bass", "boosted", "mashup", "audio", "video")

/** The first suggestion that is the query with words added after it ("after dark" → "after dark mr kitty"), not a version of it. */
internal fun titleRescueQuery(suggestions: List<String>, query: String): String? {
    val asked = titleWords(query)
    if (asked.isEmpty()) return null
    return suggestions.firstOrNull { text ->
        val words = titleWords(text)
        words.size > asked.size && words.subList(0, asked.size) == asked && words.drop(asked.size).none { it in VERSION_WORDS }
    }
}

/**
 * Title matches first: those this PC knows ([known] video ids: played, liked, downloaded), then [preferred] (what the
 * suggestion said was meant), then the other title matches, each in their order; then everything else as YouTube
 * Music ordered it. An artist, album or playlist named exactly as typed keeps the top. The same list comes back when
 * nothing moves.
 */
internal fun rankByTitle(cards: List<ProviderHomeCard>, query: String, known: Set<String>, preferred: Set<String> = emptySet()): List<ProviderHomeCard> {
    val head = cards.firstOrNull()?.takeIf { it.videoId == null && titleKey(it.title) == titleKey(query) }
    val body = if (head == null) cards else cards.drop(1)
    fun rank(card: ProviderHomeCard) = when {
        card.videoId == null || !matchesTitle(card, query) -> 3
        card.videoId in known -> 0
        card.key() in preferred -> 1
        else -> 2
    }
    val ranked = listOfNotNull(head) + body.sortedBy(::rank)
    return if (ranked.map { it.key() } == cards.map { it.key() }) cards else ranked
}

/**
 * The rescue itself, for the first page of a search. [suggest] gives YouTube Music's suggestions for the words (null
 * when it failed or suggestions are off), [songs] the Songs answer for other words, [videos] the Videos answer for the
 * query; each answers null when its request failed. When no song or video in the first rows carries the title, the
 * suggestion naming an artist is searched and its title matches go first; when that finds nothing, the Videos answer
 * is asked, within [TITLE_RESCUE_REQUESTS] extra requests in all. When a song or video already carries the title,
 * nothing is asked and nothing changes (the owner's brief; the phone also looks further when the title shown is
 * another artist's). An artist, album or playlist named exactly as typed leaves the
 * answer alone. A failed request leaves the answer as it was.
 */
internal suspend fun rescueTitleSearch(
    query: String,
    cards: List<ProviderHomeCard>,
    known: Set<String>,
    suggest: (suspend (String) -> List<String>?)?,
    songs: suspend (String) -> List<ProviderHomeCard>?,
    videos: suspend (String) -> List<ProviderHomeCard>?,
): List<ProviderHomeCard> {
    if (titleKey(query).length < 2) return cards
    if (cards.firstOrNull()?.let { it.videoId == null && titleKey(it.title) == titleKey(query) } == true) return cards
    if (hasTitleMatch(cards, query)) return cards
    var asked = 0
    val found = mutableListOf<ProviderHomeCard>()
    if (suggest != null) {
        asked++
        titleRescueQuery(suggest(query).orEmpty(), query)?.let { better ->
            asked++
            songs(better).orEmpty().take(TITLE_RESCUE_DEPTH).filterTo(found) { it.videoId != null && matchesTitle(it, query) && matchesTitle(it, better) }
        }
    }
    if (found.isEmpty() && asked < TITLE_RESCUE_REQUESTS)
        videos(query).orEmpty().take(TITLE_RESCUE_DEPTH).filterTo(found) { it.videoId != null && matchesTitle(it, query) }
    if (found.isEmpty()) return cards
    val keys = found.mapTo(HashSet()) { it.key() }
    val merged = found.distinctBy { it.key() } + cards.filterNot { it.key() in keys }
    return rankByTitle(merged, query, known, keys)
}
