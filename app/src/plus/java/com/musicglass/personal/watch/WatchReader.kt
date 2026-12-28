package com.musicglass.personal.watch

import com.musicglass.personal.pictureSizes
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/*
 * Reads the answers of YouTube's site. It sends one thing in several shapes at once (an older "renderer" and a newer
 * "view model"), so each reader accepts the shapes seen so far and passes over what it does not know. Nothing here
 * throws on an unknown answer: the worst case is an empty page.
 */

internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
internal val JsonElement?.list: List<JsonElement> get() = (this as? JsonArray) ?: emptyList()
internal val JsonElement?.string: String? get() = (this as? JsonPrimitive)?.contentOrNull
internal fun JsonElement?.at(vararg path: String): JsonElement? = path.fold(this) { node, key -> node[key] }

/** The text of a label in any of YouTube's three forms. */
internal fun words(node: JsonElement?): String = when {
    node == null -> ""
    node is JsonPrimitive -> node.contentOrNull.orEmpty()
    node["simpleText"] != null -> node["simpleText"].string.orEmpty()
    node["content"] is JsonPrimitive -> node["content"].string.orEmpty()
    else -> node["runs"].list.joinToString("") { it["text"].string.orEmpty() }
}

/** Every value under [key], in the order YouTube sent them. A match is not searched for more inside itself. */
internal fun JsonElement?.every(key: String): List<JsonElement> = buildList { gather(this@every, key, this) }
private fun gather(node: JsonElement?, key: String, into: MutableList<JsonElement>) {
    when (node) {
        is JsonObject -> node.forEach { (name, value) -> if (name == key) into += value else gather(value, key, into) }
        is JsonArray -> node.forEach { gather(it, key, into) }
        else -> Unit
    }
}
/** The first of each of [keys], found in one walk where [first] would take one for each. */
internal fun JsonElement?.firsts(keys: Set<String>): Map<String, JsonElement> = HashMap<String, JsonElement>().also { found(this, keys, it) }
private fun found(node: JsonElement?, keys: Set<String>, into: MutableMap<String, JsonElement>) { when (node) {
    is JsonObject -> { keys.forEach { key -> if (key !in into) node[key]?.let { into[key] = it } }; node.values.forEach { if (into.size < keys.size) found(it, keys, into) } }
    is JsonArray -> node.forEach { if (into.size < keys.size) found(it, keys, into) }
    else -> Unit } }
internal fun JsonElement?.first(key: String): JsonElement? {
    when (this) {
        is JsonObject -> { get(key)?.let { return it }; values.forEach { child -> child.first(key)?.let { return it } } }
        is JsonArray -> forEach { child -> child.first(key)?.let { return it } }
        else -> Unit
    }
    return null
}

/** The largest picture of a list, with the scheme YouTube sometimes leaves out. */
internal fun picture(node: JsonElement?): String? = (node["thumbnails"] ?: node["sources"] ?: node.first("sources") ?: node.first("thumbnails")).list
    .maxByOrNull { it["width"].string?.toIntOrNull() ?: 0 }?.get("url").string?.let { if (it.startsWith("//")) "https:$it" else it }

private val CLOCK = Regex("(?:(\\d+):)?(\\d{1,2}):(\\d{2})")
/** "1:02:03" as seconds; 0 for anything that is not a time. */
internal fun clockSeconds(text: String?): Int = text?.trim()?.let(CLOCK::matchEntire)?.destructured?.let { (h, m, s) -> (h.toIntOrNull() ?: 0) * 3600 + m.toInt() * 60 + s.toInt() } ?: 0

internal fun channelIdIn(node: JsonElement?): String? = node.every("browseId").firstNotNullOfOrNull { it.string?.takeIf { id -> id.startsWith("UC") } }
private fun continuationIn(node: JsonElement?): String? = node.at("continuationEndpoint", "continuationCommand", "token").string
    ?: node.at("continuationEndpoint").first("continuationCommand")["token"].string

/** The tick YouTube puts behind the name of a channel it knows: a badge in the older shape, a small picture in the text in the newer. */
internal fun knows(name: JsonElement?): Boolean = name.every("style").any { it.string == "BADGE_STYLE_TYPE_VERIFIED" || it.string == "BADGE_STYLE_TYPE_VERIFIED_ARTIST" } ||
    (name.every("iconType") + name.every("imageName")).any { it.string == "CHECK_CIRCLE_THICK" || it.string == "CHECK_CIRCLE_FILLED" }
/** The ids of all who made a video, from the list that opens behind their names; empty when it was one. */
private fun makersIn(by: JsonElement?): List<String> = by.every("listItemViewModel").mapNotNull(::channelIdIn).distinct().takeIf { it.size > 1 }.orEmpty()

// ---- one item

private fun renderedVideo(node: JsonElement): WatchVideo? {
    val id = node["videoId"].string?.takeIf(::isVideoId) ?: return null
    val by = node["ownerText"] ?: node["longBylineText"] ?: node["shortBylineText"]
    val badges = node["badges"].list.mapNotNull { it["metadataBadgeRenderer"] }
    val overlays = node["thumbnailOverlays"].list
    val status = overlays.firstNotNullOfOrNull { it["thumbnailOverlayTimeStatusRenderer"] }
    val makers = makersIn(by); val event = node["upcomingEventData"]; val refusals = refusals(node)
    val live = status["style"].string == "LIVE" || badges.any { it.at("icon", "iconType").string == "LIVE" || it["style"].string == "BADGE_STYLE_TYPE_LIVE_NOW" }
    return WatchVideo(id, words(node["title"]).ifBlank { return null }, words(by), channelIdIn(by),
        picture(node["channelThumbnailSupportedRenderers"].first("thumbnail")), words(node["shortViewCountText"] ?: node["viewCountText"]), words(node["publishedTimeText"]),
        seconds = if (live) 0 else clockSeconds(words(node["lengthText"] ?: status["text"])), live = live, upcoming = event != null,
        watched = overlays.firstNotNullOfOrNull { it.at("thumbnailOverlayResumePlaybackRenderer", "percentDurationWatched").string?.toIntOrNull() } ?: 0,
        members = badges.any { it["style"].string == "BADGE_STYLE_TYPE_MEMBERS_ONLY" },
        marks = badges.filter { it.at("icon", "iconType").string == null }.map { words(it["label"]) }.filter { it.isNotBlank() }, refuse = refusals.first, refuseMaker = refusals.second,
        short = status["style"].string == "SHORTS" || node["navigationEndpoint"].first("reelWatchEndpoint") != null,
        startsAt = event["startTime"].string?.toLongOrNull()?.times(1000) ?: 0L, premiere = premieres(words(event["upcomingEventText"])),
        // Behind the names of several it would not say whose it is.
        verified = makers.isEmpty() && knows(node["ownerBadges"]), makers = makers, moment = momentIn(node.at("expandableMetadata", "expandableMetadataRenderer")), reminder = if (event == null) null else readReminder(node), addedBy = words(node["contributorName"]))
}
/** The chapter that fits a search. The same place also holds a video's plain chapters, or an AI's summary: those mark none of theirs. */
private fun momentIn(all: JsonElement?): WatchMoment? {
    val mark = all.first("horizontalCardListRenderer")["cards"].list.mapNotNull { it["macroMarkersListItemRenderer"] }.firstOrNull { it["isHighlighted"].string == "true" } ?: return null
    return WatchMoment(words(mark["title"]).ifBlank { return null }, mark["onTap"].first("watchEndpoint")["startTimeSeconds"].string?.toIntOrNull() ?: clockSeconds(words(mark["timeDescription"])), picture(mark["thumbnail"]), words(all.at("header", "collapsedLabel")).ifBlank { words(all.first("collapsedLabel")) })
}

