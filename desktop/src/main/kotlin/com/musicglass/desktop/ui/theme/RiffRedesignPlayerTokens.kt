package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Full Player geometry, colours, and typography
 * (`docs/desktop/redesign-v2/10-player.html`, `LOCKED.md` "Full player" & "Wi-Fi sync").
 */
internal object RiffRedesignPlayer {
    /** Split & backdrop (`10-player.html .cover`, `.rh`, `.corner`). */
    const val coverWidthShare = 1000f / 1920f
    const val coverSideFade = 0.32f
    const val coverShadeTopAlpha = 0.25f
    const val coverShadeTopStop = 0.18f
    const val coverShadeBottomStop = 0.80f
    const val coverShadeBottomAlpha = 0.30f
    val wideBreakpoint = 1240.dp
    val tallBreakpoint = 980.dp

    val cornerTop = 34.dp
    val closeLeft = 38.dp
    val miniRight = 40.dp
    val cornerSize = 48.dp
    val cornerIcon = 24.dp
    const val cornerGlassBgAlpha = 0.10f
    const val cornerGlassRimAlpha = 0.16f

    /** Right half & turntable deck (`.rh`, `.deck`, `.vinyl`, `.tag`). */
    val rightEndPad = 40.dp
    val deckTop = 56.dp
    val deckHeight = 440.dp
    val deckTurntableBoxHeight = 525.dp
    val deckTurntableBoxTop = 14.dp
    val deckTurntableBoxOffsetX = 42.dp
    val deckCompactHeight = 250.dp
    val tagHeight = 24.dp
    val tagCorner = 12.dp
    val tagPadX = 10.dp
    const val tagOffBgAlpha = 0.55f
    const val tagOffTextAlpha = 0.85f
    const val tagOffRimAlpha = 0.14f
    val tagOnText = Color(0xFF111111)

    /** Controls column (`.ctl`: width 600, top 548, left 140 in 880 rh). */
    val ctlWidth = 600.dp
    val ctlTop = 548.dp
    val ctlLeftInRh = 140.dp
    val ctlCompactPadX = 24.dp
    val ctlCompactBottom = 20.dp

    const val fmtAlpha = 0.50f
    val infoTop = 14.dp
    val infoGap = 12.dp
    val byTop = 2.dp
    const val byAlpha = 0.60f
    val circSize = 48.dp
    val circIcon = 22.dp
    const val circBgAlpha = 0.20f
    const val circRimAlpha = 0.08f

    val llineTop = 12.dp
    val llineHeight = 30.dp
    val llineGap = 8.dp
    const val llineDimAlpha = 0.40f
    const val llineGoAlpha = 0.45f

    val seekTop = 18.dp
    val seekTrackHeight = 7.dp
    val seekHitHeight = 19.dp
    val seekCorner = 4.dp
    const val seekTrackAlpha = 0.22f
    val timesTop = 4.dp
    const val timesAlpha = 0.55f
    const val qualAlpha = 0.45f
    val qualGap = 6.dp
    val qualIcon = 16.dp

    val transTop = 16.dp
    val transToggleSize = 48.dp
    val transToggleIcon = 26.dp
    const val transToggleOffAlpha = 0.50f
    val transDotSize = 5.dp
    val transDotBottom = 2.dp
    val transSkipIcon = 50.dp
    val transPlayIcon = 66.dp

    val volTop = 16.dp
    val volGap = 12.dp
    val volIcon = 20.dp
    const val volIconAlpha = 0.60f
    val volTrackHeight = 5.dp
    val volTrackCorner = 3.dp
    val volHitHeight = 20.dp
    const val volFillAlpha = 0.85f

    val cellsTop = 18.dp
    val cellsHeight = 58.dp
    val cellsCorner = 14.dp
    val cellsGap = 3.dp
    val cellsIcon = 24.dp
    const val cellsIconAlpha = 0.80f
    const val cellsLabelAlpha = 0.60f
    const val cellsOnBgAlpha = 0.12f

    val peekTop = 20.dp
    val peekHeight = 60.dp
    val peekCorner = 18.dp
    val peekStartPad = 10.dp
    val peekEndPad = 14.dp
    val peekGap = 12.dp
    val peekCoverSize = 40.dp
    val peekCoverCorner = 8.dp
    const val peekEyebrowAlpha = 0.50f
    const val peekArtistAlpha = 0.60f
    const val peekAtAlpha = 0.55f
    val peekChevron = 18.dp

