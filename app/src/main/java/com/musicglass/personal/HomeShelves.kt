package com.musicglass.personal

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min

/** How a shelf is laid out. */
internal enum class HomeShelfKind { Mixes, QuickPicks, Forgotten, Albums, Songs, Wide, Covers }

/** Riff asks YouTube in English, so these few shelves are known by name. Every other shelf goes by what is in it. */
internal object HomeShelfNames {
    private val mixes = listOf("mixed for you", "mixes for you", "your mixes")
    private const val QUICK = "quick picks"; private const val FORGOTTEN = "forgotten fav"; private const val ALBUMS = "albums for you"
    const val LISTEN_AGAIN = "listen again"
    fun kindOf(title: String): HomeShelfKind? = when {
        title.contains(QUICK, true) -> HomeShelfKind.QuickPicks
        title.contains(FORGOTTEN, true) -> HomeShelfKind.Forgotten
        title.contains(ALBUMS, true) -> HomeShelfKind.Albums
        mixes.any { title.contains(it, true) } -> HomeShelfKind.Mixes
        else -> null
    }
}

internal fun homeShelfKind(shelf: ProviderHomeSection): HomeShelfKind {
    val songs = shelf.cards.count { it.track() != null && !it.musicVideo && it.kind != CatalogKind.Live }; val wide = shelf.cards.count { it.musicVideo || it.facts?.wide == true || it.kind == CatalogKind.Live }
    val byContent = when { songs * 2 > shelf.cards.size -> HomeShelfKind.Songs; wide * 2 > shelf.cards.size -> HomeShelfKind.Wide; else -> HomeShelfKind.Covers }
    // A name only counts where the cards are what it promises: rows of songs need songs.
    return when (val named = HomeShelfNames.kindOf(shelf.title)) {
        HomeShelfKind.QuickPicks, HomeShelfKind.Forgotten -> if (byContent == HomeShelfKind.Songs) named else byContent
        null -> byContent
        else -> named
    }
}

/**
 * Mixes, quick picks, forgotten favourites and albums first; then YouTube's own shelves in YouTube's order. Riff+ has mixes of its
 * own in front ([ownMixes]), so there YouTube's stay among the rest.
 */
/**
 * YouTube Music's own shelf of live stations (owner, 12 December: separate from Radio): at least two of its cards, and at
 * least half, are on air. Its name does not count: "Live performances" is recorded concerts, which play as songs (seen on
 * the owner's phone, 12 December). Where YouTube sends no such shelf, Home has none (owner: no stand-in from Radio).
 */
internal fun liveHomeShelf(shelf: ProviderHomeSection): Boolean {
    val live = shelf.cards.count { it.kind == CatalogKind.Live && it.videoId != null }
    return live >= 2 && live * 2 >= shelf.cards.size
}

/** Where Home puts the live shelf: a place from the 6th to the 10th, drawn again with each fresh feed (owner, 12 December). */
internal val LIVE_SHELF_PLACES = 5..9

/** [shelves] with the first live shelf moved to [place] (0-based), or to the end when there are fewer. Others keep their order. */
internal fun withLiveShelfAt(shelves: List<ProviderHomeSection>, place: Int): List<ProviderHomeSection> {
    val at = shelves.indexOfFirst(::liveHomeShelf).takeIf { it >= 0 } ?: return shelves
    val rest = shelves.toMutableList(); val live = rest.removeAt(at)
    rest.add(place.coerceIn(0, rest.size), live)
    return rest
}

internal fun orderedHomeShelves(shelves: List<ProviderHomeSection>, ownMixes: Boolean = Edition.plus): List<ProviderHomeSection> {
    val first = listOfNotNull(HomeShelfKind.Mixes.takeUnless { ownMixes }, HomeShelfKind.QuickPicks, HomeShelfKind.Forgotten, HomeShelfKind.Albums)
    return shelves.sortedBy { shelf -> first.indexOf(HomeShelfNames.kindOf(shelf.title)).let { if (it < 0) first.size else it } }
}

/** The line YouTube sends above some names, which it shouts: "Snug music that feels like a hug". */
internal fun shelfLine(line: String): String = if (line.any(Char::isLowerCase)) line.trim() else line.trim().lowercase().replaceFirstChar(Char::uppercase)

/** Secondary text colour on Home shelves: the theme's existing secondary grey, >= 4.5:1 on the dark glow. */
internal val HOME_SUBTITLE_COLOR = Muted

