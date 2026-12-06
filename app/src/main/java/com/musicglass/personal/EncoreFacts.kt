package com.musicglass.personal

import androidx.compose.runtime.Immutable
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/*
 * The lower half of the Encore page (0.46.0), worked out from what is kept: what was played most in each day and hour, the facts
 * only this listener has, and the milestones with the day each was reached. Pure; EncoreRepository reads.
 */

/** An hour of the day: how long was listened in it, and what was played most. */
@Immutable internal data class EncoreHour(val ms: Long, val most: EncoreItem?)

/** A picture a fact is told with. */
@Immutable internal data class EncorePic(val key: String, val url: String?)

/** A fact as its card needs it. Each kind acts out what it says. */
@Immutable internal sealed interface EncoreFact {
    /** What a tap opens. */
    val song: EncoreItem?
    data class Repeat(override val song: EncoreItem, val times: Int, val day: LocalDate) : EncoreFact
    data class Late(override val song: EncoreItem, val time: LocalTime) : EncoreFact
    data class Session(override val song: EncoreItem, val songs: Int, val first: String, val last: String, val day: LocalDate, val pics: List<EncorePic>) : EncoreFact
    data class Skipped(override val song: EncoreItem, val times: Int) : EncoreFact
    data class Met(val artist: EncoreItem, val ms: Long) : EncoreFact { override val song get() = artist }
    data class Finished(override val song: EncoreItem, val percent: Int) : EncoreFact
    data class Streak(override val song: EncoreItem?, val days: Int, val pics: List<EncorePic>) : EncoreFact
    data class Kind(val personality: EncorePersonality, override val song: EncoreItem?, val pics: List<EncorePic>) : EncoreFact
}

/** A song of these plays as a top list has it. */
private fun List<ToyPlay>.item(play: ToyPlay): EncoreItem { val mine = filter { it.key == play.key }
    return EncoreItem(EncoreKind.SONG, play.key, play.title, play.artist, play.artwork ?: mine.firstNotNullOfOrNull { it.artwork }, mine.size, mine.sumOf { it.listenedMs }) }

/** What was played most among [rows]: by album where it is known, like a day's cover. */
internal fun encoreMost(rows: List<ToyPlay>): EncoreItem? {
    val songs = rows.groupBy { it.key }.values.maxByOrNull { p -> p.sumOf { it.listenedMs } * 1000 + p.size } ?: return null
    val album = rows.filter { !it.album.isNullOrBlank() }.groupBy { encoreAlbumKey(it.album!!, it.albumId, it.artist) }.values.maxByOrNull { p -> p.sumOf { it.listenedMs } * 1000 + p.size }
    fun weight(p: List<ToyPlay>) = p.sumOf { it.listenedMs } * 1000 + p.size
    val song = songs.first()
    return if (album != null && weight(album) >= weight(songs)) album.first().let { EncoreItem(EncoreKind.ALBUM, encoreAlbumKey(it.album!!, it.albumId, it.artist), it.album, it.artist, it.artwork ?: album.firstNotNullOfOrNull { a -> a.artwork }, album.size, album.sumOf { a -> a.listenedMs }) }
    else EncoreItem(EncoreKind.SONG, song.key, song.title, song.artist, song.artwork ?: songs.firstNotNullOfOrNull { it.artwork }, songs.size, songs.sumOf { it.listenedMs })
}

/** The 24 hours: the time from Encore's own hours, the cover from the plays. */
internal fun encoreHours(hours: LongArray, rows: List<ToyPlay>, zone: ZoneId): List<EncoreHour> {
    val at = rows.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).hour }
    return List(24) { EncoreHour(hours[it], at[it]?.let(::encoreMost)) }
}

