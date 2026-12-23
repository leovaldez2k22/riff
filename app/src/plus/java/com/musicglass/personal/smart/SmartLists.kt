package com.musicglass.personal.smart

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.metrolist.innertubex.models.YouTubeClient
import com.musicglass.personal.AppContainer
import com.musicglass.personal.AudioTagStore
import com.musicglass.personal.EncoreItem
import com.musicglass.personal.EncoreKind
import com.musicglass.personal.NeverPlaySet
import com.musicglass.personal.NeverPlayStore
import com.musicglass.personal.PHONE_LISTS_PREFS
import com.musicglass.personal.ProviderHttpException
import com.musicglass.personal.ProviderSessionManager
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.R
import com.musicglass.personal.SMART_LISTS_LIMIT
import com.musicglass.personal.SMART_LISTS_PREFIX
import com.musicglass.personal.UNVERIFIED_SCOPE_KEY
import com.musicglass.personal.encoreArtists
import com.musicglass.personal.isEncoreMixTrackBlocked
import com.musicglass.personal.watch.every
import com.musicglass.personal.watch.get
import com.musicglass.personal.watch.string
import com.musicglass.personal.watch.words
import io.ktor.client.statement.bodyAsText
import java.time.LocalDate
import java.util.Locale
import kotlinx.serialization.json.JsonElement
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/*
 * 1.0: playlists that fill themselves by the user's own rules, from what was played on this phone. Made anew every time
 * they are looked at; nothing is sent, except that the year of a song is asked of YouTube Music when a rule needs it.
 */

internal enum class SmartMood(val label: Int, val tags: Set<String>) { Calm(R.string.smart_calm, setOf("calm", "chill", "mellow")), Energetic(R.string.smart_energetic, setOf("energetic", "workout")),
    Happy(R.string.smart_happy, setOf("upbeat", "bright")), Moody(R.string.smart_moody, setOf("moody", "sad")) }
/** How often a song was played, in all. */
internal enum class SmartPlays(val label: Int, val fits: IntRange) { Once(R.string.smart_once, 1..1), Few(R.string.smart_few, 2..4), Often(R.string.smart_often, 5..19), Most(R.string.smart_most, 20..Int.MAX_VALUE) }
/** How long ago it was played last, in days. */
internal enum class SmartLast(val label: Int, val fits: LongRange) { Week(R.string.smart_week, 0L..7L), Month(R.string.smart_month, 0L..30L), NotMonth(R.string.smart_not_month, 31L..Long.MAX_VALUE), NotHalf(R.string.smart_not_half, 183L..Long.MAX_VALUE) }
internal enum class SmartYears(val label: Int, val fits: IntRange) { Twenties(R.string.smart_2020s, 2020..2029), Tens(R.string.smart_2010s, 2010..2019), Noughties(R.string.smart_2000s, 2000..2009), Nineties(R.string.smart_1990s, 1990..1999), Eighties(R.string.smart_1980s, 1980..1989), Older(R.string.smart_older, 1000..1979) }
internal enum class SmartOrder(val label: Int) { Most(R.string.smart_by_most), Latest(R.string.smart_by_latest), Longest(R.string.smart_by_longest), Mixed(R.string.smart_by_mixed) }

/** Null and empty ask for nothing. A song has to fit every rule, and one of [artists]. */
@Immutable internal data class SmartList(val id: String, val name: String, val artists: List<String> = emptyList(), val years: Set<SmartYears> = emptySet(), val mood: SmartMood? = null, val plays: SmartPlays? = null, val last: SmartLast? = null,
    val order: SmartOrder = SmartOrder.Most, val most: Int = 50) {
    val ruled get() = artists.isNotEmpty() || years.isNotEmpty() || mood != null || plays != null || last != null
}

internal fun encodeSmart(all: List<SmartList>): String = JSONArray().apply { all.forEach { one -> put(JSONObject().put("id", one.id).put("name", one.name).put("artists", JSONArray(one.artists)).put("years", JSONArray(one.years.map { it.name }))
    .put("mood", one.mood?.name).put("plays", one.plays?.name).put("last", one.last?.name).put("order", one.order.name).put("most", one.most)) } }.toString()
