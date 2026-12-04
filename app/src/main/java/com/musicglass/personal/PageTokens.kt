package com.musicglass.personal

import androidx.compose.ui.graphics.Color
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

/** Records: the sleeve, the disc and the marks around them (artist page, "See all", Library). */
internal object RiffRecord {
    val equalizer = 22.dp
    val vinyl = androidx.compose.ui.graphics.Color(0xFF17171A)
    val groove = androidx.compose.ui.graphics.Color(0xFF2B2B30)
    val hole = androidx.compose.ui.graphics.Color(0xFF0C0C0E)
    val corner = 8.dp
    val lift = 16.dp
    val grooves = 3.dp
    val line = 1.dp
}

/** "See all" of an artist: the field and the wall of posters. */
internal object RiffPosters {
    val head = 128.dp
    val caption = 76.dp
    val captionTop = 64.dp
    /** Over this far covers sink into the page under the heading and above the caption. */
    val sink = 66.dp
    val fieldCorner = 14.dp
    /** Round the cover that is playing, before the field makes it smaller. */
    val ring = 5.dp
    val gap = 2.dp
    val corner = 0.dp
    /** The band of colour under a small tile's picture. */
    val words = 46.dp
    val side = 9.dp
    val up = 5.dp
    val upMost = 30.dp
    val beside = 92.dp
    /** From this width on the wall has equal tiles only, about this wide. */
    val wide = 640.dp
    val tile = 160.dp
    /** Lower than this (a phone on its side) the field has no room between the head and the player. */
    val low = 460.dp
    val busy = 18.dp
    val card = 420.dp
    val cardCorner = 28.dp
    val cardTop = 74.dp
    val rise = 40.dp
    val sleeve = 204.dp
    val disc = 38.dp
    val discPlaying = 62.dp
    /** Names on a tile of a third, a half, two thirds and all of the width. */
    val names = listOf(
        TextStyle(fontFamily = InterFamily, fontSize = 12.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold),
        TextStyle(fontFamily = InterFamily, fontSize = 16.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
        TextStyle(fontFamily = InterDisplayFamily, fontSize = 21.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.4).sp),
        TextStyle(fontFamily = InterDisplayFamily, fontSize = 32.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp))
}

/** The Library: its head, its field and its list. */
internal object RiffLibrary {
    val head = 184.dp
    /** Lower than this the field has no room. */
    val low = 520.dp
    val shortcut = 54.dp
    val shortcutCorner = 17.dp
    val shortcutSide = 10.dp
    val line = 1.dp
    val row = 74.dp
    val cover = 58.dp
    val coverCorner = 9.dp
    val coverGap = 14.dp
    /** The list sinks into the page under the head over this far. */
    val soft = 18.dp
    val ground = Color.Black.copy(alpha = .27f)
    val title = TextStyle(fontFamily = InterDisplayFamily, fontSize = 29.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
    val shortcutName = TextStyle(fontFamily = InterFamily, fontSize = 14.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.2).sp)
    val shortcutLine = TextStyle(fontFamily = InterFamily, fontSize = 12.5.sp, lineHeight = 16.sp, fontFeatureSettings = RiffText.TABULAR)
    val name = TextStyle(fontFamily = InterFamily, fontSize = 16.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.2).sp)
}

/** Search: the best match as a large cover, the list under it, and the field at the bottom. */
internal object RiffSearch {
    val field = 58.dp
    val fieldEdge = 16.dp
    /** Between the field and the keyboard. */
    val overKeys = 10.dp
    /** The shell's own gap over the mini player is wider than the field needs. */
    val overChrome = 6.dp
    val best = 140.dp
    val bestCorner = 15.dp
    val bestTop = 12.dp
    val bestUnder = 26.dp
    val slide = 120.dp
    val button = 54.dp
    /** On a wide or a low window the cover stays beside its name. */
    val widest = 600.dp
    val low = 480.dp
    val bestWide = 220.dp
    val row = 68.dp
    val cover = 58.dp
    val coverCorner = 10.dp
    val tile = 216.dp
    val tileRound = 150.dp
    val tileWide = 300.dp
    val tileCorner = 16.dp
    val found = 300.dp
    val foundTyping = 232.dp
    val foundCorner = 22.dp
    /** A cover's share of the window's height at most. */
    const val FOUND_SHARE = .36f
    const val FOUND_SHARE_TYPING = .27f
    val gridTile = 172.dp
    val ink = Color(0xFF111111)
    val hint = Color(0xFF55555F)
    val paper = Color(0xFFF9F8FC)
    val ground = Color(0xFF34343C)
    val chip = Color(0xA8141418)
    val title = TextStyle(fontFamily = InterDisplayFamily, fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.4).sp)
    val input = TextStyle(fontFamily = InterFamily, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.4).sp, color = ink)
    val bestSmall = TextStyle(fontFamily = InterDisplayFamily, fontSize = 27.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.9).sp)
    val bestLarge = TextStyle(fontFamily = InterDisplayFamily, fontSize = 36.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp)
    val name = TextStyle(fontFamily = InterFamily, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.25).sp)
    val line = TextStyle(fontFamily = InterFamily, fontSize = 14.sp, lineHeight = 19.sp, fontFeatureSettings = RiffText.TABULAR)
    val words = TextStyle(fontFamily = InterDisplayFamily, fontSize = 29.sp, lineHeight = 35.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
}

