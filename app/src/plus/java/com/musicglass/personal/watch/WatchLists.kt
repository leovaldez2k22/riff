package com.musicglass.personal.watch

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Spacer
import android.content.Intent
import com.musicglass.personal.SessionState
import com.musicglass.personal.CatalogKind
import com.musicglass.personal.DriftField
import com.musicglass.personal.DriftLayout
import com.musicglass.personal.ProviderHomeCard
import com.musicglass.personal.RiffPosters
import com.musicglass.personal.RiffShell
import com.musicglass.personal.rememberDriftState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.unit.dp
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.quantity
import com.musicglass.personal.HapticCue
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** A shelf of a channel or an account page: its name, then its things in the way that suits them. */
internal fun LazyListScope.shelf(at: Int, shelf: WatchShelf, model: WatchModel, nav: WatchNav, onMenu: (WatchVideo) -> Unit, of: String? = null, opened: MutableMap<Int, Boolean> = HashMap(), all: (() -> Unit)? = null) {
    val shorts = shelf.items.filterIsInstance<WatchShort>()
    if (shorts.size == shelf.items.size && shelf.title.isNotEmpty()) { item("shelf:$at") { WatchHeading(shelf.title, "watch_shelf", onAll = all)
        LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap), modifier = Modifier.padding(bottom = WatchLook.under)) { items(shorts, { it.key }) { WatchShortCard(it, onMenu = onMenu, onOpen = nav::openShort) } } }; return }
    if (shorts.size == shelf.items.size && shorts.isNotEmpty()) { shortsWall("shelf:$at", shorts, onMenu, nav::openShort); return }
    if (shelf.title.isNotEmpty()) item("shelf:$at") { WatchHeading(shelf.title, "watch_shelf", onAll = all) }
    // Under a name four rows stand; the arrow below them brings the others.
    val whole = shelf.title.isEmpty() || opened[at] == true || shelf.items.size <= SHELF_ROWS + 1
    items(if (whole) shelf.items else shelf.items.take(SHELF_ROWS), { it.key }, { it::class }) { Box(arrives()) { WatchAny(it, model, nav, onMenu, small = of != null, kind = if (shelf.title.isEmpty()) RowKind.Plain else RowKind.Close) } }
    if (!whole) item("more:$at") { Box(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(onClickLabel = string(R.string.watch_more_videos), role = Role.Button) { uiHaptic(); opened[at] = true }.testTag("watch_shelf_more"), contentAlignment = Alignment.Center) { Icon(WatchSigns.Down, string(R.string.watch_more_videos), tint = White) } }
}
private const val SHELF_ROWS = 4