/** "Not interested" in the menu of a card, in the older and the newer of YouTube's two shapes. */
/** A word against a channel stands beside the one against the video; the same sign means something else in other menus, so alone it is not taken. */
private fun refusals(node: JsonElement): Pair<String?, String?> { val menus = listOf(node["menu"].every("menuServiceItemRenderer"), node["metadata"].every("listItemViewModel")).map { all -> all.map { (it.at("icon", "iconType").string ?: it["leadingImage"].first("imageName").string) to it } }.filter { all -> all.any { it.first == NOT_WANTED } }
    fun of(sign: String) = menus.firstNotNullOfOrNull { all -> all.firstOrNull { it.first == sign }?.second.first("feedbackToken").string }
    return of(NOT_WANTED) to of(NOT_THEIRS) }
private const val NOT_THEIRS = "REMOVE"
private const val NOT_WANTED = "NOT_INTERESTED"

/** One word under a title. Beside a video YouTube shortens them to "3M" and "1y ago", and says them in full only for a screen reader. */
private fun fact(part: JsonElement?): String { val text = words(part["text"]).trim(); val spoken = part["accessibilityLabel"].string.orEmpty()
    return if (text.isEmpty()) "" else if (spoken.endsWith(" views") && "view" !in text) "$text views" else if (spoken.endsWith(" ago")) spoken else text }

private val AGO = Regex("\\d.* ago$"); private val COUNTED = Regex("\\d.* (views|watching|waiting|ago)$")

/** A playlist's kinds share one shape with videos; [WatchItem] says which it was. */
private fun lockup(node: JsonElement): WatchItem? = lockup(node, false)
/** [past]: in the history, where the maker's name and the views stand in one row; it never leaves the maker out as a channel's own page does. */
private fun lockup(node: JsonElement, past: Boolean): WatchItem? {
    val id = node["contentId"].string ?: return null
    val meta = node.at("metadata", "lockupMetadataViewModel"); val title = words(meta["title"]).ifBlank { return null }
    val rows = meta.at("metadata", "contentMetadataViewModel", "metadataRows").list
        .map { row -> row["metadataParts"].list.map(::fact).filter { it.isNotEmpty() } }.filter { it.isNotEmpty() }
    val channelId = channelIdIn(meta["image"]) ?: channelIdIn(meta["metadata"])
    val badges = node["contentImage"].every("thumbnailBadgeViewModel")
    when (node["contentType"].string) {
        "LOCKUP_CONTENT_TYPE_TV_NETWORK" -> return networkChannel(node)
        "LOCKUP_CONTENT_TYPE_VIDEO", "LOCKUP_CONTENT_TYPE_EPISODE" -> {
            if (!isVideoId(id)) return null
            val refusals = refusals(node)
            val live = badges.any { it["badgeStyle"].string == "THUMBNAIL_OVERLAY_BADGE_STYLE_LIVE" }
            // A channel's own page leaves out the channel, on its home beside its picture: then its only row is views and age, or for members the age alone.
            val head = meta.at("metadata", "contentMetadataViewModel", "metadataRows").list.firstOrNull()
            val beside = past && rows.firstOrNull()?.firstOrNull()?.let { !COUNTED.containsMatchIn(it) } == true
            val named = beside || rows.size > 1 || channelIdIn(head) != null || meta["image"] != null && rows.firstOrNull()?.singleOrNull()?.let { !AGO.containsMatchIn(it) } == true
            val facts = if (beside && rows[0].size > 1) rows[0].drop(1) else if (named) rows.drop(1).firstOrNull().orEmpty() else rows.firstOrNull().orEmpty(); val signs = meta["metadata"].every("badgeViewModel")
            // When it begins stands only among the words here, and no mark is sure to say that it has not begun.
            val starts = if (live) 0L else facts.firstNotNullOfOrNull { fact -> startIn(fact).takeIf { it > 0 } } ?: 0L
            val upcoming = !live && (starts > 0 || badges.any { it["badgeStyle"].string == "THUMBNAIL_OVERLAY_BADGE_STYLE_UPCOMING" || words(it["text"]) == "Upcoming" })
            // For members only it leaves out how often, for one to come sometimes how many wait.
            val alone = facts.singleOrNull()?.takeIf { upcoming || AGO.containsMatchIn(it) }; val makers = makersIn(meta["image"]).ifEmpty { makersIn(meta["metadata"]) }
            return WatchVideo(id, title, if (named) rows.firstOrNull()?.firstOrNull().orEmpty() else "", channelId, picture(meta["image"]),
                if (alone != null) "" else facts.getOrNull(0).orEmpty(), alone ?: facts.getOrNull(1).orEmpty(), if (live) 0 else badges.firstNotNullOfOrNull { b -> clockSeconds(words(b["text"])).takeIf { it > 0 } } ?: 0, live,
                upcoming = upcoming,
                watched = node["contentImage"].first("thumbnailOverlayProgressBarViewModel")["startPercent"].string?.toFloatOrNull()?.toInt() ?: 0,
                members = signs.any { it["badgeStyle"].string == "BADGE_MEMBERS_ONLY" }, marks = signs.filter { it["badgeStyle"].string != "BADGE_MEMBERS_ONLY" }.map { words(it["badgeText"]) }.filter { it.isNotBlank() }, refuse = refusals.first, refuseMaker = refusals.second,
                startsAt = starts, premiere = facts.any(::premieres), verified = named && makers.isEmpty() && knows(head), makers = makers, reminder = if (upcoming) readReminder(node) else null)
        }
        "LOCKUP_CONTENT_TYPE_PLAYLIST", "LOCKUP_CONTENT_TYPE_ALBUM", "LOCKUP_CONTENT_TYPE_PODCAST" ->
            return WatchPlaylist(id, title, rows.firstOrNull()?.firstOrNull().orEmpty(), channelId, badges.firstNotNullOfOrNull { words(it["text"]).takeIf(String::isNotBlank) }.orEmpty(), picture(node["contentImage"]), node["contentImage"].first("stackColor")["darkTheme"].string?.toLongOrNull()?.toInt(), beginsIn(id, node["rendererContext"].first("watchEndpoint")))
        else -> return null
    }
}

