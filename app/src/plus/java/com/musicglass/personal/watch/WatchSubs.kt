package com.musicglass.personal.watch

import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.RiffBackHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.border
import com.musicglass.personal.SessionState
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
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

private enum class SubsOnly(val label: Int) { All(R.string.all), Today(R.string.watch_day_today), Videos(R.string.watch_only_videos), Shorts(R.string.watch_shorts), Live(R.string.watch_live), Posts(R.string.watch_subs_posts), Going(R.string.watch_only_going), Unseen(R.string.watch_only_unseen) }

/** Everyone who is followed: at YouTube, or signed out on this phone. Null while it is not known. */
@Composable private fun followedChannels(model: WatchModel): List<WatchChannel>? {
    val local = model.kept(null as List<WatchChannel>?) { followed(model.owner) }; if (!model.signedIn) return local
    val theirs = remember(model) { model.feed("channels") { token -> if (token == null) model.catalog.list(WatchList.Channels) else model.catalog.more(token) } }; LaunchedEffect(theirs) { theirs.start() }
    return theirs.page?.items?.filterIsInstance<WatchChannel>()?.filter { model.mine.follows[it.id] != false }
}

/** The channels at the top; one tapped shows its videos here, and tapped again everyone's come back. */
@Composable internal fun WatchSubsScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues, onListen: () -> Unit, onMenu: (WatchVideo) -> Unit) {
    val beside = cardsBeside(); var one by rememberSaveable { mutableStateOf<String?>(null) }; var only by rememberSaveable { mutableStateOf(SubsOnly.All) }; val seen = LocalWatchPlaces.current
    val known = followedChannels(model); val channels = known.orEmpty()
    val everyone = remember(model, if (model.signedIn) null else known?.map { it.id }) { model.feed("subs:" + if (model.signedIn) "" else channels.joinToString(",") { it.id }) { token -> if (model.signedIn) model.catalog.list(WatchList.Subscriptions, token) else newest(model, channels) } }
    val feed = one?.let { id -> remember(model, id) { model.feed("sub:$id") { token -> if (token != null) model.catalog.more(token) else ofChannel(model, id) } } } ?: everyone
    // YouTube's website leaves posts out of this list, so those who were active last, or the one that was chosen, are asked for theirs.
    val writers = one?.let(::listOf) ?: feed.page?.videos.orEmpty().mapNotNull { it.channelId }.distinct().take(WRITERS); LaunchedEffect(writers) { model.learnPosts(writers) }
    LaunchedEffect(feed, known == null) { if (model.signedIn || !known.isNullOrEmpty()) feed.start() }
    val list = rememberLazyListState(); LoadsMore(list, feed); TapAgain(nav, list) { feed.start(again = true) }; RiffBackHandler(one != null && !model.open, LocalMotionPolicy.current.reduced) { one = null }
    val hidden = model.kept(emptySet()) { hidden(model.owner) }; val chosen = channels.firstOrNull { it.id == one }
    // A channel's own Shorts stand apart from its videos.
    val theirShorts = chosen?.let { channel -> remember(model, channel.id) { model.feed("sub_shorts:${channel.id}") { token -> if (token != null) Result.success(WatchPage()) else model.catalog.channel(channel.id, SHORTS_TAB).map { page -> if (page.tabs.none { it.selected && it.params?.startsWith(SHORTS_MARK) == true }) WatchPage() else page.page } } } }
    LaunchedEffect(theirShorts) { theirShorts?.start() }
    val preview = rememberPreview(model, list, model.open || model.playback.state.wantsPlayback) { key -> feed.page?.videos.orEmpty().firstOrNull { it.key == key && !it.live && !it.upcoming }?.id }
    CompositionLocalProvider(LocalPreview provides preview) { UnderBars(list, padding, bars = { WatchMainBar(model, nav, "watch_subs_title", onListen) }) { under -> LazyColumn(Modifier.fillMaxSize().testTag("watch_subs"), list, under) {
        if (!model.signedIn && known != null && known.isEmpty()) { item("empty") { Column(Modifier.padding(horizontal = WatchLook.edge), verticalArrangement = Arrangement.spacedBy(WatchLook.edge)) { ContentEmpty(string(R.string.watch_subs_empty)); PillAction(Icons.Rounded.Search, string(R.string.watch_find_channels), "watch_subs_find", light = true) { uiHaptic(); nav.choose(WatchRoot.Search) } } }; return@LazyColumn }
        // Always there, or it would come in above what already shows, out of sight.
        item("faces") { if (channels.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) { LazyRow(Modifier.weight(1f).testTag("watch_subs_faces"), contentPadding = PaddingValues(start = WatchLook.badgePadH)) { items(channels, { it.key }) { channel ->
            val on = one == channel.id
            Column(Modifier.width(WatchLook.faceSlot).clip(RoundedCornerShape(WatchLook.rowCorner)).clickable(role = Role.Button) { uiHaptic(); one = if (on) null else channel.id }.padding(vertical = WatchLook.headingTop).testTag("watch_sub:${channel.id}"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
                WatchFace(channel.avatar, channel.name, WatchLook.face, if (on) Modifier.border(WatchLook.badgePadV, White, CircleShape).padding(WatchLook.badgePadH) else Modifier)
                Text(channel.name, color = if (one == null || on) White else WatchLook.dim, style = if (on) WatchLook.small.copy(fontWeight = FontWeight.Bold) else WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = WatchLook.badgePadV), textAlign = TextAlign.Center) } } }
            Blue(string(R.string.all), "watch_subs_all") { nav.open(WatchRoute.Channels) } } }
        chosen?.let { channel ->
            item("open") { Column(Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.badgeEdge)) {
                Row(Modifier.heightIn(min = WatchLook.touch).clip(RoundedCornerShape(WatchLook.chipCorner)).clickable(role = Role.Button) { uiHaptic(); one = null }.testTag("watch_sub_all"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, string(R.string.back), tint = White, modifier = Modifier.size(WatchLook.menuIcon)); Text(channel.name, color = White, style = WatchLook.heading, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }) }
                Row(Modifier.fillMaxWidth().padding(top = WatchLook.headingTop), Arrangement.spacedBy(WatchLook.gap)) { GreyPill(string(R.string.watch_visit_posts), "watch_sub_posts", Modifier.weight(1f)) { nav.open(WatchRoute.Channel(channel.id, channel.name, POSTS_TITLE)) }; GreyPill(string(R.string.watch_visit_channel), "watch_sub_open", Modifier.weight(1f)) { nav.open(WatchRoute.Channel(channel.id, channel.name)) } } } }
            val shorts = theirShorts?.page?.items.orEmpty().filterIsInstance<WatchShort>().filter { it.id !in hidden }.take(PAIR)
            if (shorts.isNotEmpty() && model.choices.shortsIn(WatchIn.Subs)) item("theirs") { WatchHeading(string(R.string.watch_shorts), "watch_subs_shorts", WatchIcons.Shorts) { nav.open(WatchRoute.Channel(channel.id, channel.name, SHORTS_TITLE)) }
                Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.under), Arrangement.spacedBy(WatchLook.gap)) { shorts.forEach { WatchShortCard(it, Modifier.weight(1f).aspectRatio(WatchLook.shortWide / WatchLook.shortHigh), onMenu, onOpen = nav::openShort) }; repeat(PAIR - shorts.size) { Spacer(Modifier.weight(1f)) } } } }
        if (chosen == null) item("only") { LazyRow(Modifier.fillMaxWidth().testTag("watch_subs_only"), contentPadding = PaddingValues(start = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
            items(SubsOnly.entries.filter { it != SubsOnly.Shorts || model.choices.shortsIn(WatchIn.Subs) }) { kind -> WatchChip(string(kind.label), only == kind, "watch_subs_only:${string(kind.label)}") { only = kind } }; item("settings") { Blue(string(R.string.settings), "watch_subs_settings") { nav.open(WatchRoute.Settings()) } } } }
        if (watchFirst(feed)) return@LazyColumn
        val which = if (chosen == null) only else SubsOnly.All
        val shown = feed.page?.without(hidden)?.sifted(model.choices.sieve(WatchIn.Subs)); val shorts = shown?.items.orEmpty().filterIsInstance<WatchShort>()
        if (which == SubsOnly.Shorts) { if (shorts.isEmpty()) item("none") { ContentEmpty(string(R.string.watch_subs_none), Modifier.padding(horizontal = WatchLook.edge)) } else shortsWall("subs", shorts, onMenu, nav::openShort); watchTail(feed); return@LazyColumn }
        fun far(video: WatchVideo) = maxOf(seen[video.id] ?: 0, video.watched)
        val kept = shown?.videos.orEmpty().filter { when (which) { SubsOnly.All, SubsOnly.Shorts -> true; SubsOnly.Today -> dayOf(it) == WatchDay.Today; SubsOnly.Videos -> !it.live && !it.upcoming; SubsOnly.Unseen -> far(it) == 0; SubsOnly.Going -> far(it) in 1..ALMOST; SubsOnly.Live -> it.live; SubsOnly.Posts -> false } }
        val posts = if (which == SubsOnly.Today || which == SubsOnly.All || which == SubsOnly.Posts) writers.flatMap { model.postsOf(it) }.filter { it.id !in hidden && it.authorId !in hidden && (which != SubsOnly.Today || dayAt(it.age) == WatchDay.Today) } else emptyList()
        val all = amid(if (which == SubsOnly.Posts) emptyList() else kept, posts, if (which == SubsOnly.Posts) Long.MAX_VALUE else POSTS_FOR)
        if (all.isEmpty() && which != SubsOnly.All) item("none") { ContentEmpty(string(R.string.watch_subs_none), Modifier.padding(horizontal = WatchLook.edge)) }
        fun part(some: List<WatchItem>) { val row = mutableListOf<WatchVideo>()
            fun put() { cards(row.toList(), beside) { video -> WatchCard(video, { nav.show(it, model, preview?.placeOf(it.id, false) ?: 0L) }, onMenu, { v -> v.openChannel(nav) }) }; row.clear() }
            some.forEach { if (it is WatchVideo) row += it else { put(); item(it.key) { Box(arrives()) { WatchPostCard(it as WatchPost, model, nav, onMenu) } } } }; put() }
        // The Shorts stand after the first few videos, as a row of their own.
        val before = if (which == SubsOnly.All && shorts.isNotEmpty() && chosen == null) SHORTS_AFTER else 0; part(all.take(before))
        if (before > 0) item("shorts") { WatchHeading(string(R.string.watch_shorts), "watch_subs_shorts", WatchIcons.Shorts) { only = SubsOnly.Shorts }
            LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap), modifier = Modifier.padding(bottom = WatchLook.under)) { items(shorts, { it.key }) { WatchShortCard(it, onMenu = onMenu, onOpen = nav::openShort) } } }
        part(all.drop(before)); watchTail(feed)
    } } }
}
private const val PAIR = 2; private const val SHORTS_AFTER = 2; private const val ALMOST = 90
/** The names YouTube gives these tabs of a channel. */
internal const val POSTS_TITLE = "Posts"; internal const val SHORTS_TITLE = "Shorts"
private const val SHORTS_TAB = "EgZzaG9ydHPyBgUKA5oBAA%3D%3D"; private const val SHORTS_MARK = "EgZzaG9ydH"

