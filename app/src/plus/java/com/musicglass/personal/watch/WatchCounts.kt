package com.musicglass.personal.watch

import androidx.compose.runtime.Immutable
import java.text.NumberFormat
import java.util.Locale

/** The likes and dislikes of a video as the screen shows them: [likes] in words, "" when nobody told; [guessed] likes are an outside guess. */
@Immutable internal data class RatedCounts(val likes: String, val dislikes: Long?, val guessed: Long?)

/**
 * What [details] and [votes] said when the video was opened, moved by the user's own say since then, which is [now]. What was
 * liked or disliked already is in the count, so taking it back lowers it. Nothing is asked again, and since this is reckoned
 * from the rating, a rating YouTube did not take puts both counts back by itself.
 */
internal fun ratedCounts(details: WatchDetails?, votes: VideoVotes?, now: Rating): RatedCounts {
    val had = details?.rating ?: Rating.None; fun by(what: Rating) = (if (now == what) 1 else 0) - if (had == what) 1 else 0
    return RatedCounts(movedBy(details?.likes.orEmpty(), by(Rating.Up)), votes?.dislikes?.let { (it + by(Rating.Down)).coerceAtLeast(0) }, votes?.likes?.takeIf { it > 0 }?.let { (it + by(Rating.Up)).coerceAtLeast(0) })
}

/** Every digit written out, with or without marks between the thousands; "1.2K" and "1,2 mil" are not. */
private val WRITTEN_OUT = Regex("\\p{Nd}+|\\p{Nd}{1,3}([.,'’\\s\\u00a0\\u202f]\\p{Nd}{2,3})+")
/** The count [words], one more or less. One more changes nothing that can be seen of "1.2K", and a count nobody told stays untold. */
internal fun movedBy(words: String, by: Int, locale: Locale = Locale.getDefault()): String {
    val said = words.trim(); if (by == 0 || !WRITTEN_OUT.matches(said)) return words
    val to = (said.filter(Char::isDigit).toLongOrNull() ?: return words) + by
    return when { to <= 0 -> ""; said.all(Char::isDigit) && said.length < 4 && to >= 1_000 -> shortNumber(to, locale); said.all(Char::isDigit) -> to.toString(); else -> NumberFormat.getIntegerInstance(locale).format(to) }
}