@Composable internal fun WatchPlaylistScreen(route: WatchRoute.Playlist, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val here = model.onPhone(route.id); val context = LocalContext.current; var part by rememberSaveable { mutableStateOf<Boolean?>(null) }; var sought by rememberSaveable { mutableStateOf<String?>(null) }
    var order by remember(route.id) { mutableStateOf(ListOrder.kept(context, route.id)) }; var ordering by remember { mutableStateOf(false) }; var asked by remember { mutableStateOf<String?>(null) }
    val feed = remember(model, route.id) { model.feed("playlist:${route.id}") { token -> if (here) Result.success(WatchPage()) else if (token == null) model.catalog.playlist(route.id) else model.catalog.more(token) } }
    LaunchedEffect(feed) { feed.start() }
    val list = rememberLazyListState(); LoadsMore(list, feed); val own = if (here) model.kept(null as List<ListRow>?) { rows(model.owner, route.id) } else null; val about = if (here) model.kept(null as Pair<String, String>?) { listAbout(model.owner, route.id) } else null
    val rows = if (here) own.orEmpty() else feed.page?.videos.orEmpty().filter { model.mine.saved["${route.id}|${it.id}"] != false && (route.id != LIKED_LIST || model.mine.ratings[it.id].let { r -> r == null || r == Rating.Up }) }.map { ListRow(it) }
    val videos = remember(rows, order) { order.of(rows).map { it.video } }
    val name = (if (here) about?.first.orEmpty() else feed.page?.name.orEmpty()).ifBlank { route.title }; val facts = feed.page?.own; val sorts = facts?.sorts.orEmpty().takeIf { model.changes(route.id, facts) }.orEmpty()
    // Searched, or sorted by Riff, a long list has to be there as a whole.
    val whole = !sought.isNullOrBlank() || order != ListOrder.Own; LaunchedEffect(whole, feed.page, feed.loading) { if (whole && !feed.loading && feed.page?.next != null) feed.more() }
    val plain = route.id == LIKED_LIST || route.id == LATER; val gone by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 } }; val shown = (if (part == null) videos else videos.filter { (it.short || it.seconds in 1..SHORT_MS / 1000) == part }).having(sought.orEmpty())
    UnderBars(list, padding, WatchLook.bar + if (sought != null) WatchLook.touch + WatchLook.gap else RiffShell.none, stays = true, bars = { WatchTop(if (gone || sought != null) name else "", "watch_playlist_top", nav::back) {
            WatchRound(if (sought == null) WatchSigns.Seek else WatchSigns.Close, string(if (sought == null) R.string.watch_find_in_list else R.string.watch_find_in_list_close), "watch_playlist_search") { sought = if (sought == null) "" else null }
            if (model.changes(route.id, facts)) WatchRound(WatchSigns.Pencil, string(R.string.watch_edit_list), "watch_playlist_edit") { nav.open(WatchRoute.More(WatchPageKind.EditList, route.id, name)) } }
        sought?.let { words -> FindField(words) { sought = it } } }) { under -> WatchRefresh(feed.loading, { if (!here) feed.start(again = true) }, under) { LazyColumn(Modifier.fillMaxSize().testTag("watch_playlist_page"), list, under) {
        if (sought == null) item("head") { ListHead(name, about?.second?.takeIf { it.isNotBlank() }?.let { WatchListHead("", null, emptyList(), it) } ?: feed.page?.head, videos, nav, feed.page?.next != null, plain, route.id) { all -> model.playLine(all, all.first(), name) } }
        if (sought == null && route.id == LIKED_LIST && videos.isNotEmpty()) item("kinds") { WatchChips(listOf(null, false, true), part, "watch_playlist_kind", { string(if (it == null) R.string.all else if (it) R.string.watch_shorts else R.string.watch_only_videos) }) { part = it } }
        if (if (here) own == null else watchFirst(feed, small = true)) return@LazyColumn
        if (videos.isEmpty()) { item("empty") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
        if (sought == null && videos.size > 1) item("order") { Box(Modifier.padding(horizontal = WatchLook.edge)) { WatchChip(asked ?: sorts.firstOrNull { it.chosen }?.title?.takeIf { order == ListOrder.Own } ?: string(order.label), false, "watch_playlist_order", arrow = true) { ordering = true } } }
        if (shown.isEmpty() && (feed.page?.next == null || !whole)) item("none") { ContentEmpty(string(if (sought.isNullOrBlank()) R.string.watch_nothing else R.string.watch_find_in_list_none), Modifier.padding(horizontal = WatchLook.edge)) }
        items(shown, { it.key }) { Box(arrives()) { WatchRow(it, { chosen -> model.playLine(shown, chosen, name) }, onMenu) } }; watchTail(feed)
    } } }
    if (ordering) WatchPanel({ ordering = false }) { fun pick(to: ListOrder) { ordering = false; order = to; ListOrder.keep(context, route.id, to) }
        Text(string(R.string.watch_sort_title), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgePadV))
        Text(string(if (sorts.isEmpty()) R.string.watch_sort_here else R.string.watch_sort_kept), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
        if (sorts.isEmpty()) ListOrder.offered(here).forEach { one -> WatchChoiceRow(string(one.label), one == order, "watch_sort:${one.name}") { pick(one) } }
        else sorts.forEachIndexed { at, one -> WatchChoiceRow(one.title, order == ListOrder.Own && one.title == (asked ?: sorts.firstOrNull { it.chosen }?.title), "watch_sort_site:$at") { pick(ListOrder.Own); if (!one.chosen) { asked = one.title; model.sortList(route.id, one) { took -> asked = null; if (took) feed.start(again = true) } } } }
        Box(Modifier.size(WatchLook.gap)) }
}
/** What is looked for in the list below. */
@Composable private fun FindField(words: String, onWords: (String) -> Unit) { val name = string(R.string.watch_find_in_list); val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { if (words.isEmpty()) focus.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.pill).height(WatchLook.touch).padding(horizontal = WatchLook.edge), Arrangement.spacedBy(WatchLook.edge), Alignment.CenterVertically) { Icon(WatchSigns.Seek, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.menuIcon))
        BasicTextField(words, onWords, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = name }.testTag("watch_playlist_field"), textStyle = WatchLook.name.copy(color = White, fontWeight = FontWeight.Normal), cursorBrush = SolidColor(WatchLook.accent), singleLine = true) { field -> Box(Modifier.heightIn(min = WatchLook.touch), contentAlignment = Alignment.CenterStart) { if (words.isEmpty()) Text(name, color = WatchLook.dim, style = WatchLook.name, fontWeight = FontWeight.Normal, maxLines = 1); field() } } } }

