package com.musicglass.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Owner, 20 November 2026: the lyrics page (the full player's Lyrics and the Now Playing page) reads less cluttered:
 * bigger lines with much more air between them. The inspector and the mini player keep the phone's [RiffLyrics] sizes.
 */
internal object RiffLyricsPage {
    /** A sung line: 34 sp on a 54 sp line (the phone's 29 on 38). */
    val text = 34.sp.scaled()
    val textLine = 54.sp.scaled()
    /** A background vocal under its line. */
    val backing = 23.sp.scaled()
    val backingLine = 34.sp.scaled()
    /** Above and below each sung line, and the gap between one line and the next. */
    val linePad = 10.dp
    val lineGap = 22.dp
    /** Lyrics markup (owner, 21 November 2026): the sung line grows this much in the player, from its start. */
    const val activeGrow = 1.06f
}
