package com.musicglass.desktop

import androidx.compose.ui.unit.dp

/** Owner, 19 November 2026 (Home picture): the top bar's search field. */
internal object RiffTopBar {
    val searchMin = 240.dp
    val searchMax = 600.dp
    /** Share of the middle region the search field takes before its bounds (S9): 2.4 parts of 4.4. */
    const val searchShare = 2.4f / 4.4f
    /** Audit T3: the cropped ribbon at its old visible size, its left edge on the 20 dp screen edge. */
    val brandMark = 20.dp
    val brandStart = 20.dp
    val markToName = 8.dp
    /** From the wordmark to the Back target; the arrow's own 10 dp of target padding comes after it. */
    val nameToHistory = 8.dp
    /** Owner, 20 November 2026: the history arrows open the caption row, 12 dp from the window's left edge. */
    val historyStart = 12.dp
    /** The account picture's distance from the brand row's right edge (the old row's item gap). */
    val accountEnd = 20.dp
}
