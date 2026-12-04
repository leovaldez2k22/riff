package com.musicglass.personal

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The sizes of 0.46.0's own pages, one object a page. What several screens share is in DesignTokens.kt.

internal object PlayerBottom {
    val icon = 30.dp
    /** One line for the three icons and one under it for the device's name, so a name never moves an icon. */
    val iconLine = 44.dp
    val nameLine = 20.dp
    val row = 72.dp
    val name = 14.sp
    /** The middle column's share beside 1 for each side: room for a longer name. */
    const val MIDDLE = 1.45f
}

/** The card that opens the year's story. */
internal object RiffToyCard {
    val height = 112.dp
    val year = 40.sp
}

/** The queue page (0.46.0): its sizes. The covers' own are in [queueCoverDp]. */
internal object RiffQueuePage {
    val edge = 20.dp
    val between = 14.dp
    val afterCover = 15.dp
    val header = 64.dp
    val round = 48.dp
    val bar = 68.dp
    val barEdge = 14.dp
    val barBottom = 18.dp
    val heading = 66.dp
    /** From this text size on, the second line may take two. */
    const val largeText = 1.3f
    val lift = 8.dp
    val title = TextStyle(fontFamily = InterDisplayFamily, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    val playing = TextStyle(fontFamily = InterDisplayFamily, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.6).sp)
    val next = TextStyle(fontFamily = InterDisplayFamily, fontSize = 20.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.4).sp)
    val soon = TextStyle(fontFamily = InterFamily, fontSize = 18.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.3).sp)
    val later = TextStyle(fontFamily = InterFamily, fontSize = 16.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.25).sp)
    val small = TextStyle(fontFamily = InterFamily, fontSize = 14.sp, lineHeight = 18.sp, fontFeatureSettings = RiffText.TABULAR)
    val bold = TextStyle(fontFamily = InterFamily, fontSize = 15.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = RiffText.TABULAR)
    val autoplay = TextStyle(fontFamily = InterDisplayFamily, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp)
    /** A cover's corner grows a little with it. */
    fun corner(side: Dp) = 8.dp + side * .08f
    val heldCorner = 22.dp
    val progress = 5.dp
    val removeIcon = 22.dp
    /** How far a row is pulled to the left before letting go removes it. */
    val removePull = 70.dp
    /** Within this of the list's ends a held song scrolls it. */
    val scrollEdge = 90.dp
    val barWidest = 520.dp
}
