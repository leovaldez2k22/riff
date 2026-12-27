package com.musicglass.desktop

import com.musicglass.data.encore.CoinKind
import com.musicglass.data.encore.EncoreBar
import com.musicglass.data.encore.EncoreCoin
import com.musicglass.data.encore.EncoreItem
import com.musicglass.data.encore.EncoreKind
import com.musicglass.data.encore.EncoreRange
import com.musicglass.data.encore.EncoreSummary
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * What Encore's cards say. 28 December 2026: several still said what the design's sample page said ("14 days in a row"),
 * spoke of the week on every page, and read only the first seven bars, so a month's biggest day was always in its first week.
 */
internal fun encoreRangeWord(range: EncoreRange): String = when (range) {
    EncoreRange.Day -> "day"
    EncoreRange.Week -> "week"
    EncoreRange.Month -> "month"
    EncoreRange.Year -> "year"
    EncoreRange.All -> "history"
}

/** "this week"; "of all time" for the page of everything. */
internal fun encoreThisRange(range: EncoreRange): String = when (range) {
    EncoreRange.Day -> "that day"
    EncoreRange.All -> "of all time"
    else -> "this ${encoreRangeWord(range)}"
}

private fun EncoreBar.spanWord(range: EncoreRange): String {
    val span = opens
    return when {
        range == EncoreRange.Week || range == EncoreRange.Month || span == null -> "day"
        ChronoUnit.DAYS.between(span.start, span.end) > 31 -> "year"
        else -> "month"
    }
}

internal fun encoreBiggestWord(summary: EncoreSummary?): String = summary?.bars?.firstOrNull()?.spanWord(summary.period.range) ?: "day"

/** One card for each bar of the period; none for a single day, whose bars are its hours and stand on the clock beside it. */
internal fun encoreBarCards(summary: EncoreSummary?): List<EncoreGalleryDay> {
    val range = summary?.period?.range ?: return emptyList()
    if (range == EncoreRange.Day) return emptyList()
    val bars = summary.bars
    val most = bars.maxOfOrNull { it.listenedMs }?.coerceAtLeast(1L) ?: 1L
    val peak = bars.indices.maxByOrNull { bars[it].listenedMs } ?: 0
    return bars.mapIndexed { index, bar ->
        val month = bar.start.month.getDisplayName(TextStyle.FULL, Locale.US)
        val (full, short) = when (bar.spanWord(range)) {
            "year" -> "${bar.start.year}" to "${bar.start.year}"
            "month" -> (if (range == EncoreRange.All) "$month ${bar.start.year}" else month) to bar.start.month.getDisplayName(TextStyle.SHORT, Locale.US)
            else -> if (range == EncoreRange.Month) "${bar.start.dayOfMonth} $month" to "${bar.start.dayOfMonth}"
                else bar.start.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US) to bar.start.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
        }
        val end = bar.opens?.end ?: bar.start.plusDays(1)
        // A month stands with the cover of its longest day.
        val cover = summary.calendarCovers.filterKeys { !it.isBefore(bar.start) && it.isBefore(end) }
            .maxByOrNull { (day, item) -> summary.calendar[day] ?: item.listenedMs }?.value?.artwork
        EncoreGalleryDay(full, short, encoreShortTime(bar.listenedMs), (bar.listenedMs.toFloat() / most).coerceIn(0.08f, 1f), cover.orEmpty(), selected = index == peak)
    }
}

/** The cards of "Only you did this"; what the history cannot tell is left out instead of guessed. */
internal fun encoreFacts(summary: EncoreSummary?): List<EncoreGalleryFact> {
    summary ?: return emptyList()
    val habits = summary.habits
    val songs = summary.top(EncoreKind.SONG)
    val top = songs.firstOrNull()
    val albumCover = summary.top(EncoreKind.ALBUM).firstOrNull()?.artwork
    val title = habits.mostRepeatedTitle ?: top?.takeIf { it.plays > 1 }?.title
    val times = if (habits.mostRepeatedTitle != null) habits.mostRepeatedPlays else top?.plays ?: 0
    return listOfNotNull(
        title?.takeIf { times > 1 }?.let {
            // Its own cover: the song heard longest is often another one than the song repeated most.
            EncoreGalleryFact("repeat", "You played ", it, if (times == 2) " twice." else " $times times.",
                if (habits.mostRepeatedTitle != null && summary.period.range != EncoreRange.Day) "Your most repeated song in one day" else "Your most repeated song",
                listOfNotNull(songs.firstOrNull { song -> song.title == it }?.artwork ?: top?.artwork))
        },
        summary.goldenHour?.let { EncoreGalleryFact("night", "Peak listening around ", encore12HourLabel(it), ".", "Your golden hour", listOfNotNull(albumCover ?: top?.artwork)) },
        habits.longestSessionPlays.takeIf { it > 1 }?.let {
            EncoreGalleryFact("session", "$it songs without a break.", "", "", encoreShortTime(habits.longestSessionMs), songs.mapNotNull(EncoreItem::artwork).take(11))
        },
    )
}

internal fun encoreFactsLine(count: Int, range: EncoreRange): String =
    "${listOf("One thing", "Two things").getOrElse(count - 1) { "Three things" }} nobody else\u2019s ${encoreRangeWord(range)} had"

internal fun encoreCoinUnit(kind: CoinKind, mark: Int): String = when (kind) {
    CoinKind.Hours -> if (mark == 1) "hour" else "hours"
    CoinKind.Plays -> if (mark == 1) "play" else "plays"
    CoinKind.Artists -> if (mark == 1) "artist" else "artists"
    CoinKind.Days -> "days in a row"
}

/** What is left to the next coin: "48 more plays". */
internal fun encoreCoinToGo(coin: EncoreCoin): String {
    val left = (coin.mark - coin.value).coerceAtLeast(1)
    return if (coin.kind == CoinKind.Days) "%,d more %s in a row".format(left, if (left == 1) "day" else "days")
        else "%,d more %s".format(left, encoreCoinUnit(coin.kind, left))
}

internal fun encoreCoinSoFar(coin: EncoreCoin): String = "%,d of %,d so far".format(coin.value, coin.mark)

internal fun encoreTopSongs(count: Int): String = if (count == 1) "Play your top song" else "Play your top $count"

internal fun encoreTopSongsLine(count: Int, range: EncoreRange): String = when (range) {
    EncoreRange.All -> if (count == 1) "Your top song of all time" else "Your top $count songs of all time, in order"
    else -> if (count == 1) "Your top song of the ${encoreRangeWord(range)}" else "Your top $count songs of the ${encoreRangeWord(range)}, in order"
}

/** "12% of this week": the part of the period's listening this one took; null when it is under one in a hundred. */
internal fun encoreShare(item: EncoreItem, summary: EncoreSummary?): String? {
    val all = summary?.listenedMs?.takeIf { it > 0 } ?: return null
    return (item.listenedMs * 100 / all).toInt().takeIf { it in 1..100 }?.let { "$it%" }
}