    /** More menu & Playback tools submenu (`10-player.html .menu`, `.menu.sub`). */
    val menuWidth = 300.dp
    val subMenuWidth = 262.dp
    val menuCorner = 28.dp
    val menuShadow = 24.dp
    val menuPadY = 10.dp
    val menuRowHeight = 46.dp
    val menuRowPadX = 22.dp
    val menuRowGap = 14.dp
    val menuIconSize = 20.dp
    val menuChevronSize = 18.dp
    val menuGapFromAnchor = 14.dp
    val subMenuGap = 8.dp
    val menuMinTop = 40.dp
    val menuSurface = Color(0xFF30323A).copy(alpha = 0.72f)
    val menuRim = Color.White.copy(alpha = 0.12f)
    val menuDividerColor = Color.White.copy(alpha = 0.10f)
    val menuDividerPadY = 6.dp
    val menuHoverBg = Color.White.copy(alpha = 0.10f)
    const val menuIconAlpha = 0.80f
    const val menuPlusAlpha = 0.45f
    const val menuValAlpha = 0.55f
    const val menuDimmerAlpha = 0.18f

    /** Lyrics & Queue panel shared header + slim bottom strip (`10-player.html .phead`, `.group`, `.strip`). */
    val panelPadX = 40.dp
    val panelHeadTop = 34.dp
    val panelHeadEndPad = 64.dp
    val panelHeadHeight = 48.dp
    val panelHeadGap = 12.dp
    val groupHeight = 44.dp
    val groupCorner = 22.dp
    val groupPadX = 4.dp
    const val groupBgAlpha = 0.22f
    const val groupRimAlpha = 0.10f
    val chipHeight = 36.dp
    val chipCorner = 18.dp
    val chipStartPad = 9.dp
    val chipEndPad = 12.dp
    val chipGap = 7.dp
    val chipIcon = 18.dp
    const val chipOnBgAlpha = 0.14f
    val sepHeight = 20.dp
    const val sepAlpha = 0.14f
    const val chipDimAlpha = 0.60f

    val panelBodyTop = 104.dp
    val panelBodyBottom = 120.dp
    val panelCompactPadX = 20.dp
    val panelCompactHeadTop = 20.dp
    val panelCompactBodyTop = 76.dp
    val panelCompactBodyBottom = 96.dp
    val lyricsTopPad = 38.dp
    val lyricsLineGap = 27.dp
    const val lyricsPastAlpha = 0.18f
    const val lyricsD1Alpha = 0.42f
    const val lyricsD2Alpha = 0.30f
    const val lyricsD3Alpha = 0.20f
    const val lyricsNowDimAlpha = 0.40f
    const val lyricsFadeTop = 0.12f
    const val lyricsFadeBottom = 0.78f
    val lyricsGlowRadius = 18.dp
    const val lyricsGlowAlpha = 0.22f
    val dotsGap = 16.dp
    val dotSize = 17.dp
    val dotsTopPad = 4.dp
    val dotsBottomPad = 38.dp

    val queueOuterPadX = 32.dp
    const val queueFadeBottom = 0.86f
    val queueCoverShadow = 8.dp
    val queueRowPadY = 6.dp
    val queueRowPadX = 8.dp
    val queueRowCorner = 14.dp
    val queueRowGap = 16.dp
    val queueSlotWidth = 80.dp
    val queueCoverSizes = listOf(80.dp, 70.dp, 62.dp, 54.dp, 48.dp)
    val queueCoverCorner = 10.dp
    val queueAtWidth = 74.dp
    val queueIconSlot = 40.dp
    val queueIconSize = 22.dp
    const val queueRowHoverAlpha = 0.08f
    const val queueSubAlpha = 0.60f
    const val queueInAlpha = 0.42f
    const val queueHandleAlpha = 0.45f
    val queueSecHeight = 48.dp
    val queueSecTop = 16.dp
    val queueSecBottom = 4.dp
    val queueSecSpanGap = 10.dp

    val stripBottom = 28.dp
    val stripHeight = 72.dp
    val stripCorner = 24.dp
    val stripStartPad = 18.dp
    val stripEndPad = 22.dp
    val stripGap = 18.dp
    val stripSkipIcon = 32.dp
    val stripPlayIcon = 40.dp
    val stripSeekGap = 12.dp
    val stripToggleSize = 40.dp
    val stripToggleIcon = 22.dp
    val stripTrackHeight = 5.dp
    val stripHitHeight = 19.dp
    val stripTrackCorner = 3.dp
    val stripOnIcon = 16.dp
    val stripOnGap = 7.dp
    const val stripLocalHintAlpha = 0.70f
    const val stripToggleOffAlpha = 0.70f
    const val stripToggleOnBgAlpha = 0.16f
    val stripCompactBottom = 16.dp
    val stripCompactHeight = 60.dp

