package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Home geometry, colours, and typography (`docs/desktop/redesign-v2/01-home.html`).
 */
internal object RiffRedesignHome {
    /** 01-home.html .greet: margin 4px 0 22px, gap 12px. */
    val greetTop = 4.dp
    val greetBottom = 22.dp
    val greetGap = 12.dp

    /** 01-home.html .moods: height 40, radius 20, gap 4, padding 0 10 0 16, icon 22. */
    val moodsHeight = 40.dp
    val moodsCorner = 20.dp
    val moodsGap = 4.dp
    val moodsStartPad = 16.dp
    val moodsEndPad = 10.dp
    val moodsIcon = 22.dp

    /** 01-home.html .band: flex gap 48px between Speed dial and Mixed for you. */
    val bandGap = 48.dp

    /** 01-home.html .dial / .dial-body / .dial-grid: 444 wide, 3x3 128px tiles, 14px gap, 18px to vertical dots. */
    val dialWidth = 444.dp
    val dialTileSize = 128.dp
    val dialTileGap = 14.dp
    val dialTileCorner = 13.dp
    val dialTileFadeHeight = 52.dp
    const val dialTileFadeMid = 0.45f
    const val dialTileFadeMidAlpha = 0.62f
    const val dialTileFadeBottomAlpha = 0.90f
    val dialTileLabelPadX = 10.dp
    val dialTileLabelBottom = 9.dp
    val dialPinInset = 6.dp
    val dialPinSize = 26.dp
    val dialPinIcon = 15.dp
    const val dialPinFillAlpha = 0.55f
    val dialDotsGap = 8.dp
    val dialDotSize = 7.dp
    const val dialDotOffAlpha = 0.28f
    /** C5: how much wider than a plain dot the dot of the page on show is. */
    const val dialDotStretch = 1.6f
    val dialNavTop = 12.dp
    val dialNavGap = 12.dp
    val dialNavBtnSize = 34.dp
    val dialNavBtnIcon = 18.dp
    const val dialNavDisabledAlpha = 0.35f
    const val dialColumns = 3
    const val dialRows = 3
    const val dialPageSize = dialColumns * dialRows
    const val dialMaxPages = 3

    /** 01-home.html .mix-row / .mix: 3 fan cards, 16px gap, 410px tall, 26px corners. */
    val mixRowGap = 16.dp
    val mixHeight = 410.dp
    /** The narrowest a mix card gets before the row scrolls instead. */
    val mixLeastWidth = 236.dp
    val mixCorner = 26.dp
    const val mixMaxCards = 3
    const val mixSheenTopAlpha = 0.10f
    const val mixSheenBottomAlpha = 0.18f
    val mixFanSize = 156.dp
    val mixFanTop = 58.dp
    val mixFanInset = 16.dp
    const val mixFanAngle = 9f
    val mixFanCorner = 10.dp
    val mixFrontSize = 220.dp
    val mixFrontTop = 30.dp
    val mixGlyph = 96.dp
    val mixFrontShadow = 18.dp
    val mixWordsPadX = 20.dp
    val mixWordsBottom = 18.dp
    val mixWordsGap = 2.dp
    val mixFallbackColours = listOf(
        Color(0xFF6A2A5C),
        Color(0xFF1F4D6A),
        Color(0xFF5A3A1C),
    )

    /** 01-home.html .shelf: 34px between shelves; in mood, .greet's 22px bottom margin collapses with first shelf's 8px top. */
    val shelfGap = 34.dp
    val moodFirstShelfTop = 0.dp
    val picksColumnGap = 24.dp
    /** §7 rule 3: 85% of 1920 column width ((1740 - 3*24)/4 = 417 -> 354 dp) so 4 cols at 1920, 3 at 1200, 2 at 1100, 1 at 636. */
    val picksMinColumnWidth = 354.dp
    const val picksRowsPerColumn = 4
    const val picksMaxColumns = 4

    /** 01-home.html shelf cover sizes: Listen again 203, Forgotten 260, Albums 232, Videos 400x225. */
    val listenAgainTile = 203.dp
    val forgottenTile = 260.dp
    val albumTile = 232.dp
    val videoWidth = 400.dp
    val videoHeight = 225.dp
    val coverGap = 16.dp

    /** 01-home.html .greet h2: 26px, 700, -0.5px. */
    val greetStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(26f),
        letterSpacing = mockEm(-0.5f, 26f),
    )

    /** 01-home.html .tile span: 13px, 600. */
    val dialTileLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )

    /** 01-home.html .mix .words b: 22px, 700, -0.6px. */
    val mixTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(22f),
        letterSpacing = mockEm(-0.6f, 22f),
    )

    /** 01-home.html .mix .words em: 13px, 400. */
    val mixSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
}
