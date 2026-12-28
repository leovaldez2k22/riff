package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Encore tokens (`docs/desktop/redesign-v2/12-encore.html`, `LOCKED.md` "Encore").
 * Scaled ~1.3x from the phone's 0.46.0 Encore with wide-window side-by-side layout.
 */
internal object RiffRedesignEncore {
    /** Colours (`12-encore.html`). */
    val defaultTone = Color(0xFF3A2812)
    val ringPink = Color(0xFFFF5FA2)
    val ringAmber = Color(0xFFFFB86B)
    val ringInnerBorder = Color(0xFF17171B)
    val positiveGreen = Color(0xFF8FF0B4)
    val skyTop = Color(0xFF34449C)
    val skyMid = Color(0xFF1B2463)
    val skyBottom = Color(0xFF131A45)
    val factSurface = Color(0xFF1D1D22)
    val factRepeatTop = Color(0xFF3A2A52)
    val factNightTop = Color(0xFF0F2A3A)
    val factSessionTop = Color(0xFF3A2412)
    val moonCream = Color(0xFFF4ECD0)
    val coinGoldLight = Color(0xFFFFF1B8)
    val coinGoldMid = Color(0xFFE3B04A)
    val coinGoldDark = Color(0xFFA87418)
    val coinGoldInk = Color(0xFF5A3A06)
    val coinSilverLight = Color(0xFFFFFFFF)
    val coinSilverMid = Color(0xFFC8CCD6)
    val coinSilverDark = Color(0xFF868B97)
    val coinSilverInk = Color(0xFF3A3D46)
    val coinCopperLight = Color(0xFFFFD2B4)
    val coinCopperMid = Color(0xFFC9784A)
    val coinCopperDark = Color(0xFF8A4422)
    val coinCopperInk = Color(0xFF4A1F0B)
    val darkButtonText = Color(0xFF111111)

    const val toneLightAlpha = 0.15f
    const val toneTopShadeAlpha = 0.04f
    const val toneBottomShadeAlpha = 0.42f
    const val subAlpha = 0.72f
    const val bodyAlpha = 0.88f
    const val darkChipAlpha = 0.25f
    const val segOnAlpha = 0.20f
    const val arrowAlpha = 0.80f
    const val arrowOffAlpha = 0.28f
    const val goalTrackAlpha = 0.30f
    const val goalSubAlpha = 0.70f
    const val floorAlpha = 0.42f
    const val coverRimAlpha = 0.12f
    const val hintAlpha = 0.60f
    const val panelBgAlpha = 0.18f
    const val panelRimAlpha = 0.08f
    const val dayDimAlpha = 0.50f
    const val barOffAlpha = 0.30f
    const val clockOffAlpha = 0.32f
    const val clockTickAlpha = 0.60f
    const val factSmallAlpha = 0.65f
    const val posterNumAlpha = 0.20f
    const val calCellBgAlpha = 0.20f
    const val calEmptyTextAlpha = 0.35f
    const val coinRimAlpha = 0.18f
    const val coinNextRimAlpha = 0.14f
    const val coinFillTopAlpha = 0.50f
    const val coinFillBottomAlpha = 0.25f
    const val shadeAlpha = 0.62f
    const val closeupByAlpha = 0.75f
    const val closeupGlassBtnAlpha = 0.14f
    const val closeDimmerZIndex = 5.5f
    const val closeOverlayZIndex = 7f
    const val starAlpha = 0.70f

    /** Head & Heap geometry (`.headcol`, `.heap`). */
    val headTop = 34.dp
    val headWidth = 600.dp
    val wideBreakpoint = 1120.dp
    val r1Gap = 14.dp
    val r1SubTop = 4.dp
    val ringSize = 72.dp
    val ringPad = 4.dp
    val ringInnerSize = 64.dp
    val ringInnerBorderWidth = 4.dp
    val gearBtnSize = 58.dp
    val gearIconSize = 26.dp
    val segTop = 26.dp
    val segHeight = 60.dp
    val segCorner = 30.dp
    val numTop = 22.dp
    val arrowSize = 58.dp
    val arrowIconSize = 30.dp
    val kindsTop = 14.dp
    val kindsGap = 10.dp
    val kindHeight = 50.dp
    val kindCorner = 25.dp
    val kindPadX = 22.dp
    val changeTop = 18.dp
    val goalTop = 16.dp
    val goalMarginX = 80.dp
    val goalHeight = 10.dp
    val goalCorner = 5.dp
    val goalWordsTop = 8.dp

