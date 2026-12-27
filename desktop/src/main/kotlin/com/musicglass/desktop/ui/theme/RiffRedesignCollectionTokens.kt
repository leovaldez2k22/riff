package com.musicglass.desktop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Album & Playlist page geometry, colours, and typography
 * (`docs/desktop/redesign-v2/06-album.html` and `07-playlist.html`).
 */
internal object RiffRedesignCollection {
    /** Split page layout: 900dp sticky left cover pane + 40dp gap + right pane to 40dp edge; stacks below 1100dp. */
    val coverWidth = 900.dp
    val sideGap = 40.dp
    val wideBreakpoint = 1600.dp
    val stackBreakpoint = 1100.dp
    val compactTableBreakpoint = 620.dp
    const val mediumCoverFraction = 0.44f
    val stackedCoverHeight = 420.dp
    val stackedSidePadTop = 20.dp

    /** Shade over cover (.cover .shade). */
    const val shadeTopBlackAlpha = 0.18f
    const val shadeTitleStop = 0.70f
    const val shadeTitleAlpha = 0.74f

    /** Top-right glass More button on cover pane (.cmore: left 812 = end 40 on 900 cover, top 34, 48x48). */
    val cmoreSize = 48.dp
    val cmoreIcon = 24.dp
    val cmoreTop = 34.dp
    val cmoreEnd = 40.dp

    /** Left cover pane titles & actions (.titles bottom 210, .actions bottom 120). */
    val leftContentStart = 140.dp
    val leftContentEnd = 60.dp
    val titlesBottom = 210.dp
    val stackedTitlesBottom = 140.dp
    val artistTop = 10.dp
    val lineTop = 10.dp
    val line2Top = 4.dp
    const val artistAlpha = 0.82f
    const val lineAlpha = 0.76f

    val actionsBottom = 120.dp
    val stackedActionsBottom = 48.dp
    val actionsGap = 14.dp
    val roundSize = 56.dp
    val roundIcon = 24.dp
    const val roundBgAlpha = 0.14f
    const val roundRimAlpha = 0.08f
    val playWidth = 300.dp
    val playMediumWidth = 210.dp
    val playHeight = 60.dp
    val playCorner = 30.dp
    val playGap = 8.dp
    val playIcon = 26.dp

    /** Right side description, Download all songs, search & sort (.about, .moreLink, .dl, .tools, .find, .sort). */
    val sideTop = 44.dp
    const val aboutAlpha = 0.78f
    val moreLinkTop = 8.dp
    val dlTop = 26.dp
    val dlHeight = 44.dp
    val dlCorner = 22.dp
    val dlStartPad = 16.dp
    val dlEndPad = 20.dp
    val dlGap = 8.dp
    val dlIcon = 20.dp
    val dlStroke = 1.5.dp
    const val dlRimAlpha = 0.34f

    val toolsTop = 26.dp
    val toolsBottom = 10.dp
    val toolsGap = 12.dp
    val findHeight = 48.dp
    val findCorner = 24.dp
    val findPadX = 18.dp
    val findGap = 10.dp
    val findIcon = 20.dp
    val findStroke = 1.5.dp
    const val findRimAlpha = 0.22f
    const val findPlaceholderAlpha = 0.72f
    val sortHeight = 36.dp
    val sortCorner = 10.dp
    val sortStartPad = 10.dp
    val sortEndPad = 14.dp
    val sortGap = 6.dp
    val sortIcon = 16.dp
    const val sortBgAlpha = 0.14f

    /** Album numbered song rows (.tr: height 58, padX 4, mk 22, no 40, len margin 16/8, mb 40). */
    val albumRowHeight = 58.dp
    val rowPadX = 4.dp
    val rowCorner = 12.dp
    val albumMarkWidth = 22.dp
    val albumMarkIcon = 13.dp
    val albumNoWidth = 40.dp
    val albumLenStart = 16.dp
    val albumLenEnd = 8.dp
    val moreSize = 40.dp
    val moreIcon = 22.dp
    const val rowDividerAlpha = 0.10f
    const val rowNowBgAlpha = 0.08f
    /** A picked song, in the accent. */
    const val rowPickedAlpha = 0.20f
    const val rowHoverBgAlpha = 0.05f
    const val albumMarkAlpha = 0.70f
    const val albumNoAlpha = 0.72f
    /** Small grey words keep 4.5:1 on the lightest page colour ([COLLECTION_CONTRAST]). */
    const val rowMetaAlpha = 0.72f
    const val rowMoreAlpha = 0.60f
    val eqBarWidth = 3.dp
    val eqBarGap = 2.dp
    val eqBarCorner = 2.dp
    val eqHeight = 14.dp
    val eqBar1 = 9.dp
    val eqBar2 = 14.dp
    val eqBar3 = 6.dp

