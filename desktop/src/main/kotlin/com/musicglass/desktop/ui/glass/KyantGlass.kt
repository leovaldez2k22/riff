package com.musicglass.desktop

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import kotlin.math.max
import kotlin.math.min

/*
 * Recovery R3.22, ported from kyant-phase6 `RiffKyantGlass.kt` and `RiffKyantBackdrop.kt` (phone commits 840fe5d and
 * the D18 owner decision of 14 November). Only the offscreen gallery selects it, through [LocalKyantGlass]; the app keeps
 * Riff's own glass until the owner has seen the spike (decision O2, "spike first").
 *
 * The phone's constants live in `DesignTokens.kt`'s `KyantProof`, which this worktree's copy predates, so they are
 * repeated here with that provenance.
 */

/** The phone's `KyantProof` values the glass look is built from. */
internal object KyantLook {
    /** Per 100 % of Glass intensity: the lens edge and how far it bends, in dp. */
    const val HEIGHT_PER = 16f
    const val AMOUNT_PER = 32f
    /** Blur is this plus Frost intensity times [FROST_RANGE] when Frosted glass is on. */
    const val BLUR_BASE = 2f
    const val FROST_RANGE = 24f
}

/** Whether the gallery asks for Kyant's glass in place of Riff's. The app never sets it. */
internal val LocalKyantGlass = staticCompositionLocalOf { false }

/** The Kyant glass's blur, lens edge and bend, in dp, from the user's Glass intensity and Frosted glass settings. */
internal data class KyantGlassLook(val blurDp:Float,val heightDp:Float,val amountDp:Float)

internal fun kyantGlassLook(intensity:Float,frosted:Boolean,frost:Float):KyantGlassLook {
    fun clean(v:Float)=if(v.isFinite())v.coerceIn(0f,1.5f) else 0f
    val bend=clean(intensity);val frosting=if(frosted)clean(frost) else 0f
    return KyantGlassLook(KyantLook.BLUR_BASE+frosting*KyantLook.FROST_RANGE,bend*KyantLook.HEIGHT_PER,bend*KyantLook.AMOUNT_PER)
}

/**
 * The lens's height and amount in pixels, kept finite, not negative and within the piece: the height is at most half the
 * shorter side, the amount at most the shorter side. Kyant draws nothing for a zero.
 */
internal fun kyantProofLens(height:Float,amount:Float,width:Float,tall:Float):Pair<Float,Float> {
    fun clean(v:Float)=if(v.isFinite())max(v,0f) else 0f
    val side=clean(min(width,tall))
    return min(clean(height),side/2f) to min(clean(amount),side)
}

/**
 * Adds Kyant's recording of this source while any Kyant glass reads [backdrop]. The recording runs on the same node as
 * Riff's own, so the capture graph stays the one the shell already has.
 */
internal fun Modifier.kyantBackdropSource(backdrop:RiffBackdrop):Modifier {
    val layer=backdrop.kyant?:return this
    return if(backdrop.kyantReaders>0)layerBackdrop(layer) else this
}

/**
 * A piece of Riff's glass drawn by Kyant: vibrancy, blur, and (unless the quality is Frost) the lens with its colour
 * fringe, with Kyant's default highlight. Solid is the caller's own fallback, so this returns an untouched modifier for
 * it. The phone's software-canvas probe is left out of the spike: the offscreen gallery is software-drawn, so the
 * highlight there is the library's own behaviour, recorded in the status file.
 */
@Composable internal fun Modifier.kyantGlass(cornerRadius:Dp?,page:RiffBackdrop,source:LayerBackdrop,style:GlassStyle):Modifier {
    if(style.quality==GlassQuality.Solid)return this
    DisposableEffect(page){
        page.kyantReaders++
        onDispose{page.kyantReaders--}
    }
    val look=kyantGlassLook(style.intensity,style.frosted,style.frostedIntensity)
    val bends=style.quality!=GlassQuality.Frost
    val shape=cornerRadius?.let{RoundedCornerShape(it)}?:RoundedCornerShape(50)
    val density=androidx.compose.ui.platform.LocalDensity.current.density
    return drawBackdrop(source,shape={shape},highlight={Highlight.Default},effects={
        vibrancy();blur(look.blurDp*density)
        if(bends){
            val lens=kyantProofLens(look.heightDp*density,look.amountDp*density,size.width,size.height)
            lens(lens.first,lens.second,chromaticAberration=true)
        }
    })
}
