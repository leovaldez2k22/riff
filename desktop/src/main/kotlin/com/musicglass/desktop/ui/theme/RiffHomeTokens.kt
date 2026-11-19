package com.musicglass.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Recovery R4.11: a page's own title, shared by Home and every page that follows it. */
internal object RiffPage {
    val encoreNumber = androidx.compose.ui.text.TextStyle(
        fontFamily = InterDisplayFamily, fontSize = 64.sp, lineHeight = 68.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = (-2).sp)
    val artistName = androidx.compose.ui.text.TextStyle(
        fontFamily = InterDisplayFamily, fontSize = 56.sp, lineHeight = 60.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = (-1).sp)
    val collectionTitle = androidx.compose.ui.text.TextStyle(
        fontFamily = InterDisplayFamily, fontSize = 36.sp, lineHeight = 42.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = (-1).sp)
    val title = androidx.compose.ui.text.TextStyle(
        fontFamily = InterDisplayFamily, fontSize = 32.sp, lineHeight = 38.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        letterSpacing = (-.8).sp)
}

/** Recovery R4.11 (vision 2.1): Home's own numbers, shared by the shelves, the speed dial and later pages. */
internal object RiffHome {
    /** The page title (32 sp) every page uses from Step 11 on. */
    val titleSize = 32.sp
    /** Owner review: compact enough to show more speed-dial choices without dominating Home. */
    val speedTile = 176.dp
    val speedName = 15.sp
    val namePad = 12.dp
    /** The black gradient behind a speed-dial name: the lower 40 % of the tile. */
    const val scrimStart = .60f
    const val scrimLow = .62f
    const val scrimHigh = .90f
    /** The mood photo's fade: the deep stop's alpha at 62 % of its height. */
    const val photoFadeDeepAlpha = .78f
    val arrow = 40.dp
    val arrowInset = 8.dp
    val arrowGap = 12.dp
    val dot = 6.dp
    val dotActive = 16.dp
    val dotGap = 6.dp
    val dotRow = 12.dp
    /** Shelf tiles keep their 160 dp; names sit below the artwork at 13 sp. */
    val shelfName = 13.sp
    val shelfArtist = 12.sp
    /** The title and artist block below every tile. */
    val tileLabelBlock = 46.dp
    val hoverPlay = 44.dp
    const val hoverDarken = .12f
    const val placeholder = .08f
    /** The artist tile's round shape leaves no width at the very bottom, so its centred name sits a little higher. */
    val roundNamePad = 34.dp
    val shelfTitle = 20.sp
    /** R4.13: the LIVE badge's corner, inset, padding and 10 sp bold text. */
    val liveCorner = 6.dp
    val liveGap = 8.dp
    val livePadX = 6.dp
    val livePadY = 2.dp
    val liveSize = 10.sp
    /** The mood photo covers the top 60 % of the window and fades out by its bottom. */
    const val photoShare = .60f
}
