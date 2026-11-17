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

    @Test fun glassDefaultsMatchAndroidAndEveryCornerOfTheSettingsStaysInRange() {
        val style=desktopGlassStyle(GlassQuality.Full)
        assertEquals(1.5f,style.intensity);assertTrue(style.frosted);assertEquals(.10f,style.frostedIntensity)
        val android=File("../app/src/main/java/com/musicglass/personal/AccessibilitySettings.kt").readText().replace("\r\n","\n")
        for(line in listOf("internal const val FROSTED_GLASS_DEFAULT = true","internal const val FROSTED_INTENSITY_DEFAULT = .10f","internal const val GLASS_INTENSITY_DEFAULT = 1.5f"))
            assertTrue(android.contains(line),"Android still says: $line")
        for(intensity in listOf(0f,1.5f))for(frost in listOf(0f,1f,1.5f))for(frosted in listOf(true,false))for(quality in GlassQuality.entries)for(role in RiffGlassRole.entries) {
            val spec=RiffGlassRoles.of(role)
            for(value in listOf(spec.lensScale,spec.extraBlurDp,spec.rimWidth.value)) {
                assertTrue(value.isFinite(),"$role/$quality: finite $value");assertTrue(value>=0f,"$role/$quality: not negative $value")
            }
            assertTrue(spec.lensScale<=1f,"$role/$quality: lens ${spec.lensScale}")
            assertTrue(spec.extraBlurDp<=4f,"$role/$quality: extra blur ${spec.extraBlurDp}")
            val lens=glassLensFor(role,desktopGlassStyle(quality,intensity,frosted,frost))
            val blur=glassBlurFor(role,desktopGlassStyle(quality,intensity,frosted,frost))
            assertTrue(blur.isFinite()&&blur>=0f,"$role/$quality: blur $blur")
            lens?.let{assertTrue(it.first.isFinite()&&it.first>=0f&&it.second.isFinite()&&it.second>=0f,"$role/$quality: lens $it")}
        }
        assertEquals(1.5f,checkedGlassIntensity(99f));assertEquals(0f,checkedGlassIntensity(-1f));assertEquals(1.5f,checkedGlassIntensity(Float.NaN))
    }
}
