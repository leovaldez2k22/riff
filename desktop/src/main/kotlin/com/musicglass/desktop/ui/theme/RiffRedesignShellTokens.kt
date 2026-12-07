package com.musicglass.desktop

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 shell and shared building-block geometry, colour alphas, and typography.
 * Every number comes from `docs/desktop/redesign-v2/shell.css` and the referenced locked mockups.
 */
internal object RiffRedesignShell {
    /** shell.css :root --edge: 40px right page margin. */
    val edge = 40.dp
    /** shell.css :root --content-left: 140px left content origin at 1920x1080. */
    val contentLeft = 140.dp
    /** IMPLEMENTATION-PLAN §7.8: content left origin below 900 dp window width. */
    val narrowContentLeft = 124.dp
    /** IMPLEMENTATION-PLAN G2: transparent top caption strip height holding only the 3 Windows buttons. */
    val titleBarHeight = 32.dp

    /** shell.css .rail: left 24, width 76, corners 38, padding 4, gap 2, lifted 42 above window middle. */
    val railLeft = 24.dp
    val railWidth = 76.dp
    val railCorner = 38.dp
    val railPadding = 4.dp
    val railTabGap = 2.dp
    val railLift = 42.dp
    val railTabHeight = 68.dp
    val railTabCorner = 34.dp
    val railTabIcon = 24.dp
    val railTabIconGap = 4.dp
    /** Total fixed rail height for 4 tabs: 4 + 4*68 + 3*2 + 4 = 286 dp. */
    val railHeight = railPadding * 2 + railTabHeight * 4 + railTabGap * 3
    const val railZIndex = 5f
    const val playerBarZIndex = 6f
    const val pageEdgeFadeZIndex = 2f
    const val alphaMinVisible = 0.001f
    const val railTabInactiveAlpha = 0.78f
    /** shell.css .tab.on: active lens white 14% fill with 1px top highlight white 18%. */
    const val railTabActiveFillAlpha = 0.14f
    const val railTabActiveTopHighlightAlpha = 0.18f

    /** shell.css .searchbtn: 76px round glass button at left 24, top at window middle + 118, 26px icon. */
    val searchButtonSize = 76.dp
    val searchButtonOffsetFromCenter = 118.dp
    val searchButtonIcon = 26.dp
    const val searchButtonActiveFillAlpha = 0.20f
    /** IMPLEMENTATION-PLAN §7.7: below 640 dp height, Search moves to 8 dp below the rail. */
    val searchButtonCompactThreshold = 640.dp
    val searchButtonCompactGap = 8.dp

    /** shell.css .glass: rgba(38,40,48,.42), rim white 10%, top highlight white 16%. */
    const val glassTintAlpha = 0.42f
    const val glassRimAlpha = 0.10f
    const val glassTopHighlightAlpha = 0.16f

    /** shell.css .top / .title / .avatar: top margin 34, row height 64, 48px avatar with 1px white 14% rim. */
    val topRowMarginTop = 34.dp
    val topRowHeight = 64.dp
    val avatarSize = 48.dp
    const val avatarRimAlpha = 0.14f

    /** 13-downloads.html / 06-album.html .back: 48px round glass back button at (38, 34), 24px icon. */
    val backLeft = 38.dp
    val backTop = 34.dp
    val backSize = 48.dp
    val backIcon = 24.dp

    /** 01-home.html .fade-top & shell.css .fade-bottom: 96px top fade (72% black) and 150px bottom fade (62% black). */
    val fadeTopHeight = 96.dp
    const val fadeTopAlpha = 0.72f
    val fadeBottomHeight = 150.dp
    const val fadeBottomAlpha = 0.62f

    /** IMPLEMENTATION-PLAN §6 Page bottom: RiffPlayerBar.clearance + 24 dp clear space below last row. */
    val pageBottomClearance = RiffPlayerBar.clearance + 24.dp

    /** shell.css #ground::before: top-down wash (74% -> 42% at 18% -> clear at 53%) and three radial glows. */
    const val glowTopAlpha = 0.74f
    const val glowMiddleAlpha = 0.42f
    const val glowMiddleStop = 0.18f
    const val glowVerticalEnd = 0.53f
    const val glowAccentAlpha = 0.62f
    const val glowRightAlpha = 0.58f
    const val glowVeilAlpha = 0.36f
    const val glowAccentRadiusFactor = 0.36f
    const val glowRightRadiusFactor = 0.36f
    const val glowVeilRadiusFactor = 0.31f

