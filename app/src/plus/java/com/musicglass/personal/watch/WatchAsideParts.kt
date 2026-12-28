package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.httpsAddress
import com.musicglass.personal.uiHaptic

/*
 * How the things of [WatchAside] look, and with them the other pieces of a page that are neither a video nor a list: a channel's large
 * video, a post inside another one, and who fills a playlist together.
 */

/** One flat, round pane, as the levels of a membership have. */
@Composable private fun Pane(tag: String, content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.pill).padding(WatchLook.inset).testTag(tag), Arrangement.spacedBy(WatchLook.badgeRise)) { content() }

@Composable internal fun WatchAsideCard(item: WatchAside, model: WatchModel, nav: WatchNav) = when (item) {
    is WatchThanks -> Pane("watch_thanks_members") {
        if (item.faces.isNotEmpty()) FaceRow(item.faces, WatchLook.avatar)
        Text(item.title, color = White, style = WatchLook.heading, modifier = Modifier.semantics { heading() }); if (item.text.isNotBlank()) Text(item.text, color = WatchLook.dim, style = WatchLook.body)
        val channel = item.channel; if (item.joins && channel != null) GreyPill(string(R.string.watch_join), "watch_thanks_join", Modifier.fillMaxWidth(), WatchSigns.Person) { nav.open(WatchRoute.More(WatchPageKind.Join, channel.id, channel.name)) } }
    is WatchTickets -> TicketShelf(item, model)
    is WatchNotice -> Pane("watch_notice") { Text(item.title, color = White, style = WatchLook.heading, modifier = Modifier.semantics { heading() }); if (item.text.isNotBlank()) Text(item.text, color = WatchLook.dim, style = WatchLook.body) }
}

/** Faces that lie over each other's edge, each with a black rim, so that where one ends is seen. */
@Composable internal fun FaceRow(faces: List<String>, size: Dp, modifier: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(-size / OVERLAP), Alignment.CenterVertically) { faces.take(FACES_MOST).forEach { WatchFace(it, "", size, Modifier.border(WatchLook.badgePadV, WatchLook.ground, CircleShape)) } }
private const val OVERLAP = 4; private const val FACES_MOST = 7

// ---- concerts

/** The evenings of a channel: the first few, then all of them. */
@Composable internal fun TicketShelf(tickets: WatchTickets, model: WatchModel) = Column(Modifier.fillMaxWidth().padding(bottom = WatchLook.gap).testTag("watch_tickets")) {
    var whole by remember(tickets) { mutableStateOf(false) }; var shops by remember(tickets) { mutableStateOf<WatchTicket?>(null) }; val context = LocalContext.current; val all = tickets.all
    if (tickets.title.isNotBlank()) WatchHeading(tickets.title, "watch_tickets_title")
    val few = whole || all.size <= TICKETS_FIRST + 1
    (if (few) all else all.take(TICKETS_FIRST)).forEachIndexed { at, one -> TicketRow(one, "watch_ticket:$at") { if (one.offers.size == 1) toShop(context, model, one.offers.first().second) else shops = one } }
    if (!few) Box(Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap)) { GreyPill(string(R.string.watch_show_all), "watch_tickets_all", Modifier.fillMaxWidth(), arrow = true) { whole = true } }
    if (tickets.note.isNotBlank()) Text(tickets.note, color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.headingTop))
    shops?.let { one -> WatchWideSheet("watch_tickets_shops", { shops = null }) { close ->
        Text(string(R.string.watch_tickets_from), color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.inset).padding(bottom = WatchLook.gap).semantics { heading() })
        one.offers.forEachIndexed { at, (name, url) -> WatchMenuRow(WatchSigns.Open, name.ifBlank { httpsAddress(url)?.host.orEmpty().removePrefix("www.") }, "watch_tickets_shop:$at") { close { toShop(context, model, url) } } } } }
}
private const val TICKETS_FIRST = 3
/** The day stands large at the front, as on a leaf of a calendar; its month, in the accent, over it. */
@Composable private fun TicketRow(one: WatchTicket, tag: String, onBuy: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.edge, vertical = WatchLook.headingTop).semantics(mergeDescendants = false) {}.testTag(tag), Arrangement.spacedBy(WatchLook.chipEdge), Alignment.CenterVertically) {
    if (one.day.isNotBlank() || one.month.isNotBlank()) Column(Modifier.width(WatchLook.touch).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.pill).padding(vertical = WatchLook.headingTop), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(one.month, color = WatchLook.accent, style = WatchLook.length, maxLines = 1, textAlign = TextAlign.Center); Text(one.day, color = White, style = WatchLook.heading, maxLines = 1, textAlign = TextAlign.Center) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(one.title, color = White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis); one.lines.filter { it != one.title }.forEach { Text(it, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
    if (one.offers.isNotEmpty()) Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onBuy() }.testTag("$tag:buy"), contentAlignment = Alignment.Center) {
        Text(one.button.ifBlank { string(R.string.watch_tickets_buy) }, color = White, style = WatchLook.button, maxLines = 1, modifier = Modifier.clip(CircleShape).background(WatchLook.pill).padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.gap)) }
}

