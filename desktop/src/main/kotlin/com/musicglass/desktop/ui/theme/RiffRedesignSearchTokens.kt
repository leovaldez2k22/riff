package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Search geometry, colours, and typography (`docs/desktop/redesign-v2/02-search.html`).
 */
internal object RiffRedesignSearch {
    /** 02-search.html .field: 960 wide, 56 high, 28 corners, margin-top 8, padX 20, gap 12. */
    val fieldMaxWidth = 960.dp
    val fieldHeight = 56.dp
    val fieldCorner = 28.dp
    val fieldMarginTop = 8.dp
    val fieldPadX = 20.dp
    val fieldGap = 12.dp
    val fieldIcon = 24.dp
    val fieldClearSize = 32.dp
    val fieldClearIcon = 18.dp
    val fieldCaretWidth = 2.dp
    val fieldCaretHeight = 22.dp
    val fieldCaretGap = 1.dp
    const val fieldPlaceholderAlpha = 0.50f
    const val fieldClearBgAlpha = 0.12f

    /** 02-search.html .pills: margin-top 16, gap 6, height 36, corner 18, padX 16, divider 1x20 marginH 8. */
    val pillsMarginTop = 16.dp
    val pillsGap = 6.dp
    val pillHeight = 36.dp
    val pillCorner = 18.dp
    val pillPadX = 16.dp
    val pillsDividerWidth = 1.dp
    val pillsDividerHeight = 20.dp
    val pillsDividerPadX = 8.dp
    const val pillRimAlpha = 0.10f
    const val pillsDividerAlpha = 0.18f
    const val pillsDimmedAlpha = 0.35f

    /** 02-search.html .split: gap 48; Recent finds 1056 wide (6 × 160 covers), Recent searches rows 52 high. */
    val splitGap = 48.dp
    val splitStackBreakpoint = 1040.dp
    val recentFindsWidth = 1056.dp
    val recentFindsWideBreakpoint = 1480.dp
    val recentFindTile = 160.dp
    val recentFindGap = 16.dp
    const val recentFindMax = 6
    val recentRowHeight = 52.dp
    val recentRowGap = 14.dp
    val recentRowCorner = 12.dp
    val recentRowClockIcon = 22.dp
    val recentRowCloseIcon = 18.dp
    const val recentSearchMax = 5

    /** 02-search.html .see: See all + 2dp gap + 18dp chevron. */
    val seeAllGap = 2.dp
    val seeAllChevron = 18.dp

    /** 02-search.html .moods: 6 cols, 16 gap, 110 high, 20 corners, tilted 74 cover at right -6, top 10, 14°. */
    const val moodsColsWide = 6
    const val moodsColsMedium = 4
    const val moodsColsNarrow = 3
    val moodsWideBreakpoint = 1400.dp
    val moodsMediumBreakpoint = 860.dp
    const val moodsMaxTiles = 12
    val moodGap = 16.dp
    val moodHeight = 110.dp
    val moodCorner = 20.dp
    val moodTitleStart = 18.dp
    val moodTitleBottom = 14.dp
    val moodTitleEndPad = 76.dp
    val moodArtSize = 74.dp
    val moodArtCorner = 10.dp
    val moodArtOffsetX = 6.dp
    val moodArtOffsetY = 10.dp
    const val moodArtAngle = 14f
    val moodArtShadow = 10.dp
    const val moodSheenTopAlpha = 0.10f
    const val moodSheenBottomAlpha = 0.18f
    const val moodArtRimAlpha = 0.28f
    const val moodFallbackSaturation = 0.45f
    const val moodFallbackLightness = 0.28f

    /** 02-search.html New releases: 203dp covers, 16dp gap. */
    val newReleaseTile = 203.dp

    /** 02-search.html .dim & .drop (typing state): scrim black 45%, drop top 176 (14dp below field), 960 wide, 28 corners. */
    const val typingScrimAlpha = 0.45f
    val dropTopOffset = 176.dp
    val dropGapBelowField = 14.dp
    val dropCorner = 28.dp
    val dropPadY = 10.dp
    val dropRowHeight = 48.dp
    val dropRowPadX = 20.dp
    val dropRowGap = 16.dp
    val dropRowIcon = 22.dp
    val dropQuickRowHeight = 64.dp
    val dropQuickCover = 48.dp
    val dropQuickCoverCorner = 8.dp
    val dropDividerPadX = 16.dp
    val dropDividerPadY = 8.dp
    val dropQuickGap = 12.dp
    val dropShadow = 24.dp
    const val dropArrowRotation = 180f
    const val dropMaxQueries = 4
    const val dropMaxResults = 3
    const val dropBgAlpha = 0.72f
    const val dropRimAlpha = 0.10f
    const val dropSelectedAlpha = 0.08f
    const val dropTypedAlpha = 0.75f
    const val dropDividerAlpha = 0.12f
    val dropSurface = Color(0xFF2A2C31)

