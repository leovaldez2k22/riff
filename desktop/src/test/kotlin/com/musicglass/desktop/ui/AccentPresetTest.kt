package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Test
import kotlin.test.*

/** R3.4 / PLAN 12.19: the eight accent presets, generated from the phone. */
class AccentPresetTest {
    /** WCAG relative luminance and contrast, as the phone's accessibility checks compute them. */
    private fun luminance(color:Color):Double {
        val argb=color.toArgb()
        fun channel(value:Int):Double {
            val c=(value and 0xFF)/255.0
            return if(c<=0.03928)c/12.92 else Math.pow((c+0.055)/1.055,2.4)
        }
        return .2126*channel(argb shr 16)+.7152*channel(argb shr 8)+.0722*channel(argb)
    }
    private fun ratio(a:Color,b:Color):Double {
        val x=luminance(a);val y=luminance(b)
        return (maxOf(x,y)+.05)/(minOf(x,y)+.05)
    }

    @Test fun eightPresetsInAndroidOrderWithRoseFirst() {
        assertEquals(listOf("rose","violet","blue","teal","green","amber","coral","silver"),AccentPreset.entries.map{it.key})
        assertEquals(0xFFFF5EAC,AccentPreset.Rose.ui)
        assertEquals(0xFFA98BFF,AccentPreset.Violet.ui)
    }

    @Test fun anUnknownKeyIsRose() {
        assertEquals(AccentPreset.Rose,AccentPreset.of("no-such-accent"))
        assertEquals(AccentPreset.Rose,AccentPreset.of(null))
        assertEquals(AccentPreset.Teal,AccentPreset.of("teal"))
    }

    @Test fun everyAccentReadsOnTheDarkSurfacesTheDesktopDrawsItOn() {
        // Appearance.kt: ui is "the app's accent (readable on Riff's dark surfaces)". The desktop never sets it as text
        // on white; artwork backgrounds are excluded. RiffContrast.text is the ordinary-text threshold Android requires.
        for(preset in AccentPreset.entries)for(surface in listOf(RiffColors.ink,RiffColors.raised)) {
            val r=ratio(Color(preset.ui),surface)
            assertTrue(r>=RiffContrast.text,"${preset.key} on $surface is %.2f:1".format(r))
        }
    }

    @Test fun aPrimaryGlassButtonsDarkLabelReadsOverAnyPage() {
        // Owner, 20 November 2026: Primary buttons are glass tinted with the accent. Over black and over white (the two
        // extremes the glass can show) the ink label must still read at the ordinary-text threshold.
        val a=RiffGlassButton.PRIMARY_TINT_ALPHA
        fun over(top:Color,under:Color)=Color(top.red*a+under.red*(1-a),top.green*a+under.green*(1-a),top.blue*a+under.blue*(1-a))
        for(preset in AccentPreset.entries)for(page in listOf(Color.Black,Color.White)) {
            val r=ratio(over(Color(preset.ui),page),RiffColors.ink)
            assertTrue(r>=4.5,"${preset.key} over $page: $r")
        }
    }
}
