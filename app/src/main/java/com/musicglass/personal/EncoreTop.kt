package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified

internal const val ENCORE_TOP_FIRST = 5

/** What the rows of the top list share. */
internal class EncoreTopStyle(val sort: EncoreSort, val compared: Boolean, val onOpen: (EncoreItem, Int, CoverSpot?) -> Unit, val menu: @Composable (EncoreItem, Boolean, () -> Unit) -> Unit) {
    fun value(item: EncoreItem) = if (sort == EncoreSort.Plays) quantity(R.plurals.encore_n_plays, item.plays) else encoreDuration(item.listenedMs)
    fun line(item: EncoreItem) = if (item.subtitle.isBlank()) value(item) else string(R.string.encore_value_line, item.subtitle, value(item))
    fun words(item: EncoreItem, place: Int) = string(R.string.encore_number, place + 1) + ", " + item.title + ", " + line(item)
}

@Composable internal fun EncoreTopHead(kind: String, sort: EncoreSort, onSort: () -> Unit) = Row(Modifier.encoreColumn(), verticalAlignment = Alignment.CenterVertically) {
    Text(string(when (kind) { EncoreKind.SONG -> R.string.encore_top_songs; EncoreKind.ALBUM -> R.string.encore_top_albums; EncoreKind.ARTIST -> R.string.encore_top_artists; else -> R.string.encore_top_genres }),
        color = White, style = RiffEncorePage.head, modifier = Modifier.weight(1f).semantics { heading() })
    ChoiceChip(string(if (sort == EncoreSort.Plays) R.string.encore_by_plays_short else R.string.encore_by_time), false, "encore_sort", RiffEncorePage.chip) { uiHaptic(HapticCue.Selection); onSort() }
}

/** Words side by side in one line grow with the size of text only as far as they all fit. */
@Composable internal fun TextStyle.upTo(most: Float): TextStyle { val by = most / LocalDensity.current.fontScale; return if (by >= 1f) this else copy(fontSize = fontSize * by, lineHeight = if (lineHeight.isSpecified) lineHeight * by else lineHeight) }
internal const val SHORT_WORDS = 1.15f

/** A numeral stands behind its cover, as tall as it whatever the size of text. */
@Composable private fun Numeral(place: Int, style: TextStyle, modifier: Modifier) {
    val scale = LocalDensity.current.fontScale
    Text(place.toString(), color = White.copy(alpha = .95f), style = style.copy(fontSize = style.fontSize / scale, lineHeight = style.lineHeight / scale, letterSpacing = style.letterSpacing / scale), maxLines = 1, softWrap = false,
        modifier = modifier.wrapContentSize(Alignment.TopStart, unbounded = true).clearAndSetSemantics { })
}

@Composable private fun Modifier.pressed(item: EncoreItem, place: Int, style: EncoreTopStyle, holder: SpotHolder): Modifier {
    var held by remember(item.key) { mutableStateOf(false) }
    style.menu(item, held) { held = false }
    return combinedClickable(role = Role.Button, onClick = { uiHaptic(); style.onOpen(item, place, holder.spot()) }, onLongClick = { uiHaptic(HapticCue.Threshold); held = true }, onLongClickLabel = string(R.string.song_options))
        .semantics { contentDescription = style.words(item, place) }.testTag("encore_top_$place")
}

@Composable private fun Movement(item: EncoreItem, style: EncoreTopStyle) = encoreMovement(item, style.compared)?.let { mark ->
    Text(mark, color = if (!item.wasRanked) RiffEncorePage.fresh else if ((item.movement ?: 0) > 0) RiffEncorePage.more else RiffEncorePage.soft, style = RiffEncorePage.mark, maxLines = 1)
}

@Composable private fun Cover(item: EncoreItem, size: Dp, corner: Dp, holder: SpotHolder, modifier: Modifier = Modifier) = CatalogArtwork(item.artwork, item.key,
    modifier.size(size).spot(holder).shadow(RiffSpace.rowGap, if (item.kind == EncoreKind.ARTIST) CircleShape else RoundedCornerShape(corner)).background(RiffEncorePage.plain))

