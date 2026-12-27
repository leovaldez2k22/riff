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
internal enum class SmartOrder(val label: String) { Plays("Most played"), Rested("Longest rested"), New("Newest finds"), Latest("Last played"), Mixed("Mixed, new each day") }
/** 0.51.0: the phone's moods and decades, under the phone's own names, so that one set of rules can serve both. */
internal enum class SmartMood(val label: String, val tags: Set<String>) {
    Calm("Calm", setOf("calm", "chill", "mellow")), Energetic("Energetic", setOf("energetic", "workout")), Happy("Happy", setOf("upbeat", "bright")), Moody("Moody", setOf("moody", "sad"))
}
internal enum class SmartYears(val label: String, val range: IntRange) {
    Twenties("2020s", 2020..2029), Tens("2010s", 2010..2019), Noughties("2000s", 2000..2009), Nineties("1990s", 1990..1999), Eighties("1980s", 1980..1989), Older("Older", 1..1979)
}

/**
 * Feature 53: "played [plays] times or more, not in the last [rest] days, [tempo]"; since 0.51.0 also at most [playsTo]
 * times, within the last [within] days, by one of [artists], from one of [years], in a [mood], [most] songs at most.
 */
internal data class SmartRule(val id: String, val name: String, val plays: Int = 5, val rest: Int = 0, val tempo: SmartTempo = SmartTempo.Any, val order: SmartOrder = SmartOrder.Plays,
    val playsTo: Int? = null, val within: Int = 0, val artists: List<String> = emptyList(), val years: Set<SmartYears> = emptySet(), val mood: SmartMood? = null, val most: Int = SMART_SONGS) {
    fun words(): String = listOfNotNull(when { playsTo == 1 -> "played once"; playsTo != null -> "played $plays to $playsTo times"; plays > 1 -> "played $plays times or more"; else -> "every song you played" },
        artists.takeIf { it.isNotEmpty() }?.let { "by " + if (it.size < 2) it.first() else it.dropLast(1).joinToString(", ") + " or " + it.last() },
        years.takeIf { it.isNotEmpty() }?.let { all -> "from the " + SmartYears.entries.filter { it in all }.joinToString(" or ") { if (it == SmartYears.Older) "years before 1980" else it.label } },
        mood?.label?.lowercase(),
        when (within) { 0 -> null; 7 -> "this week"; 30 -> "this month"; else -> "in the last ${within / 30} months" },
        when (rest) { 0 -> null; 30 -> "not this month"; 7 -> "not this week"; else -> "not in ${rest / 30} months" },
        if (tempo == SmartTempo.Any) null else "${tempo.label.lowercase()} beats a minute").joinToString(", ").replaceFirstChar(Char::uppercase)
    fun toJson(): JsonObject = buildJsonObject {
        put("id", id); put("name", name); put("plays", plays); put("rest", rest); put("tempo", tempo.name); put("order", order.name)
        playsTo?.let { put("playsTo", it) }; if (within > 0) put("within", within)
        if (artists.isNotEmpty()) putJsonArray("artists") { artists.forEach { add(it) } }
        if (years.isNotEmpty()) putJsonArray("years") { years.forEach { add(it.name) } }
        mood?.let { put("mood", it.name) }; put("most", most)
    }
}
/** How often: at least so many times, or between the two. The phone's own four are among them. */
internal val SMART_PLAYS = listOf(1 to null, 1 to 1, 2 to 4, 5 to 19, 3 to null, 5 to null, 10 to null, 20 to null, 25 to null)
internal val SMART_REST = listOf(0, 7, 30, 90, 180)
internal val SMART_WITHIN = listOf(0, 7, 30, 90)
internal val SMART_MOST = listOf(25, 50, 100, 200)
internal const val SMART_ARTISTS = 20
internal const val MAX_SMART_PLAYLISTS = 50
private const val SMART_SONGS = 100
/** Looking up a song costs a read, so only this many of the best candidates are looked at. */
private const val SMART_LOOKUPS = 1_500
private const val SMART_ID = "smart:"
internal fun isSmartPlaylist(id: String) = id.startsWith(SMART_ID)
internal fun newSmartId() = SMART_ID + java.util.UUID.randomUUID()
internal fun smartRuleFromJson(json: JsonObject): SmartRule? {
    fun text(key: String) = (json[key] as? JsonPrimitive)?.contentOrNull
    fun texts(key: String) = (json[key] as? JsonArray)?.mapNotNull { it.textOrNull?.trim()?.take(200)?.ifBlank { null } }.orEmpty()
    val id = text("id")?.takeIf { isSmartPlaylist(it) && it.length <= 60 } ?: return null
    val name = text("name")?.trim()?.take(100)?.ifBlank { null } ?: return null
    // The phone says how often and how long ago in one word each, and names two of the orders otherwise.
    val phonePlays = when (text("plays")) { "Once" -> 1 to 1; "Few" -> 2 to 4; "Often" -> 5 to 19; "Most" -> 20 to null; else -> null }
    val plays = phonePlays ?: (text("plays")?.toIntOrNull()?.let { from -> from to text("playsTo")?.toIntOrNull() } ?: (if ("plays" in json) 5 else 1) to null)
    val last = text("last")
    val rest = when (last) { "NotMonth" -> 30; "NotHalf" -> 180; else -> text("rest")?.toIntOrNull() }
    val within = when (last) { "Week" -> 7; "Month" -> 30; else -> text("within")?.toIntOrNull() }
    val order = when (text("order")) { "Most" -> SmartOrder.Plays; "Longest" -> SmartOrder.Rested; else -> SmartOrder.entries.firstOrNull { it.name == text("order") } }
    return SmartRule(id, name, plays.takeIf { it in SMART_PLAYS }?.first ?: 5, rest?.takeIf { it in SMART_REST } ?: 0,
        SmartTempo.entries.firstOrNull { it.name == text("tempo") } ?: SmartTempo.Any, order ?: SmartOrder.Plays,
        plays.takeIf { it in SMART_PLAYS }?.second, within?.takeIf { it in SMART_WITHIN } ?: 0, texts("artists").distinctBy(String::lowercase).take(SMART_ARTISTS),
        texts("years").mapNotNullTo(LinkedHashSet()) { name -> SmartYears.entries.firstOrNull { it.name == name } }, SmartMood.entries.firstOrNull { it.name == text("mood") },
        text("most")?.toIntOrNull()?.coerceIn(1, 200) ?: SMART_SONGS)
}

