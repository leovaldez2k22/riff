package com.musicglass.personal.watch

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.Snapshot
import com.musicglass.personal.BuildConfig
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Where something that a video points to leads. */
internal sealed interface EndGoal {
    data class Video(val id: String) : EndGoal
    /** [start]: the video a mix begins with ([MixStart.saved]). */
    data class Playlist(val id: String, val start: String = "") : EndGoal
    data class Channel(val id: String) : EndGoal
    data class Link(val url: String) : EndGoal
}
/**
 * One of the things a maker lays over the end of a video. [left], [top] and [width] are parts of the picture, [shape] is how
 * much wider than high it is. [subscribed] is null where YouTube does not say, as for someone signed out.
 */
internal data class EndElement(val goal: EndGoal, val title: String, val more: String, val picture: String?, val left: Float, val top: Float, val width: Float, val shape: Float, val startMs: Long, val endMs: Long, val subscribed: Boolean? = null, val length: String = "")
/** One of the cards behind the small "i": [teaser] is said from [startMs] on, for [teaserMs]. */
internal data class EndCard(val goal: EndGoal, val title: String, val more: String, val picture: String?, val teaser: String, val startMs: Long, val teaserMs: Long)
internal data class WatchEnding(val elements: List<EndElement> = emptyList(), val cards: List<EndCard> = emptyList()) {
    val empty get() = elements.isEmpty() && cards.isEmpty()
}

private const val TEASED_MS = 6_000L
private fun JsonElement?.part(key: String): Float? = this[key].string?.toFloatOrNull()?.takeIf { it.isFinite() }
private fun JsonElement?.ms(key: String): Long? = this[key].string?.toLongOrNull()?.takeIf { it >= 0 }

private fun goalOf(endpoint: JsonElement?, list: Boolean = false): EndGoal? {
    val watch = endpoint["watchEndpoint"]; val playlist = watch["playlistId"].string?.takeIf { it.isNotBlank() }; val video = watch["videoId"].string?.takeIf(::isVideoId); val browse = endpoint["browseEndpoint"]["browseId"].string.orEmpty()
    return when {
        playlist != null && (list || video == null) -> EndGoal.Playlist(playlist, if (isMix(playlist)) mixStart(watch)?.saved.orEmpty() else "")
        video != null -> EndGoal.Video(video)
        browse.startsWith("UC") -> EndGoal.Channel(browse)
        browse.startsWith("VL") -> EndGoal.Playlist(browse.removePrefix("VL"))
        // Only what a browser would open; anything else is passed over.
        else -> endpoint["urlEndpoint"]["url"].string?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let(EndGoal::Link)
    }
}

/** What lies over the last seconds of the video in a player answer. What has no place, no time or no known goal is left out. */
internal fun readEndScreen(answer: JsonElement?): List<EndElement> = answer["endscreen"]["endscreenRenderer"]["elements"].list.mapNotNull { node -> val one = node["endscreenElementRenderer"]
    val goal = goalOf(one["endpoint"], list = one["style"].string == "PLAYLIST") ?: return@mapNotNull null
    val left = one.part("left") ?: return@mapNotNull null; val top = one.part("top") ?: return@mapNotNull null; val width = one.part("width")?.takeIf { it > 0f && it <= 1f } ?: return@mapNotNull null
    val start = one.ms("startMs") ?: return@mapNotNull null; val end = one.ms("endMs")?.takeIf { it > start } ?: return@mapNotNull null; if (left !in 0f..1f || top !in 0f..1f) return@mapNotNull null
    EndElement(goal, words(one["title"]), words(one["metadata"]), picture(one["image"]), left, top, width, one.part("aspectRatio")?.takeIf { it > 0f } ?: if (goal is EndGoal.Channel) 1f else WIDE, start, end,
        if (goal is EndGoal.Channel) one["hovercardButton"].first("subscribed").string?.toBooleanStrictOrNull() else null, words(one["videoDuration"]).ifBlank { words(one["playlistLength"]) }) }

/** The cards of the video in a player answer, in the order of their times. */
internal fun readCards(answer: JsonElement?): List<EndCard> = answer["cards"]["cardCollectionRenderer"]["cards"].list.mapNotNull { node -> val card = node["cardRenderer"]; val content = card["content"]
    val video = content["videoInfoCardContentRenderer"]; val list = content["playlistInfoCardContentRenderer"]; val maker = content["collaboratorInfoCardContentRenderer"]; val link = content["simpleCardContentRenderer"]
    val cue = card["cueRanges"].list.firstOrNull(); val teaser = words(card["teaser"]["simpleCardTeaserRenderer"]["message"]); val from = cue.ms("startCardActiveMs") ?: return@mapNotNull null; val stays = cue.ms("teaserDurationMs")?.takeIf { it > 0 } ?: TEASED_MS
    fun made(goal: EndGoal?, title: String, more: String, face: JsonElement?) = goal?.takeIf { title.isNotBlank() }?.let { EndCard(it, title, more, picture(face), teaser.ifBlank { title }, from, stays) }
    fun said(vararg parts: JsonElement?) = parts.map(::words).filter { it.isNotBlank() }.joinToString(" · ")
    when {
        video != null -> made(goalOf(video["action"]), words(video["videoTitle"]), said(video["channelName"], video["viewCountText"]), video["videoThumbnail"])
        list != null -> made(goalOf(list["action"], list = true), words(list["playlistTitle"]), said(list["channelName"], list["playlistVideoCount"]), list["playlistThumbnail"])
        maker != null -> made(goalOf(maker["endpoint"]), words(maker["channelName"]), said(maker["subscriberCountText"]), maker["channelAvatar"])
        link != null -> made(goalOf(link["command"]), words(link["title"]), said(link["displayDomain"]), link["image"])
        else -> null
    } }.sortedBy { it.startMs }

internal fun readEnding(answer: JsonElement?) = WatchEnding(readEndScreen(answer), readCards(answer))

/**
 * What the videos of this session point to, learned from every answer about them that passes, whoever asked. Most clients'
 * answers say nothing of it; so an answer without any is no news.
 */
internal object WatchEndings {
    private const val MOST = 60
    private val known = mutableStateMapOf<String, WatchEnding>(); private val order = ArrayDeque<String>()
    fun of(videoId: String): WatchEnding? = known[videoId]
    fun learn(answer: JsonObject) { VideoTopics.learn(answer)
        if ("endscreen" !in answer && "cards" !in answer) return
        val id = answer["videoDetails"]["videoId"].string?.takeIf(::isVideoId) ?: return; val ending = readEnding(answer)
        if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "ending elements=${ending.elements.size} cards=${ending.cards.size}")
        if (!ending.empty) learn(id, ending)
    }
    fun learn(videoId: String, ending: WatchEnding) { synchronized(order) { Snapshot.withMutableSnapshot { val had = known[videoId]
        known[videoId] = if (had == null) ending else WatchEnding(ending.elements.ifEmpty { had.elements }, ending.cards.ifEmpty { had.cards })
        if (videoId !in order) order.addLast(videoId)
        if (order.size > MOST) known.remove(order.removeFirst()) } } }
}

/** The elements that lie over the picture at [atMs]. */
internal fun WatchEnding.over(atMs: Long): List<EndElement> = elements.filter { atMs in it.startMs until it.endMs }
/** The card that is spoken of at [atMs]. */
internal fun WatchEnding.teased(atMs: Long): EndCard? = cards.lastOrNull { atMs in it.startMs until it.startMs + it.teaserMs }
