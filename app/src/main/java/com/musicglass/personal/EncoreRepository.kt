// Lint does not follow query(...).use { } and reports each cursor as unclosed. Every cursor in this file is closed by use.
@file:SuppressLint("Recycle")

package com.musicglass.personal

import android.annotation.SuppressLint
import android.database.sqlite.SQLiteDatabase
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Feature 12, sections 12.2 and 12.6: what the Encore page shows, read from the daily totals EncoreStore.kt keeps
 * (and, for the habits, from the plays themselves). Every function here reads the database: call off the main thread.
 */

internal enum class EncoreRange { Day, Week, Month, Year, All }

/** A period of local days, [start] inclusive, [end] exclusive. "All time" starts on the first day history has. */
internal data class EncorePeriod(val range: EncoreRange, val start: LocalDate, val end: LocalDate) {
    val days: Long get() = ChronoUnit.DAYS.between(start, end)

    fun previous(): EncorePeriod? = when (range) {
        EncoreRange.Day -> EncorePeriod(range, start.minusDays(1), start)
        EncoreRange.Week -> EncorePeriod(range, start.minusWeeks(1), start)
        EncoreRange.Month -> EncorePeriod(range, start.minusMonths(1), start)
        EncoreRange.Year -> EncorePeriod(range, start.minusYears(1), start)
        EncoreRange.All -> null
    }

    /** The next period, or null when it would start after [today]. */
    fun next(today: LocalDate): EncorePeriod? = when (range) {
        EncoreRange.All -> null
        else -> EncorePeriod(range, end, when (range) {
            EncoreRange.Day -> end.plusDays(1); EncoreRange.Week -> end.plusWeeks(1); EncoreRange.Month -> end.plusMonths(1)
            else -> end.plusYears(1)
        }).takeIf { !it.start.isAfter(today) }
    }

    fun contains(day: LocalDate) = !day.isBefore(start) && day.isBefore(end)

    companion object {
        /** The [range] that holds [day]; weeks start on [firstDay] (the locale's, `WeekFields.of(Locale)`). */
        fun containing(range: EncoreRange, day: LocalDate, firstDay: DayOfWeek, historyStart: LocalDate?): EncorePeriod = when (range) {
            EncoreRange.Day -> EncorePeriod(range, day, day.plusDays(1))
            EncoreRange.Week -> day.with(TemporalAdjusters.previousOrSame(firstDay)).let { EncorePeriod(range, it, it.plusWeeks(1)) }
            EncoreRange.Month -> day.withDayOfMonth(1).let { EncorePeriod(range, it, it.plusMonths(1)) }
            EncoreRange.Year -> day.withDayOfYear(1).let { EncorePeriod(range, it, it.plusYears(1)) }
            EncoreRange.All -> EncorePeriod(range, minOf(historyStart ?: day, day), day.plusDays(1))
        }

        fun firstDayOfWeek(locale: Locale = Locale.getDefault()): DayOfWeek = WeekFields.of(locale).firstDayOfWeek
    }
}

/** A song, album, artist or genre in a top list. [movement]: places gained on the previous period, null when new. */
internal data class EncoreItem(val kind: String, val key: String, val title: String, val subtitle: String, val artwork: String?,
    val plays: Int, val listenedMs: Long, val movement: Int? = null, val wasRanked: Boolean = false) {
    /** A song played from YouTube Music, as a track to play again; null for a file on the phone. */
    fun track(): ProviderTrack? = key.takeIf { kind == EncoreKind.SONG && it.startsWith("yt:") }?.removePrefix("yt:")
        ?.let { ProviderTrack(it, title, subtitle, artwork ?: providerArtworkUrl(it)) }
}

/** "Your history with this": what [EncoreRepository.history] finds for one song, album or artist. */
internal data class EncoreHistory(val title: String, val subtitle: String, val artwork: String?, val firstDay: LocalDate, val plays: Int,
    val listenedMs: Long, val bars: List<EncoreBar>, val rankThisYear: Int?)

/** One bar of the listening chart. [opens] is the period a tap opens (a day, a month, a year), if any. */
internal data class EncoreBar(val start: LocalDate, val hour: Int?, val listenedMs: Long, val opens: EncorePeriod?)

internal data class EncoreHabits(
    /** The longest run of days in the period with at least [ENCORE_STREAK_MS] each. */
    val streakDays: Int,
    val longestSessionPlays: Int, val longestSessionMs: Long,
    /** The share of time on artists first heard in this period; null when history starts inside it. */
    val discovery: Float?,
    /** Songs finished rather than skipped; null when no play has ended. */
    val completion: Float?,
    val mostRepeatedTitle: String?, val mostRepeatedPlays: Int,
    val sources: Map<String, Int>)

internal enum class EncorePersonality { NightOwl, EarlyBird, Loyal, Explorer }

internal enum class EncoreMilestone { Hours10, Hours100, Hours1000, Play1000, Streak30, Artists100 }

internal enum class EncoreSort { Minutes, Plays }