    /** shell.css .shelf / .head: 34px between shelves, 48px heading row, 8px below heading. */
    val shelfGap = 34.dp
    val shelfHeadHeight = 48.dp
    val shelfHeadBottom = 8.dp

    /** shell.css .playall / .pillbtn: 40px high, 20px corners, 12/16px horizontal padding, 4px gap, 22px icon. */
    val pillButtonHeight = 40.dp
    val pillButtonCorner = 20.dp
    val pillButtonStartPad = 12.dp
    val pillButtonEndPad = 16.dp
    val pillButtonPlainPad = 18.dp
    val pillButtonGap = 4.dp
    val pillButtonIcon = 22.dp
    const val pillRimAlpha = 0.08f

    /** 06-album.html / shell.css .circ / .round: 48px round icon button (and 56px collection variant). */
    val roundIconSize = 48.dp
    val roundIconGlyph = 22.dp
    val collectionRoundSize = 56.dp
    val collectionRoundGlyph = 24.dp
    const val collectionRoundFillAlpha = 0.14f

    /** 05-library.html .pills / .pill: 40px high, 20px corners, 8px gap, 18px horizontal pad. */
    val kindPillHeight = 40.dp
    val kindPillCorner = 20.dp
    val kindPillGap = 8.dp
    val kindPillPadX = 18.dp
    val kindPillCountGap = 6.dp
    const val kindPillSelectedCountAlpha = 0.50f
    /** 13-downloads.html / 14-this-pc.html compact .pill: 36px high, 18px corners, 6px gap, 16px pad. */
    val compactPillHeight = 36.dp
    val compactPillCorner = 18.dp
    val compactPillGap = 6.dp
    val compactPillPadX = 16.dp

    /** 06-album.html / 07-playlist.html .sort: 36px high, 10px corners, white 14% fill, 16px icon. */
    val sortChipHeight = 36.dp
    val sortChipCorner = 10.dp
    val sortChipStartPad = 10.dp
    val sortChipEndPad = 14.dp
    val sortChipGap = 6.dp
    val sortChipIcon = 16.dp
    const val sortChipFillAlpha = 0.14f

    /** 06-album.html / 07-playlist.html .menu: grey pop-out glass, 28px corners, 300px wide, 48px rows, 20px icons. */
    val popOutWidth = 300.dp
    val popOutCorner = 28.dp
    val popOutVerticalPad = 10.dp
    val popOutRowHeight = 48.dp
    val popOutRowPadX = 22.dp
    val popOutRowGap = 14.dp
    val popOutIcon = 20.dp
    val popOutDividerMargin = 6.dp
    const val popOutTintAlpha = 0.72f
    const val popOutRimAlpha = 0.12f
    const val popOutIconAlpha = 0.80f
    const val popOutDividerAlpha = 0.10f
    const val popOutDisabledAlpha = 0.70f

    /** shell.css .song & 07-playlist.html .pr & 14-this-pc.html .trow: 60/64px rows, 48/44px cover. */
    val songRowHeight = 60.dp
    val playlistRowHeight = 64.dp
    val songRowCorner = 12.dp
    val songRowPadX = 8.dp
    val songRowGap = 12.dp
    val songCoverSize = 48.dp
    val songCoverCompactSize = 44.dp
    val songCoverCorner = 8.dp
    val songCoverCompactCorner = 6.dp
    val songRowMenuSize = 40.dp
    val songRowMenuIcon = 22.dp
    val songRowNumberWidth = 40.dp
    val songRowMarkWidth = 22.dp
    const val songNowFillAlpha = 0.07f
    const val songHoverFillAlpha = 0.05f
    const val songDividerAlpha = 0.10f
    const val songSubtleTextAlpha = 0.64f

    /** 01-home.html .bars: playing bars overlay on cover, 3px wide, 3px gap, 2px corner. */
    val playingBarWidth = 3.dp
    val playingBarGap = 3.dp
    val playingBarCorner = 2.dp
    val playingBarBottomPad = 14.dp
    val playingBarMaxHeight = 20.dp
    const val playingBarsScrimAlpha = 0.45f

