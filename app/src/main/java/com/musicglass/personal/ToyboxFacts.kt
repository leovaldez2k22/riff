package com.musicglass.personal

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * Toybox, the year-end story (0.46.0): the facts of one year, worked out once from what Encore keeps and handed to the
 * page in assets/toybox as one block. Pure. The totals and top lists come from Encore's own summary, so a number here is
 * the number the Encore page shows; what the page says beyond that is counted from the plays. A fact that is not there
 * (too little listening, genres off) is left out, and the scenes that need it are never picked.
 */

/** One play, as the facts read it. */
internal data class ToyPlay(val at: Long, val key: String, val title: String, val artist: String, val album: String? = null,
    val listenedMs: Long = 0, val durationMs: Long? = null, val ended: Int = EncoreEnded.PLAYING, val artwork: String? = null, val albumId: String? = null) {
    val credits: List<String> = encoreArtists(artist, null).map { it.second }
    val lead: String get() = credits.firstOrNull() ?: artist
}

internal data class ToySong(val key: String, val title: String, val artist: String, val plays: Int)

/** A count and the word for it, for one thing and for many. */
internal data class ToyCount(val n: Int, val one: String, val many: String)

/** What the story of an earlier year showed and said: kept on this phone so the next one differs. */
internal data class ToyPast(val kinds: List<String>, val room: String, val totalMinutes: Int)

/** What the facts are worked out from. [songs] by plays and [artists] by time, both as the Encore page lists them. */
internal class ToyYear(
    val year: Int, val zone: ZoneId, val today: LocalDate, val name: String, val seed: Int, val sound: Boolean,
    val listenedMs: Long, val plays: Int, val artistCount: Int, val daily: Map<LocalDate, Long>, val hours: LongArray,
    val songs: List<EncoreItem>, val artists: List<EncoreItem>, val genres: List<EncoreItem>,
    val discovery: Float?, val newArtists: Int, val completion: Float?, val historyStart: LocalDate?,
    val rows: List<ToyPlay>, val genresOf: Map<String, List<String>> = emptyMap(),
    /** Songs played ten times or more before this year and not once in it, most played first. */
    val left: List<String> = emptyList(),
    val past: ToyPast? = null, val keep: List<String> = emptyList(),
    /** The top artist's photo as Encore saved it, for the story's pictures; null until Encore has found one. */
    val artistPhoto: String? = null) {

    private val january = LocalDate.of(year, 1, 1)
    /** The first day the story tells of: 1 January, or the first play of someone who joined later. */
    val from: LocalDate = maxOf(january, historyStart ?: rows.firstOrNull()?.let { day(it.at) } ?: january)
    val to: LocalDate = minOf(today, LocalDate.of(year, 12, 31))
    val span: Int = (ChronoUnit.DAYS.between(from, to) + 1).toInt().coerceAtLeast(1)
    /** Riff has not heard most of the year, so nothing is said about a whole one. */
    val short: Boolean = from.isAfter(january.plusDays(31))

    fun day(at: Long): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    fun time(at: Long): java.time.LocalTime = Instant.ofEpochMilli(at).atZone(zone).toLocalTime()
    fun dayText(day: LocalDate): String = day.format(DAY)
    fun dayText(at: Long): String = dayText(day(at))
    fun timeText(at: Long): String = time(at).format(TIME)

    companion object {
        private val DAY = DateTimeFormatter.ofPattern("d MMMM", Locale.UK)
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.UK)
    }
}

/** The facts that only some years have, by the scene each belongs to. */
internal class ToyQuirks {
    private val all = LinkedHashMap<String, JsonObject>()
    private val tracks = LinkedHashMap<String, String>()
    fun put(id: String, vararg facts: Pair<String, Any>) { all[id] = JsonObject(facts.associate { it.first to json(it.second) }) }
    /** The track quirk scene [id] features, by its key: the most played of the group the scene is about. */
    fun feature(id: String, key: String) { tracks[id] = key }
    fun featured(id: String): String? = tracks[id]
    fun has(id: String) = id in all
    operator fun get(id: String): JsonObject? = all[id]
    val ids: Set<String> get() = all.keys
    fun toJson() = JsonObject(all)

