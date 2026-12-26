package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.SessionState
import com.musicglass.personal.jellyfin.JellyfinAccounts
import com.musicglass.personal.keep.KeepState
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.launch
import com.metrolist.innertubex.InnerTubeHttpException
import com.musicglass.personal.SavedAccounts
import com.musicglass.personal.SignInAsk

/** How the library below stands. */
internal enum class LibraryOrder(val label: Int) { Recent(R.string.watch_you_recents), Up(R.string.watch_you_a_z), Down(R.string.watch_you_z_a) }
private const val RECENT = 12
private const val ONLY_KEPT = "kept"; private const val ONLY_LISTS = "lists"

/** The library's playlists: Liked first, the others as YouTube has them, latest first, or by name; Watch later keeps its place among them, or stands second. */
internal fun library(found: List<WatchPlaylist>, liked: WatchPlaylist, later: WatchPlaylist, order: LibraryOrder): List<WatchPlaylist> {
    fun named(own: WatchPlaylist) = found.firstOrNull { it.id == own.id }?.copy(title = own.title) ?: own
    val rest = found.filter { it.id != liked.id }.map { if (it.id == later.id) named(later) else it }; val all = listOf(named(liked)) + (if (rest.any { it.id == later.id }) emptyList() else listOf(later)) + rest
    return when (order) { LibraryOrder.Recent -> all; LibraryOrder.Up -> all.sortedBy { it.title.lowercase() }; LibraryOrder.Down -> all.sortedByDescending { it.title.lowercase() } }
}
@Composable internal fun ownPlaylists(model: WatchModel) = remember(model) { model.feed("playlists") { token -> model.catalog.list(WatchList.Playlists, token) } }