private fun short(node: JsonElement): WatchShort? {
    val watch = node["onTap"].first("reelWatchEndpoint") ?: node["navigationEndpoint"].first("reelWatchEndpoint")
    val id = watch["videoId"].string?.takeIf(::isVideoId) ?: node["videoId"].string?.takeIf(::isVideoId) ?: return null
    val over = node["overlayMetadata"]
    return WatchShort(id, words(over["primaryText"]).ifBlank { words(node["headline"]) }.ifBlank { node["accessibilityText"].string.orEmpty() }, words(over["secondaryText"] ?: node["viewCountText"]).ifBlank { over.at("secondRow")["metadataParts"].list.map(::fact).firstOrNull().orEmpty() })
}

private fun channelCard(node: JsonElement): WatchChannel? {
    val id = node["channelId"].string?.takeIf { it.startsWith("UC") } ?: return null
    // YouTube puts the handle where the subscribers used to be, and the subscribers where the videos were.
    val lines = listOf(words(node["subscriberCountText"]), words(node["videoCountText"])).filter { it.isNotBlank() }
    return WatchChannel(id, words(node["title"]).ifBlank { return null }, picture(node["thumbnail"]), lines.firstOrNull { it.startsWith("@") }.orEmpty(), lines.firstOrNull { !it.startsWith("@") }.orEmpty(),
        node.first("subscribed").string?.toBooleanStrictOrNull(), words(node["descriptionSnippet"]), verified = knows(node["ownerBadges"]), bell = readYouTubeBell(node))
}

/** Where a mix begins; any other list begins at its top. */
private fun beginsIn(id: String, watch: JsonElement?): String = if (isMix(id)) mixStart(watch)?.saved.orEmpty() else ""
private fun playlistCard(node: JsonElement): WatchPlaylist? = node["playlistId"].string?.let { id ->
    WatchPlaylist(id, words(node["title"]).ifBlank { return null }, words(node["longBylineText"] ?: node["shortBylineText"]), channelIdIn(node["longBylineText"] ?: node["shortBylineText"]),
        words(node["videoCountText"]).ifBlank { node["videoCount"].string.orEmpty() }, picture(node["thumbnails"].list.firstOrNull() ?: node["thumbnail"]), start = beginsIn(id, node["navigationEndpoint"]["watchEndpoint"]))
}

private fun post(node: JsonElement): WatchPost? {
    val id = node["postId"].string ?: return null; val hung = node["backstageAttachment"]; val poll = readPoll(hung)
    val runs = node["contentText"]["runs"].list; var at = 0
    val links = runs.mapNotNull { run -> val from = at; at += run["text"].string.orEmpty().length; val to = run["navigationEndpoint"]
        val url = to["urlEndpoint"]["url"].string ?: to["browseEndpoint"]["browseId"].string?.takeIf { it.startsWith("UC") }?.let { "https://www.youtube.com/channel/$it" }
            ?: to["watchEndpoint"]["videoId"].string?.let { "https://www.youtube.com/watch?v=$it" + (to["watchEndpoint"]["startTimeSeconds"].string?.let { s -> "&t=$s" } ?: "") }
        url?.let { WatchTextLink(from, at, it) } }
    val like = node["actionButtons"].first("likeButton"); fun likes(way: String) = like.first(way).first("performCommentActionEndpoint")["action"].string?.takeIf { it.isNotBlank() }
    return WatchPost(id, words(node["authorText"]), channelIdIn(node["authorEndpoint"] ?: node["authorText"]), picture(node["authorThumbnail"]), words(node["contentText"]), words(node["publishedTimeText"]), words(node["voteCount"]),
        hung.every("backstageImageRenderer").mapNotNull { picture(it["image"]) }, hung["videoRenderer"]?.let(::renderedVideo) ?: hung["playlistRenderer"]?.let(::playlistCard) ?: hung["lockupViewModel"]?.let(::lockup),
        poll?.choices.orEmpty().map { it.text }.filter { it.isNotBlank() }, poll?.total.orEmpty(), links,
        words(node["actionButtons"].first("replyButton").first("text")), node["actionButtons"].first("replyButton").first("browseEndpoint")["params"].string?.let { POST_TALK + POST_PAGE + it }, poll,
        liked = like.first("isToggled").string == "true", likeAction = likes("defaultServiceEndpoint"), unlikeAction = likes("toggledServiceEndpoint"))
}

/** A post that somebody passes on: who does so and with which words, and in it the post itself as it was written. */
private fun sharedPost(node: JsonElement): WatchPost? { val all = node as? JsonObject ?: return null; val given = all["originalPost"]
    val first: WatchPost? = (given["backstagePostRenderer"] ?: given["postRenderer"])?.let(::post) ?: given["sharedPostRenderer"]?.let(::sharedPost)
    val same = listOf("authorText" to "displayName", "authorThumbnail" to "thumbnail", "authorEndpoint" to "endpoint", "contentText" to "content").mapNotNull { (name, theirs) -> all[theirs]?.let { name to it } }
    return post(JsonObject((all - "originalPost") + same))?.copy(shared = first) }

internal fun readAbout(root: JsonElement?): WatchAbout? = root.first("aboutChannelViewModel")?.let { all ->
    WatchAbout(words(all["description"]), listOf("subscriberCountText", "videoCountText", "viewCountText", "joinedDateText", "country").map { words(all[it]) }.filter { it.isNotBlank() },
        all["links"].every("channelExternalLinkViewModel").mapNotNull { link -> (link["link"].first("urlEndpoint")["url"].string)?.let { words(link["title"]).ifBlank { words(link["link"]) } to it } }, asksReport(root))
}

private val ITEMS: Map<String, (JsonElement) -> WatchItem?> = mapOf(
    "videoRenderer" to ::renderedVideo, "gridVideoRenderer" to ::renderedVideo, "compactVideoRenderer" to ::renderedVideo, "playlistVideoRenderer" to ::renderedVideo,
    "lockupViewModel" to ::lockup, "shortsLockupViewModel" to ::short, "reelItemRenderer" to ::short,
    "channelRenderer" to ::channelCard, "gridChannelRenderer" to ::channelCard, "playlistRenderer" to ::playlistCard, "gridPlaylistRenderer" to ::playlistCard, "compactPlaylistRenderer" to ::playlistCard, "radioRenderer" to ::playlistCard, "compactRadioRenderer" to ::playlistCard, "backstagePostRenderer" to ::post, "sharedPostRenderer" to ::sharedPost, "hashtagTileRenderer" to ::hashtagTile)
