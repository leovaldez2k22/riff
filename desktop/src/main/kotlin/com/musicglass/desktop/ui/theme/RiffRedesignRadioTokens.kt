package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Radio building & room geometry, colours, and typography
 * (`docs/desktop/redesign-v2/04-radio.html`).
 */
internal object RiffRedesignRadio {
    /** Wall & sky palettes (`04-radio.html`, `RadioSky`). */
    val wallDusk = Color(0xFF2A2136)
    val wallNight = Color(0xFF1A1826)
    val wallDay = Color(0xFF2E2938)

    val skyDuskTop = Color(0xFF241F52)
    val skyDuskMid = Color(0xFF8D3F68)
    val skyDuskLow = Color(0xFFE88A5C)
    const val skyMidStop = 0.62f

    val skyNightTop = Color(0xFF0A0F24)
    val skyNightMid = Color(0xFF192244)
    val skyNightLow = Color(0xFF2A2C4A)

    val skyDayTop = Color(0xFF1F4D8C)
    val skyDayMid = Color(0xFF477BB8)
    val skyDayLow = Color(0xFF8CB6DF)

    val sunDusk = Color(0xFFFFD9A0)
    val sunDay = Color(0xFFFFF3C8)
    val moonNight = Color(0xFFF3F1E8)

    /** Sky layout (.sky: height 330; .sun: right 180, top 70, 64x64; .roofs: height 132). */
    val skyHeight = 330.dp
    const val starAlphaDusk = 0.30f
    const val starAlphaNight = 0.55f
    val sunRight = 180.dp
    val sunTop = 70.dp
    val sunSize = 64.dp
    val sunRingExpand = 40.dp
    val sunGlowRadius = 110.dp
    const val sunRingAlpha = 0.12f
    const val sunGlowAlpha = 0.25f

    val wordsTop = 34.dp
    val wordsSubTop = 2.dp
    const val wordsSubAlpha = 0.92f
    val avatarTop = 42.dp
    val chipsTop = 122.dp
    val chipsGap = 8.dp
    val chipHeight = 36.dp
    val chipCorner = 18.dp
    val chipPadX = 16.dp
    const val chipBgAlpha = 0.25f
    const val chipRimAlpha = 0.14f

    val roofsHeight = 132.dp
    const val lampXFraction = 1175f / 1920f
    val lampTop = 202.dp
    val lampSize = 8.dp
    val lampGlowRadius = 14.dp
    val lampColor = Color(0xFFFF4D5E)

    /** Building brick wall (.building). */
    val brickPitch = 16.dp
    const val brickLineAlpha = 0.025f
    const val wallSideShadeAlpha = 0.35f
    const val wallSideShadeStop = 0.12f
    const val wallSideShadeRightStop = 0.88f

    /** Floors (.floor, .fhead). */
    val ledgeHeight = 7.dp
    const val ledgeDarkAlpha = 0.28f
    const val ledgeHighlightAlpha = 0.06f
    val floorPadTop = 26.dp
    val floorPadBottom = 8.dp
    val floorHeadGap = 12.dp
    val floorHeadBottom = 18.dp
    const val floorCountAlpha = 0.70f

    /** Window grid (.windows, .win, .glass2, .sill). */
    val wideBreakpoint = 1240.dp
    val mediumBreakpoint = 860.dp
    const val wideColumns = 8
    const val mediumColumns = 4
    const val narrowColumns = 2
    val windowColGap = 24.dp
    val windowRowGap = 22.dp
    const val windowAspect = 16f / 9f
    val glassTopCorner = 6.dp
    val glassBottomCorner = 2.dp
    val glassBorder = 3.dp
    val frameColor = Color(0xFF120E18)
    val mullionWidth = 3.dp
    val warmGlowColor = Color(0xFFFFBE78)
    const val warmGlowAlpha = 0.16f
    const val playingGlowAlpha = 0.30f
    val glowSpread = 22.dp
    val liveBg = Color(0xFFE0245E)
    val liveInset = 8.dp
    val liveCorner = 4.dp
    val livePadX = 6.dp
    val livePadY = 2.dp
    val sillHeight = 5.dp
    val sillOverhang = 4.dp
    val sillCorner = 1.dp
    val sillColor = Color(0xFF3A3046)
    val sillShadowHeight = 2.dp
    const val sillShadowAlpha = 0.40f
    val winTitleTop = 10.dp
    val winSubTop = 2.dp
    const val winSubAlpha = 0.65f
    val darkBg = Color(0xFF17121D)
    val curtainA = Color(0xFF3B2A3A)
    val curtainB = Color(0xFF33232F)
    val curtainStripe = 10.dp
    const val curtainAlpha = 0.90f
    const val darkTextAlpha = 0.55f