/** Blue words that lead somewhere, without a ground. */
@Composable internal fun Blue(words: String, tag: String, onClick: () -> Unit) = Box(Modifier.heightIn(min = WatchLook.touch).clip(RoundedCornerShape(WatchLook.chipCorner)).clickable(role = Role.Button) { uiHaptic(); onClick() }.padding(horizontal = WatchLook.edge).testTag(tag), contentAlignment = Alignment.Center) { Text(words, color = WatchLook.accent, style = WatchLook.button, maxLines = 1) }
/** A grey button as wide as it is given room. */
@Composable internal fun GreyPill(words: String, tag: String, modifier: Modifier = Modifier, icon: ImageVector? = null, arrow: Boolean = false, onClick: () -> Unit) = Box(modifier.heightIn(min = WatchLook.touch).clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { uiHaptic(); onClick() }.testTag(tag), contentAlignment = Alignment.Center) {
    Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.pairHigh).clip(CircleShape).background(WatchLook.pill).padding(horizontal = WatchLook.badgeEdge), Arrangement.spacedBy(WatchLook.gap, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, tint = White, modifier = Modifier.size(WatchLook.card)); Text(words, color = White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis); if (arrow) Icon(Icons.Rounded.KeyboardArrowDown, null, tint = White, modifier = Modifier.size(WatchLook.card)) } }

