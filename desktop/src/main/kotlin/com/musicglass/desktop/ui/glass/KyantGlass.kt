package com.musicglass.desktop

import androidx.compose.ui.Modifier
import com.kyant.backdrop.backdrops.layerBackdrop
import kotlin.math.max
import kotlin.math.min

/*
 * Recovery R3.22, ported from kyant-phase6 `RiffKyantGlass.kt` and `RiffKyantBackdrop.kt` (phone commits 840fe5d and
 * the D18 owner decision of 14 November). Since R4.2 the surfaces draw through [riffGlass] and this file keeps only the
 * look, the lens fit and the recording helper.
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
 * Recovery R4.3: records the stage for glass pop-ups, only while one reads it. It is applied to the page's own content,
 * never to anything that contains the pop-up: a layer can't draw itself.
 */
internal fun Modifier.kyantPageSource(backdrop:RiffBackdrop):Modifier {
    val layer=backdrop.page?:return this
    return if(backdrop.pageReaders>0)layerBackdrop(layer) else this
}
