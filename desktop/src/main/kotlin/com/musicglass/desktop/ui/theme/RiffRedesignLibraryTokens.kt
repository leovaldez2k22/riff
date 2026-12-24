package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Library page geometry, colours, and typography (`docs/desktop/redesign-v2/05-library.html`).
 */
internal object RiffRedesignLibrary {
    /** 05-library.html .top .hb / .hb.wide / .avatar. */
    val headButtonSize = 48.dp
    val headButtonGap = 10.dp
    val headAvatarGap = 18.dp
    val headWideCorner = 24.dp
    val headWideStartPad = 14.dp
    val headWideEndPad = 18.dp
    val headWideGap = 6.dp
    val headIconSize = 22.dp
    const val headActiveBgAlpha = 0.16f
    const val headRimAlpha = 0.08f

    /** 05-library.html .bar2 / .short: marginTop 18, gap 12, 268x64 tiles, corner 17, icon box 40x40 corner 12. */
    val shortcutsTop = 18.dp
    val shortcutsGap = 12.dp
    val shortcutWidth = 268.dp
    val shortcutHeight = 64.dp
    val shortcutCorner = 17.dp
    val shortcutPadX = 14.dp
    val shortcutGap = 12.dp
    val shortcutIconBox = 40.dp
    val shortcutIconCorner = 12.dp
    val shortcutIconSize = 22.dp
    val shortcutBg = Color(0xFF181A22).copy(alpha = 0.72f)
    const val shortcutRimAlpha = 0.07f
    const val shortcutPinkBgAlpha = 0.18f
    val shortcutBlueIcon = Color(0xFF7DB8FF)
    val shortcutBlueBg = Color(0xFF5CAAFF).copy(alpha = 0.18f)
    val shortcutAmberIcon = Color(0xFFFFC46B)
    val shortcutAmberBg = Color(0xFFFFBE50).copy(alpha = 0.18f)

    /** 05-library.html .pills: marginTop 18. */
    val pillsTop = 18.dp

    /** 05-library.html #field & DriftLayout elliptical lens. */
    const val fieldReachX = 860f
    const val fieldReachY = 352f
    const val fieldScaleFactor = 1.08f
    /** Lag audit (11 December 2026): was 14; dozens of dots at the field's rim each carried a full clickable tile. */
    const val fieldMinSide = 28f
    const val fieldWidthReachFraction = 0.494f
    const val fieldHeightReachFraction = 0.451f
    const val fieldMinReachY = 220f
    const val fieldHeaderReservedDp = 300f
    const val fieldCenterYFraction = 0.5889f
    const val fieldCompactHeightThreshold = 760f
    const val fieldCompactScaleMin = 0.65f
    val fieldCenterY = 636.dp
    const val captionZIndex = 1200f
    val fieldTopFadeHeight = 300.dp
    const val fieldTopFadeAlpha = 0.92f
    const val fieldTopFadeStop = 0.62f
    const val fieldLikedOffsetX = -232f
    const val fieldDownloadedOffsetX = 232f
    const val fieldMaxTiles = 900

    /** 05-library.html #field .fc shapes, playlist stack, front border, kind badge .kb, auto gradients. */
    val tileCorner = 12.dp
    const val podcastCornerPercent = 24
    val tileShadow = 14.dp
    val frontBorderWidth = 2.dp
    const val frontBorderAlpha = 0.90f
    const val backBorderAlpha = 0.38f
    val frontShadow = 24.dp
    const val playlistTab1Inset = 0.08f
    const val playlistTab1Height = 0.10f
    const val playlistTab1Top = 0.07f
    const val playlistTab1Alpha = 0.22f
    const val playlistTab2Inset = 0.16f
    const val playlistTab2Top = 0.13f
    const val playlistTab2Alpha = 0.11f
    val playlistTabCorner = 8.dp
    const val badgeInsetFraction = 0.07f
    val badgeHeight = 46.dp
    val badgeCorner = 23.dp
    val badgeStartPad = 12.dp
    val badgeEndPad = 16.dp
    val badgeGap = 8.dp
    val badgeIconSize = 28.dp
    const val badgeBgAlpha = 0.55f
    const val badgeMinTileSide = 64f
    const val badgeLabelMinTileSide = 150f
    const val autoIconFraction = 0.42f
    val likedGradStart = Color(0xFFFF5EAC)
    val likedGradEnd = Color(0xFF8A2BE2)
    val downloadedGradStart = Color(0xFF5AA9FF)
    val downloadedGradEnd = Color(0xFF1D4D8A)

