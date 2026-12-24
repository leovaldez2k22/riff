package com.musicglass.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Recovery R4.14 (vision 2.5): the Library tables' shared numbers. */
internal object RiffLibrary {
    /** Audit A7: the hover Play and More pair, two targets and the gap between them, in the header and every row. */
    val actionColumn get() = RiffDesktop.iconTarget * 2 + RiffDesktop.microInset
    val row = 56.dp
    val artwork = 40.dp
    val playGlyph = 18.dp
    /** Owner, 21 November 2026 (Library markup, change 3): a compact strip, every card laid out alike. */
    val shortcutHeight = 72.dp
    val collage = 48.dp
    val shortcutGap = 4.dp
    val pillCorner = 6.dp
    val pillPadX = 8.dp
    /** The header's glass strip once content scrolls under it. */
    val stripHeight = 40.dp
    val subtitle = 15.sp.scaled()
    /** Owner review, 19 November: the collection tabs' tiles, Home's size and gap, at least this wide. Owner, 22 November 2026: every tile in the app is 160 dp (was 200). */
    val tile = 160.dp
    val tileGap = 28.dp
}
