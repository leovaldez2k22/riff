package com.musicglass.personal.watch

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.string
import kotlin.math.abs
import kotlinx.coroutines.launch

/*
 * The tabs of a channel, side by side. The head goes away before the open tab begins to scroll, and comes back once that one is at its top again.
 * Each tab is a list of its own, so each keeps its place; what is in one is asked for when it comes to rest there, not while it passes by.
 */

/** What the page around the tabs has to know of one that is there. */
@Stable internal class OpenTab(val list: LazyListState, val feed: WatchFeed)
@Stable internal class ChannelTabs(val head: LazyListState) {
    val open = mutableStateMapOf<String, OpenTab>(); var shown by mutableStateOf<String?>(null); val now: OpenTab? get() = shown?.let(open::get)
    /** Between the head's list and the open tab's: on the way up the head goes first. */
    val inner = object : NestedScrollConnection { override fun onPreScroll(available: Offset, source: NestedScrollSource) = if (available.y < 0f) Offset(0f, -head.dispatchRawDelta(-available.y)) else Offset.Zero }
    /** A movement that began on the head goes on in the tab once the head is gone. */
    val outer = object : NestedScrollConnection { override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = if (available.y < 0f) Offset(0f, -(now?.list?.dispatchRawDelta(-available.y) ?: 0f)) else Offset.Zero }
}
/** A row that moves sideways keeps the whole movement, also what is left over at its end; one that cannot move lets the tab turn. */
private class RowsOwn : NestedScrollConnection { var moved = false
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (consumed.x != 0f) moved = true; return if (moved) Offset(available.x, 0f) else Offset.Zero }
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = if (moved) Velocity(available.x, 0f) else Velocity.Zero }

/** All tabs as pages of [high]. With reduced motion a swipe puts the next one there at once. */
@Composable internal fun ChannelPages(tabs: List<WatchTab>, pager: PagerState, state: ChannelTabs, high: Dp, page: WatchChannelPage, model: WatchModel, nav: WatchNav, bottom: Dp, onMenu: (WatchVideo) -> Unit) {
    val still = LocalMotionPolicy.current.reduced; val scope = rememberCoroutineScope(); val back = LocalLayoutDirection.current == LayoutDirection.Rtl
    val turns = if (!still) Modifier else Modifier.pointerInput(pager, tabs, back) { var far = 0f
        detectHorizontalDragGestures(onDragStart = { far = 0f }, onDragEnd = { if (abs(far) > WatchLook.touch.toPx()) scope.launch { pager.scrollToPage((pager.currentPage + if (far < 0 != back) 1 else -1).coerceIn(tabs.indices)) } }) { _, by -> far += by } }
    HorizontalPager(pager, Modifier.fillMaxWidth().height(high).nestedScroll(state.inner).then(turns).testTag("watch_channel_pages"), userScrollEnabled = !still, key = { tabs[it].title }) { at ->
        val rows = remember { RowsOwn() }
        Box(Modifier.fillMaxSize().nestedScroll(rows).pointerInput(rows) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); rows.moved = false } }) { ChannelTab(tabs[at], pager.settledPage == at || pager.targetPage == at && !pager.isScrollInProgress, state, page, model, nav, bottom, onMenu) } }
}

@Composable private fun ChannelTab(tab: WatchTab, here: Boolean, state: ChannelTabs, page: WatchChannelPage, model: WatchModel, nav: WatchNav, bottom: Dp, onMenu: (WatchVideo) -> Unit) { val id = page.channel.id; val list = rememberLazyListState(); val opened = remember(id) { mutableStateMapOf<Int, Boolean>() }
    // The tab it opens with came with the page; asked for again, it is asked for like the others.
    val first = remember(page, tab) { var given = !tab.selected; model.feed("channel:$id:${tab.params}") { token -> if (token != null) model.catalog.more(token).map { it.by(page.channel) } else if (!given) { given = true; Result.success(page.page) } else model.catalog.channel(id, tab.params).map { it.page } } }
    // The orders come with the tab as it opens; what one of them brings no longer names them.
    var order by rememberSaveable { mutableStateOf<String?>(null) }; val orders = first.page?.topics.orEmpty(); val ordered = orders.firstOrNull { it.title == order } ?: orders.firstOrNull { it.selected }
    val feed = if (ordered == null || ordered.selected) first else remember(page, tab, ordered) { model.feed("channel:$id:${tab.params}:${ordered.title}") { token -> model.catalog.more(token ?: ordered.token!!).map { it.by(page.channel) } } }
    LaunchedEffect(first, here) { if (here) first.start() }; LaunchedEffect(feed, here) { if (here) feed.start() }; if (here) LoadsMore(list, feed)
    DisposableEffect(state, list, feed) { val mine = OpenTab(list, feed); state.open[tab.title] = mine; onDispose { if (state.open[tab.title] === mine) state.open.remove(tab.title) } }
    LazyColumn(Modifier.fillMaxSize().comesIn(ordered?.title, orders.indexOf(ordered).takeIf { it >= 0 }) { list.under("orders") }.testTag("watch_channel_list:${tab.title}"), list, PaddingValues(bottom = bottom)) {
        if (orders.size > 1 && ordered != null) item("orders") { WatchChips(orders, ordered, "watch_channel_order", { it.title }) { order = it.title } }
        if (watchFirst(feed)) return@LazyColumn
        val shelves = feed.page?.sifted(model.choices.sieve(WatchIn.Channel))?.shelves.orEmpty(); if (shelves.isEmpty()) item("empty") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }
        shelves.forEachIndexed { i, one -> shelf(i, one, model, nav, onMenu, of = id, opened) }; watchTail(feed)
    }
}

/** To the tab that was tapped: it glides there, or is there at once. */
internal suspend fun PagerState.turnTo(at: Int, motion: com.musicglass.personal.MotionPolicy) = if (motion.reduced) scrollToPage(at) else animateScrollToPage(at, animationSpec = GlassMotion.settle(motion))
