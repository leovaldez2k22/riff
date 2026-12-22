package com.musicglass.personal

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Feature 1: the glass's numbers per role, the settings over them, and the quality levels. */
class RiffGlassTest {
    @Test fun theStartingValuesAreThePlans() {
        val bar = glassSpec(GlassRole.Bar, GlassStyle())
        assertEquals(2f, bar.blur); assertEquals(20f, bar.rim); assertEquals(36f, bar.bend); assertEquals(1f, bar.dispersion)
        val lens = glassSpec(GlassRole.Lens, GlassStyle())
        // The owner's video (30 Oct): the tab bar's lens is clear and bends at its rim.
        assertEquals(0f, lens.blur); assertEquals(12f, lens.bend); assertEquals(3f, lens.dispersion); assertEquals(Color.Transparent, lens.tint)
        val menu = glassSpec(GlassRole.Menu, GlassStyle())
        assertEquals(20f, menu.blur); assertEquals(0f, menu.depth); assertEquals(.25f, menu.tint.alpha, .01f)
    }

    @Test fun intensityBendsMoreOrLess() {
        assertEquals(18f, glassSpec(GlassRole.Bar, GlassStyle(intensity = .5f)).bend)
        assertEquals(54f, glassSpec(GlassRole.Bar, GlassStyle(intensity = 1.5f)).bend)
        assertEquals("never past 1.5", 54f, glassSpec(GlassRole.Bar, GlassStyle(intensity = 9f)).bend)
    }

    @Test fun frostedBlursAndTintsButNotTheLens() {
        val frosted = glassSpec(GlassRole.Bar, GlassStyle(frosted = true))
        assertEquals(16f, frosted.blur); assertEquals(.16f, frosted.tint.alpha, .01f)
        assertEquals(0f, glassSpec(GlassRole.Lens, GlassStyle(frosted = true)).blur)
    }

    @Test fun qualityLevels() {
        val frost = glassSpec(GlassRole.Bar, GlassStyle(quality = GlassQuality.Frost))
        assertFalse(frost.lens); assertTrue(frost.blur >= 12f)
        assertEquals("the drag lens stays clear", 0f, glassSpec(GlassRole.Lens, GlassStyle(quality = GlassQuality.Frost)).blur)
        assertEquals(GlassQuality.Solid, glassQuality(36, solid = true))
        assertEquals(GlassQuality.Frost, glassQuality(31, solid = false))
        assertEquals("Android 11 cannot blur", GlassQuality.Solid, glassQuality(30, solid = false))
        // Heat and battery saver no longer change the glass (owner, 13 Nov): only Solid controls and Android 12 do.
        assertEquals(GlassQuality.Full, glassQuality(36, solid = false))
        assertEquals(GlassQuality.Full, glassQuality(33, solid = false))
        assertEquals("Light effects frost and do not bend", GlassQuality.Frost, glassQuality(36, solid = false, light = true))
        assertEquals(GlassQuality.Solid, glassQuality(36, solid = true, light = true))
    }

    @Test fun theGlassReadsFarEnoughForItsBlur() {
        assertEquals(2f, glassReach(0f))
        // Android's sigma for a 20 px radius is 12.05 px: three of them, and two more pixels.
        assertEquals(39f, glassReach(20f))
    }
}
