package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Video player (Watch & Theater) tokens (`docs/desktop/redesign-v2/16-video.html`,
 * `LOCKED.md` "Video player", owner decisions G3 & G4).
 */
internal object RiffRedesignVideo {
    /** Colours (`16-video.html`). */
    val sceneBase = Color(0xFF0B0614)
    val sceneSkyTop = Color(0xFF1A0B2E)
    val sceneSkyMid = Color(0xFF2A0D2A)
    val sceneGlowPink = Color(0x55FF5EAC)
    val sceneGlowViolet = Color(0x666B5BFF)
    val sceneGlowAmber = Color(0x55FF9A6B)
    val beamLeft = Color(0xFF8C78FF).copy(alpha = 0.30f)
    val beamCenter = Color(0xFFFF5EAC).copy(alpha = 0.25f)
    val beamRight = Color(0xFFFFA06E).copy(alpha = 0.28f)
    val bulbColor = Color(0xFFFFD9A8)
    val bulbHalo = Color(0x99FFC88C)
    val performerInk = Color(0xFF0A0410)
    val crowdInk = Color(0xFF050208)
    val previewSkyTop = Color(0xFF2B0B36)
    val previewGlow = Color(0x77FF7A5C)
    val sheetSurface = Color(0xFF30323A).copy(alpha = 0.78f)
    val glassPillSurface = Color(0xFF262830).copy(alpha = 0.56f)

    const val switchOffTextAlpha = 0.75f
    const val tlTrackAlpha = 0.18f
    const val tlBufAlpha = 0.28f
    const val tlTickAlpha = 0.70f
    const val iconAlpha = 0.90f
    const val timeAlpha = 0.75f
    const val volTrackAlpha = 0.20f
    const val qualityBgAlpha = 0.12f
    const val infoSubAlpha = 0.72f
    const val actBgAlpha = 0.10f
    const val actRimAlpha = 0.08f
    const val sideBgAlpha = 0.05f
    const val sideRimAlpha = 0.08f
    const val tabsBgAlpha = 0.25f
    const val tabsOnAlpha = 0.14f
    const val tabsOffAlpha = 0.70f
    const val qrNowBgAlpha = 0.08f
    const val qrDurBgAlpha = 0.70f
    const val qrSubAlpha = 0.62f
    const val qrKindAlpha = 0.55f
    const val lyrFutureAlpha = 0.32f
    const val lyrPastAlpha = 0.50f
    const val shadeTopAlpha = 0.60f
    const val shadeBottomAlpha = 0.82f
    const val prevRimAlpha = 0.90f
    const val prevSubAlpha = 0.80f
    const val capBgAlpha = 0.55f
    const val capRestAlpha = 0.45f
    const val thinTrackAlpha = 0.15f
    const val dimmerAlpha = 0.35f
    const val sheetRimAlpha = 0.12f
    const val sheetRowOnAlpha = 0.07f
    const val sheetChipBgAlpha = 0.10f

    /** Top bar (`close`, `sw`, `minib`, `ttl`). */
    val closeLeft = 38.dp
    val topBarY = 34.dp
    val topBtnSize = 48.dp
    val topBtnIcon = 24.dp
    val miniRight = 40.dp
    val switchPad = 4.dp
    val switchOuterCorner = 26.dp
    val switchItemHeight = 40.dp
    val switchItemCorner = 20.dp
    val switchItemPadX = 26.dp
    val theaterTitleLeft = 104.dp
    val theaterTitleTop = 30.dp
    val theaterSubTop = 2.dp

    /** Watch geometry (`16-video.html`). */
    val wideBreakpoint = 1120.dp
    val watchControlsCompactThreshold = 960.dp
    val edge = 40.dp
    val watchTop = 104.dp
    val watchVideoWidth = 1300.dp
    val watchVideoHeight = 731.dp
    val watchVideoCorner = 24.dp
    val watchTlTop = 852.dp
    val watchControlsTop = 868.dp
    val watchControlsLeft = 28.dp
    val watchControlsRight = 580.dp
    val watchInfoTop = 944.dp
    val watchInfoGap = 16.dp
    val watchInfoSubTop = 6.dp
    val watchSideLeft = 1380.dp
    val watchSideCorner = 28.dp
    val watchSidePad = 14.dp
    val watchSideGap = 40.dp

    /** Timeline & transport controls. */
    val tlHeight = 4.dp
    val tlHitHeight = 20.dp
    val tlCorner = 2.dp
    val tlKnobSize = 16.dp
    val tlTickWidth = 3.dp
    val tlTickHeight = 8.dp
    val ctlGap = 6.dp
    val iconBtnSize = 48.dp
    val iconBtnGlyph = 24.dp
    val playBtnSize = 60.dp
    val playBtnGlyph = 28.dp
    val timePadX = 10.dp
    val chapGap = 4.dp
    val chapIcon = 16.dp
    val volMarginStart = 18.dp
    val volGap = 8.dp
    val volBarWidth = 110.dp
    val volBarHeight = 4.dp
    val qualityHeight = 32.dp
    val qualityCorner = 10.dp
    val qualityPadX = 10.dp
    val qualityMarginX = 4.dp

