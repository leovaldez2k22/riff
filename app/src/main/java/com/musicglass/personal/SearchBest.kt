package com.musicglass.personal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.error
import coil3.request.fallback
import coil3.size.Size
import kotlin.math.abs
import kotlin.math.roundToInt

/** A cover that is shown large: asked for sharp, whatever size the answer named. */
@Composable internal fun LargeCover(card: ProviderHomeCard, modifier: Modifier, description: String?, px: Int = LARGE_PX, onSettled: () -> Unit = {}) {
    val context = LocalContext.current; val fallback = artworkPlaceholder(card.key())
    val request = remember(card.artworkUrl, card.key(), px) { ImageRequest.Builder(context).data(smallCover(card.artworkUrl, px)).size(Size.ORIGINAL).fallback(fallback).error(fallback).crossfade(false).build() }
    AsyncImage(request, description, modifier.background(PageColour.slot), contentScale = ContentScale.Crop, onSuccess = { onSettled() }, onError = { onSettled() })
}
private const val LARGE_PX = 720

/** What the best match can do besides opening: play, and start a radio where it is a song. */
internal class BestActions(val now: Boolean, val playing: Boolean, val busy: Boolean, val onPlay: () -> Unit, val onRadio: () -> Unit)

/**
 * The best match. While typing its cover stands beside its name; once the keyboard is away ([large]) the same cover fills the
 * width of the page, with its name and buttons under it. On a window without room for that ([beside]) it stays beside its name.
 */
@Composable internal fun SearchBest(card: ProviderHomeCard, large: Boolean, beside: Boolean, top: Dp, actions: BestActions, onArtist: ((String, String?) -> Unit)? = null, onOpen: () -> Unit) {
    val motion = LocalMotionPolicy.current
    if (beside) {
        Row(Modifier.fillMaxWidth().padding(start = RiffArtist.edge, end = RiffArtist.edge, top = top + RiffSearch.bestTop, bottom = RiffSpace.block), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffArtist.edge)) {
            BestCover(card, Modifier.size(if (large) RiffSearch.bestWide else RiffSearch.best).clip(RoundedCornerShape(RiffSearch.foundCorner)).testTag("search_top_result"), onOpen)
            Column(Modifier.weight(1f)) { BestWords(card, RiffSearch.bestSmall, 3, onArtist, onOpen); if (large) BestButtons(card, actions, onOpen) }
        }
        return
    }
    val grow = animateFloatAsState(if (large) 1f else 0f, GlassMotion.timed(GlassMotion.bestGrowMs, motion), label = "best match")
    // The words change places half way, where they are clear.
    val under by remember { derivedStateOf { grow.value > .5f } }
    Layout({
        BestCover(card, Modifier.testTag("search_top_result"), onOpen)
        if (under) Column(Modifier.padding(horizontal = RiffArtist.edge)) { BestWords(card, RiffSearch.bestLarge, 2, onArtist, onOpen); BestButtons(card, actions, onOpen) }
        // The cover says the same to a screen reader.
        else Column(Modifier.clearAndSetSemantics { }.clickable(remember { MutableInteractionSource() }, null) { uiHaptic(); onOpen() }.heightIn(min = RiffSearch.best), verticalArrangement = Arrangement.Center) { BestWords(card, RiffSearch.bestSmall, 3, onArtist, onOpen) }
    }, Modifier.fillMaxWidth()) { parts, constraints ->
        val p = grow.value; val width = constraints.maxWidth; val edge = RiffArtist.edge.roundToPx()
        val small = RiffSearch.best.roundToPx(); val smallTop = (top + RiffSearch.bestTop).roundToPx(); val gap = RiffSpace.block.roundToPx()
        val cover = parts[0].measure(Constraints.fixed(width, width))
        val words = parts[1].measure(if (under) Constraints.fixedWidth(width) else Constraints.fixedWidth(width - edge * 2 - small - gap))
        val size = lerp(small.toFloat(), width.toFloat(), p); val x = lerp(edge.toFloat(), 0f, p); val y = lerp(smallTop.toFloat(), 0f, p)
        val shown = abs(p * 2 - 1f)
        val below = if (under) (words.height + gap) * shown else (words.height - small).coerceAtLeast(0) * shown
        layout(width, (y + size + below + lerp(RiffSpace.block.toPx(), 0f, p)).roundToInt()) {
            cover.placeWithLayer(x.roundToInt(), y.roundToInt()) {
                val scale = size / width; scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f); clip = true
                val lower = lerp(RiffSearch.bestCorner.toPx(), RiffSearch.bestUnder.toPx(), p) / scale; val upper = RiffSearch.bestCorner.toPx() * (1 - p) / scale
                shape = RoundedCornerShape(upper, upper, lower, lower)
            }
            if (under) words.placeWithLayer(0, (y + size).roundToInt() + gap) { alpha = shown }
            else words.placeWithLayer(edge + small + gap, smallTop) { alpha = shown }
        }
    }
}