internal data class EncoreSummary(
    val period: EncorePeriod,
    val listenedMs: Long,
    /** Some plays came from before Encore recorded listening time; their time is estimated. */
    val estimated: Boolean,
    val plays: Int, val songs: Int, val artists: Int, val albums: Int,
    val previousListenedMs: Long?,
    val bars: List<EncoreBar>,
    val hours: LongArray,
    /** 7 × 24, rows from the week's first day; only for a week or longer. */
    val weekHours: List<LongArray>?,
    /** By sort, then kind (song, album, artist, genre): up to [ENCORE_TOP_LIMIT] each. */
    val tops: Map<EncoreSort, Map<String, List<EncoreItem>>>,
    val habits: EncoreHabits,
    val calendar: Map<LocalDate, Long>,
    val goldenHour: Int?,
    val personality: EncorePersonality?,
    val milestones: List<EncoreMilestone>,
    val historyStart: LocalDate?,
    /** The period before up to the same point, when this one still runs; otherwise the same as [previousListenedMs]. */
    val previousSoFarMs: Long? = previousListenedMs,
    /** True while the period still runs. */
    val running: Boolean = false,
    /** Listening per day, for every range. */
    val daily: Map<LocalDate, Long> = calendar) {
    val empty get() = plays == 0 && listenedMs == 0L
    fun top(kind: String, sort: EncoreSort = EncoreSort.Minutes) = tops[sort]?.get(kind).orEmpty()
}

/** Debug builds only: an invented listener's scope, shown in Encore's place so its pages can be looked at with a year in them. Set by src/debug. */
@Volatile internal var encoreSampleScope: String? = null

/** Whose plays Encore reads: the signed-in [account]'s (once verified) and the phone's own files. */
internal fun encoreScopes(account: String): List<String> = encoreSampleScope?.takeIf { BuildConfig.DEBUG }?.let(::listOf)
    ?: listOfNotNull(account.takeIf { it != UNVERIFIED_SCOPE_KEY }, DEVICE_LOCAL_SCOPE_KEY)

internal const val ENCORE_TOP_LIMIT = 100
internal const val ENCORE_STREAK_MS = 10 * 60_000L
internal const val ENCORE_SESSION_GAP_MS = 20 * 60_000L
/** Plays recorded before listening time was kept count as this much, or their length if shorter. */
internal const val ENCORE_ESTIMATE_MS = 3 * 60_000L
internal const val ENCORE_GENRE_KIND = "genre"
/** The most months the page shows day by day, the latest first. */
internal const val ENCORE_CALENDAR_MONTHS = 12L

/** "Night owl" and the rest, from the hours and habits; null when nothing stands out. Rules shown under the label. */
internal fun encorePersonality(hours: LongArray, discovery: Float?, topArtistShare: Float?): EncorePersonality? {
    val total = hours.sum().takeIf { it > 0 } ?: return null
    val night = (listOf(22, 23, 0, 1, 2, 3).sumOf { hours[it] }).toFloat() / total
    val morning = (5..8).sumOf { hours[it] }.toFloat() / total
    return when {
        night > .40f -> EncorePersonality.NightOwl
        morning > .30f -> EncorePersonality.EarlyBird
        (topArtistShare ?: 0f) > .25f -> EncorePersonality.Loyal
        (discovery ?: 0f) > .30f -> EncorePersonality.Explorer
        else -> null
    }
}

/** The longest run of consecutive days at or over [floor]. */
internal fun encoreStreak(daily: Map<LocalDate, Long>, floor: Long = ENCORE_STREAK_MS): Int {
    var best = 0; var run = 0; var last: LocalDate? = null
    for (day in daily.filterValues { it >= floor }.keys.sorted()) {
        run = if (last != null && last.plusDays(1) == day) run + 1 else 1
        best = maxOf(best, run); last = day
    }
    return best
}

/** A play as the habits read it. */
internal data class EncorePlay(val playedAt: Long, val mediaId: String, val title: String, val listenedMs: Long, val durationMs: Long?,
    val ended: Int, val source: String?)

/** Plays without a gap of more than [ENCORE_SESSION_GAP_MS] between one's end and the next's start: (plays, time). */
internal fun encoreLongestSession(plays: List<EncorePlay>): Pair<Int, Long> {
    var best = 0 to 0L; var count = 0; var time = 0L; var lastEnd = Long.MIN_VALUE
    for (play in plays.sortedBy { it.playedAt }) {
        val heard = when {
            play.listenedMs > 0 -> play.listenedMs
            play.ended == EncoreEnded.PLAYING -> minOf(play.durationMs ?: ENCORE_ESTIMATE_MS, ENCORE_ESTIMATE_MS)
            else -> 0L
        }
        if (play.playedAt - lastEnd > ENCORE_SESSION_GAP_MS) { count = 0; time = 0 }
        count++; time += heard; lastEnd = maxOf(lastEnd, play.playedAt + heard)
        if (count > best.first || (count == best.first && time > best.second)) best = count to time
    }
    return best
}

