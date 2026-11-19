package com.musicglass.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One row of the search drop-down, in the order the keyboard walks them. */
internal sealed interface SearchRow {
    data class Top(val card: ProviderHomeCard) : SearchRow
    data class Suggestion(val text: String) : SearchRow
    data class History(val text: String) : SearchRow
}

/** The phone's order: the top result, up to six suggestions, then past searches that match what is typed. */
internal fun searchRows(query: String, suggestions: SearchSuggestions, top: ProviderHomeCard?,
    history: List<String>): List<SearchRow> {
    if (query.isBlank()) return history.take(RiffSearch.maxSuggestions).map(SearchRow::History)
    val rows = mutableListOf<SearchRow>()
    top?.let { rows += SearchRow.Top(it) }
    suggestions.queries.take(RiffSearch.maxSuggestions).forEach { rows += SearchRow.Suggestion(it) }
    history.filter { it.contains(query, ignoreCase = true) }.take(RiffSearch.maxSuggestions)
        .forEach { rows += SearchRow.History(it) }
    return rows
}

/**
 * Recovery R4.12 (G21, M52): the search drop-down anchored to the Search page's box. It does not take focus (the text field
 * keeps it), unfolds from the box's bottom edge (M46), and its rows rise in once with `stagger(i)`. The keyboard
 * highlight is one wash that glides between rows with `settle`; ↓/↑ and Enter are handled by the field.
 */
@Composable
internal fun SearchDropDown(expanded: Boolean, anchor: Rect?, rows: List<SearchRow>, highlight: Int, query: String,
    onDismiss: () -> Unit, onActivate: (SearchRow) -> Unit, onPlay: (ProviderHomeCard) -> Unit,
    onFill: (String) -> Unit, onRemoveHistory: (String) -> Unit,
    onKey: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean)? = null) {
    if (rows.isEmpty() && !expanded) return
    RiffGlassPopup(expanded = expanded, onDismissRequest = onDismiss, anchor = anchor,
        placement = PopupPlacement.Below, width = RiffSearch.dropdownWidth,
        unfoldFrom = UnfoldOrigin.AnchorTopEdge, clearPlayerBar = true, takeFocus = false,
        keyHandler = onKey, paneTitle = "Search suggestions") {
        SearchDropDownBody(rows, highlight, query, onActivate, onPlay, onFill, onRemoveHistory)
    }
}

@Composable
private fun SearchDropDownBody(rows: List<SearchRow>, highlight: Int, query: String,
    onActivate: (SearchRow) -> Unit, onPlay: (ProviderHomeCard) -> Unit,
    onFill: (String) -> Unit, onRemoveHistory: (String) -> Unit) {
    val motion = LocalMotionPolicy.current
    val heights: List<Dp> = rows.map { if (it is SearchRow.Top) RiffSearch.topRow else RiffSearch.row }
    val lensTop = if (highlight in rows.indices) heights.take(highlight).fold(RiffSearch.none) { a, b -> a + b } else RiffSearch.none
    val lensHeight = heights.getOrNull(highlight) ?: RiffSearch.none
    val top by animateDpAsState(lensTop, GlassMotion.settle(motion), label = "search highlight")
    val height by animateDpAsState(lensHeight, GlassMotion.settle(motion), label = "search highlight height")
    // Audit F15: an arrow key scrolls the popup just enough to show the whole selected row; focus stays in the field.
    val reveal = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(highlight, rows.size) { if (highlight in rows.indices) reveal.bringIntoView() }
    Box(Modifier.fillMaxWidth()) {
        if (highlight in rows.indices) Box(Modifier.offset(y = lensTop).fillMaxWidth().height(lensHeight)
            .bringIntoViewRequester(reveal))
        if (highlight in rows.indices) Box(Modifier.offset(y = top).fillMaxWidth().height(height)
            .padding(horizontal = RiffSpace.item)
            .clip(RoundedCornerShape(RiffDesktop.controlRadius))
            .background(RiffColors.white.copy(alpha = RiffSearch.highlightAlpha)))
        Column(Modifier.fillMaxWidth()) {
            rows.forEachIndexed { index, row ->
                val delay = stagger(index, motion)
                val entrance = makeSearchEntrance(delay, motion)
                when (row) {
                    is SearchRow.Top -> SearchTopRow(row.card, index == highlight, entrance,
                        onActivate = { onActivate(row) }, onPlay = { onPlay(row.card) })
                    is SearchRow.Suggestion -> SearchSuggestionRow(row.text, query, index == highlight, entrance,
                        onActivate = { onActivate(row) }, onFill = { onFill(row.text) })
                    is SearchRow.History -> SearchHistoryRow(row.text, index == highlight, entrance,
                        onActivate = { onActivate(row) }, onRemove = { onRemoveHistory(row.text) })
                }
            }
        }
    }
}

/** Rows arrive once, 35 ms apart, and never animate again while typing (M52). */
@Composable
private fun makeSearchEntrance(delayMs: Long, motion: MotionPolicy): Float {
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        if (motion.reduced) { progress.snapTo(1f); return@LaunchedEffect }
        kotlinx.coroutines.delay(delayMs)
        progress.animateTo(1f, GlassMotion.timed(GlassMotion.screenMs, motion))
    }
    return progress.value
}

