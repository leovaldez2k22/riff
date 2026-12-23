package com.musicglass.personal.watch

import android.os.SystemClock
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import com.musicglass.personal.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Glass in Watch: the same as Listen's, over the page it stands on. Where there is no page to read it stays a plain tint. */
@Composable internal fun Modifier.watchGlass(corner: Dp? = null, role: GlassRole = GlassRole.Button, over: RiffBackdrop? = LocalPageBackdrop.current): Modifier {
    val shape = if (corner == null) CircleShape else RoundedCornerShape(corner)
    return (if (over == null) this else riffGlass(role, corner, backdrop = over, kyant = true)).clip(shape).background(WatchLook.soft)
}

/** The app beneath a menu or a sheet, for its glass. */
@Composable internal fun rememberFrosted(): FrostedBackdrop { val layer = rememberGraphicsLayer(); val view = LocalView.current
    return remember(layer) { FrostedBackdrop(layer) }.also { SideEffect { it.view = view } } }

/** Where the finger came down last, and the still it touched: a menu unfolds from the one, a video grows out of the other. */
internal class WatchTouch {
    private var finger = Offset.Zero; private var since = 0L
    /** The still of the card that was tapped, until its video fills the page. */
    var from by mutableStateOf<Rect?>(null)
    fun down(at: Offset) { finger = at; since = SystemClock.uptimeMillis() }
    /** Null when no finger asked, but a screen reader or a key. */
    fun anchor(reach: Int): IntRect? = if (since == 0L || SystemClock.uptimeMillis() - since > FRESH_MS) null else IntRect(IntOffset((finger.x - reach / 2).roundToInt(), (finger.y - reach / 2).roundToInt()), IntSize(reach, reach))
    private companion object { const val FRESH_MS = 3_000L }
}
internal val LocalWatchTouch = staticCompositionLocalOf { WatchTouch() }
internal fun Modifier.watchTouches(touch: WatchTouch): Modifier = pointerInput(touch) { awaitPointerEventScope { while (true) { val event = awaitPointerEvent(PointerEventPass.Initial); if (event.type == PointerEventType.Press) event.changes.firstOrNull()?.let { touch.down(it.position) } } } }

/** Remembers where a still is, so that the video opened from it can grow out of it. */
internal class StillPlace { var at: LayoutCoordinates? = null; fun bounds(): Rect? = at?.takeIf { it.isAttached }?.unclippedBoundsInRoot() }
@Composable internal fun rememberStillPlace() = remember { StillPlace() }
internal fun Modifier.stillPlace(place: StillPlace): Modifier = onGloballyPositioned { place.at = it }

/** Under the finger when there is room, otherwise above it, and never past an edge. */
internal fun watchMenuPosition(anchor: IntRect, window: IntSize, panel: IntSize, margin: Int, top: Int, bottom: Int): IntOffset {
    val least = top + margin; val most = (window.height - bottom - margin - panel.height).coerceAtLeast(least)
    val x = (anchor.right - panel.width).coerceIn(margin, (window.width - panel.width - margin).coerceAtLeast(margin))
    return IntOffset(x, (if (anchor.top <= most) anchor.top else anchor.bottom - panel.height).coerceIn(least, most))
}
/** Listen's floating menu, unfolding from where the finger is. [content] is given the way to close it. */
@Composable internal fun WatchFloatingMenu(name: String, onGone: () -> Unit, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val motion = LocalMotionPolicy.current; val touch = LocalWatchTouch.current; val reach = with(androidx.compose.ui.platform.LocalDensity.current) { WatchLook.touch.roundToPx() }
    val anchor = remember { touch.anchor(reach) }; var open by remember { mutableStateOf(true) }; val gone by rememberUpdatedState(onGone); val close = remember { { open = false } }
    LaunchedEffect(open) { if (!open) { if (!motion.reduced) delay((GlassMotion.exitMs(GlassMotion.selectionMs) * motion.scale).toLong()); gone() } }
    PlayerActionMenu(open, close, anchor, ::watchMenuPosition, name) { content(close) }
}

/** What is new in a list fades in, and what moves glides. */
@Composable internal fun LazyItemScope.arrives(): Modifier { val motion = LocalMotionPolicy.current
    return if (motion.reduced) Modifier else Modifier.animateItem(GlassMotion.timed(GlassMotion.screenMs, motion), GlassMotion.timed(GlassMotion.screenMs, motion), GlassMotion.exit(GlassMotion.selectionMs, motion)) }

