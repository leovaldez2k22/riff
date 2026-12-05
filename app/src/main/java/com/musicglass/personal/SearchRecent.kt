package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import org.json.JSONArray
import org.json.JSONObject

/** Recent artist cards stay noticeably smaller than album and song covers (review 5.5). */
internal fun recentFindCardSize(baseSize: Dp, isArtist: Boolean): Dp =
    if (isArtist) min(baseSize, RiffSearch.foundArtist) else baseSize

/** Something opened from a search: what was typed, and what it led to. */
@Immutable internal data class SearchFind(val text: String, val card: ProviderHomeCard)

/** Newest first, each thing once, at most as many as there are recent searches, and none whose text is gone from [texts]. */
internal fun findsOf(finds: List<SearchFind>, texts: List<String>): List<SearchFind> =
    finds.filter { f -> texts.any { it.equals(f.text, true) } }.distinctBy { it.card.key() }.take(SEARCH_HISTORY_LIMIT)

internal fun writeFinds(finds: List<SearchFind>): String = JSONArray(finds.map { f -> JSONObject().apply {
    put("text", f.text); put("kind", f.card.kind.name); put("title", f.card.title); put("subtitle", f.card.subtitle); put("art", f.card.artworkUrl)
    put("video", f.card.videoId); put("browse", f.card.browseId); put("artist", f.card.artistId); put("album", f.card.albumId)
} }).toString()

/** A stored find that cannot be read is left out, not the whole list. */
internal fun readFinds(stored: String?): List<SearchFind> {
    val all = runCatching { JSONArray(stored ?: return emptyList()) }.getOrNull() ?: return emptyList()
    return (0 until all.length()).mapNotNull { i -> runCatching {
        val o = all.getJSONObject(i); fun text(key: String) = o.optString(key).takeIf { it.isNotEmpty() && !o.isNull(key) }
        val card = ProviderHomeCard(o.getString("title"), o.optString("subtitle"), text("art"), text("video"), text("browse"), CatalogKind.valueOf(o.getString("kind")), artistId = text("artist"), albumId = text("album"))
        SearchFind(o.getString("text"), card).takeIf { it.text.isNotBlank() && (card.videoId != null || card.browseId != null) }
    }.getOrNull() }.take(SEARCH_HISTORY_LIMIT)
}

/** The last things found, as covers to swipe through; [onFront] hears which one stands first. */
@Composable internal fun SearchFinds(finds: List<SearchFind>, size: Dp, onFront: (ProviderHomeCard) -> Unit, onOpen: (ProviderHomeCard) -> Unit, onRemove: (SearchFind) -> Unit, onArtist: ((String, String?) -> Unit)? = null) {
    val row = rememberLazyListState()
    val front by remember(finds) { derivedStateOf {
        val info = row.layoutInfo
        val at = if (!row.canScrollForward && row.canScrollBackward) finds.lastIndex else info.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.offset) }?.index ?: 0
        finds.getOrNull(at)
    } }
    LaunchedEffect(front) { front?.let { onFront(it.card) } }
    LazyRow(state = row, flingBehavior = rememberSnapFlingBehavior(row, SnapPosition.Start), contentPadding = PaddingValues(horizontal = RiffArtist.edge), horizontalArrangement = Arrangement.spacedBy(RiffLibrary.coverGap), modifier = Modifier.fillMaxWidth().testTag("search_finds")) {
        itemsIndexed(finds, key = { _, f -> f.card.key() }) { _, find ->
            val card = find.card
            val isArtist = card.kind == CatalogKind.Artist
            val cardSize = recentFindCardSize(size, isArtist)
            val artistName = remember(card.subtitle) { playerArtistLabel(card.subtitle) }
            Column(Modifier.width(cardSize).animateItem()) {
                val corner = if (isArtist) cardSize / 2 else RiffSearch.foundCorner
                LargeCover(card, Modifier.size(cardSize).cardPeek(card, corner) { onOpen(card) }.testTag("search_find"), searchSpoken(card))
                Row(Modifier.padding(start = RiffSpace.progressLine), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(top = RiffSpace.item)) {
                        Text(card.title, color = White, style = RiffArtist.record, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(role = Role.Button) { uiHaptic(); if (isArtist && onArtist != null) onArtist(card.title, card.browseId ?: card.artistId) else onOpen(card) }
                                .then(if (isArtist) Modifier.testTag("search_artist_${card.key()}") else Modifier))
                        if (!isArtist && onArtist != null && artistName.isNotBlank()) {
                            Text(artistName, color = PageColour.dim, style = RiffSearch.line, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable(role = Role.Button) { uiHaptic(); onArtist(artistName, card.artistId) }.testTag("search_artist_${card.key()}"))
                        }
                        Text(string(R.string.you_typed_x, find.text), color = PageColour.dim, style = RiffSearch.line, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    ForgetButton(card.title) { onRemove(find) }
                }
            }
        }
    }
}

/** A search that led to nothing that was opened. */
@Composable internal fun SearchTextRow(text: String, onSearch: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(end = RiffSpace.rowGap), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(role = Role.Button) { uiHaptic(); onSearch() }.heightIn(min = RiffSearch.row).padding(start = RiffArtist.edge).testTag("search_history_row"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffLibrary.coverGap)) {
            Box(Modifier.size(RiffSearch.cover).clip(CircleShape).background(PageColour.button), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Search, null, tint = White) }
            Text(text, color = White, style = RiffSearch.name, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        ForgetButton(text, onRemove)
    }
}
@Composable private fun ForgetButton(name: String, onClick: () -> Unit) =
    Box(Modifier.size(RiffSpace.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onClick() }.testTag("search_forget"), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Close, string(R.string.remove_x_from_search_history, name), tint = PageColour.dim) }