/** Everyone who is followed, one under another. */
@Composable internal fun WatchChannelsScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) {
    val list = rememberLazyListState(); val known = followedChannels(model); var named by rememberSaveable { mutableStateOf(false) }; var ordering by remember { mutableStateOf(false) }; var asked by remember { mutableStateOf<WatchChannel?>(null) }
    val all = remember(known, named) { known.orEmpty().let { if (named) it.sortedBy { one -> one.name.lowercase() } else it } }
    UnderBars(list, padding, stays = true, bars = { WatchTop(string(R.string.watch_all_subs), "watch_channels_title", nav::back) { WatchRound(WatchSigns.Seek, string(R.string.search), "watch_channels_search") { nav.choose(WatchRoot.Search) } } }) { under -> LazyColumn(Modifier.fillMaxSize().testTag("watch_channels"), list, under) {
        item("order") { Box(Modifier.padding(horizontal = WatchLook.edge)) { WatchChip(string(if (named) R.string.watch_you_a_z else R.string.watch_subs_order_relevant), false, "watch_channels_order", arrow = true) { ordering = true } } }
        if (known == null) { item("waiting") { WatchRowsWaiting() }; return@LazyColumn }
        items(all, { it.key }) { one -> Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.menuRow).clickable(role = Role.Button) { uiHaptic(); nav.open(WatchRoute.Channel(one.id, one.name)) }.padding(start = WatchLook.edge).testTag("watch_channel:${one.id}"), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) {
            WatchFace(one.avatar, one.name, WatchLook.avatar)
            Column(Modifier.weight(1f)) { Text(one.name, color = White, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis); if (one.handle.isNotBlank()) Text(one.handle, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button, onClickLabel = string(R.string.watch_unsubscribe)) { uiHaptic(); asked = one }.padding(end = WatchLook.edge).testTag("watch_channel_more:${one.id}"), contentAlignment = Alignment.Center) { Row(Modifier.heightIn(min = WatchLook.chip).clip(CircleShape).background(WatchLook.pill).padding(horizontal = WatchLook.badgeRise), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.NotificationsNone, string(R.string.watch_subscribed), tint = White, modifier = Modifier.size(WatchLook.card)); Icon(Icons.Rounded.KeyboardArrowDown, null, tint = White, modifier = Modifier.size(WatchLook.card)) } } } }
    } }
    if (ordering) WatchPanel({ ordering = false }) { WatchChoiceRow(string(R.string.watch_subs_order_relevant), !named, "watch_channels_order:relevant") { ordering = false; named = false }; WatchChoiceRow(string(R.string.watch_you_a_z), named, "watch_channels_order:name") { ordering = false; named = true }; Spacer(Modifier.height(WatchLook.gap)) }
    asked?.let { one -> WatchPanel({ asked = null }) { Text(string(R.string.watch_unsubscribe_x, one.name), color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.inset, vertical = WatchLook.gap))
        WatchMenuRow(null, string(R.string.watch_unsubscribe), "watch_unfollow") { asked = null; if (!model.signedIn) model.change { unfollow(model.owner, one.id) } else if (watchActs) model.mine.follow(one, false) }; WatchMenuRow(null, string(R.string.cancel), "watch_unfollow_not") { asked = null }; Spacer(Modifier.height(WatchLook.gap)) } }
}
private const val WRITERS = 12
/** How old a post may be, in minutes, to stand among the videos: a week. */
private const val POSTS_FOR = 10_080L
/** [posts] among [videos], each before the first video that is older than it; [videos] keep the order YouTube gave them. */
internal fun amid(videos: List<WatchVideo>, posts: List<WatchPost>, most: Long): List<WatchItem> { val left = posts.filter { ageOf(it.age) <= most }.distinctBy { it.id }.sortedBy { ageOf(it.age) }.toMutableList()
    return buildList { videos.forEach { video -> if (!video.live && !video.upcoming) while (left.isNotEmpty() && ageOf(left.first().age) <= ageOf(video.age)) add(left.removeAt(0)); add(video) }; addAll(left) } }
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
