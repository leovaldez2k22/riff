package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 See all page geometry, colours, and typography
 * (`docs/desktop/redesign-v2/18-see-all.html`).
 */
internal object RiffRedesignSeeAll {
    /** Head (.top height 64 at margin-top 34, .from margin-top 2, trailing actions, avatar margin-left 14). */
    val topMargin = 34.dp
    val topHeight = 64.dp
    val fromTop = 2.dp
    val avatarStartGap = 14.dp

    /** Songs head buttons (.hbtn: Shuffle glass, Play all white). */
    val hbtnHeight = 44.dp
    val hbtnCorner = 22.dp
    val hbtnStartPad = 14.dp
    val hbtnEndPad = 18.dp
    val hbtnGap = 8.dp
    val hbtnIcon = 22.dp
    val hbtnMarginStart = 10.dp
    const val hbtnRimAlpha = 0.12f
    val buttonSurface = Color.Black.copy(alpha = 0.20f)

    /** Sort chip (.sort). */
    val sortHeight = 36.dp
    val sortCorner = 10.dp
    val sortStartPad = 10.dp
    val sortEndPad = 14.dp
    val sortGap = 6.dp
    val sortIcon = 16.dp
    val sortMarginStart = 12.dp
    const val sortBgAlpha = 0.14f

    /** Artist view segmented switch (.seg: Grid | Posters | Drift). */
    val segPad = 4.dp
    val segGap = 4.dp
    val segCorner = 24.dp
    const val segBgAlpha = 0.25f
    const val segRimAlpha = 0.10f
    val segItemHeight = 36.dp
    val segItemCorner = 18.dp
    val segItemPadX = 16.dp
    const val segTextAlpha = 0.80f

    /** Artist kind filter pills (.bar2, .pill). */
    val pillsTop = 22.dp
    val pillsGap = 6.dp
    val pillHeight = 36.dp
    val pillCorner = 18.dp
    val pillPadX = 16.dp
    val pillGap = 7.dp
    const val pillRimAlpha = 0.10f
    const val pillOnCountAlpha = 0.55f

    /** Albums / playlists / artist records grid (.grid: 7 across, gap 30x24, margin-top 26 / 16 after .yr). */
    val gridTop = 26.dp
    val yearGridTop = 16.dp
    val gridGapX = 24.dp
    val gridGapY = 30.dp
    const val gridColsWide = 7
    const val gridColsMedium = 5
    const val gridColsNarrow = 3
    val gridMediumBreakpoint = 1240.dp
    val gridNarrowBreakpoint = 780.dp
    val cardCorner = 14.dp
    const val cardHoverScrimAlpha = 0.18f
    val cardPlaySize = 46.dp
    val cardPlayInset = 10.dp
    val cardPlayIcon = 22.dp
    val cardTitleTop = 12.dp
    val cardSubTop = 2.dp

    /** Videos 5-across grid (.vgrid: 5 across, 16:9 thumbs, gap 30x24, margin-top 26). */
    val vgridTop = 26.dp
    val vgridGapX = 24.dp
    val vgridGapY = 30.dp
    const val vgridColsWide = 5
    const val vgridColsMedium = 3
    const val vgridColsNarrow = 2
    val vgridMediumBreakpoint = 1240.dp
    val vgridNarrowBreakpoint = 780.dp
    val videoCorner = 14.dp
    const val videoAspect = 16f / 9f
    const val videoHoverScrimAlpha = 0.25f
    val videoPlaySize = 56.dp
    const val videoPlayBgAlpha = 0.92f
    val videoPlayIcon = 26.dp
    val videoBadgeInset = 8.dp
    val videoBadgeCorner = 6.dp
    val videoBadgePadX = 6.dp
    val videoBadgePadY = 2.dp
    const val videoBadgeBgAlpha = 0.72f
    val videoRowTop = 12.dp
    val videoRowGap = 12.dp
    val videoAvatarSize = 36.dp
    val videoSubTop = 3.dp

    /** Songs 2-column numbered rows (.cols2, .sr: height 64, col gap 40, margin-top 18). */
    val songsTop = 18.dp
    val songsColGap = 40.dp
    val songsSingleColBreakpoint = 1040.dp
    val songsHideAlbumBreakpoint = 1360.dp
    val songRowHeight = 64.dp
    val songRowPadX = 8.dp
    val songRowGap = 14.dp
    val songRowCorner = 12.dp
    const val songRowDividerAlpha = 0.07f
    const val songRowHoverAlpha = 0.06f
    val songNumWidth = 26.dp
    const val songNumAlpha = 0.55f
    val songCoverSize = 48.dp
    val songCoverCorner = 6.dp
    const val songCoverHoverScrimAlpha = 0.45f
    val songCoverPlayIcon = 20.dp
    const val songArtistAlpha = 0.64f
    val songAlbumWidth = 220.dp
    const val songAlbumAlpha = 0.60f
    val songLenWidth = 44.dp
    val songMoreSize = 36.dp
    val songMoreIcon = 20.dp

    /** Year divider (.yr: margin-top 30, gap 14, 22/800 year, hairline .12, count). */
    val yearTop = 30.dp
    val yearGap = 14.dp
    const val yearRuleAlpha = 0.12f

    /** Paging footer (.more: margin-top 30, 18 spinner 2.5 stroke, gap 10). */
    val moreTop = 30.dp
    val moreGap = 10.dp
    val spinnerSize = 18.dp
    val spinnerStroke = 2.5.dp
    const val spinnerTrackAlpha = 0.18f
    const val spinnerSweepDegrees = 100f
    const val spinnerStartDegrees = -90f
    val bottomClearance = 160.dp

    /** Sort & song menus (reuses grey pop-out glass geometry). */
    val sortMenuWidth = 240.dp
    val sortMenuGapY = 8.dp
    val songMenuWidth = 280.dp
    val menuCorner = 28.dp
    val menuPadY = 10.dp
    val menuRowHeight = 46.dp
    val menuRowPadX = 20.dp
    val menuRowGap = 14.dp
    val menuIcon = 20.dp
    val menuDividerPadY = 6.dp
    val menuSurface = Color(0xFF30323A)
    const val menuBgAlpha = 0.72f
    const val menuRimAlpha = 0.12f
    const val menuIconAlpha = 0.80f
    const val menuDividerAlpha = 0.10f

    /** Typography (`18-see-all.html`). */
    val fromStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val fromBoldStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val hbtnStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val sortStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val segStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val pillStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val pillCountStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val cardTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val cardSubStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val videoBadgeStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val videoTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        lineHeight = mockSp(19.5f),
        letterSpacing = 0.em,
    )
    val songNumStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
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
    val songAlbumStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val songLenStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val yearStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(22f),
        letterSpacing = (-0.0227f).em,
        fontFeatureSettings = "tnum",
    )
    val yearCountStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val loadingMoreStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val menuItemStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
}
