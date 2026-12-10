package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * Redesign v2 Wi-Fi sync page, Pair dialog, bar Device sheet, and Remote player bar tokens
 * (`docs/desktop/redesign-v2/19-wifi-sync.html`, `LOCKED.md` "Wi-Fi sync").
 */
internal object RiffRedesignWifiSync {
    /** Colours (`19-wifi-sync.html`). */
    val mint = Color(0xFF5DCAA5)
    val danger = Color(0xFFFF7A8A)
    val deviceGradTop = Color(0xFF2A2F45)
    val deviceGradBottom = Color(0xFF141724)
    val dialogSurface = Color(0xFF30323A).copy(alpha = 0.84f)
    val remoteBarSurface = Color(0xFF262830).copy(alpha = 0.72f)
    const val dimmerZIndex = 5.5f
    const val overlayZIndex = 7f
    const val pairDimmerAlpha = 0.50f
    const val sheetDimmerAlpha = 0.30f

    /** Top row & subtitle (`.top`, `.sub`, `.mswitch`). */
    val subTop = 4.dp
    val subIcon = 16.dp
    val subIconGap = 6.dp
    const val subAlpha = 0.72f
    val masterSwitchGap = 12.dp
    val masterSwitchEnd = 18.dp
    val switchWidth = 52.dp
    val switchHeight = 30.dp
    val switchCorner = 15.dp
    val switchThumb = 24.dp
    val switchInset = 3.dp
    const val switchOffAlpha = 0.20f
    val compactSwitchWidth = 44.dp
    val compactSwitchHeight = 26.dp
    val compactSwitchCorner = 13.dp
    val compactSwitchThumb = 20.dp

    /** Rows & panels (`.row`, `.panel`, `.side`). */
    val rowTop = 26.dp
    val rowGap = 20.dp
    val sideWidth = 560.dp
    val wideBreakpoint = 1120.dp
    val panelCorner = 28.dp
    val panelPadY = 24.dp
    val panelPadX = 26.dp
    const val panelBgAlpha = 0.06f
    const val panelRimAlpha = 0.10f
    val panelSubTop = 2.dp

    /** Pair panel (`.pair`, `.dev`, `.pc`, `.phone`, `.link`, `.pacts`). */
    val pairHeight = 340.dp
    const val pairGlowAlpha = 0.12f
    val devTop = 30.dp
    val devEdgeInset = 70.dp
    val devWidth = 300.dp
    val devStandHeight = 168.dp
    val devNameTop = 16.dp
    val devSubTop = 3.dp
    const val devSubAlpha = 0.70f

    val pcWidth = 190.dp
    val pcHeight = 124.dp
    val pcCorner = 14.dp
    val pcBottomLift = 18.dp
    val pcScreenInset = 12.dp
    val pcScreenCorner = 6.dp
    val pcStandWidth = 50.dp
    val pcStandHeight = 12.dp
    val pcStandCorner = 6.dp
    val pcStandGap = 6.dp
    val deviceRimWidth = 3.dp
    const val deviceRimAlpha = 0.16f
    val deviceShadow = 16.dp

    val phoneWidth = 78.dp
    val phoneHeight = 150.dp
    val phoneCorner = 18.dp
    val phoneScreenInset = 7.dp
    val phoneScreenCorner = 12.dp

    val linkEdgeInset = 380.dp
    val linkTop = 108.dp
    val linkHeight = 40.dp
    val linkStrokeWidth = 2.5.dp
    val linkDashOn = 2.dp
    val linkDashOff = 9.dp
    val linkDotRadius = 5.dp
    val linkDotY = 6.dp
    val linkCtrlY = (-8).dp
    val linkEndY = 20.dp
    val linkLabelTop = 46.dp
    val linkLabelGap = 6.dp
    val linkLabelIcon = 16.dp

