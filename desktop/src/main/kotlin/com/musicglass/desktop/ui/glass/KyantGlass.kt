package com.musicglass.desktop

import androidx.compose.ui.Modifier
import com.kyant.backdrop.backdrops.layerBackdrop

/*
 * Recovery R3.22, ported from kyant-phase6 `RiffKyantGlass.kt` and `RiffKyantBackdrop.kt` (phone commits 840fe5d and
 * the D18 owner decision of 14 November). Since R4.2 the surfaces draw through [riffGlass] and this file keeps only the
 * look, the lens fit and the recording helper.
 *
 * The phone's constants live in `DesignTokens.kt`'s `KyantProof`, which this worktree's copy predates, so they are
 * repeated here with that provenance.
 */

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
