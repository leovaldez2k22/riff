/*
 * Adapted from Kyant0/AndroidLiquidGlass 2.0.1, catalog files components/LiquidToggle.kt,
 * utils/DampedDragAnimation.kt and utils/DragGestureInspector.kt (https://github.com/Kyant0/AndroidLiquidGlass),
 * licensed under the Apache License, Version 2.0 (http://www.apache.org/licenses/LICENSE-2.0).
 *
 * Modified for Riff (13 November 2026): Riff's pink and dark track instead of the demo's system-theme greens; Riff
 * haptics; reduced motion (no press swell, stretch or lens travel); Solid controls (opaque, no capture); switch
 * semantics for screen readers; a touch area of at least 48 dp; the drag helper trimmed to what the toggle uses and
 * timed by the app's monotonic clock.
 */
package com.musicglass.personal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Kyant's liquid glass switch (owner, 13 Nov: "make the switches like Kyant's"). The thumb is a glass capsule: at rest
 * a white pill, pressed or dragged it swells into clear glass that bends what is under it, with colour fringes.
 * A tap flips it; a drag carries the thumb and it lands on the nearer side.
 */
@Composable internal fun RiffLiquidToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit, backdrop: Backdrop,
    label: String, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(checked)
    val change by rememberUpdatedState(onCheckedChange)
    fun set(value: Boolean) { if (value != current) { uiHaptic(if (value) HapticCue.ToggleOn else HapticCue.ToggleOff); change(value) } }
    LiquidSwitch(checked, ::set, ownsTap = true, backdrop = backdrop,
        modifier = modifier.size(RiffLiquidSwitch.touch).testTag("liquid_toggle").semantics(mergeDescendants = true) {
            role = Role.Switch; contentDescription = label
            toggleableState = ToggleableState(checked)
            onClick { set(!current); true }
        })
}

/**
 * Phase 7.2.2: the app's switch, drawn as Kyant's. Only drawing and a drag: the row around it is what toggles and what a
 * screen reader hears, so this adds no semantics and leaves taps to the row. With [onCheckedChange], the thumb can also
 * be dragged across, as on Kyant's; the drag consumes the touch, so the row does not toggle a second time. It samples
 * its own track only (7.1: the thumb is never part of the source it bends).
 */
@Composable internal fun GlassSwitch(checked: Boolean, modifier: Modifier = Modifier, color: Color = Pink, onCheckedChange: ((Boolean) -> Unit)? = null) {
    val current by rememberUpdatedState(checked)
    val change by rememberUpdatedState(onCheckedChange)
    val drag: ((Boolean) -> Unit)? = if (onCheckedChange == null) null else { value ->
        if (value != current) { uiHaptic(if (value) HapticCue.ToggleOn else HapticCue.ToggleOff); change?.invoke(value) }
    }
    LiquidSwitch(checked, drag, ownsTap = false, backdrop = null, modifier = modifier.size(RiffLiquidSwitch.track), color = color)
}

/**
 * Kyant's switch itself. [ownsTap]: a tap on it flips it (the gallery's own switch) rather than the row around it.
 * [set] null: it cannot be dragged, only pressed. [backdrop] null: the thumb bends its own track only.
 */
