package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.R
import com.musicglass.personal.RiffShell
import com.musicglass.personal.hapticClick
import com.musicglass.personal.string

/** A hashtag, by its words without the sign; " shorts" behind them opens it at its Shorts. */
@Composable internal fun WatchHashtagScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val word = route.id.substringBefore(' ').removePrefix("#"); val first = remember(route.id) { hashtagRef(word, shorts = route.id.endsWith(" shorts")) }
    val tabs = listOf(PlaceTab(string(R.string.all), hashtagRef(word), !route.id.endsWith(" shorts")), PlaceTab(string(R.string.watch_shorts), hashtagRef(word, shorts = true), route.id.endsWith(" shorts")))
    WatchPlacePage(first, "#$word", "watch_hashtag_page", model, nav, padding, onMenu, tabs)
}

/** One of YouTube's places, by its browse id. */
@Composable internal fun WatchPlaceScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val ref = remember(route.id) { PlaceRef.of(route.id) }
    if (ref == null) UnderTop(route.title, "watch_place_title", nav, padding, "watch_place") { item("none") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) } }
    else WatchPlacePage(ref, route.title, "watch_place", model, nav, padding, onMenu)
}

/** Films to rent or buy. Riff plays none of them and sells none: it shows what there is, and leads to YouTube's own page. */
@Composable internal fun WatchFilmsScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val ref = remember(route.id) { PlaceRef.of(route.id) ?: PlaceKind.Movies.first }
    WatchPlacePage(ref, route.title.ifBlank { string(R.string.watch_place_films) }, "watch_films", model, nav, padding, onMenu, note = string(R.string.watch_films_help))
}

/** The small games YouTube has. */
@Composable internal fun WatchGamesScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val ref = remember(route.id) { PlaceRef.of(route.id) ?: PlaceKind.Games.first }
    WatchPlacePage(ref, route.title.ifBlank { string(R.string.watch_place_games) }, "watch_games", model, nav, padding, onMenu)
}

/**
 * The page all places share: its name, YouTube's words over it, the chips under those, and what it holds. [tabs] stand in the
 * place of those YouTube names, and [note] says what has to be known before anything is tapped.
 */
@Composable internal fun WatchPlacePage(first: PlaceRef, title: String, tag: String, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit, tabs: List<PlaceTab> = emptyList(), note: String = "") {
    val known = model.catalog.places.facts; var tab by rememberSaveable(first.saved) { mutableStateOf<String?>(null) }; val ref = remember(first, tab) { tab?.let { PlaceRef.of(it) } ?: first }
    val words = tabs.ifEmpty { known[first.saved]?.tabs?.takeIf { it.size > 1 }.orEmpty() }; val facts = known[ref.saved]
    val chosen = words.firstOrNull { it.ref.saved == tab } ?: words.firstOrNull { it.selected }.takeIf { tab == null }
    val whole = remember(model, ref) { model.feed("place:${ref.saved}") { token -> model.catalog.placePage(ref, token) } }
    var topic by rememberSaveable(ref.saved) { mutableStateOf<String?>(null) }
    val way = topic?.let { name -> whole.page?.topics?.firstOrNull { it.title == name }?.token }
    val feed = if (way == null) whole else remember(model, ref, topic) { model.feed("place:${ref.saved}:$topic") { token -> model.catalog.placePage(ref, token ?: way) } }
    LaunchedEffect(whole) { whole.start() }; LaunchedEffect(feed) { feed.start() }
    val list = rememberLazyListState(); LoadsMore(list, feed)
    // Another word over the page begins at its top; coming back to the page does not.
    val shown = "${ref.saved}:${topic.orEmpty()}"; var was by rememberSaveable { mutableStateOf(shown) }; LaunchedEffect(shown) { if (was != shown) { was = shown; list.scrollToItem(0) } }
    val hidden = model.kept(emptySet()) { hidden(model.owner) }
    // Whoever opens the Shorts of a hashtag wants to see them; only a phone without any Shorts goes without.
    val sieve = model.choices.sieve(WatchIn.Search).copy(shorts = !model.choices.on(WatchSwitch.ShowShorts)); val page = remember(feed.page, hidden, sieve) { feed.page?.without(hidden)?.sifted(sieve) }
    val opened = remember(feed) { mutableStateMapOf<Int, Boolean>() }; val topics = whole.page?.topics.orEmpty().filter { it.token != null || it.selected }; val across = postersAcross()
    UnderBars(list, padding, WatchLook.bar + if (words.isEmpty()) RiffShell.none else WatchLook.touch, stays = true, bars = {
        WatchTop(title, "${tag}_title", nav::back) { WatchRound(WatchSigns.Seek, string(R.string.search), "${tag}_search") { nav.choose(WatchRoot.Search) } }
        if (words.isNotEmpty()) WordTabs(words, chosen ?: words.first(), "${tag}_tabs", { it.title }) { tab = it.ref.saved }
    }) { under -> WatchRefresh(feed.loading, { feed.start(again = true) }, under, list = list) { LazyColumn(Modifier.fillMaxSize().testTag(tag), list, under) {
        if (!facts?.line.isNullOrBlank()) item("line") { Text(facts!!.line, color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap)) }
        if (note.isNotBlank()) item("note") { Text(note, color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).testTag("${tag}_note")) }
        if (facts?.instead == true) item("instead") { Text(string(R.string.watch_place_instead), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).testTag("${tag}_instead")) }
        if (topics.size > 1) item("topics") { WatchChips(topics.map { it.title }, topic ?: topics.firstOrNull { it.selected }?.title.orEmpty(), "${tag}_topic", { it }) { name -> topic = name.takeIf { it != topic && topics.firstOrNull { one -> one.title == name }?.selected != true } } }
        if (watchFirst(feed)) return@LazyColumn
        if (page?.items.isNullOrEmpty() && feed.page?.next == null) item("empty") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }
        page?.shelves.orEmpty().forEachIndexed { at, part ->
            val all = facts?.all?.get(part.title)?.let { to -> { nav.open(WatchRoute.More(WatchPageKind.Place, to.saved, part.title)) } }
            val upright = part.items.filterIsInstance<WatchPlaylist>().filter { it.upright }
            if (upright.isNotEmpty() && upright.size == part.items.size) posters(at, part.title, upright, across, model, nav, all) else shelf(at, part, model, nav, onMenu, opened = opened, all = all)
        }
        watchTail(feed)
    } } }
}