    val actionsBottom = 26.dp
    val actionsGap = 10.dp
    val btnHeight = 44.dp
    val btnCompactHeight = 38.dp
    val btnCorner = 22.dp
    val btnPadStart = 16.dp
    val btnPadEnd = 20.dp
    val btnCompactPadX = 16.dp
    val btnGap = 8.dp
    val btnIcon = 20.dp
    const val btnGlassBgAlpha = 0.12f
    const val btnGlassRimAlpha = 0.08f
    const val btnDangerBgAlpha = 0.10f

    /** Right side cards (`.pnew`, `.qr`, `.conn`, `.kv`). */
    val sideCardHeight = 160.dp
    val pnewGap = 20.dp
    val qrSmallSize = 108.dp
    val qrSmallCorner = 16.dp
    val qrSmallPad = 8.dp
    val pnewDescTop = 4.dp
    val pnewDescBottom = 12.dp
    val kvTop = 10.dp

    /**
     * Streamlined controls (owner, 10 December 2026: Gemini's Wi-Fi sync concept): once a phone is paired the pair card
     * folds to one button, and the connection card holds the three-step link check (listening, visible, linked).
     */
    val pairCollapsedHeight = 72.dp
    val moreButtonSize = 44.dp
    val moreIcon = 22.dp
    val checkTop = 12.dp
    val checkRowGap = 10.dp
    val checkDot = 8.dp
    val checkDotGap = 10.dp
    val linkBadgePadX = 12.dp
    val linkBadgePadY = 6.dp
    val linkBadgeCorner = 16.dp
    const val linkBadgeBgAlpha = 0.08f
    val actionsMenuWidth = 240.dp

    /** Bottom row: What stays in step (`.steps`, `.st2`) & When the phone plays here (`.beh`, `.seg`, `.swrow`). */
    val stepsListTop = 10.dp
    val stepRowHeight = 58.dp
    val stepRowGap = 14.dp
    const val stepDividerAlpha = 0.07f
    val stepIconBox = 38.dp
    val stepIconCorner = 12.dp
    val stepIcon = 20.dp
    const val stepIconBgAlpha = 0.08f
    const val stepSubAlpha = 0.60f
    val stepWhenGap = 6.dp
    val stepWhenEnd = 14.dp
    val stepDotSize = 7.dp

    val behLabTop = 16.dp
    val segTop = 8.dp
    val segPad = 4.dp
    val segGap = 4.dp
    val segCorner = 24.dp
    val segItemHeight = 38.dp
    val segItemCorner = 19.dp
    const val segBgAlpha = 0.25f
    const val segOffTextAlpha = 0.80f
    val swRowTop = 18.dp
    val swRowGap = 14.dp
    val swRowSubTop = 2.dp

    /** Frosted Pair dialog (`.dialog`, `19-wifi-sync-pair.png`). */
    val dialogWidth = 760.dp
    val dialogCorner = 34.dp
    val dialogPad = 34.dp
    val dialogGap = 34.dp
    val dialogShadow = 30.dp
    const val dialogCenterYFraction = 0.47f
    const val dialogRimAlpha = 0.12f
    val dialogQrSize = 280.dp
    val dialogQrCorner = 24.dp
    val dialogQrPad = 18.dp
    val dialogDescTop = 10.dp
    const val dialogDescAlpha = 0.78f
    val dialogCodeTop = 20.dp
    val dialogTimerTop = 4.dp
    val dialogTimerGap = 10.dp
    val dialogBarWidth = 160.dp
    val dialogBarHeight = 4.dp
    val dialogBarCorner = 2.dp
    const val dialogBarTrackAlpha = 0.14f
    val dialogAskTop = 18.dp
    val dialogAskCorner = 18.dp
    val dialogAskPadY = 14.dp
    val dialogAskPadX = 16.dp
    val dialogAskGap = 12.dp
    val dialogAskIcon = 22.dp
    const val dialogAskBgAlpha = 0.12f
    const val dialogAskRimAlpha = 0.30f
    val dialogBtnsTop = 26.dp

    /** Device sheet anchored over the player bar (`19-wifi-sync-sheet.png`). */
    val barSheetEnd = 150.dp
    val barSheetBottom = 96.dp

