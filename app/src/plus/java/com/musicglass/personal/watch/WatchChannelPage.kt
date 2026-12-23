package com.musicglass.personal.watch

import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.ThumbUp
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.GlassRole
import com.musicglass.personal.GlassSheet
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic

/** A channel: who it is, then its own tabs, each in the order the user picks. */
@Composable internal fun WatchChannelScreen(route: WatchRoute.Channel, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    var tab by rememberSaveable { mutableStateOf<String?>(null) }; var about by remember { mutableStateOf(false) }
    var front by remember(route.id) { mutableStateOf<WatchChannelPage?>(null) }; var failed by remember(route.id) { mutableStateOf<Throwable?>(null) }; var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(route.id, tries) { failed = null; if (front == null) model.catalog.channel(route.id).onSuccess { front = it }.onFailure { failed = it } }
    val page = front; val shorts = model.choices.shortsIn(WatchIn.Channel); val tabs = page?.tabs.orEmpty().filter { it.params != null && it.title.isNotBlank() && (shorts || it.title != SHORTS) }
    val chosen = tabs.firstOrNull { it.title == tab } ?: tabs.firstOrNull { it.title == VIDEOS && model.choices.on(WatchSwitch.ChannelVideos) } ?: tabs.firstOrNull { it.selected } ?: tabs.firstOrNull()
    val first = remember(page, chosen) { if (page == null) null else model.feed("channel:${route.id}:${chosen?.params}") { token -> if (token != null) model.catalog.more(token).map { it.by(page.channel) } else if (chosen == null || chosen.selected) Result.success(page.page) else model.catalog.channel(route.id, chosen.params).map { it.page } } }
    // The orders come with the tab as it opens; what one of them brings no longer names them.
    var order by rememberSaveable(chosen?.title) { mutableStateOf<String?>(null) }; val orders = first?.page?.topics.orEmpty(); val ordered = orders.firstOrNull { it.title == order } ?: orders.firstOrNull { it.selected }
    val feed = if (page == null || ordered == null || ordered.selected) first else remember(page, chosen, ordered) { model.feed("channel:${route.id}:${chosen?.params}:${ordered.title}") { token -> model.catalog.more(token ?: ordered.token!!).map { it.by(page.channel) } } }
    LaunchedEffect(first) { first?.start() }; LaunchedEffect(feed) { feed?.start() }
    val list = rememberLazyListState(); feed?.let { LoadsMore(list, it) }
    CompositionLocalProvider(LocalOwnPage provides true) { WatchGround(page?.channel?.avatar) { LazyColumn(Modifier.fillMaxSize().testTag("watch_channel_page"), list, padding) {
        item("top") { WatchTop("", "watch_channel_top", nav::back) }
        page?.banner?.let { banner -> item("banner") { AsyncImage(banner, null, Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).aspectRatio(BANNER).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.slot), contentScale = ContentScale.Crop) } }
        item("who") { val channel = page?.channel ?: WatchChannel(route.id, route.name)
            Column(Modifier.fillMaxWidth().padding(WatchLook.edge), verticalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.chipEdge)) {
                    WatchFace(channel.avatar, channel.name, WatchLook.channelFace)
                    Column(Modifier.weight(1f)) { Text(channel.name, color = White, style = WatchLook.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }.testTag("watch_channel_name"))
                        if (channel.handle.isNotBlank()) Text(channel.handle, color = White, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(channel.subscribers, channel.videos).filter { it.isNotBlank() }.joinToString(" · "), color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = WatchLook.badgePadV)) } }
                if (page != null && (channel.about.isNotBlank() || page.more != null)) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(WatchLook.badgeCorner)).clickable(onClickLabel = string(R.string.watch_about_channel), role = Role.Button) { uiHaptic(); about = true }.testTag("watch_channel_about"), verticalAlignment = Alignment.Bottom) {
                    Text(channel.about.trim().lineSequence().filter { it.isNotBlank() }.joinToString(" ").ifBlank { string(R.string.watch_about_channel) }, color = WatchLook.dim, style = WatchLook.body, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)); Text("  " + string(R.string.watch_more), color = White, style = WatchLook.body) }
                if (page != null) FollowButton(channel, model) } }
        if (failed != null) { item("failed") { ContentProblem(failed?.message, { tries++ }, Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
        if (tabs.size > 1 && chosen != null) item("tabs") { WatchChips(tabs, chosen, "watch_channel_tab", { it.title }) { tab = it.title } }
        if (orders.size > 1 && ordered != null) item("orders") { WatchChips(orders, ordered, "watch_channel_order", { it.title }) { order = it.title } }
        if (feed == null) { item("waiting") { WatchWaiting(2) }; return@LazyColumn }
        if (watchFirst(feed)) return@LazyColumn
        val shelves = feed.page?.sifted(model.choices.sieve(WatchIn.Channel))?.shelves.orEmpty(); if (shelves.isEmpty()) item("empty") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }
        shelves.forEachIndexed { i, one -> shelf(i, one, model, nav, onMenu, of = route.id) }; watchTail(feed)
    } } }
    if (about && page != null) GlassSheet({ about = false }, full = true, tint = WatchLook.sheet) { ChannelAbout(page, model) }
}
private const val BANNER = 6.2f; private const val VIDEOS = "Videos"; private const val SHORTS = "Shorts"