/** A shelf's name, with YouTube's own line over it and "Play all" where it is songs. */
@Composable internal fun HomeHead(title: String, line: String = "", onPlay: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = RiffArtist.edge, end = RiffArtist.edge, top = RiffHome.between).heightIn(min = RiffSpace.touch).padding(bottom = RiffSpace.item), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
        Column(Modifier.weight(1f)) {
            if (line.isNotBlank()) Text(shelfLine(line), color = HOME_SUBTITLE_COLOR, style = RiffHome.line, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(title, color = White, style = RiffHome.head, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
        }
        if (onPlay != null) { val spoken = string(R.string.play_all_of_x, title)
            Row(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).background(PageColour.button).clickable(role = Role.Button) { uiHaptic(); onPlay() }.padding(start = RiffSpace.rowGap, end = RiffSpace.block).semantics { contentDescription = spoken }.testTag("home_play_all"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                Icon(Icons.Rounded.PlayArrow, null, tint = White, modifier = Modifier.size(RiffSpace.icon)); Text(string(R.string.play_all), color = White, style = RiffArtist.title, maxLines = 1) }
        }
    }
}

/** The cover at the front of a row that moves sideways: the first one mostly in view, or the last at the row's end. */
@Composable internal fun rememberFront(row: LazyListState, count: Int): State<Int> = remember(row, count) { derivedStateOf {
    if (count == 0) 0 else if (!row.canScrollForward && row.canScrollBackward) count - 1
    else { val first = row.layoutInfo.visibleItemsInfo.firstOrNull(); (row.firstVisibleItemIndex + if (first != null && row.firstVisibleItemScrollOffset * 2 > first.size) 1 else 0).coerceAtMost(count - 1) }
} }

/** One shelf of Home. [onCover] hears which cover is at its front; [reached] says whether the page has come to it. */
@Composable internal fun HomeShelf(shelf: ProviderHomeSection, large: Boolean, playingId: String, playing: Boolean, reached: () -> Boolean, onCover: (String?) -> Unit, onPlayAll: (ProviderHomeSection) -> Unit, onOpen: (ProviderHomeCard) -> Unit) {
    val kind = remember(shelf) { homeShelfKind(shelf) }; val row = rememberLazyListState()
    val songs = kind == HomeShelfKind.QuickPicks || kind == HomeShelfKind.Songs
    val cards = remember(shelf, kind) { if (songs) shelf.cards else shelf.cards.take(HOME_CARDS) }
    val per = if (songs) HOME_ROWS else 1
    val front by rememberFront(row, (cards.size + per - 1) / per)
    val cover = cards.getOrNull(front * per)?.artworkUrl
    LaunchedEffect(cover) { onCover(cover) }
    val keys = remember(cards) { occurrenceKeys(cards) { it.key() } }
    Column(Modifier.fillMaxWidth().testTag("home_shelf")) {
        HomeHead(shelf.title, shelf.line, if (songs || kind == HomeShelfKind.Forgotten) ({ onPlayAll(shelf) }) else null)
        if (songs) HomeSongs(cards, keys, row, playingId, playing, onOpen)
        else HomeRow(row) { itemsIndexed(cards, key = { i, _ -> keys[i] }, contentType = { _, _ -> kind }) { i, card ->
            if (kind == HomeShelfKind.Forgotten) ForgottenTile(card, remember(i, reached) { { front == i && reached() } }) { onOpen(card) }
            else SearchTile(card, false, Modifier.width(when {
                card.kind == CatalogKind.Artist -> RiffSearch.tileRound; shelfOf(card) == SearchShelf.Videos -> RiffSearch.tileWide; large -> RiffHome.large; else -> RiffSearch.tile }), subtitleColor = HOME_SUBTITLE_COLOR) { onOpen(card) }
        } }
    }
}
/** At most this many covers a shelf, as before. */
internal const val HOME_CARDS = 12
internal const val HOME_ROWS = 4

@Composable internal fun HomeRow(state: LazyListState, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) =
    LazyRow(Modifier.fillMaxWidth(), state, PaddingValues(horizontal = RiffArtist.edge), horizontalArrangement = Arrangement.spacedBy(RiffLibrary.coverGap), flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start), content = content)

