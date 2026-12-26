package com.musicglass.personal

import androidx.compose.ui.layout.layout
import androidx.compose.animation.core.*
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.error
import coil3.request.fallback
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where a [DriftField] stands: which cover is in the middle and how it moves there. */
@Stable internal class DriftState(first: Int, private val scope: CoroutineScope) {
    private val pos = Animatable(DriftLayout.places(first.coerceAtLeast(0) + 1).last(), Offset.VectorConverter)
    var places by mutableStateOf<List<Offset>>(emptyList()); private set
    val at: Offset get() = pos.value
    val middle by derivedStateOf { DriftLayout.nearest(places, pos.value) }
    /** Nothing moves it: not a finger, not a flick. */
    var resting by mutableStateOf(true); private set
    private var motion = MotionPolicy(false, 1f)
    private var job: Job? = null
    internal var asked = 0; private set

    fun set(count: Int, policy: MotionPolicy) { motion = policy; if (places.size != count) places = DriftLayout.places(count) }
    internal fun hold(): Boolean { val moving = job?.isActive == true; job?.cancel(); resting = false; return moving }
    internal fun rest() { resting = true }
    internal fun drag(by: Offset) { scope.launch { pos.snapTo(pos.value - by) } }
    /** Brings place [i] to the middle. */
    fun go(i: Int, velocity: Offset = Offset.Zero) {
        val to = places.getOrNull(i) ?: return
        asked++; job?.cancel(); resting = false
        job = scope.launch { pos.animateTo(to, GlassMotion.drifts(motion), velocity); resting = true }
    }
    internal fun release(velocity: Offset) = go(DriftLayout.nearest(places, pos.value + velocity * FLICK), velocity)
    fun step(right: Int, down: Int) = go(DriftLayout.step(places, middle, right, down))
}
/** How long a flick goes on before it snaps, in seconds. */
private const val FLICK = .22f

@Composable internal fun rememberDriftState(key: Any?, first: Int = 0): DriftState {
    val scope = rememberCoroutineScope()
    return remember(key) { DriftState(first, scope) }
}

/** What was seen of the field before this one, from the middle of the screen, in the field's own measure. */
private class DriftChange(val from: Map<String, Offset>, val leaving: List<Pair<ProviderHomeCard, Offset>>)

/** How far a cover has come [seconds] after the field changed, [place] in line. */
private fun come(seconds: Float, place: Int, rate: Float = 6.5f): Float = if (seconds >= GATHER_S) 1f else 1f - exp(-rate * (seconds - minOf(place, 24) * .014f).coerceAtLeast(0f))
private const val GATHER_S = 1.2f
private const val COMES_FROM = 520f
private const val GOES_TO = 620f
private fun outward(of: Offset, by: Float): Offset { val r = of.getDistance(); return if (r < 1f) Offset(0f, by) else of * (1f + by / r) }

/**
 * Any number of covers on one field that is dragged in every direction and snaps to a cover; the middle one swells
 * ([DriftLayout]). Only what can be seen is composed, and a drag moves layers without composing anything again.
 * Given another [state], covers that are in both fields go to their new places, the others drift away and new ones come in.
 * The field is one thing to TalkBack and to a keyboard: the cover in the middle, with the ones beside it as actions.
 */