/** What only a channel's own page has: posts between its videos, concerts, thanks to its members, and a word where something is kept back. */
private val ON_CHANNEL: Map<String, (JsonElement) -> WatchItem?> = mapOf("postRenderer" to ::post, "ticketShelfRenderer" to ::readTickets, "recognitionShelfRenderer" to ::readThanks, "topicChannelDetailsRenderer" to ::topicCard, "channelAgeGateRenderer" to ::readAgeGate)
/** What a channel puts on top of its Home: one video of its own, or what is live there now. */
private const val FEATURED = "channelVideoPlayerRenderer"; private const val FEATURED_LIVE = "channelFeaturedContentRenderer"
/** A single thing of the kind [name], for lists that are read elsewhere; and the way on behind what stands at the end of one. */
internal fun readSeenItem(name: String, node: JsonElement): WatchItem? = ITEMS[name]?.invoke(node)
internal fun readPastItem(name: String, node: JsonElement): WatchItem? = if (name == "lockupViewModel") lockup(node, true) else readSeenItem(name, node)
internal fun tokenAfter(more: JsonElement?): String? = tokenOf(more)
private val SHELVES = setOf("shelfRenderer", "richShelfRenderer", "reelShelfRenderer", "gridShelfViewModel", "horizontalCardListRenderer", "horizontalShelfViewModel")
/** Never looked into: paid places, menus, and the parts of an answer that are not the page. */
private val PASSED = setOf("inlineSurveyRenderer", "expandableSurveyResponseRenderer", "adSlotRenderer", "promotedVideoRenderer", "promotedSparklesWebRenderer", "statementBannerRenderer", "brandVideoShelfRenderer", "brandVideoSingletonRenderer",
    "menu", "topbar", "header", "frameworkUpdates", "responseContext", "engagementPanels", "overlay", "searchSubMenuRenderer", "chipCloudChipRenderer",
    // The card over a search has a reader of its own ([readAround]).
    "officialCardViewModel", "universalWatchCardRenderer")

// ---- pages

/** The lists of an answer: a feed, a search, a channel's tab, a playlist, or more of any of them. */
internal fun readPage(root: JsonElement?): WatchPage = readPageWith(root, emptyMap())
/** The same, with things of [also] that only some pages have, such as games. */
internal fun readPageWith(root: JsonElement?, also: Map<String, (JsonElement) -> WatchItem?>): WatchPage {
    class Part(val title: String, val large: Boolean, val section: ShelfKind?) { val items = mutableListOf<WatchItem>() }
    val shelves = mutableListOf<Part>(); var next: String? = null
    // A playlist's page also leads to videos YouTube proposes for it: they are kept apart, or they would look and play as part of it.
    val isList = root["metadata"].at("playlistMetadataRenderer") != null; var proposedOn: String? = null; val placed = HashSet<String>()
    fun open(title: String, large: Boolean = false, section: ShelfKind? = null) = Part(title, large, section).also { shelves += it }.items
    fun visit(node: JsonElement?, into: MutableList<WatchItem>?) {
        when (node) {
            is JsonArray -> node.forEach { visit(it, into) }
            is JsonObject -> node.forEach { (name, value) ->
                val item = also[name] ?: ITEMS[name]
                when {
                    name in PASSED -> Unit
                    item != null -> item(value)?.let { read -> if (isList && hasPlace(value)) placed += read.key
                        // The main list keeps its place among the shelves: it is cut where a shelf comes between.
                        (into ?: shelves.lastOrNull()?.takeIf { it.title.isEmpty() && !it.large }?.items ?: open("")) += read
                    }
                    name == FEATURED -> readFeatured(value)?.let { open("", large = true) += it }
                    name == FEATURED_LIVE -> visit(value.withoutTitle(), open(words(value["title"]), large = true))
                    name in SHELVES -> visit(value.withoutTitle(), open(words(value["title"] ?: value.at("header").first("title") ?: value.at("header").first("headline")).ifBlank { if (name == "reelShelfRenderer") "Shorts" else " " }, section = kindOf(value)))
                    name == "continuationItemRenderer" -> if (into == null) continuationIn(value)?.let { next = it }
                    // The newer shape. Straight in the page, and not after the items, it leads to something else than more of them.
                    name == "continuationItemViewModel" -> if (into == null) value.at("continuationCommand", "innertubeCommand", "continuationCommand", "token").string?.let { next = it }
                    name == "sectionListRenderer" -> { if (isList && into == null) proposedOn = value["contents"].list.firstNotNullOfOrNull(::besideIn) ?: proposedOn; visit(value.withoutOther(isList), into) }
                    else -> visit(value, into)
                }
            }
            else -> Unit
        }
    }
    visit(root, null)
    val seen = HashSet<String>(); val found = shelves.map { part -> WatchShelf(part.title.trim(), part.items.filter { seen.add(it.key) }, part.large, part.section.takeIf { part.items.any { it is WatchVideo && !it.short } }) }
    // Where the videos of a list say which place they have in it, one without a place is a proposal; elsewhere what stands under a title of its own is.
    fun belongs(shelf: WatchShelf, one: WatchItem) = !isList || (if (placed.isEmpty()) shelf.title.isEmpty() else one.key in placed)
    return WatchPage(found.map { shelf -> shelf.copy(items = shelf.items.filter { belongs(shelf, it) }) }.filter { it.items.isNotEmpty() }, next, readTopics(root), root["metadata"].at("playlistMetadataRenderer")["title"].string.orEmpty(), readListHead(root), readListFacts(root),
        found.flatMap { shelf -> shelf.items.filterNot { belongs(shelf, it) } }.filterIsInstance<WatchVideo>(), proposedOn)
}
/** What a row stands for: the news are known by their sign, by where the row leads, or by its name. */
private fun kindOf(shelf: JsonElement): ShelfKind { val head = JsonObject((shelf as? JsonObject).orEmpty() - setOf("contents", "content", "items"))
    return if (head.every("iconType").any { "NEWS" in it.string.orEmpty() } || head.every("browseId").any { it.string in NEWS_PAGES } || words(head["title"]).contains("news", ignoreCase = true)) ShelfKind.News else ShelfKind.Other }