    /** Remote player bar (`.rbar`, `19-wifi-sync-remote.png`). */
    val rbarHeight = 72.dp
    val rbarCorner = 26.dp
    val rbarRimWidth = 1.5.dp
    const val rbarRimAlpha = 0.55f
    val rbarPadX = 20.dp
    val rbarGap = 14.dp
    val rbarCover = 52.dp
    val rbarCoverCorner = 10.dp
    val rbarStatusGap = 6.dp
    val rbarStatusIcon = 15.dp
    val rbarMidGap = 10.dp
    val rbarBtnSize = 46.dp
    val rbarBigBtnSize = 52.dp
    val rbarBtnIcon = 24.dp
    val rbarVolGap = 8.dp
    val rbarVolIcon = 18.dp
    val rbarVolBarWidth = 120.dp
    val rbarVolBarHeight = 4.dp
    val rbarVolBarCorner = 2.dp
    const val rbarVolTrackAlpha = 0.20f
    val rbarBackHeight = 42.dp
    val rbarBackCorner = 21.dp
    val rbarBackPadX = 16.dp
    val rbarBackGap = 8.dp
    val rbarBackIcon = 18.dp
    const val rbarBackBgAlpha = 0.16f
    val rbarTimelineInset = 24.dp
    val rbarTimelineHeight = 3.dp
    val rbarTimelineCorner = 2.dp
    val rbarTimelineOverhang = 1.dp
    const val rbarTimelineTrackAlpha = 0.12f

    /** Typography (`19-wifi-sync.html`, mockSp-compensated for 1.12x RiffTheme). */
    val subStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(16f),
        lineHeight = mockSp(21f),
        letterSpacing = 0.em,
    )
    val masterSwitchStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(16f),
        lineHeight = mockSp(20f),
        letterSpacing = 0.em,
    )
    val panelTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(20f),
        lineHeight = mockSp(24f),
        letterSpacing = (-0.02).em,
    )
    val panelSubStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        lineHeight = mockSp(20f),
        letterSpacing = 0.em,
    )
    val devNameStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(19f),
        lineHeight = mockSp(23f),
        letterSpacing = 0.em,
    )
    val devSubStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
    )
    val linkLabelStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13f),
        lineHeight = mockSp(16f),
        letterSpacing = 0.em,
    )
    val btnStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(15f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
    )
    val kvStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(14f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
        fontFeatureSettings = "tnum",
    )
    val stepTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(15f),
        lineHeight = mockSp(19f),
        letterSpacing = 0.em,
    )
    val stepSubStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        lineHeight = mockSp(17f),
        letterSpacing = 0.em,
    )
    val stepWhenStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13f),
        lineHeight = mockSp(16f),
        letterSpacing = 0.em,
    )
    val segStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(14f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
    )
    val dialogTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(28f),
        lineHeight = mockSp(34f),
        letterSpacing = (-0.021).em,
    )
    val dialogDescStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(16f),
        lineHeight = mockSp(24.8f),
        letterSpacing = 0.em,
    )
    val dialogCodeStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = mockSp(44f),
        lineHeight = mockSp(52f),
        letterSpacing = 0.091.em,
        fontFeatureSettings = "tnum",
    )
    val dialogAskStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(15f),
        lineHeight = mockSp(20f),
        letterSpacing = 0.em,
    )
    val rbarTitleStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(16f),
        lineHeight = mockSp(20f),
        letterSpacing = 0.em,
    )
    val rbarStatusStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = mockSp(13.5f),
        lineHeight = mockSp(17f),
        letterSpacing = 0.em,
    )
    val rbarVolStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = mockSp(13f),
        lineHeight = mockSp(16f),
        letterSpacing = 0.em,
    )
    val rbarBackStyle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = mockSp(14f),
        lineHeight = mockSp(18f),
        letterSpacing = 0.em,
    )
}
