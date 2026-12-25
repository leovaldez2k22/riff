package com.musicglass.personal.watch

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/*
 * What stands on a channel's page beside its videos: the video on top of its Home, concerts, thanks to its members, and a word where
 * something is kept back; and who fills a playlist together. What YouTube sends of them is read here, their looks are in WatchAsideParts.
 */

/** What is on a page and is neither a video nor a list, a channel or a post. */
@Immutable internal sealed interface WatchAside : WatchItem
/** A channel thanks its members and shows some of their faces; [joins]: its button leads to becoming one. */
@Immutable internal data class WatchThanks(val title: String, val text: String, val faces: List<String>, val joins: Boolean, val channel: WatchChannel? = null) : WatchAside { override val key get() = "a:thanks:$title" }
/** One evening: when, what and where. [offers] are the shops that sell for it, each by name and address. */
@Immutable internal data class WatchTicket(val title: String, val month: String, val day: String, val lines: List<String>, val button: String, val offers: List<Pair<String, String>>)
@Immutable internal data class WatchTickets(val title: String, val all: List<WatchTicket>, /** What YouTube says of who sells them. */ val note: String = "") : WatchAside { override val key get() = "a:tickets:$title" }
/** Something YouTube wants known instead of what would stand here. */
@Immutable internal data class WatchNotice(val title: String, val text: String) : WatchAside { override val key get() = "a:notice:$title" }

private fun https(url: String?): String? = url?.let { if (it.startsWith("//")) "https:$it" else it }?.takeIf { it.startsWith("https://") }
/** Where a button for tickets leads: one shop, or a menu of several. Only secure addresses count. */
private fun offersOf(command: JsonElement?): List<Pair<String, String>> = command.every("menuCustomIconItemRenderer").mapNotNull { one -> https(one["command"].first("urlEndpoint")["url"].string)?.let { words(one["actionText"]).ifBlank { words(one["text"]) } to it } }
    .ifEmpty { listOfNotNull(https(command.first("urlEndpoint")["url"].string)?.let { "" to it }) }.distinctBy { it.second }
internal fun readTickets(node: JsonElement): WatchTickets? { val all = node["events"].list.mapNotNull { it["ticketEventRenderer"] }.mapNotNull { one ->
        // The first line has the hour and the house, the link the town.
        val lines = listOf(words(one["subtitle1"]), words(one["linkText"])).filter { it.isNotBlank() }.ifEmpty { listOf(words(one["subtitle2"])).filter { it.isNotBlank() } }
        WatchTicket(words(one["title"]).ifBlank { lines.firstOrNull() ?: return@mapNotNull null }, words(one["timeMonth"]), words(one["timeDay"]), lines, words(one["buttonText"]), offersOf(one["buttonCommand"])) }.distinct()
    return if (all.isEmpty()) null else WatchTickets(words(node["title"]), all, words(node["informationText"])) }

internal fun readThanks(node: JsonElement): WatchThanks? { val title = words(node["title"]); val text = words(node["subtitle"]); if (title.isBlank() && text.isBlank()) return null
    return WatchThanks(title.ifBlank { text }, text.takeIf { title.isNotBlank() }.orEmpty(), node["avatars"].list.mapNotNull(::picture), node["button"] != null) }

/** A video that a channel shows large on top of its Home, with the beginning of what is written under it. */
internal fun readFeatured(node: JsonElement): WatchVideo? { val id = node["videoId"].string?.takeIf(::isVideoId) ?: return null
    return WatchVideo(id, words(node["title"]).ifBlank { return null }, "", null, views = words(node["viewCountText"]), age = words(node["publishedTimeText"]), about = words(node["description"]).trim()) }

/** The channel of a subject or a game as YouTube describes it on such pages. No saved answer has one: the names are those that YouTube.js knows. */
internal fun topicCard(node: JsonElement): WatchChannel? { val id = channelIdIn(node["endpoint"] ?: node["navigationEndpoint"]) ?: node.first("subscribeButtonRenderer")["channelId"].string ?: return null
    return WatchChannel(id, words(node["title"]).ifBlank { return null }, picture(node["avatar"] ?: node["thumbnail"]), subscribers = words(node["subtitle"]), subscribed = node.first("subscribeButtonRenderer")["subscribed"].string?.toBooleanStrictOrNull()) }
/** Why a channel does not show its videos. Known, like the one above, only by its names. */
internal fun readAgeGate(node: JsonElement): WatchNotice? { val title = words(node["header"]); val text = listOf(words(node["mainText"]), words(node["secondaryText"])).filter { it.isNotBlank() }.joinToString("\n\n")
    return if (title.isBlank() && text.isBlank()) null else WatchNotice(title.ifBlank { text }, text.takeIf { title.isNotBlank() }.orEmpty()) }
/** The head of a page that has none of the usual ones, in the older shape: that of a subject, of a game, or of a channel that asks for an age first. */
internal fun topicHead(root: JsonElement?): JsonElement? { val head = root["header"]
    val said = head.first("topicChannelDetailsRenderer") ?: head.first("interactiveTabbedHeaderRenderer") ?: root["contents"].first("channelAgeGateRenderer") ?: return null
    fun part(vararg names: String) = names.firstNotNullOfOrNull { said[it] }
    return JsonObject(listOf("title" to part("title", "channelTitle"), "avatar" to part("avatar", "boxArt"), "banner" to part("banner"), "subscriberCountText" to part("subtitle", "metadata")).mapNotNull { (name, value) -> value?.let { name to it } }.toMap()) }

// ---- a playlist's head

/** The faces of whoever fills a list. */
internal fun facesIn(node: JsonElement?): List<String> = node.first("avatarStackViewModel")["avatars"].list.mapNotNull { one -> picture(one.first("image")) }
/** Everyone who fills a list, where the page brings a list of them to open; empty when one does it alone. No saved page has it, so whatever is a person with a name counts. */
internal fun workersIn(head: JsonElement?): List<WatchChannel> = (head.every("playlistCollaborationViewModel") + head.every("avatarStackViewModel")).flatMap { it.every("listItemViewModel") }.mapNotNull { one ->
    val name = words(one["title"]).trim(); val id = channelIdIn(one); if (name.isBlank() || id == null) null else WatchChannel(id, name, picture(one["leadingAccessory"] ?: one["leadingImage"]), words(one["subtitle"]).takeIf { it.startsWith("@") }.orEmpty()) }.distinctBy { it.id }.takeIf { it.size > 1 }.orEmpty()
/** Whether the button that keeps a list of somebody else's is pressed; null where there is none. */
internal fun keptIn(root: JsonElement?): Boolean? { val heads = listOf(root["header"], root["sidebar"])
    fun keeps(button: JsonElement) = (button.every("iconName") + button.every("iconType")).any { it.string.orEmpty().startsWith("PLAYLIST_ADD") } || button.every("likeEndpoint").any { it["target"]["playlistId"] != null }
    return heads.flatMap { it.every("toggleButtonViewModel") + it.every("toggleButtonRenderer") }.firstOrNull(::keeps)?.let { it["isToggled"].string == "true" } }
