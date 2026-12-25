package com.musicglass.personal.watch

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Icon

/*
 * What YouTube told the account: new videos, answers to its comments and the like. Asking for the list is what marks it as
 * seen at YouTube, so it is asked for only when its page is opened. Under it nothing: over it stand Riff's own reminders.
 */

/** One thing YouTube told. [choices] are what its menu offers, each with the command YouTube sent for it. */
@Immutable internal data class Told(val id: String, val text: String, val age: String = "", val face: String? = null, val picture: String? = null, val unread: Boolean = false, val videoId: String? = null, val talk: Boolean = false, val short: Boolean = false, val channelId: String? = null, val playlistId: String? = null, val choices: List<ToldChoice> = emptyList())
@Immutable internal data class ToldChoice(val title: String, val command: SiteCommand, val quiet: Boolean)
@Immutable internal data class ToldPart(val title: String, val all: List<Told>)
@Immutable internal data class ToldPage(val parts: List<ToldPart>, val next: String? = null, /** What YouTube says where it has nothing to tell. */ val notice: Pair<String, String>? = null) { val all get() = parts.flatMap { it.all } }

internal fun readTold(root: JsonElement?): ToldPage { val seen = HashSet<String>()
    fun part(title: String, node: JsonElement?) = ToldPart(title, node.every("notificationRenderer").mapNotNull(::readOne).filter { seen.add(it.id) })
    val parts = root.every("multiPageMenuNotificationSectionRenderer").map { part(words(it["title"]), it["items"]) }.ifEmpty { listOf(part("", root)) }.filter { it.all.isNotEmpty() }
    return ToldPage(parts, root.first("getNotificationMenuEndpoint")["ctoken"].string ?: root.every("continuationItemRenderer").firstNotNullOfOrNull { it.first("continuationCommand")["token"].string },
        root.first("backgroundPromoRenderer")?.let { words(it["title"]).trim() to words(it["bodyText"]).trim() }?.takeIf { it.first.isNotEmpty() || it.second.isNotEmpty() }) }
private fun readOne(node: JsonElement): Told? { val text = words(node["shortMessage"]).trim().ifBlank { return null }; val to = node["navigationEndpoint"]; val browse = to.first("browseEndpoint")["browseId"].string
    val videoId = to.first("videoId").string?.takeIf(::isVideoId)
    return Told(node["notificationId"].string ?: "$text|${words(node["sentTimeText"])}", text, words(node["sentTimeText"]), picture(node["thumbnail"]), picture(node["videoThumbnail"]), node["read"].string == "false", videoId,
        talk = to.first("getCommentsFromInboxCommand") != null || to.first("linkedCommentId") != null, short = to.first("reelWatchEndpoint") != null, channelId = browse?.takeIf { it.startsWith("UC") }, playlistId = browse?.takeIf { it.startsWith("VL") }?.removePrefix("VL"),
        choices = node["contextualMenu"].every("menuServiceItemRenderer").mapNotNull(::choice)) }
/** A line of its menu, where it holds a command Riff may send: to hide this one, or to be told no more of its kind. */
private fun choice(item: JsonElement): ToldChoice? { val title = words(item["text"]).trim().ifBlank { return null }
    val command = CHOICES.firstNotNullOfOrNull { commandIn(item["serviceEndpoint"], it, TOLD_AT) } ?: item["serviceEndpoint"].first("feedbackToken").string?.let(::feedback) ?: return null
    // The site's own page gives this one another name on its way out.
    val body = command.body["serializedInteractionsRequest"]?.let { JsonObject(mapOf("serializedRecordNotificationInteractionsRequest" to it)) } ?: command.body
    return ToldChoice(title, command.copy(body = body), item.at("icon", "iconType").string.orEmpty().contains("NOTIFICATION")) }
private val CHOICES = listOf("recordNotificationInteractionsEndpoint", "notificationOptOutEndpoint", "modifyChannelNotificationPreferenceEndpoint")
private val TOLD_AT = Regex("notification/[a-z_]{3,60}")
/** How many the account has not seen; 0 where YouTube does not say. */
internal fun readUnseen(root: JsonElement?): Int = ((root["unseenCount"] as? JsonPrimitive) ?: root.first("updateNotificationsUnseenCountAction")["unseenCount"]).string?.toIntOrNull()?.coerceAtLeast(0) ?: 0

