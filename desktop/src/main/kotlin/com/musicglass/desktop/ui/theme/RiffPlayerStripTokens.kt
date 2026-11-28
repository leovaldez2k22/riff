package com.musicglass.desktop

import androidx.compose.ui.unit.dp

/** Recovery R4.9 (G13): the slim strip's own numbers. */
internal object RiffPlayerStrip {
    val height = 56.dp
    val icon = 36.dp
    val glyph = 20.dp
    val play = 36.dp
    val seekHeight = 3.dp
    val gap = 12.dp
    /** Audit S1 (owner, 20 November): the seek bar never gets less than this; narrower, it takes its own row. */
    val seekMin = 120.dp
    /** Six 36 dp controls, six gaps and the two 12 dp ends, before the seek bar gets any width. */
    val controlsWidth = 312.dp
    val minWidth = controlsWidth + seekMin
    /** Two rows: the seek bar above the controls. */
    val stackedHeight = 96.dp
}
