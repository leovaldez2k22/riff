package com.musicglass.personal.watch


import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/*
 * What a live chat has besides its lines: messages that were paid for and stay on top for a while, a poll, banners, reactions, the emoji
 * one may write with, points, and what can be bought. This file reads them out of an answer and keeps what is there now, always within bounds.
 */

/** A paid message on top of the chat: [leftMs] of [fullMs] are left when it comes. [line] is the message itself. */
@Immutable internal data class ChatTick(val id: String, val picture: String?, val words: String, val tint: Int?, val leftMs: Long, val fullMs: Long, val line: ChatLine?, val authorId: String? = null)
@Immutable internal data class ChatChoice(val text: String, val part: Float?, val share: String, val chosen: Boolean, val vote: SiteCommand?)
@Immutable internal data class ChatPoll(val id: String, val panel: String, val question: String, val about: String, val choices: List<ChatChoice>)
/** Something over the lines that is not a message: what YouTube's AI makes of the chat, or the way to another stream ([videoId]). */
@Immutable internal data class ChatBanner(val id: String, val title: String, val text: String, val picture: String?, val videoId: String? = null)
/** One of the few reactions; [token] sends it. */
@Immutable internal data class ChatSmile(val id: String, val label: String, val picture: String?, val token: String)
/** An emoji to write with. A channel's own has a [picture] and [names] such as ":wave:", and may be for members only. */
@Immutable internal data class ChatFace(val id: String, val names: List<String> = emptyList(), val picture: String? = null, val locked: Boolean = false, val finds: List<String> = emptyList()) { val written get() = if (picture == null) id else names.firstOrNull() ?: id }
@Immutable internal data class ChatFaces(val groups: List<Pair<String, List<ChatFace>>>) { val own: Map<String, ChatFace> = groups.flatMap { it.second }.filter { it.picture != null }.flatMap { one -> one.names.map { it to one } }.toMap() }
/** The way to the list of who has the most points, and how many the user has. */
@Immutable internal data class ChatBoard(val params: String, val points: String = "")
/** One thing that can be bought in a chat, as YouTube names it. */
@Immutable internal data class ChatOffer(val title: String, val about: String)
@Immutable internal data class ChatMore(val ticks: List<ChatTick> = emptyList(), val poll: ChatPoll? = null, val pollUpdate: ChatPoll? = null, val pollEnds: String? = null, val banners: List<ChatBanner> = emptyList(), val smiles: List<ChatSmile> = emptyList(),
    /** How many of each reaction came since the last answer. */
    val wave: Map<String, Int> = emptyMap(), val faces: ChatFaces? = null, val board: ChatBoard? = null, val offers: List<ChatOffer> = emptyList(),
    /** Lines that take the place of others, by the id of the old one. */
    val swaps: Map<String, ChatLine> = emptyMap())

// ---- reading

/** Only what goes to the chat's own addresses at YouTube may be sent from it. */
private val CHAT_WAY = Regex("/youtubei/v1/(live_chat/[a-z_]+)")
/** What a button of the chat sends: its address, and the only object beside it. */
internal fun chatCommand(node: JsonElement?): SiteCommand? { val held = node.holding("commandMetadata") ?: return null; val path = held["commandMetadata"]["webCommandMetadata"]["apiUrl"].string?.let { CHAT_WAY.matchEntire(it) }?.groupValues?.get(1) ?: return null
    return (held.entries.firstOrNull { it.key.endsWith("Endpoint") }?.value as? JsonObject)?.takeIf { it["params"].string != null }?.let { SiteCommand(path, it) } }

