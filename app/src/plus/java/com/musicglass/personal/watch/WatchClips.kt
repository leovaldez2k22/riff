package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put

/*
 * Clips: a few seconds somebody cut out of a video. YouTube keeps no video of its own for one: it is the whole video with a beginning and
 * an end, and goes round between them.
 */

/** Where a clip begins and ends in its video. */
@Immutable internal data class ClipPart(val videoId: String, val fromMs: Long, val toMs: Long)
/** One of the account's clips. [gone] is what YouTube says about one whose video is no longer there. */
@Immutable internal data class OwnClip(val id: String, val title: String, val picture: String?, val facts: String, val gone: String? = null)
@Immutable internal data class ClipsPage(val all: List<OwnClip>, val orders: List<WatchTopic>, val next: String?)
private val CLIP_ID = Regex("[A-Za-z0-9_-]{10,60}")
/** The id in the address of a clip. */
internal fun clipIdOf(url: String?): String? = url?.substringAfter("/clip/", "")?.substringBefore('?')?.substringBefore('/')?.takeIf(CLIP_ID::matches)

internal fun readClips(root: JsonElement?): ClipsPage { val rows = root.every("gridVideoRenderer").mapNotNull { one -> val to = one["navigationEndpoint"]; val gone = to.first("confirmDialogRenderer")?.let { said -> (listOf(said["title"]) + said["dialogMessages"].list).map(::words).filter { it.isNotBlank() }.joinToString(" ") }
        val id = clipIdOf(to.at("commandMetadata", "webCommandMetadata", "url").string); if (id == null && gone == null) return@mapNotNull null
        OwnClip(id.orEmpty(), words(one["title"]).ifBlank { return@mapNotNull null }, picture(one["thumbnail"]), listOf(words(one["shortViewCountText"] ?: one["viewCountText"]), words(one["publishedTimeText"])).filter { it.isNotBlank() }.joinToString(" · "), gone?.ifBlank { null }.takeIf { id == null }) }
    return ClipsPage(rows, root.first("sortFilterSubMenuRenderer")["subMenuItems"].list.mapNotNull { one -> WatchTopic(words(one["title"]).ifBlank { one["title"].string.orEmpty() }.ifBlank { return@mapNotNull null }, one.first("browseEndpoint")["params"].string, one["selected"].string == "true") },
        root.every("continuationItemRenderer").firstNotNullOfOrNull(::tokenAfter)) }
/** The clip's place in its video; the first command that goes round is the clip itself. */
internal fun readClipPart(videoId: String, root: JsonElement?): ClipPart? = root.every("loopCommand").firstNotNullOfOrNull { one -> val from = one["startTimeMs"].string?.toLongOrNull(); val to = one["endTimeMs"].string?.toLongOrNull(); if (from != null && to != null && to > from) ClipPart(videoId, from, to) else null }

internal suspend fun WatchCatalog.clips(order: String?, token: String?): Result<ClipsPage> = from("browse", ::readClips) { if (token != null) put("continuation", token) else { put("browseId", CLIPS); if (order != null) put("params", order) } }
private const val CLIPS = "FEclips"
/** Which video a clip is of, and which part. Everyone may know that, so nobody's name goes along. */
internal suspend fun WatchExtras.clip(id: String): ClipPart? { val to = web("navigation/resolve_url") { put("url", "https://www.youtube.com/clip/$id") }.first("watchEndpoint"); val video = to["videoId"].string?.takeIf(::isVideoId) ?: return null
    return readClipPart(video, web("next") { put("videoId", video); to["params"].string?.let { put("params", it) } }) }

/** What the account cut out of videos. */
@Composable internal fun WatchClipsScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues) { val scope = rememberCoroutineScope(); var order by rememberSaveable { mutableStateOf<String?>(null) }; var tries by remember { mutableIntStateOf(0) }
    var page by remember(order) { mutableStateOf<ClipsPage?>(null) }; var orders by remember { mutableStateOf(emptyList<WatchTopic>()) }; var failed by remember(order) { mutableStateOf<Throwable?>(null) }; var more by remember(order) { mutableStateOf(false) }; var gone by remember { mutableStateOf<OwnClip?>(null) }; var opens by remember { mutableStateOf<String?>(null) }
    if (model.signedIn) LaunchedEffect(order, tries) { failed = null; model.catalog.clips(order, null).onSuccess { page = it; if (it.orders.isNotEmpty()) orders = it.orders }.onFailure { failed = it } }
    UnderTop(route.title.ifBlank { string(R.string.watch_clips) }, "watch_clips_title", nav, padding, "watch_clips") {
        if (!model.signedIn) { item("signed_out") { ContentEmpty(string(R.string.watch_clips_signed_out), Modifier.padding(horizontal = WatchLook.edge)) }; return@UnderTop }
        val sorts = orders.filter { it.token != null }; if (sorts.size > 1) item("orders") { WatchChips(sorts.map { it.title }, (sorts.firstOrNull { it.token == order } ?: sorts.firstOrNull { it.selected } ?: sorts.first()).title, "watch_clips_order", { it }) { name -> order = sorts.first { it.title == name }.token } }
        if (failed != null) { item("failed") { ContentProblem(failed?.message, { tries++ }, Modifier.padding(horizontal = WatchLook.edge)) }; return@UnderTop }
        val shown = page; if (shown == null) { item("waiting") { WatchRowsWaiting() }; return@UnderTop }
        if (shown.all.isEmpty()) item("none") { ContentEmpty(string(R.string.watch_clips_none), Modifier.padding(horizontal = WatchLook.edge)) }
        items(shown.all.size) { at -> val one = shown.all[at]; ClipRow(one, opens == one.id && one.gone == null) { if (one.gone != null) gone = one else if (opens == null) { opens = one.id; scope.launch { model.playClip(one.id, one.title); opens = null } } } }
        shown.next?.let { token -> item("more") { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Blue(string(R.string.watch_more), "watch_clips_more") { if (!more) { more = true; scope.launch { model.catalog.clips(order, token).onSuccess { next -> page = shown.copy(all = shown.all + next.all, next = next.next?.takeIf { it != token }) }.onFailure { model.notice(it.message.orEmpty()) }; more = false } } } } } }
    }
    gone?.let { one -> WatchPanel({ gone = null }) { Text(one.title, color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.card)); Text(one.gone.orEmpty(), color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap).testTag("watch_clip_gone")) } }
}
@Composable private fun ClipRow(one: OwnClip, opening: Boolean, onOpen: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { uiHaptic(); onOpen() }.alpha(if (one.gone != null || opening) .6f else 1f).padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).testTag("watch_clip"), Arrangement.spacedBy(WatchLook.badgeEdge)) {
    Box(Modifier.width(WatchLook.sheetPicture).aspectRatio(16f / 9f).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.slot)) { AsyncImage(one.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(one.title, color = White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis); if (one.facts.isNotBlank()) Text(one.facts, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) } }

/** While a clip plays: that it is one, and the way to all of its video. */
@Composable internal fun ClipLine(onWhole: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap).clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).clickable(role = Role.Button) { uiHaptic(); onWhole() }.heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.badgeEdge).testTag("watch_clip_whole"), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) {
    Icon(WatchSigns.Again, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon)); Text(string(R.string.watch_clip_playing), color = White, style = WatchLook.body, modifier = Modifier.weight(1f)); Text(string(R.string.watch_clip_whole), color = WatchLook.accent, style = WatchLook.button) }