    val heapHeight = 940.dp
    val heapCoverCorner = 9.dp
    val heapCoverShadow = 14.dp
    val heapHintTop = 18.dp
    val bandTopSpacer = 34.dp
    val factsSectionTop = 40.dp
    val bandGap = 24.dp
    val panelCorner = 36.dp
    val panelPad = 34.dp
    val sectionSubTop = 8.dp

    /** Biggest day & Clock (`.days`, `.scr`, `.clk`). */
    val daysTop = 30.dp
    val daysHeight = 470.dp
    val daysGap = 18.dp
    val dayPeakCover = 390.dp
    val daySideCover = 270.dp
    val dayCoverCorner = 26.dp
    val dayCoverShadow = 18.dp
    val dayNameTop = 14.dp
    val weekBarsTop = 22.dp
    val weekBarsHeight = 150.dp
    val weekBarsGap = 6.dp
    /** A month has a bar for each day, closer together. */
    val monthBarsGap = 3.dp
    const val fewBars = 14
    val weekBarCorner = 6.dp
    /** One or two months of listening are bars too, not a wall across the panel. */
    val weekBarMaxWidth = 88.dp
    val clockSize = 640.dp
    val clockTop = 8.dp

    /** Facts (`.facts`, `.fact`, `.stage`). */
    val factsTop = 26.dp
    val factCorner = 38.dp
    val factShadow = 20.dp
    val factStageHeight = 440.dp
    val factWordsPadTop = 28.dp
    val factWordsPadX = 34.dp
    val factWordsPadBottom = 34.dp
    val factSmallTop = 8.dp
    val stageItemCorner = 12.dp
    val stageItemShadow = 14.dp
    val moonSize = 54.dp
    val moonRight = 46.dp
    val moonTop = 34.dp
    val starSize = 3.dp
    val nightCoverSize = 220.dp
    val nightCoverTop = 150.dp
    val sessionCoverSize = 120.dp

    /** Top albums & Calendar (`.poster`, `.trow`, `.cal`). */
    val sortChipHeight = 46.dp
    val sortChipCorner = 23.dp
    val sortChipPadX = 18.dp
    val posterTop = 26.dp
    val posterHeight = 330.dp
    val posterGap = 10.dp
    val posterSizes = listOf(230.dp, 190.dp, 170.dp)
    val posterCoverLeft = 58.dp
    val posterCoverCorner = 14.dp
    val posterNumLeft = (-8).dp
    val posterNumBottom = 62.dp
    val posterTitleTop = 14.dp
    val topRowsTop = 18.dp
    val topRowHeight = 82.dp
    val topRowGap = 16.dp
    val topRankWidth = 40.dp
    val topRowCover = 60.dp
    val topRowCoverCorner = 10.dp
    val seeAllTop = 10.dp
    val seeAllHeight = 50.dp
    val seeAllCorner = 25.dp
    val seeAllPadX = 22.dp

    val monthNameTop = 20.dp
    val weekHeadTop = 22.dp
    val calTop = 10.dp
    val calGap = 8.dp
    val calCellCorner = 14.dp
    val calCoverCorner = 10.dp
    val calSelectedRim = 3.dp

    /** Memories, Coins, Fan & Playback (`.old`, `.coins`, `.fan`). */
    val oldTop = 16.dp
    val oldGap = 20.dp
    val oldSizes = listOf(150.dp, 170.dp, 210.dp, 170.dp, 150.dp)
    val oldCorner = 16.dp
    val oldTitleTop = 12.dp
    val coinsTop = 30.dp
    val coinsGap = 26.dp
    val coinSize = 170.dp
    val coinRimWidth = 7.dp
    val coinNextRimWidth = 3.dp
    val coinLabelTop = 4.dp
    val coinWordsTop = 14.dp
    val fanTop = 10.dp
    val fanHeight = 300.dp
    val fanCoverSize = 180.dp
    val fanCoverTop = 40.dp
    val fanCoverCorner = 16.dp
    val whiteBtnHeight = 64.dp
    val whiteBtnCorner = 32.dp
    val whiteBtnIcon = 26.dp
    val whiteBtnGap = 10.dp
    val glassBtnHeight = 56.dp
    val glassBtnCorner = 28.dp
    val endBtnGap = 12.dp

