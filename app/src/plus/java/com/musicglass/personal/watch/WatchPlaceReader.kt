package com.musicglass.personal.watch

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Podcasts
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.R
import com.musicglass.personal.string
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put

/*
 * YouTube's places: a hashtag, Gaming, the storefront, the games. Each is a page of its site with a name, tabs and shelves,
 * and all of them are read and shown the same way ([WatchPlacePage]).
 */

/** What opens a page of YouTube's site. [kind] is the [PlaceKind] it belongs to, if any. A route keeps it as one line ([saved]). */
@Immutable internal data class PlaceRef(val browseId: String, val params: String? = null, val kind: String = "") {
    val saved: String get() = "$browseId ${params.orEmpty()} $kind".trimEnd()
    /** Where a list knows only tokens. */
    val asToken: String get() = PLACE_TOKEN + saved
    companion object {
        fun of(saved: String): PlaceRef? = saved.split(' ').let { p -> p[0].takeIf { it.isNotEmpty() }?.let { PlaceRef(it, p.getOrNull(1)?.ifEmpty { null }, p.getOrNull(2).orEmpty()) } }
        fun ofToken(token: String): PlaceRef? = if (token.startsWith(PLACE_TOKEN)) of(token.removePrefix(PLACE_TOKEN)) else null
    }
}
private const val PLACE_TOKEN = "place:"

/**
 * The places Explore shows. [signs] are how YouTube's own list at the side of its site marks them, and what that list says goes
 * before [first]: the ids differ between countries. Where a place has no page of its own, [words] are searched for instead.
 */
internal enum class PlaceKind(val label: Int, val signs: List<String>, val first: PlaceRef, val words: String = "") {
    Music(R.string.watch_place_music, listOf("MUSIC"), PlaceRef("UC-9-kyTW8ZkZNDHQJ6FgpwQ"), "music"),
    Gaming(R.string.watch_topic_gaming, listOf("GAMING"), PlaceRef("UCOpNcN46UbXVtpKMrmU4Abg"), "gaming"),
    News(R.string.watch_topic_news, listOf("NEWS"), PlaceRef("FEnews_destination"), "news"),
    Sports(R.string.watch_topic_sport, listOf("TROPHY", "SPORTS"), PlaceRef("UCEgdi0XIXXZ-qJOFPf4JSKw"), "sport highlights"),
    Learning(R.string.watch_place_learning, listOf("LIGHTBULB", "LEARNING", "COURSE"), PlaceRef("FEcourses_destination"), "full course"),
    Podcasts(R.string.watch_place_podcasts, listOf("BROADCAST", "PODCAST"), PlaceRef("FEpodcasts_destination", "qgcCCAE%3D"), "podcast full episode"),
    Live(R.string.watch_live, listOf("LIVE"), PlaceRef("UC4R8DWoMoI7CAwX8_LjQHig"), "live"),
    Fashion(R.string.watch_place_fashion, listOf("FASHION", "CLOTHING"), PlaceRef("UCrpQ4p1Ql_hG8rKXIKM1MOQ"), "fashion and beauty"),
    Movies(R.string.watch_place_films, listOf("CLAPPERBOARD"), PlaceRef("FEstorefront", "ogUCKAU%3D")),
    Games(R.string.watch_place_games, listOf("PLAYABLES"), PlaceRef("FEmini_app_destination"));

    val icon: ImageVector get() = when (this) { Music -> Icons.Outlined.MusicNote; Gaming -> Icons.Outlined.SportsEsports; News -> Icons.Outlined.Newspaper; Sports -> Icons.Outlined.EmojiEvents; Learning -> Icons.Outlined.School
        Podcasts -> Icons.Outlined.Podcasts; Live -> Icons.Outlined.Sensors; Fashion -> Icons.Outlined.Checkroom; Movies -> Icons.Outlined.Movie; Games -> Icons.Outlined.Extension }
    /** The page that shows it, opened at [ref] where that is known. */
    fun route(ref: PlaceRef = first): WatchRoute.More = when (this) { Movies -> WatchRoute.More(WatchPageKind.Films, ref.copy(kind = name).saved, string(label)); Games -> WatchRoute.More(WatchPageKind.Games, ref.copy(kind = name).saved, string(label)); else -> WatchRoute.More(WatchPageKind.Place, ref.copy(kind = name).saved, string(label)) }
    companion object { fun named(name: String) = entries.firstOrNull { it.name == name } }
}

