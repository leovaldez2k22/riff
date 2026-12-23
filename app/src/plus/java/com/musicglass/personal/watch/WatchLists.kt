package com.musicglass.personal.watch

import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import com.musicglass.personal.CatalogKind
import com.musicglass.personal.DriftField
import com.musicglass.personal.DriftLayout
import com.musicglass.personal.ProviderHomeCard
import com.musicglass.personal.RiffPosters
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WatchLater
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.GlassSheet
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** A shelf of a channel or an account page: its name, then its things in the way that suits them. */
private fun LazyListScope.shelf(at: Int, shelf: WatchShelf, model: WatchModel, nav: WatchNav, onMenu: (WatchVideo) -> Unit) {
    val shorts = shelf.items.filterIsInstance<WatchShort>()
    if (shorts.size == shelf.items.size && shelf.title.isNotEmpty()) { item("shelf:$at") { WatchHeading(shelf.title, "watch_shelf")
        LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap), modifier = Modifier.padding(bottom = WatchLook.under)) { items(shorts, { it.key }) { WatchShortCard(it, onOpen = nav::openShort) } } }; return }
    if (shelf.title.isNotEmpty() && shelf.items.all { it is WatchVideo } && shelf.items.size > 1) { item("shelf:$at") { WatchHeading(shelf.title, "watch_shelf")
        LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), modifier = Modifier.padding(bottom = WatchLook.under)) { items(shelf.items.filterIsInstance<WatchVideo>(), { it.key }) { WatchContinueCard(it, model::play, onMenu) } } }; return }
    if (shelf.title.isNotEmpty()) item("shelf:$at") { WatchHeading(shelf.title, "watch_shelf") }
    items(shelf.items, { it.key }, { it::class }) { Box(arrives()) { WatchAny(it, model, nav, onMenu) } }
}