    /** Album footer and bottom shelves (.foot, .shelfhead, 200x200 cards). */
    val footTop = 18.dp
    const val footAlpha = 0.72f
    val shelfHeadTop = 34.dp
    val shelfHeadHeight = 48.dp
    val shelfHeadBottom = 8.dp
    const val seeAllAlpha = 0.72f
    val shelfCardSize = 200.dp
    val shelfCardCorner = 12.dp
    val shelfCardGap = 16.dp
    val shelfCardTitleTop = 12.dp
    val shelfCardSubTop = 2.dp
    val listBottomClearance = 140.dp

    /** Playlist column headers & rows (.cols, .pr: height 64, cover 48, gap 14, title 380, added 110, len 48, mb 40). */
    val playlistColsHeight = 30.dp
    val playlistRowHeight = 64.dp
    val playlistRowGap = 14.dp
    val playlistCoverSize = 48.dp
    val playlistCoverCorner = 6.dp
    val playlistColTitleStart = 62.dp
    val playlistColTitleWidth = 380.dp
    val playlistColAddedWidth = 110.dp
    val playlistColLenWidth = 48.dp
    const val colsTextAlpha = 0.72f
    const val hoverScrimAlpha = 0.45f
    val hoverPlayIcon = 20.dp

    /** Pop-out menus (.menu, .dimmer): grey pop-out glass, 28 corners. */
    const val menuDimmerAlpha = 0.18f
    val songMenuWidth = 300.dp
    val sortMenuWidth = 320.dp
    val collectionMenuWidth = 280.dp
    val menuCorner = 28.dp
    val menuPadY = 10.dp
    val menuRowHeight = 48.dp
    val menuRowPadX = 22.dp
    val menuRowGap = 14.dp
    val menuIcon = 20.dp
    val menuDividerPadY = 6.dp
    val menuGapBelowAnchor = 8.dp
    val sortMenuRightInset = 25.dp
    val menuSurface = Color(0xFF30323A)
    const val menuBgAlpha = 0.72f
    const val menuRimAlpha = 0.12f
    const val menuIconAlpha = 0.80f
    const val menuDividerAlpha = 0.10f

    /** Typography matching 06-album.html and 07-playlist.html, with per-glyph shadows for legibility on bright covers (#9). */
    private val coverTitleShadow = Shadow(color = Color.Black.copy(alpha = 0.78f), offset = Offset(0f, 2f), blurRadius = 10f)
    private val coverArtistShadow = Shadow(color = Color.Black.copy(alpha = 0.74f), offset = Offset(0f, 1.5f), blurRadius = 8f)
    private val coverLineShadow = Shadow(color = Color.Black.copy(alpha = 0.72f), offset = Offset(0f, 1f), blurRadius = 6f)

    val coverTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(56f),
        lineHeight = mockSp(58.8f),
        letterSpacing = (-0.0286f).em,
        shadow = coverTitleShadow,
    )
    /** Names longer than [RiffCollection.longName]. */
    val coverLongTitleStyle = coverTitleStyle.copy(fontSize = mockSp(42f), lineHeight = mockSp(46f))
    val coverArtistStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(26f),
        letterSpacing = 0.em,
        shadow = coverArtistShadow,
    )
    val coverLineStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
        shadow = coverLineShadow,
    )
    val playLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(22f),
        letterSpacing = 0.em,
    )
    val aboutStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(16f),
        lineHeight = mockSp(24f),
        letterSpacing = 0.em,
    )
    val moreLinkStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val dlStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val findStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val sortStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val albumMarkStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val albumNoStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(18f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val albumTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
    )
    val albumTitleNowStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
    )
    val rowMetaStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val footStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        lineHeight = mockSp(20.8f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val shelfHeadingStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(24f),
        letterSpacing = (-0.025f).em,
    )
    val seeAllStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val cardTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val cardSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val colsHeaderStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(12f),
        letterSpacing = 0.033f.em,
    )
    val playlistTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val playlistTitleNowStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val playlistArtistStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12.5f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val menuItemStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val menuSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
    )
}