    /** 05-library.html .caption.glass & .hint. */
    val captionBottom = 104.dp
    val captionWindowCenterOffset = (-50).dp
    val captionHeight = 64.dp
    val captionCorner = 32.dp
    val captionStartPad = 24.dp
    val captionEndPad = 8.dp
    val captionGap = 14.dp
    val captionButtonSize = 48.dp
    val captionOpenIcon = 22.dp
    val captionPlayIcon = 24.dp
    val captionPlayExtraStart = 10.dp
    const val captionOpenBgAlpha = 0.10f
    val captionMaxTextWidth = 420.dp
    val hintEndFromContent = 12.dp
    val hintBottom = 120.dp
    val hintGap = 8.dp
    val hintKbdGap = 4.dp
    val hintKbdPadX = 7.dp
    val hintKbdPadY = 2.dp
    val hintKbdCorner = 6.dp
    const val hintKbdBgAlpha = 0.08f
    const val hintAlpha = 0.80f
    val hintMinWidth = 1120.dp

    /** 05-library.html .tools / .find / .order. */
    val toolsTop = 22.dp
    val toolsGap = 12.dp
    val findWidth = 420.dp
    /** Beside the pills, over the drifting covers. */
    val fieldFindWidth = 240.dp
    val findHeight = 44.dp
    val findCorner = 22.dp
    val findPadX = 16.dp
    val findGap = 10.dp
    val findIconSize = 20.dp
    val orderHeight = 44.dp
    val orderCorner = 22.dp
    val orderPadX = 16.dp
    val orderGap = 6.dp
    val orderIconSize = 18.dp

    /** 05-library.html .auto / .ac: 420x128 cards, gap 16, corner 14, 88x88 icon box, 44x44 play. */
    val autoTop = 22.dp
    val autoGap = 16.dp
    val autoCardWidth = 420.dp
    val autoCardHeight = 128.dp
    val autoCardCorner = 14.dp
    val autoCardPadX = 20.dp
    val autoCardGap = 18.dp
    val autoBigSize = 88.dp
    val autoBigCorner = 12.dp
    val autoBigIcon = 40.dp
    val autoPlaySize = 44.dp
    val autoPlayIcon = 22.dp
    val autoPlayInset = 18.dp
    val autoSubTop = 3.dp
    const val autoSubAlpha = 0.75f
    val autoLikedBgStart = Color(0xFF6B1F4C)
    val autoLikedBgEnd = Color(0xFF2A0F2A)
    val autoDownloadedBgStart = Color(0xFF163A5C)
    val autoDownloadedBgEnd = Color(0xFF0C1A2C)
    val autoPcBgStart = Color(0xFF3A3016)
    val autoPcBgEnd = Color(0xFF1A150A)
    val autoPcIconStart = Color(0xFFFFC46B)
    val autoPcIconEnd = Color(0xFFA0661E)

    /** 05-library.html .rows / .row: 2 cols, 40 gap, 74 height, 58 cover (corner 9), 40 action btns. */
    val rowsTop = 18.dp
    val rowsColGap = 40.dp
    val rowsStackBreakpoint = 980.dp
    val rowHeight = 74.dp
    val rowCorner = 14.dp
    val rowPadX = 10.dp
    val rowGap = 14.dp
    val rowCoverSize = 58.dp
    val rowCoverCorner = 9.dp
    val rowSubTop = 2.dp
    val rowActionSize = 40.dp
    val rowActionIcon = 22.dp
    const val rowNowBgAlpha = 0.07f
    val rowPinSize = 13.dp
    val rowPinEnd = 4.dp

    /** 05-library.html .letters: right 8px (32dp past content edge 40dp), top 330px, width 20px, gap 3px. */
    val lettersRightFromContent = 32.dp
    val lettersTop = 330.dp
    val lettersWidth = 20.dp
    val lettersGap = 3.dp
    val lettersRowHeight = 15.dp

    /** Typography matching 05-library.html. */
    val shortcutTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = mockEm(-0.25f, 15f),
    )
    val shortcutSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val captionTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(17f),
        letterSpacing = mockEm(-0.3f, 17f),
    )
    val captionSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val hintStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val hintKbdStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
    )
    val findInputStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val autoCardTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(20f),
        letterSpacing = mockEm(-0.4f, 20f),
    )
    val autoCardSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val letterStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(11f),
        letterSpacing = 0.em,
    )
}
