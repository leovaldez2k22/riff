package com.musicglass.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints

/**
 * The player's controls beside the cover when the phone is turned sideways, spread over the whole height. At the
 * usual text size they always fit, shrunk a little if need be, so nothing scrolls (owner, 10 December). With enlarged
 * text, shrinking them would take buttons under the 48 dp a finger needs, so there they scroll instead.
 */
@Composable
internal fun WideControls(modifier: Modifier, controls: @Composable () -> Unit) {
    if (LocalDensity.current.fontScale > 1f) BoxWithConstraints(modifier) {
        val viewport = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().heightIn(min = viewport), verticalArrangement = Arrangement.SpaceEvenly) { controls() }
        }
    } else FitHeight(modifier) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.SpaceEvenly) { controls() }
    }
}

/**
 * Gives its content the whole height, so a column inside can spread itself out; content taller than that is scaled
 * down to fit instead of scrolling.
 */
@Composable
internal fun FitHeight(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val available = constraints.maxHeight
        val child = measurables.first().measure(constraints.copy(minHeight = if (constraints.hasBoundedHeight) available else 0,
            maxHeight = Constraints.Infinity))
        val width = child.width.coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = if (constraints.hasBoundedHeight) available else child.height
        val scale = fitScale(child.height, height)
        layout(width, height) {
            child.placeWithLayer(0, (height - child.height) / 2) {
                scaleX = scale; scaleY = scale
                transformOrigin = TransformOrigin(.5f, .5f)
            }
        }
    }
}

/** How much content [contentPx] tall must shrink to stand in [availablePx]: never grown, only shrunk. */
internal fun fitScale(contentPx: Int, availablePx: Int): Float =
    if (contentPx <= availablePx || contentPx <= 0) 1f else availablePx.toFloat() / contentPx