@Composable private fun LiquidSwitch(checked: Boolean, set: ((Boolean) -> Unit)?, ownsTap: Boolean, backdrop: Backdrop?, modifier: Modifier, color: Color = Pink) {
    // As Riff's own glass reads them: Solid controls arrive as the Solid quality, reduced motion
    // as the motion policy; both have defaults, so a screen shown without the app's settings still draws.
    val reduced = LocalMotionPolicy.current.reduced
    val solid = LocalGlassStyle.current.quality == GlassQuality.Solid
    val current by rememberUpdatedState(checked)
    val setter by rememberUpdatedState(set)
    val slop = LocalViewConfiguration.current.touchSlop

    val density = LocalDensity.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val travel = with(density) { RiffLiquidSwitch.travel.toPx() }
    val scope = rememberCoroutineScope()
    var dragged by remember { mutableStateOf(false) }
    val pulled = remember { floatArrayOf(0f, 0f) }
    var landed by remember { mutableIntStateOf(0) }
    var fraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }
    val motion = remember(scope, reduced, ltr, travel, slop) {
        LiquidDrag(scope, fraction, pressedScale = if (reduced) 1f else LIQUID_PRESSED_SCALE, reduced = reduced,
            // The list around it scrolls with this finger: nothing was tapped, and nothing had moved yet.
            onTaken = { pulled.fill(0f); if (dragged) { fraction = if (current) 1f else 0f; dragged = false } },
            onDragStopped = {
                pulled.fill(0f)
                val to = setter
                when {
                    dragged && to != null -> { fraction = if (fraction >= .5f) 1f else 0f; to(fraction == 1f); landed++ }
                    ownsTap && to != null -> { fraction = if (current) 0f else 1f; to(fraction == 1f) }
                }
                dragged = false
            },
            onDrag = { amount ->
                // A drag only once the finger has moved past the touch slop, so a shaky tap still reaches the row, and
                // more across than up or down, so a list still scrolls from here.
                if (setter == null) return@LiquidDrag false
                pulled[0] += amount.x; pulled[1] += amount.y
                if (!dragged && abs(pulled[0]) > slop && abs(pulled[0]) > abs(pulled[1])) dragged = true
                if (dragged) { val delta = amount.x / travel; fraction = (if (ltr) fraction + delta else fraction - delta).fastCoerceIn(0f, 1f) }
                dragged
            })
    }
    LaunchedEffect(motion) { snapshotFlow { fraction }.collectLatest { motion.updateValue(it) } }
    LaunchedEffect(motion, checked) {
        val target = if (checked) 1f else 0f
        if (target != fraction) { fraction = target; motion.animateToValue(target) }
    }
    // Where a drag was not granted (a permission refused), the thumb goes back to what is so.
    LaunchedEffect(landed) {
        if (landed == 0) return@LaunchedEffect
        delay(LIQUID_GRANTED_MS)
        if (!dragged) fraction = if (current) 1f else 0f
    }

    val trackBackdrop = rememberLayerBackdrop()
    val trackView = rememberBackdrop(trackBackdrop) { draw ->
        val p = motion.pressProgress
        scale(lerp(2f / 3f, .75f, p), lerp(0f, .75f, p)) { draw() }
    }
    val source = if (backdrop == null) trackView else rememberCombinedBackdrop(backdrop, trackView)
    val inset = with(density) { RiffLiquidSwitch.inset.toPx() }
    val canvas = remember { CanvasProbe() }
    Box(modifier.then(motion.modifier), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.layerBackdrop(trackBackdrop).clip(LIQUID_CAPSULE).drawBehind { drawRect(lerp(LIQUID_TRACK, color, motion.value)) }
            .size(RiffLiquidSwitch.track))
        val thumb = Modifier.graphicsLayer {
            translationX = if (ltr) lerp(inset, inset + travel, motion.value) else lerp(-inset, -(inset + travel), motion.value)
        }
        if (solid) Box(thumb.size(RiffLiquidSwitch.thumb).background(White, CircleShape))
        else Box(thumb.probeCanvas(canvas).drawBackdrop(
            backdrop = source,
            shape = { LIQUID_CAPSULE },
            effects = {
                val p = motion.pressProgress
                blur(RiffLiquidSwitch.blur.toPx() * (1f - p))
                lens(RiffLiquidSwitch.lensHeight.toPx() * p, RiffLiquidSwitch.lensAmount.toPx() * p, chromaticAberration = true)
            },
            highlight = { canvas.highlight(Highlight.Ambient.copy(width = Highlight.Ambient.width / 1.5f, blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                alpha = motion.pressProgress)) },
            shadow = { Shadow(radius = RiffLiquidSwitch.shadow, color = Color.Black.copy(alpha = .05f)) },
            innerShadow = { val p = motion.pressProgress; InnerShadow(radius = RiffLiquidSwitch.shadow * p, alpha = p) },
            layerBlock = {
                scaleX = motion.scaleX; scaleY = motion.scaleY
                if (!reduced) {
                    val velocity = motion.velocity / 50f
                    scaleX /= 1f - (velocity * .75f).fastCoerceIn(-.2f, .2f)
                    scaleY *= 1f - (velocity * .25f).fastCoerceIn(-.2f, .2f)
                }
            },
            onDrawSurface = { drawRect(White.copy(alpha = 1f - motion.pressProgress)) }
        ).size(RiffLiquidSwitch.thumb))
    }
}

/** Kyant's Capsule, as a 50 % rounded shape: Riff imports no class from Kyant's Shapes (6.1.2). */
private val LIQUID_CAPSULE = RoundedCornerShape(50)
private val LIQUID_TRACK = Color(0xFF787880).copy(alpha = .36f)
private const val LIQUID_PRESSED_SCALE = 1.5f
/** How long whoever keeps the setting has to take a drag up. */
private const val LIQUID_GRANTED_MS = 600L

/**
 * Kyant's damped drag: the value, its velocity, how far pressed, and the thumb's swell, each on its own spring.
 * [onTaken] hears instead of [onDragStopped] when something around it, such as a list that scrolls, took the touch; without
 * it that is not looked for.
 */
