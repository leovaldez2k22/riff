package com.musicglass.personal.watch

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.musicglass.personal.HapticCue
import com.musicglass.personal.GlassMotion
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.musicglass.personal.RiffBackHandler
import com.musicglass.personal.LocalMotionPolicy
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ColumnScope
import android.content.Intent
import android.content.Context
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
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import com.musicglass.personal.RiffShell
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity

/** A channel: who it is, then its own tabs, each in the order the user picks. */
@Composable internal fun WatchChannelScreen(route: WatchRoute.Channel, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    var tab by rememberSaveable { mutableStateOf<String?>(route.tab.ifBlank { null }) }; var sought by rememberSaveable { mutableStateOf<String?>(null) }; var holds by remember { mutableStateOf(false) }; var about by remember { mutableStateOf(false) }
    var front by remember(route.id) { mutableStateOf(model.channelKept(route.id)) }; var failed by remember(route.id) { mutableStateOf<Throwable?>(null) }; var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(route.id, tries) { failed = null; if (front == null) model.catalog.channel(route.id).onSuccess { model.keepChannel(route.id, it); front = it }.onFailure { failed = it } }
    val page = front; val shorts = model.choices.shortsIn(WatchIn.Channel); val tabs = remember(page, shorts) { page?.tabs.orEmpty().filter { it.params != null && it.title.isNotBlank() && (shorts || it.title != SHORTS) } }
    val list = rememberLazyListState(); val state = remember(route.id) { ChannelTabs(list) }; val scope = rememberCoroutineScope(); val motion = LocalMotionPolicy.current
    val begins = tabs.indexOfFirst { it.title == tab }.takeIf { it >= 0 } ?: tabs.indexOfFirst { it.title == VIDEOS && model.choices.on(WatchSwitch.ChannelVideos) }.takeIf { it >= 0 } ?: tabs.indexOfFirst { it.selected }.coerceAtLeast(0)
    val pager = key(tabs.joinToString { it.title }) { rememberPagerState(begins) { tabs.size } }
    // Which one is open is kept by its name: a channel can have other tabs the next time.
    LaunchedEffect(pager, tabs) { snapshotFlow { pager.settledPage to pager.targetPage }.collect { (rests, goes) -> tabs.getOrNull(goes)?.let { state.shown = it.title }; if (rests == goes) tabs.getOrNull(rests)?.let { tab = it.title } } }
    var renews by remember { mutableStateOf(false) }
    fun renew() { if (page == null) { tries++; return }; state.now?.feed?.start(again = true); renews = true; scope.launch { model.catalog.channel(route.id).onSuccess { model.keepChannel(route.id, it); front = it }; renews = false } }
    val gone by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 1 } }
    CompositionLocalProvider(LocalOwnPage provides true) { WatchGround { Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).comesIn(sought != null)) {
        // The bar and the tabs below it stay; everything else goes under them.
        WatchTop(if (gone) page?.channel?.name ?: route.name else "", "watch_channel_top", nav::back) { if (page != null) { WatchRound(WatchSigns.SeekPerson, string(R.string.watch_find_in_channel), "watch_channel_find") { sought = if (sought == null) "" else null }
            WatchRound(WatchSigns.Seek, string(R.string.search), "watch_channel_search") { nav.choose(WatchRoot.Search) }; WatchRound(WatchSigns.DotsUp, string(R.string.watch_options), "watch_channel_dots") { holds = true } } }
        sought?.let { words -> InChannel(words, { sought = it }, route.id, page?.channel, model, nav, PaddingValues(bottom = padding.calculateBottomPadding()), onMenu) { sought = null }; return@Column }
        WatchRefresh(renews || state.now?.feed?.loading == true, ::renew, PaddingValues(), Modifier.fillMaxWidth().weight(1f)) { BoxWithConstraints { val density = LocalDensity.current; val tall = with(density) { (constraints.maxHeight - if (tabs.size > 1) WatchLook.touch.roundToPx() else 0).coerceAtLeast(1).toDp() }
        LazyColumn(Modifier.fillMaxSize().nestedScroll(state.outer).testTag("watch_channel_page"), list) {
        // Always there, or it would come in above what already shows, out of sight.
        item("banner") { page?.banner?.let { banner -> AsyncImage(banner, null, Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).aspectRatio(BANNER).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.slot), contentScale = ContentScale.Crop) } }
        item("who") { val channel = page?.channel ?: WatchChannel(route.id, route.name)
            Column(Modifier.fillMaxWidth().padding(WatchLook.edge), verticalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.chipEdge)) {
                    // While it is live, its face leads to what it shows.
                    val now = channel.liveVideo?.takeIf { channel.live }; WatchLiveFace(channel.avatar, channel.name, WatchLook.channelFace, channel.live, if (now == null) Modifier else Modifier.clip(CircleShape).clickable(onClickLabel = string(R.string.watch_live), role = Role.Button) { uiHaptic(); model.play(WatchVideo(now, channel.name, channel.name, channel.id, channel.avatar, live = true)) }.testTag("watch_channel_live"))
                    Column(Modifier.weight(1f)) { WatchChannelName(channel, WatchLook.title, lines = 2, name = Modifier.semantics { heading() }.testTag("watch_channel_name"))
                        if (channel.handle.isNotBlank()) Text(channel.handle, color = White, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(channel.subscribers, channel.videos).filter { it.isNotBlank() }.joinToString(" · "), color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = WatchLook.badgePadV)) } }
                if (page != null && (channel.about.isNotBlank() || page.more != null)) Row(Modifier.fillMaxWidth().clickable(onClickLabel = string(R.string.watch_about_channel), role = Role.Button) { uiHaptic(); about = true }.testTag("watch_channel_about"), verticalAlignment = Alignment.Bottom) {
                    Text(channel.about.trim().lineSequence().filter { it.isNotBlank() }.joinToString(" ").ifBlank { string(R.string.watch_about_channel) }, color = WatchLook.dim, style = WatchLook.body, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)); Text("  " + string(R.string.watch_more), color = White, style = WatchLook.body) }
                if (page != null) FollowButton(channel, model, wide = true)
                ChannelNote(channel, model)
                if (page != null && (page.joins != null || page.shop)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(WatchLook.gap)) {
                    if (page.joins != null) GreyPill(string(R.string.watch_join), "watch_channel_join", Modifier.weight(1f), WatchSigns.Person) { nav.open(WatchRoute.More(WatchPageKind.Join, route.id, channel.name)) }
                    if (page.shop) GreyPill(string(R.string.watch_store), "watch_channel_store", Modifier.weight(1f), WatchSigns.Bag) { nav.open(WatchRoute.More(WatchPageKind.Shop, route.id, channel.name)) } } } }
        if (failed != null) { item("failed") { ContentProblem(failed?.message, { tries++ }, Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
        if (page == null) { item("waiting") { WatchWaiting(2) }; return@LazyColumn }
        if (tabs.isEmpty()) { item("empty") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
        // Below the tabs there is just as much as fits under them: they stop at the top by themselves.
        if (tabs.size > 1) item("tabs") { WordTabs(tabs, tabs[pager.targetPage.coerceIn(tabs.indices)], "watch_channel_tab", { it.title }, slide = { pager.currentPage + pager.currentPageOffsetFraction }) { to -> scope.launch { pager.turnTo(tabs.indexOf(to), motion) } } }
        item("pages") { ChannelPages(tabs, pager, state, tall, page, model, nav, padding.calculateBottomPadding(), onMenu) }
        } } }
    } } }
    if (holds) ChannelMenu(page?.channel ?: WatchChannel(route.id, route.name), model, nav) { holds = false }
    if (about && page != null) WatchPanel({ about = false }, full = true) { ChannelAbout(page, model) { about = false } }
}
private const val BANNER = 6.2f; private const val VIDEOS = "Videos"; private const val SHORTS = "Shorts"