/** One line of the list at the side of YouTube's site; [kind] is null for what Riff has no name for. */
@Immutable internal data class GuidePlace(val kind: PlaceKind?, val title: String, val ref: PlaceRef)
/** The part of that list with YouTube's places. Other parts, with the user's own lists, share a sign or two with it, so it is the one where most fit. */
internal fun readGuide(root: JsonElement?): List<GuidePlace> = root.every("guideSectionRenderer").map { section ->
    section.every("guideEntryRenderer").mapNotNull { entry -> val to = entry["navigationEndpoint"]["browseEndpoint"]; val id = to["browseId"].string ?: return@mapNotNull null; val sign = entry["icon"]["iconType"].string.orEmpty(); val title = words(entry["formattedTitle"])
        // Memberships are the user's own business, not a place to look around in.
        if (title.isBlank() || id in NOT_PLACES || !id.startsWith("FE") && !id.startsWith("UC")) null
        else GuidePlace(PlaceKind.entries.firstOrNull { kind -> kind.signs.any { sign.startsWith(it) } }, title, PlaceRef(id, to["params"].string)) } }
    .maxByOrNull { all -> all.count { it.kind != null } }?.takeIf { all -> all.count { it.kind != null } >= PLACES_LEAST }.orEmpty()
private val NOT_PLACES = setOf(MEMBERSHIPS); private const val PLACES_LEAST = 2

/** A place as Explore draws it. */
@Immutable internal data class ExplorePlace(val title: String, val icon: ImageVector, val route: WatchRoute.More, val tag: String)
/** Every place, where the [guide] says it is, or else where it was last known to be; behind them what else the guide names. */
internal fun placesOf(guide: List<GuidePlace>): List<ExplorePlace> = PlaceKind.entries.map { kind -> ExplorePlace(string(kind.label), kind.icon, kind.route(guide.firstOrNull { it.kind == kind }?.ref ?: kind.first), kind.name) } +
    guide.filter { it.kind == null }.distinctBy { it.ref.browseId }.map { ExplorePlace(it.title, if ("leaderboard" in it.ref.browseId) Icons.AutoMirrored.Outlined.TrendingUp else Icons.Outlined.Explore, WatchRoute.More(WatchPageKind.Place, it.ref.saved, it.title), it.ref.browseId) }

/** One of the words over a place. */
@Immutable internal data class PlaceTab(val title: String, val ref: PlaceRef, val selected: Boolean)
/** What a place says of itself besides its lists. [all] leads from the name of a shelf to all of it. [instead]: YouTube had no such page, and a search stands in for it. */
@Immutable internal data class PlaceFacts(val name: String = "", val line: String = "", val tabs: List<PlaceTab> = emptyList(), val all: Map<String, PlaceRef> = emptyMap(), val instead: Boolean = false)