/** A channel: who it is, then its own tabs. */
@Composable internal fun WatchChannelScreen(route: WatchRoute.Channel, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    var tab by rememberSaveable { mutableStateOf<String?>(null) }
    var front by remember(route.id) { mutableStateOf<WatchChannelPage?>(null) }; var failed by remember(route.id) { mutableStateOf<Throwable?>(null) }; var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(route.id, tries) { failed = null; if (front == null) model.catalog.channel(route.id).onSuccess { front = it }.onFailure { failed = it } }
    val page = front; val shorts = model.choices.shortsIn(WatchIn.Channel); val tabs = page?.tabs.orEmpty().filter { it.params != null && it.title.isNotBlank() && (shorts || it.title != SHORTS) }
    val chosen = tabs.firstOrNull { it.title == tab } ?: tabs.firstOrNull { it.title == VIDEOS && model.choices.on(WatchSwitch.ChannelVideos) } ?: tabs.firstOrNull { it.selected } ?: tabs.firstOrNull()
    val feed = remember(page, chosen) { if (page == null) null else model.feed("channel:${route.id}:${chosen?.params}") { token -> if (token != null) model.catalog.more(token) else if (chosen == null || chosen.selected) Result.success(page.page) else model.catalog.channel(route.id, chosen.params).map { it.page } } }
    LaunchedEffect(feed) { feed?.start() }
    val list = rememberLazyListState(); feed?.let { LoadsMore(list, it) }
    WatchGround(page?.channel?.avatar) { LazyColumn(Modifier.fillMaxSize().testTag("watch_channel_page"), list, padding) {
        item("top") { WatchTop("", "watch_channel_top", nav::back) }
        page?.banner?.let { banner -> item("banner") { AsyncImage(banner, null, Modifier.fillMaxWidth().aspectRatio(BANNER).background(WatchLook.slot), contentScale = ContentScale.Crop) } }
        item("who") { val channel = page?.channel ?: WatchChannel(route.id, route.name)
            Row(Modifier.fillMaxWidth().padding(WatchLook.edge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.chipEdge)) {
                WatchFace(channel.avatar, channel.name, WatchLook.channelFace)
                Column(Modifier.weight(1f)) { Text(channel.name, color = White, style = WatchLook.heading, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("watch_channel_name"))
                    Text(listOf(channel.handle, channel.subscribers).filter { it.isNotBlank() }.joinToString(" · "), color = WatchLook.dim, style = WatchLook.small, maxLines = 2) }
                if (page != null) FollowButton(channel, model) } }
        if (failed != null) { item("failed") { ContentProblem(failed?.message, { tries++ }, Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
        if (tabs.size > 1 && chosen != null) item("tabs") { WatchChips(tabs, chosen, "watch_channel_tab", { it.title }) { tab = it.title } }
        if (feed == null) { item("waiting") { WatchWaiting(2) }; return@LazyColumn }
        if (watchFirst(feed)) return@LazyColumn
        val shelves = feed.page?.sifted(model.choices.sieve(WatchIn.Channel))?.shelves.orEmpty(); if (shelves.isEmpty()) item("empty") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }
        shelves.forEachIndexed { i, one -> shelf(i, one, model, nav, onMenu) }; watchTail(feed)
    } }
}
private const val BANNER = 6.2f; private const val VIDEOS = "Videos"; private const val SHORTS = "Shorts"

@Composable internal fun WatchPlaylistScreen(route: WatchRoute.Playlist, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val here = !model.signedIn && (route.id == LATER || route.id.startsWith(ON_PHONE)); var sure by remember { mutableStateOf(false) }
    val feed = remember(model, route.id) { model.feed("playlist:${route.id}") { token -> if (here) Result.success(WatchPage()) else if (token == null) model.catalog.playlist(route.id) else model.catalog.more(token) } }
    LaunchedEffect(feed) { feed.start() }
    val list = rememberLazyListState(); LoadsMore(list, feed); val own = if (here) model.kept(null as List<WatchVideo>?) { inList(model.owner, route.id) } else null
    val videos = if (here) own.orEmpty() else feed.page?.videos.orEmpty().filter { model.mine.saved["${route.id}|${it.id}"] != false && (route.id != "LL" || model.mine.ratings[it.id].let { r -> r == null || r == Rating.Up }) }
    if (sure) GlassSheet({ sure = false }) { Text(string(R.string.watch_delete_list_ask, route.title), color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap)); WatchMenuRow(Icons.Rounded.Close, string(R.string.watch_delete_list), "watch_delete_list_sure") { sure = false; nav.back(); model.change { dropList(model.owner, route.id) } }; Box(Modifier.padding(WatchLook.gap)) }
    WatchGround(videos.firstOrNull()?.let { watchPicture(it.id, large = false) }) { LazyColumn(Modifier.fillMaxSize().testTag("watch_playlist_page"), list, padding) {
        item("top") { WatchTop(feed.page?.name.orEmpty().ifBlank { route.title }, "watch_playlist_title", nav::back) { if (route.id.startsWith(ON_PHONE)) WatchRound(Icons.Rounded.Delete, string(R.string.watch_delete_list), "watch_delete_list") { sure = true } } }
        if (if (here) own == null else watchFirst(feed, small = true)) return@LazyColumn
        if (videos.isEmpty()) { item("empty") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
        item("play") { Box(Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap)) { PillAction(Icons.Rounded.PlayArrow, string(R.string.play), "watch_playlist_play", light = true) { model.playLine(videos, videos.first()) } } }
        items(videos, { it.key }) { Box(arrives()) { WatchRow(it, { chosen -> model.playLine(videos, chosen) }, onMenu) } }; watchTail(feed)
    } }
}

/** What was watched in Riff on this phone, newest first. */
@Composable internal fun WatchHistoryScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val withShorts = model.choices.shortsIn(WatchIn.History); val places = model.kept(null as List<WatchPlace>?) { places(model.owner) }?.filter { withShorts || it.lengthMs == 0L || it.lengthMs > SHORT_MS }; var asking by remember { mutableStateOf(false) }
    WatchGround(null) { LazyColumn(Modifier.fillMaxSize().testTag("watch_history"), contentPadding = padding) {
        item("top") { WatchTop(string(R.string.history), "watch_history_title", nav::back) { if (!places.isNullOrEmpty()) WatchRound(Icons.Rounded.DeleteSweep, string(R.string.watch_clear_history), "watch_history_clear") { asking = true } } }
        if (places == null) return@LazyColumn
        if (places.isEmpty()) item("empty") { ContentEmpty(string(R.string.watch_history_empty), Modifier.padding(horizontal = WatchLook.edge)) }
        items(places, { it.video.key }) { Box(arrives()) { WatchRow(it.video, model::play, onMenu) } }
    } }
    if (asking) GlassSheet({ asking = false }) { Text(string(R.string.watch_clear_history_ask), color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap))
        WatchMenuRow(Icons.Rounded.DeleteSweep, string(R.string.watch_clear_history), "watch_history_clear_yes") { asking = false; model.change { clear(model.owner) } }; Box(Modifier.padding(WatchLook.gap)) }
}

