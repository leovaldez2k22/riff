@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 0.50.0 Phase 2.4 (T4.4), ported from `app/src/main/java/com/musicglass/personal/DriftField.kt`: where a field stands:
 * which cover is in the middle, how it moves there, and (new on the desktop) how far the whole field is zoomed.
 */
@Stable
internal class DriftState(first: Int, private val scope: CoroutineScope) {
    private val pos = Animatable(DriftLayout.places(first.coerceAtLeast(0) + 1).last(), Offset.VectorConverter)
    var places by mutableStateOf<List<Offset>>(emptyList()); private set
    val at: Offset get() = pos.value
    val middle by derivedStateOf { DriftLayout.nearest(places, pos.value) }
    /** Nothing moves it: not a pointer, not a flick. */
    var resting by mutableStateOf(true); private set
    /** The cover the field last set out for; [middle] reaches it as the field settles. */
    var target by mutableStateOf(first.coerceAtLeast(0)); private set
    /** Whole-field zoom about the middle; 1 is the designed size. */
    var zoom by mutableStateOf(1f); private set
    private var motion = MotionPolicy(false, 1f)
    private var job: Job? = null
    internal var asked = 0; private set

    fun set(count: Int, policy: MotionPolicy) {
        motion = policy
        if (places.size != count) places = DriftLayout.places(count)
        target = target.coerceIn(0, (count - 1).coerceAtLeast(0))
    }

    internal fun hold(): Boolean { wheelTo = null; val moving = job?.isActive == true; job?.cancel(); resting = false; return moving }
    internal fun rest() { resting = true }
    internal fun drag(by: Offset) { scope.launch { pos.snapTo(pos.value - by / zoom.coerceAtLeast(.1f)) } }

    /**
     * A wheel pan (G7): the field glides to where the notches so far add up to, and settles on the nearest cover shortly
     * after the last one. Each notch used to jump in a single frame and leave the covers off centre.
     */
    internal fun pan(by: Offset) {
        val to = (wheelTo ?: pos.value) + by / zoom.coerceAtLeast(.1f)
        job?.cancel(); resting = false; wheelTo = to
        job = scope.launch {
            if (motion.reduced) pos.snapTo(to) else pos.animateTo(to, tween(RiffDrift.wheelGlideMs, easing = LinearOutSlowInEasing))
            delay(RiffDrift.wheelRestMs)
            go(DriftLayout.nearest(places, pos.value))
        }
    }
    private var wheelTo: Offset? = null

    /** Brings place [i] to the middle. */
    fun go(i: Int, velocity: Offset = Offset.Zero) {
        val to = places.getOrNull(i) ?: return
        target = i; asked++; wheelTo = null; job?.cancel(); resting = false
        job = scope.launch { pos.animateTo(to, driftSpec(motion), velocity); resting = true }
    }
    internal fun release(velocity: Offset) = go(DriftLayout.nearest(places, pos.value + velocity * RiffDrift.flick), velocity)
    fun step(right: Int, down: Int) = go(DriftLayout.step(places, middle, right, down))

    /** Ctrl+wheel: a factor above 1 zooms in, below 1 out. */
    fun zoomBy(factor: Float) { zoom = (zoom * factor).coerceIn(RiffDrift.minZoom, RiffDrift.maxZoom) }
    fun resetZoom() { zoom = 1f }

    /** One wheel notch: pan by default, zoom while Ctrl is held (or [ctrl]). */
    fun wheel(delta: Offset, ctrl: Boolean) {
        val wheel = DriftLayout.wheel(delta, ctrl, zoom, RiffDrift.minZoom, RiffDrift.maxZoom, RiffDrift.wheelPan, RiffDrift.wheelZoom)
        if (ctrl) zoom = wheel.zoom else pan(wheel.pan)
    }
}

@Composable
internal fun rememberDriftState(key: Any?, first: Int = 0): DriftState {
    val scope = rememberCoroutineScope()
    return remember(key) { DriftState(first, scope) }
}

private fun driftSpec(policy: MotionPolicy): FiniteAnimationSpec<Offset> = GlassMotion.settle(policy)

private fun driftGrowth(policy: MotionPolicy): FiniteAnimationSpec<Float> =
    if (policy.reduced) snap() else tween((GlassMotion.artworkMs * policy.scale).toInt().coerceAtLeast(1), easing = GlassMotion.calmEasing)