/** A search among what one channel has: the field, and what it found as rows. */
@Composable private fun ColumnScope.InChannel(words: String, onWords: (String) -> Unit, id: String, channel: WatchChannel?, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit, onClose: () -> Unit) {
    val name = string(R.string.watch_find_in_channel); val focus = remember { FocusRequester() }; val keys = LocalSoftwareKeyboardController.current; var asked by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { if (words.isEmpty()) focus.requestFocus() }; RiffBackHandler(true, LocalMotionPolicy.current.reduced, onBack = onClose)
    Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.inset, vertical = WatchLook.gap).heightIn(min = WatchLook.seekField).clip(CircleShape).background(WatchLook.pill).padding(horizontal = WatchLook.badgeEdge), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(words, onWords, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = name }.testTag("watch_channel_field"), textStyle = WatchLook.body.copy(color = White), cursorBrush = SolidColor(WatchLook.accent), singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { asked = words.trim(); keys?.hide() })) { field -> Box(Modifier.heightIn(min = WatchLook.seekField), contentAlignment = Alignment.CenterStart) { if (words.isEmpty()) Text(name, color = WatchLook.dim, style = WatchLook.body, maxLines = 1); field() } } }
    if (asked.isEmpty()) return; val feed = remember(model, id, asked) { model.feed("channel:$id:find:$asked") { token -> (if (token == null) model.catalog.searchIn(id, asked) else model.catalog.more(token)).map { found -> channel?.let(found::by) ?: found } } }; LaunchedEffect(feed) { feed.start() }
    val list = rememberLazyListState(); LoadsMore(list, feed)
    LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("watch_channel_found"), list, padding) { if (watchFirst(feed, small = true)) return@LazyColumn
        val all = feed.page?.items.orEmpty(); if (all.isEmpty()) item("none") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }; items(all, { it.key }) { WatchAny(it, model, nav, onMenu, small = true) }; watchTail(feed) }
}

