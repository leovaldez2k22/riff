package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.times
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
import kotlin.math.abs

/**
 * Recovery R4.4 (M31): the phone's Kyant liquid switch as a face. The row around it owns the tap and the semantics (as
 * the phone's `GlassSwitch` does); this draws the track, the travelling thumb, the swell while pressed and the white
 * rest face that clears into glass. Solid draws an opaque white thumb and captures nothing; reduced motion snaps the
 * travel and keeps the thumb at rest.
 *
 * The thumb follows the phone: it is the `Control` role with `RiffLiquidSwitch.lensHeight/lensAmount`, at
 * `RiffLiquidSwitch.blur`. A small drag across the track carries the thumb with the pointer and lands on the nearer side
 * when let go, past half-way deciding, as the phone does; the tap stays the row's.
 */
@Composable
internal fun RiffLiquidSwitch(checked: Boolean, modifier: Modifier = Modifier, onCheckedChange: ((Boolean) -> Unit)? = null) {
    val motion = LocalMotionPolicy.current
    val accent = LocalAccent.current
    val quality = LocalGlassStyle.current.quality
    val solid = quality == GlassQuality.Solid
    // UI-16: only Full draws Kyant's thumb; Frost and Reduced use the lightweight face, Solid the opaque one.
    val kyantThumb = liquidThumbUsesKyant(quality)
    // The callback is read through a state so a recomposition never restarts the gesture mid-drag.
    val change by rememberUpdatedState(onCheckedChange)
    val animated = remember { Animatable(if (checked) 1f else 0f) }
    // A drag follows the pointer, so the thumb must not be animated back to `checked` while the finger is down.
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }
    LaunchedEffect(checked, dragging) {
        if (!dragging) animated.animateTo(if (checked) 1f else 0f, GlassMotion.settle(motion))
    }
    val shown = if (dragging) dragFraction else animated.value
    // The press swell only shows on glass; Solid thumbs stay put, as on the phone.
    var pressed by remember { mutableStateOf(false) }
    val press by animateFloatAsState(if (pressed && !solid && !motion.reduced) 1f else 0f,
        GlassMotion.settle(motion), label = "liquid switch press")
    val inset = RiffLiquidSwitch.inset
    val travel = RiffLiquidSwitch.travel
    val travelPx = with(LocalDensity.current) { travel.toPx() }
    val capsule = RoundedCornerShape(50)
    Box(
        modifier.size(RiffLiquidSwitch.touch)
            // The face watches the pointer to swell, and (with a callback) to carry the thumb across.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.none { it.pressed }) break
                        }
                    } finally {
                        pressed = false
                    }
                }
            }
            .pointerInput(Unit) {
                if (change == null) return@pointerInput
                var pulled = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        pulled = 0f
                        dragFraction = animated.value
                    },
                    onHorizontalDrag = { change, amount ->
                        // motion: gesture — the thumb follows the finger while it is down.
                        pulled += amount
                        if (!dragging && abs(pulled) > viewConfiguration.touchSlop) dragging = true
                        if (dragging) {
                            change.consume()
                            dragFraction = (dragFraction + amount / travelPx).coerceIn(0f, 1f)
                        }
                    },
                    onDragEnd = {
                        if (dragging) change?.invoke(dragFraction >= .5f)
                        dragging = false
                    },
                    onDragCancel = { dragging = false },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        // Track 13 perf: only allocate the per-switch offscreen FBO and Kyant lens shader while pressed or dragged.
        // At rest the thumb is 94% opaque white, so drawing the crisp pill directly eliminates 10-15 idle FBOs on Settings.
        val liveLens = kyantThumb && (press > 0.01f || dragging)
        val trackBackdrop = if (liveLens) rememberLayerBackdrop() else null
        val shellBackdrop = if (liveLens) LocalRiffBackdrop.current?.kyant else null
        val thumbBackdrop = if (trackBackdrop != null && shellBackdrop != null) {
            rememberCombinedBackdrop(
                shellBackdrop,
                rememberBackdrop(trackBackdrop) { drawBackdrop ->
                    val sX = 0.67f + 0.08f * press
                    val sY = 0.75f * press.coerceAtLeast(0.15f)
                    scale(sX, sY) { drawBackdrop() }
                },
            )
        } else {
            trackBackdrop
        }
        Box(
            Modifier.size(RiffLiquidSwitch.track)
                .then(if (trackBackdrop != null) Modifier.layerBackdrop(trackBackdrop) else Modifier)
                .clip(capsule)
                .background(lerp(RiffLiquidSwitch.trackColour, accent, shown), capsule),
        )
        val grow = 1f + (RiffLiquidSwitch.PRESSED_SCALE - 1f) * press
        val thumb = Modifier.offset { IntOffset((inset + travel * shown).roundToPx(), 0) }
            .size(RiffLiquidSwitch.thumb)
            .graphicsLayer {
                scaleX = grow
                scaleY = grow
            }
        Box(thumb) {
            when {
                solid -> Box(Modifier.matchParentSize().background(RiffColors.white, capsule))
                !liveLens -> Box(Modifier.matchParentSize()
                    .riffLightweightGlass(RiffGlassRole.Control, capsule, tint = RiffLiquidThumb.surfaceColor(press)))
                else -> {
                    // Authentic Kyant 2.0.1 LiquidToggle thumb (Full only, D18): refracts the colored track + background
                    // with chromatic aberration, ambient highlight, drop shadow, and inner depth shadow while pressed.
                    Box(
                        Modifier.matchParentSize().drawBackdrop(
                            backdrop = checkNotNull(thumbBackdrop),
                            shape = { capsule },
                            effects = {
                                blur(RiffLiquidSwitch.blur.toPx() * (1f - press))
                                val lensFactor = 0.35f + 0.65f * press
                                lens(
                                    RiffLiquidSwitch.lensHeight.toPx() * lensFactor,
                                    RiffLiquidSwitch.lensAmount.toPx() * lensFactor,
                                    depthEffect = true,
                                    chromaticAberration = true,
                                )
                            },
                            highlight = {
                                Highlight.Ambient.copy(
                                    width = Highlight.Ambient.width / 1.5f,
                                    blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                                    alpha = RiffLiquidThumb.highlightAlpha(press),
                                )
                            },
                            shadow = {
                                Shadow(
                                    radius = RiffLiquidSwitch.shadow,
                                    color = RiffLiquidThumb.shadowColor,
                                )
                            },
                            innerShadow = {
                                InnerShadow(
                                    radius = RiffLiquidSwitch.shadow * press,
                                    alpha = press,
                                )
                            },
                            onDrawSurface = {
                                drawRect(RiffLiquidThumb.surfaceColor(press))
                            },
                        ),
                    )
                }
            }
        }
    }
}
