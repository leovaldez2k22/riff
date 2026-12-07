@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageGroundAndFadesTest {
    @Test fun pageToneMeetsContrastFloorsAndLiftsBlackCovers() {
        val samples = listOf(Color.White, Color(0xFFFFE044), Color(0xFF42A5F5), Color(0xFF8C2D19), Color.Black)
        for (cover in samples) {
            val std = pageTone(cover, RiffPageColour.CONTRAST)
            assertTrue(
                pageContrastRatio(RiffPageColour.dim.compositeOver(std), std) >= RiffPageColour.CONTRAST - 0.05,
                "default pageTone for $cover must reach 4.5:1",
            )
            val deep = pageTone(cover, RiffPageColour.DEEP)
            assertTrue(
                pageContrastRatio(RiffPageColour.dim.compositeOver(deep), deep) >= RiffPageColour.DEEP - 0.05,
                "artist DEEP pageTone for $cover must reach 8.4:1",
            )
            val encore = pageTone(cover, RiffPageColour.ENCORE)
            assertTrue(
                pageContrastRatio(RiffPageColour.dim.compositeOver(encore), encore) >= RiffPageColour.ENCORE - 0.05,
                "encore pageTone for $cover must reach 6.0:1",
            )
        }
        val liftedBlack = pageTone(Color.Black, RiffPageColour.CONTRAST)
        assertTrue(
            maxOf(liftedBlack.red, liftedBlack.green, liftedBlack.blue) > 0.05f,
            "black cover lifts to dark grey via Oklab lerp so buttons stand out: $liftedBlack",
        )
        val shade = coverShade(Color.White)
        val grounded = Color.Black.copy(alpha = shade.alpha).compositeOver(Color.White)
        assertTrue(pageContrastRatio(RiffPageColour.dim.compositeOver(grounded), grounded) >= RiffPageColour.CONTRAST)
    }

    @Test fun resolvePageGroundHandlesAllFourGroundModes() {
        assertNull(resolvePageGround(PageGroundSpec.DarkGlow).color)
        assertEquals(0f, resolvePageGround(PageGroundSpec.DarkGlow).bottomShadeAlpha)

        val fixed = resolvePageGround(PageGroundSpec.FixedTone(RiffPageColour.downloadsTeal))
        assertEquals(RiffPageColour.downloadsTeal, fixed.color)
        assertEquals(0f, fixed.bottomShadeAlpha)

        val cover = resolvePageGround(PageGroundSpec.CoverTone(Color(0xFF6B3A2A), RiffPageColour.DEEP))
        assertNotNull(cover.color)
        assertEquals(0f, cover.bottomShadeAlpha)

        val mood = resolvePageGround(PageGroundSpec.MoodTint(Color(0xFF3E6A88)))
        assertNotNull(mood.color)
        assertEquals(0.30f, mood.bottomShadeAlpha)
    }

    @Test fun glowAlphasMatchShellCss() {
        assertEquals(0.74f, GlowAlpha.top)
        assertEquals(0.42f, GlowAlpha.middle)
        assertEquals(0.62f, GlowAlpha.accent)
        assertEquals(0.58f, GlowAlpha.right)
        assertEquals(0.36f, GlowAlpha.veil)
        assertEquals(0.53f, RiffRedesignShell.glowVerticalEnd)
    }

    @Test fun topFadeAppearsOnlyWhenScrolledAndBottomFadeDarkensLower150Dp() {
        fun sampleChannel(scrolled: Boolean, showBottom: Boolean, y: Int): Int {
            val scene = ImageComposeScene(400, 400, Density(1f), Dispatchers.Unconfined) {
                RiffTheme(true) {
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        PageEdgeFades(scrolled = scrolled, showBottomFade = showBottom)
                    }
                }
            }
            return try {
                repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
                val bytes = scene.render(100_000_000L).use { it.encodeToData()!!.use { d -> d.bytes } }
                val img = javax.imageio.ImageIO.read(bytes.inputStream())
                (img.getRGB(200, y) shr 16) and 0xff
            } finally {
                scene.close()
            }
        }

        // At top (not scrolled), y = 2 stays pure white (no top fade); bottom y = 398 is darkened ~62% (~97/255).
        assertEquals(255, sampleChannel(scrolled = false, showBottom = true, y = 2), "no top fade at scroll 0")
        val bottomAtEdge = sampleChannel(scrolled = false, showBottom = true, y = 398)
        assertTrue(bottomAtEdge in 85..115, "bottom fade darkens lower edge by ~62%: got $bottomAtEdge")
        assertEquals(255, sampleChannel(scrolled = false, showBottom = false, y = 398), "bottom fade hides when off")

        // When scrolled, y = 2 is darkened ~72% (~71/255), while y = 120 (past 96 dp) stays untouched.
        val topAtEdge = sampleChannel(scrolled = true, showBottom = false, y = 2)
        assertTrue(topAtEdge in 60..85, "top fade darkens upper edge by ~72% when scrolled: got $topAtEdge")
        assertEquals(255, sampleChannel(scrolled = true, showBottom = false, y = 120), "top fade ends by 96 dp")
    }
}