internal fun readTick(action: JsonElement?): ChatTick? { val item = action["item"] ?: return null; val paid = item["liveChatTickerPaidMessageItemRenderer"] ?: item["liveChatTickerPaidStickerItemRenderer"]; val node = paid ?: item["liveChatTickerSponsorItemRenderer"] ?: return null
    val line = node["showItemEndpoint"]["showLiveChatItemEndpoint"]["renderer"]?.let(::readLine); val left = (node["durationSec"] ?: action["durationSec"]).string?.toLongOrNull() ?: return null
    val words = words(node["amount"]).ifBlank { line?.paid.orEmpty() }.ifBlank { words(node["detailText"]) }.ifBlank { line?.said.orEmpty() }
    return ChatTick(node["id"].string ?: return null, picture(node["authorPhoto"]) ?: picture(node["sponsorPhoto"]), words, node["startBackgroundColor"].string?.toLongOrNull()?.toInt(), left * 1000, (node["fullDurationSec"].string?.toLongOrNull() ?: left).coerceAtLeast(left) * 1000, line, node["authorExternalChannelId"].string) }

internal fun readChatPoll(panel: JsonElement?, panelId: String = ""): ChatPoll? { val node = panel.first("pollRenderer") ?: return null; val head = node["header"]["pollHeaderRenderer"]
    val choices = node["choices"].list.mapNotNull { one -> val text = words(one["text"]).trim().ifEmpty { return@mapNotNull null }; val said = words(one["votePercentage"]).trim(); val part = one["voteRatio"].string?.toFloatOrNull() ?: said.filter { it.isDigit() || it == '.' }.toFloatOrNull()?.div(100f)
        ChatChoice(text, part?.coerceIn(0f, 1f), said, one["selected"].string == "true", chatCommand(one["selectServiceEndpoint"])) }
    return if (choices.isEmpty()) null else ChatPoll(node["liveChatPollId"].string.orEmpty(), panelId, words(head["pollQuestion"]).trim(), words(head["metadataText"]).trim(), choices) }

private fun readBanner(banner: JsonElement?): ChatBanner? { val id = banner["actionId"].string ?: return null; val inside = banner["contents"]
    inside.first("liveChatBannerChatSummaryRenderer")?.let { return ChatBanner(id, "", words(it["chatSummary"]).trim().ifEmpty { return null }, null) }
    return inside.first("liveChatBannerRedirectRenderer")?.let { on -> val button = on["inlineActionButton"]; ChatBanner(id, words(on["bannerMessage"]).trim().ifEmpty { return null }, words(button.first("text")), picture(on["authorPhoto"]), button.first("watchEndpoint")["videoId"].string?.takeIf(::isVideoId)) } }

private fun readFaces(chat: JsonElement?): ChatFaces? { val picker = chat["actionPanel"].first("emojiPickerRenderer") ?: return null
    val own = chat["emojis"].list.mapNotNull { one -> val id = one["emojiId"].string ?: return@mapNotNull null; if (one["isCustomEmoji"].string != "true") null else ChatFace(id, one["shortcuts"].list.mapNotNull { it.string }, picture(one["image"]) ?: return@mapNotNull null, one["isLocked"].string == "true", one["searchTerms"].list.mapNotNull { it.string }) }.associateBy { it.id }
    return ChatFaces(picker["categories"].list.mapNotNull { it["emojiPickerCategoryRenderer"] }.mapNotNull { group -> val ids = group["emojiIds"].list.mapNotNull { it.string }.ifEmpty { group["emojiData"].list.mapNotNull { it["emojiId"].string } }
        // An id of the channel's kind without its picture could only be shown as a riddle.
        val faces = ids.distinct().mapNotNull { own[it] ?: if ('/' in it || it.length > PLAIN_LONGEST) null else ChatFace(it) }; if (faces.isEmpty()) null else words(group["title"]) to faces }).takeIf { it.groups.isNotEmpty() } }

