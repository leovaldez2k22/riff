package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