    /** Up close overlay (`.closeup`). */
    val closeupTop = 110.dp
    val closeupWidth = 440.dp
    val closeupCover = 380.dp
    val closeupSmallestCover = 160.dp
    /** Name, numbers and buttons under the cover. */
    val closeupBelowCover = 256.dp
    val closeupCoverCorner = 22.dp
    val closeupCoverShadow = 30.dp
    val closeupTitleTop = 24.dp
    val closeupByTop = 2.dp
    val closeupNumsTop = 24.dp
    val closeupNumsGap = 34.dp
    val closeupActsTop = 26.dp
    val closeupActsGap = 10.dp

    /** Typography (`12-encore.html`, mockSp-compensated for 1.12x RiffTheme). */
    val heroTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(56f),
        lineHeight = mockSp(59f),
        letterSpacing = (-0.032).em,
    )
    val heroSubStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(18f),
        lineHeight = mockSp(23f),
        letterSpacing = 0.em,
    )
    val segStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(19f),
        lineHeight = mockSp(23f),
        letterSpacing = 0.em,
    )
    val periodLabelStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(20f),
        lineHeight = mockSp(25f),
        letterSpacing = 0.em,
    )
    val bigNumStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(108f),
        lineHeight = mockSp(92f),
        letterSpacing = (-0.042).em,
        fontFeatureSettings = "tnum",
    )
    val bigUnitSize = mockSp(50f)
    val kindChipStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(17f),
        lineHeight = mockSp(21f),
        letterSpacing = 0.em,
    )
    val changeStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(18f),
        lineHeight = mockSp(23f),
        letterSpacing = 0.em,
    )
    val goalWordsStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        lineHeight = mockSp(19f),
        letterSpacing = 0.em,
    )
    val hintStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
    )
    val sectionTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(42f),
        lineHeight = mockSp(44.5f),
        letterSpacing = (-0.038).em,
    )
    val sectionSubStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(18f),
        lineHeight = mockSp(23f),
        letterSpacing = 0.em,
    )
    val dayTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(20f),
        lineHeight = mockSp(24f),
        letterSpacing = 0.em,
    )
    val daySubStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        lineHeight = mockSp(19f),
        letterSpacing = 0.em,
    )
    val barDayStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        lineHeight = mockSp(16f),
        letterSpacing = 0.em,
    )
    val clockTickStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13f),
        lineHeight = mockSp(16f),
        letterSpacing = 0.em,
    )
    val factWordsStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(28f),
        lineHeight = mockSp(33.6f),
        letterSpacing = (-0.018).em,
    )
    val factSmallStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(15f),
        lineHeight = mockSp(20f),
        letterSpacing = 0.em,
    )
    val sortChipStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(16f),
        lineHeight = mockSp(20f),
        letterSpacing = 0.em,
    )
    val posterNumStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(240f),
        lineHeight = mockSp(192f),
        letterSpacing = (-0.058).em,
    )
    val posterTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(18f),
        lineHeight = mockSp(22f),
        letterSpacing = 0.em,
    )
    val topRankStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(22f),
        lineHeight = mockSp(26f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val topRowTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(18f),
        lineHeight = mockSp(22f),
        letterSpacing = 0.em,
    )
    val topRowTimeStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(16f),
        lineHeight = mockSp(20f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val newBadgeStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        lineHeight = mockSp(16f),
        letterSpacing = 0.em,
    )
    val monthNameStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(22f),
        lineHeight = mockSp(26f),
        letterSpacing = 0.em,
    )
    val calDayStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
    )
    val oldTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(17f),
        lineHeight = mockSp(21f),
        letterSpacing = 0.em,
    )
    val oldSubStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
    )
    val coinNumStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(44f),
        lineHeight = mockSp(44f),
        letterSpacing = (-0.034).em,
        fontFeatureSettings = "tnum",
    )
    val coinUnitStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(15f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
    )
    val whiteBtnStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(20f),
        lineHeight = mockSp(24f),
        letterSpacing = 0.em,
    )
    val glassBtnStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(17f),
        lineHeight = mockSp(21f),
        letterSpacing = 0.em,
    )
    val closeupTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(34f),
        lineHeight = mockSp(40f),
        letterSpacing = (-0.029).em,
    )
    val closeupByStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(19f),
        lineHeight = mockSp(24f),
        letterSpacing = 0.em,
    )
    val closeupStatStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(30f),
        lineHeight = mockSp(35f),
        letterSpacing = (-0.033).em,
        fontFeatureSettings = "tnum",
    )
}