    private fun json(value: Any): JsonElement = when (value) {
        is String -> JsonPrimitive(value.take(TOY_TEXT))
        is Number -> JsonPrimitive(value)
        is ToyCount -> JsonArray(listOf(JsonPrimitive(value.n), JsonPrimitive(value.one), JsonPrimitive(value.many)))
        is List<*> -> JsonArray(value.map { json(it!!) })
        else -> error("toybox fact")
    }
}

/** The longest name or title the page is given. */
internal const val TOY_TEXT = 120

/** Less than this and there is no Toybox; the plain year story stays. Enough for every place in the story to have a scene. */
internal const val TOY_MIN_MS = 5 * 3_600_000L
internal const val TOY_MIN_SONGS = 30
internal fun toyboxEnough(listenedMs: Long, songs: Int) = listenedMs >= TOY_MIN_MS && songs >= TOY_MIN_SONGS

/** The day the story comes out, and the last day its card is shown: 1 December to 31 January. */
internal fun toyboxSeason(today: LocalDate): Int? = when (today.monthValue) { 12 -> today.year; 1 -> today.year - 1; else -> null }

/** The looks, one per kind of music: candy strings, wool, chrome, pearl. */
private val LOOKS = mapOf(
    "wool" to setOf("Folk", "Country", "Blues", "Classical", "Singer-songwriter", "Gospel", "Soul", "Soundtrack", "Reggae"),
    "chrome" to setOf("Rock", "Alternative rock", "Indie rock", "Punk", "Metal", "Hip hop", "Trap", "Electronic", "House", "Techno", "Trance", "Drum and bass", "Dubstep"),
    "pearl" to setOf("R&B", "Ambient", "Lo-fi", "Jazz"))

/** [genre]'s look; anything not listed is candy. */
internal fun toyLook(genre: String): String = LOOKS.entries.firstOrNull { genre in it.value }?.key ?: "candy"

private fun look(year: ToyYear, night: Int, morning: Int): String {
    if (year.genres.isNotEmpty()) return year.genres.groupBy { toyLook(it.title) }.mapValues { e -> e.value.sumOf { it.listenedMs } }.maxBy { it.value }.key
    return when { morning > 30 -> "wool"; night > 40 -> if ((year.completion ?: 1f) < .6f) "chrome" else "pearl"; else -> "candy" }
}

private fun percent(part: Long, whole: Long) = if (whole <= 0) 0 else (part * 100.0 / whole).roundToInt()