private val NEWS_PAGES = setOf("FEnews_destination", "UCYfdidRxbB8Qhf0Nx7ioOYw")
/** Straight among the sections of a page, and not after its items: the newer shape always leads to something else than more of them, the older one does so on a playlist's page. */
private fun JsonElement.withoutOther(list: Boolean): JsonElement = (this as? JsonObject)?.let { all -> JsonObject(all + ("contents" to JsonArray(all["contents"].list.filter { it["continuationItemViewModel"] == null && !(list && it["continuationItemRenderer"] != null) }))) } ?: this
private fun besideIn(section: JsonElement): String? = continuationIn(section["continuationItemRenderer"]) ?: section["continuationItemViewModel"].at("continuationCommand", "innertubeCommand", "continuationCommand", "token").string
/** Who made a playlist, and what is known of it: "2 videos", "863,676 views". */
private fun readListHead(root: JsonElement?): WatchListHead? {
    val facts = root["metadata"].at("playlistMetadataRenderer") ?: return null
    val rows = root["header"].first("pageHeaderViewModel").at("metadata", "contentMetadataViewModel", "metadataRows").list.map { it["metadataParts"].list }
    val by = rows.flatten().firstOrNull { it["avatarStack"] != null }
    return WatchListHead(words((by ?: root["header"].first("playlistCollaborationViewModel")).first("avatarStackViewModel")["text"]), channelIdIn(by), rows.flatten().map { words(it["text"]) }.filter { text -> text.any(Char::isDigit) }, words(facts["description"]), facesIn(by ?: root["header"].first("playlistCollaborationViewModel")), workersIn(root["header"]), keptIn(root))
}
private fun JsonElement.withoutTitle(): JsonElement = (this as? JsonObject)?.let { JsonObject(it - "title") } ?: this

internal fun readTopics(root: JsonElement?): List<WatchTopic> = readOrders(root["contents"]).ifEmpty { readChips(root) }.ifEmpty { readOrders(root["header"]) }.ifEmpty { readShelfChips(root) }
/** Chips that stand in the page itself, as over the videos for members. */
private fun readShelfChips(root: JsonElement?): List<WatchTopic> = root["contents"].first("chipsShelfViewModel")["contents"].list.mapNotNull { it["chipViewModel"] }.mapNotNull { chip -> val token = chip["tapCommand"].first("continuationCommand")["token"].string; val title = words(chip["text"]).ifBlank { chip["text"].string.orEmpty() }; if (token == null || title.isBlank()) null else WatchTopic(title, token, chip["selected"].string == "true") }
private fun readChips(root: JsonElement?): List<WatchTopic> = (root.first("feedFilterChipBarRenderer") ?: root.first("chipCloudRenderer")).let { bar ->
    bar["contents"].list.mapNotNull { it["chipCloudChipRenderer"] }.mapNotNull { chip ->
        val title = words(chip["text"]); if (title.isBlank()) null
        else WatchTopic(title, wayOf(chip["navigationEndpoint"]), chip["isSelected"].string == "true")
    }
}
/** Where a chip leads: mostly a token. A feed that YouTube keeps for an account may be a page of Home instead, which is asked for by its name ([PlaceRef.asToken]). */
private fun wayOf(to: JsonElement?): String? = to.first("continuationCommand")["token"].string ?: to.first("browseEndpoint")?.takeIf { it["browseId"].string == WatchList.Home.browseId }?.let { home -> home["params"].string?.let { PlaceRef(WatchList.Home.browseId, it).asToken } }
/** The orders a channel's tab can stand in: the latest, the most watched, the oldest. */
private fun readOrders(tab: JsonElement?): List<WatchTopic> = tab.first("chipBarViewModel")["chips"].list.mapNotNull { it["chipViewModel"] }.mapNotNull { chip ->
    val token = wayOf(chip["tapCommand"]); val title = words(chip["text"]); if (token == null || title.isBlank()) null else WatchTopic(title, token, chip["selected"].string == "true") }

internal fun readSearch(root: JsonElement?): WatchSearch = WatchSearch(readPage(root), readAround(root))

internal fun readChannel(root: JsonElement?, id: String): WatchChannelPage? {
    val head = root.at("header").first("pageHeaderViewModel"); val old = root.at("header").first("c4TabbedHeaderRenderer") ?: topicHead(root)
    if (head == null && old == null) return null
    val rows = head.at("metadata", "contentMetadataViewModel", "metadataRows").list.flatMap { row -> row["metadataParts"].list.map { words(it["text"]) } }.filter { it.isNotBlank() }
    // While it is live, its face says so and leads there.
    val facts = root.at("metadata", "channelMetadataRenderer"); val face = head["image"]["decoratedAvatarViewModel"].takeIf { it["liveData"] != null }
    val name = words(head.at("title", "dynamicTextViewModel", "text")).ifBlank { words(old["title"]) }.ifBlank { words(facts["title"]) }.ifBlank { return null }
    val channel = WatchChannel(id, name, picture(head["image"]) ?: picture(old["avatar"]) ?: picture(facts["avatar"]), rows.firstOrNull { it.startsWith("@") }.orEmpty(),
        rows.firstOrNull { !it.startsWith("@") } ?: words(old["subscriberCountText"]), (head ?: old).followedIn(root), words(facts["description"]),
        rows.filter { !it.startsWith("@") }.getOrNull(1).orEmpty(), knows(head.at("title", "dynamicTextViewModel", "text")) || knows(old["badges"]), face["liveData"] != null, face.first("watchEndpoint")["videoId"].string?.takeIf(::isVideoId), readYouTubeBell(root["header"], root))
    val tabs = root.at("contents").every("tabRenderer").mapNotNull { tab ->
        val title = words(tab["title"]); val params = tab.at("endpoint", "browseEndpoint", "params").string
        // The shop is no list of videos: it has a page of its own.
        if (title.isBlank() || params?.startsWith(SHOP) == true) null else WatchTab(title, params, tab["selected"].string == "true") }
    val shown = root.at("contents").every("tabRenderer").firstOrNull { it["selected"].string == "true" }
    val banner = picture(head["banner"]) ?: picture(old["banner"])
    // A channel's own tab names nobody under its videos.
    val page = readPageWith(shown?.get("content") ?: root["contents"], ON_CHANNEL)
    return WatchChannelPage(channel, banner, tabs, page.by(channel).copy(topics = readOrders(shown?.get("content"))), head["description"].first("continuationCommand")["token"].string,
        readJoin(root["header"]), root.at("contents").every("tabRenderer").any { it.at("endpoint", "browseEndpoint", "params").string?.startsWith(SHOP) == true }, if (shown.at("endpoint", "browseEndpoint", "params").string?.startsWith(SHOP) == true) readProducts(shown["content"]) else emptyList())
}
private const val SHOP = "EgVzdG9yZ"
internal fun WatchPage.by(channel: WatchChannel): WatchPage = copy(shelves = shelves.map { s -> s.copy(items = s.items.map { item -> item.by(channel) }) })
internal fun WatchItem.by(channel: WatchChannel): WatchItem = when (this) {
    is WatchVideo -> if (this.channel.isBlank() && channelId == null) copy(channel = channel.name, channelId = channel.id, avatar = avatar ?: channel.avatar) else if (avatar == null && (channelId == channel.id || this.channel == channel.name)) copy(channelId = channel.id, avatar = channel.avatar) else this
    is WatchShort -> copy(channelId = channelId ?: channel.id)
    is WatchPlaylist -> if (channelId == null) copy(channel = channel.name, channelId = channel.id) else this
    is WatchThanks -> copy(channel = channel)
    is WatchChannel, is WatchPost, is WatchAside -> this
}
internal fun JsonElement?.subscribedEntity(): Boolean? = this["frameworkUpdates"].first("subscriptionStateEntity")["subscribed"].string?.toBooleanStrictOrNull()
/**
 * Whether the channel this part of the page is about is followed. A page names many channels, those it recommends too, and [root] keeps
 * the state of each under a key: only the one this part points to counts, or the only one there is.
 */