@Composable internal fun DriftField(state: DriftState, cards: List<ProviderHomeCard>, modifier: Modifier = Modifier, round: (ProviderHomeCard) -> Boolean = { false }, top: Dp, bottom: Dp,
    anyOpens: Boolean = false, faint: Color = FAINT, ring: (ProviderHomeCard) -> Boolean = { false }, describe: (Int) -> String, onTap: (Int) -> Unit) {
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current
    remember(state, cards.size, motion) { state.set(cards.size, motion); state }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val before = remember { arrayOfNulls<Pair<DriftState, List<ProviderHomeCard>>>(1) }
    val change = remember(state) {
        val (old, had) = before[0]?.takeIf { it.first !== state && !motion.reduced } ?: return@remember null
        val keys = cards.mapTo(HashSet()) { it.key() }; val at = old.at
        val seen = DriftLayout.near(old.places, at).mapNotNull { i -> had.getOrNull(i)?.let { it to old.places[i] - at } }
        DriftChange(seen.associate { it.first.key() to it.second }, seen.filter { it.first.key() !in keys })
    }
    SideEffect { before[0] = state to cards }
    val grown = remember(state) { Animatable(if (motion.reduced || change != null) 1f else 0f) }
    val passed = remember(state) { Animatable(if (change == null) GATHER_S else 0f) }
    LaunchedEffect(state) { launch { passed.animateTo(GATHER_S, GlassMotion.gathers(GATHER_S, motion)) }; grown.animateTo(1f, GlassMotion.unfolds(motion)) }
    val settled by remember(state) { derivedStateOf { passed.value >= GATHER_S } }
    val edges = WindowInsets.systemGestures
    val left = edges.getLeft(density, androidx.compose.ui.unit.LayoutDirection.Ltr); val right = edges.getRight(density, androidx.compose.ui.unit.LayoutDirection.Ltr)
    val next = string(R.string.next_record); val previous = string(R.string.previous_record)
    Box(modifier.onSizeChanged { size = it }.testTag("drift_field")
        .semantics {
            contentDescription = describe(state.middle); role = Role.Button
            onClick { onTap(state.middle); true }
            customActions = listOf(CustomAccessibilityAction(next) { state.go((state.middle + 1).coerceAtMost(cards.lastIndex)); true },
                CustomAccessibilityAction(previous) { state.go((state.middle - 1).coerceAtLeast(0)); true })
        }
        .onKeyEvent { e -> when {
            e.type != KeyEventType.KeyDown -> false
            e.key == Key.DirectionRight -> { state.step(1, 0); true }
            e.key == Key.DirectionLeft -> { state.step(-1, 0); true }
            e.key == Key.DirectionDown -> { state.step(0, 1); true }
            e.key == Key.DirectionUp -> { state.step(0, -1); true }
            e.key == Key.Enter || e.key == Key.DirectionCenter || e.key == Key.NumPadEnter -> { onTap(state.middle); true }
            else -> false
        } }
        .focusable()
        .pointerInput(state) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // The edges belong to Android's back gesture.
                if (down.position.x < left || down.position.x > this.size.width - right) return@awaitEachGesture
                val asked = state.asked; val moving = state.hold()
                val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                val first = awaitTouchSlopOrCancellation(down.id) { change, over -> change.consume(); state.drag(over / (density.density * DRAG)) }
                if (first != null) {
                    drag(first.id) { change -> tracker.addPosition(change.uptimeMillis, change.position); state.drag(change.positionChange() / (density.density * DRAG)); change.consume() }
                    val v = tracker.calculateVelocity(); state.release(Offset(-v.x, -v.y) / (density.density * DRAG))
                } else if (moving && state.asked == asked) state.release(Offset.Zero) else if (state.asked == asked) state.rest()
            }
        }
        // Covers sink into the page under the heading and above the caption.
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val a = top.toPx() / this.size.height; val b = 1f - bottom.toPx() / this.size.height; val soft = RiffPosters.sink.toPx() / this.size.height
            drawRect(Brush.verticalGradient(0f to faint, a to faint, (a + soft) to Color.Black, (b - soft) to Color.Black, b to faint, 1f to faint), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        }) {
        val middle = state.middle
        val centre = with(density) { (top.toPx() + size.height - bottom.toPx()) / 2f }
        val shown = remember(state.places, middle, size) {
            val here = state.places.getOrNull(middle) ?: Offset.Zero; val w = with(density) { size.width.toDp().value } / 2f; val h = with(density) { size.height.toDp().value }
            DriftLayout.near(state.places, here).filter { i -> val d = state.places[i] - here
                val s = DriftLayout.spot(d.x, d.y); s == null || abs(s.x) < w + SPARE && abs(s.y) < h / 2 + SPARE * 2 }
        }
        if (!settled) change?.leaving?.forEach { (card, from) -> key("gone:" + card.key()) {
            Box(Modifier.align(Alignment.TopCenter).requiredSize(DriftLayout.SIDE.dp).graphicsLayer {
                val k = come(passed.value, 0, 4.5f); val at = androidx.compose.ui.geometry.lerp(from, outward(from, GOES_TO), k); val spot = DriftLayout.spot(at.x, at.y)
                compositingStrategy = CompositingStrategy.ModulateAlpha
                if (spot == null) { alpha = 0f; return@graphicsLayer }
                translationX = spot.x.dp.toPx(); translationY = centre - this.size.height / 2f + spot.y.dp.toPx()
                scaleX = spot.scale; scaleY = spot.scale; alpha = spot.alpha * (1f - come(passed.value, 0, 7f))
                shape = if (round(card)) CircleShape else RoundedCornerShape(RiffPosters.fieldCorner); clip = true
            }.clearAndSetSemantics {}) { FieldCover(card.artworkUrl, card.key()) }
        } }
        shown.forEach { i -> val card = cards.getOrNull(i) ?: return@forEach; key(card.key()) {
            val place = state.places[i]
            fun away() = ((place - (state.places.getOrNull(state.middle) ?: Offset.Zero)).getDistance() / 10f).roundToInt()
            val corner = if (round(card)) DriftLayout.SIDE.dp / 2 else RiffPosters.fieldCorner
            Box(Modifier.layout { m, c -> val p = m.measure(c); layout(p.width, p.height) { p.place(0, 0, 200f - away()) } }.align(Alignment.TopCenter).requiredSize(DriftLayout.SIDE.dp).graphicsLayer {
                var to = place - state.at; var fresh = 1f
                if (passed.value < GATHER_S && change != null) {
                    val from = change.from[card.key()]; if (from == null) fresh = come(passed.value, i, 8f)
                    to = androidx.compose.ui.geometry.lerp(from ?: outward(place, COMES_FROM), to, come(passed.value, i))
                }
                val spot = DriftLayout.spot(to.x, to.y, grown.value)
                compositingStrategy = CompositingStrategy.ModulateAlpha
                if (spot == null) { alpha = 0f; return@graphicsLayer }
                translationX = spot.x.dp.toPx(); translationY = centre - this.size.height / 2f + spot.y.dp.toPx()
                scaleX = spot.scale; scaleY = spot.scale; alpha = spot.alpha * fresh
            }.graphicsLayer { if (away() < 13) { shadowElevation = RiffRecord.lift.toPx(); shape = RoundedCornerShape(corner); clip = true } }
                .clearAndSetSemantics {}.cardPeek(card, corner) { if (anyOpens || i == state.middle) onTap(i) else state.go(i) }
                .then(if (ring(card)) Modifier.border(RiffPosters.ring, Pink, RoundedCornerShape(corner)) else Modifier)) {
                FieldCover(card.artworkUrl, card.key())
                // The sharp picture only where the field came to rest.
                var sharp by remember { mutableStateOf(false) }
                val wanted = i == middle && state.resting
                LaunchedEffect(wanted) { if (wanted) { delay(SHARP_AFTER_MS); sharp = true } }
                if (sharp && i == middle) CatalogArtwork(card.artworkUrl, card.key(), Modifier.fillMaxSize())
            }
        } }
    }
}
/** The field moves this much less than the finger, so a cover near the middle keeps under it. */
private const val DRAG = 1.5f
private const val SPARE = 110f
private const val SHARP_AFTER_MS = 160L
private val FAINT = Color.Black.copy(alpha = .1f)

