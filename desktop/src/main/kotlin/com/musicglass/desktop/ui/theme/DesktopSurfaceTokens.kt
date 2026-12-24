package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Original desktop surface values retained during the Phase 6 token migration. */
internal object RiffSurfaceColors {
    val audioFallback=java.awt.Color(0x181A22)
}
internal object RiffDesktopType {
    val caption=12.sp
    val secondary=13.sp
    val control=15.sp
    val body=16.sp
}

/** Android lyric-card geometry and colours, kept separate from live playback text. */
internal object RiffLyricCard {
    val pad=androidx.compose.ui.unit.Dp(48f);val gap=androidx.compose.ui.unit.Dp(18f);val previewHeight=androidx.compose.ui.unit.Dp(330f)
    const val softAlpha=.8f;const val chosenAlpha=.16f
    val brand=28.sp;val text=36.sp;val textLine=46.sp
    val ink=Color(0xFF231524);val night=Color(0xFF0B0C12);val coverShade=Color(0xFF17111B)
    val pinkTop=Color(0xFFFF7DBD);val pinkBottom=Color(0xFFF45B9A);val auroraBlue=Color(0xFF295AD9);val auroraPink=Color(0xFFA4468F)
}

internal object RiffSliderValue {
    val radius = 6.dp
    val horizontalInset = 8.dp
    val fill = Color.White.copy(alpha = 0.075f)
    val rim = Color.White.copy(alpha = 0.09f)
    val text = RiffColors.white.copy(alpha = 0.92f)
}

internal object RiffScrolling {
    val lineDistance = 34.dp
    val listCacheAhead = 400.dp
    val listCacheBehind = 300.dp
    val rowCacheAhead = 280.dp
    val rowCacheBehind = 200.dp
}

internal object RiffStartup {
    val backdrop = Color(0xFF080A12)
    val maxMarkSize = 272.dp
    val minTravelMargin = 48.dp
    const val primaryGlowAlpha = 0.36f
    const val secondaryGlowAlpha = 0.30f
    const val stripeAlpha = 0.22f
    const val sparkAlpha = 0.28f
    const val ribbonAlpha = 0.26f
}
