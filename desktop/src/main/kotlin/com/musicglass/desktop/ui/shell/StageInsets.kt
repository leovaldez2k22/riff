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

/**
 * Owner, 20 November 2026 (floating glass sidebar): how far a full-bleed page's words and lists keep from the window's
 * left edge, so its artwork runs under the dock while nothing readable does. Zero for every other page, which the stage
 * already places clear of the dock.
 */
internal val LocalSidebarClearance = compositionLocalOf { Dp(0f) }

/**
 * Owner, 20 November 2026: a full-bleed page starts at the window's top edge, under the arrows, so its colour and cover
 * leave no band there; its words and lists start this far down. Zero for every other page, which starts below the bar.
 */
internal val LocalPageTopInset = compositionLocalOf { Dp(0f) }

/** Provides the stage's insets to everything inside it. */
@Composable
internal fun ProvideStageInsets(top: Dp, bottom: Dp, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalStageInsets provides StageInsets(top, bottom), content = content)
}

/**
 * Owner, 21 November 2026: how far a page's scrolling list keeps its end above the window's bottom, so nothing stays
 * under the floating player bar. The stage sets it for pages; [RiffLazyColumn] uses it once and clears it inside.
 */
internal val LocalPageBottomClearance = compositionLocalOf { Dp(0f) }

/** Initial pixel scroll offset for deterministic scroll-state renders (0 in normal app use). */
internal val LocalRedesignScrollOffset = compositionLocalOf { 0 }

/** Optional fixed hour (0..23) for deterministic Home greeting renders; null uses LocalTime.now().hour. */
internal val LocalHomeGreetingHour = compositionLocalOf<Int?> { null }
