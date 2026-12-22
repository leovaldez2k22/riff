@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Recovery R4.7 (G8, M21, M22): the volume pill. A `Popup`-glass pill entirely above the bar with [RiffPlayerBar.volumeGap]
 * between them; the percentage on top in tabular figures, then a vertical liquid slider at 60 %. The wheel over the pill
 * or the icon moves it 5 % a notch; arrows move it 5 %, Shift 10 %. Its [anchor] is the speaker icon's bounds, moved up by
 * the gap so `Above` leaves the pill's bottom exactly one gap above the bar.
 *
 * [takeFocus] is false when the wheel over the speaker opened it: a pop-up with the focus also takes the mouse, so the
 * wheel's next notches and the listener's next click were lost.
 */
@Composable
internal fun RiffVolumePill(expanded: Boolean, volume: Float, onVolumeChange: (Float) -> Unit, anchor: Rect?,
    onDismiss: () -> Unit, onHover: (Boolean) -> Unit, takeFocus: Boolean = true) {
    var held by remember { mutableStateOf(false) }
    // Owner, 20 November 2026 (volume lag): the thumb and the percentage follow the pointer, not the host's echo.
    val follow = rememberSliderFollow(volume, held)
    @Suppress("NAME_SHADOWING") val volume = follow.value ?: volume
    fun set(value: Float) { val next = value.coerceIn(0f, 1f); follow.value = next; onVolumeChange(next) }
    // The pill's hover also comes from an interaction source, so the 250 ms close is scheduled only when the pointer has
    // really left both the speaker and the pill.
    val pillSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by pillSource.collectIsHoveredAsState()
    // Audit F11: a drag holds the pill open as hovering does, even when the pointer slips off it.
    LaunchedEffect(hovered, held) { onHover(hovered || held) }
    RiffGlassPopup(expanded = expanded, onDismissRequest = onDismiss, anchor = anchor,
        placement = PopupPlacement.Above, width = RiffPlayerBar.volumeWidth,
        unfoldFrom = UnfoldOrigin.AnchorBottomEdge, clearPlayerBar = false, paneTitle = "Volume", takeFocus = takeFocus) {
        Column(Modifier.fillMaxWidth().hoverable(pillSource)
            .onPointerEvent(PointerEventType.Enter) { onHover(true) }
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                if (delta != 0f) {
                    set(volume - delta.sign() * RiffPlayerBar.WHEEL_STEP)
                    event.changes.forEach { it.consume() }
                }
            }
            .semantics { contentDescription = "Volume ${(volume * 100).roundToInt()} percent" },
            horizontalAlignment = Alignment.CenterHorizontally) {
            RiffText("${(volume * 100).roundToInt()} %", style = RiffText.subtitle.copy(fontFeatureSettings = RiffText.TABULAR),
                color = RiffColors.white, modifier = Modifier.padding(top = RiffDesktop.compactGap))
            Spacer(Modifier.height(RiffDesktop.rowInset))
            val sliderHeight = (RiffPlayerBar.volumeHeight - RiffPlayerBar.volumeChromeHeight)
                .coerceAtLeast(RiffPlayerBar.volumeSliderMin)
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            androidx.compose.runtime.LaunchedEffect(takeFocus) { if (takeFocus) focus.requestFocus() }
            Box(Modifier.width(RiffPlayerBar.volumeSliderWidth).height(sliderHeight).focusRequester(focus)
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) false else when (event.key) {
                        Key.DirectionUp, Key.DirectionRight -> { set(volume + .05f); true }
                        Key.DirectionDown, Key.DirectionLeft -> { set(volume - .05f); true }
                        Key.PageUp -> { set(volume + .1f); true }
                        Key.PageDown -> { set(volume - .1f); true }
                        else -> false
                    }
                }
                .focusable()
                .semantics { contentDescription = "Volume"; stateDescription = "${(volume * 100).roundToInt()} percent"
                    progressBarRangeInfo = ProgressBarRangeInfo(volume, 0f..1f) }
                .pointerInput(Unit) {
                    // Audit A1/S16: up is louder, and the pointer meets the thumb's centre. Owner, 20 November 2026: as
                    // the phone's slider, a press moves the thumb at once and every move after it follows, with no slop.
                    val thumbPx = RiffLiquidSlider.thumb.width.toPx()
                    fun at(y: Float) = 1f - liquidFractionAt(y, size.height.toFloat(), thumbPx)
                    awaitEachGesture {
                        val down = awaitFirstDown(); down.consume(); held = true; set(at(down.position.y))
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                change.consume(); set(at(change.position.y))
                            }
                        } finally { held = false }
                    }
                }, contentAlignment = Alignment.Center) {
                LiquidSliderFace(volume, held, LiquidSliderOrientation.Vertical, Modifier.fillMaxWidth().height(sliderHeight))
            }
            Spacer(Modifier.height(RiffDesktop.compactGap))
        }
    }
}

private fun Float.sign(): Float = if (this < 0f) -1f else 1f