/** The whole block, or null when there is too little to tell. */
internal fun toyboxFacts(year: ToyYear): JsonObject? {
    if (!toyboxEnough(year.listenedMs, year.songs.size) || year.songs.size < 5 || year.artists.isEmpty()) return null
    val dayIndex = { day: LocalDate -> (day.dayOfYear - 1).coerceAtMost(364) }
    val minutes = IntArray(365)
    year.daily.forEach { (day, ms) -> if (day.year == year.year) minutes[dayIndex(day)] += (ms / 60_000.0).roundToInt() }
    val heard = year.hours.sum()
    val night = percent(listOf(22, 23, 0, 1, 2, 3).sumOf { year.hours[it] }, heard)
    val morning = percent((5..9).sumOf { year.hours[it] }, heard)
    val top = year.songs.first()
    val artist = year.artists.first()
    val recorded = year.daily.values.sum()
    val artistDays = year.rows.filter { p -> p.credits.any { it.equals(artist.title, ignoreCase = true) } }.map { year.day(it.at) }.distinct().sorted()
    val quirks = ToyQuirks().also { toyQuirks(year, it) }
    val variety = (year.songs.size.toFloat() / year.plays.coerceAtLeast(1)).coerceIn(.05f, .95f)
    val streak = encoreStreak(year.daily)
    val room = if (year.past != null && year.past.room != "sea") "sea" else "studio"
    val songOfDay = year.rows.groupBy { year.day(it.at) }.mapValues { e -> e.value.groupingBy { it.key }.eachCount().maxBy { it.value }.key }
    val dayTitles = songOfDay.values.distinct()
    val titles = year.rows.associate { it.key to it.title }
    // The track each quirk scene names: its own title, or the most played of the group the scene is about.
    val songByKey = year.songs.associateBy { it.key }
    val featured = LinkedHashMap<String, EncoreItem>()
    quirks.ids.forEach { id ->
        val title = (quirks[id]?.get("t") as? JsonPrimitive)?.content
        val song = quirks.featured(id)?.let(songByKey::get)
            ?: title?.let { t -> year.songs.firstOrNull { it.title == t } }
        if (song != null) featured[id] = song
    }
    fun text(s: String) = JsonPrimitive(s.take(TOY_TEXT))
    fun ints(list: Iterable<Int>) = JsonArray(list.map { JsonPrimitive(it) })
    fun texts(list: Iterable<String>) = JsonArray(list.map(::text))
    val genreTime = year.genres.sumOf { it.listenedMs }
    val albumRun = toyAlbumRun(year.rows)
    return JsonObject(linkedMapOf(
        "year" to JsonPrimitive(year.year), "name" to text(year.name), "th" to text(look(year, night, morning)), "room" to text(room),
        "seed" to JsonPrimitive(year.seed), "short" to JsonPrimitive(year.short), "n" to JsonPrimitive(year.span),
        "since" to text(if (year.short) "Since ${year.dayText(year.from)}" else "This year"),
        "D" to ints(minutes.asIterable()), "H" to ints(year.hours.map { (it / 1000).toInt() }),
        "total" to JsonPrimitive((year.listenedMs / 60_000.0).roundToInt()), "playsAll" to JsonPrimitive(year.plays),
        "streakN" to JsonPrimitive(streak), "streakEnd" to JsonPrimitive(toyStreakEnd(year.daily, streak)?.let(dayIndex) ?: 0),
        "night" to JsonPrimitive(night), "morn" to JsonPrimitive(morning), "peak" to JsonPrimitive(year.hours.withIndex().maxBy { it.value }.index),
        "songs" to JsonArray(year.songs.take(5).map { texts(listOf(it.title, it.subtitle)) }),
        "trackIds" to texts(year.songs.take(12).map { it.key }),
        "plays" to JsonPrimitive(top.plays), "topH" to JsonPrimitive((top.listenedMs / 3_600_000.0).roundToInt()),
        "art" to text(artist.title), "share" to JsonPrimitive(percent(artist.listenedMs, recorded)),
        "others" to texts(year.artists.drop(1).map { it.title }.filter { !it.equals(artist.title, ignoreCase = true) }.distinct().take(2)),
        "fan" to ints(artistDays.map(dayIndex).distinct()), "fandays" to JsonPrimitive(artistDays.size), "fanrun" to JsonPrimitive(toyRun(artistDays)),
        "arts" to JsonPrimitive(year.artistCount), "disc" to JsonPrimitive(year.discovery ?: variety), "fin" to JsonPrimitive(year.completion ?: .5f),
        "newA" to JsonPrimitive(if (year.discovery == null) 0 else year.newArtists),
        "album" to (albumRun?.let { JsonArray(listOf(text(it.first), JsonPrimitive(it.second))) } ?: JsonNull),
        "gen" to JsonArray(year.genres.take(5).map { JsonArray(listOf(text(it.title), JsonPrimitive(percent(it.listenedMs, genreTime)))) }),
        "eras" to (toyEras(year)?.let(::texts) ?: JsonNull), "shift" to (toyShift(year)?.let { texts(listOf(it.first, it.second)) } ?: JsonNull),
        "rank" to ints(toyRace(year)), "dt" to texts(dayTitles.map { titles[it].orEmpty() }),
        "di" to ints((0 until 365).map { i -> songOfDay[LocalDate.of(year.year, 1, 1).plusDays(i.toLong())]?.let(dayTitles::indexOf) ?: -1 }),
        "q" to quirks.toJson(), "old" to texts(year.past?.kinds.orEmpty()), "keep" to texts(year.keep),
        // The track each quirk scene names, so the page can show its cover and artist.
        "tr" to JsonObject(featured.mapValues { (_, song) -> JsonObject(mapOf("t" to text(song.title), "a" to text(song.subtitle))) }),
        "prev" to (year.past?.let { JsonObject(mapOf("total" to JsonPrimitive(it.totalMinutes))) } ?: JsonNull),
        "sound" to JsonPrimitive(year.sound),
        // Read and taken out again by the story's window (ToyboxCovers.kt): the page never sees an address.
        TOY_COVER_URLS to JsonObject(toyCoverUrls(year, year.artistPhoto, albumRun?.first, featured).mapValues { JsonPrimitive(it.value) })))
}