    /** Street-level shop (.shop, .awning, .shopfront). */
    val shopTop = 34.dp
    val shopHeight = 132.dp
    val awningHeight = 24.dp
    val awningCorner = 4.dp
    val awningStripe = 40.dp
    val awningRed = Color(0xFFC2453F)
    val awningCream = Color(0xFFF1E6D6)
    val shopFrontHeight = 108.dp
    val shopGradTop = Color(0xFFFFE3B0)
    val shopGradBottom = Color(0xFFF2B765)
    val shopInk = Color(0xFF3A220C)
    val shopPadX = 28.dp
    val shopGap = 14.dp
    val shopIcon = 26.dp
    val bottomClearance = 160.dp

    /** Radio Room (.room, .ctrl, .lw, .out). */
    const val roomDriftWidthFactor = 1.12f
    /** The tallest live picture Watch asks for; a station without one takes its smallest. */
    const val livePictureHeight = 720
    const val roomShadeTopAlpha = 0.45f
    const val roomShadeTopStop = 0.176f
    const val roomShadeMidStop = 0.45f
    const val roomShadeBottomAlpha = 0.85f
    val roomTopBtnTop = 34.dp
    val roomTopBtnSize = 48.dp
    const val roomTopBtnBgAlpha = 0.45f
    val roomTopBtnIcon = 26.dp

    val roomCtrlWidth = 640.dp
    val roomCtrlBottom = 48.dp
    val roomCtrlRightBias = 70.dp
    val roomCtrlPadX = 24.dp
    val roomNowGap = 8.dp
    val roomNowDot = 8.dp
    val roomNowDotGlow = 10.dp
    const val roomNowAlpha = 0.90f
    val roomTitleTop = 8.dp
    val roomChTop = 6.dp
    val roomRowTop = 26.dp

    val roomBtnSize = 54.dp
    const val roomBtnBgAlpha = 0.17f
    val roomBtnIcon = 26.dp
    val roomPlaySize = 78.dp
    val roomPlayIcon = 38.dp

    val roomLwTop = 22.dp
    val roomLwWidth = 300.dp
    val roomLwHeight = 52.dp
    val roomLwCorner = 26.dp
    val roomLwPad = 4.dp
    val roomLwItemCorner = 22.dp
    const val roomLwBgAlpha = 0.12f
    const val roomLwRimAlpha = 0.14f
    const val roomLwActiveBgAlpha = 0.22f
    val roomLwIcon = 22.dp
    val roomLwGap = 8.dp

    val roomOutTop = 22.dp
    val roomOutGap = 16.dp
    val roomDevHeight = 44.dp
    val roomDevCorner = 22.dp
    val roomDevStartPad = 14.dp
    val roomDevEndPad = 18.dp
    val roomDevGap = 10.dp
    const val roomDevBgAlpha = 0.35f
    const val roomDevRimAlpha = 0.12f
    val roomDevIcon = 22.dp
    val roomVolGap = 12.dp
    val roomVolHitHeight = 32.dp
    val roomVolTrackHeight = 6.dp
    val roomVolTrackCorner = 3.dp
    const val roomVolTrackAlpha = 0.25f
    val roomVolThumbWidth = 40.dp
    val roomVolThumbHeight = 24.dp
    val roomVolThumbCorner = 12.dp
    val roomVolThumbShadow = 8.dp
    const val roomVolThumbAlpha = 0.90f

    /** Typography (`04-radio.html`). */
    val titleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(44f),
        letterSpacing = (-0.0273f).em,
    )
    val subStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val chipStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val floorTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(24f),
        letterSpacing = (-0.0208f).em,
    )
    val floorCountStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val liveStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(11f),
        letterSpacing = 0.027f.em,
    )
    val winTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13f),
        lineHeight = mockSp(16f),
        letterSpacing = 0.em,
    )
    val winSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12f),
        lineHeight = mockSp(15.5f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val winBigTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(17f),
        lineHeight = mockSp(21f),
        letterSpacing = 0.em,
    )
    val winBigSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val shopStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(24f),
        letterSpacing = (-0.015f).em,
    )
    val roomNowStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val roomTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(40f),
        lineHeight = mockSp(44f),
        letterSpacing = (-0.03f).em,
    )
    val roomChStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(17f),
        letterSpacing = 0.em,
    )
    val roomLwStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
    )
    val roomDevStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
}