/** The user's own corner of Watch, laid out as YouTube's own You page: who it is, what was watched, and the library below. */
@Composable internal fun WatchYouScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues, onListen: () -> Unit, onMenu: (WatchVideo) -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val signedIn = model.signedIn; val profile = model.provider.accountProfile.takeIf { signedIn }
    val recent = recentPast(model, RECENT); val phone = model.kept(emptyList()) { if (signedIn) emptyList() else lists(model.owner) }; val store = remember(context) { KeepStore.get(context) }; val kept by store.all.collectAsStateWithLifecycle()
    val server = remember(context) { JellyfinAccounts.get(context) }.active?.takeIf { it.token != null }; val here = remember(kept) { kept.filter { it.film && !it.phone && it.state == KeepState.Done }.sortedByDescending { it.at }.map { it.asKeptVideo() } }
    var order by rememberSaveable { mutableStateOf(LibraryOrder.Recent) }; var only by rememberSaveable { mutableStateOf<String?>(null) }
    var ordering by remember { mutableStateOf(false) }; var topics by remember { mutableStateOf(false) }; var accounts by remember { mutableStateOf(false) }; var asked by remember { mutableStateOf<WatchPlaylist?>(null) }
    val own = ownPlaylists(model); if (signedIn) LaunchedEffect(own) { own.start() }
    // YouTube sorts the library into kinds of its own, such as music; each of them is a list to be asked for.
    val kinds = own.page?.topics.orEmpty().filter { it.token != null && !it.selected && it.title.equals(MUSIC, ignoreCase = true) }; val kind = kinds.firstOrNull { it.title == only }
    val feed = kind?.token?.let { token -> remember(model, token) { model.feed("playlists:$token") { more -> model.catalog.more(more ?: token) } } } ?: own; if (kind != null) LaunchedEffect(feed) { feed.start() }
    val list = rememberLazyListState(); if (signedIn) LoadsMore(list, feed); TapAgain(nav, list) { if (signedIn) feed.start(again = true) }
    // By name they can only stand once all are known.
    LaunchedEffect(order, feed.page, feed.loading) { if (signedIn && order != LibraryOrder.Recent && !feed.loading && feed.page?.next != null) feed.more() }
    val liked = WatchPlaylist("LL", string(R.string.watch_liked)); val later = WatchPlaylist(if (signedIn) "WL" else LATER, string(R.string.watch_later))
    val found = feed.page?.items.orEmpty().filterIsInstance<WatchPlaylist>()
    val rows = remember(found, phone, order, signedIn, kind) { if (kind != null) found.let { all -> when (order) { LibraryOrder.Recent -> all; LibraryOrder.Up -> all.sortedBy { it.title.lowercase() }; LibraryOrder.Down -> all.sortedByDescending { it.title.lowercase() } } }
        else if (signedIn) library(found, liked, later, order) else library(phone, later, later, order).distinctBy { it.id } }
    UnderBars(list, padding, stays = true, bars = { Row(Modifier.fillMaxWidth().height(WatchLook.bar).padding(start = WatchLook.inset, end = WatchLook.badgePadV), verticalAlignment = Alignment.CenterVertically) {
            // With no account on the phone there is nothing to choose from: straight to signing in.
            val none = !model.signedIn && remember(model.provider.authRevision, nav.account) { SavedAccounts(context).all().isEmpty() }
            Edged(string(if (none) R.string.watch_you_sign_in else R.string.watch_you_accounts), "watch_you_title", if (none) WatchSigns.Account else WatchSigns.Down) { if (none) nav.account = SignInAsk(choose = true) else accounts = true }; Spacer(Modifier.weight(1f)); WatchInboxBell(model, nav, "watch_you_inbox"); WatchToListen("watch_you_listen", onListen)
            WatchRound(WatchSigns.Seek, string(R.string.search), "watch_you_search") { nav.choose(WatchRoot.Search) }; WatchRound(WatchSigns.Gear, string(R.string.settings), "watch_open_settings") { nav.open(WatchRoute.Settings()) } } }) { under -> WatchRefresh(feed.loading, { if (signedIn) { model.past.start(again = true); feed.start(again = true); if (feed !== own) own.start(again = true) } }, under, list = list) { LazyColumn(Modifier.fillMaxSize().testTag("watch_you"), list, under) {
        item("who") { Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeEdge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.under)) { WatchFace(profile?.artworkUrl, profile?.name ?: "R", WatchLook.ownFace)
            Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(profile?.name?.takeIf { it.isNotBlank() } ?: string(if (signedIn) R.string.your_account else R.string.watch_signed_out), color = White, style = WatchLook.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }.testTag("watch_you_name"))
                val said = if (signedIn && model.provider.sessionState == SessionState.Expired) string(R.string.your_youtube_music_session_has_expired_sign) else if (!signedIn) string(R.string.watch_signed_out_body) else profile?.handle.orEmpty()
                if (said.isNotBlank()) Text(said, color = WatchLook.dim, style = WatchLook.body)
                if (model.choices.on(WatchSwitch.Private)) Text(string(R.string.watch_private_on), color = WatchLook.accent, style = WatchLook.small, modifier = Modifier.testTag("watch_private_on")) } } }
        item("ways") { Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap), Arrangement.spacedBy(WatchLook.badgeEdge)) { val private = model.choices.on(WatchSwitch.Private)
            profile?.handle?.takeIf { it.isNotBlank() }?.let { handle -> Wide(string(R.string.watch_you_channel), "watch_you_channel", true, Modifier.weight(1f)) { scope.launch { model.extras.channelOf(handle)?.let { nav.open(WatchRoute.Channel(it, profile.name)) } ?: model.notice(string(R.string.youtube_music_could_not_load_this_content)) } } }
            Wide(string(if (private) R.string.watch_you_private_off else R.string.watch_you_private), "watch_you_private", false, Modifier.weight(1f)) { model.choices.set(WatchSwitch.Private, !private) } } }
        item("recent") { Headed(string(R.string.history), "watch_open_history") { nav.open(WatchRoute.History) }
            if (recent.isEmpty()) Text(string(R.string.watch_history_empty), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.badgeEdge))
            else LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), modifier = Modifier.padding(bottom = WatchLook.badgeEdge)) { items(recent, { it.key }) { WatchContinueCard(it, { one -> if (one.short) nav.openShort(WatchShort(one.id, one.title, one.views, one.channelId)) else model.play(one) }, onMenu, dots = true) } }
            TimeRow { nav.open(WatchRoute.More(WatchPageKind.Time)) } }
        item("last_line") { LastLineRow(model) }
        item("lists") { if (signedIn) Headed(string(R.string.watch_you_library), "watch_you_playlists:all") { nav.open(WatchRoute.Playlists) } else WatchHeading(string(R.string.watch_you_library), "watch_you_playlists") }
        item("chips") { LazyRow(Modifier.fillMaxWidth().testTag("watch_you_chips"), contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
            item { WatchChip(string(order.label), false, "watch_you_order", arrow = true) { ordering = true } }
            @Composable fun chip(id: String, label: String) = WatchChip(label, only == id, "watch_you_only:$id") { only = if (only == id) null else id }
            item { chip(ONLY_KEPT, string(R.string.watch_you_downloaded)) }; item { chip(ONLY_LISTS, string(R.string.playlists)) }; items(kinds) { chip(it.title, it.title) } } }
        if (only == ONLY_KEPT) { if (here.isEmpty()) item("no_kept") { com.musicglass.personal.ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }; items(here, { "kept:${it.id}" }) { Box(arrives()) { WatchRow(it, model::play, onMenu) } } }
        else { items(rows, { it.key }) { one -> Box(arrives()) { LibraryRow(one, model, { asked = one }) { nav.open(one.route) } } }
            if (signedIn) watchTail(feed) }
        if (only == null || only == ONLY_KEPT) item("kept") { LibraryPlace(WatchSigns.Load, string(R.string.watch_downloads), here.firstOrNull()?.id, "watch_open_kept") { nav.open(WatchRoute.Server("kept")) } }
        if (only == null) item("marks") { LibraryPlace(WatchSigns.Saved, string(R.string.watch_marks), null, "watch_open_marks") { nav.open(WatchRoute.More(WatchPageKind.Marks)) } }
        if (only == null) item("surprise") { LibraryPlace(WatchSigns.Shuffle, string(R.string.watch_surprise), null, "watch_open_surprise") { scope.launch { model.surprise()?.let { model.play(it) } ?: model.notice(string(R.string.watch_surprise_none)) } } }
        if (only == null) item("said") { LibraryPlace(WatchSigns.Talk, string(R.string.watch_said), null, "watch_open_said") { nav.open(WatchRoute.More(WatchPageKind.Said)) } }
        if (only == null && model.choices.on(WatchSwitch.ShowShorts)) item("shorts") { LibraryPlace(WatchSigns.Shorts, string(R.string.watch_shorts_seen), null, "watch_open_shorts") { nav.open(WatchRoute.More(WatchPageKind.PastShorts)) } }
        if (only == null) item("study") { LibraryPlace(WatchSigns.Words, string(R.string.watch_study), null, "watch_open_study") { nav.open(WatchRoute.More(WatchPageKind.Study)) } }
        if (only == null) item("smart") { LibraryPlace(WatchSigns.Star, string(R.string.watch_smart), null, "watch_open_smart") { nav.open(WatchRoute.More(WatchPageKind.Smart)) } }
        if (only == null) item("podcasts") { LibraryPlace(WatchSigns.Voice, string(R.string.watch_podcasts), null, "watch_open_podcasts") { nav.open(WatchRoute.More(WatchPageKind.Podcasts)) } }
        if (only == null) profile?.handle?.takeIf { it.isNotBlank() }?.let { handle -> item("own") { LibraryPlace(WatchSigns.Play, string(R.string.watch_own_videos), null, "watch_open_own") { scope.launch { model.ownVideos(handle)?.let { nav.open(WatchRoute.Playlist(it, string(R.string.watch_own_videos))) } } } } }
        if (only == null && signedIn) { item("clips") { LibraryPlace(WatchSigns.Again, string(R.string.watch_clips), null, "watch_open_clips") { nav.open(WatchRoute.More(WatchPageKind.Clips, title = context.getString(R.string.watch_clips))) } }
            item("memberships") { LibraryPlace(WatchSigns.Star, string(R.string.watch_memberships), null, "watch_open_memberships") { nav.open(WatchRoute.More(WatchPageKind.Place, PlaceRef(MEMBERSHIPS).saved, context.getString(R.string.watch_memberships))) } }
            item("films") { LibraryPlace(WatchSigns.Play, string(R.string.watch_place_films), null, "watch_open_films") { nav.open(PlaceKind.Movies.route()) } } }
        if (only == null && server != null) item("server") { LibraryPlace(WatchSigns.Server, server.server.name, null, "watch_open_server") { nav.open(WatchRoute.Server()) } }
        if (only == null && !signedIn) item("topics") { LibraryPlace(WatchSigns.Sliders, string(R.string.watch_change_topics), null, "watch_open_topics") { topics = true } }
    } } }
    if (topics) WatchPanel({ topics = false }) { TopicChoice(model) { topics = false } }
    if (ordering) WatchPanel({ ordering = false }) { LibraryOrder.entries.forEach { one -> WatchChoiceRow(string(one.label), one == order, "watch_you_order:${one.name}") { ordering = false; order = one } }; Box(Modifier.size(WatchLook.gap)) }
    if (accounts) { val both = LocalWatchAccounts.current; WatchFloatingMenu(string(R.string.watch_you_accounts), { accounts = false }) { close -> AccountRows(model.provider, both?.asListen) { close(); nav.account = it } } }
    asked?.let { one -> WatchFloatingMenu(one.title, { asked = null }) { close -> fun with(then: (List<WatchVideo>) -> Unit) { close(); scope.launch { val all = if (one.id == LATER || one.id.startsWith(ON_PHONE)) model.stored(one.id) else model.catalog.playlist(one.id, one.start).getOrNull()?.videos.orEmpty(); all.filter { !it.upcoming }.let { if (it.isEmpty()) model.notice(string(R.string.watch_nothing)) else then(it) } } }
        WatchMenuRow(WatchSigns.Play, string(R.string.play_all), "watch_list_play") { uiHaptic(HapticCue.Play); with { model.playLine(it, it.first(), one.title) } }
        WatchMenuRow(WatchSigns.Shuffle, string(R.string.shuffle), "watch_list_shuffle") { uiHaptic(HapticCue.Play); with { all -> all.shuffled().let { model.playLine(it, it.first(), one.title) } } }
        WatchMenuRow(WatchSigns.QueueNext, string(R.string.watch_you_next), "watch_list_next") { with { model.queue(it, true) } }
        WatchMenuRow(WatchSigns.QueueLast, string(R.string.watch_you_last), "watch_list_last") { with { model.queue(it, false) } }
        // Among the lists stand other people's too, and only the page of a list says whose it is.
        val sure = model.changes(one.id); val said by produceState<WatchPage?>(null, one.id) { if (!sure && model.signedIn && !isMix(one.id)) model.catalog.playlist(one.id).onSuccess { value = it } }; val own = sure || said?.let { model.changes(one.id, it.own) } == true
        if (!own && (said != null || !model.signedIn) && model.keepable(one.id, said?.head) && kept(one.id, model, said?.head)) WatchMenuRow(WatchSigns.Saved, string(R.string.watch_list_kept), "watch_list_unkeep") { close(); model.keepList(one.id, one.title, null, false) }
        if (own) WatchMenuRow(WatchSigns.Pencil, string(R.string.watch_edit_list), "watch_list_edit") { close(); nav.open(WatchRoute.More(WatchPageKind.EditList, one.id, one.title)) } } }
}
/** The list YouTube keeps of everything a channel uploaded, for the user's own one; without any it says so, and there is nothing to open. */
private suspend fun WatchModel.ownVideos(handle: String): String? { val channel = extras.channelOf(handle) ?: run { notice(string(R.string.watch_own_videos_no_channel)); return null }; val list = "UU" + channel.removePrefix("UC"); val found = catalog.playlist(list)
    found.exceptionOrNull()?.let { if ((it as? InnerTubeHttpException)?.status?.value !in 400..404) { notice(it.message.orEmpty()); return null } }; if (found.getOrNull()?.videos.isNullOrEmpty()) { notice(string(R.string.watch_own_videos_none)); return null }; return list }
