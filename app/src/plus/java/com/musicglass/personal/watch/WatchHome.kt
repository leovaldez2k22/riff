package com.musicglass.personal.watch

import androidx.lifecycle.compose.LifecycleResumeEffect
import com.musicglass.personal.RiffShell
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import androidx.compose.runtime.rememberUpdatedState
import com.musicglass.personal.riffBackdropSource
import com.musicglass.personal.rememberRiffBackdrop
import com.musicglass.personal.LocalPageBackdrop
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.keep.KeepState
import com.musicglass.personal.keep.keptDone
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext

/** Something the phone keeps for this account, read again whenever that changes, and not when something else does. For another account it begins empty, so that nothing of the one before shows even for a moment. */
@Composable internal fun <T> WatchModel.kept(empty: T, read: WatchStore.() -> T): T = key(this, owner) {
    val value by produceState(empty, store, read) { store.follows(read) { value = it ?: empty } }
    value
}

/** Reads now and after every change of what was read, until it is cancelled; null is what could not be read. */
internal suspend fun <T> WatchStore.follows(read: WatchStore.() -> T, into: suspend (T?) -> Unit) { while (true) { val (found, looked) = withContext(Dispatchers.IO) { noting(read) }; into(found); snapshotFlow { outdated(looked) }.first { it } } }

/** What lies behind is drawn already, and shows. */
internal val LocalGroundShows = androidx.compose.runtime.staticCompositionLocalOf { false }
/** The page behind a list: black. */
@Composable internal fun WatchGround(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().then(if (LocalGroundShows.current) Modifier else Modifier.background(WatchLook.ground))) { content() }

/** Asks for the next page a few cards before the end is reached. */
@Composable internal fun LoadsMore(list: LazyListState, feed: WatchFeed) = LaunchedEffect(list, feed) {
    snapshotFlow { list.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - AHEAD } to feed.page?.next }.collect { (near, next) -> if (near && next != null) feed.more() } }
private const val AHEAD = 6

/** The new first page comes in at the top of a list nobody has gone down, and after what is there of another. */
@Composable internal fun KeepsPlace(list: LazyListState, feed: WatchFeed) = SideEffect { feed.goneDown = { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 }; feed.renewed = { list.requestScrollToItem(0) } }
/** Tapping the open tab again: up to the top, and from the top anew. */
@Composable internal fun TapAgain(nav: WatchNav, list: LazyListState, onFresh: () -> Unit) = LaunchedEffect(nav, list) {
    snapshotFlow { nav.again }.drop(1).collect { if (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0) list.animateScrollToItem(0) else onFresh() } }