    /** Wi-Fi sync player controls (`.where`, `.sheet`, `.slide`, `.orow`). */
    val whereLeft = 104.dp
    val whereHeight = 48.dp
    val whereCorner = 24.dp
    val whereStartPad = 16.dp
    val whereEndPad = 6.dp
    val whereGap = 12.dp
    val whereIcon = 18.dp
    val whereRimWidth = 1.5.dp
    const val whereRimAlpha = 0.50f
    val whereBtnHeight = 36.dp
    val whereBtnCorner = 18.dp
    val whereBtnPadX = 14.dp
    val whereBtnGap = 7.dp
    val whereBtnIcon = 17.dp
    const val whereBtnBgAlpha = 0.18f

    val sheetWidth = 460.dp
    val sheetCorner = 30.dp
    val sheetShadow = 30.dp
    val sheetPad = 18.dp
    val sheetGapFromAnchor = 14.dp
    val sheetLabPadX = 6.dp
    val sheetLabTop = 4.dp
    val sheetLabBottom = 8.dp
    val sheetDividerPadX = 4.dp
    val sheetDividerPadY = 8.dp
    val sheetSurface = Color(0xFF30323A).copy(alpha = 0.84f)
    const val sheetDimmerAlpha = 0.30f
    val sheetSwpHeight = 44.dp
    val sheetSwpPad = 4.dp
    val sheetSwpOuterCorner = 22.dp
    val sheetSwpInnerCorner = 18.dp
    val sheetSwpGap = 8.dp
    val sheetSwpIcon = 20.dp
    const val sheetSwpBgAlpha = 0.30f
    const val sheetSwpOffAlpha = 0.75f
    val sheetSlideTop = 14.dp
    val sheetSlideHeight = 60.dp
    val sheetSlideCorner = 30.dp
    const val sheetSlideStartAlpha = 0.32f
    const val sheetSlideMidAlpha = 0.08f
    const val sheetSlideEndAlpha = 0.06f
    const val sheetSlideRimAlpha = 0.35f
    const val sheetSlideTextAlpha = 0.85f
    const val sheetSlideChevAlpha = 0.45f
    val sheetSlideChevGap = 10.dp
    val sheetKnobSize = 48.dp
    val sheetKnobInset = 6.dp
    val sheetKnobIcon = 22.dp
    val sheetKnobShadow = 10.dp
    val sheetRowHeight = 52.dp
    val sheetRowCorner = 14.dp
    val sheetRowPadX = 10.dp
    val sheetRowGap = 14.dp
    val sheetRowIcon = 22.dp
    const val sheetRowOnBgAlpha = 0.08f

    /** Typography (`10-player.html`). */
    val tagStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
    )
    val fmtStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.015f.em,
        fontFeatureSettings = "tnum",
    )
    val fmtPhoneStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13f),
        letterSpacing = 0.015f.em,
        fontFeatureSettings = "tnum",
    )
    val titleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(30f),
        letterSpacing = (-0.02f).em,
    )
    val artistStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(21f),
        letterSpacing = 0.em,
    )
    val llineStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(22f),
        letterSpacing = 0.em,
    )
    val timeStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val cellLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
    )
    val peekEyebrowStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(12f),
        letterSpacing = 0.05f.em,
    )
    val peekBodyStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val peekAtStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val menuRowStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val menuValStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val menuPlusStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
    )
    val panelTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(26f),
        lineHeight = mockSp(28.6f),
        letterSpacing = (-0.023f).em,
    )
    val panelSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val chipStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    // Owner, 9 December 2026: synced lyrics 20 % smaller than the mockup's 34/40 (compact) and 50/60 sp.
    val lyricLineCompactStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(27.2f),
        lineHeight = mockSp(32f),
        letterSpacing = (-0.024f).em,
    )
    val lyricNowCompactStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(32f),
        lineHeight = mockSp(36.8f),
        letterSpacing = (-0.026f).em,
    )
    val lyricLineStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(40f),
        lineHeight = mockSp(44f),
        letterSpacing = (-0.026f).em,
    )
    val lyricNowStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(48f),
        lineHeight = mockSp(52.8f),
        letterSpacing = (-0.0283f).em,
    )
    val queueTitleLarge = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(18f),
        letterSpacing = (-0.014f).em,
    )
    val queueTitleMed = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(17f),
        letterSpacing = (-0.014f).em,
    )
    val queueTitleSmall = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(16f),
        letterSpacing = (-0.015f).em,
    )
    val queueSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val queueInStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val queueSecStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(22f),
        letterSpacing = (-0.023f).em,
    )
    val stripTimeStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val whereStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val sheetLabStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val sheetSwpStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val sheetSlideStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
}