internal class LiquidDrag(private val scope: CoroutineScope, initialValue: Float, private val pressedScale: Float,
    private val reduced: Boolean, private val onDragStopped: LiquidDrag.() -> Unit, private val onTaken: (LiquidDrag.() -> Unit)? = null, private val onDrag: LiquidDrag.(Offset) -> Boolean) {
    private val valueAnimation = Animatable(initialValue, .001f)
    private val velocityAnimation = Animatable(0f, 5f)
    private val pressAnimation = Animatable(0f, .001f)
    private val scaleXAnimation = Animatable(1f, .001f)
    private val scaleYAnimation = Animatable(1f, .001f)
    private val mutex = MutatorMutex()
    private val tracker = VelocityTracker()

    val value: Float get() = valueAnimation.value
    val targetValue: Float get() = valueAnimation.targetValue
    val pressProgress: Float get() = pressAnimation.value
    val scaleX: Float get() = scaleXAnimation.value
    val scaleY: Float get() = scaleYAnimation.value
    val velocity: Float get() = velocityAnimation.value

    val modifier: Modifier = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(false, PointerEventPass.Initial)
            val down = awaitFirstDown(false)
            press()
            var pointer = down.id
            var taken = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.fastFirstOrNull { it.id == pointer } ?: break
                if (change.isConsumed) { taken = true; break }
                if (change.changedToUpIgnoreConsumed()) {
                    val other = event.changes.fastFirstOrNull { it.pressed }
                    if (other == null) break else { pointer = other.id; continue }
                }
                // A drag that moves the thumb takes the touch, so a row around the switch does not also take it as a tap.
                if (change.previousPosition != change.position && onDrag(change.positionChange())) change.consume()
                // What scrolls around it takes the touch after this has seen it, so it is looked at once more; or the
                // thumb would follow the sway of a finger that scrolls, and stop the list.
                else if (onTaken != null && awaitPointerEvent(PointerEventPass.Final).changes.any { it.id == pointer && it.isConsumed }) { taken = true; break }
            }
            // Ended or cancelled, the thumb lands on a side, as in Kyant's inspector.
            if (taken && onTaken != null) onTaken.invoke(this@LiquidDrag) else onDragStopped()
            release()
        }
    }

    fun press() {
        if (reduced) return
        tracker.resetTracking()
        scope.launch {
            launch { pressAnimation.animateTo(1f, PRESS) }
            launch { scaleXAnimation.animateTo(pressedScale, SCALE_X) }
            launch { scaleYAnimation.animateTo(pressedScale, SCALE_Y) }
        }
    }

    fun release() {
        if (reduced) return
        scope.launch {
            withFrameNanos { }
            if (value != targetValue) snapshotFlow { valueAnimation.value }.filter { abs(it - valueAnimation.targetValue) < .025f }.first()
            launch { pressAnimation.animateTo(0f, PRESS) }
            launch { scaleXAnimation.animateTo(1f, SCALE_X) }
            launch { scaleYAnimation.animateTo(1f, SCALE_Y) }
        }
    }

    fun updateValue(target: Float) {
        val to = target.coerceIn(0f, 1f)
        scope.launch { if (reduced) valueAnimation.snapTo(to) else valueAnimation.animateTo(to, VALUE) { updateVelocity() } }
    }

    fun animateToValue(target: Float) {
        scope.launch {
            mutex.mutate {
                if (reduced) { valueAnimation.snapTo(target.coerceIn(0f, 1f)); return@mutate }
                press()
                launch { valueAnimation.animateTo(target.coerceIn(0f, 1f), VALUE) }
                if (velocity != 0f) launch { velocityAnimation.animateTo(0f, VELOCITY) }
                release()
            }
        }
    }

    private fun updateVelocity() {
        tracker.addPosition(AndroidAppClocks.monotonicMillis(), Offset(value, 0f))
        val target = tracker.calculateVelocity().x
        scope.launch { velocityAnimation.animateTo(target, VELOCITY) }
    }

    /** Kyant's springs, as in the demo: they follow the finger, so they keep their own timing (Feature 35). */
    private companion object {
        val VALUE = spring(1f, 1000f, .001f)  // motion: gesture
        val VELOCITY = spring(.5f, 300f, .01f)  // motion: gesture
        val PRESS = spring(1f, 1000f, .001f)  // motion: gesture
        val SCALE_X = spring(.6f, 250f, .001f)  // motion: gesture
        val SCALE_Y = spring(.7f, 250f, .001f)  // motion: gesture
    }
}
