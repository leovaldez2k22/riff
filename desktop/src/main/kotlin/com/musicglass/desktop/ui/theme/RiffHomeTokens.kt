package com.musicglass.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Recovery R4.11: a page's own title, shared by Home and every page that follows it. */
internal object RiffPage {
    val encoreNumber = androidx.compose.ui.text.TextStyle(
        fontFamily = InterDisplayFamily, fontSize = 64.sp.scaled(), lineHeight = 68.sp.scaled(),
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = (-2).sp.scaled())
    val artistName = androidx.compose.ui.text.TextStyle(
        fontFamily = InterDisplayFamily, fontSize = 56.sp.scaled(), lineHeight = 60.sp.scaled(),
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = (-1).sp.scaled())
    val collectionTitle = androidx.compose.ui.text.TextStyle(
        fontFamily = InterDisplayFamily, fontSize = 36.sp.scaled(), lineHeight = 42.sp.scaled(),
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = (-1).sp.scaled())
    val title = androidx.compose.ui.text.TextStyle(
        fontFamily = InterDisplayFamily, fontSize = 32.sp.scaled(), lineHeight = 38.sp.scaled(),
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        letterSpacing = (-.8).sp.scaled())
}

/** Recovery R4.11 (vision 2.1): Home's own numbers, shared by the shelves, the speed dial and later pages. */
internal object RiffHome {
    /**
     * Owner, 21 November 2026: the chips start below the page's 28 dp top fade (RiffEdgeFade.topExtra) with 16 dp to
     * spare, so they no longer run into the gradient. Scrolled content still passes under the fade.
     */
    val chipsTop = 44.dp
    /** The page title (32 sp) every page uses from Step 11 on. */
    val titleSize = 32.sp.scaled()
    /** Owner, 22 November 2026 (option C, speed dial kept to one row): 160 dp, so more choices show; was 200. */
    val speedTile = 160.dp
    val speedName = 15.sp.scaled()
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
    val shelfName = 13.sp.scaled()
    val shelfArtist = 12.sp.scaled()
    /** The title and artist block below every tile. */
    val tileLabelBlock = 46.dp
    val hoverPlay = 44.dp
    const val hoverDarken = .12f
    const val placeholder = .08f
    /** The artist tile's round shape leaves no width at the very bottom, so its centred name sits a little higher. */
    val roundNamePad = 34.dp
    val shelfTitle = 20.sp.scaled()
    /**
     * Owner's Home picture (19 November): big headings and wide gaps. Owner, 22 November 2026 ("Home looks a bit empty",
     * option C): tiles 160 dp, as everywhere (were 200) and 40 dp between shelves (were 56), and this device's songs in three columns.
     */
    val shelfHeading = androidx.compose.ui.text.TextStyle(
        fontFamily = InterDisplayFamily, fontSize = 36.sp.scaled(), lineHeight = 42.sp.scaled(),
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = (-.8).sp.scaled())
    /** Owner, 22 November 2026: every tile in the app is 160 dp (was 200). */
    val tile = 160.dp
    val tileName = 16.sp.scaled()
    val tileGap = 28.dp
    val tileLabelBlockLarge = 52.dp
    val headerGap = 16.dp
    val shelfGap = 40.dp
    const val LOCAL_COLUMNS = 3
    /** The account picture and name above the first shelf's heading. */
    val eyebrowPicture = 64.dp
    val eyebrowGap = 16.dp
    val eyebrowName = androidx.compose.ui.text.TextStyle(fontSize = 15.sp.scaled(), lineHeight = 18.sp.scaled(),
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, letterSpacing = 1.sp.scaled())
    /** The soft white fill of the More pill, the shelf arrows and the mood chips; dimmer when an arrow cannot move. */
    const val softFill = .14f
    const val softFillOff = .06f
    val morePad = 18.dp
    /** Room between the shelves' right-hand arrows and the page's scrollbar; the rows end there, as in the picture. */
    val pageEnd = 24.dp
    /** R4.13: the LIVE badge's corner, inset, padding and 10 sp bold text. */
    val liveCorner = 6.dp
    val liveGap = 8.dp
    val livePadX = 6.dp
    val livePadY = 2.dp
    val liveSize = 10.sp.scaled()
    /** The mood photo covers the top 60 % of the window and fades out by its bottom. */
    const val photoShare = .60f
    /**
     * Owner, 21 November 2026 (Home markup, change 4): rails run to the window's edge and fade over this width when more
     * tiles follow, so a cut tile reads as "more this way" rather than a hard cut.
     */
    val railFade = 96.dp
    /** Change 6: Quick picks as the phone's row shelf: columns of four 58 dp rows, 10 dp apart (340 dp wide here, 300 on the phone). */
    val pickColumn = 340.dp
    val pickArt = 58.dp
    val pickArtCorner = 9.dp
    const val PICK_ROWS = 4
    val pickGap = 10.dp
    val pickTextGap = 12.dp
    val pickColumnGap = 24.dp
}