private enum class SubsOnly(val label: Int) { All(R.string.all), Today(R.string.watch_day_today), Unseen(R.string.watch_subs_unseen), Live(R.string.watch_live) }

/** The channels at the top; one tapped shows its videos here, and tapped again everyone's come back. */
@Composable internal fun WatchSubsScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val local = model.kept(null as List<WatchChannel>?) { followed(model.owner) }; var one by rememberSaveable { mutableStateOf<String?>(null) }; var only by rememberSaveable { mutableStateOf(SubsOnly.All) }; val seen = LocalWatchPlaces.current
    val theirs = remember(model) { model.feed("channels") { token -> if (token == null) model.catalog.list(WatchList.Channels) else model.catalog.more(token) } }
    if (model.signedIn) LaunchedEffect(theirs) { theirs.start() }
    val channels = if (model.signedIn) theirs.page?.items.orEmpty().filterIsInstance<WatchChannel>() else local.orEmpty()
    val everyone = remember(model, if (model.signedIn) null else local?.map { it.id }) { model.feed("subs:" + if (model.signedIn) "" else local.orEmpty().joinToString(",") { it.id }) { token -> if (model.signedIn) model.catalog.list(WatchList.Subscriptions, token) else newest(model, local.orEmpty()) } }
    val feed = one?.let { id -> remember(model, id) { model.feed("sub:$id") { token -> if (token != null) model.catalog.more(token) else ofChannel(model, id) } } } ?: everyone
    LaunchedEffect(feed, local == null) { if (model.signedIn || !local.isNullOrEmpty()) feed.start() }
    val list = rememberLazyListState(); LoadsMore(list, feed); TapAgain(nav, list) { feed.start(again = true) }
    val hidden = model.kept(emptySet()) { hidden(model.owner) }
    WatchGround(channels.firstOrNull()?.avatar) { LazyColumn(Modifier.fillMaxSize().testTag("watch_subs"), list, padding) {
        item("top") { WatchTop(string(R.string.watch_subscriptions), "watch_subs_title") }
        if (!model.signedIn && local != null && local.isEmpty()) { item("empty") { ContentEmpty(string(R.string.watch_subs_empty), Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
        if (channels.isNotEmpty()) item("faces") { LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.badgeRise), modifier = Modifier.padding(bottom = WatchLook.badgeEdge)) { items(channels, { it.key }) { channel ->
            val on = one == channel.id
            Column(Modifier.width(WatchLook.faceSlot).clip(RoundedCornerShape(WatchLook.rowCorner)).clickable(role = Role.Button) { uiHaptic(); one = if (on) null else channel.id }.padding(vertical = WatchLook.headingTop).testTag("watch_sub:${channel.id}"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) {
                WatchFace(channel.avatar, channel.name, WatchLook.face, if (on) Modifier.background(WatchLook.accent, CircleShape).padding(WatchLook.line) else Modifier)
                Text(channel.name, color = if (one == null || on) White else WatchLook.dim, style = WatchLook.tab, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) } } } }
        channels.firstOrNull { it.id == one }?.let { channel -> item("open") { Box(Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.badgeEdge)) { PillAction(Icons.Rounded.Subscriptions, string(R.string.watch_open_channel), "watch_sub_open") { nav.open(WatchRoute.Channel(channel.id, channel.name)) } } } }
        item("only") { WatchChips(SubsOnly.entries, only, "watch_subs_only", { string(it.label) }) { only = it } }
        if (watchFirst(feed)) return@LazyColumn
        val shown = feed.page?.without(hidden)?.sifted(model.choices.sieve(WatchIn.Subs)); val shorts = shown?.items.orEmpty().filterIsInstance<WatchShort>()
        if (shorts.isNotEmpty() && only == SubsOnly.All) item("shorts") { WatchHeading(string(R.string.watch_shorts), "watch_subs_shorts")
            LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap), modifier = Modifier.padding(bottom = WatchLook.under)) { items(shorts, { it.key }) { WatchShortCard(it, onOpen = nav::openShort) } } }
        val kept = shown?.videos.orEmpty().filter { when (only) { SubsOnly.All -> true; SubsOnly.Today -> dayOf(it) == WatchDay.Today; SubsOnly.Unseen -> (seen[it.id] ?: it.watched) == 0; SubsOnly.Live -> it.live } }
        if (kept.isEmpty() && only != SubsOnly.All) item("none") { ContentEmpty(string(R.string.watch_subs_none), Modifier.padding(horizontal = WatchLook.edge)) }
        // YouTube's own order stays; a heading stands where a new day begins.
        var last: WatchDay? = null; kept.forEach { video -> val day = dayOf(video)
            if (last == null || day > last!!) { last = day; item("day:${day.name}") { WatchHeading(string(day.label), "watch_day:${day.name}") } }
            item(video.key, "card") { Box(arrives()) { WatchCard(video, { nav.show(it, model) }, onMenu, { v -> v.openChannel(nav) }) } } }
        watchTail(feed)
    } }
}
/** A channel's Videos tab is newest first; one without it is shown as it opens. */
private suspend fun ofChannel(model: WatchModel, id: String): Result<WatchPage> = model.catalog.channel(id, VIDEOS_TAB).map { it.page }
private const val VIDEOS_TAB = "EgZ2aWRlb3PyBgQKAjoA"
/** Signed out there is no list of everyone's newest, so each channel is asked, and their videos are put in order of age. */
private suspend fun newest(model: WatchModel, channels: List<WatchChannel>): Result<WatchPage> = coroutineScope {
    val answers = channels.takeLast(MOST_ASKED).map { async { ofChannel(model, it.id) } }.awaitAll()
    if (answers.isNotEmpty() && answers.all { it.isFailure }) Result.failure(answers.first().exceptionOrNull()!!)
    else Result.success(WatchPage(listOf(WatchShelf("", answers.flatMap { it.getOrNull()?.videos.orEmpty().take(EACH) }.sortedBy { ageOf(it.age) }))))
}
private const val MOST_ASKED = 24; private const val EACH = 8
private val AGE = Regex("(\\d+)\\s+(second|minute|hour|day|week|month|year)")
/** "3 weeks ago" in minutes, near enough to order by. What cannot be read, such as a premiere, comes first. */
internal fun ageOf(text: String): Long = AGE.find(text.lowercase())?.destructured?.let { (n, unit) -> n.toLong() * when (unit) { "second" -> 0; "minute" -> 1; "hour" -> 60; "day" -> 1_440; "week" -> 10_080; "month" -> 43_800; else -> 525_600 } } ?: 0L