/** Home: its head, its shelves and the moods. */
internal object RiffHome {
    val between = 34.dp
    /** A page of songs, and how much of the next one shows. */
    val songs = 356.dp
    val nextSongs = 37.dp
    val large = 262.dp
    /** A mix, a forgotten favourite. */
    val mix = 300.dp
    val mixHigh = 318.dp
    val mixCorner = 26.dp
    val fanEdge = 14.dp
    val fanTop = 46.dp
    val fanSmall = 132.dp
    val fanFront = 184.dp
    val frontTop = 26.dp
    val frontLift = 14.dp
    val moodName = 190.dp
    val mood = 150.dp
    val moodAll = 60.dp
    val moodHigh = 92.dp
    val moodCorner = 20.dp
    val moodCover = 74.dp
    val moodOut = 6.dp
    val ring = 3.dp
    val head = TextStyle(fontFamily = InterDisplayFamily, fontSize = 25.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
    val line = TextStyle(fontFamily = InterFamily, fontSize = 14.5.sp, lineHeight = 19.sp)
    val name = TextStyle(fontFamily = InterFamily, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp)
    val moodTitle = TextStyle(fontFamily = InterFamily, fontSize = 18.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.3).sp)
}

/** The artist page. */
internal object RiffArtist {
    val edge = 20.dp
    val heroMost = 430.dp
    val heroLeast = 300.dp
    val bar = 56.dp
    val action = 52.dp
    val barButton = 44.dp
    val section = 32.dp
    val heading = 56.dp
    val song = 68.dp
    val songCorner = 16.dp
    val between = 8.dp
    /** The bar of a song starts under its cover, this far in. */
    val playsFrom = 56.dp
    val playsFade = 12.dp
    val stage = 356.dp
    val album = 222.dp
    val albumTop = 112.dp
    val single = 190.dp
    val singleTop = 128.dp
    /** How far the records beside the front one stand, and each one after that. */
    val albumStep = 112.dp
    val singleStep = 100.dp
    val farStep = 50.dp
    /** A finger's way for one record. */
    val drag = 130.dp
    val discAlbum = 54.dp
    val discSingle = 50.dp
    val discPlaying = 104.dp
    val panelTop = 10.dp
    val panelUnder = 28.dp
    val track = 44.dp
    val trackNumber = 22.dp
    val trackLength = 38.dp
    val info = 60.dp
    val video = 214.dp
    /** Shelves of other things, square covers. */
    val other = 154.dp
    val videoCorner = 20.dp
    val smallCorner = 14.dp
    val fan = 108.dp
    val widest = 620.dp
    val name = TextStyle(fontFamily = InterDisplayFamily, fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp)
    val heads = TextStyle(fontFamily = InterDisplayFamily, fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.6).sp)
    val record = TextStyle(fontFamily = InterDisplayFamily, fontSize = 22.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp)
    val title = TextStyle(fontFamily = InterFamily, fontSize = 15.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    val body = TextStyle(fontFamily = InterFamily, fontSize = 15.sp, lineHeight = 23.sp)
    val small = TextStyle(fontFamily = InterFamily, fontSize = 13.sp, lineHeight = 17.sp, fontFeatureSettings = RiffText.TABULAR)
    val tiny = TextStyle(fontFamily = InterFamily, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium)
    val number = TextStyle(fontFamily = InterDisplayFamily, fontSize = 20.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp)
    val button = TextStyle(fontFamily = InterFamily, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
}
