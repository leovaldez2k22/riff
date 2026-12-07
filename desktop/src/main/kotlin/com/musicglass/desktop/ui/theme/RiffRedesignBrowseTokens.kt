package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Mood and genre page geometry, colours, and typography
 * (`docs/desktop/redesign-v2/17-mood.html`).
 */
internal object RiffRedesignBrowse {
    /** Default fallback tones matching `17-mood.html` (used only when no tile stripe colour is supplied). */
    val defaultMoodTone = Color(0xFF1F5A63)
    val defaultGenreTone = Color(0xFF6B4F1C)
    val groundBottom = Color(0xFF07080B)
    const val groundMidMix = 0.55f
    const val groundMidStop = 0.45f
    const val groundBottomStop = 0.85f
    const val groundHighlightWhiteMix = 0.12f
    const val groundHighlightCenterX = 0.80f
    const val groundHighlightRadiusFraction = 0.65f

    /** Hero (.hero: height 330, .kind padding-top 92, h1 96/800, p 18, acts margin-top 22). */
    val heroHeight = 330.dp
    val heroNarrowHeight = 290.dp
    val fanBreakpoint = 1120.dp
    val kindPadTop = 92.dp
    const val kindAlpha = 0.72f
    val titleTop = 4.dp
    val heroTitleHeight = 96.dp
    val heroTitleCompactHeight = 66.dp
    val taglineTop = 12.dp
    const val taglineAlpha = 0.82f
    val actsTop = 22.dp
    val actsGap = 12.dp
    val pmixHeight = 52.dp
    val pmixCorner = 26.dp
    val pmixStartPad = 20.dp
    val pmixEndPad = 26.dp
    val pmixGap = 8.dp
    val pmixIcon = 24.dp
    val roundBtnSize = 52.dp
    val roundBtnIcon = 24.dp
    const val roundBtnBgAlpha = 0.14f
    const val roundBtnRimAlpha = 0.10f

    /** Top-right fan of 3 covers (.fan: right 30, top 40, 560x300, cards 230x230, 18 corners). */
    val fanEndPad = 30.dp
    val fanTopPad = 40.dp
    val fanWidth = 560.dp
    val fanHeight = 300.dp
    val fanCardSize = 230.dp
    val fanCardCorner = 18.dp
    val fanCardShadow = 24.dp
    val fanLeftX = 0.dp
    val fanLeftY = 60.dp
    const val fanLeftDeg = -10f
    val fanCenterX = 165.dp
    val fanCenterY = 14.dp
    const val fanCenterDeg = 3f
    val fanRightX = 330.dp
    val fanRightY = 48.dp
    const val fanRightDeg = 14f

    /** Sub-kind pills (.pills: margin-top 6, gap 6; .pill: height 36, 18 corners, padX 16). */
    val pillsTop = 6.dp
    val pillsGap = 6.dp
    val pillHeight = 36.dp
    val pillCorner = 18.dp
    val pillPadX = 16.dp
    const val pillBgAlpha = 0.22f
    const val pillRimAlpha = 0.12f

    /** Shelves (.shelf margin-top 34, .head height 48 margin-bottom 8, .covers gap 16). */
    val shelfTop = 34.dp
    val headHeight = 48.dp
    val headBottom = 8.dp
    const val seeAllAlpha = 0.72f
    val playAllHeight = 40.dp
    val playAllCorner = 20.dp
    val playAllStartPad = 12.dp
    val playAllEndPad = 16.dp
    val playAllGap = 4.dp
    val playAllIcon = 22.dp
    const val playAllBgAlpha = 0.20f
    const val playAllRimAlpha = 0.08f

    /** Cover shelves (230 playlists, 196 albums/artists, 12 corners, 44 hover play circle). */
    val coverGap = 16.dp
    val coverCorner = 12.dp
    val cardLargeSize = 230.dp
    val cardCompactSize = 196.dp
    val cardPlaySize = 44.dp
    val cardPlayInset = 10.dp
    val cardPlayIcon = 22.dp
    val cardTitleTop = 12.dp
    val cardSubTop = 2.dp

    /** Songs 3-column grid (.songs: 3 cols, column-gap 32; .sr: height 64, gap 14, padX 8). */
    const val songsColsWide = 3
    const val songsColsMedium = 2
    const val songsColsNarrow = 1
    val songsMediumBreakpoint = 1240.dp
    val songsNarrowBreakpoint = 780.dp
    val songsColGap = 32.dp
    val songRowHeight = 64.dp
    val songRowGap = 14.dp
    val songRowPadX = 8.dp
    val songRowCorner = 12.dp
    const val songRowHoverAlpha = 0.06f
    val songCoverSize = 48.dp
    val songCoverCorner = 6.dp
    const val songArtistAlpha = 0.64f
    const val songLenAlpha = 0.60f
    val songMoreSize = 36.dp
    val songMoreIcon = 20.dp

    /** Through the decades (.decades: gap 16; .dec: 330x160, 20 corners, scrim). */
    val decadesGap = 16.dp
    val decadeWidth = 330.dp
    val decadeHeight = 160.dp
    val decadeCorner = 20.dp
    const val decadeScrimAlpha = 0.34f
    val decadeLabelLeft = 22.dp
    val decadeLabelTop = 16.dp
    const val decadeLabelAlpha = 0.85f
    val decadeBigLeft = 20.dp
    val decadeBigBottom = 12.dp

    val bottomClearance = 160.dp

    /** Typography (`17-mood.html`). */
    val kindStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(14f),
        letterSpacing = 0.0429f.em,
    )
    val heroTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(96f),
        lineHeight = mockSp(96f),
        letterSpacing = (-0.0365f).em,
    )
    val heroTitleCompactStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(64f),
        lineHeight = mockSp(66f),
        letterSpacing = (-0.032f).em,
    )
    val taglineStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(18f),
        letterSpacing = 0.em,
    )
    val pmixStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(17f),
        letterSpacing = 0.em,
    )
    val pillStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val headStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(24f),
        letterSpacing = (-0.025f).em,
    )
    val seeAllStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val cardTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = (-0.0167f).em,
    )
    val cardSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val songTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val songArtistStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12.5f),
        letterSpacing = 0.em,
    )
    val songLenStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val decadeLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val decadeBigStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(64f),
        lineHeight = mockSp(64f),
        letterSpacing = (-0.0469f).em,
    )
}