/** Every place YouTube sorts its videos into, and over them the feeds the user described. */
@Composable internal fun WatchExploreScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    LaunchedEffect(model) { model.catalog.learnGuide() }; val context = androidx.compose.ui.platform.LocalContext.current
    val guide = model.catalog.places.guide; val places = remember(guide) { placesOf(guide.orEmpty()) }; val own = model.ownFeeds.all
    UnderTop(string(R.string.watch_explore), "watch_explore_title", nav, padding, "watch_explore") {
        items(places.chunked(TILES), { "places:${it.first().tag}" }) { row -> Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap), Arrangement.spacedBy(WatchLook.gap)) {
            row.forEach { one -> PlaceTile(one.title, one.icon, "watch_place:${one.tag}", Modifier.weight(1f)) { nav.open(one.route) } }; repeat(TILES - row.size) { Box(Modifier.weight(1f)) } } }
        item("popular") { Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap), Arrangement.spacedBy(WatchLook.gap)) { PlaceTile(string(R.string.watch_popular), WatchSigns.Flag, "watch_explore_popular", Modifier.weight(1f)) { nav.open(WatchRoute.More(WatchPageKind.Popular)) }; PlaceTile(string(R.string.watch_homes), WatchSigns.Home, "watch_explore_homes", Modifier.weight(1f)) { model.picksHome = true } } }
        item("own") { WatchHeading(string(R.string.watch_feeds), "watch_explore_feeds") }
        items(own, { "own:${it.id}" }) { one -> PlaceTile(one.name, WatchSigns.Star, "watch_explore_own:${one.id}", Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap)) { nav.open(feedRoute(one)) } }
        if (model.signedIn && model.catalog.places.describes) item("describe") { PlaceTile(string(R.string.watch_describe_home), WatchSigns.Open, "watch_explore_describe", Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap)) { toShop(context, model, "https://www.youtube.com/") } }
        item("new") { PlaceTile(string(R.string.watch_feed_new), WatchSigns.Plus, "watch_explore_new", Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap)) { nav.open(WatchRoute.More(WatchPageKind.Feed)) } }
    }
}
private const val TILES = 2
@Composable private fun PlaceTile(title: String, icon: ImageVector, tag: String, modifier: Modifier, onOpen: () -> Unit) = Row(modifier.fillMaxWidth().heightIn(min = WatchLook.setRow).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.pill).clickable(role = Role.Button, onClick = hapticClick(onOpen)).padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).testTag(tag), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) {
    Icon(icon, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon)); Text(title, color = White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis) }

/** The way to Explore from the search, while nothing is typed. */
@Composable internal fun ExploreRow(nav: WatchNav) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button, onClick = hapticClick { nav.open(WatchRoute.More(WatchPageKind.Explore)) }).padding(horizontal = WatchLook.edge).testTag("watch_search_explore"), Arrangement.spacedBy(WatchLook.menuIcon), Alignment.CenterVertically) {
    Icon(Icons.Outlined.Explore, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon)); Text(string(R.string.watch_explore), color = White, style = WatchLook.name, modifier = Modifier.weight(1f)); Icon(WatchSigns.Right, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.menuIcon)) }