/** What the channel tells of itself: its words, its links, and its numbers. */
@Composable private fun ChannelAbout(page: WatchChannelPage, model: WatchModel, onClose: () -> Unit) {
    val context = LocalContext.current; var known by remember(page) { mutableStateOf<WatchAbout?>(null) }
    LaunchedEffect(page) { page.more?.let { token -> model.catalog.about(token).onSuccess { known = it } } }
    fun open(url: String) = openWritten(context, url, model.choices.on(WatchSwitch.Straight))
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = WatchLook.card).padding(bottom = WatchLook.under).testTag("watch_channel_about_sheet"), verticalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
        Text(page.channel.name, color = White, style = WatchLook.heading, modifier = Modifier.semantics { heading() })
        val text = known?.text?.ifBlank { null } ?: page.channel.about; if (text.isNotBlank()) SelectionContainer { Text(remember(text) { written(text, emptyList(), {}, ::open) }, color = White.copy(alpha = .9f), style = WatchLook.body) }
        known?.links?.forEach { (name, url) -> Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button) { uiHaptic(); open(url) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
            Icon(WatchSigns.Link, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.roundIcon)); Text(name, color = WatchLook.accent, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        (known?.facts ?: listOf(page.channel.subscribers, page.channel.videos)).filter { it.isNotBlank() }.forEach { Text(it, color = WatchLook.dim, style = WatchLook.body) }
        if (LocalWatchChoices.current?.onlySide != AppSide.Watch) WideOutlined(string(R.string.watch_channel_in_listen), "watch_channel_in_listen") { onClose(); com.musicglass.personal.SharedLinkInbox.pending.value = com.musicglass.personal.SharedTarget.Collection(page.channel.id) }
        WideOutlined(string(R.string.watch_report_channel), "watch_channel_report") { onClose(); model.report(Reporting(ReportWhat.Channel, page.channel.name, "https://www.youtube.com/channel/${page.channel.id}/about", ask = known?.report)) }
    }
}