/** The user's own corner of Watch. Watch later, Liked and playlists belong to the account, so they show signed in. */
@Composable internal fun WatchYouScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues, onListen: () -> Unit, onMenu: (WatchVideo) -> Unit) {
    val places = model.kept(emptyList()) { places(model.owner, RECENT) }; val profile = model.provider.accountProfile.takeIf { model.signedIn }
    val own = ownPlaylists(model); if (model.signedIn) LaunchedEffect(own) { own.start() }
    var topics by remember { mutableStateOf(false) }; val phone = model.kept(emptyList()) { if (model.signedIn) emptyList() else lists(model.owner) }
    val context = androidx.compose.ui.platform.LocalContext.current; val server = remember(context) { com.musicglass.personal.jellyfin.JellyfinAccounts.get(context) }.active?.takeIf { it.token != null }
    WatchGround(profile?.artworkUrl) { LazyColumn(Modifier.fillMaxSize().testTag("watch_you"), contentPadding = padding) {
        item("top") { WatchTop(string(R.string.watch_you), "watch_you_title") { WatchToListen("watch_you_listen", onListen) } }
        item("who") { Row(Modifier.fillMaxWidth().padding(WatchLook.edge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.chipEdge)) { WatchFace(profile?.artworkUrl, profile?.name ?: "R", WatchLook.channelFace)
            Column(Modifier.weight(1f)) { Text(profile?.name ?: string(R.string.watch_signed_out), color = White, style = WatchLook.heading); if (profile == null) Text(string(R.string.watch_signed_out_body), color = WatchLook.dim, style = WatchLook.small)
            if (model.choices.on(WatchSwitch.Private)) Text(string(R.string.watch_private_on), color = WatchLook.accent, style = WatchLook.small, modifier = Modifier.testTag("watch_private_on")) } } }
        if (places.isNotEmpty()) item("recent") { WatchHeading(string(R.string.history), "watch_you_history") { nav.open(WatchRoute.History) }
            LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), modifier = Modifier.padding(bottom = WatchLook.badgeEdge)) { items(places, { it.video.key }) { WatchContinueCard(it.video, model::play, onMenu) } } }
        item("history") { Way(Icons.Rounded.History, string(R.string.history), "watch_open_history") { nav.open(WatchRoute.History) } }
        item("kept") { Way(Icons.Rounded.Download, string(R.string.watch_downloads), "watch_open_kept") { nav.open(WatchRoute.Server("kept")) } }
        if (model.signedIn) { item("later") { Way(Icons.Rounded.WatchLater, string(R.string.watch_later), "watch_open_later") { nav.open(WatchRoute.Playlist("WL", string(R.string.watch_later))) } }
            item("liked") { Way(Icons.Rounded.ThumbUp, string(R.string.watch_liked), "watch_open_liked") { nav.open(WatchRoute.Playlist("LL", string(R.string.watch_liked))) } }
            val lists = own.lists()
            if (lists.isNotEmpty()) { item("lists") { WatchHeading(string(R.string.playlists), "watch_you_playlists") { nav.open(WatchRoute.Playlists) } }; items(lists.take(ON_YOU), { it.key }) { WatchPlaylistRow(it) { p -> nav.open(WatchRoute.Playlist(p.id, p.title)) } } }
        } else { item("later") { Way(Icons.Rounded.WatchLater, string(R.string.watch_later), "watch_open_later") { nav.open(WatchRoute.Playlist(LATER, string(R.string.watch_later))) } }
            if (phone.isNotEmpty()) { item("lists") { WatchHeading(string(R.string.playlists), "watch_you_playlists") }; items(phone, { it.key }) { WatchPlaylistRow(it) { p -> nav.open(WatchRoute.Playlist(p.id, p.title)) } } } }
        if (!model.signedIn) item("topics") { Way(Icons.Rounded.Tune, string(R.string.watch_change_topics), "watch_open_topics") { topics = true } }
        if (server != null) item("server") { Way(Icons.Rounded.Dns, server.server.name, "watch_open_server") { nav.open(WatchRoute.Server()) } }
        item("settings") { Way(Icons.Rounded.Settings, string(R.string.settings), "watch_open_settings") { nav.open(WatchRoute.Settings()) } }
    } }
    if (topics) GlassSheet({ topics = false }) { TopicChoice(model) { topics = false } }
}
private const val RECENT = 12
/** The rest is behind "See all". */
private const val ON_YOU = 6
@Composable private fun ownPlaylists(model: WatchModel) = remember(model) { model.feed("playlists") { token -> model.catalog.list(WatchList.Playlists, token) } }
/** Watch later and Liked have ways of their own. */
private fun WatchFeed.lists() = page?.items.orEmpty().filterIsInstance<WatchPlaylist>().filter { it.id !in setOf("WL", "LL") }

