package com.musicglass.personal

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Load the next page when the list is this close to its end. */
internal const val SHELF_PREFETCH_ITEMS = 6

/** How "See all" was left, for as long as it is the same artist's. */
private object ShelfMemory { var artist = ""; var posters: Boolean? = null; var order = RecordOrder.Popular }

/**
 * An artist's "See all": every album, single and EP, as a field of covers to drag (Drift) or as a wall of posters.
 * Song lists ("VL…") open as an ordinary collection instead (ShellModel.openArtistShelf).
 */
@Composable
internal fun ArtistShelfScreen(model: ShellModel, bottom: Dp, route: Route.ArtistShelf, provider: YouTubeMusicProvider,
    playback: PlaybackGateway, onNotice: (String) -> Unit) {
    val more = remember(route) { ProviderMoreEndpoint(route.browseId, route.params) }
    val scope = rememberCoroutineScope()
    val details = remember(route, provider.authRevision) { RecordDetails { provider.completeCollection(it) } }
    val now by remember(playback) { derivedStateOf { playback.state.mediaId.removePrefix("yt:") to playback.state.playing } }
    RecordWallPage(route, bottom, provider.authRevision, details, now.first, now.second, loadPage = { provider.artistShelfPage(more, it) }, onBack = model::back,
        onOpen = { card -> openCatalogCard(model, card) { scope.launch { playRealTrack(provider, playback, it, onNotice) } } },
        onPlay = { card, at -> scope.launch { details.play(card, at, playback, onNotice) } }, onSignIn = { model.push(Route.Account) })
}

