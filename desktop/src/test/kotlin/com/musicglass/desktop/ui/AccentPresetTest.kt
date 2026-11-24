package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import org.junit.Test
import kotlin.test.*

/** R3.4 / PLAN 12.19 & Phase 15.2: the sixteen accent presets, Match artwork, Custom and OKLab matching. */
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

    @Test fun sixteenPresetsInPhoneOrderWithRoseFirst() {
        assertEquals(
            listOf(
                "rose","violet","blue","teal","green","amber","coral","silver",
                "crimson","orange","lime","mint","sky","indigo","magenta","gold",
            ),
            AccentPreset.entries.map{it.key},
        )
        assertEquals(0xFFFF5EAC,AccentPreset.Rose.ui)
        assertEquals(0xFFA98BFF,AccentPreset.Violet.ui)
        assertEquals(0xFFE5BE55,AccentPreset.Gold.ui)
        assertEquals(16,IconDesign.entries.size)
    }

    @Test fun anUnknownKeyIsRose() {
        assertEquals(AccentPreset.Rose,AccentPreset.of("no-such-accent"))
        assertEquals(AccentPreset.Rose,AccentPreset.of(null))
        assertEquals(AccentPreset.Teal,AccentPreset.of("teal"))
        assertEquals(AccentPreset.Indigo,AccentPreset.of("indigo"))
    }

    @Test fun everyAccentReadsOnTheDarkSurfacesTheDesktopDrawsItOn() {
        for(preset in AccentPreset.entries)for(surface in listOf(RiffColors.ink,RiffColors.raised)) {
            val r=ratio(Color(preset.ui),surface)
            assertTrue(r>=RiffContrast.text,"${preset.key} on $surface is %.2f:1".format(r))
        }
    }

    @Test fun aPrimaryGlassButtonsDarkLabelReadsOverAnyPage() {
        val a=RiffGlassButton.PRIMARY_TINT_ALPHA
        fun over(top:Color,under:Color)=Color(top.red*a+under.red*(1-a),top.green*a+under.green*(1-a),top.blue*a+under.blue*(1-a))
        for(preset in AccentPreset.entries)for(page in listOf(Color.Black,Color.White)) {
            val r=ratio(over(Color(preset.ui),page),RiffColors.ink)
            assertTrue(r>=4.5,"${preset.key} over $page: $r")
        }
    }

    @Test fun nearestPresetInOkLabMatchesExactAndCloseColours() {
        for(preset in AccentPreset.entries) {
            assertEquals(preset,nearestAccentPreset(preset.icon),"Exact icon match failed for ${preset.key}")
        }
        assertEquals(AccentPreset.Sky,nearestAccentPreset(0xFF35B8EE))
        assertEquals(AccentPreset.Orange,nearestAccentPreset(0xFFFF8424))
        assertEquals(AccentPreset.Silver,nearestAccentPreset(0xFFB8BCC6))
    }

    @Test fun matchArtworkAndCustomModesResolveReadablyAndRespectTintToggle() {
        val darkCustom=0xFF1A1B2E
        val customChoice=ColorChoice.Custom(darkCustom)
        assertTrue(ratio(readableAppAccent(Color(darkCustom)),RiffColors.raised)>=4.5)
        assertEquals(
            Color(AccentPreset.Rose.ui),
            resolvedDesktopAccent(AccentPreset.Violet.key,accentTint=false,accentMode=AccentMode.Custom.key,customAccentColor=darkCustom,artworkColor=Color(0xFF33AAFF)),
        )
        val artResolved=resolvedDesktopAccent(AccentPreset.Rose.key,accentTint=true,accentMode=AccentMode.MatchArtwork.key,customAccentColor=darkCustom,artworkColor=Color(0xFF204080))
        assertTrue(ratio(artResolved,RiffColors.raised)>=4.5)
        assertEquals(
            nearestAccentPreset(customChoice.argb),
            resolvedDesktopIconPreset(AccentPreset.Rose.key,AccentMode.Custom.key,customChoice.argb),
        )
        assertEquals(0xFF33AAFF,parseCustomAccentHex("#33aaff"))
        assertNull(parseCustomAccentHex("not-hex"))
    }

    @Test fun settingsStoreRoundTripsAccentModeCustomColourAndIconStyle() = runBlocking {
        val dir=Files.createTempDirectory("riff-accent-settings").toFile()
        try {
            val store=SettingsStore(dir)
            val updated=store.update {
                it.copy(
                    accent=AccentPreset.Indigo.key,
                    accentMode=AccentMode.Custom.key,
                    customAccentColor=0xFF42C8F5,
                    iconStyle=IconDesign.Duotone.key,
                )
            }
            assertEquals(AccentPreset.Indigo.key,updated.accent)
            assertEquals(AccentMode.Custom.key,updated.accentMode)
            assertEquals(0xFF42C8F5,updated.customAccentColor)
            assertEquals(IconDesign.Duotone.key,updated.iconStyle)

            val loaded=SettingsStore(dir).load() as SettingsLoad.Loaded
            val reloaded=loaded.settings
            assertEquals(AccentPreset.Indigo.key,reloaded.accent)
            assertEquals(AccentMode.Custom.key,reloaded.accentMode)
            assertEquals(0xFF42C8F5,reloaded.customAccentColor)
            assertEquals(IconDesign.Duotone.key,reloaded.iconStyle)
        } finally {
            dir.deleteRecursively()
        }
    }
}