/** What a later version may have written and this one does not know is left out, not the whole list. */
internal fun decodeSmart(raw: String?): List<SmartList> = try { val all = JSONArray(raw ?: return emptyList())
    (0 until all.length()).mapNotNull { at -> val j = all.optJSONObject(at) ?: return@mapNotNull null; fun texts(key: String) = j.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
        val id = j.optString("id").ifBlank { return@mapNotNull null }
        SmartList(id, j.optString("name"), texts("artists"), texts("years").mapNotNullTo(LinkedHashSet()) { n -> SmartYears.entries.firstOrNull { it.name == n } }, SmartMood.entries.firstOrNull { it.name == j.optString("mood") }, SmartPlays.entries.firstOrNull { it.name == j.optString("plays") },
            SmartLast.entries.firstOrNull { it.name == j.optString("last") }, SmartOrder.entries.firstOrNull { it.name == j.optString("order") } ?: SmartOrder.Most, j.optInt("most", 50).coerceIn(1, 200)) }
} catch (_: JSONException) { emptyList() }

/** The rules, beside the phone's other playlists, so that clearing an account's data takes them too. */
internal class SmartStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PHONE_LISTS_PREFS, Context.MODE_PRIVATE)
    var revision by mutableIntStateOf(0); private set
    fun lists(scope: String): List<SmartList> = decodeSmart(prefs.getString(SMART_LISTS_PREFIX + scope, null))
    @Synchronized fun keep(scope: String, list: SmartList): Boolean { if (scope == UNVERIFIED_SCOPE_KEY) return false; val all = lists(scope); if (all.none { it.id == list.id } && all.size >= SMART_LISTS_LIMIT) return false
        write(scope, if (all.any { it.id == list.id }) all.map { if (it.id == list.id) list else it } else all + list); return true }
    @Synchronized fun delete(scope: String, id: String) = write(scope, lists(scope).filterNot { it.id == id })
    private fun write(scope: String, all: List<SmartList>) { prefs.edit(commit = true) { if (all.isEmpty()) remove(SMART_LISTS_PREFIX + scope) else putString(SMART_LISTS_PREFIX + scope, encodeSmart(all)) }; revision++ }
    companion object { @Volatile private var shared: SmartStore? = null
        fun get(context: Context) = shared ?: synchronized(this) { shared ?: SmartStore(context).also { shared = it } } }
}

/** A song as the rules look at it. [last] is the day it was played last. */
internal class SmartSong(val track: ProviderTrack, val plays: Int, val last: LocalDate)

internal fun smartSongs(db: SQLiteDatabase, scopes: List<String>, blocked: (ProviderTrack) -> Boolean): List<SmartSong> = if (scopes.isEmpty()) emptyList() else try {
    db.rawQuery("SELECT key,MAX(title),MAX(subtitle),MAX(artwork),SUM(plays),MAX(day) FROM stats_daily WHERE scope IN (${scopes.joinToString(",") { "?" }}) AND kind='song' GROUP BY key HAVING SUM(plays)>=1", scopes.toTypedArray()).use { c -> buildList { while (c.moveToNext()) {
        val track = EncoreItem(EncoreKind.SONG, c.getString(0), c.getString(1), c.getString(2), if (c.isNull(3)) null else c.getString(3), 0, 0).track() ?: continue
        val day = try { LocalDate.parse(c.getString(5)) } catch (_: java.time.format.DateTimeParseException) { continue }
        if (!blocked(track)) add(SmartSong(track, c.getInt(4), day)) } } }.distinctBy { it.track.videoId }
} catch (_: SQLiteException) { emptyList() }

