package com.musicglass.personal

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

/**
 * A continuous rounded capsule with a white thumb that turns to glass while held (Feature 2; Kyant's since 7.2.2). [label] and
 * [spokenValue] are what a screen reader says ("Crossfade length", "3 seconds") instead of an unnamed
 * percentage (Q18-033); a caller that names the slider itself leaves both null.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun CapsuleSlider(value: Float, onValueChange: (Float)->Unit,
    valueRange: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier,
    onValueChangeFinished: (()->Unit)? = null, enabled: Boolean = true, haptics: SliderHaptics = SliderHaptics.Seek, steps: Int = 0,
    label: String? = null, spokenValue: String? = null, tint: Color = Pink) {
    val feedback=androidx.compose.runtime.remember(haptics) {SliderHapticTracker(haptics)}
    val interaction=androidx.compose.runtime.remember {androidx.compose.foundation.interaction.MutableInteractionSource()}
    val dragged by interaction.collectIsDraggedAsState()
    val pressed by interaction.collectIsPressedAsState()
    // 7.2.2: Kyant's slider drawing on Material's slider. The thumb is glass while held, bending the track recorded here.
    val track=com.kyant.backdrop.backdrops.rememberLayerBackdrop()
    Slider(state=heldSliderState(value,valueRange,steps),onValueChange={feedback.change(it,valueRange)?.let(::uiHaptic);onValueChange(it)},
        interactionSource=interaction,onValueChangeFinished={onValueChangeFinished?.invoke();feedback.finish()?.let(::uiHaptic)},enabled=enabled,
        thumb={ LiquidSliderThumb(dragged || pressed, track) },track={ state ->
            val span=(state.trackRange.endInclusive-state.trackRange.start).coerceAtLeast(.001f)
            LiquidSliderTrack((state.value-state.trackRange.start)/span, enabled, track, tint)
        },modifier=modifier.heightIn(min=48.dp).then(if(label==null && spokenValue==null) Modifier else Modifier.semantics {
            label?.let {contentDescription=it};spokenValue?.let {stateDescription=it}
        }))
}