@Composable
private fun searchRowBackground(hovered: Boolean, highlighted: Boolean): Color {
    val motion = LocalMotionPolicy.current
    return animateColorAsState(
        if (hovered && !highlighted) RiffColors.white.copy(alpha = RiffSearch.highlightAlpha / 2)
        else Color.Transparent,
        GlassMotion.timed(GlassMotion.pressMs, motion), label = "search row wash").value
}

@Composable
private fun SearchTopRow(card: ProviderHomeCard, highlighted: Boolean, entrance: Float,
    onActivate: () -> Unit, onPlay: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val motion = LocalMotionPolicy.current
    Row(Modifier.fillMaxWidth().height(RiffSearch.topRow)
        .then(entranceModifier(entrance))
        .hoverable(interaction)
        .background(searchRowBackground(hovered, highlighted))
        .riffClickable(role = Role.Button, label = "Open ${card.title}", onClick = onActivate)
        .padding(horizontal = RiffSearch.rowInset), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffSearch.rowInset)) {
        Box(Modifier.size(RiffSearch.topArtwork)
            .clip(if (card.kind == CatalogKind.Artist) CircleShape else RoundedCornerShape(RiffRadius.artwork))) {
            Box(Modifier.matchParentSize().trackArtwork(card.song()))
        }
        Column(Modifier.weight(1f)) {
            RiffText(card.title, style = RiffText.body.copy(fontSize = RiffSearch.topTitle, fontWeight = FontWeight.SemiBold))
            RiffText("${card.kind.name} · ${card.subtitle}", style = RiffText.subtitle, color = RiffColors.muted)
        }
        if (card.videoId != null) Box(Modifier.size(RiffSearch.play).clip(CircleShape)
            .riffGlass(RiffGlassRole.Pill, CircleShape)
            .riffClickable(focusShape=CircleShape,role = Role.Button, label = "Play ${card.title}", hover = HoverKind.None, onClick = onPlay)
            .semantics { contentDescription = "Play ${card.title}" }, contentAlignment = Alignment.Center) {
            RiffIcon(RiffIcons.Play, tint = RiffColors.white, modifier = Modifier.size(RiffSearch.playGlyph))
        }
    }
}

@Composable
private fun SearchSuggestionRow(text: String, query: String, highlighted: Boolean, entrance: Float,
    onActivate: () -> Unit, onFill: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(Modifier.fillMaxWidth().height(RiffSearch.row)
        .then(entranceModifier(entrance))
        .hoverable(interaction)
        .background(searchRowBackground(hovered, highlighted))
        .riffClickable(role = Role.Button, label = text, onClick = onActivate)
        .padding(horizontal = RiffSearch.rowInset), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffSearch.rowInset)) {
        RiffIcon(RiffIcons.Search, tint = RiffColors.muted, modifier = Modifier.size(RiffSearch.icon))
        RiffText(boldRemainder(text, query), modifier = Modifier.weight(1f), style = RiffText.body)
        Box(Modifier.size(RiffSearch.arrow).clip(CircleShape)
            .riffClickable(focusShape=CircleShape,role = Role.Button, label = "Put \"$text\" in the search box", hover = HoverKind.None,
                onClick = onFill)
            .semantics { contentDescription = "Put \"$text\" in the search box" }, contentAlignment = Alignment.Center) {
            RiffIcon(RiffIcons.PutInSearch, tint = RiffColors.muted, modifier = Modifier.size(RiffSearch.icon))
        }
    }
}

/** The typed part stays regular and the rest is bold, as the phone shows a suggestion's completion. */
internal fun boldRemainder(text: String, typed: String): AnnotatedString = buildAnnotatedString {
    val start = if (typed.isBlank()) -1 else text.indexOf(typed, ignoreCase = true)
    if (start < 0) { append(text); return@buildAnnotatedString }
    append(text.substring(0, start))
    append(text.substring(start, start + typed.length))
    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(start + typed.length)) }
}

@Composable
private fun SearchHistoryRow(text: String, highlighted: Boolean, entrance: Float,
    onActivate: () -> Unit, onRemove: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(Modifier.fillMaxWidth().height(RiffSearch.row)
        .then(entranceModifier(entrance))
        .hoverable(interaction)
        .background(searchRowBackground(hovered, highlighted))
        .riffClickable(role = Role.Button, label = text, onClick = onActivate)
        .padding(horizontal = RiffSearch.rowInset), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffSearch.rowInset)) {
        RiffIcon(RiffIcons.History, tint = RiffColors.muted, modifier = Modifier.size(RiffSearch.icon))
        RiffText(text, modifier = Modifier.weight(1f), style = RiffText.body)
        if (hovered) Box(Modifier.size(RiffSearch.close).clip(CircleShape)
            .riffClickable(focusShape=CircleShape,role = Role.Button, label = "Remove \"$text\" from past searches", hover = HoverKind.None,
                onClick = onRemove)
            .semantics { contentDescription = "Remove \"$text\" from past searches" }, contentAlignment = Alignment.Center) {
            RiffIcon(RiffIcons.Close, tint = RiffColors.muted, modifier = Modifier.size(RiffDesktop.largeArtworkRadius))
        }
    }
}

/** A row's first arrival: it rises 4 dp while fading in. */
@Composable
private fun entranceModifier(progress: Float): Modifier {
    val rise = with(androidx.compose.ui.platform.LocalDensity.current) { RiffMotionTokens.menuRise.toPx() }
    return Modifier.graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * rise
    }
}