/** Everything worth saying about [summary]'s period, most telling first. A fact with too little behind it is left out. */
internal fun encoreFacts(summary: EncoreSummary, rows: List<ToyPlay>, met: List<EncoreItem>, zone: ZoneId): List<EncoreFact> {
    if (rows.isEmpty()) return emptyList()
    val facts = ArrayList<EncoreFact>()
    fun day(p: ToyPlay) = Instant.ofEpochMilli(p.at).atZone(zone).toLocalDate()
    fun time(p: ToyPlay) = Instant.ofEpochMilli(p.at).atZone(zone).toLocalTime()
    val byDay = rows.groupBy(::day)
    val repeat = rows.groupBy { day(it) to it.key }.maxByOrNull { it.value.size }
    if (repeat != null && repeat.value.size > 2) facts += EncoreFact.Repeat(rows.item(repeat.value.first()), repeat.value.size, repeat.key.first)
    rows.filter { time(it).hour < NIGHT_ENDS }.maxByOrNull { time(it) }?.let { facts += EncoreFact.Late(rows.item(it), time(it).withSecond(0).withNano(0)) }
    toySessions(rows).maxByOrNull { it.size }?.takeIf { it.size >= SESSION_LEAST }?.let { s ->
        facts += EncoreFact.Session(rows.item(s.first()), s.size, s.first().title, s.last().title, day(s.first()), s.take(SESSION_PICS).map { EncorePic(it.key, it.artwork) }) }
    rows.filter { it.ended == EncoreEnded.SKIPPED }.groupBy { it.key }.maxByOrNull { it.value.size }?.value?.takeIf { it.size > 1 }?.let { facts += EncoreFact.Skipped(rows.item(it.first()), it.size) }
    met.firstOrNull()?.let { facts += EncoreFact.Met(it, it.listenedMs) }
    summary.habits.completion?.let { share ->
        val shown = facts.mapNotNullTo(HashSet()) { it.song?.key }; val songs = summary.top(EncoreKind.SONG)
        (songs.firstOrNull { it.key !in shown } ?: songs.firstOrNull())?.let { facts += EncoreFact.Finished(it, Math.round(share * 100)) } }
    if (summary.period.range != EncoreRange.Day && summary.habits.streakDays >= STREAK_LEAST) {
        val days = encoreStreakRun(summary.daily); val pics = days.take(STREAK_PICS).mapNotNull { d -> byDay[d]?.let(::encoreMost) }
        facts += EncoreFact.Streak(pics.firstOrNull(), summary.habits.streakDays, pics.map { EncorePic(it.key, it.artwork) }) }
    summary.personality?.let { kind ->
        val artists = summary.top(EncoreKind.ARTIST)
        val pics = when (kind) { EncorePersonality.Loyal -> artists.take(1); EncorePersonality.Explorer -> met.take(5); else -> listOfNotNull(encoreMost(rows.filter { time(it).hour.let { h -> if (kind == EncorePersonality.NightOwl) h >= 22 || h < 4 else h in 5..8 } })) }
        facts += EncoreFact.Kind(kind, pics.firstOrNull(), pics.map { EncorePic(it.key, it.artwork) }) }
    return facts
}
private const val NIGHT_ENDS = 5; private const val SESSION_LEAST = 5; private const val SESSION_PICS = 12; private const val STREAK_LEAST = 4; private const val STREAK_PICS = 9

/** The days of the longest run at or over [floor], the first of equals. */
internal fun encoreStreakRun(daily: Map<LocalDate, Long>, floor: Long = ENCORE_STREAK_MS): List<LocalDate> {
    var best = emptyList<LocalDate>(); var run = ArrayList<LocalDate>()
    for (day in daily.filterValues { it >= floor }.keys.sorted()) { if (run.lastOrNull()?.plusDays(1) != day) run = ArrayList(); run += day; if (run.size > best.size) best = run.toList() }
    return best
}

// ---- milestones

internal enum class CoinKind(val marks: List<Int>) { Hours(listOf(10, 100, 1000)), Plays(listOf(100, 1000, 10_000)), Artists(listOf(10, 100)), Days(listOf(3, 7, 30)) }
/** One milestone: [reached] names the day it was; without one it is [value] of the way there. */
@Immutable internal data class EncoreCoin(val kind: CoinKind, val mark: Int, val reached: LocalDate?, val value: Int)

/** What each day of all that is kept adds: plays, time and artists not heard before it. */
internal class CoinDay(val day: LocalDate, val plays: Int, val ms: Long, val artists: Int)

/** Every milestone reached, the last first, and then the next of each kind, the nearest first. */
internal fun encoreCoins(days: List<CoinDay>): List<EncoreCoin> {
    val got = LinkedHashMap<Pair<CoinKind, Int>, LocalDate>(); var ms = 0L; var plays = 0; var artists = 0; var run = 0; var best = 0; var last: LocalDate? = null
    fun reached(kind: CoinKind, value: Int, day: LocalDate) = kind.marks.forEach { if (value >= it) got.getOrPut(kind to it) { day } }
    for (d in days.sortedBy { it.day }) {
        ms += d.ms; plays += d.plays; artists += d.artists
        if (d.ms >= ENCORE_STREAK_MS) { run = if (last?.plusDays(1) == d.day) run + 1 else 1; last = d.day; best = maxOf(best, run) }
        reached(CoinKind.Hours, (ms / 3_600_000).toInt(), d.day); reached(CoinKind.Plays, plays, d.day); reached(CoinKind.Artists, artists, d.day); reached(CoinKind.Days, best, d.day)
    }
    fun value(kind: CoinKind) = when (kind) { CoinKind.Hours -> (ms / 3_600_000).toInt(); CoinKind.Plays -> plays; CoinKind.Artists -> artists; CoinKind.Days -> best }
    val next = CoinKind.entries.mapNotNull { kind -> kind.marks.firstOrNull { kind to it !in got }?.let { EncoreCoin(kind, it, null, value(kind)) } }
    return got.map { (k, day) -> EncoreCoin(k.first, k.second, day, value(k.first)) }.sortedWith(compareByDescending<EncoreCoin> { it.reached }.thenByDescending { it.mark }) + next.sortedByDescending { it.value.toFloat() / it.mark }
}

/** The lower half of one period. */
@Immutable internal class EncoreMore(val period: EncorePeriod,
    /** What was played most in each bar's time, and in each day. */
    val covers: Map<LocalDate, EncoreItem>, val days: Map<LocalDate, EncoreItem>,
    val hours: List<EncoreHour>, val facts: List<EncoreFact>, val coins: List<EncoreCoin>, val onThisDay: List<EncoreItem>,
    /** Each with the day it was last played. */
    val forgotten: List<Pair<EncoreItem, LocalDate>>)