private fun refIn(to: JsonElement?): PlaceRef? = to["browseEndpoint"]?.let { one -> one["browseId"].string?.takeIf { it.startsWith("FE") || it.startsWith("UC") }?.let { PlaceRef(it, one["params"].string) } }
internal fun readPlace(root: JsonElement?): Pair<WatchPage, PlaceFacts> {
    val head = root["header"]; val rows = head.first("contentMetadataViewModel")["metadataRows"].list.flatMap { it["metadataParts"].list }.map { words(it["text"]) }.filter { it.isNotBlank() }
    val tabs = root["contents"].every("tabRenderer").mapNotNull { tab -> val title = words(tab["title"]); val ref = refIn(tab["endpoint"]); if (title.isBlank() || ref == null) null else PlaceTab(title, ref, tab["selected"].string == "true") }
    val all = (root["contents"].every("shelfRenderer") + root["contents"].every("richShelfRenderer")).mapNotNull { shelf -> refIn(shelf["endpoint"])?.let { words(shelf["title"]).trim() to it } }.plus(root["contents"].every("richListHeaderRenderer").mapNotNull { head -> refIn(head["endpoint"])?.let { words(head["title"]).trim() to it } }).filter { it.first.isNotEmpty() }.toMap()
    return readPageWith(root, PLACE_ITEMS) to PlaceFacts(head.first("pageTitle").string.orEmpty(), rows.joinToString(" · "), tabs, all)
}

// ---- what only places have. In a list it is carried as a playlist whose id says what it is; [WatchPlaylist.special]

internal const val HASHTAG_ID = "hashtag:"; internal const val FILM_ID = "film:"; internal const val GAME_ID = "game:"
/** Not a playlist at all: a hashtag, a film or a game. */
internal val WatchPlaylist.special: Boolean get() = id.startsWith(HASHTAG_ID) || upright
/** A film or a game, which have an upright picture. */
internal val WatchPlaylist.upright: Boolean get() = id.startsWith(FILM_ID) || id.startsWith(GAME_ID)

/** A hashtag among what a search found, with how much there is of it. */
internal fun hashtagTile(node: JsonElement): WatchPlaylist? = words(node["hashtag"]).trim().removePrefix("#").takeIf { it.isNotEmpty() }?.let { WatchPlaylist(HASHTAG_ID + it, "#$it", count = words(node["hashtagInfoText"])) }
/** A film of the storefront: [WatchPlaylist.channel] holds its kind, year and length, [WatchPlaylist.count] how it can be had, in YouTube's words. */
internal fun readFilm(node: JsonElement): WatchPlaylist? {
    val id = node["videoId"].string?.takeIf { isVideoId(it) } ?: return null; val title = words(node["title"]).ifBlank { return null }
    val badges = node["badges"].list.mapNotNull { it["metadataBadgeRenderer"] }; val sold = badges.filter { it["style"].string == "BADGE_STYLE_TYPE_YPC" }
    val length = clockSeconds(words(node["lengthText"])); val facts = listOf(words(node["metadata"])) + badges.filter { it !in sold }.map { words(it["label"]) } + if (length > 0) clock(length) else ""
    return WatchPlaylist(FILM_ID + id, title, facts.filter { it.isNotBlank() }.joinToString(" · "), count = sold.map { words(it["label"]) }.filter { it.isNotBlank() }.distinct().joinToString(" · "), picture = picture(node["thumbnail"]))
}
private val GAME = Regex("[A-Za-z0-9_-]{10,80}")
/** It is written into an address. */
internal fun isGameId(id: String?): Boolean = id != null && GAME.matches(id)
internal fun readGame(node: JsonElement): WatchPlaylist? {
    val id = node["onTap"].every("url").firstNotNullOfOrNull { it.string?.takeIf { url -> "/playables/" in url }?.substringAfter("/playables/")?.substringBefore('?')?.substringBefore('/') }?.takeIf { isGameId(it) } ?: return null
    return WatchPlaylist(GAME_ID + id, words(node["title"]).ifBlank { return null }, words(node["genre"]), count = words(node["metadataText"]), picture = picture(node["image"]))
}
/** A video on YouTube's page for gaming: "623K views · 1 day ago" stands there in one piece. One that is live has no length. */
internal fun readVideoCard(node: JsonElement): WatchVideo? {
    val id = node["videoId"].string?.takeIf { isVideoId(it) } ?: return null; val facts = words(node["metadataText"]).split(" · "); val length = clockSeconds(words(node["lengthText"]))
    return WatchVideo(id, words(node["title"]).ifBlank { return null }, words(node["bylineText"]).trim(), node["bylineText"].first("browseId").string?.takeIf { it.startsWith("UC") }, views = facts[0].trim(), age = facts.getOrElse(1) { "" }.trim(), seconds = length, live = length <= 0)
}
/** What is played much: YouTube keeps a channel for each such game, which gathers the videos of it. */
internal fun readGameChannel(node: JsonElement): WatchChannel? {
    val id = node["endpoint"].first("browseId").string?.takeIf { it.startsWith("UC") } ?: return null; val viewers = words(node["liveViewersText"])
    return WatchChannel(id, words(node["title"]).ifBlank { return null }, picture(node["boxArt"]), subscribers = if (viewers.isBlank()) "" else string(R.string.watch_place_viewers_x, viewers))
}
private val PLACE_ITEMS: Map<String, (JsonElement) -> WatchItem?> = mapOf("gridMovieRenderer" to ::readFilm, "miniGameCardViewModel" to ::readGame, "videoCardRenderer" to ::readVideoCard, "gameDetailsRenderer" to ::readGameChannel)
private const val NETWORK = "LOCKUP_CONTENT_TYPE_TV_NETWORK"
/** A channel one can be a member of, as the page of memberships shows it. */
internal fun networkChannel(node: JsonElement): WatchChannel? { val meta = node.at("metadata", "lockupMetadataViewModel"); val id = node["contentId"].string?.takeIf { it.startsWith("UC") } ?: channelIdIn(node) ?: return null
    return if (node["contentType"].string != NETWORK) null else WatchChannel(id, words(meta["title"]).ifBlank { return null }, picture(meta["image"]), subscribers = words(meta["metadata"].first("metadataParts").list.firstOrNull()["text"])) }