/** What [root] brings besides lines. [chat] is the chat in it. */
internal fun readChatMore(root: JsonElement?, chat: JsonElement?): ChatMore { val ticks = ArrayList<ChatTick>(); var poll: ChatPoll? = null; var update: ChatPoll? = null; var ends: String? = null; val banners = LinkedHashMap<String, ChatBanner>(); val swaps = HashMap<String, ChatLine>()
    chat["actions"].list.forEach { action -> action["addLiveChatTickerItemAction"]?.let(::readTick)?.let(ticks::add)
        action["showLiveChatActionPanelAction"]["panelToShow"]["liveChatActionPanelRenderer"]?.let { panel -> readChatPoll(panel, panel["id"].string ?: panel["targetId"].string.orEmpty())?.let { poll = it; ends = null } }
        action["updateLiveChatPollAction"]["pollToUpdate"]?.let { readChatPoll(it) }?.let { update = it }; action["closeLiveChatActionPanelAction"]?.let { ends = it["targetPanelId"].string.orEmpty(); poll = null }
        action["addBannerToLiveChatCommand"].first("liveChatBannerRenderer")?.let(::readBanner)?.let { banners[it.id] = it }; action["removeBannerForLiveChatCommand"]["targetActionId"].string?.let(banners::remove)
        action["replaceChatItemAction"]?.let { swap -> val old = swap["targetItemId"].string; val new = swap["replacementItem"]?.let(::readLine); if (old != null && new != null) swaps[old] = new } }
    val smiles = chat["actionPanel"].first("reactionControlPanelViewModel")["expandedButtons"].list.mapNotNull { it["reactionControlPanelButtonViewModel"] }.mapNotNull { one -> ChatSmile(one["emojiId"].string ?: return@mapNotNull null, one["a11yLabel"].string.orEmpty(), picture(one["buttonIcon"]), one["onTap"].first("feedbackEndpoint")["feedbackToken"].string ?: return@mapNotNull null) }
    val wave = HashMap<String, Int>(); root["frameworkUpdates"].every("emojiFountainDataEntity").flatMap { it["reactionBuckets"].list }.forEach { bucket -> bucket["reactionsData"].list.ifEmpty { bucket["reactions"].list }.forEach { one -> val id = (one["unicodeEmojiId"] ?: one["emojiId"] ?: one["key"]).string; val many = (one["reactionCount"] ?: one["value"]).string?.toIntOrNull(); if (id != null && many != null && many > 0) wave.merge(id, many, Int::plus) } }
    val board = chat["header"].first("viewerLeaderboardEntryPoint").every("showEngagementPanelEndpoint").firstOrNull { it["identifier"]["tag"].string == BOARD_PANEL }["globalConfiguration"]["params"].string?.let { ChatBoard(it, root["frameworkUpdates"].first("liveViewerLeaderboardPointsEntity")["pointsCompactText"].string.orEmpty()) }
    val offers = chat["actionPanel"].every("liveChatProductPickerPanelItemViewModel").mapNotNull { one -> words(one["title"]).trim().ifEmpty { null }?.let { ChatOffer(it, words(one["description"]).trim()) } }
    return ChatMore(ticks, poll, update, ends, banners.values.toList(), smiles, wave, readFaces(chat), board, offers, swaps) }
internal const val BOARD_PANEL = "PAlive_viewer_leaderboard"
/** The longest emoji made of plain characters, a family of four, is far shorter than the id of a channel's own. */
private const val PLAIN_LONGEST = 16

/** What is written, in the pieces YouTube wants: words, and the channel's own emoji by their ids. A name nobody knows stays as it was typed. */
internal fun JsonArrayBuilder.chatSegments(text: String, faces: ChatFaces?) { var at = 0; val own = faces?.own.orEmpty(); fun plain(until: Int) { if (until > at) addJsonObject { put("text", text.substring(at, until)) } }
    if (own.isNotEmpty()) FACE_NAME.findAll(text).forEach { found -> val face = own[found.value]?.takeIf { !it.locked }; if (face != null && found.range.first >= at) { plain(found.range.first); addJsonObject { put("emojiId", face.id) }; at = found.range.last + 1 } }
    plain(text.length) }
private val FACE_NAME = Regex(":[^\\s:]{1,60}:")

/** Emoji that fit [words]: a channel's own by its names, the others by what the phone calls them. */
internal fun findFaces(faces: ChatFaces, words: String): List<ChatFace> { val sought = words.trim().lowercase().split(' ').filter { it.isNotEmpty() }; if (sought.isEmpty()) return emptyList()
    fun named(face: ChatFace) = (face.names + face.finds).joinToString(" ").lowercase().ifEmpty { runCatching { Character.getName(face.id.codePointAt(0)) }.getOrNull().orEmpty().lowercase().replace('-', ' ') }
    return faces.groups.flatMap { it.second }.distinctBy { it.id }.filter { face -> named(face).let { name -> sought.all { it in name } } }.take(FOUND_MOST) }