private val DRIFT_NEXT = "Next record"
private val DRIFT_PREVIOUS = "Previous record"

/**
 * 0.50.0 Phase 2.4 (T4.4): any number of covers on one field that is dragged in every direction and snaps to a cover; the
 * middle one swells ([DriftLayout]). Only what can be seen is composed, and a drag moves layers without composing again.
 *
 * Desktop input: a click-drag with an inertia flick, a wheel that pans and a Ctrl+wheel that zooms, arrows that step and
 * Enter/Space that opens the middle cover, Escape that resets the zoom. The field is one thing to NVDA: the middle cover,
 * with the ones beside it as actions; [listFallback] swaps in a plain list for keyboard-only and screen-reader use.
 */
@Composable
internal fun DriftField(state: DriftState, cards: List<ProviderHomeCard>, modifier: Modifier = Modifier,
    round: (ProviderHomeCard) -> Boolean = { it.kind == CatalogKind.Artist }, anyOpens: Boolean = false,
    listFallback: Boolean = false, owner: String = com.musicglass.data.Scopes.GUEST,
    top: Dp = RiffDrift.sinkTop, bottom: Dp = RiffDrift.sinkBottom,
    describe: (Int) -> String = { i -> cards.getOrNull(i)?.let { "${it.title}. ${it.subtitle}" }.orEmpty() },
    onTap: (Int) -> Unit = {}, onEscape: () -> Unit = {}) {
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current
    SideEffect { state.set(cards.size, motion) }

    if (listFallback) {
        DriftFieldList(cards, modifier, owner, onTap)
        return
    }

    var size by remember { mutableStateOf(IntSize.Zero) }
    val grown = remember(state) { Animatable(if (motion.reduced) 1f else 0f) }
    LaunchedEffect(state) { grown.animateTo(1f, driftGrowth(motion)) }

    Box(modifier.onSizeChanged { size = it }.testTag("drift_field")
        .semantics {
            contentDescription = describe(state.middle)
            role = Role.Button
            stateDescription = "${state.middle + 1} of ${cards.size}"
            onClick(label = "Open") { onTap(state.middle); true }
            customActions = listOf(
                CustomAccessibilityAction(DRIFT_NEXT) { state.go((state.middle + 1).coerceAtMost(cards.lastIndex.coerceAtLeast(0))); true },
                CustomAccessibilityAction(DRIFT_PREVIOUS) { state.go((state.middle - 1).coerceAtLeast(0)); true })
        }
        .onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) false else when (DriftLayout.keyAction(event.key)) {
                DriftLayout.KeyAction.Left -> { state.step(-1, 0); true }
                DriftLayout.KeyAction.Right -> { state.step(1, 0); true }
                DriftLayout.KeyAction.Down -> { state.step(0, 1); true }
                DriftLayout.KeyAction.Up -> { state.step(0, -1); true }
                DriftLayout.KeyAction.Open -> { onTap(state.middle); true }
                DriftLayout.KeyAction.Escape -> { state.resetZoom(); onEscape(); true }
                DriftLayout.KeyAction.None -> false
            }
        }
        .focusable()
        .pointerInput(state, density) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val asked = state.asked
                val moving = state.hold()
                val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                val first = awaitTouchSlopOrCancellation(down.id) { change, over ->
                    change.consume(); state.drag(over / (density.density * RiffDrift.drag))
                }
                if (first != null) {
                    drag(first.id) { change ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        state.drag(change.positionChange() / (density.density * RiffDrift.drag))
                        change.consume()
                    }
                    val v = tracker.calculateVelocity()
                    state.release(Offset(-v.x, -v.y) / (density.density * RiffDrift.drag))
                } else if (moving && state.asked == asked) state.release(Offset.Zero)
                else if (state.asked == asked) state.rest()
            }
        }
        .onPointerEvent(PointerEventType.Scroll) { event ->
            val change = event.changes.firstOrNull() ?: return@onPointerEvent
            val delta = change.scrollDelta
            if (delta.x != 0f || delta.y != 0f) {
                state.wheel(delta, event.keyboardModifiers.isCtrlPressed)
                event.changes.forEach { it.consume() }
            }
        }
        // Covers sink into the page under the heading and above the caption. Drop the Offscreen FBO while hidden.
        .then(
            if (LocalPageHidden.current) Modifier else Modifier
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    if (size.width <= 0 || size.height <= 0) return@drawWithContent
                    val a = (top.toPx() / size.height).coerceIn(0f, 1f)
                    val b = (1f - bottom.toPx() / size.height).coerceIn(a, 1f)
                    val soft = RiffDrift.sink.toPx() / size.height
                    val insideStart = (a + soft).coerceIn(a, b)
                    val insideEnd = (b - soft).coerceIn(insideStart, b)
                    val faint = Color.Black.copy(alpha = RiffDrift.faintAlpha)
                    drawRect(Brush.verticalGradient(0f to faint, a to faint, insideStart to Color.Black,
                        insideEnd to Color.Black, b to faint, 1f to faint), blendMode = BlendMode.DstIn)
                },
        )) {
        val middle = state.middle
        val centre = with(density) { (top.toPx() + size.height - bottom.toPx()) / 2f }
        val widthDp = with(density) { size.width.toDp().value }
        val heightDp = with(density) { size.height.toDp().value }
        val spareDp = RiffDrift.spare.value
        val shown = remember(state.places, middle, size, state.zoom) {
            val here = state.places.getOrNull(middle) ?: Offset.Zero
            DriftLayout.visible(state.places, here, widthDp, heightDp, spareDp, state.zoom)
        }
        val pixels = remember(density.density) { artworkRequestPixels(with(density) { DriftLayout.SIDE.dp.toPx() }) }
        shown.forEach { i ->
            val card = cards.getOrNull(i) ?: return@forEach
            key(card.key()) {
                val place = state.places[i]
                val away = ((place - (state.places.getOrNull(middle) ?: Offset.Zero)).getDistance() / 10f).roundToInt()
                val roundCard = round(card)
                Box(Modifier.zIndex(200f - away).align(Alignment.TopCenter).requiredSize(DriftLayout.SIDE.dp)
                    .graphicsLayer {
                        val to = place - state.at
                        val spot = DriftLayout.spot(to.x, to.y, grown.value)
                        if (spot == null) { alpha = RiffDrift.hiddenAlpha; return@graphicsLayer }
                        translationX = (spot.x * state.zoom).dp.toPx()
                        translationY = centre - this.size.height / 2f + (spot.y * state.zoom).dp.toPx()
                        scaleX = spot.scale * state.zoom; scaleY = spot.scale * state.zoom; alpha = spot.alpha
                    }
                    .clearAndSetSemantics {}
                    .clip(if (roundCard) CircleShape else RoundedCornerShape(RiffRadius.artwork))
                    .riffClickable(label = card.title) { if (anyOpens || i == state.middle) onTap(i) else state.go(i) }
                    .semantics { contentDescription = card.title }) {
                    Box(Modifier.matchParentSize().background(RiffColors.white.copy(alpha = RiffHome.placeholder))
                        .trackArtwork(card.song(owner), pixels, card.collectionFallbackKey()))
                }
            }
        }
    }
}

