package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

/** Original desktop surface values retained during the Phase 6 token migration. */
internal object RiffSurfaceColors {
    val audioFallback=java.awt.Color(0x181A22)
    val storyPlum=Color(0xFF3B1530)
    val storyBlue=Color(0xFF1B2440)
    val storyViolet=Color(0xFF2A1A3E)
    val storyTeal=Color(0xFF103A35)
    val storyAmber=Color(0xFF3A2414)
    val glassDark=Color(0xFF07070B)
    val glassRaised=Color(0xFF11131A)
    val storySlate=Color(0xFF171C27)
    val storyRose=Color(0xFF331422)
    val storyMist=Color(0xFF262A36)
}
internal object RiffDesktopType {
    val caption=12.sp
    val secondary=13.sp
    val control=15.sp
    val body=16.sp
}
