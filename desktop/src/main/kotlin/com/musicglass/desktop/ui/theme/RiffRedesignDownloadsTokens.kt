package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Downloads page geometry, colours, and typography (`docs/desktop/redesign-v2/13-downloads.html`).
 */
internal object RiffRedesignDownloads {
    /** Offline teal tone and surface shades. */
    val tone = Color(0xFF0F2A2A)
    val checkInk = Color(0xFF062A1F)
    val menuSurface = Color(0xFF30323A)
    const val toneGlowAlpha = 0.12f
    const val shadeTopBlackAlpha = 0.20f
    const val shadeMidToneAlpha = 0.55f
    const val ghostCellAlpha = 0.02f

    /** Split page layout: 900dp sticky left cover pane + 40dp gap + right pane to 40dp edge; stacks below 1100dp. */
    val coverWidth = 900.dp
    val sideStart = 940.dp
    val sideGap = 40.dp
    val wideBreakpoint = 1600.dp
    val stackBreakpoint = 1100.dp
    val compactTableBreakpoint = 620.dp
    const val mediumCoverFraction = 0.44f
    val stackedCoverHeight = 420.dp
    val stackedSidePadTop = 20.dp

    /** Top-right glass More button on the cover pane (left 812 = 900 - 40 - 48, top 34). */
    val cmoreSize = 48.dp
    val cmoreIcon = 24.dp
    val cmoreTop = 34.dp
    val cmoreEnd = 40.dp

    /** Left cover pane titles, actions, and drive bar (13-downloads.html .titles, .actions, .drive). */
    val leftContentStart = 140.dp
    val leftContentEnd = 60.dp
    val titlesBottom = 250.dp
    val badgeSize = 72.dp
    val badgeIcon = 34.dp
    val badgeBottom = 18.dp
    const val badgeBgAlpha = 0.22f
    const val badgeRimAlpha = 0.40f
    val artistTop = 10.dp
    val lineTop = 8.dp
    val line2Top = 4.dp
    const val artistAlpha = 0.82f
    const val lineAlpha = 0.76f

    val actionsBottom = 160.dp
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

    val driveBottom = 116.dp
    val driveGap = 10.dp
    val driveFolderGap = 6.dp
    val driveFolderIcon = 16.dp
    val meterWidth = 90.dp
    val meterHeight = 4.dp
    val meterCorner = 2.dp
    const val driveTextAlpha = 0.70f
    const val meterTrackAlpha = 0.16f
    const val changeUnderlineAlpha = 0.35f

    /** Arriving glass card (13-downloads.html .arr, .ah, .ar). */
    val arrivingTop = 44.dp
    val arrivingCorner = 28.dp
    val arrivingPadTop = 18.dp
    val arrivingPadX = 18.dp
    val arrivingPadBottom = 10.dp
    const val arrivingBgAlpha = 0.06f
    const val arrivingRimAlpha = 0.10f
    val arrivingHeadGap = 12.dp
    val arrivingHeadPadX = 6.dp
    val arrivingHeadPadBottom = 8.dp
    val pauseAllHeight = 38.dp
    val pauseAllCorner = 19.dp
    val pauseAllStartPad = 12.dp
    val pauseAllEndPad = 16.dp
    val pauseAllGap = 6.dp
    val pauseAllIcon = 18.dp
    const val pauseAllBgAlpha = 0.10f

    val arrivingRowHeight = 60.dp
    val arrivingRowGap = 14.dp
    val arrivingRowPadX = 6.dp
    const val arrivingRowDividerAlpha = 0.07f
    val ringSize = 48.dp
    val ringCoverInset = 5.dp
    val ringStroke = 3.dp
    val ringRadius = 22.dp
    const val ringTrackAlpha = 0.14f
    const val ringPausedAlpha = 0.50f
    val statusWidth = 210.dp
    val statusCompactWidth = 148.dp
    const val statusDetailAlpha = 0.58f
    val iconBtnSize = 40.dp
    val iconBtnIcon = 20.dp
    const val iconBtnAlpha = 0.75f

    /** Kind pills, search field, and sort chip (.kinds, .pill, .tools, .find, .sort). */
    val kindsTop = 26.dp
    val kindsGap = 6.dp
    val pillHeight = 36.dp
    val pillCorner = 18.dp
    val pillPadX = 16.dp
    val pillGap = 7.dp
    const val pillBgAlpha = 0.20f
    const val pillRimAlpha = 0.10f
    const val pillSelectedCountAlpha = 0.55f

    val toolsTop = 16.dp
    val toolsBottom = 8.dp
    val toolsGap = 12.dp
    val findHeight = 48.dp
    val findCorner = 24.dp
    val findPadX = 18.dp
    val findGap = 10.dp
    val findIcon = 20.dp
    val findStroke = 1.5.dp
    const val findRimAlpha = 0.22f
    const val findPlaceholderAlpha = 0.60f
    val sortHeight = 36.dp
    val sortCorner = 10.dp
    val sortStartPad = 10.dp
    val sortEndPad = 14.dp
    val sortGap = 6.dp
    val sortIcon = 16.dp
    const val sortBgAlpha = 0.14f