/** Numbers 1 to 3, as a poster. */
@Composable internal fun EncorePoster(items: List<EncoreItem>, style: EncoreTopStyle) = Column(Modifier.encoreColumn().padding(top = RiffSpace.section)) {
    val first = items.first(); val holder = remember { SpotHolder() }
    Column(Modifier.fillMaxWidth().pressed(first, 0, style, holder)) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(RiffEncorePage.firstHigh)) {
            Numeral(1, RiffEncorePage.one, Modifier.offset(x = -RiffSpace.item, y = -RiffEncorePage.lift))
            Cover(first, minOf(RiffEncorePage.first, maxWidth * .8f), RiffEncorePage.dayCorner, holder, Modifier.align(Alignment.TopEnd))
        }
        Text(first.title, color = White, style = RiffEncorePage.name, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.rowGap))
        Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
            Text(style.line(first), color = RiffEncorePage.soft, style = RiffEncorePage.detail, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)); Movement(first, style) }
    }
    if (items.size > 1) Row(Modifier.fillMaxWidth().padding(top = RiffSpace.section + RiffSpace.item, bottom = RiffSpace.block), Arrangement.spacedBy(RiffSpace.section)) {
        for (place in 1..2) {
            val item = items.getOrNull(place); if (item == null) { Spacer(Modifier.weight(1f)); continue }
            val own = remember(item.key) { SpotHolder() }
            Column(Modifier.weight(1f).pressed(item, place, style, own)) {
                BoxWithConstraints(Modifier.fillMaxWidth().height(RiffEncorePage.secondHigh)) {
                    Numeral(place + 1, RiffEncorePage.two, Modifier.offset(x = -RiffSpace.tight, y = -RiffSpace.section))
                    Cover(item, minOf(RiffEncorePage.second, maxWidth * .74f), RiffEncorePage.secondCorner, own, Modifier.align(Alignment.TopEnd))
                }
                Text(item.title, color = White, style = RiffEncorePage.song, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap), verticalAlignment = Alignment.CenterVertically) { Text(style.value(item), color = RiffEncorePage.soft, style = RiffEncorePage.number, maxLines = 1); Movement(item, style) }
            }
        }
    }
}

/** From number 4 on. */
@Composable internal fun EncoreTopRow(item: EncoreItem, place: Int, style: EncoreTopStyle) {
    val holder = remember(item.key) { SpotHolder() }
    Row(Modifier.encoreColumn().heightIn(min = RiffEncorePage.row).pressed(item, place, style, holder), Arrangement.spacedBy(RiffSpace.rowGap), Alignment.CenterVertically) {
        Text((place + 1).toString(), color = White, style = RiffEncorePage.place, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.widthIn(min = RiffEncorePage.rowNumber))
        Cover(item, RiffEncorePage.rowCover, RiffEncorePage.cover, holder)
        Column(Modifier.weight(1f)) {
            Text(item.title, color = White, style = RiffEncorePage.song, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(style.line(item), color = RiffEncorePage.soft, style = RiffEncorePage.number, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Movement(item, style)
    }
}

/** "See all 43", and where it all came from. */
@Composable internal fun EncoreTopEnd(count: Int, all: Boolean, sources: Map<String, Int>, onAll: () -> Unit) = Column(Modifier.encoreColumn()) {
    if (count > ENCORE_TOP_FIRST) Box(Modifier.padding(top = RiffSpace.rowGap)) {
        ChoiceChip(if (all) string(R.string.encore_show_fewer) else string(R.string.encore_more_tops, count), false, "encore_all", RiffEncorePage.chip) { uiHaptic(); onAll() } }
    val from = sources.entries.sortedByDescending { it.value }
    if (from.size > 1) Text(from.joinToString(" · ") { encoreSourceName(it.key) + " " + it.value }, color = RiffEncorePage.soft, style = RiffEncorePage.number, modifier = Modifier.padding(top = RiffSpace.block).testTag("encore_sources"))
}
