/*
 * Adapted from Kyant0/AndroidLiquidGlass 2.0.1, catalog file components/LiquidBottomTabs.kt
 * (https://github.com/Kyant0/AndroidLiquidGlass), licensed under the Apache License, Version 2.0
 * (http://www.apache.org/licenses/LICENSE-2.0).
 *
 * Modified for Riff (13 November 2026): only the selection's glass is Kyant's. Riff's lens motion (TabLensMotion:
 * hold, drag and release timing, the detached Search button, right to left) still moves and sizes it; the demo's own
 * drag animation, tinted tab copy and bar growth are not used. Dark theme only; no highlight on a software canvas.
 */
package com.musicglass.personal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow

/**
 * 7.3 item 4: Kyant's pop-out selection, in place of Riff's outward-reading lens. As it lifts it bends the page and the
 * tabs together (the tabs seen through it magnified up to [RiffLiquidTabs.MAGNIFY] times), grows a lens edge with colour
 * fringes, and fades in Kyant's highlight, shadow and inner shadow; at rest it is a faint white pill.
 */
@Composable internal fun KyantTabLens(frame: () -> TabLensFrame, tabs: RiffBackdrop, tabsLayer: LayerBackdrop,
    page: RiffBackdrop, pageLayer: LayerBackdrop, barHeight: Float) {
    DisposableEffect(tabs) { tabs.kyantReaders++; onDispose { tabs.kyantReaders-- } }
    DisposableEffect(page) { page.kyantReaders++; onDispose { page.kyantReaders-- } }
    fun lift() = frame().lift.coerceIn(0f, 1f)
    val magnified = rememberBackdrop(tabsLayer) { draw -> scale(lerp(1f, RiffLiquidTabs.MAGNIFY, lift())) { draw() } }
    val source = rememberCombinedBackdrop(pageLayer, magnified)
    val canvas = remember { CanvasProbe() }
    Box(Modifier.layout { measurable, constraints ->
        val f = frame()
        val placeable = measurable.measure(Constraints.fixed(f.width.toInt().coerceAtLeast(1), f.height.toInt().coerceAtLeast(1)))
        // Placed at the bar's corner and moved by the layer, as Riff's lens is (phone check 30 Oct).
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
    }.graphicsLayer {
        val f = frame()
        translationX = f.centerX - f.width.toInt() / 2f; translationY = barHeight / 2f - f.height.toInt() / 2f
        alpha = (3f * f.lift).coerceIn(0f, 1f)
    }.probeCanvas(canvas).drawBackdrop(
        backdrop = source,
        shape = { TAB_CAPSULE },
        effects = {
            val p = lift()
            lens(RiffLiquidTabs.lensHeight.toPx() * p, RiffLiquidTabs.lensAmount.toPx() * p, chromaticAberration = true)
        },
        highlight = { canvas.highlight(Highlight.Default.copy(alpha = lift())) },
        shadow = { Shadow(alpha = lift()) },
        innerShadow = { val p = lift(); InnerShadow(radius = RiffLiquidTabs.innerShadow * p, alpha = p) },
        onDrawSurface = {
            val p = lift()
            drawRect(White.copy(alpha = .1f * (1f - p)))
            drawRect(Color.Black.copy(alpha = .03f * p))
        }
    ))
}

private val TAB_CAPSULE = RoundedCornerShape(50)