internal const val MEMBERSHIPS = "FEchannel_memberships"

// ---- the small messages YouTube's site asks with

/** Numbers and pieces, each behind the number of its field, as YouTube packs them. */
private class Wire { private val out = ByteArrayOutputStream()
    private fun raw(value: Int) { var left = value; while (left > 0x7F) { out.write(left and 0x7F or 0x80); left = left ushr 7 }; out.write(left) }
    fun number(field: Int, value: Int) = apply { raw(field shl 3); raw(value) }
    fun piece(field: Int, bytes: ByteArray) = apply { raw(field shl 3 or 2); raw(bytes.size); out.write(bytes, 0, bytes.size) }
    val bytes: ByteArray get() = out.toByteArray()
    /** In letters, as they stand in an address. */
    val letters: String get() = Base64.getUrlEncoder().encodeToString(bytes).replace("=", "%3D")
}
internal const val HASHTAG_PAGE = "FEhashtag"
internal fun hashtagRef(word: String, shorts: Boolean = false) = PlaceRef(HASHTAG_PAGE, Wire().piece(93, Wire().piece(1, word.toByteArray()).number(2, 0).number(3, if (shorts) 3 else 1).bytes).letters)
/** The page of [word], with or without its sign; null when nothing is left of it. */
internal fun hashtagRoute(word: String, shorts: Boolean = false): WatchRoute.More? = word.trim().removePrefix("#").takeWhile { it.isLetterOrDigit() || it == '_' || Character.getType(it) in MARKS }.takeIf { it.isNotEmpty() }?.let { WatchRoute.More(WatchPageKind.Hashtag, if (shorts) "$it shorts" else it) }
private val MARKS = setOf(Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt())
/** The page of the sound that the Short [id] has. */
internal fun soundRef(id: String): PlaceRef { val name = id.toByteArray(); return PlaceRef("FEsfv_audio_pivot", Wire().piece(94, Wire().piece(1, Wire().piece(2, Wire().piece(1, name).piece(2, name).bytes).bytes).bytes).letters) }

