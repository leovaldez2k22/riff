package com.musicglass.personal

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Toybox, the year-end story: the odd facts. Each is worked out from the plays, has a floor below which it is not worth
 * saying, and is left out when it does not hold. Scene names are the page's (assets/toybox). Pure.
 */

/** Plays in one sitting: no gap over [ENCORE_SESSION_GAP_MS] between one's end and the next's start. */
internal fun toySessions(rows: List<ToyPlay>): List<List<ToyPlay>> {
    val out = ArrayList<MutableList<ToyPlay>>(); var end = Long.MIN_VALUE / 2
    for (play in rows) {
        if (play.at - end > ENCORE_SESSION_GAP_MS) out += ArrayList<ToyPlay>()
        out.last() += play; end = maxOf(end, play.at + play.listenedMs)
    }
    return out
}

/** Every full moon's day in [from]..[to], counted from the new moon of 6 January 2000. */
internal fun toyFullMoons(from: LocalDate, to: LocalDate): List<LocalDate> {
    val epoch = java.time.ZonedDateTime.of(2000, 1, 6, 18, 14, 0, 0, java.time.ZoneOffset.UTC).toEpochSecond()
    val month = 29.530588853 * 86_400
    val first = ((from.atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond() - epoch) / month).toLong() - 1
    return (0..((ChronoUnit.DAYS.between(from, to) / 29) + 3)).map { n ->
        java.time.Instant.ofEpochSecond(epoch + ((first + n + .5) * month).toLong()).atZone(java.time.ZoneOffset.UTC).toLocalDate()
    }.filter { !it.isBefore(from) && !it.isAfter(to) }
}

/** A title without its version: "Song (Live)" and "Song - Remix" are "song". */
internal fun toyBase(title: String) = toyTitle(title).replace(Regex("[(\\[].*"), "").substringBefore(" - ").trim()

private fun <T> List<T>.commonest(): Map.Entry<T, Int>? = groupingBy { it }.eachCount().maxByOrNull { it.value }
private fun List<ToyPlay>.topKey(): String? = map(ToyPlay::key).commonest()?.key
private fun median(values: List<Int>) = values.sorted()[values.size / 2]

internal fun toyQuirks(year: ToyYear, out: ToyQuirks) {
    toyWordQuirks(year.songs.map { ToySong(it.key, it.title, it.subtitle, it.plays) }, year.rows.map { it.lead }.distinct().ifEmpty { year.artists.map { it.title } }, out)
    if (year.rows.isEmpty()) return
    val sittings = toySessions(year.rows)
    clock(year, out); thumb(year, out); love(year, sittings, out); records(year, out); seasons(year, out); home(year, sittings, out); genres(year, out); who(year, out)
}