// ---- a channel's large video, and a post inside another

/** The video a channel puts on top of its Home: a whole card with the beginning of what is written under it. */
@Composable internal fun FeaturedVideo(video: WatchVideo, model: WatchModel, nav: WatchNav, onMenu: (WatchVideo) -> Unit) = Column(Modifier.fillMaxWidth().padding(bottom = WatchLook.badgeEdge).testTag("watch_featured")) {
    WatchCard(video, { nav.show(it, model) }, onMenu, under = WatchLook.gap)
    if (video.about.isNotBlank()) Text(remember(video.about) { video.about.lineSequence().filter { it.isNotBlank() }.joinToString(" ") }, color = WatchLook.dim, style = WatchLook.body, maxLines = ABOUT_LINES, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { uiHaptic(); nav.show(video, model) }.padding(horizontal = WatchLook.edge).testTag("watch_featured_about")) }
private const val ABOUT_LINES = 3

/** The post somebody passes on, in a frame of its own; what is liked and said there is not repeated here. */
@Composable internal fun SharedPost(post: WatchPost, model: WatchModel, nav: WatchNav, onMenu: (WatchVideo) -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).clip(RoundedCornerShape(WatchLook.panelCorner)).border(WatchLook.thinLine, WatchLook.soft, RoundedCornerShape(WatchLook.panelCorner)).testTag("watch_shared_post")) { WatchPostCard(post, model, nav, onMenu, framed = true) }

// ---- who fills a list

/** Who made a list; where several fill it, their faces, and all of them once it is tapped. */
@Composable internal fun ListPeople(head: WatchListHead, nav: WatchNav) { var all by remember(head) { mutableStateOf(false) }; val several = head.people.isNotEmpty()
    Row(Modifier.heightIn(min = WatchLook.chip).clip(CircleShape).then(if (several) Modifier.clickable(onClickLabel = string(R.string.watch_list_people), role = Role.Button) { uiHaptic(); all = true } else head.channelId?.let { Modifier.nameToChannel(it, head.by) } ?: Modifier).padding(horizontal = WatchLook.gap).testTag("watch_playlist_by"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
        if (head.faces.isNotEmpty()) FaceRow(head.faces, WatchLook.talkFace); Text(if (several && head.by == head.people.first().name) string(R.string.watch_list_people_more, head.by) else head.by, color = White, style = WatchLook.button, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)) }
    if (all) WatchWideSheet("watch_list_people", { all = false }) { close -> Text(string(R.string.watch_list_people), color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.inset).padding(bottom = WatchLook.gap).semantics { heading() })
        LazyColumn(Modifier.weight(1f, fill = false)) { items(head.people, { it.id }) { WatchChannelRow(it, { one -> close { nav.open(WatchRoute.Channel(one.id, one.name)) } }) } } } }

/** Whether a list can be kept: somebody else's, and one that stands still. */
internal fun WatchModel.keepable(id: String, head: WatchListHead? = known("playlist:$id")?.head): Boolean { val list = id.removePrefix("VL")
    return list.startsWith("PL") && !id.startsWith(ON_PHONE) && !changes(id) && (!signedIn || watchActs && head?.kept != null) }
/** Kept in the account, or signed out on the phone, where only its name is written down and its videos stay YouTube's. */
internal fun WatchModel.keepList(id: String, name: String, first: WatchVideo?, on: Boolean) { fun said() = notice(string(if (on) R.string.watch_list_kept_now else R.string.watch_list_kept_gone))
    if (signedIn) mine.keep(id, on) { forget("playlists"); said() } else { val now = System.currentTimeMillis(); change { if (on) { makeList(owner, id, name, now); first?.let { save(owner, id, it, true, now) } } else dropList(owner, id) }; said() } }
