package com.musicglass.desktop

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp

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

/**
 * Owner, 21 November 2026: how far a page's scrolling list keeps its end above the window's bottom, so nothing stays
 * under the floating player bar. The stage sets it for pages; [RiffLazyColumn] uses it once and clears it inside.
 */
internal val LocalPageBottomClearance = compositionLocalOf { Dp(0f) }

/** Initial pixel scroll offset for deterministic scroll-state renders (0 in normal app use). */
internal val LocalRedesignScrollOffset = compositionLocalOf { 0 }

/** Optional fixed hour (0..23) for deterministic Home greeting renders; null uses LocalTime.now().hour. */
internal val LocalHomeGreetingHour = compositionLocalOf<Int?> { null }