private const val FOUND_MOST = 60

// ---- what is there now

/** Milliseconds that only go on. */
internal fun chatClock() = System.nanoTime() / 1_000_000

@Immutable internal data class TickNow(val tick: ChatTick, val ends: Long)
/** Reactions that are to rise, spread over [overMs]; [turn] is another one every time. */
@Immutable internal data class ChatWave(val turn: Int, val many: Map<String, Int>, val overMs: Long)

@Stable internal class ChatExtras(private val clock: () -> Long = ::chatClock) {
    var ticks by mutableStateOf(emptyList<TickNow>()); private set
    var poll by mutableStateOf<ChatPoll?>(null); private set
    /** The choice the user made in the poll that is there, until YouTube says so itself. */
    var voted by mutableStateOf<Pair<String, Int>?>(null)
    var banners by mutableStateOf(emptyList<ChatBanner>()); private set
    var smiles by mutableStateOf(emptyList<ChatSmile>()); private set
    var faces by mutableStateOf<ChatFaces?>(null); private set
    var board by mutableStateOf<ChatBoard?>(null); private set
    var offers by mutableStateOf(emptyList<ChatOffer>()); private set
    var wave by mutableStateOf<ChatWave?>(null); private set
    private var turn = 0; private var putAway = emptySet<String>()

    fun take(more: ChatMore, waitMs: Long, gone: Set<String> = emptySet()) { val now = clock(); val known = ticks.mapTo(HashSet()) { it.tick.id }
        val left = ticks.filter { it.ends > now && it.tick.id !in gone && it.tick.authorId !in gone } + more.ticks.filter { it.leftMs > 0 && it.id !in gone && it.authorId !in gone && known.add(it.id) }.map { TickNow(it, now + it.leftMs) }
        if (left.size != ticks.size || more.ticks.isNotEmpty()) ticks = left.takeLast(TICKS_KEPT)
        if (more.pollEnds != null && (more.pollEnds.isEmpty() || poll?.panel.isNullOrEmpty() || poll?.panel == more.pollEnds)) poll = null
        more.poll?.let { if (it.id != poll?.id) voted = null; poll = it }
        // An update has the numbers; what votes was in the poll as it came.
        more.pollUpdate?.let { new -> poll = poll?.takeIf { it.id == new.id }?.let { old -> old.copy(question = new.question.ifBlank { old.question }, about = new.about.ifBlank { old.about }, choices = if (new.choices.size != old.choices.size) old.choices else new.choices.mapIndexed { at, one -> one.copy(vote = one.vote ?: old.choices[at].vote, chosen = one.chosen || old.choices[at].chosen) }) } ?: poll }
        if (more.banners.isNotEmpty()) banners = (banners.filter { old -> more.banners.none { it.id == old.id } } + more.banners.filter { it.id !in putAway }).takeLast(BANNERS_KEPT)
        if (more.smiles.isNotEmpty()) smiles = more.smiles; more.faces?.let { faces = it }; more.board?.let { board = it }; if (more.offers.isNotEmpty()) offers = more.offers
        if (more.wave.isNotEmpty()) wave = ChatWave(++turn, more.wave, waitMs) }
    /** Whether what was taken down was one of the banners. */
    fun unpins(id: String): Boolean = banners.any { it.id == id }.also { if (it) banners = banners.filter { one -> one.id != id } }
    /** Put away by the user, it stays away. */
    fun hide(banner: ChatBanner) { putAway = putAway + banner.id; banners = banners - banner }
    /** One's own reaction rises at once, not when YouTube tells of it. */
    fun rise(id: String) { wave = ChatWave(++turn, mapOf(id to 1), 0) }
    /** Lets go of what has run out. */
    fun tidy() { val now = clock(); if (ticks.any { it.ends <= now }) ticks = ticks.filter { it.ends > now } }
    /** What a replay shows at its place. */
    fun show(now: List<TickNow>, poll: ChatPoll?) { if (now.map { it.tick.id } != ticks.map { it.tick.id }) ticks = now; if (poll != this.poll) this.poll = poll }
    fun left(one: TickNow): Float = ((one.ends - clock()).toFloat() / one.tick.fullMs).coerceIn(0f, 1f)
    fun clear() { ticks = emptyList(); poll = null; banners = emptyList() }
    private companion object { const val TICKS_KEPT = 40; const val BANNERS_KEPT = 3 }
}