/** What the field stands on, and its play button. */
@Composable internal fun BoxScope.DriftCaption(card: ProviderHomeCard, line: String, on: Boolean, problem: String?, bottom: Dp, onPlay: (() -> Unit)?, onMore: () -> Unit, busy: Boolean = false) {
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().drawBehind { drawRect(Brush.verticalGradient(0f to Color.Transparent, .5f to Color.Black.copy(alpha = .5f), 1f to Color.Black.copy(alpha = .62f))) }
        .padding(start = RiffArtist.edge, end = RiffArtist.edge, top = RiffPosters.captionTop, bottom = bottom + RiffSpace.rowPad), horizontalAlignment = Alignment.CenterHorizontally) {
        if (problem != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(problem, color = White, style = RiffArtist.small.here(), modifier = Modifier.weight(1f, false))
            TextButton(hapticClick(onMore), Modifier.testTag("artist_shelf_retry")) { Text(string(R.string.try_again), color = White) }
        }
        Row(Modifier.widthIn(max = RiffArtist.widest), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = RiffSpace.rowGap)) {
                Text(card.title, color = White, style = RiffArtist.heads.here(), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("drift_title"))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap)) {
                    if (card.facts?.explicit == true) ExplicitMark()
                    Text(line, color = PageColour.dim, style = RiffArtist.small.here(), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("drift_line"))
                }
            }
            if (onPlay != null) RoundAction(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (on) R.string.pause else R.string.play), "drift_play", light = true, enabled = !busy, onClick = onPlay)
        }
    }
}

/** A cover asked for at the size it has in the field: a tenth of the bytes of the large one. */
@Composable internal fun FieldCover(url: String?, key: String, modifier: Modifier = Modifier.fillMaxSize(), px: Int = FIELD_PX) {
    val context = LocalContext.current; val fallback = artworkPlaceholder(key); val fade = coverFadeMs()
    val request = remember(url, key, px, fade) { ImageRequest.Builder(context).data(smallCover(url, px)).size(px).fallback(fallback).error(fallback).crossfade(fade).build() }
    AsyncImage(request, null, modifier, contentScale = ContentScale.Crop)
}
internal const val FIELD_PX = 226
private val coverSize = Regex("""=w\d+-h\d+""")
/** YouTube's covers come in any size the address asks for. */
internal fun smallCover(url: String?, px: Int): String? = url?.takeIf { it.isNotBlank() }?.replace(coverSize, "=w$px-h$px")