internal fun JsonElement?.followedIn(root: JsonElement?): Boolean? { first("subscribeButtonRenderer")["subscribed"].string?.toBooleanStrictOrNull()?.let { return it }
    val keys = listOfNotNull(first("stateEntityStoreKey").string, first("subscribedEntityKey").string, first("subscribeState")["key"].string); val all = root["frameworkUpdates"].every("subscriptionStateEntity")
    return (all.firstOrNull { it["key"].string in keys } ?: all.singleOrNull())["subscribed"].string?.toBooleanStrictOrNull() }

internal fun readDetails(root: JsonElement?, id: String): WatchDetails? {
    val first = root.first("videoPrimaryInfoRenderer") ?: return null; val second = root.first("videoSecondaryInfoRenderer")
    val owner = second.at("owner", "videoOwnerRenderer"); val count = first.at("viewCount", "videoViewCountRenderer")
    // A video of several channels names them together, and each in a list that a tap opens.
    val makers = owner["navigationEndpoint"].first("listViewModel")["listItems"].list.mapNotNull { it["listItemViewModel"] }.mapNotNull { one -> val id = channelIdIn(one["title"]) ?: channelIdIn(one["rendererContext"]) ?: return@mapNotNull null; val facts = words(one["subtitle"]).filterNot { it in MARKS_OF_DIRECTION }.split(" • ", " · ").map { it.trim() }
        WatchChannel(id, words(one["title"]), picture(one["leadingAccessory"]), facts.firstOrNull { it.startsWith("@") }.orEmpty(), facts.firstOrNull { !it.startsWith("@") }.orEmpty(), one["trailingButtons"].first("subscribeState")["subscribed"].string?.toBooleanStrictOrNull(), verified = knows(one["title"])) }
    val channel = (makers.firstOrNull()?.id ?: channelIdIn(owner))?.let { WatchChannel(it, words(owner["title"] ?: owner["attributedTitle"]).filterNot { mark -> mark in MARKS_OF_DIRECTION }, picture(owner["thumbnail"]) ?: picture(owner["avatarStack"]) ?: makers.firstOrNull()?.avatar, subscribers = words(owner["subscriberCountText"]),
        subscribed = second.at("subscribeButton").first("subscribed").string?.toBooleanStrictOrNull() ?: second.followedIn(root), verified = knows(owner["badges"]) || makers.isEmpty() && knows(owner["attributedTitle"]), bell = if (makers.size > 1) null else readYouTubeBell(second["subscribeButton"], root)) }
    val live = count["isLive"].string == "true"
    val video = WatchVideo(id, words(first["title"]).ifBlank { return null }, channel?.name.orEmpty(), channel?.id, channel?.avatar,
        words(count["shortViewCount"] ?: count["viewCount"]), words(first["relativeDateText"]), live = live, verified = channel?.verified == true, makers = makers.map { it.id }.takeIf { it.size > 1 }.orEmpty())
    val panels = root["engagementPanels"].every("engagementPanelSectionListRenderer")
    val talk = panels.firstOrNull { it["panelIdentifier"].string == "engagement-panel-comments-section" }
    val comments = talk?.let { it.first("continuationItemRenderer")?.let(::continuationIn) }
        ?: root["contents"].every("itemSectionRenderer").firstOrNull { it["sectionIdentifier"].string == "comment-item-section" }?.first("continuationItemRenderer")?.let(::continuationIn)
    val likes = root["contents"].first("segmentedLikeDislikeButtonViewModel").first("defaultButtonViewModel").first("title").string.orEmpty()
    val chat = root.first("liveChatRenderer"); val token = chat.first("continuation").string; val replays = chat["isReplay"].string == "true"; val day = words(first["dateText"])
    val waits = if (!replays && (day.startsWith("Scheduled for") || premieres(day))) video.copy(live = false, upcoming = true, premiere = premieres(day), reminder = readReminder(first)) else null
    return WatchDetails(video, channel, likes.takeIf { it.any(Char::isDigit) }.orEmpty(), day, words(second["attributedDescription"]).ifBlank { words(second["description"]) },
        readChapters(root), comments, token.takeIf { !replays }, readPage(root.first("secondaryResults")), linksIn(second["attributedDescription"]),
        when (root["contents"].first("likeStatusEntity")["likeStatus"].string) { "LIKE" -> Rating.Up; "DISLIKE" -> Rating.Down; else -> Rating.None },
        words(talk.first("contextualInfo")), if (makers.size > 1) makers else emptyList(), readHeat(root, id), talkOrders(talk),
        readSummary(root),
        first["superTitleLink"]["runs"].list.firstOrNull { it.first("showEngagementPanelEndpoint").first("tag").string.orEmpty().contains("hype") }["text"].string.orEmpty().trim(), readNamed(root), readNotes(root),
        hypeGive = givesHype(root), hypeParams = first["superTitleLink"]["runs"].list.firstNotNullOfOrNull { run -> run.first("showEngagementPanelEndpoint")?.takeIf { it["identifier"]["tag"].string == HYPE_PANEL }["globalConfiguration"]["params"].string },
        cheer = root.at("frameworkUpdates", "entityBatchUpdate", "mutations").list.firstNotNullOfOrNull { it["payload"]["likeButtonAnimationEntity"]["animationDarkUrl"].string },
        replay = token.takeIf { replays }, waits = waits, report = asksReport(first["videoActions"]), joins = readJoin(second), thanks = offersThanks(first["videoActions"]), products = (readProducts(root["engagementPanels"]) + readProducts(root["contents"]["twoColumnWatchNextResults"]["results"])).distinctBy { it.url to it.title }, tickets = root["contents"].first("ticketShelfRenderer")?.let(::readTickets), under = readUnderText(root))
}
private fun readNamed(root: JsonElement?): List<WatchNamed> = root["engagementPanels"].every("structuredDescriptionContentRenderer").flatMap { it["items"].list }.mapNotNull { part ->
    val all = part.every("videoAttributeViewModel").mapNotNull { one -> val name = words(one["title"]); if (name.isBlank()) null else WatchNamedOne(name, listOf(words(one["subtitle"]), words(one["secondarySubtitle"])).filter { it.isNotBlank() }.joinToString(" · "), one["image"]["sources"].list.lastOrNull()["url"].string?.let { if (it.startsWith("//")) "https:$it" else it }?.takeIf { it.startsWith("https://") }) }.distinct()
    if (all.isEmpty()) null else WatchNamed(words(part.first("headerTitle")).ifBlank { words(part.first("richListHeaderRenderer")["title"]) }, all) }.distinctBy { it.title }
