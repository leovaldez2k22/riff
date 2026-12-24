/*
 * Adapted from Kyant0/AndroidLiquidGlass 2.0.1, catalog file components/LiquidSlider.kt
 * (https://github.com/Kyant0/AndroidLiquidGlass), licensed under the Apache License, Version 2.0
 * (http://www.apache.org/licenses/LICENSE-2.0).
 *
 * Modified for Riff (13 November 2026): only the drawing is Kyant's. Material 3's Slider keeps the range, steps,
 * disabled state, finish callback, screen-reader values and Riff's haptics (K §4, LiquidSlider adaptation); Riff's pink
 * instead of the demo's blue; Riff's settle motion instead of the demo's springs, so reduced motion holds still;
 * Solid controls draw an opaque thumb and capture nothing.
 */
package com.musicglass.personal

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.times
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow

/** Kyant's slider track: grey, filled with [tint] up to [fraction]; recorded into [source] for the thumb to bend. */
@Composable internal fun LiquidSliderTrack(fraction: Float, enabled: Boolean, source: LayerBackdrop, tint: Color = Pink) {
    Canvas(Modifier.fillMaxWidth().height(RiffLiquidSlider.track).layerBackdrop(source)) {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val radius = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(LIQUID_SLIDER_TRACK.copy(alpha = if (enabled) LIQUID_SLIDER_TRACK.alpha else LIQUID_SLIDER_TRACK.alpha / 2), cornerRadius = radius)
        val f = fraction.coerceIn(0f, 1f)
        if (f > 0f) {
            val w = size.width * f
            drawRoundRect(if (enabled) tint else tint.copy(alpha = .35f), topLeft = Offset(if (rtl) size.width - w else 0f, 0f), size = Size(w, size.height), cornerRadius = radius)
        }
    }
}

/**
 * Kyant's slider thumb: a white capsule at rest that, while [held], swells 1.5× into clear glass bending the [source]
 * track under it, with colour fringes. The thumb is never in the track it samples (7.1).
 */
@Composable internal fun LiquidSliderThumb(held: Boolean, source: LayerBackdrop) {
    val motion = LocalMotionPolicy.current
    val solid = LocalGlassStyle.current.quality == GlassQuality.Solid
    val press by animateFloatAsState(if (held && !solid) 1f else 0f, GlassMotion.settle(motion), label = "liquid slider thumb")
    // The slider lays out a thumb of a fixed size; the held thumb grows from its centre, so the track never moves.
    Box(Modifier.size(RiffLiquidSlider.thumb), contentAlignment = Alignment.Center) {
        if (solid) return@Box Box(Modifier.size(RiffLiquidSlider.thumb).background(White, LIQUID_SLIDER_CAPSULE))
        val canvas = remember { CanvasProbe() }
        val track = rememberBackdrop(source) { draw -> scale(lerp(2f / 3f, 1f, press), lerp(0f, 1f, press)) { draw() } }
        Box(Modifier.probeCanvas(canvas).drawBackdrop(
            backdrop = track,
            shape = { LIQUID_SLIDER_CAPSULE },
            effects = {
                blur(RiffLiquidSlider.blur.toPx() * (1f - press))
                lens(RiffLiquidSlider.lensHeight.toPx() * press, RiffLiquidSlider.lensAmount.toPx() * press, chromaticAberration = true)
            },
            highlight = { canvas.highlight(Highlight.Ambient.copy(width = Highlight.Ambient.width / 1.5f, blurRadius = Highlight.Ambient.blurRadius / 1.5f, alpha = press)) },
            shadow = { Shadow(radius = RiffLiquidSlider.shadow, color = Color.Black.copy(alpha = .05f)) },
            innerShadow = { InnerShadow(radius = RiffLiquidSlider.shadow * press, alpha = press) },
            // The swell goes through Kyant's layer, so the sampled track stays lined up under the grown thumb.
            layerBlock = { val grow = if (motion.reduced) 1f else lerp(1f, RiffLiquidSlider.PRESSED_SCALE, press); scaleX = grow; scaleY = grow },
            onDrawSurface = { drawRect(White.copy(alpha = 1f - press)) }
        ).size(RiffLiquidSlider.thumb))
    }
}

private val LIQUID_SLIDER_CAPSULE = RoundedCornerShape(50)
private val LIQUID_SLIDER_TRACK = Color(0xFF787880).copy(alpha = .36f)

/**
 * 7.2.3: a slider thumb that is Kyant glass while held and grows by [RiffGlassControl.held] (the player's seek bar);
 * with [rest] it is a white pill when let go, without it nothing shows at rest.
 */
@Composable internal fun KyantHeldThumb(lift: Float, track: RiffBackdrop, layer: LayerBackdrop, size: androidx.compose.ui.unit.DpSize, rest: Boolean) {
    DisposableEffect(track) { track.kyantReaders++; onDispose { track.kyantReaders-- } }
    val canvas = remember { CanvasProbe() }
    // The slider lays out a thumb of a fixed size; the held thumb overflows it from the centre, so the track never moves.
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (rest || lift > .01f) Box(Modifier.wrapContentSize(unbounded = true).requiredSize((1f + RiffGlassControl.held * lift) * size)
            .probeCanvas(canvas).drawBackdrop(
                backdrop = layer,
                shape = { LIQUID_SLIDER_CAPSULE },
                effects = { lens(RiffLiquidSlider.lensHeight.toPx() * lift, RiffLiquidSlider.lensAmount.toPx() * lift, chromaticAberration = true) },
                highlight = { canvas.highlight(Highlight.Default.copy(alpha = lift)) },
                shadow = { Shadow(radius = RiffLiquidSlider.shadow, color = Color.Black.copy(alpha = .05f * lift)) },
                onDrawSurface = { if (rest) drawRect(White.copy(alpha = 1f - lift)) }
            ))
    }
}
