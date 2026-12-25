package com.musicglass.personal.watch

import com.musicglass.personal.BuildConfig
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put

/*
 * YouTube's mixes. They are lists without a page: asked for one, YouTube only says that there is none. What it has instead is
 * the row beside a video that plays from the mix, so that row is asked for, and its last video says how it goes on. A mix has
 * no owner: nothing in it can be changed, and it cannot be kept as a list of one's own.
 */

/** Whether [id] is such a mix. The lists YouTube Music's people made are named much alike, but have a page like any other. */
internal fun isMix(id: String): Boolean = id.removePrefix("VL").let { it.startsWith("RD") && !it.startsWith("RDCLAK") }

/** The video a mix is asked for with, as the way to it says: [params], [index] and [player] are sent back as they came. */
internal data class MixStart(val videoId: String?, val params: String? = null, val index: Int? = null, val player: String? = null) {
    /** For a way that is kept as words; none of the parts can hold a space. */
    val saved: String get() = listOf(videoId.orEmpty(), params.orEmpty(), index?.toString().orEmpty(), player.orEmpty()).joinToString(" ").trimEnd()
    companion object { fun of(saved: String): MixStart { val parts = saved.split(' ').map { part -> part.takeIf { it.isNotEmpty() } }
        return MixStart(parts.getOrNull(0)?.takeIf(::isVideoId), parts.getOrNull(1), parts.getOrNull(2)?.toIntOrNull(), parts.getOrNull(3)) } }
}
/** The way a link, a card or an entry of a mix names; empty for one that leads to no video. */
internal fun mixStart(watch: JsonElement?): MixStart? = watch["videoId"].string?.takeIf(::isVideoId)?.let { MixStart(it, watch["params"].string?.takeUnless { p -> ' ' in p }, watch["index"].string?.toIntOrNull(), watch["playerParams"].string?.takeUnless { p -> ' ' in p }) }

private val MADE_OF = Regex("RD(?:MM|EM|AMVM|GMEM)?([A-Za-z0-9_-]{11})")
/** Most mixes begin with a video and carry its id in their own; the user's own mix begins with none. */
internal fun mixVideo(id: String): String? = MADE_OF.matchEntire(id.removePrefix("VL"))?.groupValues?.get(1)?.takeIf(::isVideoId)

/** Where a list is at YouTube. A mix is only there beside a video. */
internal fun listAddress(id: String, first: String): String = id.removePrefix("VL").let { list -> if (isMix(list)) "https://www.youtube.com/watch?v=$first&list=$list" else "https://www.youtube.com/playlist?list=$list" }

private const val MIX_ON = "mix:"
internal fun mixToken(id: String, from: MixStart) = "$MIX_ON$id ${from.saved}"
/** The mix a token goes on with, and from where; null for a token of YouTube's own. */
internal fun mixOn(token: String): Pair<String, MixStart>? = if (token.startsWith(MIX_ON)) token.removePrefix(MIX_ON).let { it.substringBefore(' ') to MixStart.of(it.substringAfter(' ', "")) } else null

/** The row beside a video of the mix [id]; null when the answer has none, which is how YouTube says that it does not know the mix. */
internal fun readMix(root: JsonElement?, id: String): WatchPage? {
    val row = root.at("contents", "twoColumnWatchNextResults", "playlist", "playlist") ?: root.at("contents", "singleColumnWatchNextResults", "playlist", "playlist") ?: root["contents"].first("playlistPanelRenderer") ?: return null
    val entries = row["contents"].list.mapNotNull { it["playlistPanelVideoRenderer"] }
    val videos = entries.filter { it["unplayableText"] == null }.mapNotNull { readSeenItem("videoRenderer", it) as? WatchVideo }
    val last = entries.lastOrNull()?.let { one -> mixStart(one["navigationEndpoint"]["watchEndpoint"]) ?: one["videoId"].string?.takeIf(::isVideoId)?.let { MixStart(it) } }
    val by = words(row["ownerName"]).ifBlank { words(row["shortBylineText"]) }
    return WatchPage(listOf(WatchShelf("", videos)).filter { it.items.isNotEmpty() }, last?.let { mixToken(id, it) }, name = words(row["title"]).ifBlank { words(row["titleText"]) }, head = WatchListHead(by, null, emptyList(), ""))
}

/** The mix [id] from [start] on. Going on begins with the last video that is known, which comes once more and is passed over. */
internal suspend fun WatchCatalog.mix(id: String, start: MixStart, more: Boolean = false): Result<WatchPage> { val list = id.removePrefix("VL")
    suspend fun ask(at: MixStart): Result<WatchPage> = from("next", { root -> readMix(root, list).also { mixLog(list, more, it) } ?: WatchPage() }) {
        at.videoId?.let { put("videoId", it) }; put("playlistId", list); at.params?.let { put("params", it) }; at.index?.let { put("playlistIndex", it) }; at.player?.let { put("playerParams", it) } }
    val first = ask(if (start.videoId != null) start else MixStart(mixVideo(list)))
    if (more) return first.map { page -> if (page.next == mixToken(list, start)) page.copy(next = null) else page }
    // What came along with the way may have grown old, or the video be gone: once more with the mix's name alone.
    return if (first.getOrNull()?.items?.isNotEmpty() == true || start.videoId == null && mixVideo(list) == null) first else ask(MixStart(null)).let { second -> if (second.getOrNull()?.items.isNullOrEmpty()) first else second }
}
private fun mixLog(id: String, more: Boolean, page: WatchPage?) { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "mix kind=${if (id.startsWith("RDMM")) "mine" else "other"} more=$more row=${page != null} videos=${page?.videos?.size ?: 0} goes on=${page?.next != null}") }
