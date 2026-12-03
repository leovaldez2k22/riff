// Lint does not follow rawQuery(...).use { } and reports each cursor as unclosed. Every cursor in this file is closed by use.
@file:SuppressLint("Recycle")

package com.musicglass.personal

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.content.edit
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What is remembered of each year's story, on this phone only: its number, its scenes and its room. */
internal class ToyboxMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("toybox", Context.MODE_PRIVATE)
    /** The number every choice of [year]'s story hangs on: made once, so opening it again tells the same story. */
    fun seed(year: Int, fresh: () -> Int = { kotlin.random.Random.nextInt(1, Int.MAX_VALUE) }): Int =
        prefs.getInt("seed_$year", 0).takeIf { it != 0 } ?: fresh().also { prefs.edit { putInt("seed_$year", it) } }
    private fun list(key: String) = prefs.getString(key, null).orEmpty().split(',').filter(String::isNotEmpty)
    fun scenes(year: Int): List<String> = list("ids_$year")
    fun past(year: Int): ToyPast? = list("kinds_$year").takeIf { it.isNotEmpty() }
        ?.let { ToyPast(it, prefs.getString("room_$year", null) ?: "studio", prefs.getInt("total_$year", 0)) }
    /** The story was started: [scenes] are its scenes and [kinds] what they show. */
    fun seen(year: Int, scenes: List<String>, kinds: List<String>, room: String, totalMinutes: Int) = prefs.edit {
        putString("ids_$year", scenes.joinToString(",")); putString("kinds_$year", kinds.joinToString(",")); putString("room_$year", room); putInt("total_$year", totalMinutes)
    }
    fun opened(year: Int) = scenes(year).isNotEmpty()
    /** True the one time a year's story may be told of in a notification, when it is [ready]. */
    fun announce(year: Int, ready: () -> Boolean): Boolean = !prefs.getBoolean("told_$year", false) && ready().also { if (it) prefs.edit { putBoolean("told_$year", true) } }
    /** The card on Home, put away for this year. */
    fun putAway(year: Int) = prefs.edit { putBoolean("away_$year", true) }
    fun isPutAway(year: Int) = prefs.getBoolean("away_$year", false)
}

/** Reads a year's plays and Encore's summary of it, and hands them to [toyboxFacts]. Call off the main thread. */
internal class ToyboxRepository(private val db: LibraryStateDb, private val encore: EncoreRepository, private val memory: ToyboxMemory,
    private val genres: (List<String>) -> Map<String, List<String>> = { emptyMap() }, private val zone: () -> ZoneId = ZoneId::systemDefault) {

    private fun period(year: Int) = EncorePeriod(EncoreRange.Year, LocalDate.of(year, 1, 1), LocalDate.of(year + 1, 1, 1))
    private fun marks(list: List<String>) = list.joinToString(",", "(", ")") { "?" }

    /** Whether [year] holds enough for a story. Two sums; cheap enough for Home to ask. */
    fun ready(scopes: List<String>, year: Int): Boolean {
        val p = period(year)
        return toyboxEnough(encore.quick(scopes, p).first, encore.top(scopes, p, EncoreKind.SONG, EncoreSort.Plays, TOY_MIN_SONGS).size)
    }

    fun facts(scopes: List<String>, year: Int, now: Long, name: String, sound: Boolean): JsonObject? {
        val p = period(year)
        val summary = encore.summary(scopes, p, now)
        val songs = encore.top(scopes, p, EncoreKind.SONG, EncoreSort.Plays, Int.MAX_VALUE)
        val artists = summary.top(EncoreKind.ARTIST)
        val rows = rows(scopes, p, now)
        val earlier = encore.historyStart(scopes)?.takeIf { it.isBefore(p.start) }
        return toyboxFacts(ToyYear(year, zone(), java.time.Instant.ofEpochMilli(now).atZone(zone()).toLocalDate(), name.trim().substringBefore(' ').take(16),
            memory.seed(year), sound, summary.listenedMs, summary.plays, summary.artists, encore.daily(scopes, p), summary.hours, songs, artists, summary.top(ENCORE_GENRE_KIND),
            summary.habits.discovery, if (earlier == null) 0 else newArtists(scopes, p), summary.habits.completion, summary.historyStart, rows,
            genres(rows.map { it.lead }.distinct()), if (earlier == null) emptyList() else left(scopes, p), memory.past(year - 1), memory.scenes(year)))
    }

    private fun rows(scopes: List<String>, p: EncorePeriod, now: Long): List<ToyPlay> {
        val from = p.start.atStartOfDay(zone()).toInstant().toEpochMilli(); val to = p.end.atStartOfDay(zone()).toInstant().toEpochMilli()
        return db.readableDatabase.rawQuery("SELECT played_at,media_id,title,artist,album,listened_ms,duration_ms,ended FROM history_events WHERE scope IN ${marks(scopes)} AND music=1 " +
            "AND played_at>=? AND played_at<? ORDER BY played_at", (scopes + from.toString() + minOf(to, now + 1).toString()).toTypedArray()).use { c ->
            buildList { while (c.moveToNext()) add(ToyPlay(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getLong(5), if (c.isNull(6)) null else c.getLong(6), c.getInt(7))) }
        }
    }

    /** Artists whose first day in all of history falls in [p]. */
    private fun newArtists(scopes: List<String>, p: EncorePeriod): Int = db.readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM (SELECT 1 FROM stats_daily WHERE scope IN ${marks(scopes)} AND kind='artist' GROUP BY lower(title) HAVING MIN(day)>=? AND MIN(day)<?)",
        (scopes + p.start.toString() + p.end.toString()).toTypedArray()).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    private fun left(scopes: List<String>, p: EncorePeriod): List<String> = db.readableDatabase.rawQuery(
        "SELECT MAX(title) FROM stats_daily WHERE scope IN ${marks(scopes)} AND kind='song' AND day<? GROUP BY key HAVING SUM(plays)>=10 AND MAX(day)<? ORDER BY SUM(plays) DESC",
        (scopes + p.end.toString() + p.start.toString()).toTypedArray()).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
}

/** What the page says it showed, "id,id|kind,kind": short lists of plain words, or null. */
internal fun toyboxSeen(text: String): Pair<List<String>, List<String>>? {
    if (text.length > 1_000) return null
    val parts = text.split('|').map { it.split(',') }
    if (parts.size != 2 || parts.any { p -> p.size > 40 || p.any { w -> w.length !in 2..12 || !w.all { it in 'a'..'z' || it in '0'..'9' } } }) return null
    return parts[0] to parts[1]
}

/** [facts] with what only the screen knows: whether to start with sound. Written as the one script the page is given. */
internal fun toyboxScript(facts: JsonObject): String = "const FACTS=$facts;"

internal fun JsonObject.toyText(key: String): String = (this[key] as? JsonPrimitive)?.content.orEmpty()