/** Every playlist of the user on the field Listen has for covers: dragged any way, the middle one named below. */
@Composable internal fun WatchPlaylistWall(model: WatchModel, nav: WatchNav, padding: PaddingValues) {
    val own = ownPlaylists(model); LaunchedEffect(own) { own.start() }; val later = string(R.string.watch_later); val liked = string(R.string.watch_liked)
    val found = own.page?.items.orEmpty().filterIsInstance<WatchPlaylist>(); val lists = remember(found) { if (found.isEmpty()) emptyList() else listOf("WL" to later, "LL" to liked).map { (id, name) -> found.firstOrNull { it.id == id } ?: WatchPlaylist(id, name) } + found.filter { it.id !in setOf("WL", "LL") } }
    val cards = remember(lists) { lists.map { ProviderHomeCard(it.title, it.count, it.picture, browseId = it.id, kind = CatalogKind.Playlist) } }
    val drift = rememberDriftState(own); val near by remember(drift, own) { derivedStateOf { cards.isNotEmpty() && DriftLayout.nearEdge(drift.places, drift.at) } }
    LaunchedEffect(near, own.page) { if (near) own.more() }
    val bottom = padding.calculateBottomPadding(); val top = padding.calculateTopPadding() + WatchLook.title.lineHeight.value.dp * 2
    fun open(i: Int) { lists.getOrNull(i)?.let { nav.open(WatchRoute.Playlist(it.id, it.title)) } }
    WatchGround(lists.getOrNull(drift.middle)?.picture) { Box(Modifier.fillMaxSize().testTag("watch_playlist_wall")) {
        if (cards.isNotEmpty()) DriftField(drift, cards, Modifier.fillMaxSize(), top = top, bottom = bottom + RiffPosters.caption, describe = { i -> lists.getOrNull(i)?.let { listOf(it.title, it.count).filter(String::isNotBlank).joinToString() }.orEmpty() }, onTap = ::open)
        LazyColumn(Modifier.fillMaxWidth().then(if (cards.isEmpty()) Modifier.fillMaxSize() else Modifier), contentPadding = PaddingValues(top = padding.calculateTopPadding()), userScrollEnabled = cards.isEmpty()) {
            item("top") { WatchTop(string(R.string.playlists), "watch_wall_title", nav::back) }
            if (cards.isEmpty() && !watchFirst(own, small = true)) item("empty") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }
        }
        lists.getOrNull(drift.middle)?.let { one -> Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = bottom + WatchLook.edge), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(one.title, color = White, style = WatchLook.heading, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("watch_wall_name")); Text(one.count.ifBlank { string(R.string.watch_playlist) }, color = WatchLook.dim, style = WatchLook.small)
            Box(Modifier.padding(top = WatchLook.gap)) { PillAction(Icons.Rounded.PlayArrow, string(R.string.watch_open_playlist), "watch_wall_open", light = true) { open(drift.middle) } } } }
    } }
}
@Composable private fun Way(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.menuRow).clickable(role = Role.Button) { uiHaptic(); onClick() }.padding(horizontal = WatchLook.edge).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.edge)) {
    Icon(icon, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.menuIcon)); Text(label, color = White, style = WatchLook.name, modifier = Modifier.weight(1f)); Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = WatchLook.dim) }