/** What a playlist is and who made it, and the ways to play it. [more] while the rest of it is still to come; [plain] for the two every account has, which show no picture. */
@Composable private fun ListHead(name: String, head: WatchListHead?, videos: List<WatchVideo>, nav: WatchNav, more: Boolean, plain: Boolean, id: String, onPlay: (List<WatchVideo>) -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.inset).padding(bottom = WatchLook.badgeEdge), Arrangement.spacedBy(WatchLook.headingTop), Alignment.CenterHorizontally) {
    var whole by remember { mutableStateOf(false) }; val context = LocalContext.current
    if (!plain) videos.firstOrNull()?.let { WatchStill(it.id, Modifier.fillMaxWidth().padding(bottom = WatchLook.badgeEdge).aspectRatio(WIDE).clip(RoundedCornerShape(WatchLook.rowCorner))) }
    Text(name, color = White, style = WatchLook.title, maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() }.testTag("watch_playlist_title"))
    if (!plain && !head?.by.isNullOrBlank()) Text(head!!.by, color = White, style = WatchLook.button, modifier = Modifier.then(head.channelId?.let { channel -> Modifier.nameToChannel(channel, head.by) } ?: Modifier).testTag("watch_playlist_by"))
    val facts = head?.facts.orEmpty().ifEmpty { if (videos.isEmpty() || more) emptyList() else listOf(quantity(R.plurals.watch_n_videos, videos.size)) }
    if (facts.isNotEmpty()) Text(facts.joinToString(" · "), color = WatchLook.dim, style = WatchLook.small, textAlign = TextAlign.Center)
    if (!head?.about.isNullOrBlank()) Text(head!!.about, color = WatchLook.dim, style = WatchLook.body, maxLines = if (whole) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null, onClickLabel = string(R.string.watch_read_more)) { whole = !whole })
    val playable = videos.filter { !it.upcoming }
    if (playable.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = WatchLook.gap), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
        if (playable.size > 1) Disc(WatchSigns.Shuffle, string(R.string.shuffle), "watch_playlist_shuffle") { uiHaptic(HapticCue.Play); onPlay(playable.shuffled()) }
        // What only its owner may see leads others nowhere.
        if (!plain && !id.startsWith(ON_PHONE)) Disc(WatchSigns.Share, string(R.string.share), "watch_playlist_share") { uiHaptic(); context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "$name\nhttps://www.youtube.com/playlist?list=${id.removePrefix("VL")}"), string(R.string.share))) }
        Spacer(Modifier.weight(1f)); Disc(WatchSigns.Play, string(R.string.play_all), "watch_playlist_play", WatchLook.bigPlay, light = true) { uiHaptic(HapticCue.Play); onPlay(playable) } }
}
@Composable private fun Disc(icon: ImageVector, label: String, tag: String, size: Dp = WatchLook.touch, light: Boolean = false, onClick: () -> Unit) = Box(Modifier.size(size).clip(CircleShape).background(if (light) WatchLook.chosen else WatchLook.pill).clickable(role = Role.Button, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, label, tint = if (light) WatchLook.onChosen else White, modifier = Modifier.size(if (light) WatchLook.bigPlayIcon else WatchLook.menuIcon)) }