    /** 02-search.html .best & results: best match 560x470 (corner 24, pad 28, cover 260), Songs beside it. */
    val resultsTopGap = 28.dp
    val bestWidth = 560.dp
    val bestHeight = 470.dp
    val bestCorner = 24.dp
    val bestPad = 28.dp
    val bestCoverSize = 260.dp
    val bestCoverCorner = 14.dp
    val bestCoverShadow = 18.dp
    val bestTitleTop = 20.dp
    val bestSubTop = 4.dp
    val bestActsTop = 20.dp
    val bestActsGap = 10.dp
    val bestPlayHeight = 44.dp
    val bestPlayCorner = 22.dp
    val bestPlayStartPad = 16.dp
    val bestPlayEndPad = 22.dp
    val bestPlayGap = 6.dp
    val bestPlayIcon = 22.dp
    val bestRoundSize = 44.dp
    val bestRoundIcon = 22.dp
    const val bestSheenTopAlpha = 0.08f
    const val bestSheenBottomAlpha = 0.25f
    const val bestSubAlpha = 0.86f
    const val bestRoundFillAlpha = 0.22f
    val bestFallbackColor = Color(0xFF5C3D0F)
    val resultsArtistTile = 180.dp
    val resultsAlbumTile = 203.dp
    val resultsVideoWidth = 330.dp
    val resultsVideoHeight = 186.dp
    const val resultsSongsMax = 6
    const val bestWidthFraction = 0.46f
    val resultsSongMoreSize = 22.dp
    val resultsSongMoreIcon = 22.dp
    val resultsSongTimePadEnd = 8.dp
    val resultsSongGap = 12.dp
    val resultsGridGap = 16.dp

    /** 02-search.html .charts: 3 cols, gap 40, row 64, rank 26, move 30, cover 48 (corner 8 / round), cty pill 34. */
    const val chartsColumns = 3
    val chartsColumnGap = 40.dp
    val chartsHeadingGap = 8.dp
    val chartsHeadingBottom = 4.dp
    val chartsRowHeight = 64.dp
    val chartsRowGap = 14.dp
    val chartsRankWidth = 26.dp
    val chartsMoveWidth = 30.dp
    val chartsCoverSize = 48.dp
    val chartsCoverCorner = 8.dp
    val chartsCountryGap = 16.dp
    val chartsCountryHeight = 34.dp
    val chartsCountryCorner = 17.dp
    val chartsCountryStartPad = 14.dp
    val chartsCountryEndPad = 10.dp
    val chartsCountryIconGap = 6.dp
    val chartsCountryIcon = 16.dp
    const val chartsCountryRimAlpha = 0.12f
    val chartsMoveTriSize = 10.dp
    val chartsMoveGap = 2.dp
    val chartsNewCorner = 6.dp
    val chartsNewPadX = 5.dp
    val chartsNewPadY = 2.dp
    const val chartsSameAlpha = 0.60f
    const val chartsShelfRows = 5

    /** Typography styles matching 02-search.html CSS exactly. */
    val fieldPlaceholderStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(17f),
        letterSpacing = 0.em,
    )
    val fieldQueryStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(17f),
        letterSpacing = 0.em,
    )
    val recentRowStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
    )
    val moodTileTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(20f),
        letterSpacing = mockEm(-0.4f, 20f),
    )
    val dropSuggestionStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(17f),
        letterSpacing = 0.em,
    )
    val bestTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(34f),
        letterSpacing = mockEm(-1.0f, 34f),
    )
    val bestSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val bestPlayStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
    )
    val chartsColTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(17f),
        letterSpacing = 0.em,
    )
    val chartsColSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val chartsRankStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(20f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val chartsMoveStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val chartsNewStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(10f),
        letterSpacing = mockEm(0.4f, 10f),
    )
    val chartsCountryStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
}
