package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp

/**
 * Recovery R4.5: what a page keeps clear of, set once by the stage. [top] covers the title bar's height and the page's
 * own edge; [bottom] covers the floating player bar (Step 7 sets its final number). Screens take it as *content* padding
 * inside their scroll container, so content scrolls under the black gradient and under the bar, not behind a fixed gap.
 */
internal data class StageInsets(val top: Dp = Dp(0f), val bottom: Dp = Dp(0f))

internal val LocalStageInsets = compositionLocalOf { StageInsets() }

/** Provides the stage's insets to everything inside it. */
@Composable
internal fun ProvideStageInsets(top: Dp, bottom: Dp, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalStageInsets provides StageInsets(top, bottom), content = content)
}