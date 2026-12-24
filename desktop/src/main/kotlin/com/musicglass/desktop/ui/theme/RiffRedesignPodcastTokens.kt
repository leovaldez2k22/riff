package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Podcasts & Podcast Show page geometry, colours, and typography
 * (`docs/desktop/redesign-v2/03-podcasts.html`).
 */
internal object RiffRedesignPodcasts {
    /** Ground floor & default colour wash (`03-podcasts.html #ground`). */
    val groundFloor = Color(0xFF0C0C0F)
    val defaultStageTop = Color(0xFF1C4458)
    val defaultStageMid = Color(0xFF173445)
    val defaultShowTop = Color(0xFF5A2A1C)
    val defaultShowMid = Color(0xFF3A2018)
    const val stageMidStop = 0.32f
    const val stageFloorStop = 0.62f
    const val showMidStop = 0.26f
    const val showFloorStop = 0.56f

    /** Genre pills (.pills margin-top 4, gap 8; .pill height 36, corner 18, padX 16). */
    val pillsTop = 4.dp
    val pillsGap = 8.dp
    val pillHeight = 36.dp
    val pillCorner = 18.dp
    val pillPadX = 16.dp
    const val pillRimAlpha = 0.10f
    val buttonSurface = Color.Black.copy(alpha = 0.20f)

    /** 3D Episode Stage (.stage height 450, margin-top 26). */
    val stageTop = 26.dp
    val stageHeight = 450.dp
    val stageCompactHeight = 320.dp
    val wideBreakpoint = 1240.dp
    val frontWidth = 800.dp
    val frontHeight = 450.dp
    val nearWidth = 560.dp
    val nearHeight = 315.dp
    val farWidth = 420.dp
    val farHeight = 236.dp
    const val nearOffsetX = 560f
    const val farOffsetX = 860f
    const val nearRotateDeg = 28f
    const val farRotateDeg = 38f
    const val nearDimAlpha = 0.45f
    const val farDimAlpha = 0.68f
    const val stageCameraDistance = 24f
    val epCorner = 16.dp
    val epShadow = 30.dp
    const val epScrimHeightFraction = 0.60f
    const val epScrimBottomAlpha = 0.82f
    val epPadX = 28.dp
    val epWhoBottom = 98.dp
    val epWhoGap = 10.dp
    val epShowIconSize = 34.dp
    val epShowIconCorner = 10.dp
    val epTitleBottom = 50.dp
    val epMetaBottom = 24.dp
    const val epMetaAlpha = 0.86f
    val epHeardHeight = 4.dp

    /** Film strip (.film: height 88, margin 22 -40 0, #08080A, holes 11, frames 117x66 gap 1.5). */
    val filmTop = 22.dp
    val filmBleedX = 40.dp
    val filmHeight = 88.dp
    val filmBg = Color(0xFF08080A)
    val filmHolesBand = 11.dp
    val filmHoleWidth = 7.dp
    val filmHoleHeight = 5.dp
    val filmHolePitch = 15.dp
    val filmHoleOffsetX = 4.dp
    val filmHoleOffsetY = 3.dp
    const val filmHoleAlpha = 0.22f
    val filmFrameWidth = 117.dp
    val filmFrameHeight = 66.dp
    val filmFrameGap = 1.5.dp
    val filmFrameStartOffset = (-40).dp
    const val filmFrameDimAlpha = 0.20f
    /** Lag audit (11 December 2026): with no chapter frames, the cover drawn this many times, loaded at this size. */
    const val filmFallbackFrames = 18
    const val filmFallbackPixels = 256
    const val filmPastDimAlpha = 0.35f
    val filmChapterWidth = 2.dp
    val filmNeedleWidth = 3.dp
    val filmNeedleGlowWidth = 14.dp
    const val filmNeedleGlowAlpha = 0.35f

    /** Moment + actions (.inside margin-top 18, gap 16; .btn height 44, corner 22). */
    val insideTop = 18.dp
    val insideGap = 16.dp
    val btnHeight = 44.dp
    val btnCorner = 22.dp
    val btnStartPad = 16.dp
    val btnEndPad = 22.dp
    val btnGap = 6.dp
    val btnIcon = 22.dp
    const val watchBtnBgAlpha = 0.12f
    const val watchBtnRimAlpha = 0.14f

    /** Shelves & episode rows (.rows3: 3 cols gap 32; .erow: height 84, gap 14, th 124x70 corner 10). */
    val shelfTop = 34.dp
    val headHeight = 48.dp
    val headBottom = 8.dp
    val rows3ColGap = 32.dp
    val erowHeight = 84.dp
    val erowShowHeight = 96.dp
    val erowGap = 14.dp
    val thumbWidth = 124.dp
    val thumbHeight = 70.dp
    val thumbCorner = 10.dp
    val erowSubTop = 3.dp
    val lenBarTop = 8.dp
    val lenBarHeight = 4.dp
    val lenBarCorner = 2.dp
    const val lenBarTrackAlpha = 0.26f