/** The end of a paged list: turning, failed with a way on, or nothing. */
internal fun LazyListScope.watchTail(feed: WatchFeed) {
    if (feed.page == null) return
    if (feed.failure != null) item("tail") { ContentProblem(feed.failure?.message, feed::retry, Modifier.padding(horizontal = WatchLook.edge)) }
    else if (feed.loading && feed.page?.next != null) item("tail") { Box(Modifier.fillMaxWidth().padding(WatchLook.under), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(WatchLook.menuIcon), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) } }
}
/** Before the first page is there. True when it said something. */
internal fun LazyListScope.watchFirst(feed: WatchFeed, small: Boolean = false): Boolean {
    if (feed.page != null) return false
    item("first") { if (feed.failure != null) ContentProblem(feed.failure?.message, feed::retry, Modifier.padding(horizontal = WatchLook.edge)) else if (small) WatchRowsWaiting() else WatchWaiting() }
    return true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun WatchHomeScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues, onListen: () -> Unit, onMenu: (WatchVideo) -> Unit) {
    val choosing = !model.signedIn && model.topicsChosen.size < LEAST_TOPICS && model.profile() == null
    var topic by rememberSaveable { mutableStateOf<String?>(null) }
    val profile = model.profile(); val focus = model.choices.focusing
    val home = remember(model, model.topicsChosen, profile) { profile?.let { model.own(it.feed) } ?: model.home() }; LaunchedEffect(profile) { if (profile != null) topic = null }
    val feed = topic?.let { chosen -> topicFeed(model, home, chosen) } ?: home
    val list = rememberLazyListState(); val all = keptDone()
    // Without internet Home has nothing of its own, but what is kept on the phone still plays.
    val here = remember(all) { all.filter { it.film && !it.phone }.sortedByDescending { it.at }.map { it.asKeptVideo() } }
    LaunchedEffect(feed, choosing, focus) { if (!choosing && !focus) feed.start() }
    KeepsPlace(list, feed); LoadsMore(list, feed); TapAgain(nav, list) { feed.start(again = true) }
    SideEffect { feed.refused = { model.notice(it.message ?: string(R.string.youtube_music_could_not_load_this_content)) } }; LifecycleResumeEffect(feed, choosing, focus) { if (!choosing && !focus) feed.startOld(); onPauseOrDispose { } }
    val hidden = model.kept(emptySet()) { hidden(model.owner) }
    val places = model.kept(emptyList()) { places(model.owner, CONTINUE_LOOKED) }
    val begun = remember(places) { places.filter { !it.finished && it.lengthMs > SHORT_MS }.map { it.video }.take(CONTINUE_SHOWN) }
    val sieve = model.choices.sieve(WatchIn.Home); val goesOn = begun.isNotEmpty() && model.choices.on(WatchSwitch.Continue); val goesFirst = model.choices.on(WatchSwitch.ContinueFirst)
    val page = remember(feed.page, hidden, sieve) { feed.page?.without(hidden)?.sifted(sieve) }
    val news = model.choices.on(WatchSwitch.HomeNews); val rows = model.choices.on(WatchSwitch.HomeRows); val parts = remember(page, news, rows) { page.homeParts(news, rows) }; val videos = parts.videos; val given = remember(page) { page?.items.orEmpty().filterIsInstance<WatchShort>() }
    // YouTube's own Home brings Shorts only now and then, and a Home made from subjects none: then those of the Shorts tab stand here.
    val picked = remember(model) { model.shorts() }; val fills = topic == null && !choosing && page != null && given.isEmpty() && model.choices.shortsIn(WatchIn.Home); LaunchedEffect(picked, fills) { if (fills) picked.start() }
    val shorts = remember(given, fills, picked.page, hidden, sieve) { given.ifEmpty { picked.page?.takeIf { fills }?.without(hidden)?.sifted(sieve)?.items.orEmpty().filterIsInstance<WatchShort>().take(SHORTS_SHOWN) } }
    // Once Home rests, the first Shorts are looked up, so that opening them does not wait.
    val soon by rememberUpdatedState(shorts); LaunchedEffect(picked, page != null) { if (page == null || !model.choices.on(WatchSwitch.ShowShorts)) return@LaunchedEffect; delay(SHORTS_SOON_MS); picked.start(); val first = snapshotFlow { picked.page }.first { it != null }?.without(hidden)?.items.orEmpty().filterIsInstance<WatchShort>().take(1)
        if (!model.shortPlays) model.readyShorts(null, (first + soon.take(1)).distinctBy { it.id }) }
    val topics = if (profile != null || focus) emptyList() else if (model.signedIn) home.page?.topics.orEmpty().filter { it.token != null || it.selected }.map { it.title } else model.topicsChosen.map { string(it.label) }
    val limit = model.choices.pick(WatchPick.Break); var anyway by rememberSaveable { mutableStateOf(false) }; val rests = limit > 0 && model.choices.opened() >= limit && !anyway
    val beside = cardsBeside()
    val preview = rememberPreview(model, list, model.open || rests || choosing || playsNow(model), rememberMovable(videos))
    val withChips = !choosing && !rests
    CompositionLocalProvider(LocalPreview provides preview) { UnderBars(list, padding, WatchLook.bar + if (withChips) WatchLook.touch else RiffShell.none, bars = {
        WatchMainBar(model, nav, "watch_home_title", onListen)
        if (withChips) HomeChips(model, nav, topics, topic) { topic = it }
    }) { under ->
        WatchRefresh(feed.loading, { if (!choosing && !focus) feed.start(again = true) }, under, turns = feed.refreshing) {
            LazyColumn(Modifier.fillMaxSize().testTag("watch_home"), state = list, contentPadding = under) {
                if (focus) { item("focus") { FocusCard(model, nav) }; return@LazyColumn }
                if (choosing) { item("topics") { TopicPicker(model) }; return@LazyColumn }
                if (rests) { item("rests") { Column(Modifier.fillMaxWidth().padding(WatchLook.edge).testTag("watch_rests"), verticalArrangement = Arrangement.spacedBy(WatchLook.edge)) { Text(string(R.string.watch_rests, quantity(R.plurals.watch_videos, model.choices.opened())), color = White, style = WatchLook.heading); Text(string(R.string.watch_rests_help), color = WatchLook.dim, style = WatchLook.body)
                    PillAction(WatchSigns.Tick, string(R.string.watch_rests_anyway), "watch_rests_anyway") { anyway = true } } }; return@LazyColumn }
                if (watchFirst(feed)) { if (feed.failure != null && here.isNotEmpty()) { item("kept") { WatchHeading(string(R.string.watch_downloads), "watch_home_kept") { nav.open(WatchRoute.Server("kept")) } }; items(here, { "kept:${it.id}" }) { WatchRow(it, model::play, onMenu) } }; return@LazyColumn }
                if (videos.isEmpty() && shorts.isEmpty() && parts.rows.isEmpty()) item("empty") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }
                @Composable fun card(video: WatchVideo) = WatchCard(video, { nav.show(it, model, preview?.placeOf(it.id, begun.any { old -> old.id == video.id }) ?: 0L) }, onMenu)
                cards(videos.take(beside), beside) { card(it) }
                fun shortsRow() { if (shorts.isNotEmpty()) item("shorts") { WatchHeading(string(R.string.watch_shorts), "watch_home_shorts", WatchSigns.ShortsOn) { nav.choose(WatchRoot.Shorts) }
                    LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap), modifier = Modifier.padding(bottom = WatchLook.under)) { items(shorts, { it.key }) { LaunchedEffect(it.id) { model.learn(it) }; WatchShortCard(model.named(it), onMenu = onMenu, onOpen = nav::openShort) } } } }
                fun continueRow() { if (topic == null && goesOn) item("continue") { WatchHeading(string(R.string.watch_continue), "watch_home_continue") { nav.open(WatchRoute.History) }
                    LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), modifier = Modifier.padding(bottom = WatchLook.under)) { items(begun, { it.key }) { WatchContinueCard(it, model::play, onMenu) } } } }
                if (goesFirst) { continueRow(); shortsRow() } else { shortsRow(); continueRow() }
                var done = minOf(beside, videos.size)
                parts.rows.forEach { row -> val to = ((row.after + beside - 1) / beside * beside).coerceIn(done, videos.size); cards(videos.subList(done, to), beside) { card(it) }; done = to
                    item("row:${row.key}") { WatchHeading(row.title.ifBlank { string(if (row.kind == ShelfKind.News) R.string.watch_home_news else R.string.watch_home_row) }, "watch_home_row:${row.kind}", onAll = if (row.kind == ShelfKind.News) ({ nav.open(PlaceKind.News.route()) }) else null)
                        LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), modifier = Modifier.padding(bottom = WatchLook.under)) { items(row.videos, { it.key }) { WatchContinueCard(it, model::play, onMenu) } } } }
                cards(videos.drop(done), beside) { card(it) }
                watchTail(feed)
            }
        }
    } }
}
/** A row YouTube puts between the videos of Home, as "Breaking news"; it stands [after] so many of them. */
@Immutable internal data class HomeRow(val title: String, val kind: ShelfKind, val videos: List<WatchVideo>, val after: Int) { val key get() = "$kind:$title:${videos.first().id}" }
@Immutable internal data class HomeParts(val videos: List<WatchVideo>, val rows: List<HomeRow>)
/**
 * Home's videos, and apart from them what YouTube sends in rows with a name: among the others nothing would say that these are
 * the news of the hour (owner, 28 December). What is switched off is left out altogether.
 */