private fun clock(year: ToyYear, out: ToyQuirks) {
    val rows = year.rows
    rows.filter { year.time(it.at).let { t -> t.hour == 3 && t.minute < 30 } }.let { if (it.size >= 3) out.put("toast", "n" to it.size, "t" to it.map(ToyPlay::title).commonest()!!.key) }
    rows.filter { year.time(it.at).let { t -> t.hour % 12 == 11 && t.minute == 11 } }.let { eleventh ->
        if (eleventh.map { year.day(it.at) }.distinct().size >= 3) {
            out.put("wish", "n" to eleventh.map { year.day(it.at) }.distinct().size)
            eleventh.topKey()?.let { out.feature("wish", it) }
        }
    }
    rows.filter { year.day(it.at).let { d -> d.dayOfMonth == 13 && d.dayOfWeek == DayOfWeek.FRIDAY } }.map(ToyPlay::title).commonest()?.let { if (it.value >= 2) out.put("f13", "t" to it.key, "n" to it.value) }

    val moons = toyFullMoons(year.from, year.to)
    if (moons.size >= 3 && year.span > moons.size) {
        val bright = moons.sumOf { year.daily[it] ?: 0L }.toDouble() / moons.size
        val dark = (year.daily.values.sum() - moons.sumOf { year.daily[it] ?: 0L }).toDouble() / (year.span - moons.size)
        val more = if (dark > 0) ((bright / dark - 1) * 100).roundToInt() else 0
        if (more in 10..500) {
            out.put("moonp", "p" to more, "n" to moons.size)
            rows.filter { year.day(it.at) in moons }.topKey()?.let { out.feature("moonp", it) }
        }
    }
    // A day's first play counts from four in the morning: earlier is still the night before.
    val firsts = rows.filter { year.time(it.at).hour >= 4 }.groupBy { year.day(it.at) }.mapValues { it.value.first() }
    firsts.filterKeys { it.dayOfWeek == DayOfWeek.MONDAY }.values.let { mondays ->
        mondays.map(ToyPlay::title).commonest()?.let { if (it.value >= 3) out.put("monday", "t" to it.key, "n" to it.value, "of" to mondays.size) }
    }
    rows.filter { year.day(it.at).dayOfWeek == DayOfWeek.FRIDAY && year.time(it.at).hour == 17 }.groupBy { year.day(it.at) }.values.map { it.first().title }.commonest()
        ?.let { if (it.value >= 3) out.put("five", "t" to it.key, "n" to it.value) }
    firsts.filterKeys { it.dayOfWeek == DayOfWeek.SUNDAY }.values.map { year.time(it.at) }.filter { it.hour < 15 }.let { sundays ->
        if (sundays.size >= 4) LocalTime.ofSecondOfDay(sundays.map { it.toSecondOfDay().toLong() }.average().toLong()).let { if (it.hour >= 9) out.put("pancake", "h" to it.format(ToyYear.TIME)) }
    }
    rows.filter { year.time(it.at).hour == 7 }.let { m -> val days = m.map { year.day(it.at) }.distinct().size; if (days >= 10) out.put("duck", "n" to days, "t" to m.map(ToyPlay::title).commonest()!!.key) }
    rows.filter { year.time(it.at).hour == 18 }.let { evening ->
        val days = evening.map { year.day(it.at) }.distinct().size
        if (days >= 10) { out.put("pot", "n" to days); evening.topKey()?.let { out.feature("pot", it) } }
    }
    rows.map { p -> p to year.time(p.at).toSecondOfDay().let { minOf(it, 86_400 - it) } }.minBy { it.second }.let { (p, s) ->
        // Just before midnight belongs to the midnight that follows.
        if (s < 60) out.put("midnight", "d" to year.dayText(p.at), "t" to p.title, "s" to s)
    }
    rows.filter { year.time(it.at).let { t -> t.hour == 12 && t.minute >= 30 } }.groupBy { year.day(it.at) }.values.map { it.first().lead }.let { lunches ->
        lunches.commonest()?.let { val p = it.value * 100 / lunches.size; if (lunches.size >= 10 && p >= 25) out.put("lunchb", "n" to lunches.size, "p" to p, "a" to it.key) }
    }
    rows.zipWithNext().maxByOrNull { (a, b) -> ChronoUnit.DAYS.between(year.day(a.at), year.day(b.at)) }?.let { (a, b) ->
        val silent = ChronoUnit.DAYS.between(year.day(a.at), year.day(b.at)).toInt() - 1
        if (silent in 3..60) out.put("hiber", "n" to silent, "d" to year.dayText(year.day(a.at).plusDays(1)), "t" to b.title)
    }
    val rules = year.zone.rules
    var next = rules.nextTransition(year.from.atStartOfDay(year.zone).toInstant())
    while (next != null && next.instant.toEpochMilli() < year.to.plusDays(1).atStartOfDay(year.zone).toInstant().toEpochMilli()) {
        val at = next.instant.toEpochMilli()
        if (next.isGap) rows.firstOrNull { it.at < at && it.at + it.listenedMs > at }?.let { out.put("leap", "m" to ((at - it.at) / 60_000).toInt().coerceAtLeast(1), "t" to it.title) }
        next = rules.nextTransition(next.instant)
    }
}