    /** shell.css .covers / .card: 16px gap, 12px cover corner, 12px top text margin, 2px subtitle gap. */
    val shelfCoverGap = 16.dp
    val coverCorner = 12.dp
    val coverTitleTop = 12.dp
    val coverSubTop = 2.dp
    val coverHoverPlaySize = 46.dp
    val coverHoverPlayIcon = 22.dp
    val coverHoverPlayInset = 10.dp
    const val coverHoverScrimAlpha = 0.18f

    /** 06-album.html / 07-playlist.html / 13-downloads.html: split collection left picture & header. */
    val collectionLeftMax = 900.dp
    val collectionLeftMin = 520.dp
    const val collectionLeftFraction = 0.47f
    val collectionStackBelow = 1100.dp
    val collectionStackedHeight = 360.dp
    val collectionSideGap = 40.dp
    val collectionPlayWidth = 300.dp
    val collectionPlayHeight = 60.dp
    val collectionPlayCorner = 30.dp
    val collectionPlayIcon = 26.dp
    val collectionActionsGap = 14.dp
    val collectionHeaderInsetStart = 140.dp
    val collectionHeaderInsetEnd = 60.dp
    val collectionTitlesBottom = 210.dp
    val collectionActionsBottom = 120.dp
    val collectionMoreLeft = 812.dp

    /** 13-downloads.html .arr / 19-wifi-sync.html: 28px corner glass card, white 6% fill, white 10% rim. */
    val glassCardCorner = 28.dp
    val glassCardPad = 18.dp
    const val glassCardFillAlpha = 0.06f
    const val glassCardRimAlpha = 0.10f

    /** 15-history.html .dialog: 520px wide, 32px corners, 30px pad, 45% black dimmer. */
    val dialogWidth = 520.dp
    val dialogCorner = 32.dp
    val dialogPad = 30.dp
    val dialogBottomPad = 18.dp
    val dialogButtonHeight = 44.dp
    val dialogButtonCorner = 22.dp
    val dialogButtonPadX = 20.dp
    const val dialogDimmerAlpha = 0.45f
    const val dialogFillAlpha = 0.82f

    /** 14-this-pc.html .az: A-Z index rail at right 2px, width 28px, 2px gap. */
    val azRailRight = 2.dp
    val azRailWidth = 28.dp
    val azRailGap = 2.dp
    const val azRailMutedAlpha = 0.50f

    /** 15-history.html .dh & 18-see-all.html .yr: day and year dividers. */
    val dayDividerHeight = 40.dp
    val dayDividerTop = 28.dp
    val dayDividerGap = 12.dp
    val yearDividerTop = 30.dp
    val yearDividerGap = 14.dp
    const val dividerRuleAlpha = 0.12f

    /** 09-settings.html .tile: 22px corners, 18px pad, white 5.5% fill, white 9% rim. */
    val settingsTileCorner = 22.dp
    val settingsTilePad = 18.dp
    val settingsTileMinHeight = 76.dp
    val settingsBadgeSize = 40.dp
    val settingsBadgeIcon = 21.dp
    const val settingsTileFillAlpha = 0.055f
    const val settingsTileRimAlpha = 0.09f
    const val settingsTileLitRimAlpha = 0.75f
    const val settingsTileLitTopAlpha = 0.09f
    const val settingsTileLitBottomAlpha = 0.04f

    /** IMPLEMENTATION-PLAN §7.5: side-by-side panels stack below 1280 dp. */
    val stackSideBySideBelow = 1280.dp

    /** Shared layout constants for T1.7 building blocks (zero literals outside ui/theme). */
    val hairline = 1.dp
    val zero = 0.dp
    val dividerHorizontalPad = 16.dp
    val dialogActionsGap = 12.dp
    val dialogContentGap = 16.dp
    val settingsTileGap = 14.dp
    val settingsTileTextGap = 4.dp
    val settingsBadgeFillAlpha = 0.14f
    val settingsChevronSize = 20.dp
    const val playlistAlbumWeight = 0.28f
    const val playlistAddedWeight = 0.16f
    const val collectionRightFadeStart = 0.55f
    const val collectionBottomFadeStart = 0.42f
    val collectionHeaderGap = 8.dp
    val collectionActionsTopGap = 22.dp
    val collectionPlayIconGap = 8.dp
    val mosaicGap = 2.dp
    val dayDividerPlayHeight = 32.dp
    val dayDividerPlayCorner = 16.dp
    val dayDividerPlayPadX = 12.dp
    val azLetterHeight = 20.dp
    const val playingBarCycleMs = 720
    const val playingBarMinFraction = 0.25f
    val playingBarRestFractions = listOf(0.55f, 0.95f, 0.70f)
    val playingBarPhaseOffsets = listOf(0f, 0.33f, 0.66f)
    const val popOutBorderAlpha = 0.12f
    const val pillSelectedIconDark = true
    const val fullFraction = 1f
    const val halfFraction = 0.5f
    const val thirdFraction = 1f / 3f
    val unitRange = 0f..1f