internal suspend fun WatchActs.told(next: String? = null): Result<ToldPage> = send("notification/get_notification_menu", false, { inbox(next) }) { root -> readTold(root).also { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "inbox rows=${it.all.size} unread=${it.all.count { one -> one.unread }} menus=${it.all.count { one -> one.choices.isNotEmpty() }} next=${it.next != null}") } }
private fun JsonObjectBuilder.inbox(next: String?) { put("notificationsMenuRequestType", "NOTIFICATIONS_MENU_REQUEST_TYPE_INBOX"); if (next != null) put("ctoken", next) }
internal suspend fun WatchActs.unseen(): Result<Int> = send("notification/get_unseen_count", false, {}, read = ::readUnseen)

/** The number at the bell. It is asked for when a page with the bell opens, and not again for a while. */
@Stable internal class ToldCount { var unseen by mutableIntStateOf(0); private var asked = -EVERY_MS
    suspend fun look(ask: suspend () -> Result<Int>) { val now = SystemClock.elapsedRealtime(); if (now - asked < EVERY_MS) return; asked = now; ask().onSuccess { unseen = it } }
    private companion object { const val EVERY_MS = 5 * 60_000L } }

/** The way in: a bell, with a dot while there is something new. */
@Composable internal fun WatchInboxBell(model: WatchModel, nav: WatchNav, tag: String) { val new = model.inbox.unseen
    if (model.signedIn && watchActs) LaunchedEffect(model) { model.inbox.look { model.acts.unseen() } }
    Box { WatchRound(WatchSigns.Bell, if (new > 0) string(R.string.watch_inbox_new_x, new) else string(R.string.watch_inbox), tag) { nav.open(WatchRoute.More(WatchPageKind.Inbox)) }
        if (new > 0) Box(Modifier.align(Alignment.TopEnd).padding(WatchLook.badgeRise).size(WatchLook.gap).background(WatchLook.accent, CircleShape)) } }

