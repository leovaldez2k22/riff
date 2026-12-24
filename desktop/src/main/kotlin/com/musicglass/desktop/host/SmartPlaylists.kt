package com.musicglass.desktop

import com.musicglass.data.Scopes
import com.musicglass.data.encore.SongUse
import com.musicglass.desktop.automix.*
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

/** Feature 53: how fast the songs of a smart playlist are. */
internal enum class SmartTempo(val label: String, val range: ClosedFloatingPointRange<Double>?) {
    Any("Any", null), Slow("Under 100", 1.0..99.99), Medium("100 to 120", 100.0..120.0), Fast("Over 120", 120.01..400.0)
}
internal enum class SmartOrder(val label: String) { Plays("Most played"), Rested("Longest rested"), New("Newest finds") }

/** Feature 53: "played [plays] times or more, not in the last [rest] days, [tempo]". */
internal data class SmartRule(val id: String, val name: String, val plays: Int = 5, val rest: Int = 0, val tempo: SmartTempo = SmartTempo.Any, val order: SmartOrder = SmartOrder.Plays) {
    fun words(): String = listOfNotNull(if (plays > 1) "played $plays times or more" else "every song you played", when (rest) { 0 -> null; 30 -> "not this month"; 7 -> "not this week"; else -> "not in ${rest / 30} months" },
        if (tempo == SmartTempo.Any) null else "${tempo.label.lowercase()} beats a minute").joinToString(", ").replaceFirstChar(Char::uppercase)
    fun toJson(): JsonObject = buildJsonObject { put("id", id); put("name", name); put("plays", plays); put("rest", rest); put("tempo", tempo.name); put("order", order.name) }
}
internal val SMART_PLAYS = listOf(1, 3, 5, 10, 25)
internal val SMART_REST = listOf(0, 7, 30, 90, 180)
internal const val MAX_SMART_PLAYLISTS = 50
private const val SMART_SONGS = 100
/** Looking up a song costs a read, so only this many of the best candidates are looked at. */
private const val SMART_LOOKUPS = 1_500
private const val SMART_ID = "smart:"
internal fun isSmartPlaylist(id: String) = id.startsWith(SMART_ID)
internal fun newSmartId() = SMART_ID + java.util.UUID.randomUUID()
internal fun smartRuleFromJson(json: JsonObject): SmartRule? {
    fun text(key: String) = (json[key] as? JsonPrimitive)?.contentOrNull
    val id = text("id")?.takeIf { isSmartPlaylist(it) && it.length <= 60 } ?: return null
    val name = text("name")?.trim()?.take(100)?.ifBlank { null } ?: return null
    return SmartRule(id, name, text("plays")?.toIntOrNull()?.takeIf { it in SMART_PLAYS } ?: 5, text("rest")?.toIntOrNull()?.takeIf { it in SMART_REST } ?: 0,
        SmartTempo.entries.firstOrNull { it.name == text("tempo") } ?: SmartTempo.Any, SmartOrder.entries.firstOrNull { it.name == text("order") } ?: SmartOrder.Plays)
}

/** [untimed]: how many songs would fit but have no tempo yet. */
internal data class SmartPlaylist(val rule: SmartRule, val songs: List<SongItem>, val untimed: Int = 0)

/** What [rule] gives today. [resolve] finds a song by its id (null: gone or blocked); [bpm] its tempo, null when unknown. */
internal fun smartPlaylist(rule: SmartRule, use: Map<String, SongUse>, today: LocalDate, resolve: (String) -> SongItem?, bpm: (SongItem) -> Double?): SmartPlaylist {
    val latest = today.minusDays(rule.rest.toLong())
    val fits = use.entries.filter { it.value.plays >= rule.plays && (rule.rest == 0 || it.value.lastDay < latest) }.sortedWith(when (rule.order) {
        SmartOrder.Plays -> compareByDescending<Map.Entry<String, SongUse>> { it.value.plays }.thenByDescending { it.value.listenedMs }
        SmartOrder.Rested -> compareBy<Map.Entry<String, SongUse>> { it.value.lastDay }.thenByDescending { it.value.plays }
        SmartOrder.New -> compareByDescending<Map.Entry<String, SongUse>> { it.value.firstDay }.thenByDescending { it.value.plays }
    }.thenBy { it.key })
    val songs = ArrayList<SongItem>(); val seen = HashSet<String>(); var untimed = 0
    for (entry in fits.take(SMART_LOOKUPS)) {
        if (songs.size >= SMART_SONGS) break
        val song = resolve(entry.key) ?: continue
        if (!seen.add(neverPlayVideoId(song) ?: song.id)) continue
        if (rule.tempo.range != null) { val speed = bpm(song); if (speed == null) { untimed++; continue }; if (speed !in rule.tempo.range) continue }
        songs += song
    }
    return SmartPlaylist(rule, songs, untimed)
}