private fun thumb(year: ToyYear, out: ToyQuirks) {
    val rows = year.rows
    fun skipped(p: ToyPlay) = p.ended == EncoreEnded.SKIPPED
    rows.filter { skipped(it) && it.listenedMs in 1..60_000 }.let { early ->
        if (early.size >= 20) { out.put("skip14", "s" to median(early.map { p -> (p.listenedMs / 1000).toInt() }), "n" to early.size); early.topKey()?.let { out.feature("skip14", it) } }
    }
    rows.filter { p -> skipped(p) && p.durationMs != null && p.durationMs > 60_000 && p.durationMs - p.listenedMs in 0..15_000 }.let { late ->
        if (late.size >= 5) { out.put("almost", "n" to late.size); late.topKey()?.let { out.feature("almost", it) } }
    }
    var run = 1; var best = 1 to 0
    for (i in 1 until rows.size) { run = if (rows[i].key == rows[i - 1].key) run + 1 else 1; if (run > best.first) best = run to i }
    if (best.first >= 4) out.put("eleven", "n" to best.first, "t" to rows[best.second].title, "d" to year.dayText(rows[best.second].at))
    rows.groupBy { it.key }.values.mapNotNull { plays ->
        val before = plays.takeWhile { it.ended != EncoreEnded.FINISHED }
        val after = plays.drop(before.size + 1).count { it.ended == EncoreEnded.FINISHED }
        Triple(plays.first().title, before.count(::skipped), after).takeIf { before.size < plays.size && it.second >= 3 && it.third >= 5 }
    }.maxByOrNull { it.second * 10 + it.third }?.let { out.put("gavein", "t" to it.first, "s" to it.second, "n" to it.third) }
    val rescues = ArrayList<String>(); var skips = 0
    for (p in rows) { if (skipped(p)) skips++ else { if (skips >= 4 && p.ended == EncoreEnded.FINISHED) rescues += p.title; skips = 0 } }
    rescues.commonest()?.let { if (it.value >= 2) out.put("comfort", "t" to it.key, "n" to it.value) }
    rows.filter { p -> p.ended == EncoreEnded.STOPPED && p.durationMs != null && p.listenedMs * 2 < p.durationMs }.let { half ->
        if (half.size >= 10) { out.put("half", "n" to half.size); half.topKey()?.let { out.feature("half", it) } }
    }
    rows.indices.filter { i -> skipped(rows[i]) && (i + 1..minOf(i + 2, rows.lastIndex)).any { j -> rows[j].key == rows[i].key && rows[j].at - rows[i].at - rows[i].listenedMs < 120_000 } && rows.getOrNull(i + 1)?.key != rows[i].key }
        .map { rows[it] }.let { undo -> if (undo.size >= 5) { out.put("undo", "n" to undo.size); undo.topKey()?.let { out.feature("undo", it) } } }
}

