package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.times

/**
 * Recovery R4.4 (M31): the phone's Kyant liquid switch as a face. The row around it owns the tap and the semantics (as
 * the phone's `GlassSwitch` does); this draws the track, the travelling thumb, the swell while pressed and the white
 * rest face that clears into glass. Solid draws an opaque white thumb and captures nothing; reduced motion snaps the
 * travel and keeps the thumb at rest.
 *
 * The thumb follows the phone: it is the `Control` role with `RiffLiquidSwitch.lensHeight/lensAmount`, at
 * `RiffLiquidSwitch.blur`; the drag across (the phone's `LiquidDrag`) is not wired, because [SwitchFace]'s signature has
 * no change callback and the row's `toggleable` already owns the tap.
 */
@Composable
internal fun RiffLiquidSwitch(checked: Boolean, modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current
    val accent = LocalAccent.current
    val solid = LocalGlassStyle.current.quality == GlassQuality.Solid
    val progress by animateFloatAsState(if (checked) 1f else 0f, GlassMotion.settle(motion), label = "liquid switch")
    // The press swell only shows on glass; Solid thumbs stay put, as on the phone.
    var pressed by remember { mutableStateOf(false) }
    val press by animateFloatAsState(if (pressed && !solid && !motion.reduced) 1f else 0f,
        GlassMotion.settle(motion), label = "liquid switch press")
    val inset = RiffLiquidSwitch.inset
    val travel = RiffLiquidSwitch.travel
    val capsule = RoundedCornerShape(50)
    Box(
        modifier.size(RiffLiquidSwitch.touch)
            // The face watches the pointer only to swell; the row's toggleable consumes the tap itself.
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
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.size(RiffLiquidSwitch.track).background(
            lerp(RiffLiquidSwitch.trackColour, accent, progress), capsule))
        val grow = 1f + (RiffLiquidSwitch.PRESSED_SCALE - 1f) * press
        val thumb = Modifier.offset { IntOffset((inset + travel * progress).roundToPx(), 0) }
            .size(RiffLiquidSwitch.thumb)
            .graphicsLayer {
                scaleX = grow
                scaleY = grow
            }
        Box(thumb) {
            if (solid) {
                Box(Modifier.matchParentSize().background(RiffColors.white, capsule))
            } else {
                // At rest the thumb is a white pill; pressed, the white clears and the glass bends what is under it.
                Box(Modifier.matchParentSize().riffGlass(RiffGlassRole.Control, capsule))
                Box(Modifier.matchParentSize().background(Color.White.copy(alpha = RiffOpacity.opaque - press), capsule))
            }
        }
    }
}
