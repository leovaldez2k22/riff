package com.musicglass.personal

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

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
 * user's Glass intensity and Frosted glass settings, the colour fringe always on (even when the phone is warm or saving
 * power), Kyant's own highlight and shadow. Android 12 and a phone about to throttle (Frost quality) keep blur only.
 */
@Composable internal fun Modifier.kyantGlass(cornerRadius: Dp?, page: RiffBackdrop, source: LayerBackdrop, style: GlassStyle): Modifier {
    DisposableEffect(page) { page.kyantReaders++; onDispose { page.kyantReaders-- } }
    val look = kyantGlassLook(style.intensity, style.frosted, style.frostedIntensity)
    val bends = style.quality != GlassQuality.Frost
    val shape = cornerRadius?.let { RoundedCornerShape(it) } ?: RoundedCornerShape(50)
    return drawBackdrop(source, shape = { shape }, effects = {
        vibrancy(); blur(look.blurDp.dp.toPx())
        if (bends) {
            val lens = kyantProofLens(look.heightDp.dp.toPx(), look.amountDp.dp.toPx(), size.width, size.height)
            lens(lens.first, lens.second, chromaticAberration = true)
        }
    })
}