/** The screen without its provider: [loadPage] answers one page for a token, null for the first. */
@Composable
internal fun RecordWallPage(route: Route.ArtistShelf, bottom: Dp, revision: Any?, details: RecordDetails, playingId: String?, playing: Boolean, loadPage: suspend (String?) -> Result<CatalogPage>,
    onBack: () -> Unit, onOpen: (ProviderHomeCard) -> Unit, onPlay: (ProviderHomeCard, Int?) -> Unit, onSignIn: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val known = ShelfMemory.artist == route.browseId
    // A screen reader reads an ordinary list, so it opens on the wall.
    val low = LocalConfiguration.current.screenHeightDp.dp < RiffPosters.low
    var wantPosters by rememberSaveable(route) { mutableStateOf(ShelfMemory.posters?.takeIf { known } ?: (context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true)) }
    val posters = wantPosters || low
    var orderName by rememberSaveable(route) { mutableStateOf((if (known) ShelfMemory.order else RecordOrder.Popular).name) }
    var kind by rememberSaveable(route) { mutableIntStateOf(-1) }
    val order = RecordOrder.valueOf(orderName)
    val wall = remember(route, revision) { RecordWall(loadPage) }
    var retry by remember { mutableIntStateOf(0) }
    // Colour is worked out from the list that was there before, so it asks YouTube for nothing.
    LaunchedEffect(wall, kind, order, retry) { if (order != RecordOrder.Colour || wall.list == null || kind >= 0 && wall.kind != kind) wall.show(kind.takeIf { it >= 0 }, if (order == RecordOrder.Colour) RecordOrder.Popular else order) }
    SideEffect { ShelfMemory.artist = route.browseId; ShelfMemory.posters = wantPosters; ShelfMemory.order = order }

    val loaded = wall.list?.cards.orEmpty()
    var coloured by remember(wall) { mutableStateOf<Pair<List<ProviderHomeCard>, List<ProviderHomeCard>>?>(null) }
    var done by remember(wall) { mutableFloatStateOf(0f) }
    LaunchedEffect(order, loaded) {
        if (order != RecordOrder.Colour || loaded.isEmpty() || coloured?.first == loaded) return@LaunchedEffect
        done = 0f
        val gate = Semaphore(COLOURS_AT_ONCE); var ready = 0
        val places = coroutineScope { loaded.map { card -> async {
            val place = card.artworkUrl?.let { url -> gate.withPermit { artworkColour(context, smallCover(url, ARTWORK_SAMPLE_PX)!!) } }?.let(::colourPlace) ?: NO_COLOUR
            ready++; done = ready.toFloat() / loaded.size; place } }.map { it.await() } }
        coloured = loaded to loaded.indices.sortedBy { places[it] }.map { loaded[it] }
    }
    val byColour = order == RecordOrder.Colour && coloured?.first == loaded
    val cards = if (byColour) coloured!!.second else loaded
    val page = listOf(wall.kind, wall.order, byColour)
    val drift = rememberDriftState(listOf(wall, page))
    val list = key(page) { rememberLazyListState() }
    val near by remember(drift, list, posters) { derivedStateOf {
        if (posters) (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - SHELF_PREFETCH_ITEMS else DriftLayout.nearEdge(drift.places, drift.at)
    } }
    // Asked for outside the effect: the field moving on must not call a request back.
    // Waits for a page to finish as well, so a page too short to fill the screen brings the next (AND-LIBRARY-01).
    LaunchedEffect(wall, near, byColour) {
        snapshotFlow { if (near && !byColour && !wall.loading && wall.moreProblem == null && wall.problem == null) wall.list?.next else null }.collect { if (it != null) scope.launch { wall.more() } }
    }
    var lifted by remember(wall) { mutableStateOf<ProviderHomeCard?>(null) }
    fun tap(card: ProviderHomeCard) { if (card.kind == CatalogKind.Album) lifted = card else onOpen(card) }
    fun here(card: ProviderHomeCard) = playing && playingId != null && details.page(card)?.albumTracks?.any { it.videoId == playingId } == true

    // Under "Albums" every record is one, so its year is enough.
    fun about(card: ProviderHomeCard) = card.facts?.year?.takeIf { wall.kinds.size > 1 && wall.kind == 0 }?.toString() ?: recordLine(card, null)
    val front = cards.getOrNull(if (posters) 0 else drift.middle)
    val tone = rememberPageTone(front?.artworkUrl)
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val top = status + RiffPosters.head
    Box(Modifier.fillMaxSize().drawBehind { drawRect(tone.value); if (!posters) drawRect(Brush.radialGradient(0f to Color.White.copy(alpha = .1f), .45f to Color.Transparent, 1f to Color.Black.copy(alpha = .4f))) }.testTag("artist_shelf")) {
        val problem = wall.problem
        when {
            cards.isEmpty() && problem != null -> Box(Modifier.padding(top = top, start = RiffArtist.edge, end = RiffArtist.edge)) { ContentProblem(problem, onRetry = { retry++ }, onSignIn = onSignIn) }
            cards.isEmpty() && wall.loading -> Box(Modifier.padding(top = top, start = RiffArtist.edge, end = RiffArtist.edge)) { ListSkeleton(string(R.string.loading_from_youtube_music)) }
            cards.isEmpty() -> Box(Modifier.padding(top = top, start = RiffArtist.edge, end = RiffArtist.edge)) { ContentEmpty(string(R.string.nothing_more_here)) }
            posters -> RecordPosters(wall, cards, order == RecordOrder.Title || byColour, when (wall.order.takeUnless { byColour }) { RecordOrder.Popular -> string(R.string.most_popular); RecordOrder.Newest -> string(R.string.latest); else -> "" }, list, top, bottom,
                ::about, ::here, ::tap, { uiHaptic(); onPlay(it, null) }) { scope.launch { wall.more() } }
            else -> {
                fun line(i: Int) = listOfNotNull(about(cards[i]).ifBlank { null }, if (byColour || wall.order != RecordOrder.Popular) null else if (i == 0) string(R.string.most_popular) else string(R.string.x_most_popular, ordinal(i + 1))).joinToString(" · ")
                DriftField(drift, cards, Modifier.fillMaxSize(), top = top, bottom = bottom + RiffPosters.caption, describe = { i -> cards.getOrNull(i)?.let { it.title + ", " + line(i) }.orEmpty() }) { tap(cards[it]) }
                front?.let { card -> Caption(card, line(drift.middle), here(card), wall.moreProblem, bottom, { uiHaptic(); onPlay(card, null) }) { scope.launch { wall.more() } } }
            }
        }
        val kindName = wall.kinds.getOrNull(wall.kind)?.title ?: route.title.substringBefore(" · ")
        val artist = route.title.substringAfter(" · ", "")
        val count = if (cards.isEmpty()) "" else "${loaded.size}${if (wall.list?.next != null) "+" else ""}"
        WallHead(kindName, listOf(artist, count).filter(String::isNotBlank).joinToString(" · "), posters, tone, wall, order, if (order == RecordOrder.Colour && !byColour) done else null, problem?.takeIf { cards.isNotEmpty() }, onBack,
            onView = if (low) null else ({ uiHaptic(HapticCue.Selection); wantPosters = !posters; if (!wantPosters && order == RecordOrder.Title) orderName = RecordOrder.Popular.name }),
            onKind = { uiHaptic(HapticCue.Selection); kind = it }, onOrder = { orderName = it.name }, onRetry = { retry++ })
    }
    lifted?.let { card -> RecordCard(card, details, playingId, playing, { onPlay(card, it) }, { onOpen(card) }) { lifted = null } }
}
private const val COLOURS_AT_ONCE = 4
/** Records without a cover stand after every colour. */
private const val NO_COLOUR = 20f

@Composable private fun BoxScope.Caption(card: ProviderHomeCard, line: String, on: Boolean, problem: String?, bottom: Dp, onPlay: () -> Unit, onMore: () -> Unit) {
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().drawBehind { drawRect(Brush.verticalGradient(0f to Color.Transparent, .5f to Color.Black.copy(alpha = .5f), 1f to Color.Black.copy(alpha = .62f))) }
        .padding(start = RiffArtist.edge, end = RiffArtist.edge, top = RiffPosters.captionTop, bottom = bottom + RiffSpace.rowPad), horizontalAlignment = Alignment.CenterHorizontally) {
        if (problem != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(problem, color = White, style = RiffArtist.small, modifier = Modifier.weight(1f, false))
            TextButton(hapticClick(onMore), Modifier.testTag("artist_shelf_retry")) { Text(string(R.string.try_again), color = White) }
        }
        Row(Modifier.widthIn(max = RiffArtist.widest), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = RiffSpace.rowGap)) {
                Text(card.title, color = White, style = RiffArtist.heads, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("drift_title"))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap)) {
                    if (card.facts?.explicit == true) ExplicitMark()
                    Text(line, color = PageColour.dim, style = RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("drift_line"))
                }
            }
            RoundAction(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (on) R.string.pause else R.string.play), "drift_play", light = true, onClick = onPlay)
        }
    }
}

