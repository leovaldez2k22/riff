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
    val rowText = 17.sp.scaled()
    val playlistRow = 54.dp
    val cover = 40.dp
    val coverCorner = 6.dp
    /** Decoded size of a sidebar cover or account picture: twice the 40 dp cover, sharp on a 200 % screen. */
    const val COVER_PIXELS = 96
    val searchHeight = 40.dp
    val accountPicture = 32.dp
    val dividerInset = 16.dp
    val headerText = 13.sp.scaled()
    val playlistTitle = 15.sp.scaled()
    val playlistDetail = 12.sp.scaled()
    /** Labels fade over the first 40 % of narrowing and in over the last 40 % of widening (M11). */
    /** Owner, 19 November 2026 (Home picture): the "New playlist" pill under the destinations. */
    val newPlaylistHeight = 40.dp
    const val LABEL_FADE_OUT = .4f
    const val LABEL_FADE_IN = .6f
    /**
     * Owner, 20 November 2026 (sidebar concept B, "floating dock", with Kyant's liquid glass): the sidebar is a glass card
     * this far from the window's left edge, the title bar and the player bar, and pages keep the same gap from it.
     */
    val dockInset = 12.dp
    val dockCorner = 22.dp
    /** The dark film over the glass, so white labels read over a bright cover. */
    val dockTint = Color.Black
    const val DOCK_TINT_ALPHA = .30f
    /** Extra blur over the user's look, so the cover reads as colour and light rather than detail behind the words. */
    const val DOCK_EXTRA_BLUR = 4f // the contract's ceiling for a role's extra blur
    /** The collapse button's row at the top of the dock. */
    val toggleRow = 36.dp
    /** A playlist cover's fallback until its artwork loads: Riff's rose, and the account picture's. */
    val coverPlaceholder = Color(0xFF9B385A)
}
