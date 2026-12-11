package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Settings geometry, colours, and typography (`docs/desktop/redesign-v2/09-settings.html`,
 * `LOCKED.md` "Settings").
 */
internal object RiffRedesignSettings {
    /**
     * Owner, 11 December 2026 (the boost slider ran back after a drag): a held slider sends its value at most this
     * often, and once more when let go; each send changes the sound and writes the settings.
     */
    const val sliderSendEveryMs = 120L
    /** How near a saved value must come to the one last sent before the slider takes it again (one boost step is 0.005). */
    const val sliderSavedSlack = 0.004f
    /** Section colours (`09-settings.html :root`). */
    val lavender = Color(0xFFAFA9EC)
    val mint = Color(0xFF5DCAA5)
    val sky = Color(0xFF85B7EB)
    val coral = Color(0xFFF0997B)
    val stone = Color(0xFFD3D1C7)
    val dialCore = Color(0xFF15161C)
    val fadeTopColor = Color(0xFF140A1E).copy(alpha = 0.95f)

    /** Two-column geometry (`lcol: left 140 width 600`, `rcol: left 800 right 40` -> 60 dp gap). */
    val leftColWidth = 600.dp
    val colGap = 60.dp
    val wideBreakpoint = 1120.dp
    val bentoGap = 10.dp
    val tileCorner = 22.dp
    val tilePad = 18.dp
    val tileTogglePadX = 16.dp
    val tileTogglePadY = 14.dp
    val tileToggleMinHeight = 76.dp
    const val tileBgAlpha = 0.055f
    const val tileRimAlpha = 0.12f
    const val tileLitRimAlpha = 0.55f
    const val tileLitGradTopAlpha = 0.16f
    const val tileLitGradBotAlpha = 0.06f
    val tileLitRimWidth = 1.5.dp
    const val tileDimAlpha = 0.32f
    const val tilePressScale = 0.97f
    const val iconPopUpScale = 1.32f
    const val iconPopDownScale = 0.76f
    const val iconPopUpTilt = -18f
    const val iconPopDownTilt = 12f
    const val iconSwapShrink = 0.5f
    const val iconSwapMinScale = 0.3f
    const val iconSwapTurn = 40f
    val bentoEnterRise = 14.dp
    const val bentoEnterScaleMin = 0.96f
    const val bentoEnterScaleSpan = 0.04f
    val glassSampleHeight = 96.dp
    val glassSamplePillHeight = 46.dp
    val glassSampleStripeWidth = 28.dp
    const val glassSamplePinkAlpha = 0.55f
    const val glassSampleLavenderAlpha = 0.45f
    const val glassSampleBadgeAlpha = 0.28f
    val blendBeatTickHeight = 8.dp
    const val blendOffAlpha = 0.35f
    const val blendBeatTickAlpha = 0.50f
    const val lyricsPreviewBlurAlpha = 0.22f
    const val lyricsPreviewOtherAlpha = 0.42f
    val lyricsPreviewDotSize = 7.dp
    const val lyricsPreviewDotAlpha = 0.65f

    /** Badges, chevrons, switches, sliders. */
    val badgeSize = 40.dp
    val badgeIcon = 21.dp
    const val badgeTintAlpha = 0.20f
    const val badgeOnAlpha = 0.18f
    const val badgeOffAlpha = 0.08f
    val chevSize = 20.dp

    val switchWidth = 52.dp
    val switchHeight = 30.dp
    val switchCorner = 15.dp
    val switchThumb = 24.dp
    val switchInset = 3.dp
    const val switchOffBgAlpha = 0.16f
    val switchOffThumb = Color(0xFFD8D8DE)

    /** Left column details (`.acct`, `.hd`, `.quick`, `.find`, `.moods`, `.secs`, `.build`). */
    val titleTop = 34.dp
    val titleHeight = 64.dp
    val acctTop = 18.dp
    val acctGap = 14.dp
    val acctAvatar = 52.dp
    val hdTop = 22.dp
    val hdBottom = 10.dp
    val hdPadX = 4.dp
    val quickHeight = 92.dp
    val quickGap = 8.dp
    val quickIcon = 26.dp
    val findTop = 12.dp
    val findHeight = 52.dp
    val findCorner = 26.dp
    val findPadX = 18.dp
    val findGap = 10.dp
    val findIcon = 20.dp
    val findClearIcon = 18.dp
    const val findTypedRimAlpha = 0.30f
    val moodsTop = 12.dp
    const val moodsRimAlpha = 0.70f
    const val moodsGradTopAlpha = 0.12f
    const val moodsGradBotAlpha = 0.04f
    val secsTop = 10.dp
    val secMinHeight = 84.dp
    val secPadStart = 16.dp
    val secPadEnd = 14.dp
    val secPadY = 14.dp
    val secGap = 12.dp
    const val secOnBgAlpha = 0.13f
    const val secOnRimAlpha = 0.35f
    val buildTop = 18.dp

    /** Right column headers & large visual tiles (`.sh`, `.dial`, `.eqmini`, `.slider`, `.seg`, `.wave`). */
    val fadeTopHeight = 90.dp
    val secHeadHeight = 56.dp
    val secHeadFirstTop = 34.dp
    val scrollTargetTop = 68.dp
    val secHeadTop = 26.dp
    val secHeadBottom = 10.dp
    val secHeadGap = 12.dp
    val rightBottomPad = 200.dp

    val dialSize = 150.dp
    val dialTop = 14.dp
    val dialBottom = 4.dp
    val dialRingWidth = 16.dp
    val dialSubBottom = 38.dp
    const val dialTrackAlpha = 0.10f

    val eqHeight = 50.dp
    val eqTop = 12.dp
    val eqGap = 6.dp
    val eqCorner = 4.dp
    const val eqBotAlpha = 0.35f

    val sliderTop = 12.dp
    val sliderHeight = 34.dp
    val sliderCorner = 17.dp
    val sliderTickPadX = 16.dp
    const val sliderTrackAlpha = 0.10f
    const val sliderFillStartAlpha = 0.65f
    const val sliderTickAlpha = 0.55f

    val segTop = 16.dp
    val segPad = 4.dp
    val segGap = 4.dp
    val segOuterCorner = 22.dp
    val segInnerCorner = 18.dp
    val segItemHeight = 40.dp
    const val segBgAlpha = 0.25f
    const val segOnBgAlpha = 0.16f
    const val segOnRimAlpha = 0.14f

    val waveHeight = 56.dp
    val waveTop = 12.dp
    val waveStroke = 2.5.dp
    val waveBoxCorner = 10.dp
    const val waveEndAlpha = 0.55f
    const val waveBoxAlpha = 0.12f
    const val markBgAlpha = 0.30f
    val helpTop = 3.dp

    /** Typography (`09-settings.html`). */
    val pageTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(44f),
        letterSpacing = (-0.032f).em,
    )
    val tileTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(16f),
        letterSpacing = (-0.0125f).em,
    )
    val tileHelpStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        lineHeight = mockSp(17.5f),
        letterSpacing = 0.em,
    )
    val eyebrowStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(13f),
        letterSpacing = 0.046f.em,
    )
    val quickLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val findStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val buildStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
    )
    val sectionHeadingStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(28f),
        letterSpacing = (-0.025f).em,
    )
    val valueStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(17f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val dialValueStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(32f),
        letterSpacing = (-0.031f).em,
        fontFeatureSettings = "tnum",
    )
    val dialLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
    )
    val tickStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(11f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val segLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
}