private fun readNotes(root: JsonElement?): List<WatchNote> {
    fun full(url: String?) = url?.let { if (it.startsWith("//")) "https:$it" else it }?.takeIf { it.startsWith("https://") }
    val made = root["engagementPanels"].every("howThisWasMadeSectionViewModel").map { WatchNote(words(it["bodyHeader"]).ifBlank { words(it["sectionTitle"]) }, words(it["bodyText"]), full(it["bodyText"].first("urlEndpoint")["url"].string)) }
    val panel = root["contents"].every("infoPanelContentRenderer").map { one -> WatchNote(words(one["title"]), one["paragraphs"].list.joinToString("\n") { words(it) }.ifBlank { one["attributedParagraphs"].list.joinToString("\n") { words(it) } }, full(one["sourceEndpoint"]["urlEndpoint"]["url"].string)) }
    return (made + panel).filter { it.text.isNotBlank() }.distinct()
}
internal fun readSummary(root: JsonElement?): String = root["engagementPanels"].every("videoSummaryParagraphViewModel").map { words(it["text"]).trim() }.filter { it.isNotBlank() }.distinct().joinToString("\n\n")
/** Only the names of the parts an answer is made of, never what is in them: a test build tells them, to learn what an account gets that others do not. */
internal fun partsOf(root: JsonElement?): String = listOf("panels" to root["engagementPanels"].every("engagementPanelSectionListRenderer").mapNotNull { it["panelIdentifier"].string ?: it["targetId"].string },
    "about" to root["engagementPanels"].every("structuredDescriptionContentRenderer").flatMap { it["items"].list }.mapNotNull { (it as? JsonObject)?.keys?.firstOrNull() },
    "actions" to root["contents"].first("videoActions").let { it.every("iconName") + it.every("iconType") }.mapNotNull { it.string },
    "topics" to listOf("${readTopics(root.first("secondaryResults")).size}"), "hype" to hypeNames(root).toList()).joinToString(" ") { (name, all) -> name + "=" + all.distinct().joinToString(",") { it.filter { c -> c.isLetterOrDigit() || c in "-_" }.take(48) } }
/** Written around names so that Arabic and English do not mix up; they are not for showing. */
private const val MARKS_OF_DIRECTION = "\u200e\u200f\u2066\u2067\u2068\u2069"
private fun readHeat(root: JsonElement?, id: String): List<WatchHeat> = root.at("frameworkUpdates", "entityBatchUpdate", "mutations").list.mapNotNull { it["payload"]["macroMarkersListEntity"] }.firstOrNull { it["externalVideoId"].string == id && it["markersList"]["markerType"].string == "MARKER_TYPE_HEATMAP" }.let { it["markersList"]["markers"] }.list.mapNotNull { one ->
    val start = one["startMillis"].string?.toLongOrNull() ?: return@mapNotNull null; WatchHeat(start, start + (one["durationMillis"].string?.toLongOrNull() ?: return@mapNotNull null), one["intensityScoreNormalized"].string?.toFloatOrNull()?.coerceIn(0f, 1f) ?: return@mapNotNull null) }.sortedBy { it.startMs }

/** How tall the pictures are that YouTube has of a video: "1080p60" by 1080. */
internal fun readHeights(root: JsonElement?): Map<Int, String> = pictureSizes(root)

private fun readChapters(root: JsonElement?): List<WatchChapter> = root["engagementPanels"].every("macroMarkersListItemRenderer").mapNotNull { mark ->
    val time = words(mark["timeDescription"]); val title = words(mark["title"])
    if (title.isBlank() || !CLOCK.matches(time)) null else WatchChapter(title, clockSeconds(time), picture(mark["thumbnail"]))
}.distinctBy { it.startSeconds }.sortedBy { it.startSeconds }.takeIf { it.size > 1 }.orEmpty()

/** YouTube sends the order of comments in one place and their words in another, joined by a key. */
internal fun readComments(root: JsonElement?): WatchComments {
    val entities = root.at("frameworkUpdates", "entityBatchUpdate", "mutations").list.mapNotNull { it["payload"] }
    val words = entities.mapNotNull { it["commentEntityPayload"] }.associateBy { it["key"].string }
    val states = entities.mapNotNull { it["engagementToolbarStateEntityPayload"] }.associateBy { it["key"].string }
    val surfaces = entities.mapNotNull { it["engagementToolbarSurfaceEntityPayload"] }.associateBy { it["key"].string }
    val beside = entities.mapNotNull { it["commentSurfaceEntityPayload"] }.associateBy { it["key"].string }
    fun behind(key: String?): JsonElement? = if (key.isNullOrBlank()) null else entities.firstNotNullOfOrNull { one -> (one as? JsonObject)?.values?.firstOrNull { it["key"].string == key } }
    val list = mutableListOf<WatchComment>(); var next: String? = null
    fun one(model: JsonElement?, thread: JsonElement?) {
        val entity = words[model["commentKey"].string] ?: return
        val facts = entity["properties"]; val author = entity["author"]; val bar = entity["toolbar"]
        val level = facts["replyLevel"].string?.toIntOrNull() ?: if (thread == null) 1 else 0; val surface = surfaces[model["toolbarSurfaceKey"].string]; val state = states[model["toolbarStateKey"].string]
        list += WatchComment(facts["commentId"].string ?: return, author["displayName"].string.orEmpty(), author["channelId"].string, author["avatarThumbnailUrl"].string,
            words(facts["content"]), facts["publishedTime"].string.orEmpty(), bar["likeCountNotliked"].string.orEmpty().trim(), bar["replyCount"].string?.filter(Char::isDigit)?.toIntOrNull() ?: 0,
            moreUnder(thread), author["isCreator"].string == "true", author["isVerified"].string == "true",
            state["heartState"].string == "TOOLBAR_HEART_STATE_HEARTED", model["pinnedText"] != null, linksIn(facts["content"]),
            state["likeState"].string == "TOOLBAR_LIKE_STATE_LIKED", bar["likeCountLiked"].string.orEmpty().trim(), surface["likeCommand"].first("performCommentActionEndpoint")["action"].string, surface["unlikeCommand"].first("performCommentActionEndpoint")["action"].string,
            surface["replyCommand"].first("createReplyParams").string,
            state["likeState"].string == "TOOLBAR_LIKE_STATE_DISLIKED", surface["dislikeCommand"].first("performCommentActionEndpoint")["action"].string, surface["undislikeCommand"].first("performCommentActionEndpoint")["action"].string,
            own = author["isCurrentUser"].string == "true", editParams = (surface ?: model).first("updateCommentEndpoint")["updateCommentParams"].string ?: (surface ?: model).first("updateCommentReplyEndpoint")["updateReplyParams"].string,
            deleteAction = deletes(surface["menuCommand"]) ?: deletes(surface["menu"]) ?: deletes(model["menu"]) ?: deletes(entity["menu"]), answer = level > 0, level = level,
            report = asksReport(surface["menuCommand"]) ?: asksReport(surface["menu"]) ?: asksReport(model["menu"]) ?: asksReport(entity["menu"]),
            makerSaid = thread.at("replies", "commentRepliesRenderer")["viewRepliesCreatorThumbnail"] != null, extra = readTalkExtra(beside[model["commentSurfaceKey"].string], entity, behind(facts["translateButtonEntityKey"].string)))
    }
    fun visit(node: JsonElement?) {
        when (node) {
            is JsonArray -> node.forEach(::visit)
            is JsonObject -> node.forEach { (name, value) -> when (name) {
                "frameworkUpdates", "responseContext" -> Unit
                "commentThreadRenderer" -> { one(value.at("commentViewModel", "commentViewModel"), value)
                    // What answers it hangs under it, thread in thread; the way to more of those is its own ([moreUnder]).
                    value.at("replies", "commentRepliesRenderer", "subThreads").list.forEach { if (it["commentThreadRenderer"] != null) visit(it) } }
                "commentViewModel" -> one(value["commentViewModel"] ?: value, null)
                "continuationItemRenderer" -> tokenOf(value)?.let { next = it }
                else -> visit(value)
            } }
            else -> Unit
        }
    }
    visit(root)
    val head = root.first("commentsHeaderRenderer")
    return WatchComments(list, next, head["countText"].let { count -> count["runs"].list.firstOrNull()?.get("text").string ?: words(count) },
        talkOrders(head),
        root.first("commentSimpleboxRenderer").first("createCommentParams").string)
}