/** The milestones crossed between the lifetime totals before the period and at its end. */
internal fun encoreMilestones(before: Lifetime, after: Lifetime, streak: Int): List<EncoreMilestone> = buildList {
    fun crossed(b: Long, a: Long, mark: Long) = b < mark && a >= mark
    val hour = 3_600_000L
    if (crossed(before.listenedMs, after.listenedMs, 10 * hour)) add(EncoreMilestone.Hours10)
    if (crossed(before.listenedMs, after.listenedMs, 100 * hour)) add(EncoreMilestone.Hours100)
    if (crossed(before.listenedMs, after.listenedMs, 1000 * hour)) add(EncoreMilestone.Hours1000)
    if (crossed(before.plays.toLong(), after.plays.toLong(), 1000)) add(EncoreMilestone.Play1000)
    if (crossed(before.artists.toLong(), after.artists.toLong(), 100)) add(EncoreMilestone.Artists100)
    if (streak >= 30) add(EncoreMilestone.Streak30)
}

internal data class Lifetime(val listenedMs: Long, val plays: Int, val artists: Int)

/** Movement in rank against the previous period's list: places gained (negative when it fell), or null when new. */
internal fun encoreRanked(current: List<EncoreItem>, previous: List<EncoreItem>): List<EncoreItem> {
    val before = previous.withIndex().associate { encoreRankId(it.value) to it.index }
    return current.mapIndexed { index, item -> before[encoreRankId(item)]?.let { item.copy(movement = it - index, wasRanked = true) } ?: item.copy(movement = null) }
}

/** An artist's first credit is keyed by channel and the others by name, so a list compares artists by name. */
private fun encoreRankId(item: EncoreItem) = if (item.kind == EncoreKind.ARTIST) "artist:" + item.title.lowercase() else item.key

/** What makes one row of a top list: an artist seen both first and later in a song's credits has two keys and one name. */
private fun encoreGroup(kind: String) = if (kind == EncoreKind.ARTIST) "lower(title)" else "key"

/**
 * Reads Encore for one owner's plays and their phone's own files ([scopes]). [genres] gives an artist's genres when
 * the optional lookup (12.4) is on; null hides genres.
 */