// ---- what the account sends

/** One reaction. */
internal suspend fun WatchActs.react(smile: ChatSmile): Result<Unit> = send("feedback", true, { putJsonArray("feedbackTokens") { add(smile.token) } }) { }

/** What can be done about whoever wrote a line. [report] opens YouTube's form; [command] goes to the chat after a question. */
@Immutable internal data class ChatDeed(val title: String, val icon: String, val command: SiteCommand? = null, val report: ReportAsk? = null) { val sends get() = command != null; val blocks get() = icon == "BLOCK" || icon == "BLOCK_USER" }
internal fun readChatMenu(root: JsonElement?): List<ChatDeed> = (root.every("menuServiceItemRenderer") + root.every("menuNavigationItemRenderer")).mapNotNull { one -> val title = words(one["text"]).trim().ifEmpty { return@mapNotNull null }; val icon = one["icon"]["iconType"].string.orEmpty()
    val report = asksReport(one); val way = if (report == null) chatCommand(one) else null; if (report == null && way == null) null else ChatDeed(title, icon, way, report) }.distinct()
/** What YouTube offers for one line. It only asks. */
internal suspend fun WatchActs.chatMenu(params: String): Result<List<ChatDeed>> = send("live_chat/get_item_context_menu", false, { put("params", params) }, read = ::readChatMenu)

/** Someone in the list of who has the most points. */
@Immutable internal data class BoardRow(val place: String, val name: String, val points: String, val picture: String?)
/**
 * The list of points. No saved answer shows its shape, so whoever has a name and a picture counts, in the order they come,
 * with the first words that hold a number as their points.
 */
internal fun readBoard(root: JsonElement?): List<BoardRow> = root.rowsWith { it["title"] ?: it["name"] ?: it["authorName"] ?: it["channelName"] }.mapNotNull { (node, name) -> val face = picture(node["avatar"] ?: node["image"] ?: node["thumbnail"] ?: node["authorPhoto"] ?: node["leadingAccessory"] ?: node["leadingImage"]) ?: return@mapNotNull null; val said = words(name).trim().ifEmpty { return@mapNotNull null }
    val points = listOf("points", "pointsText", "pointsCompactText", "subtitle", "score", "trailingText").firstNotNullOfOrNull { words(node[it]).ifBlank { node[it].string.orEmpty() }.trim().takeIf { one -> one.any(Char::isDigit) } }.orEmpty(); val place = listOf("rank", "rankText", "position").firstNotNullOfOrNull { words(node[it]).ifBlank { node[it].string.orEmpty() }.trim().ifEmpty { null } }
    BoardRow(place.orEmpty(), said, points, face) }.distinct().mapIndexed { at, one -> if (one.place.isEmpty()) one.copy(place = (at + 1).toString()) else one }
private fun JsonElement?.rowsWith(name: (JsonObject) -> JsonElement?): List<Pair<JsonObject, JsonElement>> = when (this) { is JsonObject -> name(this)?.let { found -> listOf(this to found) }.orEmpty() + values.flatMap { it.rowsWith(name) }; is kotlinx.serialization.json.JsonArray -> flatMap { it.rowsWith(name) }; else -> emptyList() }
internal suspend fun WatchActs.board(board: ChatBoard): Result<List<BoardRow>> = send("get_panel", false, { put("panelId", BOARD_PANEL); put("params", board.params) }, read = ::readBoard)