/** What the channel tells of itself: its words, its links, and its numbers. */
@Composable private fun ChannelAbout(page: WatchChannelPage, model: WatchModel) {
    val context = LocalContext.current; var known by remember(page) { mutableStateOf<WatchAbout?>(null) }
    LaunchedEffect(page) { page.more?.let { token -> model.catalog.about(token).onSuccess { known = it } } }
    fun open(url: String) = openWritten(context, url, model.choices.on(WatchSwitch.Straight))
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = WatchLook.card).padding(bottom = WatchLook.under).testTag("watch_channel_about_sheet"), verticalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
        Text(page.channel.name, color = White, style = WatchLook.heading, modifier = Modifier.semantics { heading() })
        val text = known?.text?.ifBlank { null } ?: page.channel.about; if (text.isNotBlank()) SelectionContainer { Text(remember(text) { written(text, emptyList(), {}, ::open) }, color = White.copy(alpha = .9f), style = WatchLook.body) }
        known?.links?.forEach { (name, url) -> Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button) { uiHaptic(); open(url) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
            Icon(Icons.Rounded.Link, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.roundIcon)); Text(name, color = WatchLook.accent, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        (known?.facts ?: listOf(page.channel.subscribers, page.channel.videos)).filter { it.isNotBlank() }.forEach { Text(it, color = WatchLook.dim, style = WatchLook.body) }
    }
}

/** What a channel wrote, with its pictures, its poll or the video it speaks of. */
@Composable internal fun WatchPostCard(post: WatchPost, model: WatchModel, nav: WatchNav, onMenu: (WatchVideo) -> Unit) {
    val context = LocalContext.current; var whole by remember(post.id) { mutableStateOf(false) }; var cut by remember(post.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.headingTop).watchGlass(WatchLook.card, GlassRole.Card).padding(vertical = WatchLook.chipEdge).testTag("watch_post:${post.id}"), verticalArrangement = Arrangement.spacedBy(WatchLook.badgeRise)) {
        val inside = Modifier.padding(horizontal = WatchLook.chipEdge)
        Row(inside, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeRise)) { WatchFace(post.avatar, post.author, WatchLook.avatar)
            Column(Modifier.weight(1f)) { Text(post.author, color = White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(post.age, color = WatchLook.dim, style = WatchLook.small) } }
        if (post.text.isNotBlank()) Column(inside) {
            Text(remember(post) { written(post.text, post.links, {}) { openWritten(context, it, model.choices.on(WatchSwitch.Straight)) } }, color = White, style = WatchLook.body, maxLines = if (whole) Int.MAX_VALUE else POST_LINES, overflow = TextOverflow.Ellipsis, onTextLayout = { if (it.hasVisualOverflow) cut = true })
            if (cut && !whole) Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); whole = true }.testTag("watch_post_more"), contentAlignment = Alignment.CenterStart) { Text(string(R.string.watch_read_more), color = WatchLook.accent, style = WatchLook.button) } }
        if (post.pictures.isNotEmpty()) { val pages = rememberPagerState { post.pictures.size }
            Box { HorizontalPager(pages, Modifier.fillMaxWidth().aspectRatio(1f)) { AsyncImage(post.pictures[it], null, Modifier.fillMaxSize().background(WatchLook.slot), contentScale = ContentScale.Crop) }
                if (post.pictures.size > 1) Text("${pages.currentPage + 1}/${post.pictures.size}", color = White, style = WatchLook.length, modifier = Modifier.align(Alignment.TopEnd).padding(WatchLook.badgeRise).clip(CircleShape).background(WatchLook.badge).padding(horizontal = WatchLook.badgeRise, vertical = WatchLook.badgePadV)) } }
        // Voting belongs to YouTube; here the answers are only read.
        if (post.answers.isNotEmpty()) Column(inside, verticalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) { post.answers.forEach { Text(it, color = White, style = WatchLook.body, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.soft).padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.badgeRise)) }
            if (post.votes.isNotBlank()) Text(post.votes, color = WatchLook.dim, style = WatchLook.small) }
        when (val shown = post.shows) { is WatchVideo -> WatchRow(shown, { nav.show(it, model) }, onMenu); is WatchPlaylist -> WatchPlaylistRow(shown) { nav.open(WatchRoute.Playlist(it.id, it.title)) }; else -> Unit }
        if (post.likes.isNotBlank()) Row(inside, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) { Icon(Icons.Rounded.ThumbUp, string(R.string.watch_likes), tint = WatchLook.dim, modifier = Modifier.size(WatchLook.chipEdge)); Text(post.likes, color = WatchLook.dim, style = WatchLook.small) }
    }
}
private const val POST_LINES = 6