/** Songs in pages of four rows. */
@Composable private fun HomeSongs(cards: List<ProviderHomeCard>, keys: List<String>, row: LazyListState, playingId: String, playing: Boolean, onOpen: (ProviderHomeCard) -> Unit) {
    val context = LocalContext.current
    val playCounts = remember(context) { AppContainer.get(context).playCounts }
    LaunchedEffect(cards) { playCounts.enqueue(cards, dataSaverOn(context)) }
    val pages = remember(cards) { cards.indices.chunked(HOME_ROWS) }
    val width = min(RiffHome.songs, Dp(LocalConfiguration.current.screenWidthDp.toFloat()) - RiffHome.nextSongs)
    LazyRow(Modifier.fillMaxWidth(), row, flingBehavior = rememberSnapFlingBehavior(row, SnapPosition.Start)) {
        itemsIndexed(pages, key = { _, page -> keys[page.first()] }, contentType = { _, _ -> "songs" }) { _, page ->
            Column(Modifier.width(width)) { page.forEach { i -> val card = cards[i]
                key(keys[i]) { SearchSongRow(card, card.title, songLine(card, playCounts.shown(card.videoId)), card.videoId != null && card.videoId == playingId, playing, false, subtitleColor = HOME_SUBTITLE_COLOR) { onOpen(card) } } } }
        }
    }
}

/** A song not heard for long: grey until it is the one looked at. */
@Composable private fun ForgottenTile(card: ProviderHomeCard, reached: () -> Boolean, onOpen: () -> Unit) {
    val now by rememberUpdatedState(reached); val here by remember { derivedStateOf { now() } }
    val colour = animateFloatAsState(if (here) 1f else 0f, GlassMotion.timed(GlassMotion.rememberedMs, LocalMotionPolicy.current), label = "forgotten")
    Column(Modifier.width(RiffHome.mix).cardPeek(card, RiffSearch.foundCorner, onOpen).padding(bottom = RiffSpace.rowGap).testTag("catalog_${card.kind.name.lowercase()}_${card.key()}")) {
        LargeCover(card, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(RiffSearch.foundCorner)).greyed { 1f - colour.value }, null)
        Text(card.title, color = White, style = RiffHome.name, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.rowGap))
        Text(playerArtistLabel(card.subtitle), color = HOME_SUBTITLE_COLOR, style = RiffSearch.line, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
/** Takes the colour out, and a little light with it. [amount] is read while drawing. */
internal fun Modifier.greyed(amount: () -> Float): Modifier {
    val paint = Paint()
    return drawWithContent {
        val grey = amount()
        if (grey <= 0f) { drawContent(); return@drawWithContent }
        val matrix = ColorMatrix().apply { setToSaturation(1f - grey) }; val light = 1f - .2f * grey
        for (line in 0..2) for (column in 0..2) matrix[line, column] *= light
        paint.colorFilter = ColorFilter.colorMatrix(matrix)
        drawIntoCanvas { it.saveLayer(Rect(0f, 0f, size.width, size.height), paint); drawContent(); it.restore() }
    }
}

/** A mix: three of its covers as a fan on the first one's colour. The whole card plays it. */
@Composable internal fun HomeMixCard(covers: List<ProviderHomeCard>, title: String, line: String, spoken: String, tag: String, onPlay: () -> Unit) {
    val tone = rememberPageTone(covers.firstOrNull()?.artworkUrl)
    Box(Modifier.size(RiffHome.mix, RiffHome.mixHigh).clip(RoundedCornerShape(RiffHome.mixCorner)).drawBehind { drawRect(tone.value); drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .1f), Color.Black.copy(alpha = .18f)))) }
        .clickable(role = Role.Button) { uiHaptic(); onPlay() }.semantics { contentDescription = spoken }.testTag(tag)) {
        covers.getOrNull(1)?.let { FieldCover(it.artworkUrl, it.key(), Modifier.padding(start = RiffHome.fanEdge, top = RiffHome.fanTop).size(RiffHome.fanSmall).graphicsLayer { rotationZ = -FAN_TURN }.clip(RoundedCornerShape(RiffArtist.smallCorner))) }
        covers.getOrNull(2)?.let { FieldCover(it.artworkUrl, it.key(), Modifier.align(Alignment.TopEnd).padding(end = RiffHome.fanEdge, top = RiffHome.fanTop).size(RiffHome.fanSmall).graphicsLayer { rotationZ = FAN_TURN }.clip(RoundedCornerShape(RiffArtist.smallCorner))) }
        covers.firstOrNull()?.let { LargeCover(it, Modifier.align(Alignment.TopCenter).padding(top = RiffHome.frontTop).size(RiffHome.fanFront).graphicsLayer { shadowElevation = RiffHome.frontLift.toPx(); shape = RoundedCornerShape(RiffArtist.smallCorner); clip = true }, null) }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = RiffArtist.edge).padding(bottom = RiffSpace.block)) {
            Text(title, color = White, style = RiffArtist.heads, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (line.isNotBlank()) Text(line, color = PageColour.dim, style = RiffSearch.line, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
private const val FAN_TURN = 9f