/** How low a sheet stands: 0 at its place, 1 out of sight. */
private class Rising(private val scope: CoroutineScope) {
    var low by mutableFloatStateOf(1f); var high = 1; private var job: Job? = null
    fun by(px: Float): Float { job?.cancel(); val to = (low + px / high).coerceIn(0f, 1f); val used = (to - low) * high; low = to; return used }
    fun to(target: Float, spec: androidx.compose.animation.core.AnimationSpec<Float>, then: () -> Unit = {}) { job?.cancel(); job = scope.launch { animate(low, target, animationSpec = spec) { value, _ -> low = value }; then() } }
}
/** Let go: a flick down, or having come down far enough, puts the sheet away. */
internal fun sheetLeaves(low: Float, velocity: Float): Boolean = velocity > FLICK || low > .28f && velocity > -FLICK
private const val FLICK = 900f

/**
 * A sheet of glass that comes up over the page and follows the finger back down: by its handle and its heading, or by its
 * list once that is at its top. [over] is what lies under it. [content] is given what makes its heading pull the sheet.
 */
@Composable internal fun WatchRise(shown: Boolean, tag: String, over: RiffBackdrop?, onClose: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.(pulls: Modifier) -> Unit) {
    val motion = LocalMotionPolicy.current; val scope = rememberCoroutineScope(); val sheet = remember { Rising(scope) }; var here by remember { mutableStateOf(shown) }; val leave by rememberUpdatedState(onClose)
    LaunchedEffect(shown) { if (shown) { here = true; sheet.to(0f, GlassMotion.timed(GlassMotion.sheetMs, motion)) } else if (here) sheet.to(1f, GlassMotion.exit(GlassMotion.sheetMs, motion)) { here = false } }
    if (!here && !shown) return
    val back = RiffBackHandler(shown, motion.reduced, onClose)
    fun letGo(velocity: Float) { if (sheetLeaves(sheet.low, velocity)) { uiHaptic(HapticCue.Dismiss); leave() } else sheet.to(0f, GlassMotion.settle(motion)) }
    val scrolls = remember(motion) { object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource) = if (source == NestedScrollSource.UserInput && available.y < 0 && sheet.low > 0f) Offset(0f, sheet.by(available.y)) else Offset.Zero
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = if (source == NestedScrollSource.UserInput && available.y > 0) Offset(0f, sheet.by(available.y)) else Offset.Zero
        override suspend fun onPreFling(available: Velocity): Velocity { if (sheet.low <= 0f) return Velocity.Zero; letGo(available.y); return available } } }
    val pulls = Modifier.draggable(rememberDraggableState { sheet.by(it) }, Orientation.Vertical, onDragStopped = { letGo(it) })
    val own = rememberRiffBackdrop(); val top = RoundedCornerShape(topStart = WatchLook.cardCorner, topEnd = WatchLook.cardCorner)
    // Placed rather than drawn lower, so its glass reads what is under it where it is now.
    Box(modifier.onSizeChanged { sheet.high = it.height.coerceAtLeast(1) }.offset { IntOffset(0, ((sheet.low + back.progress.value * PEEK * (1 - sheet.low)) * sheet.high).roundToInt()) }.blockTouchesBelow().testTag(tag)) {
        // The glass goes on past the lower edge, where its own round corners are out of sight.
        Box(Modifier.matchParentSize().riffBackdropSource(own).layout { measurable, limits -> val more = WatchLook.cardCorner.roundToPx(); val piece = measurable.measure(limits.copy(minHeight = limits.maxHeight + more, maxHeight = limits.maxHeight + more)); layout(limits.maxWidth, limits.maxHeight) { piece.place(0, 0) } }
            .then(if (over == null) Modifier.clip(top).background(WatchLook.ground) else Modifier.riffGlass(GlassRole.Menu, WatchLook.cardCorner, backdrop = over, kyant = true).clip(top)).background(WatchLook.sheet))
        CompositionLocalProvider(LocalPageBackdrop provides own) { Column(Modifier.fillMaxSize().clip(top).nestedScroll(scrolls)) {
            Box(Modifier.fillMaxWidth().then(pulls).padding(vertical = WatchLook.badgeRise), contentAlignment = Alignment.Center) { Box(Modifier.size(RiffSheet.handle).clip(CircleShape).background(White.copy(alpha = .4f))) }
            content(pulls)
        } }
    }
}
/** How far the back gesture lowers a sheet before it is let go. */
private const val PEEK = .14f
