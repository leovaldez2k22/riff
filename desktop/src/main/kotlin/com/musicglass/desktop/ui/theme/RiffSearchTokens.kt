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
    val topTitle = 17.sp.scaled()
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
    val topCardName = 28.sp.scaled()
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
    /**
     * Owner, 21 November 2026 (Search markup): section headings at 28 sp, between Home's 36 and the old 20; the top
     * result as a wide card with 160 dp art and a 56 dp round Play; six songs in two columns; the Lyrics chip set apart
     * by a thin divider; the landing's mood tiles.
     */
    val sectionHeading = androidx.compose.ui.text.TextStyle(
        fontFamily = InterDisplayFamily, fontSize = 28.sp.scaled(), lineHeight = 34.sp.scaled(),
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = (-.6).sp.scaled())
    val wideArt = 160.dp
    val wideName = 32.sp.scaled()
    val widePlay = 56.dp
    val widePlayGlyph = 26.dp
    const val SONG_COLUMNS = 2
    const val ALL_SONGS = 6
    val songColumnGap = 32.dp
    val divider = 1.dp
    val dividerHeight = 20.dp
    const val dividerAlpha = .24f
    const val outlineAlpha = .36f
    val recentClose = 24.dp // overnight audit, 22 November 2026: the smallest click target is 24 dp; the remove button was 18
    val recentGlyph = 12.dp
    /** Owner, 22 November 2026: every tile in the app is 160 dp (was 220). */
    val moodTile = 160.dp
    val moodHeight = 96.dp
    const val moodSaturation = .45f
    const val moodLightness = .32f
}
