package com.musicglass.personal

import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** The same things as rows, with a search box and A to Z. [head] stands in the list itself where the screen is low. */
@Composable internal fun LibraryList(kind: String, cards: List<ProviderHomeCard>, source: LibraryItems.Kind, top: Dp, bottom: Dp, head: (@Composable () -> Unit)?, coming: Boolean, instead: (@Composable () -> Unit)?, signIn: (@Composable () -> Unit)?,
    line: (ProviderHomeCard) -> String, isNow: (ProviderHomeCard) -> Boolean, playing: Boolean, busy: String?, canPlay: (ProviderHomeCard) -> Boolean, onRetry: (() -> Unit)?,
    onOpen: (ProviderHomeCard) -> Unit, onPlay: (ProviderHomeCard) -> Unit, onMore: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by rememberSaveable(kind) { mutableStateOf("") }
    var byName by rememberSaveable { mutableStateOf(false) }
    val list = key(kind) { rememberLazyListState() }
    val rows = remember(cards, query, byName) { libraryRows(cards, query, byName) }
    val whole = query.isNotBlank() || byName
    // Both look through everything, so what is not loaded yet is fetched, page after page; what is found shows at once.
    LaunchedEffect(source, whole, source.cards == null) { if (whole && source.cards != null) source.fill() }
    val near by remember(list) { derivedStateOf { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - SHELF_PREFETCH_ITEMS } }
    LaunchedEffect(list, source) { snapshotFlow { if (near && !source.loading && !source.filling && source.moreProblem == null && source.problem == null) source.next else null }.collect { if (it != null) onMore() } }
    val soft = with(LocalDensity.current) { RiffLibrary.soft.toPx() }
    LazyColumn(Modifier.fillMaxSize().then(if (head != null) Modifier else Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val a = top.toPx()
        drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = a - soft / 2, endY = a + soft / 2), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
    }).testTag("library_list"), list, contentPadding = PaddingValues(top = top, bottom = bottom)) {
        if (head != null) item("head") { head() }
        if (signIn != null) item("sign_in") { Box(Modifier.padding(horizontal = RiffArtist.edge, vertical = RiffSpace.item)) { signIn() } }
        if (onRetry != null) item("trouble") { Box(Modifier.padding(horizontal = RiffArtist.edge, vertical = RiffSpace.item)) { LibraryTrouble(source.problem.orEmpty(), "library_retry", onRetry) } }
        if (coming) item("coming") { Lively { LibrarySkeleton(kind == "Artists") } }
        else if (instead != null) item("instead") { Lively { Box(Modifier.padding(horizontal = RiffArtist.edge)) { instead() } } }
        else if (cards.isNotEmpty()) item("tools") { LibraryTools(kind, query, { query = it }, byName) { uiHaptic(HapticCue.Selection); byName = !byName; scope.launch { list.scrollToItem(0) } } }
        items(rows, key = { it.key() }, contentType = { "row" }) { card -> Lively { LibraryRow(card, line(card), isNow(card), playing, busy == card.key(), canPlay(card), { onOpen(card) }) { onPlay(card) } } }
        if (rows.isEmpty() && cards.isNotEmpty() && !source.filling) item("none") { Text(string(R.string.nothing_matches_x, query.trim()), color = PageColour.dim, style = RiffArtist.body, modifier = Modifier.padding(RiffArtist.edge).testTag("library_none")) }
        when {
            source.moreProblem != null -> item("more") { Box(Modifier.padding(horizontal = RiffArtist.edge, vertical = RiffSpace.item)) {
                LibraryTrouble(if (whole) string(R.string.library_part_missing) else source.moreProblem.orEmpty(), "library_load_more") { if (whole) scope.launch { source.more(); source.fill() } else onMore() } } }
            whole && source.filling -> item("more") { Text(string(R.string.library_n_loaded, source.cards.orEmpty().size), color = PageColour.dim, style = RiffArtist.small, modifier = Modifier.padding(horizontal = RiffArtist.edge, vertical = RiffSpace.rowGap).testTag("library_filling")) }
            source.next != null && cards.isNotEmpty() -> item("more") { LibrarySkeleton(kind == "Artists", rows = 1, tools = false) }
        }
    }
}

