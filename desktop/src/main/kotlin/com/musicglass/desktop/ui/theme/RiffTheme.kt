package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Android RiffApp.kt semantic colors; source parity is checked by ThemeContractTest. */
internal object RiffColors {
    val ink=Color.Black
    val raised=Color(0xFF181A22)
    val muted=Color(0xFFADB0BF)
    val pink=Color(0xFFFF5EAC)
    val white=Color(0xFFF9F8FC)
    val captionClose=Color(0xffc42b1c)
}

/** Desktop interaction geometry only. Android spacing/type/shape values remain in CanonicalTokens. */
internal object RiffDesktop {
    const val hoverRow=.06f
    const val hoverIcon=.10f
    val scrollbarWidth=8.dp
    val scrollbarThumb=4.dp
    val desktopRowHeight=40.dp
    // Compact selection marker fits beside the text inside a full click target.
    val selectionIcon=16.dp
    val iconTarget=32.dp
    val titleBarHeight=44.dp
    val dockHeight=88.dp
    // Windows caption targets deliberately follow desktop chrome rather than phone touch targets.
    val captionWidth=46.dp
    val searchMinimum=180.dp
    val searchMaximum=280.dp
    val scrollbarIdleMs=1000L
    val tooltipDelayMs=500
}

@Composable internal fun RiffTheme(reducedMotion:Boolean,content:@Composable ()->Unit) {
    CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(reducedMotion,1f),content=content)
}

internal fun desktopGlassStyle(quality:GlassQuality)=GlassStyle(intensity=1.25f,frosted=true,frostedIntensity=.25f,quality=quality)
