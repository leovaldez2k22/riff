package com.musicglass.personal

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight

/*
 * Phase 7.1: Kyant's capture beside Riff's. Each RiffBackdrop also carries a Kyant layer, recorded from the same node
 * and only while Kyant glass reads it, so the capture graph stays the one Riff already has (page glass reads the page's
 * background, the shell's glass reads the scene without the chrome) and no piece of glass is in the source it bends.
 * Riff's own recording runs only for the glass not yet moved; each call site moves once it is checked (7.2, 7.3).
 */

/** Adds Kyant's recording of this source while any Kyant glass reads [backdrop]. */
internal fun Modifier.kyantBackdropSource(backdrop: RiffBackdrop): Modifier {
    val layer = backdrop.kyant ?: return this
    return if (backdrop.kyantReaders > 0) layerBackdrop(layer) else this
}

/**
 * A piece of Riff's glass drawn by Kyant, with the look the owner approved on 13 November: bend and frost from the
 * user's Glass intensity and Frosted glass settings, the colour fringe always on, Kyant's own highlight and shadow.
 * Android 12 (Frost quality) keeps blur only; heat and battery saver change nothing (owner, 13 Nov).
 */
@Composable internal fun Modifier.kyantGlass(cornerRadius: Dp?, page: RiffBackdrop, source: LayerBackdrop, style: GlassStyle,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null): Modifier {
    DisposableEffect(page) { page.kyantReaders++; onDispose { page.kyantReaders-- } }
    val look = kyantGlassLook(style.intensity, style.frosted, style.frostedIntensity)
    val bends = style.quality != GlassQuality.Frost
    val shape = cornerRadius?.let { RoundedCornerShape(it) } ?: RoundedCornerShape(50)
    val canvas = remember { CanvasProbe() }
    val fresh = rememberFreshGlass(source, look.blurDp.dp)
    return probeCanvas(canvas).drawBackdrop(fresh ?: source, shape = { shape }, highlight = { canvas.highlight(Highlight.Default) }, layerBlock = layerBlock, effects = {
        if (fresh == null) { vibrancy(); blur(look.blurDp.dp.toPx()) }
        if (bends) {
            val lens = kyantProofLens(look.heightDp.dp.toPx(), look.amountDp.dp.toPx(), size.width, size.height)
            lens(lens.first, lens.second, chromaticAberration = true)
        }
    })
}

/**
 * Whether the canvas being drawn into is a software one: a view drawn into a bitmap (the accessibility sweep's pictures,
 * or any software capture). Kyant's highlight is a runtime shader, which a software canvas throws on, so it is left
 * out of that drawing (6.2.2: a readable fallback for software drawing); the screen itself is hardware drawn.
 */
internal class CanvasProbe {
    var software = false
    /** Kyant skips a highlight that is null, not one at alpha 0. */
    fun highlight(light: Highlight): Highlight? = if (software) null else light
}

/** Notes, before the glass draws, what kind of canvas it draws into; Kyant reads the highlight while drawing. */
internal fun Modifier.probeCanvas(probe: CanvasProbe): Modifier =
    drawWithContent { probe.software = !drawContext.canvas.nativeCanvas.isHardwareAccelerated; drawContent() }