/** Reads the history on a lane of its own; the lists are worked out again whenever Library or one of them is opened. */
internal class SmartPlaylists(private val host: HostContext) {
    private var job: Job? = null
    private var generation = 0L
    fun accountChanged() { generation++; job?.cancel(); host.mutableState.value = host.snapshot.copy(smartPlaylists = emptyList()) }
    fun save(rule: SmartRule) = with(host) {
        val clean = checkNotNull(smartRuleFromJson(rule.toJson())) { "A smart playlist needs a name" }
        val at = snapshot.smartRules.indexOfFirst { it.id == clean.id }
        if (at < 0 && snapshot.smartRules.size >= MAX_SMART_PLAYLISTS) { mutableState.value = snapshot.copy(noticeSerial = snapshot.noticeSerial + 1, notificationMessage = "Riff keeps up to $MAX_SMART_PLAYLISTS smart playlists"); return@with }
        mutableState.value = snapshot.copy(smartRules = if (at < 0) snapshot.smartRules + clean else snapshot.smartRules.toMutableList().also { it[at] = clean })
        load()
    }
    fun delete(id: String) = with(host) {
        mutableState.value = snapshot.copy(smartRules = snapshot.smartRules.filterNot { it.id == id }, smartPlaylists = snapshot.smartPlaylists.filterNot { it.rule.id == id })
        if (snapshot.currentRoute == WorkspaceRoute.PlaylistDetail && snapshot.activePlaylistId == id) navigate(WorkspaceRoute.Library)
    }
    fun load(): Unit = with(host) {
        val authority = library ?: return
        val rules = snapshot.smartRules
        job?.cancel()
        if (rules.isEmpty()) { if (snapshot.smartPlaylists.isNotEmpty()) mutableState.value = snapshot.copy(smartPlaylists = emptyList()); return }
        val ticket = ++generation; val token = accounts.token.value; val blocks = snapshot.neverPlayEntries.toList()
        val scopes = listOf(token.scope, Scopes.LOCAL).distinct()
        job = scope.launch(Dispatchers.IO) {
            try {
                val use = songUse().orEmpty()
                val streamed = streamedTempos(File(directory, "automix"))
                val found = HashMap<String, SongItem?>()
                val lists = rules.map { rule -> smartPlaylist(rule, use, LocalDate.now(), resolve = { id -> found.getOrPut(id) {
                    scopes.firstNotNullOfOrNull { authority.store.get(it, id) }?.takeIf { it.available && !it.isEpisode }?.let(authority::song)?.takeIf { !it.isLive && !neverPlayBlocks(it, blocks) }
                } }, bpm = { song -> dj.tempo(song) ?: streamedTempoKey(song).takeIf { it.isNotEmpty() }?.let(streamed::read)?.bpm }) }
                enqueue { if (ticket == generation && accounts.isCurrent(token) && snapshot.running) mutableState.value = snapshot.copy(smartPlaylists = lists) }
            } catch (cancel: CancellationException) { throw cancel
            } catch (_: Exception) { enqueue { if (ticket == generation && accounts.isCurrent(token) && snapshot.running) mutableState.value = snapshot.copy(smartPlaylists = rules.map { SmartPlaylist(it, emptyList()) }) } }
        }
    }
}

/** Every rule has its tile at once; its songs come when they are worked out. */
internal fun smartShown(rules: List<SmartRule>, ready: List<SmartPlaylist>): List<SmartPlaylist> = rules.map { rule -> ready.firstOrNull { it.rule.id == rule.id }?.copy(rule = rule) ?: SmartPlaylist(rule, emptyList()) }