/** What YouTube calls the lists that hold songs. */
private const val MUSIC = "Music"

/** A name with an arrow right behind it: the whole of it opens. */
@Composable private fun Headed(title: String, tag: String, onOpen: () -> Unit) = Row(Modifier.padding(start = WatchLook.gap).heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onOpen() }.padding(horizontal = WatchLook.gap).testTag(tag), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
    Text(title, color = White, style = WatchLook.heading, modifier = Modifier.semantics { heading() }); Icon(WatchSigns.Right, null, tint = WatchLook.dim) }
@Composable private fun Edged(label: String, tag: String, icon: ImageVector, onClick: () -> Unit) = Row(Modifier.height(WatchLook.chip).clip(CircleShape).border(WatchLook.thinLine, Color.White.copy(alpha = .24f), CircleShape).clickable(role = Role.Button) { uiHaptic(); onClick() }.padding(horizontal = WatchLook.badgeEdge).testTag(tag), Arrangement.spacedBy(WatchLook.headingTop), Alignment.CenterVertically) {
    Text(label, color = White, style = WatchLook.button); Icon(icon, null, tint = White, modifier = Modifier.size(WatchLook.card)) }
@Composable private fun Wide(label: String, tag: String, light: Boolean, modifier: Modifier, onClick: () -> Unit) = Box(modifier.heightIn(min = WatchLook.pairHigh).clip(CircleShape).then(if (light) Modifier.background(WatchLook.chosen) else Modifier.border(WatchLook.thinLine, Color.White.copy(alpha = .24f), CircleShape)).clickable(role = Role.Button) { uiHaptic(); onClick() }.padding(horizontal = WatchLook.badgeEdge).testTag(tag), contentAlignment = Alignment.Center) {
    Text(label, color = if (light) WatchLook.onChosen else White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis) }