internal fun WatchPage?.homeParts(news: Boolean, others: Boolean): HomeParts { val videos = mutableListOf<WatchVideo>(); val rows = mutableListOf<HomeRow>()
    this?.shelves.orEmpty().forEach { shelf -> val own = shelf.items.filterIsInstance<WatchVideo>(); val kind = shelf.section
        if (kind == null) videos += own else if (own.isNotEmpty() && (if (kind == ShelfKind.News) news else others)) rows += HomeRow(shelf.title, kind, own, videos.size) }
    return HomeParts(videos, rows) }
/** A Short is not something to come back to. */
internal const val SHORT_MS = 180_000L
private const val SHORTS_SHOWN = 14; private const val CONTINUE_LOOKED = 40; private const val CONTINUE_SHOWN = 12
private const val SHORTS_SOON_MS = 2_500L
internal fun WatchShort.asVideo() = WatchVideo(id, title, views = views, channelId = channelId)

private fun topicFeed(model: WatchModel, home: WatchFeed, chosen: String): WatchFeed? =
    if (model.signedIn) home.page?.topics?.firstOrNull { it.title == chosen }?.token?.let { first -> model.feed("home:$chosen") { token -> val place = if (token == null) PlaceRef.ofToken(first) else null; if (place != null) model.catalog.placePage(place) else model.catalog.list(WatchList.Home, token ?: first) } }
    else model.topicsChosen.firstOrNull { string(it.label) == chosen }?.let { subject -> model.feed("home:$chosen") { token -> model.catalog.search(subject.words, WatchFilter.All, token).map { it.page } } }

/** Signed out and new: at least three subjects make the first Home. */
@Composable private fun TopicPicker(model: WatchModel) = Column(Modifier.fillMaxWidth().padding(top = WatchLook.gap).testTag("watch_topics"), verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
    Text(string(R.string.watch_pick_title), color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.edge)); Text(string(R.string.watch_pick_body), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge)); TopicChoice(model) {}
}
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun TopicChoice(model: WatchModel, onDone: () -> Unit) {
    var picked by remember { mutableStateOf(model.topicsChosen) }
    Column(Modifier.fillMaxWidth().padding(WatchLook.edge), verticalArrangement = Arrangement.spacedBy(WatchLook.edge)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { WatchSubject.entries.forEach { one -> WatchChip(string(one.label), one in picked, "watch_pick:${one.name}") { picked = if (one in picked) picked - one else picked + one } } }
        PillAction(WatchSigns.Tick, if (picked.size < LEAST_TOPICS) string(R.string.watch_pick_more, LEAST_TOPICS - picked.size) else string(R.string.watch_pick_done), "watch_pick_done", light = true, enabled = picked.size >= LEAST_TOPICS) { model.chooseTopics(picked); onDone() }
    }
}