    /** "How long have you got?" ruler (.ruler-wrap gap 40, num 190, ruler height 104). */
    val rulerGap = 40.dp
    val rulerNumWidth = 190.dp
    val rulerUnitGap = 6.dp
    val rulerHeight = 104.dp
    val rulerTickBottom = 28.dp
    val rulerMinorTick = 12.dp
    val rulerMajorTick = 20.dp
    const val rulerTickAlpha = 0.30f
    val rulerMarkBottom = 52.dp
    val rulerMarkWidth = 5.dp
    val rulerMarkCorner = 3.dp
    val rulerMarkShort = 20.dp
    val rulerMarkTall = 44.dp
    const val rulerMarkOffAlpha = 0.35f
    val rulerFillHeight = 2.dp
    val rulerNeedleWidth = 3.dp
    val rulerNeedleCorner = 2.dp
    val rulerNeedleBottom = 24.dp
    val rulerNeedleTopOverhang = 6.dp
    val rulerFitTop = 18.dp

    /** Shows 3D cover flow (.flow height 300, center 230x230, corner 12, name top 246). */
    val flowHeight = 300.dp
    val flowCenterSize = 230.dp
    val flowStep1Size = 200.dp
    val flowStep2Size = 180.dp
    val flowStep3Size = 160.dp
    val flowStep4Size = 140.dp
    const val flowStep1DimAlpha = 0.25f
    const val flowStep2DimAlpha = 0.45f
    const val flowStep3DimAlpha = 0.60f
    const val flowStep4DimAlpha = 0.70f
    val flowCorner = 12.dp
    val flowShadow = 20.dp
    val flowNameTop = 246.dp
    const val flowStepX = 190f
    const val flowExtraOffsetX = 60f
    const val flowRotateDeg = 38f
    const val flowCameraDistance = 20f
    const val groundTopBlend = 0.35f
    const val groundMidBlend = 0.55f
    const val minLengthShare = 0.08f
    const val finishedHeardThreshold = 0.999f
    const val halfFraction = 0.5f

    /** Wide topic shelf (.wides gap 16, .wide width 380, pic height 214, corner 16). */
    val widesGap = 16.dp
    val wideWidth = 380.dp
    val widePicHeight = 214.dp
    val wideCorner = 16.dp
    val wideLenInset = 10.dp
    val wideLenPadX = 7.dp
    val wideLenPadY = 3.dp
    val wideLenCorner = 6.dp
    const val wideLenBgAlpha = 0.60f
    val wideTitleTop = 12.dp
    val wideSubTop = 3.dp

    /** Find a podcast button (.find: margin-top 34, width 520, height 60, corner 16). */
    val findTop = 34.dp
    val findWidth = 520.dp
    val findHeight = 60.dp
    val findCorner = 16.dp
    val findPadX = 20.dp
    val findGap = 14.dp
    val findIcon = 22.dp
    const val findBgAlpha = 0.06f

    /** Show page (.back top 34, .showhead margin-top 108 gap 28, .cv 220, .showbody margin-top 40 gap 48, .newest 720x405). */
    val showBackTop = 34.dp
    val showBackSize = 48.dp
    val showBackIcon = 24.dp
    const val showBackBgAlpha = 0.36f
    val showHeadTop = 108.dp
    val showHeadGap = 28.dp
    val showCoverSize = 220.dp
    val showCoverCorner = 16.dp
    val showCoverShadow = 20.dp
    val showByTop = 6.dp
    val showAboutTop = 14.dp
    val showAboutMaxWidth = 860.dp
    const val showAboutAlpha = 0.88f
    val showBodyTop = 40.dp
    val showBodyGap = 48.dp
    val noPad = 0.dp
    val newestWidth = 720.dp
    val newestPicHeight = 405.dp
    val newestCorner = 20.dp
    val newestTitleTop = 14.dp
    val newestMetaTop = 4.dp
    val newestActsTop = 16.dp
    val newestActsGap = 10.dp
    val bottomClearance = 160.dp

    /** Typography (`03-podcasts.html`). */
    val pillStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val epWhoStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val epTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(30f),
        letterSpacing = (-0.0267f).em,
    )
    val epMetaStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val insideAtStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val btnStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
    )
    val headStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(24f),
        letterSpacing = (-0.025f).em,
    )
    val erowTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        lineHeight = mockSp(19f),
        letterSpacing = (-0.0133f).em,
    )
    val erowSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val rulerNumStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(72f),
        lineHeight = mockSp(72f),
        letterSpacing = (-0.0278f).em,
        fontFeatureSettings = "tnum",
    )
    val rulerUnitStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(22f),
        letterSpacing = 0.em,
    )
    val rulerLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val flowTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(17f),
        letterSpacing = 0.em,
    )
    val wideLenStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val findStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
    )
    val showTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(52f),
        lineHeight = mockSp(54.6f),
        letterSpacing = (-0.0288f).em,
    )
    val showByStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(17f),
        letterSpacing = 0.em,
    )
    val showAboutStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        lineHeight = mockSp(21f),
        letterSpacing = 0.em,
    )
    val newestTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(24f),
        letterSpacing = (-0.025f).em,
    )
}