/**
 * The field's keyboard and screen-reader fallback: one plain row per cover, in field order, so NVDA can read the names
 * and every cover is a normal button ([DriftField]'s list alternative, 0.50.0 Phase 2.4).
 */
@Composable
private fun DriftFieldList(cards: List<ProviderHomeCard>, modifier: Modifier, owner: String, onTap: (Int) -> Unit) {
    val density = LocalDensity.current
    val pixels = remember(density.density) { artworkRequestPixels(with(density) { RiffDrift.fallbackArt.toPx() }) }
    LazyColumn(modifier.fillMaxSize().testTag("drift_list")) {
        itemsIndexed(cards, key = { _, card -> card.key() }) { i, card ->
            Row(Modifier.fillMaxWidth().heightIn(min = RiffDrift.fallbackRow)
                .riffClickable(role = Role.Button, label = card.title) { onTap(i) }
                .semantics { contentDescription = card.title }
                .padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.tight),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
                Box(Modifier.size(RiffDrift.fallbackArt).clip(RoundedCornerShape(RiffRadius.artwork))
                    .background(RiffColors.white.copy(alpha = RiffHome.placeholder)).trackArtwork(card.song(owner), pixels, card.collectionFallbackKey()))
                Column(Modifier.weight(1f)) {
                    RiffText(card.title, style = RiffText.rowTitle)
                    val line = withPlayCount(card.subtitle, rememberPlayCount(card))
                    if (line.isNotBlank()) RiffText(line, style = RiffText.subtitle, color = RiffColors.muted)
                }
            }
        }
    }
}
