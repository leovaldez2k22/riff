package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced

/**
 * Owner, 10 December 2026 (lag): song rows kept their ⋮ button's rectangle in state, written from
 * `onGloballyPositioned`, so every scroll frame asked AWT where the window is and recomposed every visible row. This
 * keeps only where the element was placed, with no state, and works the rectangle out when it is asked for (a click).
 */
internal class PlacedBounds {
    var coordinates: LayoutCoordinates? = null
    /** The element's rectangle in the window now, or [Rect.Zero] before it is placed. */
    fun inWindow(): Rect = coordinates?.takeIf { it.isAttached }?.boundsInWindow() ?: Rect.Zero
}

@Composable internal fun rememberPlacedBounds(): PlacedBounds = remember { PlacedBounds() }

internal fun Modifier.placedBounds(holder: PlacedBounds): Modifier = onPlaced { holder.coordinates = it }

/**
 * H5: a right click on the row, or the keyboard's menu key, opens the same menu as the row's ⋮ button. [open] gets where:
 * the pointer's place, or the row itself for the keyboard. Before this, a right click did nothing on most pages.
 */
@Composable internal fun Modifier.opensMenu(open: (Rect) -> Unit): Modifier {
    val latest by rememberUpdatedState(open)
    val at = rememberPlacedBounds()
    return this.placedBounds(at).pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type != PointerEventType.Press || !event.buttons.isSecondaryPressed) continue
                val press = event.changes.firstOrNull()?.takeIf { !it.isConsumed } ?: continue
                event.changes.forEach { it.consume() }
                latest(Rect(at.inWindow().topLeft + press.position, androidx.compose.ui.geometry.Size.Zero))
            }
        }
    }.onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && (event.key == Key.Menu || (event.key == Key.F10 && event.isShiftPressed))) {
            latest(at.inWindow()); true
        } else false
    }
}