    /** Songs table (.cols, .pr). */
    val colsHeight = 30.dp
    val rowPadX = 4.dp
    val rowGap = 14.dp
    val rowHeight = 64.dp
    val rowCorner = 12.dp
    val coverSize = 48.dp
    val coverCorner = 6.dp
    val colTitleStart = 62.dp
    val colTitleWidth = 330.dp
    val colSizeWidth = 80.dp
    val colDateWidth = 100.dp
    val colMoreWidth = 40.dp
    val moreIcon = 22.dp
    const val colsTextAlpha = 0.50f
    const val rowDividerAlpha = 0.10f
    const val rowNowBgAlpha = 0.08f
    const val rowHoverBgAlpha = 0.06f
    const val rowArtistAlpha = 0.64f
    const val rowMoreAlpha = 0.60f
    const val rowMoreOpenAlpha = 0.12f
    const val hoverScrimAlpha = 0.45f
    val hoverPlayIcon = 20.dp
    val okBadgeSize = 13.dp
    val okBadgeIcon = 9.dp
    val okBadgeGap = 6.dp

    /** Albums / Playlists / Episodes 4-across grid (.grid, .alb): 10dp after 8dp toolsBottom = 18dp CSS margin collapse. */
    val gridTop = 10.dp
    val gridRowGap = 30.dp
    val gridColGap = 28.dp
    const val gridColsWide = 4
    const val gridColsMedium = 3
    const val gridColsCompact = 2
    val cardCorner = 12.dp
    val tagStart = 10.dp
    val tagBottom = 12.dp
    val tagHeight = 26.dp
    val tagCorner = 13.dp
    val tagAllStartPad = 6.dp
    val tagEndPad = 10.dp
    val tagPartPadX = 10.dp
    val tagGap = 5.dp
    val tagOkSize = 14.dp
    val tagOkIcon = 10.dp
    const val tagBgAlpha = 0.55f
    val cardProgHeight = 4.dp
    const val cardProgTrackAlpha = 0.20f
    val cardTitleTop = 10.dp
    val cardSubTop = 2.dp

    /** Empty right side (.emptyside, .how). */
    val emptyTop = 300.dp
    val emptyCompactTop = 24.dp
    val emptyMaxWidth = 640.dp
    val emptyBodyTop = 8.dp
    const val emptyBodyAlpha = 0.74f
    val emptyGoTop = 22.dp
    val emptyGoHeight = 48.dp
    val emptyGoCorner = 24.dp
    val emptyGoPadX = 24.dp
    val emptyHowTop = 30.dp
    val emptyHowGap = 14.dp
    val emptyHowCorner = 20.dp
    val emptyHowPad = 16.dp
    val emptyHowIcon = 22.dp
    val emptyHowIconBottom = 10.dp
    val emptyHowTitleBottom = 3.dp
    const val emptyHowBgAlpha = 0.06f
    const val emptyHowRimAlpha = 0.08f
    const val emptyHowBodyAlpha = 0.70f

    /** Song context menu (.menu, .dimmer) and Undo toast (.toast). */
    const val menuDimmerAlpha = 0.18f
    val menuWidth = 290.dp
    val menuCorner = 28.dp
    val menuPadY = 10.dp
    val menuRowHeight = 48.dp
    val menuRowPadX = 22.dp
    val menuRowGap = 14.dp
    val menuIcon = 20.dp
    val menuDividerPadY = 6.dp
    val menuGapAboveButton = 6.dp
    val menuOffsetFromRight = 26.dp
    const val menuBgAlpha = 0.72f
    const val menuRimAlpha = 0.12f
    const val menuIconAlpha = 0.80f
    const val menuDividerAlpha = 0.10f

    val toastBottom = 124.dp
    val toastHeight = 52.dp
    val toastCorner = 26.dp
    val toastStartPad = 22.dp
    val toastEndPad = 10.dp
    val toastGap = 18.dp
    val toastUndoHeight = 36.dp
    val toastUndoCorner = 18.dp
    val toastUndoPadX = 16.dp
    const val toastBgAlpha = 0.85f
    const val toastRimAlpha = 0.12f
    const val toastUndoBgAlpha = 0.12f

    val listBottomClearance = 160.dp

    /** Typography matching 13-downloads.html. */
    val coverTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(56f),
        lineHeight = mockSp(58.8f),
        letterSpacing = (-0.0286f).em,
    )
    val coverSubheadStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(22f),
        letterSpacing = 0.em,
    )
    val coverLineStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val playLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(22f),
        letterSpacing = 0.em,
    )
    val driveStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val driveBoldStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val arrivingHeadingStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(20f),
        letterSpacing = (-0.02f).em,
    )
    val arrivingSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val pauseAllStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val statusWordStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val statusDetailStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val pillLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val pillCountStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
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
    val colsHeaderStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(12f),
        letterSpacing = 0.033f.em,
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
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val cardTagStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(12f),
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
        fontFeatureSettings = "tnum",
    )
    val emptyHeadingStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(30f),
        letterSpacing = (-0.0267f).em,
    )
    val emptyBodyStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(17f),
        lineHeight = mockSp(25.5f),
        letterSpacing = 0.em,
    )
    val emptyGoStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
    )
    val emptyHowTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val emptyHowBodyStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        lineHeight = mockSp(18.85f),
        letterSpacing = 0.em,
    )
    val menuItemStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val toastTextStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val toastUndoStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
}