@Composable private fun WallHead(title: String, line: String, posters: Boolean, tone: State<Color>, wall: RecordWall, order: RecordOrder, progress: Float?, problem: String?,
    onBack: () -> Unit, onView: (() -> Unit)?, onKind: (Int) -> Unit, onOrder: (RecordOrder) -> Unit, onRetry: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().drawBehind {
        if (posters) drawRect(tone.value.copy(alpha = .95f)) else drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = .5f), 1f to Color.Transparent))
    }.statusBarsPadding().padding(horizontal = RiffSpace.rowGap).padding(bottom = RiffSpace.item)) {
        Row(Modifier.heightIn(min = RiffArtist.bar), verticalAlignment = Alignment.CenterVertically) {
            RoundAction(Icons.AutoMirrored.Filled.ArrowBack, string(R.string.back), "artist_shelf_back", size = RiffSpace.touch, onClick = hapticClick(onBack))
            Column(Modifier.weight(1f).padding(horizontal = RiffSpace.rowPad)) {
                Text(title, color = White, style = RiffArtist.heads, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                if (line.isNotBlank()) Text(line, color = PageColour.dim, style = RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("artist_shelf_count"))
            }
            if (onView != null) RoundAction(if (posters) Icons.Rounded.BubbleChart else Icons.Rounded.GridView, string(if (posters) R.string.show_as_field else R.string.show_as_posters), "artist_shelf_view", size = RiffSpace.touch, onClick = onView)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = RiffSpace.item), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                if (wall.kinds.size > 1) wall.kinds.forEachIndexed { i, kind -> ChoiceChip(kind.title, i == wall.kind, "artist_shelf_kind_$i") { onKind(i) } }
            }
            val orders = RecordOrder.entries.filter { (it != RecordOrder.Title || posters) && wall.offers(it) }
            if (wall.list?.cards.orEmpty().size > 1 && orders.size > 1) Box {
                val name = string(orderName(order))
                Row(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).clickable(role = Role.DropdownList) { uiHaptic(); menu = true }.padding(horizontal = RiffSpace.rowGap)
                    .semantics(mergeDescendants = true) { contentDescription = string(R.string.sort_x, name) }.testTag("artist_shelf_sort"), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = White, style = RiffArtist.title)
                    if (progress != null) CircularProgressIndicator({ progress }, Modifier.padding(start = RiffSpace.chipGap).size(RiffPosters.busy), color = White, trackColor = White.copy(alpha = .25f), strokeWidth = RiffSpace.progressLine)
                    else Icon(Icons.Rounded.KeyboardArrowDown, null, tint = White)
                }
                SongActionMenu(menu, { menu = false }) { orders.forEach { o ->
                    DropdownMenuItem({ Text(string(orderName(o)), color = White, style = RiffMenu.text) }, { uiHaptic(HapticCue.Selection); menu = false; onOrder(o) }, Modifier.heightIn(min = RiffMenu.row).semantics { selected = o == order }.testTag("order_${o.name}"),
                        trailingIcon = if (o == order) ({ Icon(Icons.Rounded.Check, null, tint = White) }) else null) } }
            }
        }
        if (problem != null) Row(Modifier.padding(start = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
            Text(problem, color = White, style = RiffArtist.small, modifier = Modifier.weight(1f))
            TextButton(hapticClick(onRetry), Modifier.testTag("artist_shelf_again")) { Text(string(R.string.try_again), color = White) }
        }
    }
}
private fun orderName(order: RecordOrder) = when (order) {
    RecordOrder.Popular -> R.string.order_popular; RecordOrder.Newest -> R.string.order_newest; RecordOrder.Title -> R.string.order_title; RecordOrder.Colour -> R.string.order_colour }

/** "Albums · Artist name", so the screen says whose albums they are; just the shelf's title when the artist is unknown. */
internal fun artistShelfTitle(shelfTitle: String, artist: String): String =
    if (artist.isBlank() || shelfTitle.contains(artist, ignoreCase = true)) shelfTitle else "$shelfTitle · $artist"