private fun love(year: ToyYear, sittings: List<List<ToyPlay>>, out: ToyQuirks) {
    val rows = year.rows
    val (one, two) = year.songs
    (one.plays - two.plays).let { if (it in 1..5 && two.plays >= 8) out.put("second", "t" to two.title, "n" to it) }
    val byArtist = rows.groupBy { it.lead }
    byArtist.filter { (_, p) -> p.size >= 8 && p.map { year.day(it.at) }.distinct().size == 1 && ChronoUnit.DAYS.between(year.day(p.last().at), year.to) >= 14 }
        .maxByOrNull { it.value.size }?.let { out.put("fling", "a" to it.key, "d" to year.dayText(it.value.first().at), "n" to it.value.size) }
    val weekend = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    fun late(p: ToyPlay) = year.time(p.at).hour.let { it == 23 || it < 4 }
    val parts = listOf(rows.filter { year.day(it.at).dayOfWeek !in weekend && !late(it) }, rows.filter { year.day(it.at).dayOfWeek in weekend }, rows.filter(::late)).map { p -> p.map(ToyPlay::lead).commonest() }
    if (parts.all { it != null && it.value >= 5 } && parts.map { it!!.key }.distinct().size == 3) out.put("triangle", "a" to parts[0]!!.key, "b" to parts[1]!!.key, "c" to parts[2]!!.key)
    fun week(d: LocalDate) = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val artist = year.artists.first().title
    byArtist.entries.firstOrNull { it.key.equals(artist, ignoreCase = true) }?.value?.let { plays ->
        val weeks = plays.map { week(year.day(it.at)) }.distinct()
        val all = ChronoUnit.WEEKS.between(weeks.first(), week(year.to)).toInt() + 1
        if (all >= 8 && weeks.size == all) out.put("penguin", "a" to artist, "d" to year.dayText(plays.first().at), "n" to all)
    }
    val guests = rows.flatMap { it.credits.drop(1) }
    guests.commonest()?.let { if (guests.distinct().size >= 10 && it.value >= 2) out.put("crowd", "n" to guests.distinct().size, "a" to it.key, "k" to it.value) }
    rows.distinctBy { it.key }.groupBy { toyBase(it.title) to it.lead }.filterKeys { it.first.isNotEmpty() }.maxByOrNull { it.value.size }?.value?.let { versions ->
        if (versions.size >= 3) {
            val kinds = listOf("live", "acoustic", "remix", "sped up", "slowed", "instrumental", "demo", "remaster", "orchestral", "unplugged").filter { k -> versions.any { k in toyTitle(it.title) } }.take(4)
            out.put("dolls", "n" to versions.size, "t" to versions.minBy { it.title.length }.title, "k" to kinds)
        }
    }
    rows.zipWithNext().filter { (a, b) -> a.lead != b.lead }.map { (a, b) -> setOf(a.lead, b.lead) }.commonest()?.let { if (it.value >= 15) { val (a, b) = it.key.toList(); out.put("twin", "a" to a, "b" to b, "n" to it.value) } }
    if (year.left.size >= 5) out.put("exes", "n" to year.left.size, "t" to year.left.first())
    rows.filter { it.lead.equals(artist, ignoreCase = true) }.map { week(year.day(it.at)) }.commonest()?.let { big ->
        rows.filter { week(year.day(it.at)) == big.key && !it.lead.equals(artist, ignoreCase = true) }.map(ToyPlay::lead).commonest()
            ?.let { if (it.value >= 3 && big.value > it.value) out.put("jealous", "a" to artist, "b" to it.key, "n" to it.value) }
    }
    // Under water: one long dive into one artist, and who always wins the week back.
    sittings.flatMap { s -> s.groupBy { it.lead }.map { (a, p) -> a to p.map(ToyPlay::key).distinct().size } }.maxByOrNull { it.second }?.let { if (it.second >= 5) out.put("sub", "n" to it.second, "a" to it.first) }
    rows.groupBy { week(year.day(it.at)) }.values.mapNotNull { it.map(ToyPlay::lead).commonest()?.key }.let { winners ->
        val others = winners.filter { !it.equals(artist, ignoreCase = true) }.distinct().size
        if (others >= 2 && winners.count { it.equals(artist, ignoreCase = true) } > winners.size / 3) out.put("lobster", "a" to artist, "n" to others)
    }
}

private fun records(year: ToyYear, out: ToyQuirks) {
    val rows = year.rows
    listOf(20_000, 10_000, 5_000, 2_000, 1_000, 500, 250, 100).firstOrNull { it <= rows.size && rows.size == year.plays }?.let { out.put("cake", "n" to it, "t" to rows[it - 1].title, "d" to year.dayText(rows[it - 1].at)) }
    rows.filter { it.ended == EncoreEnded.FINISHED && (it.durationMs ?: 0) in 7 * 60_000L..60 * 60_000L && it.listenedMs * 10 >= it.durationMs!! * 8 }.maxByOrNull { it.durationMs!! }?.let { long ->
        out.put("longest", "m" to (long.durationMs!! / 60_000.0).roundToInt(), "t" to long.title, "n" to rows.count { it.key == long.key && it.ended == EncoreEnded.FINISHED })
    }
    out.put("first", "h" to year.timeText(rows.first().at), "t" to rows.first().title, "d" to year.dayText(rows.first().at))
    if (rows.size >= 99) rows[rows.size / 2].let { out.put("middle", "t" to it.title, "d" to year.dayText(it.at)) }
    year.songs.take(10).zipWithNext().firstOrNull { (a, b) -> a.plays == b.plays && a.plays >= 5 }?.let { (a, b) -> out.put("flip1", "a" to a.title, "b" to b.title, "n" to a.plays) }
    // The steadiest song of the weekly tens.
    val weeks = rows.groupBy { year.day(it.at).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }.values
    weeks.flatMap { w -> w.groupingBy { it.key }.eachCount().entries.filter { it.value > 1 }.sortedByDescending { it.value }.take(10).map { it.key } }.commonest()
        ?.let { top -> if (top.value >= 4) out.put("anchor", "t" to rows.first { it.key == top.key }.title, "n" to top.value) }
    // A song played, left for months, and played all week on its return.
    rows.groupBy { it.key }.values.filter { it.size >= 6 }.flatMap { plays -> plays.indices.drop(3).map { i -> plays to i } }
        .map { (plays, i) -> Triple(plays, i, (plays[i].at - plays[i - 1].at) / 86_400_000L) }.filter { (plays, i, gap) -> gap >= 120 && plays.drop(i).count { it.at - plays[i].at < 7 * 86_400_000L } >= 3 }
        .maxByOrNull { it.third }?.let { (plays, i, gap) ->
            val facts = arrayOf<Pair<String, Any>>("t" to plays[i].title, "m" to (gap / 30.4).roundToInt(), "n" to plays.drop(i).count { it.at - plays[i].at < 7 * 86_400_000L }, "d" to year.dayText(plays[i].at))
            out.put("boom", *facts); out.put("wreck", *facts)
        }
    rows.groupBy { it.lead }.filter { (_, p) -> p.size >= 20 && ChronoUnit.DAYS.between(year.day(p.last().at), year.to) >= 90 }.maxByOrNull { it.value.size }
        ?.let { out.put("ghost", "a" to it.key, "n" to it.value.size, "d" to year.dayText(it.value.last().at)) }
}

