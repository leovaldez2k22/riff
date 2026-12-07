package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Artist page geometry, colours, and typography
 * (`docs/desktop/redesign-v2/08-artist.html`).
 */
internal object RiffRedesignArtist {
    val defaultTone = Color(0xFF24152F)
    val silhouetteHeadColor = Color(0xFF1D0F24).copy(alpha = 0.85f)
    val silhouetteBodyColor = Color(0xFF150B1C).copy(alpha = 0.90f)
    const val songBarBrightMix = 0.14f
    const val sleeveMaxDimAlpha = 0.70f
    const val vinylShineSecondAlpha = 0.06f

    /** Hero (.hero height 450, .who left 140 bottom 30, h1 92/800, aud +10, acts +22). */
    val heroHeight = 450.dp
    val heroCompactHeight = 360.dp
    val heroBottomPad = 30.dp
    val heroTitleHeight = 92.dp
    val heroTitleCompactHeight = 64.dp
    val heroAudienceTop = 10.dp
    val heroActsTop = 22.dp
    val heroActsGap = 12.dp
    const val heroShadeTopAlpha = 0.32f
    const val heroShadeMidStop = 0.26f
    const val heroShadeToneStop = 0.45f
    const val heroShadeToneAlpha = 0.10f

    val pillHeight = 52.dp
    val pillCorner = 26.dp
    val pillStartPad = 18.dp
    val pillEndPad = 24.dp
    val pillGap = 8.dp
    val pillIcon = 24.dp
    val roundSize = 52.dp
    const val darkBtnBgAlpha = 0.28f
    const val darkBtnRimAlpha = 0.14f

    /** Main columns (.cols: gap 60, margin-top 30; .colL 860 wide; .ph height 56). */
    val colsTop = 30.dp
    val colsGap = 60.dp
    val stackBreakpoint = 1480.dp
    val leftColWidth = 860.dp
    val sectionHeadHeight = 56.dp
    const val seeAllAlpha = 0.70f

    /** Top songs (.ts: height 72, corner 16, gap 8, bar left 56, cover 72, padX 16, n padEnd 20). */
    val songRowHeight = 72.dp
    val songRowCorner = 16.dp
    val songRowGap = 8.dp
    val songBarStart = 56.dp
    const val songBaseAlpha = 0.06f
    const val songTintTopAlpha = 0.42f
    const val songTintBottomAlpha = 0.22f
    const val songBarTopAlpha = 0.55f
    const val songBarBottomAlpha = 0.45f
    val songTextPadX = 16.dp
    val songSubGap = 6.dp
    const val songSubAlpha = 0.68f
    val explicitSize = 15.dp
    val explicitCorner = 3.dp
    const val explicitBgAlpha = 0.75f
    val songCountPadEnd = 20.dp
    const val songPlaysLabelAlpha = 0.66f
    const val songEqScrimAlpha = 0.55f
    val songEqBarWidth = 4.dp
    val songEqBarGap = 3.dp
    val songEqBarCorner = 2.dp
    val songEqBar1 = 10.dp
    val songEqBar2 = 18.dp
    val songEqBar3 = 8.dp

    /** Chips (.chips gap 8, .chip height 36, corner 18, padX 16). */
    val chipsTop = 2.dp
    val chipsGap = 8.dp
    val chipHeight = 36.dp
    val chipCorner = 18.dp
    val chipPadX = 16.dp
    const val chipBgAlpha = 0.24f
    const val chipRimAlpha = 0.10f

    /** 3D Records shelf (.stage height 290, margin-top 4; .rec 214 at top 66; .disc 204 at top 12). */
    val stageTop = 4.dp
    val stageHeight = 290.dp
    val sleeveSize = 214.dp
    val sleeveTop = 66.dp
    val sleeveCorner = 6.dp
    val sleeveShadow = 20.dp
    const val sleeveStepNear = 130f
    const val sleeveStepFar = 62f
    const val sleeveRotateDeg = 56f
    const val sleeveScaleStep = 0.06f
    const val sleeveDimStep = 0.25f
    const val sleeveCameraDistance = 18f
    const val sleeveHighlightAlpha = 0.20f
    const val sleeveShadeAlpha = 0.28f
    const val washAlpha = 0.45f
    val discSize = 204.dp
    val discTop = 12.dp
    val discLabelSize = 72.dp
    val discHoleSize = 8.dp
    val vinylGrooveDark = Color(0xFF121214)
    val vinylGrooveLight = Color(0xFF1C1C20)
    val vinylHoleColor = Color(0xFF0B0B0D)
    const val vinylShineAlpha = 0.08f
    val recordInfoTop = 8.dp
    val recordInfoGap = 12.dp
    val recordSubTop = 3.dp
    const val recordSubAlpha = 0.68f

