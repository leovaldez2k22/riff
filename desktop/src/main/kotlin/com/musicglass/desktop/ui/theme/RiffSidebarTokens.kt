package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Recovery R4.6: the sidebar's own numbers from the owner's reference and the vision. Rows are 40 dp; playlists 52 dp
 * with a 40 dp cover; the narrow rail is 72 dp; below 900 px of window (or a drag to the minimum) the sidebar narrows.
 */
internal object RiffSidebar {
    /** Narrow when the window is thinner than this, or when the user drags the width to its minimum. */
    val row = 48.dp
    val cover = 40.dp
    val coverCorner = 6.dp
    /** Decoded size of a sidebar cover or account picture: twice the 40 dp cover, sharp on a 200 % screen. */
    val dividerInset = 16.dp
    /** Labels fade over the first 40 % of narrowing and in over the last 40 % of widening (M11). */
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
}