/** [untimed]: how many songs would fit but whose tempo, mood or year is not known yet. */
internal data class SmartPlaylist(val rule: SmartRule, val songs: List<SongItem>, val untimed: Int = 0)

/**
 * What [rule] gives today. [resolve] finds a song by its id (null: gone or blocked); [bpm], [moods] and [year] are null
 * when that is unknown, and then the song is left out and counted. [ask] hears of each song whose year is missing.
 */
internal fun smartPlaylist(rule: SmartRule, use: Map<String, SongUse>, today: LocalDate, resolve: (String) -> SongItem?, bpm: (SongItem) -> Double?,
        moods: (SongItem) -> Set<String>? = { null }, year: (SongItem) -> Int? = { null }, ask: (SongItem) -> Unit = {}): SmartPlaylist {
    val latest = today.minusDays(rule.rest.toLong()); val earliest = today.minusDays(rule.within.toLong())
    val wanted = rule.artists.mapTo(HashSet()) { it.trim().lowercase() }
    val able = use.entries.filter { (_, song) -> song.plays >= rule.plays && (rule.playsTo == null || song.plays <= rule.playsTo) && (rule.rest == 0 || song.lastDay < latest) &&
        (rule.within == 0 || song.lastDay >= earliest) && (wanted.isEmpty() || song.artist.trim().lowercase() in wanted || artistNames(song.artist).any { it.lowercase() in wanted }) }
    // The same all day, another tomorrow.
    val fits = if (rule.order == SmartOrder.Mixed) able.sortedBy { it.key }.shuffled(kotlin.random.Random(today.toEpochDay() xor rule.id.hashCode().toLong())) else able.sortedWith(when (rule.order) {
        SmartOrder.Mixed -> compareBy { it.key }
        SmartOrder.Latest -> compareByDescending<Map.Entry<String, SongUse>> { it.value.lastDay }.thenByDescending { it.value.plays }
        SmartOrder.Plays -> compareByDescending<Map.Entry<String, SongUse>> { it.value.plays }.thenByDescending { it.value.listenedMs }
        SmartOrder.Rested -> compareBy<Map.Entry<String, SongUse>> { it.value.lastDay }.thenByDescending { it.value.plays }
        SmartOrder.New -> compareByDescending<Map.Entry<String, SongUse>> { it.value.firstDay }.thenByDescending { it.value.plays }
    }.thenBy { it.key })
    val songs = ArrayList<SongItem>(); val seen = HashSet<String>(); var untimed = 0
    for (entry in fits.take(SMART_LOOKUPS)) {
        if (songs.size >= rule.most) break
        val song = resolve(entry.key) ?: continue
        if (!seen.add(neverPlayVideoId(song) ?: song.id)) continue
        if (rule.tempo.range != null) { val speed = bpm(song); if (speed == null) { untimed++; continue }; if (speed !in rule.tempo.range) continue }
        if (rule.mood != null) { val found = moods(song); if (found == null) { untimed++; continue }; if (found.none(rule.mood.tags::contains)) continue }
        if (rule.years.isNotEmpty()) { val from = year(song); if (from == null) { untimed++; ask(song); continue }; if (rule.years.none { from in it.range }) continue }
        songs += song
    }
    return SmartPlaylist(rule, songs, untimed)
}

