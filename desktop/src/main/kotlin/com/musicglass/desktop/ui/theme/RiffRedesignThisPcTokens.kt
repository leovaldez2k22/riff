package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 On this PC page geometry, colours, and typography (`docs/desktop/redesign-v2/14-this-pc.html`).
 */
internal object RiffRedesignThisPc {
    /** 14-this-pc.html header controls: .seg, .rnd, .addf. */
    val subtitleTop = 2.dp
    val segPad = 4.dp
    val segGap = 4.dp
    val segCorner = 24.dp
    val segItemHeight = 36.dp
    val segItemCorner = 18.dp
    val segItemPadX = 16.dp
    val segEndMargin = 12.dp
    const val segBgAlpha = 0.25f
    const val segRimAlpha = 0.10f
    const val segInactiveAlpha = 0.80f
    val rndSize = 44.dp
    val rndIcon = 22.dp
    val rndEndMargin = 10.dp
    const val rndRimAlpha = 0.12f
    val playHeight = 44.dp
    val playCorner = 22.dp
    val playStartPad = 14.dp
    val playEndPad = 20.dp
    val playGap = 8.dp
    val playIcon = 20.dp
    val playEndMargin = 14.dp

    /** 14-this-pc.html .folders & .fc: marginTop 24, gap 14, 330x112 cards, corner 22, dashed 250x112 add card. */
    val foldersTop = 24.dp
    val foldersGap = 14.dp
    val folderWidth = 330.dp
    val folderAddWidth = 250.dp
    val folderHeight = 112.dp
    val folderCorner = 22.dp
    val folderPadY = 16.dp
    val folderPadX = 18.dp
    val folderGap = 12.dp
    val folderIconBox = 40.dp
    val folderIconCorner = 12.dp
    val folderIconSize = 22.dp
    val folderAddIcon = 26.dp
    val folderAddGap = 4.dp
    val folderMoreSize = 36.dp
    val folderMoreIcon = 20.dp
    val folderMoreEnd = 10.dp
    val folderMoreTop = 12.dp
    val folderStatusStart = 18.dp
    val folderStatusBottom = 14.dp
    val folderStatusDot = 8.dp
    val folderStatusGap = 7.dp
    val folderProgressHeight = 3.dp
    val folderDashStroke = 1.5.dp
    val folderDashLength = 6.dp
    val folderDashGap = 5.dp
    const val folderBgAlpha = 0.06f
    const val folderRimAlpha = 0.10f
    const val folderSubAlpha = 0.64f
    const val folderMoreAlpha = 0.60f
    const val folderAddDashAlpha = 0.26f
    const val folderAddTextAlpha = 0.80f
    const val folderMintBgAlpha = 0.16f
    const val folderLostBgAlpha = 0.14f
    const val folderProgressTrackAlpha = 0.10f

    /** 14-this-pc.html .bar2 / .pill / .find / .sort. */
    val bar2Top = 26.dp
    val bar2Gap = 6.dp
    val pillHeight = 36.dp
    val pillCorner = 18.dp
    val pillPadX = 16.dp
    val pillGap = 7.dp
    const val pillRimAlpha = 0.10f
    const val pillSelectedCountAlpha = 0.55f
    val findWidth = 400.dp
    val findHeight = 44.dp
    val findCorner = 22.dp
    val findPadX = 18.dp
    val findGap = 10.dp
    val findIcon = 20.dp
    val findStroke = 1.5.dp
    const val findRimAlpha = 0.22f
    const val findPlaceholderAlpha = 0.60f
    val sortStartMargin = 8.dp

    /** 14-this-pc.html .cols / .trow / .az: marginEnd 44, padX 12, gap 16, row 60, cover 44, A-Z right 2 top 470. */
    val tableEndMargin = 44.dp
    val colsTop = 14.dp
    val colsHeight = 34.dp
    val rowPadX = 12.dp
    val rowGap = 16.dp
    val rowHeight = 60.dp
    val rowCorner = 12.dp
    val rowDividerStart = 76.dp
    const val colsTextAlpha = 0.50f
    const val colsBorderAlpha = 0.10f
    const val rowDividerAlpha = 0.07f
    const val rowHoverAlpha = 0.06f
    const val rowNowAlpha = 0.08f
    val coverSize = 44.dp
    val coverCorner = 6.dp
    val hoverPlayIcon = 20.dp
    const val hoverScrimAlpha = 0.45f
    val colTitleStartPad = 60.dp
    val colTitleWidth = 470.dp
    val colQualityWidth = 170.dp
    val colYearWidth = 70.dp
    val colPlaysWidth = 70.dp
    val colTimeWidth = 60.dp
    val colMenuWidth = 40.dp
    val compactTableBreakpoint = 1180.dp
    val hideYearBreakpoint = 920.dp
    const val rowArtistAlpha = 0.64f
    const val rowCellAlpha = 0.66f
    val moreButtonSize = 40.dp
    val moreButtonIcon = 22.dp
    const val moreButtonAlpha = 0.60f
    const val moreButtonOpenAlpha = 0.12f