/** What a channel wrote, with its pictures, its poll or the video it speaks of. */
@Composable internal fun WatchPostCard(post: WatchPost, model: WatchModel, nav: WatchNav, onMenu: (WatchVideo) -> Unit, framed: Boolean = false) {
    val context = LocalContext.current; var whole by remember(post.id) { mutableStateOf(false) }; var cut by remember(post.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = WatchLook.badgeEdge, bottom = if (framed) WatchLook.badgeEdge else RiffShell.none).testTag("watch_post:${post.id}"), verticalArrangement = Arrangement.spacedBy(WatchLook.badgeRise)) {
        val inside = Modifier.padding(horizontal = WatchLook.chipEdge)
        Row(inside, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeRise)) { WatchFace(post.avatar, post.author, WatchLook.avatar, Modifier.toChannel(post.authorId, post.author))
            Column(Modifier.weight(1f)) { JustThere { Text(post.author, color = White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.nameToChannel(post.authorId, post.author)) }; Text(post.age, color = WatchLook.dim, style = WatchLook.small) } }
        if (post.text.isNotBlank()) Column(inside.animateContentSize(GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current))) {
            var turned by rememberSaveable(post.id) { mutableStateOf(false) }; val other = if (turned) WatchTranslations.of(context).known(post.text) else null
            Text(remember(post, other) { written(other ?: post.text, if (other == null) post.links else linksAfter(post.text, post.links, other), {}) { openWritten(context, it, model.choices.on(WatchSwitch.Straight)) } }, color = White, style = WatchLook.body, maxLines = if (whole) Int.MAX_VALUE else POST_LINES, overflow = TextOverflow.Ellipsis, onTextLayout = { if (it.hasVisualOverflow) cut = true })
            if (cut && !whole) Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); whole = true }.testTag("watch_post_more"), contentAlignment = Alignment.CenterStart) { Text(string(R.string.watch_read_more), color = WatchLook.dim, style = WatchLook.button) }
            TranslateLine(post.text, other != null) { turned = !turned } }
        if (post.pictures.isNotEmpty()) { val pages = rememberPagerState { post.pictures.size }; val place = rememberStillPlace(); val turns = rememberCoroutineScope()
            fun large(at: Int) { uiHaptic(); model.album.shown = Album(post.pictures, at, place) { turns.launch { pages.scrollToPage(it) } } }
            // While it is seen large, its place in the post is empty: it was taken out of there.
            Box { HorizontalPager(pages, Modifier.fillMaxWidth().aspectRatio(1f).stillPlace(place).graphicsLayer { alpha = if (model.album.shown?.place === place) 0f else 1f }) { at -> PostPicture(post.pictures[at], Modifier.fillMaxSize().background(WatchLook.slot).spreads(at) { large(at) }.clickable(onClickLabel = string(R.string.watch_picture_large), role = Role.Button) { large(at) }.testTag("watch_post_picture:${post.id}:$at"), string(R.string.watch_picture_x, at + 1, post.pictures.size), ContentScale.Crop) }
                if (post.pictures.size > 1) Text("${pages.currentPage + 1}/${post.pictures.size}", color = White, style = WatchLook.length, modifier = Modifier.align(Alignment.TopEnd).padding(WatchLook.badgeRise).clip(CircleShape).background(WatchLook.badge).padding(horizontal = WatchLook.badgeRise, vertical = WatchLook.badgePadV)) } }
        if (post.poll != null) WatchPollRows(post, model, inside)
        when (val shown = post.shows) { is WatchVideo -> WatchCard(shown, { nav.show(it, model) }, onMenu, under = WatchLook.headingTop); is WatchPlaylist -> if (shown.special) SpecialRow(shown, model, nav) else WatchPlaylistRow(shown) { nav.open(it.route) }; else -> Unit }
        // In a frame it is only what somebody passes on: it is liked and answered on its own channel.
        if (framed) return@Column; post.shared?.let { SharedPost(it, model, nav, onMenu) }
        Row(Modifier.fillMaxWidth().padding(start = WatchLook.edge, end = WatchLook.badgePadV).heightIn(min = WatchLook.touch), Arrangement.spacedBy(WatchLook.headingTop), Alignment.CenterVertically) {
            if (watchActs) PostLike(post, model) else if (post.likes.isNotBlank()) { Icon(WatchSigns.Like, string(R.string.watch_likes), tint = White, modifier = Modifier.size(WatchLook.roundIcon)); Text(post.likes, color = White, style = WatchLook.small) }; Spacer(Modifier.weight(1f))
            WatchRound(WatchSigns.Share, string(R.string.share), "watch_post_share:${post.id}") { sharePost(context, post) }
            post.talkToken?.let { token -> Row(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(onClickLabel = string(R.string.watch_comments), role = Role.Button) { uiHaptic(); model.shortAbout = null; model.shortMaker = post.authorId?.let { WatchChannel(it, post.author, post.avatar) }; model.shortTalk = token }.padding(horizontal = WatchLook.badgeEdge).testTag("watch_post_talk:${post.id}"), Arrangement.spacedBy(WatchLook.headingTop), Alignment.CenterVertically) { Icon(WatchSigns.Talk, string(R.string.watch_comments), tint = White, modifier = Modifier.size(WatchLook.roundIcon)); if (post.talk.isNotBlank()) Text(post.talk, color = White, style = WatchLook.small) } } }
        WatchHairline()
    }
}
private const val POST_LINES = 4
/** The thumb under a post with its count, which goes along with the tap. */
@Composable private fun PostLike(post: WatchPost, model: WatchModel) { val on = model.mine.likes(post); val cheer = rememberCheer(post.key)
    Row(Modifier.heightIn(min = WatchLook.touch).toggleable(on, remember { MutableInteractionSource() }, null, role = Role.Checkbox) { if (!model.signedIn) model.notice(string(R.string.watch_sign_in_like_post)) else { uiHaptic(if (on) HapticCue.ToggleOff else HapticCue.ToggleOn); if (!on) cheer.go(); model.mine.like(post) } }
        .padding(end = WatchLook.badgeEdge).testTag("watch_post_like:${post.id}"), Arrangement.spacedBy(WatchLook.headingTop), Alignment.CenterVertically) {
        Box(Modifier.likeBurst(cheer)) { LikeThumb(on, cheer, WatchLook.roundIcon, White, string(R.string.watch_like)) }
        val many = movedBy(post.likes, (if (on) 1 else 0) - if (post.liked) 1 else 0); if (many.isNotBlank()) Text(many, color = White, style = WatchLook.small) } }
private fun sharePost(context: Context, post: WatchPost) = context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${post.author}\nhttps://www.youtube.com/post/${post.id}"), string(R.string.share)))
