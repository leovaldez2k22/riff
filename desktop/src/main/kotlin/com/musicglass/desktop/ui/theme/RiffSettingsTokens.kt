package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal object RiffSettingsStudio {
    val labelGap = 8.dp
    val eyebrowDot = 6.dp
    val splitGap = 20.dp
    val benchInset = 16.dp
    val linkRadius = 14.dp
    val eyebrowText = RiffColors.white.copy(alpha = 0.86f)
    val benchFill = Color(0xFF141118).copy(alpha = 0.62f)
    val benchRim = Color.White.copy(alpha = 0.09f)
}

internal object RiffStorageCard {
    val downloads = Color(0xFF4ADE80)
    val cache = Color(0xFF60A5FA)
    val extras = Color(0xFFC084FC)
    val other = Color(0xFF94A3B8)
    val legendDot = 8.dp
    val barHeight = 8.dp
}
