package com.musicglass.personal

import org.junit.Assert.assertFalse
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** M2: the page background's choices, their keys (the desktop's), the gradients' meshes and the wash's darkening. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [36])
class ShellBackgroundTest {
    @Test fun `the keys are the desktop's but for black, an unknown one is the dark glow, and each gradient is a full 6x6 mesh`() {
        assertEquals(listOf("black", "wash", "glow", "nightshade", "aurora", "ember", "lagoon", "orchid", "sunset", "forest", "wine", "glacier"),
            ShellBackground.entries.map { it.key })
        assertEquals(ShellBackground.Glow, ShellBackground.of(null)); assertEquals(ShellBackground.Glow, ShellBackground.of("neon")); assertEquals(ShellBackground.Black, ShellBackground.of("black")); assertEquals(ShellBackground.Glow, ShellBackground.of("glow"))
        assertEquals(ShellBackground.Lagoon, ShellBackground.of("lagoon"))
        assertEquals(9, ShellBackground.gradients.size)
        for (gradient in ShellBackground.gradients) {
            val mesh = gradient.mesh!!
            assertEquals(gradient.key, BACKDROP_GRID * BACKDROP_GRID, mesh.size)
            assertTrue(gradient.key, mesh.all { it ushr 24 == 0xFF })
        }
        assertEquals(null, ShellBackground.Wash.mesh); assertEquals(null, ShellBackground.Glow.mesh)
    }

    @Test fun `every gradient keeps white text readable without being darkened, and a white cover's wash is darkened to the limit`() {
        for (gradient in ShellBackground.gradients) {
            val mesh = gradient.mesh!!
            assertEquals(gradient.key, 0f, washScrim(mesh, minimum = 0f), 0f)
            assertTrue(gradient.key, mesh.map(::backdropLight).average() <= WASH_MEAN_LIGHT)
        }
        val white = IntArray(36) { 0xFFFFFFFF.toInt() }
        val scrim = washScrim(white)
        assertTrue(scrim > WASH_MIN_SCRIM)
        val left = (255 * (1f - scrim)).toInt()
        assertTrue(backdropLight((left shl 16) or (left shl 8) or left) <= WASH_MEAN_LIGHT + .002f)
        assertEquals(WASH_MIN_SCRIM, washScrim(IntArray(36) { 0xFF000000.toInt() }), 0f)
    }

    @Test fun `the choice is kept, and Gradient brings back the last gradient`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = AccessibilitySettings(context)
        assertEquals("Dark glow where nothing was chosen", ShellBackground.Glow, settings.background); assertFalse(BlackPages.on); assertEquals(ShellBackground.Nightshade, settings.lastGradient)
        settings.updateBackground(ShellBackground.Black); assertTrue(BlackPages.on); assertEquals("A black chosen stays black", ShellBackground.Black, AccessibilitySettings(context).background)
        settings.updateBackground(ShellBackground.Ember); assertFalse("Pages take the colour of their cover again", BlackPages.on); settings.updateBackground(ShellBackground.Wash)
        val again = AccessibilitySettings(context)
        assertEquals(ShellBackground.Wash, again.background); assertEquals(ShellBackground.Ember, again.lastGradient)
    }

    @Test fun `smoothMeshBitmap upsamples a 6x6 mesh to high resolution`() {
        val bmp = smoothMeshBitmap(ShellBackground.Nightshade.mesh!!)
        try {
            assertEquals(SMOOTH_MESH_PX, bmp.width)
            assertEquals(SMOOTH_MESH_PX, bmp.height)
            assertTrue(bmp.getPixel(SMOOTH_MESH_PX / 2, SMOOTH_MESH_PX / 2) ushr 24 == 0xFF)
        } finally {
            bmp.recycle()
        }
    }
}