    /** Turned-over record panel (.back2: width 560, top -150, corner 16, row 40, close 44, all 44). */
    val turnedWidth = 560.dp
    val turnedTopOffset = (-150).dp
    val turnedCorner = 16.dp
    val turnedShadow = 24.dp
    val turnedBlur = 24.dp
    const val turnedScrimAlpha = 0.56f
    val turnedPadY = 12.dp
    val turnedHeadStart = 20.dp
    val turnedHeadEnd = 12.dp
    val turnedHeadBottom = 6.dp
    val turnedCloseSize = 44.dp
    const val turnedCloseBgAlpha = 0.12f
    const val turnedSubAlpha = 0.70f
    val turnedRowHeight = 40.dp
    val turnedRowPadX = 20.dp
    val turnedBarInsetX = 12.dp
    val turnedBarInsetY = 4.dp
    val turnedBarCorner = 10.dp
    const val turnedBarAlpha = 0.13f
    val turnedNumWidth = 26.dp
    const val turnedMutedAlpha = 0.60f
    val turnedAllHeight = 44.dp

    /** Lower section: On screen, Fans also like, About. */
    val lowerTop = 40.dp
    val onScreenChipsBottom = 14.dp
    val screenGapX = 20.dp
    val screenGapY = 16.dp
    val videoBigHeight = 484.dp
    val videoBigCorner = 20.dp
    const val videoBigScrimStop = 0.45f
    const val videoBigScrimAlpha = 0.84f
    val videoBigCapStart = 24.dp
    val videoBigCapBottom = 20.dp
    val videoBigPlaySize = 56.dp
    val videoBigPlayEnd = 24.dp
    val videoBigPlayBottom = 22.dp
    val videoBigPlayIcon = 26.dp
    const val videoBigPlayAlpha = 0.90f
    val videoSmallHeight = 180.dp
    val videoSmallCorner = 14.dp
    val videoSmallTitleTop = 10.dp
    val videoLenInset = 8.dp
    val videoLenCorner = 6.dp
    val videoLenPadX = 6.dp
    val videoLenPadY = 2.dp
    const val videoLenBgAlpha = 0.60f
    const val videoSubAlpha = 0.66f

    /** Fans also like & About (.fans gap 24, .fan 150x150 round; .about 3 lines, ft margin-top 10). */
    val fansGap = 24.dp
    val fanSize = 150.dp
    val fanTitleTop = 12.dp
    const val aboutBodyAlpha = 0.72f
    val aboutFooterTop = 10.dp

    /** Sticky bar (.sticky: height 116, .nm left 110 top 40, .roundA right 40 top 32 size 48). */
    val stickyHeight = 116.dp
    const val stickyOpaqueStop = 0.78f
    val stickyNameLeft = 110.dp
    val stickyNameTop = 40.dp
    val stickyPlaySize = 48.dp
    val stickyPlayRight = 40.dp
    val stickyPlayTop = 32.dp
    val bottomClearance = 160.dp

    /** Typography (`08-artist.html`). */
    val heroNameStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(92f),
        lineHeight = mockSp(92f),
        letterSpacing = (-0.0326f).em,
    )
    val heroNameLongStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(60f),
        lineHeight = mockSp(64f),
        letterSpacing = (-0.03f).em,
    )
    val audienceStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(17f),
        letterSpacing = 0.em,
    )
    val actionLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(17f),
        letterSpacing = 0.em,
    )
    val sectionHeadStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(26f),
        letterSpacing = (-0.0231f).em,
    )
    val seeAllStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val songTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
    )
    val songSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val explicitStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(10f),
        letterSpacing = 0.em,
    )
    val songCountStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(18f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val songPlaysLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(11f),
        letterSpacing = 0.em,
    )
    val chipStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val recordTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(22f),
        letterSpacing = (-0.0182f).em,
    )
    val recordSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val turnedTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(18f),
        letterSpacing = 0.em,
    )
    val turnedRowStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val turnedRowNowStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val turnedLenStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val turnedAllStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val videoBigTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(22f),
        letterSpacing = 0.em,
    )
    val videoSmallTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val videoLenStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val aboutBodyStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(16f),
        lineHeight = mockSp(24.8f),
        letterSpacing = 0.em,
    )
    val aboutBoldStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val stickyNameStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(24f),
        letterSpacing = (-0.0208f).em,
    )
}