/** What was watched in Riff on this phone, newest first and by day. */
@Composable internal fun WatchHistoryScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val withShorts = model.choices.shortsIn(WatchIn.History); val places = model.kept(null as List<WatchPlace>?) { places(model.owner) }?.filter { withShorts || it.lengthMs == 0L || it.lengthMs > SHORT_MS }; var asking by remember { mutableStateOf(false) }; var sought by rememberSaveable { mutableStateOf<String?>(null) }
    val zone = remember { java.time.ZoneId.systemDefault() }; val today = java.time.LocalDate.now(zone); val list = rememberLazyListState(); val gone by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 } }; var part by rememberSaveable { mutableStateOf<Boolean?>(null) }
    fun WatchPlace.brief() = lengthMs in 1..SHORT_MS
    UnderBars(list, padding, stays = true, bars = { WatchTop(if (gone) string(R.string.history) else "", "watch_history_title", nav::back) { if (!places.isNullOrEmpty()) WatchRound(WatchSigns.Bin, string(R.string.watch_clear_history), "watch_history_clear") { asking = true } } }) { under -> LazyColumn(Modifier.fillMaxSize().testTag("watch_history"), list, under) {
        item("name") { Text(string(R.string.history), color = White, style = WatchLook.title, modifier = Modifier.padding(horizontal = WatchLook.inset, vertical = WatchLook.gap).semantics { heading() }) }
        if (places == null) return@LazyColumn
        if (places.isEmpty()) { item("empty") { ContentEmpty(string(R.string.watch_history_empty), Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
        item("find") { val name = string(R.string.watch_find_history); val words = sought.orEmpty()
            Row(Modifier.fillMaxWidth().padding(bottom = WatchLook.inset).heightIn(min = WatchLook.touch).background(WatchLook.pill).padding(horizontal = WatchLook.inset), Arrangement.spacedBy(WatchLook.inset), Alignment.CenterVertically) { Icon(WatchSigns.Seek, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.menuIcon))
                BasicTextField(words, { sought = it }, Modifier.weight(1f).semantics { contentDescription = name }.testTag("watch_history_field"), textStyle = WatchLook.name.copy(color = White, fontWeight = FontWeight.Normal), cursorBrush = SolidColor(WatchLook.accent), singleLine = true) { field -> Box(Modifier.heightIn(min = WatchLook.touch), contentAlignment = Alignment.CenterStart) { if (words.isEmpty()) Text(name, color = WatchLook.dim, style = WatchLook.name, fontWeight = FontWeight.Normal, maxLines = 1); field() } } } }
        if (withShorts && places.any { it.brief() }) item("kinds") { WatchChips(listOf(null, false, true), part, "watch_history_kind", { string(if (it == null) R.string.all else if (it) R.string.watch_shorts else R.string.watch_only_videos) }) { part = it } }
        val fits = sought.orEmpty().trim().split(' ').filter { it.isNotBlank() }.let { words -> places.filter { one -> (part == null || one.brief() == part) && words.all { one.video.title.contains(it, ignoreCase = true) || one.video.channel.contains(it, ignoreCase = true) } } }
        if (fits.isEmpty()) item("none") { ContentEmpty(string(R.string.watch_history_none), Modifier.padding(horizontal = WatchLook.edge)) }
        fits.groupBy { java.time.Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }.forEach { (day, those) -> item("day:$day") { Box(arrives()) { WatchHeading(dayName(day, today), "watch_history_day") } }
            // The day's Shorts lie beside each other, over its videos.
            val brief = those.filter { it.brief() }; if (brief.isNotEmpty()) item("shorts:$day") { LazyRow(Modifier.padding(bottom = WatchLook.gap), contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { items(brief, { it.video.key }) { one -> WatchShortCard(WatchShort(one.video.id, one.video.title, channelId = one.video.channelId), Modifier.size(WatchLook.seenShortWide, WatchLook.seenShortHigh), onMenu, onOpen = nav::openShort) } } }
            items(those.filter { !it.brief() }, { it.video.key }) { Box(arrives()) { WatchRow(it.video, model::play, onMenu, kind = RowKind.Seen) } } }
    } }
    if (asking) WatchPanel({ asking = false }) { Text(string(R.string.watch_clear_history_ask), color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap))
        WatchMenuRow(WatchSigns.Bin, string(R.string.watch_clear_history), "watch_history_clear_yes") { asking = false; model.change { clear(model.owner) } }; Box(Modifier.padding(WatchLook.gap)) }
}

/** Today, Yesterday, the day of the week for a week, and after that the date. */
internal fun dayName(day: java.time.LocalDate, today: java.time.LocalDate): String = when (val ago = java.time.temporal.ChronoUnit.DAYS.between(day, today)) {
    in Long.MIN_VALUE..0L -> string(R.string.watch_day_today); 1L -> string(R.string.watch_day_yesterday)
    else -> { val here = java.util.Locale.getDefault(); if (ago < 7) day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, here) else day.format(java.time.format.DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(here, if (day.year == today.year) "MMMMd" else "MMMMdy"), here)) }
}

