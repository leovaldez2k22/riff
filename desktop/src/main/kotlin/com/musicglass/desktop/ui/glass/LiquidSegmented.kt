package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.times
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Recovery R4.4 (M30): the phone's segmented control. A `Chip`-glass capsule holds the options; the chosen one sits on a
 * `Control`-glass pill that glides there with `settle`, growing to [RiffLiquidTabs.MAGNIFY] on the way and settling
 * back, so the control reads as one liquid piece. The faces are drawn above the glass, the chosen label full white and
 * the others at 72 %. The height is fixed ([RiffLiquidTabs.height]) so it can sit in a bento beside a slider.
 *
 * Its own input is the whole bar (a tap picks the segment under the pointer) plus each segment's keyboard action; the
 * semantics and test tags are the kit's, unchanged.
 */
@Composable
internal fun RiffSegmented(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, tag: String,
    onLongPress: ((Int) -> Unit)? = null, tags: List<String>? = null, modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current
    val count = labels.size.coerceAtLeast(1)
    val chosen = selected.coerceIn(0, count - 1)
    val position = remember { Animatable(chosen.toFloat()) }
    val magnify = remember { Animatable(1f) }
    val capsule = RoundedCornerShape(50)
    // Owner, 27 December 2026 ("cannot click and turn on automix"): the bar's input outlives a composition, so it kept
    // the first onSelect, and with it the settings as they were when the page opened.
    val select by rememberUpdatedState(onSelect)
    val longPress by rememberUpdatedState(onLongPress)

    LaunchedEffect(chosen, motion.reduced) {
        if (motion.reduced) {
            position.snapTo(chosen.toFloat())
            magnify.snapTo(1f)
            return@LaunchedEffect
        }
        // G6: a bar that has just appeared already stands on the chosen option, so nothing glides.
        if (position.value == chosen.toFloat() && magnify.value == 1f) return@LaunchedEffect
        launch { magnify.animateTo(RiffLiquidTabs.MAGNIFY, GlassMotion.timed(GlassMotion.pressMs, motion)) }
        position.animateTo(chosen.toFloat(), GlassMotion.settle(motion))
        magnify.animateTo(1f, GlassMotion.settle(motion))
    }

    fun indexAt(point: Offset, bar: Float) = (point.x / (bar / count)).toInt().coerceIn(0, count - 1)
    BoxWithConstraints(
        modifier.fillMaxWidth().height(RiffLiquidTabs.height)
            .pointerInput(count, onLongPress != null) {
                detectTapGestures(
                    onLongPress = if (longPress == null) null
                        else { point: Offset -> longPress?.invoke(indexAt(point, size.width.toFloat())) },
                    onTap = { point -> select(indexAt(point, size.width.toFloat())) },
                )
            },
    ) {
        // The container: one Chip-glass capsule.
        Box(Modifier.matchParentSize().riffGlass(RiffGlassRole.Chip, capsule))
        val segment = maxWidth / count
        Box(
            // UI-07: the glide is read in layout, so a segment change moves the pill without recomposing the bar.
            Modifier.offset {
                val insetPx = RiffLiquidTabs.pillInset.toPx()
                IntOffset((position.value * segment.toPx() + insetPx).roundToInt(), insetPx.roundToInt())
            }
                .size(width = (segment - RiffLiquidTabs.pillInset * 2).coerceAtLeast(Dp(0f)),
                    height = RiffLiquidTabs.height - RiffLiquidTabs.pillInset * 2)
                .graphicsLayer {
                    scaleX = magnify.value
                    scaleY = magnify.value
                },
        ) {
            // The pill's glass, then a light face so it reads as one piece with the track behind it.
            Box(Modifier.matchParentSize().riffGlass(RiffGlassRole.Control, capsule))
            Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Color.White.copy(alpha = RiffOpacity.glassTintFloor), capsule))
        }
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            labels.forEachIndexed { index, label ->
                val on = index == chosen
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .onKeyEvent { event ->
                            if (event.type == KeyEventType.KeyUp &&
                                (event.key == Key.Enter || event.key == Key.Spacebar)) {
                                onSelect(index); true
                            } else false
                        }
                        .focusable().riffFocusRing()
                        .testTag(tags?.getOrNull(index) ?: "${tag}_$index")
                        .semantics(mergeDescendants = true) {
                            role = Role.Tab
                            this.selected = on
                            onClick { if (!on) onSelect(index); true }
                            onLongPress?.let { press -> onLongClick { press(index); true } }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText(label, style = RiffText.subtitle,
                        color = if (on) RiffColors.white else RiffColors.white.copy(alpha = RiffMotionTokens.iconRestAlpha))
                }
            }
        }
    }
}
