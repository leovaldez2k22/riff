package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Recovery R4.6: the sidebar's own numbers from the owner's reference and the vision. Rows are 40 dp; playlists 52 dp
 * with a 40 dp cover; the narrow rail is 72 dp; below 900 px of window (or a drag to the minimum) the sidebar narrows.
 */
internal object RiffSidebar {
    /** The panel sits this far from the window's left, top and bottom edges. */
    val panelInset = 8.dp
    /** Narrow when the window is thinner than this, or when the user drags the width to its minimum. */
    val narrowBelow = 900.dp
    val narrowWidth = 72.dp
    val row = 48.dp
    val rowIcon = 24.dp
    val rowText = 17.sp
    val playlistRow = 54.dp
    val cover = 40.dp
    val coverCorner = 6.dp
    val searchHeight = 40.dp
    val accountPicture = 32.dp
    val dividerInset = 16.dp
    val headerText = 13.sp
    val playlistTitle = 15.sp
    val playlistDetail = 12.sp
    /** Labels fade over the first 40 % of narrowing and in over the last 40 % of widening (M11). */
    /** Owner, 19 November 2026 (Home picture): the "New playlist" pill under the destinations. */
    val newPlaylistHeight = 40.dp
    const val LABEL_FADE_OUT = .4f
    const val LABEL_FADE_IN = .6f
    /** A playlist cover's fallback until its artwork loads: Riff's rose, and the account picture's. */
    val coverPlaceholder = Color(0xFF9B385A)
}
