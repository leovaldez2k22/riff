package com.musicglass.personal

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection

/**
 * Feature 34.3: the player's hairline seek and volume bars. No thumb at rest (a glass one while held, Feature 2); the played part is white at 92 % on 26 %, and
 * the bar grows from [idle] to [dragged] while a finger is on it. The touch area stays 48 dp tall for TalkBack and
 * motor access (the plan's 34 dp is BitChord's; Riff keeps its own minimum).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThinSlider(value: Float, onValueChange: (Float) -> Unit, valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier, onValueChangeFinished: (() -> Unit)? = null, enabled: Boolean = true,
    haptics: SliderHaptics = SliderHaptics.Seek, idle: Dp = RiffPlayer.seekIdle, dragged: Dp = RiffPlayer.seekDragged,
    /** How much has loaded, 0 to 1, drawn between the track and the played part (13 Nov). Read only while drawing. */
    loaded: (() -> Float)? = null) {
    val feedback = remember(haptics) { SliderHapticTracker(haptics) }
    val mark = LocalSeekMark.current
    val interaction = remember { MutableInteractionSource() }
    val dragging by interaction.collectIsDraggedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val motion = LocalMotionPolicy.current
    val track = rememberRiffBackdrop()
    val height by animateDpAsState(if (dragging || pressed) dragged else idle, GlassMotion.timed(GlassMotion.pressMs, motion), label = "thin slider")
    Slider(state = heldSliderState(value, valueRange),
        onValueChange = { feedback.change(it, valueRange, mark)?.let(::uiHaptic); onValueChange(it) },
        enabled = enabled, interactionSource = interaction,
        onValueChangeFinished = { onValueChangeFinished?.invoke(); feedback.finish()?.let(::uiHaptic) },
        // Feature 2: no thumb at rest (Feature 34); a glass one while held, bending the bar.
        thumb = { GlassThumb(dragging || pressed, track, DpSize(RiffPlayer.seekThumbSpace * 2, RiffPlayer.seekThumbSpace), rest = false) },
        track = { state ->
            Canvas(Modifier.fillMaxWidth().height(height).riffBackdropSource(track)) {
                val rtl = layoutDirection == LayoutDirection.Rtl
                val radius = CornerRadius(size.height / 2, size.height / 2)
                drawRoundRect(White.copy(alpha = if (enabled) .26f else .12f), cornerRadius = radius)
                val ahead = loaded?.invoke()?.coerceIn(0f, 1f) ?: 0f
                if (ahead > 0 && enabled) {
                    val w = size.width * ahead
                    drawRoundRect(White.copy(alpha = .45f), topLeft = Offset(if (rtl) size.width - w else 0f, 0f), size = Size(w, size.height), cornerRadius = radius)
                }
                val span = (state.trackRange.endInclusive - state.trackRange.start).coerceAtLeast(.001f)
                val fraction = ((state.value - state.trackRange.start) / span).coerceIn(0f, 1f)
                if (fraction > 0) {
                    val w = size.width * fraction
                    drawRoundRect(White.copy(alpha = if (enabled) .92f else .35f), topLeft = Offset(if (rtl) size.width - w else 0f, 0f), size = Size(w, size.height), cornerRadius = radius)
                }
            }
        }, modifier = modifier.heightIn(min = RiffSpace.touch))
}

/** A slider whose value is held by its caller: Material 1.5 gives its own thumb and track only to a [SliderState]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun heldSliderState(value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0): SliderState {
    val held = value.coerceIn(range.start, range.endInclusive)
    return remember(range, steps) { SliderState(held, steps, range) }.also { it.value = held }
}

/** Where on the bar a drag should tick (Most replayed), in the slider's own units. */
internal val LocalSeekMark = androidx.compose.runtime.compositionLocalOf<Float?> { null }