/** The songs of [all] that [list] asks for. [year] and [tags] are null and empty for a song nothing is known of: it does not fit then. */
internal fun fill(list: SmartList, all: List<SmartSong>, today: LocalDate, year: (String) -> Int?, tags: (String) -> Set<String>, seed: Long = today.toEpochDay()): List<ProviderTrack> {
    val found = known(list, all, today, tags).filter { song -> list.years.isEmpty() || year(song.track.videoId)?.let { y -> list.years.any { y in it.fits } } == true }
    val order = when (list.order) { SmartOrder.Most -> found.sortedWith(compareByDescending<SmartSong> { it.plays }.thenByDescending { it.last }); SmartOrder.Latest -> found.sortedByDescending { it.last }; SmartOrder.Longest -> found.sortedBy { it.last }
        // The same all day, another tomorrow.
        SmartOrder.Mixed -> found.sortedBy { it.track.videoId }.shuffled(kotlin.random.Random(seed xor list.id.hashCode().toLong())) }
    return order.take(list.most).map { it.track }
}
/** Those that fit all that is known without asking anyone. */
internal fun known(list: SmartList, all: List<SmartSong>, today: LocalDate, tags: (String) -> Set<String>): List<SmartSong> { val wanted = list.artists.mapTo(HashSet()) { it.trim().lowercase(Locale.ROOT) }
    return all.filter { song -> (wanted.isEmpty() || encoreArtists(song.track.artist, null).any { it.second.lowercase(Locale.ROOT) in wanted }) && list.plays?.let { song.plays in it.fits } != false &&
        list.last?.let { (today.toEpochDay() - song.last.toEpochDay()) in it.fits } != false && list.mood?.let { mood -> tags("yt:" + song.track.videoId).any { it in mood.tags } } != false } }

/** The year a song came out, asked of YouTube Music once and kept; 0 where it names none. */
internal class SongYears(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("song_years", Context.MODE_PRIVATE)
    fun of(id: String): Int? = prefs.getInt(id, -1).takeIf { it > 0 }
    /** Asks for those of [ids] nothing is known of, fifty at a time, and at most [ASKS] times in one go. @return whether something new is known. */
    suspend fun learn(session: ProviderSessionManager, ids: List<String>): Boolean { var new = false
        for (some in ids.filter { prefs.getInt(it, -1) < 0 }.chunked(AT_ONCE).take(ASKS)) {
            val years = session.providerResult { val answer = session.innerTube.getQueue(YouTubeClient.WEB_REMIX, some, null); if (answer.status.value >= 400) throw ProviderHttpException(answer.status.value); readYears(session.json.parseToJsonElement(answer.bodyAsText())) }.getOrNull() ?: return new
            prefs.edit { some.forEach { putInt(it, years[it] ?: 0) } }; new = true }
        return new }
    companion object { private const val AT_ONCE = 50; private const val ASKS = 8; @Volatile private var shared: SongYears? = null
        fun get(context: Context) = shared ?: synchronized(this) { shared ?: SongYears(context).also { shared = it } } }
}
/** "Artist • Album • 1999" under each song. */
internal fun readYears(root: JsonElement): Map<String, Int> = root.every("playlistPanelVideoRenderer").mapNotNull { song -> val id = song["videoId"].string ?: return@mapNotNull null
    words(song["longBylineText"]).split("•").map { it.trim() }.lastOrNull { YEAR.matches(it) }?.let { id to it.toInt() } }.toMap()
private val YEAR = Regex("(18|19|20)\\d{2}")

/** Everything the rules need, read once for all lists. Off the main thread. */
internal class SmartSource(context: Context, private val scopes: List<String>) {
    private val app = context.applicationContext; private val today = LocalDate.now()
    private val years = SongYears.get(app); private val moods = AudioTagStore.get(app); private val read = HashMap<String, Set<String>>()
    private fun tags(id: String) = read.getOrPut(id) { moods.read(id)?.moodTags.orEmpty() }
    private val songs by lazy { val entries = NeverPlayStore.get(app).entries(scopes.first()); val never = NeverPlaySet(entries); val names = entries.filter { it.artist && it.name.isNotBlank() }.mapTo(HashSet()) { it.name.lowercase() }
        smartSongs(AppContainer.get(app).libraryState.readableDatabase, scopes) { isEncoreMixTrackBlocked(it, never, names) } }
    fun fill(list: SmartList) = fill(list, songs, today, years::of, ::tags)
    /** What is played most, for the choice of artists. */
    fun artists(): List<String> { val sum = HashMap<String, Int>(); songs.forEach { song -> encoreArtists(song.track.artist, null).forEach { (_, name) -> sum.merge(name, song.plays, Int::plus) } }; return sum.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key } }
    suspend fun learn(list: SmartList, session: ProviderSessionManager) = list.years.isNotEmpty() && years.learn(session, known(list, songs, today, ::tags).map { it.track.videoId })
}