private fun seasons(year: ToyYear, out: ToyQuirks) {
    val rows = year.rows
    rows.firstOrNull { isChristmasTitle(it.title) }?.let { p ->
        if (year.day(p.at).monthValue in 7..11) {
            out.put("xmas", "d" to year.dayText(p.at), "h" to year.timeText(p.at), "t" to p.title)
            out.feature("xmas", p.key)
        }
    }
    val spooky = rows.filter { isSpookyTitle(it.title) }
    if (spooky.map(ToyPlay::key).distinct().size >= 3) {
        val october = spooky.count { year.day(it.at).monthValue == 10 }
        if (october * 2 < spooky.size) { out.put("spook", "n" to spooky.map(ToyPlay::key).distinct().size, "oct" to october); spooky.topKey()?.let { out.feature("spook", it) } }
    }
    val once = year.songs.filter { it.plays == 1 }
    if (once.size >= 10) { out.put("dust", "n" to once.size); once.firstOrNull()?.key?.let { out.feature("dust", it) } }
    rows.groupBy { it.key }.values.filter { it.size >= 8 }.mapNotNull { plays ->
        val first = year.day(plays.first().at)
        plays.groupBy { year.day(it.at) }.entries.firstOrNull { (d, p) -> d.isAfter(first) && p.size >= 5 }?.let { (d, p) -> Triple(plays.first(), ChronoUnit.DAYS.between(first, d).toInt(), p.size) }
    }.filter { it.second in 1..14 && (!year.short || ChronoUnit.DAYS.between(year.from, year.day(it.first.at)) > 7) }.maxByOrNull { it.third }
        ?.let { out.put("trend", "t" to it.first.title, "d" to year.dayText(it.first.at), "n" to it.second, "p" to it.third) }
}

