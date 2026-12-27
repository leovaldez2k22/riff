package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * What Escape closes, the last opened first (28 December 2026). Every pop-up, panel and dialog had its own Escape, so
 * one press could close a menu and leave the page under it, or close the whole player from under its open menu. The
 * window now asks this list first; each open part puts itself on it with [EscapeLayer], and one press closes one part.
 */
internal object EscapeLayers {
    internal class Layer(val close: () -> Unit)
    private val open = ArrayList<Layer>()

    fun add(layer: Layer) { open.add(layer) }
    fun remove(layer: Layer) { open.remove(layer) }
    /** Closes the part opened last; false when nothing is open, so Escape goes on to the page. */
    fun closeTop(): Boolean { (open.lastOrNull() ?: return false).close(); return true }
}

/** While [active], Escape runs [onEscape] instead of anything that was opened before this. */
@Composable
internal fun EscapeLayer(active: Boolean = true, onEscape: () -> Unit) {
    val latest by rememberUpdatedState(onEscape)
    if (!active) return
    val layer = remember { EscapeLayers.Layer { latest() } }
    DisposableEffect(layer) { EscapeLayers.add(layer); onDispose { EscapeLayers.remove(layer) } }
}