@Composable private fun LibraryRow(one: WatchPlaylist, model: WatchModel, onMenu: () -> Unit, onOpen: () -> Unit) {
    val liked = one.id == "LL"; val later = one.id == "WL" || one.id == LATER; var first by remember(one.id) { mutableStateOf<String?>(null) }
    // YouTube's list of lists leaves these two out or without a picture: then their first video stands for them.
    if (one.picture == null && (liked || later)) LaunchedEffect(one.id, model.store) { if (one.id == LATER) model.store.follows({ inList(model.owner, LATER) }) { first = it?.firstOrNull()?.id } else first = model.catalog.playlist(one.id).getOrNull()?.videos?.firstOrNull()?.id }
    Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = { uiHaptic(HapticCue.Peek); onMenu() }, onLongClickLabel = string(R.string.watch_options), role = Role.Button) { uiHaptic(); onOpen() }.padding(start = WatchLook.edge, top = WatchLook.gap, bottom = WatchLook.gap)
        .testTag(if (liked) "watch_open_liked" else if (later) "watch_open_later" else "watch_playlist:${one.id}"), Arrangement.spacedBy(WatchLook.card), Alignment.CenterVertically) {
        Stacked(one.picture ?: first?.let { watchPicture(it, large = false) }, one.stack, if (liked) WatchSigns.Like else if (later) WatchSigns.Clock else WatchSigns.List)
        Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(one.title, color = White, style = WatchLook.listName, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (liked || later) Text(string(R.string.watch_you_private_list), color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) else MadeBy(one) }
        Box(Modifier.size(WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onMenu() }.testTag("watch_list_dots:${one.id}"), contentAlignment = Alignment.Center) { Icon(WatchSigns.Dots, string(R.string.watch_options), tint = White) } }
}
@Composable private fun LibraryPlace(icon: ImageVector, name: String, videoId: String?, tag: String, onOpen: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { uiHaptic(); onOpen() }.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).testTag(tag), Arrangement.spacedBy(WatchLook.card), Alignment.CenterVertically) {
    Stacked(videoId?.let { watchPicture(it, large = false) }, null, icon); Text(name, color = White, style = WatchLook.listName, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)) }