/** The cover of [card], and the one before it until this one has loaded: then it slides in over it. */
@Composable private fun BestCover(card: ProviderHomeCard, modifier: Modifier, onOpen: () -> Unit) {
    val motion = LocalMotionPolicy.current
    var front by remember { mutableStateOf(card) }
    var under by remember { mutableStateOf<ProviderHomeCard?>(null) }
    var settled by remember { mutableStateOf("") }
    val move = remember { Animatable(1f) }
    LaunchedEffect(card.key(), settled) {
        if (card.key() != front.key() && settled == card.key()) {
            move.snapTo(0f); under = front; front = card
            move.animateTo(1f, GlassMotion.timed(GlassMotion.bestSwapMs, motion)); under = null
        } else move.snapTo(1f)
    }
    Box(modifier.background(PageColour.button)) {
        listOfNotNull(under, front, card).distinctBy { it.key() }.forEach { shown -> key(shown.key()) {
            LargeCover(shown, Modifier.fillMaxSize().graphicsLayer {
                if (shown.key() == front.key()) { if (under != null) { alpha = move.value; translationX = (1 - move.value) * RiffSearch.slide.toPx(); val s = lerp(.86f, 1f, move.value); scaleX = s; scaleY = s } }
                else if (shown.key() != under?.key()) alpha = 0f
            }, null) { settled = shown.key() }
        } }
        val spoken = searchSpoken(card)
        Box(Modifier.matchParentSize().cardPeek(card, Dp.Hairline, onOpen).semantics { contentDescription = spoken })
    }
}

@Composable private fun BestWords(
    card: ProviderHomeCard,
    style: androidx.compose.ui.text.TextStyle,
    lines: Int,
    onArtist: ((String, String?) -> Unit)?,
    onOpen: () -> Unit,
) {
    val isArtist = card.kind == CatalogKind.Artist
    Text(
        card.title,
        color = White,
        style = style,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { heading() }
            .clickable(role = Role.Button) {
                uiHaptic()
                if (isArtist && onArtist != null) onArtist(card.title, card.browseId ?: card.artistId) else onOpen()
            }
            .testTag(if (isArtist) "search_best_artist_${card.key()}" else "search_best_title_${card.key()}"),
    )
    val base = kindLine(card)
    val duration = card.durationMs?.let { " · " + trackLength(it) }.orEmpty()
    val artistName = remember(card.subtitle) { playerArtistLabel(card.subtitle) }
    if (!isArtist && onArtist != null && artistName.isNotBlank()) {
        ArtistSubtitleLine(base, duration, artistName, card.artistId, PageColour.dim, RiffArtist.body, "search_best_artist_${card.key()}", onArtist, Modifier.padding(top = RiffSpace.tight))
    } else {
        Text(base + duration, color = PageColour.dim, style = RiffArtist.body, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.tight))
    }
}
@Composable private fun BestButtons(card: ProviderHomeCard, actions: BestActions, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = RiffSpace.block).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        val up = actions.now && actions.playing
        BestButton(string(if (up) R.string.pause else R.string.play), "search_play", if (up) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, !actions.busy, actions.onPlay)
        if (card.kind == CatalogKind.Song) BestButton(string(R.string.start_radio), "search_radio", null, !actions.busy, actions.onRadio)
        else if (card.track() == null) BestButton(string(R.string.open), "search_open", null, true, onOpen)
    }
}
@Composable private fun RowScope.BestButton(label: String, tag: String, icon: ImageVector?, enabled: Boolean, onClick: () -> Unit) {
    val ink = (if (icon != null) Color.Black else White).copy(alpha = if (enabled) 1f else .5f)
    Row(Modifier.weight(1f).fillMaxHeight().heightIn(min = RiffSearch.button).clip(CircleShape).background(if (icon != null) White else Color.Black.copy(alpha = .3f)).clickable(enabled = enabled, role = Role.Button) { uiHaptic(); onClick() }
        .padding(horizontal = RiffSpace.item).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap, Alignment.CenterHorizontally)) {
        if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.popsWith(icon))
        Text(label, color = ink, style = RiffArtist.button, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