// ---- what a test build says of these answers: how many of what, never which

private fun kindOf(item: WatchItem): String = when (item) { is WatchVideo -> "videos"; is WatchShort -> "shorts"; is WatchChannel -> "channels"; is WatchPost -> "posts"; is WatchAside -> "asides"
    is WatchPlaylist -> if (item.id.startsWith(HASHTAG_ID)) "hashtags" else if (item.id.startsWith(FILM_ID)) "films" else if (item.id.startsWith(GAME_ID)) "games" else "lists" }
internal fun countsOf(page: WatchPage): String = "shelves=${page.shelves.size}" + page.items.groupingBy { kindOf(it) }.eachCount().map { (kind, many) -> " $kind=$many" }.sorted().joinToString("") + " topics=${page.topics.size} more=${page.next != null}"
internal fun placeLog(text: () -> String) { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", text()) }

/** What was learnt of these pages while Watch is open. */
@Stable internal class PlacesKept {
    /** Null until YouTube's list was asked for. */
    var guide by mutableStateOf<List<GuidePlace>?>(null)
    /** Whether YouTube lets this account say in words what its Home should show. */
    var describes by mutableStateOf(false)
    /** By [PlaceRef.saved]. */
    val facts = mutableStateMapOf<String, PlaceFacts>()
    /** The sound of a Short, by its id; without a name for one that says none. */
    val sounds = mutableStateMapOf<String, ShortSound>()
    val soundPages = mutableStateMapOf<String, SoundFacts>()
    /** What stood around the results of a search, by the name its list is kept under. */
    val around = mutableStateMapOf<String, SearchAround>()
    /** What came of a sound's page with the Short that has it. */
    val soundStarts = java.util.concurrent.ConcurrentHashMap<String, SoundStart>()
}

/** Asked once; without an answer the places stand where they were last known to be. */
internal suspend fun WatchCatalog.learnGuide() { if (places.guide == null) from("guide", ::readGuide) {}.onSuccess { found -> places.guide = found; placeLog { "guide places=${found.count { it.kind != null }} others=${found.count { it.kind == null }}" } }.onFailure { placeLog { "guide failed" } } }

private const val SOUGHT = "search:"
/** A place, or what [token] continues. One that YouTube does not have here is searched for, once its kind has words for that. */
internal suspend fun WatchCatalog.placePage(ref: PlaceRef, token: String? = null): Result<WatchPage> {
    val words = PlaceKind.named(ref.kind)?.words.orEmpty()
    if (token != null && token.startsWith(SOUGHT)) return sought(words, token.removePrefix(SOUGHT))
    val name = PlaceKind.named(ref.kind)?.name ?: if (ref.browseId == HASHTAG_PAGE) "Hashtag" else "other"
    if (token != null) return from("browse", { readPageWith(it, PLACE_ITEMS) }) { put("continuation", token) }.onSuccess { more -> placeLog { "place $name more: ${countsOf(more)}" } }
    val answer = from("browse", ::readPlace, WatchPage() to PlaceFacts()) { put("browseId", ref.browseId); ref.params?.let { put("params", it) } }
    val (page, facts) = answer.getOrElse { placeLog { "place $name failed" }; return Result.failure(it) }
    placeLog { "place $name: ${countsOf(page)} tabs=${facts.tabs.size} all=${facts.all.size}" }
    if (page.items.isNotEmpty() || page.next != null || words.isEmpty()) { places.facts[ref.saved] = facts; return Result.success(page) }
    return sought(words, null).onSuccess { places.facts[ref.saved] = PlaceFacts(instead = true) }
}
private suspend fun WatchCatalog.sought(words: String, token: String?): Result<WatchPage> = search(words, if (words == PlaceKind.Live.words) WatchFilter.Live else WatchFilter.Videos, token).map { found -> found.page.copy(next = found.page.next?.let { SOUGHT + it }, topics = emptyList()) }