@Composable private fun LibraryTools(kind: String, query: String, onQuery: (String) -> Unit, byName: Boolean, onOrder: () -> Unit) {
    val hint = if (kind == "All") string(R.string.find_in_your_library) else string(R.string.find_in_x, libraryKindName(kind))
    Row(Modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge, vertical = RiffSpace.item), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = RiffSpace.touch).clip(CircleShape).background(RiffLibrary.ground).padding(start = RiffSpace.block), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text(hint, color = PageColour.dim, style = RiffArtist.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(query, onQuery, singleLine = true, textStyle = RiffArtist.body.copy(color = White), cursorBrush = SolidColor(White), modifier = Modifier.fillMaxWidth().testTag("library_find").semantics { contentDescription = hint })
            }
            AnimatedVisibility(query.isNotEmpty(), enter = popsIn(), exit = popsOut()) { RowButton(Icons.Rounded.Close, string(R.string.clear_search), "library_find_clear") { onQuery("") } }
        }
        val order = string(if (byName) R.string.order_title else R.string.recent)
        Box(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).background(RiffLibrary.ground).clickable(role = Role.Button, onClick = onOrder).padding(horizontal = RiffSpace.block).testTag("library_order"), contentAlignment = Alignment.Center) {
            Text(order, color = White, style = RiffArtist.title, maxLines = 1, modifier = Modifier.semantics { contentDescription = string(R.string.sort_x, order) }) }
    }
}

@Composable private fun LibraryRow(card: ProviderHomeCard, line: String, now: Boolean, playing: Boolean, busy: Boolean, canPlay: Boolean, onOpen: () -> Unit, onPlay: () -> Unit) {
    val peek = LocalCardPeek.current
    val corner = if (card.kind == CatalogKind.Artist) RiffLibrary.cover / 2 else RiffLibrary.coverCorner
    val cornerPx = with(LocalDensity.current) { corner.toPx() }; val reduced = LocalMotionPolicy.current.reduced
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Row(Modifier.fillMaxWidth().padding(end = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).cardPeek(card, RiffArtist.songCorner, onOpen).heightIn(min = RiffLibrary.row).padding(start = RiffArtist.edge, top = RiffSpace.item, bottom = RiffSpace.item).testTag("catalog_${card.kind.name.lowercase()}_${card.key()}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffLibrary.coverGap)) {
            FieldCover(card.artworkUrl, card.key(), Modifier.size(RiffLibrary.cover).onGloballyPositioned { place[0] = it }.clip(RoundedCornerShape(corner)))
            Column(Modifier.weight(1f)) {
                val lines = if (LocalDensity.current.fontScale > RiffQueuePage.largeText) 2 else 1
                Text(card.title, color = if (now) Pink else White, style = RiffLibrary.name, maxLines = lines, overflow = TextOverflow.Ellipsis)
                if (line.isNotBlank()) Text(line, color = PageColour.dim, style = RiffArtist.small, maxLines = lines, overflow = TextOverflow.Ellipsis)
            }
        }
        if (canPlay && card.track() == null) RowButton(if (now && playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (now && playing) string(R.string.pause) else string(R.string.play_x, card.title), "library_play", !busy) { uiHaptic(); onPlay() }
        if (canPlay && peek != null) RowButton(Icons.Rounded.MoreHoriz, string(R.string.options_for_x, card.title), "library_menu") { peek.open(card, place[0]?.takeIf { it.isAttached }?.boundsInWindow() ?: Rect.Zero, cornerPx, reduced, null, onOpen) }
    }
}
@Composable private fun RowButton(icon: ImageVector, label: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) =
    Box(Modifier.size(RiffSpace.touch).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, label, tint = White.copy(alpha = if (enabled) 1f else .5f), modifier = Modifier.popsWith(icon)) }
