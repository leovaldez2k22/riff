package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 History page geometry, colours, and typography (`docs/desktop/redesign-v2/15-history.html`).
 */
internal object RiffRedesignHistory {
    /** Header subtitle with mint lock icon (.sub). */
    val subtitleTop = 2.dp
    val subtitleGap = 8.dp
    val lockIcon = 16.dp

    /** Toolbar row (.bar2, .pill, .find, .clear). */
    val bar2Top = 22.dp
    val bar2Gap = 6.dp
    val pillHeight = 36.dp
    val pillCorner = 18.dp
    val pillPadX = 16.dp
    const val pillRimAlpha = 0.10f

    val findWidth = 440.dp
    val findHeight = 44.dp
    val findCorner = 22.dp
    val findStartPad = 18.dp
    val findEndPad = 8.dp
    val findGap = 10.dp
    val findIcon = 20.dp
    val findStroke = 1.5.dp
    val findCaretWidth = 2.dp
    val findCaretHeight = 20.dp
    val findCloseSize = 32.dp
    val findCloseIcon = 16.dp
    const val findRimAlpha = 0.22f
    const val findActiveRimAlpha = 0.34f
    const val findActiveBgAlpha = 0.08f
    const val findPlaceholderAlpha = 0.60f

    val clearStartMargin = 6.dp
    val clearHeight = 40.dp
    val clearCorner = 20.dp
    val clearPadX = 16.dp

    /** 14-day listening strip (.days, .day). */
    val daysTop = 24.dp
    val daysGap = 10.dp
    val dayCorner = 18.dp
    val dayPadX = 10.dp
    val dayPadTop = 10.dp
    val dayPadBottom = 12.dp
    const val dayActiveBgAlpha = 0.08f
    const val dayActiveRimAlpha = 0.12f
    val dayCoverSize = 56.dp
    val dayCoverCorner = 10.dp
    const val dayEmptyCoverBgAlpha = 0.05f
    const val dayEmptyCoverRimAlpha = 0.08f
    val dayBarTop = 10.dp
    val dayBarMaxHeight = 60.dp
    val dayBarMinHeight = 3.dp
    val dayBarWidth = 22.dp
    val dayBarTopCorner = 6.dp
    val dayBarBottomCorner = 3.dp
    const val dayBarMutedAlpha = 0.28f
    const val dayBarEmptyAlpha = 0.08f
    val dayLabelTop = 8.dp
    const val dayTimeAlpha = 0.60f
    val compactStripBreakpoint = 1180.dp

    /** Search hits summary (.hits). */
    val hitsTop = 22.dp
    val markUnderlineWidth = 2.dp
    val markUnderlineOffset = 2.dp

    /** Day group header (.dh). */
    val dayHeaderTop = 28.dp
    val dayHeaderHeight = 40.dp
    val dayHeaderGap = 12.dp
    const val dayHeaderBorderAlpha = 0.10f
    val playDayGap = 6.dp
    val playDayIcon = 18.dp
    const val playDayAlpha = 0.75f

    /** History rows (.hr). */
    val rowHeight = 60.dp
    val rowGap = 16.dp
    val rowPadX = 12.dp
    val rowCorner = 12.dp
    val rowDividerStart = 160.dp
    const val rowDividerAlpha = 0.06f
    const val rowHoverBgAlpha = 0.06f
    val colTimeWidth = 64.dp
    val coverSize = 44.dp
    val coverCorner = 6.dp
    val hoverPlayIcon = 20.dp
    const val hoverScrimAlpha = 0.45f
    val colTitleWidth = 480.dp
    val repeatGap = 8.dp
    val repeatCorner = 6.dp
    val repeatPadX = 6.dp
    val repeatPadY = 2.dp
    const val repeatBgAlpha = 0.08f
    val fromGap = 8.dp
    val fromIcon = 16.dp
    const val fromIconAlpha = 0.50f
    const val fromTextAlpha = 0.66f
    val colLenWidth = 60.dp
    val colMoreWidth = 40.dp
    val moreIcon = 22.dp
    const val rowTimeAlpha = 0.60f
    const val rowArtistAlpha = 0.64f
    const val rowMoreAlpha = 0.60f
    val compactRowBreakpoint = 1040.dp

    /** Show older plays button (.older). */
    val olderTop = 22.dp
    val olderWidth = 220.dp
    val olderHeight = 44.dp
    val olderCorner = 22.dp
    val olderStroke = 1.5.dp
    const val olderRimAlpha = 0.26f
    val listBottomClearance = 160.dp

    /** Frosted Clear dialog (.dimmer, .dialog). */
    const val dialogDimmerAlpha = 0.45f
    val dialogWidth = 520.dp
    val dialogCorner = 32.dp
    val dialogPadX = 30.dp
    val dialogPadTop = 30.dp
    val dialogPadBottom = 18.dp
    const val dialogBgAlpha = 0.82f
    const val dialogRimAlpha = 0.12f
    val dialogSurface = Color(0xFF30323A)
    val dialogBodyTop = 10.dp
    const val dialogBodyAlpha = 0.78f
    val dialogOptsTop = 18.dp
    val dialogOptsGap = 4.dp
    val dialogOptHeight = 44.dp
    val dialogOptCorner = 14.dp
    val dialogOptPadX = 12.dp
    val dialogOptGap = 12.dp
    const val dialogOptActiveBgAlpha = 0.08f
    val dialogRadioSize = 18.dp
    val dialogRadioStroke = 2.dp
    val dialogRadioSelectedStroke = 5.dp
    const val dialogRadioRimAlpha = 0.40f
    val dialogBtnsTop = 18.dp
    val dialogBtnsGap = 6.dp
    val dialogBtnHeight = 44.dp
    val dialogBtnCorner = 22.dp
    val dialogBtnPadX = 20.dp

    /** Typography matching 15-history.html. */
    val subtitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val pillStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val findStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val clearStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val dayLabelStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(13f),
        letterSpacing = 0.em,
    )
    val dayTimeStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val hitsStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val dayHeadingStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(22f),
        letterSpacing = (-0.0227f).em,
    )
    val dayMetaStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val playDayStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
    )
    val rowTimeStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val rowTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val repeatBadgeStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(12f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val rowArtistStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(12.5f),
        letterSpacing = 0.em,
    )
    val rowFromStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13.5f),
        letterSpacing = 0.em,
    )
    val rowLenStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13.5f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val olderStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
    val dialogTitleStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(24f),
        letterSpacing = (-0.0208f).em,
    )
    val dialogBodyStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15.5f),
        lineHeight = mockSp(24.0f),
        letterSpacing = 0.em,
    )
    val dialogOptStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val dialogBtnStyle = TextStyle(
        fontFamily = SfProDisplayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(15f),
        letterSpacing = 0.em,
    )
}