private fun home(year: ToyYear, sittings: List<List<ToyPlay>>, out: ToyQuirks) {
    fun hands(s: List<ToyPlay>) = s.any { it.ended == EncoreEnded.SKIPPED }
    fun heard(s: List<ToyPlay>) = s.sumOf { it.listenedMs }
    sittings.filter { s -> s.size >= 3 && !hands(s) && year.time(s.first().at).hour >= 21 && year.time(s.last().at).hour.let { it == 23 || it < 5 } }.let { naps ->
        if (naps.size >= 3) { out.put("nap", "n" to naps.size); naps.flatten().topKey()?.let { out.feature("nap", it) } }
    }
    val chores = year.rows.filter { year.day(it.at).dayOfWeek == DayOfWeek.SUNDAY && year.time(it.at).hour in 8..13 }
    chores.groupBy { year.time(it.at).hour }.mapValues { (_, p) -> p.groupBy { year.day(it.at) }.count { heard(it.value) >= 30 * 60_000 } }.maxByOrNull { it.value }
        ?.let { (hour, n) ->
            if (n >= 3) {
                out.put("chores", "h" to if (hour == 12) "noon" else LocalTime.of(hour, 0).format(java.time.format.DateTimeFormatter.ofPattern("h a", java.util.Locale.UK)), "n" to n)
                chores.filter { year.time(it.at).hour == hour }.topKey()?.let { out.feature("chores", it) }
            }
        }
    year.rows.groupBy { it.key }.values.filter { p -> p.size >= 5 && p.all { year.time(it.at).hour.let { h -> h == 23 || h < 5 } } }.maxByOrNull { it.size }?.let { out.put("guilty", "t" to it.first().title, "n" to it.size) }
    val evenings = sittings.filter { s -> heard(s) >= 30 * 60_000 && !hands(s) && year.time(s.first().at).hour in 18..23 }
    if (evenings.size >= 3) {
        out.put("sunday", "n" to evenings.size); out.put("manta", "n" to evenings.size)
        evenings.flatten().topKey()?.let { out.feature("sunday", it); out.feature("manta", it) }
    }
    val long = sittings.filter { heard(it) >= 2 * 3_600_000 && !hands(it) }
    (long.sumOf(::heard) / 3_600_000).toInt().let { hours -> if (hours >= 5) { out.put("plants", "h" to hours); long.flatten().topKey()?.let { out.feature("plants", it) } } }
}

private fun genres(year: ToyYear, out: ToyQuirks) {
    if (year.genresOf.isEmpty()) return
    val byGenre = year.rows.mapNotNull { p -> year.genresOf[p.lead]?.firstOrNull()?.let { it to p } }.groupBy({ it.first }, { it.second })
    if (byGenre.size >= 8) out.put("cham", "n" to byGenre.size)
    if (byGenre.size >= 4) byGenre.entries.firstOrNull { it.value.size == 1 }?.let { (g, p) ->
        out.put("only1", "g" to g, "d" to year.dayText(p[0].at), "h" to year.timeText(p[0].at)); out.feature("only1", p[0].key)
    }
    if (year.span >= 90) byGenre.filter { (_, p) ->
        val days = ChronoUnit.DAYS.between(year.day(p.first().at), year.day(p.last().at)) + 1
        p.size >= 8 && days in 5..30 && year.day(p.first().at).isAfter(year.from.plusDays(14)) && year.day(p.last().at).isBefore(year.to.minusDays(14))
    }.maxByOrNull { it.value.size }?.let { (g, p) -> out.put("month1", "g" to g, "n" to (ChronoUnit.DAYS.between(year.day(p.first().at), year.day(p.last().at)) + 1).toInt()) }
    // Wool straight into chrome, or the other way: the looks furthest apart.
    year.rows.zipWithNext().firstOrNull { (a, b) ->
        val x = year.genresOf[a.lead]?.firstOrNull()?.let(::toyLook); val y = year.genresOf[b.lead]?.firstOrNull()?.let(::toyLook)
        abs(b.at - a.at - a.listenedMs) < 60_000 && setOf(x, y) == setOf("wool", "chrome")
    }?.let { (a, b) -> out.put("jump", "a" to year.genresOf.getValue(a.lead).first(), "b" to year.genresOf.getValue(b.lead).first(), "d" to year.dayText(b.at), "n" to 2) }
}

private fun who(year: ToyYear, out: ToyQuirks) {
    val heard = year.hours.sum().coerceAtLeast(1)
    ((0..4).sumOf { year.hours[it] } * 100 / heard).toInt().let { if (it >= 20) out.put("spy", "p" to it) }
    ((5..11).sumOf { year.hours[it] } * 100 / heard).toInt().let { if (it <= 4) out.put("vamp", "p" to it) }
    var run = 0; var best = 0
    for (p in year.rows) { if (p.ended == EncoreEnded.SKIPPED) run = 0 else run++; best = maxOf(best, run) }
    if (best >= 15 && year.rows.any { it.ended == EncoreEnded.SKIPPED }) out.put("wiz", "n" to best)
    year.rows.groupBy { it.key }.values.count { p -> p.first().let { it.ended == EncoreEnded.SKIPPED && it.listenedMs < 30_000 } }.let { if (it >= 20) out.put("urchin", "n" to it) }
}
