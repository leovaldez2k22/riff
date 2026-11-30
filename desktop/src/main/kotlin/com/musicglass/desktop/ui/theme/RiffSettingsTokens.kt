package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal object RiffSettingsRail {
    val breakpoint = 760.dp
    val width = 196.dp
    val contentGap = 20.dp
    val dividerGap = 12.dp
    val headerBottomInset = 8.dp
    val itemVerticalInset = 9.dp
    val icon = 16.dp
    val accountRadius = 12.dp
    val accountVerticalInset = 8.dp
    val accountPortrait = 28.dp
    val selectedRim = Color.White.copy(alpha = 0.10f)
    val inactiveText = RiffColors.white.copy(alpha = 0.72f)
    val accountFill = Color.White.copy(alpha = 0.045f)
    val divider = Color.White.copy(alpha = 0.08f)
}

internal object RiffSettingsStudio {
    val statusRadius = 12.dp
    val statusBreakpoint = 560.dp
    val labelGap = 8.dp
    val eyebrowDot = 6.dp
    val pairBreakpoint = 640.dp
    val splitBreakpoint = 600.dp
    val splitGap = 20.dp
    val benchInset = 16.dp
    val linkRadius = 14.dp
    val statusRim = Color.White.copy(alpha = 0.085f)
    val rowDivider = Color.White.copy(alpha = 0.07f)
    val eyebrowText = RiffColors.white.copy(alpha = 0.86f)
    val benchFill = Color(0xFF141118).copy(alpha = 0.62f)
    val benchRim = Color.White.copy(alpha = 0.09f)
    val splitDivider = Color.White.copy(alpha = 0.08f)
}

internal object RiffStorageCard {
    val downloads = Color(0xFF4ADE80)
    val cache = Color(0xFF60A5FA)
    val extras = Color(0xFFC084FC)
    val other = Color(0xFF94A3B8)
    val legendDot = 8.dp
    val barHeight = 8.dp
}

internal object RiffWifiPairing {
    val cardGap = 20.dp
    val qrSize = 144.dp
    val qrRadius = 12.dp
    val qrQuietZone = 8.dp
}