    /** Quality badge (.q i). */
    val qualityHeight = 22.dp
    val qualityCorner = 6.dp
    val qualityPadX = 7.dp
    const val qualityBgAlpha = 0.10f
    const val qualityTextAlpha = 0.85f
    const val qualityHiBgAlpha = 0.18f
    const val albumQualityBgAlpha = 0.60f
    val albumQualityHiBg = Color(0xFF0A2820).copy(alpha = 0.80f)
    val albumQualityInset = 8.dp

    /** 14-this-pc.html .az: right 2px inside #page, top 470px, width 28px, gap 2px. */
    val azRightFromContent = (-2).dp
    val azTop = 470.dp
    val azWidth = 28.dp
    val azGap = 2.dp
    val azRowHeight = 14.dp
    const val azMutedAlpha = 0.50f

    /** 14-this-pc.html .grid / .alb: 7 cols, gap 28/24, top 20, end 44, corner 12. */
    val albumsTop = 20.dp
    val albumsRowGap = 28.dp
    val albumsColGap = 24.dp
    val albumsMinTile = 160.dp
    const val albumsMaxCols = 7
    val albumCoverCorner = 12.dp
    val albumTitleTop = 10.dp
    val albumSubTop = 2.dp

    /** 14-this-pc.html .drop empty drop zone: top 40, height 520, corner 32, dashed 2px white 22%. */
    val dropTop = 40.dp
    val dropHeight = 520.dp
    val dropCorner = 32.dp
    val dropStroke = 2.dp
    val dropDashLength = 8.dp
    val dropDashGap = 6.dp
    const val dropRimAlpha = 0.22f
    const val dropGlowAlpha = 0.08f
    val dropIconBox = 96.dp
    val dropIconCorner = 28.dp
    val dropIconSize = 48.dp
    val dropHeadingTop = 26.dp
    val dropBodyTop = 8.dp
    val dropBodyMaxWidth = 640.dp
    const val dropBodyAlpha = 0.72f
    val dropActionsTop = 24.dp
    val dropActionsGap = 12.dp
    val dropButtonHeight = 48.dp
    val dropButtonCorner = 24.dp
    val dropAddStartPad = 18.dp
    val dropAddEndPad = 24.dp
    val dropGhostPadX = 22.dp
    val dropGhostStroke = 1.5.dp
    const val dropGhostRimAlpha = 0.30f
    val dropFormatsTop = 20.dp
    const val dropFormatsAlpha = 0.55f

    /** Song context menu (.menu / .dimmer). */
    const val menuDimmerAlpha = 0.18f
    val menuWidth = 300.dp
    val menuCorner = 28.dp
    val menuPadY = 10.dp
    val menuRowHeight = 48.dp
    val menuRowPadX = 22.dp
    val menuRowGap = 14.dp
    val menuIcon = 20.dp
    val menuDividerPadY = 6.dp
    val menuOffsetFromMoreX = 8.dp
    val menuOffsetUpY = 40.dp
    val menuBottomSafe = 130.dp
    const val menuBgAlpha = 0.72f
    const val menuRimAlpha = 0.12f
    const val menuIconAlpha = 0.80f
    const val menuValueAlpha = 0.50f
    const val menuDividerAlpha = 0.10f
    val menuSurface = Color(0xFF30323A)

    /** Typography matching 14-this-pc.html. */
    val subtitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val segLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val playLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val folderTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
    )
    val folderSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val folderStatusStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val folderAddSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12.5f),
        letterSpacing = 0.em,
    )
    val pillCountStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val colsHeaderStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(12f),
        letterSpacing = mockEm(0.4f, 12f),
    )
    val rowTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val rowTitleNowStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val rowArtistStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12.5f),
        letterSpacing = 0.em,
    )
    val rowCellStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13.5f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val qualityBadgeStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(11f),
        letterSpacing = mockEm(0.3f, 11f),
    )
    val azLetterStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(11f),
        letterSpacing = 0.em,
    )
    val dropHeadingStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(32f),
        letterSpacing = mockEm(-0.8f, 32f),
    )
    val dropBodyStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(17f),
        lineHeight = mockSp(25.5f),
        letterSpacing = 0.em,
    )
    val dropButtonBoldStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
    )
    val dropButtonGhostStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
    )
    val menuItemStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val menuValueStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
    )
}