/** Reads the history on a lane of its own; the lists are worked out again whenever Library or one of them is opened. */
internal class SmartPlaylists(private val host: HostContext) {
    private var job: Job? = null
    private var generation = 0L
    internal val years = SongYears(File(host.directory, "song-years.tsv"))
    /** Test seam: the years YouTube Music names for these songs. */
    internal var askYears: suspend (List<String>) -> Map<String, Int> = { ids -> host.publicCatalogProvider.value.songYears(ids) }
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
        val scopes = listOf(token.scope, Scopes.LOCAL).distinct(); val files = snapshot.localTrackMetadata
        val shas = if (rules.any { it.mood != null }) measuredShas(songsOnThisPc()) else emptyMap()
        job = scope.launch(Dispatchers.IO) {
            try {
                val use = songUse().orEmpty()
                val streamed = streamedTempos(File(directory, "automix"))
                val levels = if (shas.isEmpty()) emptyMap() else cachedSongMeasures(File(directory, "automix/envelopes"))
                val found = HashMap<String, SongItem?>(); val moods = HashMap<String, Set<String>?>(); val undated = LinkedHashSet<String>()
                fun heard(song: SongItem) = dj.record(song) ?: streamedTempoKey(song).takeIf { it.isNotEmpty() }?.let(streamed::read)
                fun all() = rules.map { rule -> smartPlaylist(rule, use, LocalDate.now(), resolve = { id -> found.getOrPut(id) {
                    scopes.firstNotNullOfOrNull { authority.store.get(it, id) }?.takeIf { it.available && !it.isEpisode }?.let(authority::song)?.takeIf { !it.isLive && !neverPlayBlocks(it, blocks) }
                } }, bpm = { song -> heard(song)?.bpm }, moods = { song -> moods.getOrPut(song.id) {
                    val known = heard(song); val level = shas[song.id]?.let(levels::get); songMoods(known?.bpm ?: level?.bpm, level?.loudnessDb, known?.key?.minor)
                } }, year = { song -> files[song.id]?.year?.takeIf { it > 0 } ?: song.accountVideoId()?.let(years::of) }, ask = { song -> song.accountVideoId()?.let(undated::add) }) }
                fun show(lists: List<SmartPlaylist>) = enqueue { if (ticket == generation && accounts.isCurrent(token) && snapshot.running) mutableState.value = snapshot.copy(smartPlaylists = lists) }
                show(all())
                // What a rule about years could not answer is asked once; without a connection the list stays as it is.
                val more = try { years.learn(undated.toList(), askYears) } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { false }
                if (more) show(all())
            } catch (cancel: CancellationException) { throw cancel
            } catch (_: Exception) { enqueue { if (ticket == generation && accounts.isCurrent(token) && snapshot.running) mutableState.value = snapshot.copy(smartPlaylists = rules.map { SmartPlaylist(it, emptyList()) }) } }
        }
    }
}

/** Every rule has its tile at once; its songs come when they are worked out. */
internal fun smartShown(rules: List<SmartRule>, ready: List<SmartPlaylist>): List<SmartPlaylist> = rules.map { rule -> ready.firstOrNull { it.rule.id == rule.id }?.copy(rule = rule) ?: SmartPlaylist(rule, emptyList()) }