internal class EncoreRepository(private val db: LibraryStateDb, private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val genres: ((List<String>) -> Map<String, List<String>>)? = null) {
    /** Plays per song (scope, YouTube id) on or after [day], for the cache's play-count rank (cache reduction stage 3). */
    fun songPlaysSince(day: String): Map<Pair<String, String>, Int> =
        db.readableDatabase.rawQuery("SELECT scope,key,SUM(plays) FROM stats_daily WHERE kind='song' AND day>=? AND key LIKE 'yt:%' GROUP BY scope,key HAVING SUM(plays)>0",
            arrayOf(day)).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0) to c.getString(1).removePrefix("yt:"), c.getInt(2)) } }

    private fun scopeIn(scopes: List<String>) = scopes.joinToString(",", "scope IN (", ")") { "?" }

    /** The first day any of [scopes] has a total or a play: where "All time" starts. */
    fun historyStart(scopes: List<String>): LocalDate? {
        val d = db.readableDatabase
        val daily = d.rawQuery("SELECT MIN(day) FROM stats_daily WHERE ${scopeIn(scopes)}", scopes.toTypedArray())
            .use { c -> if (c.moveToFirst() && !c.isNull(0)) LocalDate.parse(c.getString(0)) else null }
        val played = d.rawQuery("SELECT MIN(played_at) FROM history_events WHERE ${scopeIn(scopes)} AND music=1", scopes.toTypedArray())
            .use { c -> if (c.moveToFirst() && !c.isNull(0)) Instant.ofEpochMilli(c.getLong(0)).atZone(zone()).toLocalDate() else null }
        return listOfNotNull(daily, played).minOrNull()
    }

    /** Plays and listened time by year, oldest first, from the song totals: Encore's part of an Export file. */
    fun years(scopes: List<String>): List<Triple<Int, Int, Long>> =
        db.readableDatabase.rawQuery("SELECT substr(day,1,4) AS y,SUM(plays),SUM(listened_ms) FROM stats_daily WHERE ${scopeIn(scopes)} AND kind='song' " +
            "GROUP BY y ORDER BY y", scopes.toTypedArray()).use { c ->
            buildList { while (c.moveToNext()) c.getString(0).toIntOrNull()?.let { add(Triple(it, c.getInt(1), c.getLong(2))) } }
        }

    private fun dayArgs(scopes: List<String>, period: EncorePeriod) = (scopes + period.start.toString() + period.end.toString()).toTypedArray()

    /** Listening per day from the song totals (each play counts once there). */
    fun daily(scopes: List<String>, period: EncorePeriod): Map<LocalDate, Long> =
        db.readableDatabase.rawQuery("SELECT day,SUM(listened_ms) FROM stats_daily WHERE ${scopeIn(scopes)} AND kind='song' AND day>=? AND day<? GROUP BY day",
            dayArgs(scopes, period)).use { c -> buildMap { while (c.moveToNext()) put(LocalDate.parse(c.getString(0)), c.getLong(1)) } }

    private fun hourly(scopes: List<String>, period: EncorePeriod): List<Triple<LocalDate, Int, Long>> =
        db.readableDatabase.rawQuery("SELECT day,hour,SUM(listened_ms) FROM stats_hourly WHERE ${scopeIn(scopes)} AND day>=? AND day<? GROUP BY day,hour",
            dayArgs(scopes, period)).use { c -> buildList { while (c.moveToNext()) add(Triple(LocalDate.parse(c.getString(0)), c.getInt(1), c.getLong(2))) } }

    /** The top [limit] of one kind, by listening time or by plays. */
    fun top(scopes: List<String>, period: EncorePeriod, kind: String, sort: EncoreSort, limit: Int = ENCORE_TOP_LIMIT): List<EncoreItem> {
        val order = if (sort == EncoreSort.Plays) "plays DESC,ms DESC" else "ms DESC,plays DESC"
        // MIN: "id:" sorts before "name:", so a merged artist keeps the channel the row opens.
        return db.readableDatabase.rawQuery("SELECT MIN(key) AS rowkey,MAX(title),MAX(subtitle),MAX(artwork),SUM(plays) AS plays,SUM(listened_ms) AS ms FROM stats_daily " +
            "WHERE ${scopeIn(scopes)} AND kind=? AND day>=? AND day<? GROUP BY ${encoreGroup(kind)} HAVING plays>0 OR ms>0 ORDER BY $order,rowkey LIMIT $limit",
            (scopes + kind + period.start.toString() + period.end.toString()).toTypedArray()).use { c ->
            buildList { while (c.moveToNext()) add(EncoreItem(kind, c.getString(0), c.getString(1), c.getString(2), if (c.isNull(3)) null else c.getString(3), c.getInt(4), c.getLong(5))) }
        }
    }

    private fun counts(scopes: List<String>, period: EncorePeriod): Map<String, Int> =
        db.readableDatabase.rawQuery("SELECT kind,COUNT(DISTINCT CASE WHEN kind='artist' THEN lower(title) ELSE key END) FROM stats_daily WHERE ${scopeIn(scopes)} AND day>=? AND day<? AND (plays>0 OR listened_ms>0) GROUP BY kind",
            dayArgs(scopes, period)).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) } }

    private fun totals(scopes: List<String>, period: EncorePeriod): Pair<Int, Long> =
        db.readableDatabase.rawQuery("SELECT SUM(plays),SUM(listened_ms) FROM stats_daily WHERE ${scopeIn(scopes)} AND kind='song' AND day>=? AND day<?",
            dayArgs(scopes, period)).use { c -> if (c.moveToFirst()) c.getInt(0) to c.getLong(1) else 0 to 0L }

    private fun range(period: EncorePeriod): Pair<Long, Long> =
        period.start.atStartOfDay(zone()).toInstant().toEpochMilli() to period.end.atStartOfDay(zone()).toInstant().toEpochMilli()

    /** The plays themselves, for the habits and for estimating plays kept from before listening time was recorded. */
    fun plays(scopes: List<String>, period: EncorePeriod): List<EncorePlay> {
        val (from, to) = range(period)
        return db.readableDatabase.rawQuery("SELECT played_at,media_id,title,listened_ms,duration_ms,ended,source FROM history_events " +
            "WHERE ${scopeIn(scopes)} AND music=1 AND played_at>=? AND played_at<? ORDER BY played_at", (scopes + from.toString() + to.toString()).toTypedArray()).use { c ->
            buildList { while (c.moveToNext()) add(EncorePlay(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), if (c.isNull(4)) null else c.getLong(4), c.getInt(5), c.getString(6))) }
        }
    }

    /** Each artist's first day in all of history, keyed by lowercase title: what "discovery" compares against. */
    private fun firstHeard(scopes: List<String>): Map<String, LocalDate> =
        db.readableDatabase.rawQuery("SELECT lower(title),MIN(day) FROM stats_daily WHERE ${scopeIn(scopes)} AND kind='artist' GROUP BY lower(title)", scopes.toTypedArray())
            .use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), LocalDate.parse(c.getString(1))) } }

    private fun lifetime(scopes: List<String>, before: LocalDate): Lifetime {
        val period = EncorePeriod(EncoreRange.All, LocalDate.of(1970, 1, 1), before)
        val (plays, ms) = totals(scopes, period)
        return Lifetime(ms, plays, counts(scopes, period)[EncoreKind.ARTIST] ?: 0)
    }

    /** Old plays without listening time: estimated as their length, at most [ENCORE_ESTIMATE_MS]. Six hours of grace for a play still open. */
    private fun estimate(plays: List<EncorePlay>, now: Long): Long =
        plays.filter { it.listenedMs == 0L && it.ended == EncoreEnded.PLAYING && it.playedAt < now - 6 * 3_600_000L }
            .sumOf { minOf(it.durationMs ?: ENCORE_ESTIMATE_MS, ENCORE_ESTIMATE_MS) }

    fun summary(scopes: List<String>, period: EncorePeriod, now: Long, firstDay: DayOfWeek = EncorePeriod.firstDayOfWeek()): EncoreSummary {
        val historyStart = historyStart(scopes)
        val daily = daily(scopes, period)
        val hourly = hourly(scopes, period)
        val hours = LongArray(24).also { array -> hourly.forEach { (_, hour, ms) -> array[hour] += ms } }
        val (plays, recorded) = totals(scopes, period)
        val playRows = plays(scopes, period)
        val estimated = estimate(playRows, now)
        val counts = counts(scopes, period)
        val previous = period.previous()?.takeIf { p -> historyStart != null && p.end.isAfter(historyStart) }
        val previousMs = previous?.let { totals(scopes, it).second + estimate(plays(scopes, it), now) }
        val kinds = listOf(EncoreKind.SONG, EncoreKind.ALBUM, EncoreKind.ARTIST)
        val tops = EncoreSort.entries.associateWith { sort ->
            val lists = kinds.associateWith { kind ->
                val current = top(scopes, period, kind, sort)
                if (previous == null) current else encoreRanked(current, top(scopes, previous, kind, sort))
            }
            genreTop(lists[EncoreKind.ARTIST].orEmpty(), lists[EncoreKind.SONG].orEmpty(), sort)?.let { lists + (ENCORE_GENRE_KIND to it) } ?: lists
        }
        val artists = tops[EncoreSort.Minutes]?.get(EncoreKind.ARTIST).orEmpty()
        val first = firstHeard(scopes)
        val artistTime = artists.sumOf { it.listenedMs }
        val discovery = if (historyStart == null || !historyStart.isBefore(period.start) || artistTime == 0L) null
            else artists.filter { first[it.title.lowercase()]?.let(period::contains) == true }.sumOf { it.listenedMs }.toFloat() / artistTime
        val ended = playRows.filter { it.ended == EncoreEnded.FINISHED || it.ended == EncoreEnded.SKIPPED }
        val repeated = playRows.groupBy { Instant.ofEpochMilli(it.playedAt).atZone(zone()).toLocalDate() to it.mediaId }.maxByOrNull { it.value.size }?.value
        val session = encoreLongestSession(playRows)
        val streak = encoreStreak(daily)
        val habits = EncoreHabits(streak, session.first, session.second, discovery,
            ended.takeIf { it.isNotEmpty() }?.let { list -> list.count { it.ended == EncoreEnded.FINISHED }.toFloat() / list.size },
            repeated?.takeIf { it.size > 1 }?.first()?.title, repeated?.size?.takeIf { it > 1 } ?: 0,
            playRows.mapNotNull { it.source }.groupingBy { it }.eachCount())
        val weekHours = if (period.range == EncoreRange.Day) null else List(7) { LongArray(24) }.also { rows ->
            hourly.forEach { (day, hour, ms) -> rows[Math.floorMod(day.dayOfWeek.value - firstDay.value, 7)][hour] += ms }
        }
        val listened = recorded + estimated
        val topArtistShare = artists.firstOrNull()?.listenedMs?.let { if (recorded > 0) it.toFloat() / recorded else null }
        val milestones = encoreMilestones(lifetime(scopes, period.start), lifetime(scopes, period.end), streak)
        return EncoreSummary(period, listened, estimated > 0, plays, counts[EncoreKind.SONG] ?: 0, counts[EncoreKind.ARTIST] ?: 0,
            counts[EncoreKind.ALBUM] ?: 0, previousMs, bars(period, daily, hourly), hours, weekHours, tops, habits,
            if (period.range == EncoreRange.Day || period.range == EncoreRange.Week) emptyMap() else daily,
            hours.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.index,
            encorePersonality(hours, discovery, topArtistShare), milestones, historyStart, previous?.let { soFar(scopes, period, it, now) ?: previousMs },
            period.range != EncoreRange.All && period.contains(Instant.ofEpochMilli(now).atZone(zone()).toLocalDate()), daily)
    }

    /**
     * What was listened in [previous] up to the point [period] has reached: the same day of it, at this time of day. Null when the
     * period is over. A month longer than the one before is compared with the whole of it.
     */
    fun soFar(scopes: List<String>, period: EncorePeriod, previous: EncorePeriod, now: Long): Long? {
        val here = Instant.ofEpochMilli(now).atZone(zone()); val today = here.toLocalDate(); if (!period.contains(today)) return null
        val same = if (period.range == EncoreRange.Year) today.minusYears(1) else previous.start.plusDays(ChronoUnit.DAYS.between(period.start, today))
        if (!same.isBefore(previous.end)) return null
        val whole = totals(scopes, previous.copy(end = same)).second
        val day = hourly(scopes, previous.copy(start = same, end = same.plusDays(1))).sumOf { (_, hour, ms) -> when { hour < here.hour -> ms; hour == here.hour -> ms * here.minute / 60; else -> 0L } }
        val cut = same.atTime(here.toLocalTime()).atZone(zone()).toInstant().toEpochMilli()
        return whole + day + estimate(plays(scopes, previous).filter { it.playedAt < cut }, now)
    }

    /** The plays of [period] with their covers, in order. */
    fun rows(scopes: List<String>, period: EncorePeriod, now: Long): List<ToyPlay> { val (from, to) = range(period)
        return db.readableDatabase.rawQuery("SELECT played_at,media_id,title,artist,album,listened_ms,duration_ms,ended,artwork,album_id FROM history_events WHERE ${scopeIn(scopes)} AND music=1 " +
            "AND played_at>=? AND played_at<? ORDER BY played_at", (scopes + from.toString() + minOf(to, now + 1).toString()).toTypedArray()).use { c ->
            buildList { while (c.moveToNext()) add(ToyPlay(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getLong(5), if (c.isNull(6)) null else c.getLong(6), c.getInt(7), c.getString(8), c.getString(9)?.takeIf(String::isNotBlank))) } } }

    /** What was played most in each day, month or year ([letters] of the date: 10, 7 or 4) of [period], by the first day of each. The album where it is known. */
    fun covers(scopes: List<String>, period: EncorePeriod, letters: Int): Map<LocalDate, EncoreItem> =
        // With MAX, SQLite takes the other columns from the row that has it.
        db.readableDatabase.rawQuery("SELECT part,kind,key,title,subtitle,artwork,plays,ms,MAX(ms*1000+plays*2+(kind='album')) FROM (SELECT substr(day,1,$letters) AS part,kind,key,MAX(title) AS title,MAX(subtitle) AS subtitle," +
            "MAX(artwork) AS artwork,SUM(plays) AS plays,SUM(listened_ms) AS ms FROM stats_daily WHERE ${scopeIn(scopes)} AND kind IN ('song','album') AND day>=? AND day<? GROUP BY part,kind,key) GROUP BY part",
            dayArgs(scopes, period)).use { c -> buildMap { while (c.moveToNext()) put(LocalDate.parse(c.getString(0) + "-01-01".takeLast(10 - letters)),
            EncoreItem(c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getInt(6), c.getLong(7))) } }

    /** The last day before [period] with any listening, and the first one after it. */
    fun nearestHeard(scopes: List<String>, period: EncorePeriod): List<LocalDate> = listOf("SELECT MAX(day) FROM stats_daily WHERE ${scopeIn(scopes)} AND kind='song' AND day<?" to period.start,
        "SELECT MIN(day) FROM stats_daily WHERE ${scopeIn(scopes)} AND kind='song' AND day>=?" to period.end).mapNotNull { (query, day) ->
        db.readableDatabase.rawQuery(query, (scopes + day.toString()).toTypedArray()).use { c -> if (c.moveToFirst() && !c.isNull(0)) LocalDate.parse(c.getString(0)) else null } }

    /** The page below the heap (0.46.0). */
    fun more(scopes: List<String>, summary: EncoreSummary, today: LocalDate, now: Long): EncoreMore { val period = summary.period
        val rows = rows(scopes, period, now); val letters = when (summary.bars.firstOrNull()?.opens?.range) { EncoreRange.Month -> 7; EncoreRange.Year -> 4; else -> 10 }
        val first = firstHeard(scopes)
        val met = if (summary.historyStart?.isBefore(period.start) != true) emptyList() else summary.top(EncoreKind.ARTIST).filter { first[it.title.lowercase()]?.let(period::contains) == true }
        val calendar = if (summary.calendar.isEmpty()) emptyMap() else covers(scopes, period.copy(start = maxOf(period.start, minOf(period.end, today).minusMonths(ENCORE_CALENDAR_MONTHS - 1).withDayOfMonth(1))), 10)
        return EncoreMore(period, if (period.range == EncoreRange.Day) emptyMap() else if (letters == 10 && period.range == EncoreRange.Month) calendar else covers(scopes, period, letters), calendar,
            encoreHours(summary.hours, rows, zone()), encoreFacts(summary, rows, met, zone()), encoreCoins(coinDays(scopes, first)), onThisDay(scopes, today), forgottenDays(scopes, today)) }

    private fun coinDays(scopes: List<String>, first: Map<String, LocalDate>): List<CoinDay> { val met = first.values.groupingBy { it }.eachCount()
        return db.readableDatabase.rawQuery("SELECT day,SUM(plays),SUM(listened_ms) FROM stats_daily WHERE ${scopeIn(scopes)} AND kind='song' GROUP BY day", scopes.toTypedArray()).use { c ->
            buildList { while (c.moveToNext()) { val day = LocalDate.parse(c.getString(0)); add(CoinDay(day, c.getInt(1), c.getLong(2), met[day] ?: 0)) } } } }

    /** [forgotten], each with the day it was last played. */
    fun forgottenDays(scopes: List<String>, today: LocalDate, limit: Int = 12): List<Pair<EncoreItem, LocalDate>> = forgotten(scopes, today, limit = limit).map { item ->
        item to db.readableDatabase.rawQuery("SELECT MAX(day) FROM stats_daily WHERE ${scopeIn(scopes)} AND kind='song' AND key=?", (scopes + item.key).toTypedArray()).use { c -> c.moveToFirst(); LocalDate.parse(c.getString(0)) } }

    /** Genres from the artists' time, each artist's split across its top two genres; null when genres are off or unknown. */
    private fun genreTop(artists: List<EncoreItem>, songs: List<EncoreItem>, sort: EncoreSort): List<EncoreItem>? {
        val lookup = genres ?: return null
        val found = lookup(artists.map { it.title })
        if (found.isEmpty()) return null
        val totals = HashMap<String, Pair<Double, Double>>(); val pictures = HashMap<String, String>()
        artists.forEach { artist ->
            val names = found[artist.title].orEmpty().take(2).takeIf { it.isNotEmpty() } ?: return@forEach
            names.forEach { genre ->
                if (genre !in pictures) songs.firstOrNull { it.subtitle.contains(artist.title, ignoreCase = true) && it.artwork != null }?.let { pictures[genre] = it.artwork!! }
                val (ms, plays) = totals[genre] ?: (0.0 to 0.0)
                totals[genre] = (ms + artist.listenedMs.toDouble() / names.size) to (plays + artist.plays.toDouble() / names.size)
            }
        }
        return totals.map { (genre, value) -> EncoreItem(ENCORE_GENRE_KIND, genre, genre, "", pictures[genre], value.second.toInt(), value.first.toLong()) }
            .sortedWith(if (sort == EncoreSort.Plays) compareByDescending<EncoreItem> { it.plays }.thenByDescending { it.listenedMs }
                else compareByDescending<EncoreItem> { it.listenedMs }.thenByDescending { it.plays })
            .take(ENCORE_TOP_LIMIT).takeIf { it.isNotEmpty() }
    }

    private fun bars(period: EncorePeriod, daily: Map<LocalDate, Long>, hourly: List<Triple<LocalDate, Int, Long>>): List<EncoreBar> = when (period.range) {
        EncoreRange.Day -> (0 until 24).map { hour -> EncoreBar(period.start, hour, hourly.filter { it.second == hour }.sumOf { it.third }, null) }
        EncoreRange.Week, EncoreRange.Month -> (0 until period.days).map { period.start.plusDays(it) }
            .map { day -> EncoreBar(day, null, daily[day] ?: 0, EncorePeriod(EncoreRange.Day, day, day.plusDays(1))) }
        EncoreRange.Year -> (0 until 12).map { period.start.plusMonths(it.toLong()) }
            .map { month -> EncoreBar(month, null, daily.filterKeys { it.year == month.year && it.month == month.month }.values.sum(),
                EncorePeriod(EncoreRange.Month, month, month.plusMonths(1))) }
        EncoreRange.All -> if (ChronoUnit.MONTHS.between(period.start, period.end) < 24)
            generateSequence(period.start.withDayOfMonth(1)) { it.plusMonths(1) }.takeWhile { it.isBefore(period.end) }
                .map { month -> EncoreBar(month, null, daily.filterKeys { it.year == month.year && it.month == month.month }.values.sum(),
                    EncorePeriod(EncoreRange.Month, month, month.plusMonths(1))) }.toList()
        else (period.start.year..period.end.minusDays(1).year).map { year -> LocalDate.of(year, 1, 1) }
            .map { year -> EncoreBar(year, null, daily.filterKeys { it.year == year.year }.values.sum(), EncorePeriod(EncoreRange.Year, year, year.plusYears(1))) }
    }

    /** What was played a year ago today, most played first (12.2 extras, "On this day"). */
    fun onThisDay(scopes: List<String>, today: LocalDate, limit: Int = 5): List<EncoreItem> {
        val day = today.minusYears(1)
        return top(scopes, EncorePeriod(EncoreRange.Day, day, day.plusDays(1)), EncoreKind.SONG, EncoreSort.Plays, limit)
    }

    /** The top songs of all time not played in [quietDays] days (12.2 extras, "Forgotten favourites"). */
    fun forgotten(scopes: List<String>, today: LocalDate, quietDays: Long = 60, limit: Int = 50): List<EncoreItem> {
        val since = today.minusDays(quietDays).toString()
        return db.readableDatabase.rawQuery("SELECT key,MAX(title),MAX(subtitle),MAX(artwork),SUM(plays) AS plays,SUM(listened_ms) AS ms FROM stats_daily " +
            "WHERE ${scopeIn(scopes)} AND kind='song' GROUP BY key HAVING MAX(day)<? ORDER BY ms DESC,plays DESC LIMIT $limit",
            (scopes + since).toTypedArray()).use { c ->
            buildList { while (c.moveToNext()) add(EncoreItem(EncoreKind.SONG, c.getString(0), c.getString(1), c.getString(2), if (c.isNull(3)) null else c.getString(3), c.getInt(4), c.getLong(5))) }
        }
    }

    /**
     * "Your history with this" (12.2 extras): when [key] was first heard, its plays and time in all, its listening by
     * month (by year past two years), and its rank among its kind this year. Null when it was never played.
     */
    fun history(scopes: List<String>, kind: String, key: String, today: LocalDate): EncoreHistory? {
        val d = db.readableDatabase
        val keys = if (kind != EncoreKind.ARTIST) listOf(key) else d.rawQuery("SELECT DISTINCT key FROM stats_daily WHERE ${scopeIn(scopes)} AND kind='artist' AND " +
            "lower(title)=(SELECT lower(title) FROM stats_daily WHERE ${scopeIn(scopes)} AND kind='artist' AND key=? LIMIT 1)", (scopes + scopes + key).toTypedArray())
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }.ifEmpty { listOf(key) }
        val args = (scopes + kind + keys).toTypedArray()
        val where = "${scopeIn(scopes)} AND kind=? AND key IN (${keys.joinToString(",") { "?" }})"
        val head = d.rawQuery("SELECT MIN(day),MAX(title),MAX(subtitle),MAX(artwork),SUM(plays),SUM(listened_ms) FROM stats_daily WHERE $where", args).use { c ->
            if (!c.moveToFirst() || c.isNull(0)) null
            else EncoreHistory(c.getString(1), c.getString(2), if (c.isNull(3)) null else c.getString(3), LocalDate.parse(c.getString(0)), c.getInt(4), c.getLong(5), emptyList(), null)
        } ?: return null
        val months = d.rawQuery("SELECT substr(day,1,7),SUM(listened_ms) FROM stats_daily WHERE $where GROUP BY 1", args)
            .use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getLong(1)) } }
        val firstMonth = head.firstDay.withDayOfMonth(1); val lastMonth = maxOf(today, head.firstDay).withDayOfMonth(1)
        val bars = if (java.time.temporal.ChronoUnit.MONTHS.between(firstMonth, lastMonth) < 24)
            generateSequence(firstMonth) { it.plusMonths(1) }.takeWhile { !it.isAfter(lastMonth) }
                .map { m -> EncoreBar(m, null, months[m.toString().take(7)] ?: 0L, EncorePeriod(EncoreRange.Month, m, m.plusMonths(1))) }.toList()
        else (firstMonth.year..lastMonth.year).map { year -> LocalDate.of(year, 1, 1).let { y ->
            EncoreBar(y, null, months.filterKeys { it.startsWith("$year-") }.values.sum(), EncorePeriod(EncoreRange.Year, y, y.plusYears(1))) } }
        val year = today.withDayOfYear(1).toString(); val nextYear = today.withDayOfYear(1).plusYears(1).toString()
        val mine = d.rawQuery("SELECT SUM(listened_ms) FROM stats_daily WHERE $where AND day>=? AND day<?", (scopes + kind + keys + year + nextYear).toTypedArray())
            .use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L }
        val rank = if (mine <= 0) null else d.rawQuery("SELECT COUNT(*) FROM (SELECT 1 FROM stats_daily WHERE ${scopeIn(scopes)} AND kind=? AND day>=? AND day<? " +
            "GROUP BY ${encoreGroup(kind)} HAVING SUM(listened_ms)>CAST(? AS INTEGER))", (scopes + kind + year + nextYear + mine.toString()).toTypedArray()).use { c -> if (c.moveToFirst()) c.getInt(0) + 1 else null }
        return head.copy(bars = bars, rankThisYear = rank)
    }

    /** Today's listening (including legacy estimated plays, AND-LIBRARY-2-01) and top song, for the Library card/widget/recap. */
    fun quick(scopes: List<String>, period: EncorePeriod, now: Long = System.currentTimeMillis()): Pair<Long, EncoreItem?> =
        (totals(scopes, period).second + estimate(plays(scopes, period), now)) to top(scopes, period, EncoreKind.SONG, EncoreSort.Minutes, 1).firstOrNull()

    /** A photo of [name] already saved under any day; a new day's rows start without one. */
    fun artistPhoto(scopes: List<String>, name: String): String? =
        db.readableDatabase.rawQuery("SELECT MAX(artwork) FROM stats_daily WHERE ${scopeIn(scopes)} AND kind='artist' AND lower(title)=lower(?)",
            (scopes + name).toTypedArray()).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null }

    fun saveArtistPhoto(scopes: List<String>, name: String, url: String) {
        if (url.length <= 2048) db.writableDatabase.execSQL("UPDATE stats_daily SET artwork=? WHERE ${scopeIn(scopes)} AND kind='artist' AND lower(title)=lower(?)",
            (listOf(url) + scopes + name).toTypedArray())
    }

    internal fun database(): SQLiteDatabase = db.readableDatabase
}