    // --- Typography styles (SF Pro Display, mockSp, exact mockup CSS tracking, no phoneTracked()) ---

    /** shell.css .title: 44px, 700, -1.2px. */
    val pageTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(44f),
        letterSpacing = mockEm(-1.2f, 44f),
    )

    /** shell.css .avatar: 19px, 700. */
    val avatarStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(19f),
        letterSpacing = 0.em,
    )

    /** shell.css .tab: 11px, 600. */
    val railTabStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(11f),
        letterSpacing = 0.em,
    )

    /** shell.css .head h3: 24px, 700, -0.6px. */
    val shelfHeadingStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(24f),
        letterSpacing = mockEm(-0.6f, 24f),
    )

    /** shell.css .head .more / .pillbtn / .pill: 15px, 600. */
    val pillLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )

    /** 05-library.html .pills .n: 13px, 500, tabular figures. */
    val pillCountStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )

    /** 06-album.html .sort: 13px, 600. */
    val sortLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )

    /** shell.css .song b / .card b: 15px, 600, -0.25px. */
    val rowTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = mockEm(-0.25f, 15f),
    )

    /** shell.css .song em / .card em / .song .time: 13px, 400, tabular figures. */
    val rowSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )

    /** 06-album.html .menu div: 15px, 400. */
    val menuItemStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )

    /** 07-playlist.html .menu div.off small: 12px, 400. */
    val menuSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
    )

    /** 06-album.html .cover h1: 56px, 700, -1.6px, line-height 1.05. */
    val collectionTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(56f),
        letterSpacing = mockEm(-1.6f, 56f),
        lineHeight = 1.05.em,
    )

    /** 06-album.html .cover .artist: 26px, 500. */
    val collectionArtistStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(26f),
        letterSpacing = 0.em,
    )

    /** 06-album.html .cover .line: 16px, 400, tabular figures. */
    val collectionMetaStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(16f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )

    /** 06-album.html .playbtn: 22px, 700. */
    val collectionPlayStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(22f),
        letterSpacing = 0.em,
    )

    /** 06-album.html .tr .no: 18px, 400, tabular figures. */
    val trackNumberStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(18f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )

    /** 07-playlist.html .cols: 12px, 600, +0.4px. */
    val columnHeaderStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(12f),
        letterSpacing = mockEm(0.4f, 12f),
    )

    /** 15-history.html .dh h3 / 18-see-all.html .yr b: 22px, 700/800, -0.5px. */
    val dividerHeadingStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(22f),
        letterSpacing = mockEm(-0.5f, 22f),
        fontFeatureSettings = "tnum",
    )

    /** 15-history.html .dh span: 14px, 400, tabular figures. */
    val dividerMetaStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )

    /** 14-this-pc.html .az: 11px, 700. */
    val azLetterStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(11f),
        letterSpacing = 0.em,
    )

    /** 09-settings.html .tt: 16px, 600, -0.2px. */
    val settingsTileTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(16f),
        letterSpacing = mockEm(-0.2f, 16f),
    )

    /** 09-settings.html .hp: 13px, 400, line-height 1.35. */
    val settingsTileHelpStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        lineHeight = 1.35.em,
    )

    /** 09-settings.html .val: 17px, 700, tabular figures. */
    val settingsValueStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(17f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )

    /** 15-history.html .dialog h2: 24px, 700, -0.5px. */
    val dialogTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(24f),
        letterSpacing = mockEm(-0.5f, 24f),
    )

    /** 15-history.html .dialog p: 15.5px, 400, line-height 1.55. */
    val dialogBodyStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15.5f),
        letterSpacing = 0.em,
        lineHeight = 1.55.em,
    )
}
