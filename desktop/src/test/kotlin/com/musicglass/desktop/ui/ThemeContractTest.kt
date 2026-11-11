package com.musicglass.desktop

import kotlin.test.*
import java.io.File
import androidx.compose.ui.graphics.toArgb

class ThemeContractTest {
    @Test fun semanticColorsMatchAndroidAndDesktopGeometryDoesNotOverrideTokens() {
        val android=File("../app/src/main/java/com/musicglass/personal/RiffApp.kt").readText()
        for((name,color) in listOf("Raised" to RiffColors.raised,"Muted" to RiffColors.muted,"RiffPink" to RiffColors.pink,"White" to RiffColors.white)) {
            val hex=Regex("internal val $name = Color\\(0x([0-9A-Fa-f]+)\\)").find(android)!!.groupValues[1].toLong(16).toInt()
            assertEquals(hex,color.toArgb(),name)
        }
        assertEquals(40f,RiffDesktop.desktopRowHeight.value);assertEquals(8f,RiffDesktop.scrollbarWidth.value)
        assertEquals(20f,RiffSpace.screenEdge.value)
    }
}
