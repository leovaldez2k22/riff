package com.musicglass.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Recovery R4.12 (vision 2.2): the search drop-down and results page, in tokens so screens carry no literals. */
internal object RiffSearch {
    /** The drop-down is at least this wide, even when the sidebar is narrower. */
    val dropdownWidth = 420.dp
    /** The top result row, and its 56 dp artwork. */
    val topRow = 72.dp
    val topArtwork = 56.dp
    val topTitle = 17.sp
    val play = 36.dp
    val playGlyph = 18.dp
    /** Suggestion and history rows: the menu's own row height. */
    val row = RiffMenu.row
    val icon = 20.dp
    val arrow = 30.dp
    val close = 28.dp
    val rowInset = 12.dp
    /** The results page's top card is 40 % of the row; its name is the phone's 28 sp. */
    const val topCardShare = .40f
    val topCardName = 28.sp
    val topCardArtwork = 240.dp
    val songsGap = 10.dp
    val songRow = 56.dp
    val songArtwork = 40.dp
    val songLengthWidth = 56.dp
    val more = 30.dp
    const val maxSuggestions = 6
    /** An empty height, for the highlight lens before it exists. */
    val none = 0.dp
    /** The highlight lens's wash. */
    const val highlightAlpha = .10f
}