/** What YouTube told the account, under the reminders of this phone. */
@Composable internal fun WatchInboxScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) { val context = LocalContext.current; val scope = rememberCoroutineScope()
    val signed = model.signedIn && watchActs; var page by remember(model) { mutableStateOf<ToldPage?>(null) }; var failed by remember(model) { mutableStateOf<Throwable?>(null) }; var tries by remember(model) { mutableIntStateOf(0) }; var more by remember(model) { mutableStateOf(false) }
    var gone by remember(model) { mutableStateOf(emptySet<String>()) }; var opened by remember(model) { mutableStateOf(emptySet<String>()) }; var menu by remember { mutableStateOf<Told?>(null) }
    if (signed) LaunchedEffect(model, tries) { if (page != null) return@LaunchedEffect; failed = null; model.acts.told().onSuccess { page = it; model.inbox.unseen = 0 }.onFailure { failed = it } }
    fun open(one: Told) { opened = opened + one.id; when {
        one.videoId != null -> { val video = WatchVideo(one.videoId, string(R.string.watch_video), short = one.short); if (one.talk && !one.short) model.asksTalk = true; nav.show(video, model) }
        one.channelId != null -> nav.open(WatchRoute.Channel(one.channelId, "")); one.playlistId != null -> nav.open(WatchRoute.Playlist(one.playlistId, string(R.string.watch_playlist)))
        else -> model.notice(string(R.string.watch_inbox_nowhere)) } }
    val waits = WatchReminders.get(context).all.filter { it.owner == model.owner && !it.told }.sortedBy { it.startsAt }
    UnderTop(string(R.string.watch_inbox), "watch_inbox_title", nav, padding, "watch_inbox", actions = { if (signed) WatchRound(WatchSigns.Gear, string(R.string.watch_notices_set), "watch_inbox_settings") { nav.open(WatchRoute.More(WatchPageKind.Notices)) } }) {
        if (waits.isNotEmpty()) { item("reminders") { WatchHeading(string(R.string.watch_reminders), "watch_inbox_reminders") }
            items(waits, { "r:${it.id}" }) { one -> Box(arrives()) { WatchRow(WatchVideo(one.id, one.title, one.channel, upcoming = true, startsAt = one.startsAt, premiere = one.premiere), model::play, onMenu) } } }
        if (!signed) { item("signed_out") { ContentEmpty(string(if (waits.isEmpty()) R.string.watch_inbox_signed_out_none else R.string.watch_inbox_signed_out), Modifier.padding(horizontal = WatchLook.edge)) }; return@UnderTop }
        if (failed != null) { item("failed") { ContentProblem(failed?.message, { tries++ }, Modifier.padding(horizontal = WatchLook.edge)) }; return@UnderTop }
        val shown = page; if (shown == null) { item("waiting") { WatchRowsWaiting() }; return@UnderTop }
        val parts = shown.parts.map { it.copy(all = it.all.filter { one -> one.id !in gone }) }.filter { it.all.isNotEmpty() }
        if (parts.isEmpty() && shown.notice != null) item("notice") { Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.touch).testTag("watch_inbox_notice"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterHorizontally) { Icon(WatchSigns.Bell, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.touch))
            if (shown.notice.first.isNotEmpty()) Text(shown.notice.first, color = White, style = WatchLook.heading, textAlign = TextAlign.Center); if (shown.notice.second.isNotEmpty()) Text(shown.notice.second, color = WatchLook.dim, style = WatchLook.body, textAlign = TextAlign.Center) } }
        else if (parts.isEmpty()) item("none") { ContentEmpty(string(R.string.watch_inbox_none), Modifier.padding(horizontal = WatchLook.edge)) }
        parts.forEachIndexed { at, part -> if (part.title.isNotBlank()) item("part:$at") { WatchHeading(part.title, "watch_inbox_part") }
            items(part.all, { "t:${it.id}" }) { one -> Box(arrives()) { ToldRow(one, one.unread && one.id !in opened, { menu = one }) { open(one) } } } }
        shown.next?.let { token -> item("more") { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Blue(string(R.string.watch_more), "watch_inbox_more") { if (!more) { more = true
            scope.launch { model.acts.told(token).onSuccess { next -> page = shown.copy(parts = shown.parts + next.parts, next = next.next?.takeIf { it != token }) }.onFailure { model.notice(it.message.orEmpty()) }; more = false } } } } } }
    }
    menu?.let { one -> WatchFloatingMenu(string(R.string.watch_options), { menu = null }) { close ->
        one.choices.forEachIndexed { at, choice -> WatchMenuRow(if (choice.quiet) WatchSigns.BellOff else WatchSigns.NotThis, choice.title, "watch_inbox_choice:$at") { close()
            // It goes only once YouTube took it.
            model.inBackground { model.acts.tellSite(choice.command).onSuccess { gone = gone + one.id; model.notice(string(R.string.watch_inbox_done)) }.onFailure { model.notice(it.message.orEmpty()) } } } } } }
}

@Composable private fun ToldRow(one: Told, unread: Boolean, onMenu: () -> Unit, onOpen: () -> Unit) { val said = string(R.string.watch_inbox_unread)
    Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = if (one.choices.isEmpty()) null else ({ uiHaptic(HapticCue.Peek); onMenu() }), onLongClickLabel = string(R.string.watch_options), role = Role.Button) { uiHaptic(); onOpen() }
        .semantics(mergeDescendants = true) { if (unread) stateDescription = said }.padding(end = WatchLook.badgePadV, top = WatchLook.gap, bottom = WatchLook.gap).testTag("watch_told:${one.id}"), Arrangement.spacedBy(WatchLook.badgePadV)) {
        Box(Modifier.size(WatchLook.edge, WatchLook.avatar), contentAlignment = Alignment.Center) { if (unread) Box(Modifier.size(WatchLook.dot).background(WatchLook.accent, CircleShape)) }
        WatchFace(one.face, one.text, WatchLook.avatar)
        Column(Modifier.weight(1f).padding(horizontal = WatchLook.badgeRise)) { Text(one.text, color = White, style = WatchLook.body, maxLines = 4, overflow = TextOverflow.Ellipsis); if (one.age.isNotBlank()) Text(one.age, color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(top = WatchLook.badgePadV)) }
        if (one.picture != null) Box(Modifier.width(WatchLook.sheetPicture).aspectRatio(STILL).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.slot)) { AsyncImage(one.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (one.choices.isNotEmpty()) WatchDots("watch_told_dots:${one.id}", onClick = onMenu) } }
private const val STILL = 16f / 9f