/** Every playlist of the user on the field Listen has for covers: dragged any way, the middle one named below. */
@Composable internal fun WatchPlaylistWall(model: WatchModel, nav: WatchNav, padding: PaddingValues) {
    val own = ownPlaylists(model); LaunchedEffect(own) { own.start() }; val later = string(R.string.watch_later); val liked = string(R.string.watch_liked)
    val found = own.page?.items.orEmpty().filterIsInstance<WatchPlaylist>(); val lists = remember(found) { if (found.isEmpty()) emptyList() else listOf("WL" to later, "LL" to liked).map { (id, name) -> found.firstOrNull { it.id == id } ?: WatchPlaylist(id, name) } + found.filter { it.id !in setOf("WL", "LL") } }
    val cards = remember(lists) { lists.map { ProviderHomeCard(it.title, it.count, it.picture, browseId = it.id, kind = CatalogKind.Playlist) } }
    val drift = rememberDriftState(own); val near by remember(drift, own) { derivedStateOf { cards.isNotEmpty() && DriftLayout.nearEdge(drift.places, drift.at) } }
    LaunchedEffect(near, own.page) { if (near) own.more() }
    val bottom = padding.calculateBottomPadding(); val top = padding.calculateTopPadding() + WatchLook.bar
    fun open(i: Int) { lists.getOrNull(i)?.let { nav.open(WatchRoute.Playlist(it.id, it.title)) } }
    WatchGround { Box(Modifier.fillMaxSize().testTag("watch_playlist_wall")) {
        if (cards.isNotEmpty()) DriftField(drift, cards, Modifier.fillMaxSize(), top = top, bottom = bottom + RiffPosters.caption, describe = { i -> lists.getOrNull(i)?.let { listOf(it.title, it.count).filter(String::isNotBlank).joinToString() }.orEmpty() }, onTap = ::open)
        LazyColumn(Modifier.fillMaxWidth().then(if (cards.isEmpty()) Modifier.fillMaxSize() else Modifier), contentPadding = PaddingValues(top = top), userScrollEnabled = cards.isEmpty()) {
            if (cards.isEmpty() && !watchFirst(own, small = true)) item("empty") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }
        }
        Box(Modifier.background(WatchLook.ground).padding(top = padding.calculateTopPadding())) { WatchTop(string(R.string.playlists), "watch_wall_title", nav::back) }
        lists.getOrNull(drift.middle)?.let { one -> Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = bottom + WatchLook.edge), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(one.title, color = White, style = WatchLook.heading, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("watch_wall_name")); Text(one.count.ifBlank { string(R.string.watch_playlist) }, color = WatchLook.dim, style = WatchLook.small)
            Box(Modifier.padding(top = WatchLook.gap)) { PillAction(WatchSigns.Play, string(R.string.watch_open_playlist), "watch_wall_open", light = true) { open(drift.middle) } } } }
    } }
}