    /** Action pills under video. */
    val actGap = 8.dp
    val actHeight = 44.dp
    val actCorner = 22.dp
    val actPadStart = 12.dp
    val actPadEnd = 16.dp
    val actIcon = 20.dp

    /** Right panel (`Up next` / `Lyrics` / `Related`). */
    val tabsPad = 4.dp
    val tabsGap = 4.dp
    val tabsOuterCorner = 22.dp
    val tabsItemHeight = 36.dp
    val tabsItemCorner = 18.dp
    val fromTop = 16.dp
    val fromBottom = 8.dp
    val fromPadX = 6.dp
    val autoGap = 8.dp
    val autoWidth = 34.dp
    val autoHeight = 20.dp
    val autoCorner = 10.dp
    val autoThumb = 16.dp
    val autoInset = 2.dp
    val qrHeight = 64.dp
    val qrGap = 12.dp
    val qrPadX = 6.dp
    val qrCorner = 12.dp
    val qrPicVideoW = 96.dp
    val qrPicH = 54.dp
    val qrPicCorner = 8.dp
    val qrDurPadX = 4.dp
    val qrDurPadY = 1.dp
    val qrDurCorner = 4.dp
    val qrDurInset = 4.dp
    val lyrTop = 22.dp
    val lyrPadX = 10.dp
    val lyrGap = 18.dp

    /** Theater mode geometry (`16-video-theater`, `clean`, `settings`). */
    val shadeTopHeight = 200.dp
    val shadeBottomHeight = 300.dp
    val theaterTlTop = 968.dp
    val theaterControlsTop = 990.dp
    val previewTop = 780.dp
    val previewWidth = 256.dp
    val previewHeight = 144.dp
    val previewCorner = 14.dp
    val previewRimWidth = 2.dp
    val previewShadow = 16.dp
    val previewTimeTop = 10.dp
    val capBottom = 74.dp
    val capPadY = 10.dp
    val capPadX = 22.dp
    val capCorner = 14.dp
    val thinBarHeight = 3.dp

    /** Theater settings sheet (`.sheet`, `16-video-settings.png`). */
    val sheetRight = 40.dp
    val sheetBottom = 120.dp
    val sheetWidth = 440.dp
    val sheetCorner = 28.dp
    val sheetPadTop = 22.dp
    val sheetPadX = 10.dp
    val sheetPadBottom = 12.dp
    val sheetShadow = 24.dp
    val sheetTitlePadX = 14.dp
    val sheetTitlePadBottom = 6.dp
    val sheetLabPadTop = 12.dp
    val sheetLabPadX = 14.dp
    val sheetLabPadBottom = 6.dp
    val sheetRowHeight = 44.dp
    val sheetRowPadX = 14.dp
    val sheetRowCorner = 12.dp
    val sheetRowNoteStart = 8.dp
    val sheetCheckSize = 20.dp
    val sheetChipsGap = 6.dp
    val sheetChipHeight = 34.dp
    val sheetChipCorner = 17.dp
    val sheetChipPadX = 14.dp

    /** Typography (`16-video.html`, mockSp-compensated for 1.12x RiffTheme). */
    val switchStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(15f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
    )
    val timeStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val chapStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
    )
    val qualityStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(13f),
        lineHeight = mockSp(16f),
        letterSpacing = 0.em,
    )
    val watchTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(30f),
        lineHeight = mockSp(33f),
        letterSpacing = (-0.027).em,
    )
    val watchSubStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(16f),
        lineHeight = mockSp(20f),
        letterSpacing = 0.em,
    )
    val actStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
    )
    val tabStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(14f),
        lineHeight = mockSp(17f),
        letterSpacing = 0.em,
    )
    val fromStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        lineHeight = mockSp(16f),
        letterSpacing = 0.em,
    )
    val qrTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(14.5f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
    )
    val qrSubStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12.5f),
        lineHeight = mockSp(16f),
        letterSpacing = 0.em,
    )
    val qrBadgeStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(11f),
        lineHeight = mockSp(13f),
        letterSpacing = 0.027.em,
    )
    val lyrLineStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(24f),
        lineHeight = mockSp(30f),
        letterSpacing = (-0.017).em,
    )
    val lyrCurStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(28f),
        lineHeight = mockSp(35f),
        letterSpacing = (-0.014).em,
    )
    val lyrFootStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12f),
        lineHeight = mockSp(15f),
        letterSpacing = 0.em,
    )
    val theaterTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(22f),
        lineHeight = mockSp(26f),
        letterSpacing = (-0.018).em,
    )
    val theaterSubStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        lineHeight = mockSp(19f),
        letterSpacing = 0.em,
    )
    val previewTimeStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(15f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val previewChapStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        lineHeight = mockSp(16f),
        letterSpacing = 0.em,
    )
    val captionStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(30f),
        lineHeight = mockSp(36f),
        letterSpacing = (-0.013).em,
    )
    val sheetTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(20f),
        lineHeight = mockSp(24f),
        letterSpacing = 0.em,
    )
    val sheetLabStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13f),
        lineHeight = mockSp(16f),
        letterSpacing = 0.em,
    )
    val sheetRowStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
    )
    val sheetChipStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        lineHeight = mockSp(17f),
        letterSpacing = 0.em,
    )
}