/** The way on of a list of comments: at its end, or behind its button "Show more replies". */
private fun tokenOf(more: JsonElement?): String? = continuationIn(more) ?: more["button"].first("continuationCommand")["token"].string
/** What opens the answers to a comment, or more of them than are there: it lies among those, not deeper. */
private fun moreUnder(thread: JsonElement?): String? = thread.at("replies", "commentRepliesRenderer").let { it["subThreads"].list + it["contents"].list }.firstNotNullOfOrNull { tokenOf(it["continuationItemRenderer"]) }

/** The command behind "Delete" in the menu of one's own comment: the only one of the menu's changes that is asked about first. */
private fun deletes(menu: JsonElement?): String? = menu.first("confirmDialogEndpoint").first("performCommentActionEndpoint")["action"].string ?: menu.every("menuNavigationItemRenderer").plus(menu.every("menuServiceItemRenderer")).plus(menu.every("listItemViewModel")).firstOrNull { it.first("iconType").string == "DELETE" || it.first("imageName").string == "DELETE" }?.first("performCommentActionEndpoint")?.get("action")?.string

private fun talkOrders(head: JsonElement?): List<WatchTopic> = head.first("sortFilterSubMenuRenderer")["subMenuItems"].list.mapNotNull { item -> item.first("continuationCommand")["token"].string?.let { WatchTopic(words(item["title"]), it, item["selected"].string == "true") } }

/** YouTube's endless row of Shorts names only the videos; the rest comes with each one's own page. */
internal fun readShorts(root: JsonElement?): WatchPage {
    val shorts = root["entries"].list.mapNotNull { entry -> entry.first("reelWatchEndpoint")["videoId"].string?.takeIf(::isVideoId)?.let { WatchShort(it, "") } }.distinctBy { it.id }
    return WatchPage(listOf(WatchShelf("", shorts)).filter { it.items.isNotEmpty() }, continuationIn(root) ?: root.at("continuationEndpoint", "continuationCommand", "token").string)
}
/** The Short that YouTube begins with, and the token of the row after it. */
internal fun readFirstShort(root: JsonElement?): WatchPage {
    val id = root.at("replacementEndpoint", "reelWatchEndpoint", "videoId").string?.takeIf(::isVideoId)
    return WatchPage(listOfNotNull(id?.let { WatchShelf("", listOf(WatchShort(it, ""))) }), root["sequenceContinuation"].string?.takeIf { it.isNotBlank() })
}
/** The answer is a script: a call with one list in it, whose second part holds the lines. */
internal fun readSuggestions(json: kotlinx.serialization.json.Json, script: String): List<String> = suggested(json, script).mapNotNull { it.firstOrNull().string?.takeIf(String::isNotBlank) }.distinct()
internal fun suggested(json: kotlinx.serialization.json.Json, script: String): List<List<JsonElement>> {
    // Some of its places leave the call out and send the bare list.
    val bare = script.trimStart().startsWith("["); val from = if (bare) -1 else script.indexOf('('); val to = if (bare) script.length else script.lastIndexOf(')'); if (!bare && from < 0 || to <= from) return emptyList()
    return runCatching { json.parseToJsonElement(script.substring(from + 1, to)) }.getOrNull().list.getOrNull(1).list.map { it.list }
}
/** Words that were searched for before, and the address that makes YouTube forget them, when it says one. */
internal data class AskedBefore(val words: String, val forget: String? = null)
/** Of the lines only those that are the account's own: each says so by its kind, or by the address it is deleted with. The others are what is asked for everywhere. */
internal fun readSearched(json: kotlinx.serialization.json.Json, script: String): List<AskedBefore> = suggested(json, script).mapNotNull { line ->
    val words = line.firstOrNull().string?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null; val forget = line.firstNotNullOfOrNull { it["du"].string }?.takeIf { it.isNotBlank() }
    if (forget == null && line.getOrNull(1).string != OWN_LINE && line.getOrNull(2).list.none { it.string == OWN_LINE || it.string == OWN_SIGN }) null else AskedBefore(words, forget) }.distinctBy { it.words.lowercase() }
private const val OWN_LINE = "35"; private const val OWN_SIGN = "39"

/** Who of those that are followed is live now, from the list at the side of YouTube's site. */
internal fun readLiveNow(root: JsonElement?): Map<String, Boolean> = root.every("guideEntryRenderer").mapNotNull { one -> channelIdIn(one["navigationEndpoint"])?.let { it to (one["badges"]["liveBroadcasting"].string == "true") } }.toMap()
