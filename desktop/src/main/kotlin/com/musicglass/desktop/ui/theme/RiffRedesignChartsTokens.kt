package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Charts page geometry, colours, and typography (`docs/desktop/redesign-v2/11-charts.html`).
 */
internal object RiffRedesignCharts {
    /** 11-charts.html header & country pill. */
    val subtitleTop = 2.dp
    val countryMarginStart = 18.dp
    val countryHeight = 44.dp
    val countryCorner = 22.dp
    val countryStartPad = 16.dp
    val countryEndPad = 14.dp
    val countryGap = 8.dp
    val countryIcon = 18.dp
    const val countryOpenBgAlpha = 0.18f
    const val countryRimAlpha = 0.12f

    /** 11-charts.html .pills: margin-top 18, gap 6, height 36, corner 18, padX 16. */
    val pillsMarginTop = 18.dp
    val pillsGap = 6.dp
    val pillHeight = 36.dp
    val pillCorner = 18.dp
    val pillPadX = 16.dp
    const val pillRimAlpha = 0.10f

    /** 11-charts.html .wrap & .one: 40 gap, 470x498 #1 card, corner 24, pad 28, cover 240x240. */
    val wrapGap = 40.dp
    val stackBreakpoint = 1040.dp
    val heroWidth = 470.dp
    const val heroWidthFraction = 0.42f
    val heroHeight = 498.dp
    val heroCorner = 24.dp
    val heroPad = 28.dp
    val heroNoHeight = 57.dp
    val heroNoGap = 10.dp
    val heroCoverTop = 16.dp
    val heroCoverSize = 240.dp
    val heroCoverCorner = 14.dp
    val heroCoverShadow = 18.dp
    val heroTitleTop = 18.dp
    val heroSubTop = 2.dp
    val heroActsTop = 16.dp
    val heroActsGap = 10.dp
    val heroPlayHeight = 44.dp
    val heroPlayCorner = 22.dp
    val heroPlayStartPad = 16.dp
    val heroPlayEndPad = 22.dp
    val heroPlayGap = 6.dp
    val heroPlayIcon = 22.dp
    val heroRoundSize = 44.dp
    val heroRoundIcon = 22.dp
    const val heroSheenTopAlpha = 0.08f
    const val heroSheenBottomAlpha = 0.30f
    const val heroNoSubAlpha = 0.80f
    const val heroSubAlpha = 0.84f
    const val heroRoundFillAlpha = 0.22f
    val heroFallbackColor = Color(0xFF4A2350)
    /** 11-charts.html scroll bottom breathing room so Trending clears the floating player bar cleanly. */
    val bottomExtraSpace = 140.dp

    /** 11-charts.html .cols & .cr: 2 cols, gap 40, row 64, rank 30, move 34, cover 48, hover white 7%. */
    val colsGap = 40.dp
    val rowHeight = 64.dp
    val rowCorner = 12.dp
    val rowPadX = 8.dp
    val rowGap = 14.dp
    val rankWidth = 30.dp
    val moveWidth = 34.dp
    val coverSize = 48.dp
    val coverCorner = 8.dp
    val hoverPlayIcon = 24.dp
    const val hoverRowAlpha = 0.07f
    const val hoverCoverScrimAlpha = 0.45f
    const val topSongsPerColumn = 7
    const val topSongsListMax = 14
    const val trendingPerColumn = 3
    const val trendingListMax = 6

    /** 11-charts.html .vids / .vid: 330x186 16:9, gap 16, corner 14, rank bottom-start, duration bottom-end. */
    val videoGap = 16.dp
    val videoWidth = 330.dp
    val videoHeight = 186.dp
    val videoCorner = 14.dp
    val videoRankStart = 10.dp
    val videoRankBottom = 8.dp
    val videoDurationInset = 8.dp
    val videoDurationPadX = 6.dp
    val videoDurationPadY = 2.dp
    val videoDurationCorner = 6.dp
    const val videoDurationBgAlpha = 0.60f
    val videoTitleTop = 10.dp

    /** 11-charts.html .arts / .art: gap 22, width 196, giant faint rank at y=70, round 160 cover at start=36. */
    val artistGap = 22.dp
    val artistTotalWidth = 196.dp
    val artistCoverStart = 36.dp
    val artistCoverSize = 160.dp
    val artistCoverShadow = 14.dp
    val artistRankTop = 70.dp
    const val artistRankAlpha = 0.16f
    val artistTitleTop = 12.dp
    val artistSubGap = 6.dp

    /** 11-charts.html .menu / .dimmer: dimmer black 20%, menu 300 wide, corner 28, padY 10, rows 44. */
    const val dimmerAlpha = 0.20f
    val menuWidth = 300.dp
    val menuCorner = 28.dp
    val menuPadY = 10.dp
    val menuGapBelowPill = 8.dp
    val menuMaxHeight = 680.dp
    val menuSearchPadStart = 12.dp
    val menuSearchPadTop = 4.dp
    val menuSearchPadBottom = 8.dp
    val menuSearchHeight = 40.dp
    val menuSearchCorner = 20.dp
    val menuSearchInnerPadX = 14.dp
    val menuSearchGap = 10.dp
    val menuSearchIcon = 18.dp
    const val menuSearchBgAlpha = 0.08f
    const val menuSearchPlaceholderAlpha = 0.55f
    val menuRowHeight = 44.dp
    val menuRowPadX = 22.dp
    val menuTickIcon = 18.dp
    val menuDividerPadY = 6.dp
    const val menuBgAlpha = 0.72f
    const val menuRimAlpha = 0.12f
    const val menuSelectedAlpha = 0.08f
    const val menuDividerAlpha = 0.10f
    val menuSurface = Color(0xFF30323A)

    /** Typography matching 11-charts.html CSS. */
    val subtitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val countryLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
    )
    val heroNumberStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(64f),
        lineHeight = mockSp(58f),
        letterSpacing = mockEm(-3.0f, 64f),
    )
    val heroNumberNoteStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val heroTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(30f),
        letterSpacing = mockEm(-0.8f, 30f),
    )
    val rowRankStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(20f),
        letterSpacing = mockEm(-0.5f, 20f),
        fontFeatureSettings = "tnum",
    )
    val videoRankStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(40f),
        letterSpacing = mockEm(-2.0f, 40f),
    )
    val videoDurationStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val artistRankStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(96f),
        lineHeight = mockSp(96f),
        letterSpacing = mockEm(-6.0f, 96f),
    )
    val menuSearchStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val menuRowStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
}