/** The longest run of days in a row in [days], which are sorted and distinct. */
internal fun toyRun(days: List<LocalDate>): Int {
    var best = 0; var run = 0; var last: LocalDate? = null
    for (day in days) { run = if (last?.plusDays(1) == day) run + 1 else 1; best = maxOf(best, run); last = day }
    return best
}

/** The last day of the first run of [length] days at Encore's streak floor. */
private fun toyStreakEnd(daily: Map<LocalDate, Long>, length: Int): LocalDate? {
    var run = 0; var last: LocalDate? = null
    for (day in daily.filterValues { it >= ENCORE_STREAK_MS }.keys.sorted()) {
        run = if (last?.plusDays(1) == day) run + 1 else 1
        if (run == length) return day
        last = day
    }
    return null
}

/** The most different songs of one album played one after another, from six on. */
private fun toyAlbumRun(rows: List<ToyPlay>): Pair<String, Int>? {
    var best: Pair<String, Int>? = null; var album: String? = null; val songs = HashSet<String>()
    for (play in rows) {
        if (play.album.isNullOrBlank() || play.album != album) { album = play.album?.takeIf(String::isNotBlank); songs.clear() }
        if (album != null) { songs += play.key; if (songs.size >= 6 && songs.size > (best?.second ?: 0)) best = album to songs.size }
    }
    return best
}

/** The genre heard longest among [rows], or null when none of their artists has one. */
private fun topGenre(year: ToyYear, rows: List<ToyPlay>): String? = rows.flatMap { p -> year.genresOf[p.lead].orEmpty().take(1).map { it to p.listenedMs.coerceAtLeast(1) } }
    .groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }.maxByOrNull { it.value }?.key

/** Each quarter's genre, when every quarter has one and they are not all the same. */
private fun toyEras(year: ToyYear): List<String>? {
    if (year.short || year.genresOf.isEmpty()) return null
    val quarters = (0..3).map { q -> topGenre(year, year.rows.filter { (year.day(it.at).monthValue - 1) / 3 == q }) ?: return null }
    return quarters.takeIf { it.distinct().size > 1 }
}

/** The genre of the first third of the time against the last third's, over half a year or more. */
private fun toyShift(year: ToyYear): Pair<String, String>? {
    if (year.span < 180 || year.genresOf.isEmpty()) return null
    val third = year.span / 3L
    val before = topGenre(year, year.rows.filter { year.day(it.at).isBefore(year.from.plusDays(third)) }) ?: return null
    val after = topGenre(year, year.rows.filter { year.day(it.at).isAfter(year.to.minusDays(third)) }) ?: return null
    return (before to after).takeIf { before != after }
}

/** The place of each of the five songs among themselves at the end of each month, song by song, by plays so far. */
private fun toyRace(year: ToyYear): List<Int> {
    val five = year.songs.take(5).map { it.key }
    val month = year.rows.groupBy { it.key }.filterKeys(five::contains).mapValues { e -> e.value.groupingBy { year.day(it.at).monthValue }.eachCount() }
    val places = (1..12).map { m ->
        val sofar = five.map { key -> if (m == 12) 0 else (1..m).sumOf { month[key]?.get(it) ?: 0 } }
        // Songs not heard yet stand last, the year's top song behind them all.
        val order = five.indices.sortedWith(compareByDescending<Int> { sofar[it] }.thenBy { if (sofar[it] == 0 && m < 12) -it else it })
        five.indices.map { order.indexOf(it) + 1 }
    }
    return five.indices.flatMap { song -> places.map { it[song] } }
}
