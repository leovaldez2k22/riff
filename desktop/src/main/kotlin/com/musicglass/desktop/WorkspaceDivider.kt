package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.awt.Cursor

/**
 * Draggable, keyboard-adjustable pane divider with accessibility semantics and focus indicators.
 */
@Composable
internal fun WorkspaceDivider(
    label: String,
    currentWidth: Dp,
    minWidth: Dp,
    maxWidth: Dp,
    defaultWidth: Dp,
    isLeftAnchor: Boolean, // True for sidebar (drag right expands), false for inspector (drag left expands)
    onWidthChange: (Dp) -> Unit,
    modifier: Modifier = Modifier,
    onPreviewWidthChange:(Dp?)->Unit={}
) {
    var isFocused by remember { mutableStateOf(false) }

    val latestWidth by rememberUpdatedState(currentWidth)
    val latestMinimum by rememberUpdatedState(minWidth)
    val latestMaximum by rememberUpdatedState(maxWidth)
    val latestAnchor by rememberUpdatedState(isLeftAnchor)
    val commit by rememberUpdatedState(onWidthChange)
    val preview by rememberUpdatedState(onPreviewWidthChange)
    val density by rememberUpdatedState(LocalDensity.current.density)
    val drag=remember {DividerDragState()}
    val cursor = remember { PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)) }

    Box(
        modifier = modifier
            .width(RiffDesktop.smallRadius)
            .fillMaxHeight()
            .pointerHoverIcon(cursor)
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .semantics {
                role = Role.Button
                contentDescription = "$label divider. Current width: ${currentWidth.value.toInt()} dp. Use Left and Right arrow keys to adjust, Enter to reset to default."
                stateDescription = "${currentWidth.value.toInt()} dp"
            }
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    val step = if (keyEvent.isShiftPressed) RiffDesktop.screenVerticalInset else RiffDesktop.smallRadius
                    when (keyEvent.key) {
                        Key.DirectionLeft -> {
                            val next = if (isLeftAnchor) currentWidth - step else currentWidth + step
                            onWidthChange(next.coerceIn(minWidth, maxWidth))
                            true
                        }
                        Key.DirectionRight -> {
                            val next = if (isLeftAnchor) currentWidth + step else currentWidth - step
                            onWidthChange(next.coerceIn(minWidth, maxWidth))
                            true
                        }
                        Key.Enter, Key.Spacebar -> {
                            onWidthChange(defaultWidth)
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart={drag.begin(latestWidth.value);preview(drag.width.dp)},
                    onDragEnd={commit(drag.width.dp);preview(null)},
                    onDragCancel={preview(null)}
                ) {change,amount->
                    change.consume()
                    drag.move(amount,density,latestAnchor,latestMinimum.value,latestMaximum.value)
                    preview(drag.width.dp)
                }
            }
            .pointerInput(defaultWidth) {
                detectTapGestures(
                    onDoubleTap = {
                        onWidthChange(defaultWidth)
                    }
                )
            }
            .then(
                if (isFocused) Modifier.border(RiffDesktop.hairline, RiffColors.pink, RoundedCornerShape(RiffDesktop.detailGap))
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        // Subtle 1dp divider hairline
        Box(
            modifier = Modifier
                .width(RiffDesktop.hairline)
                .fillMaxHeight()
                .background(
                    when {
                        isFocused -> RiffColors.pink
                        else -> Color.White.copy(alpha = RiffOpacity.border)
                    }
                )
        )
    }
}

/** Physical pointer deltas become dp once; a gesture accumulates independently of recomposition. */
internal class DividerDragState {
    var width=0f;private set
    fun begin(value:Float){width=value}
    fun move(pixelDelta:Float,density:Float,leftAnchor:Boolean,minimum:Float,maximum:Float):Float {
        require(density>0&&density.isFinite())
        width=(width+pixelDelta/density*(if(leftAnchor)1 else -1)).coerceIn(minimum,maximum)
        return width
    }
}
