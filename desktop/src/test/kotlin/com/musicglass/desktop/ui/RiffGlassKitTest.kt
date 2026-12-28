package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R4.2: the one glass family. Each role registers exactly one Kyant reader at Full and none at Solid, the lens
 * follows the quality, and the tokens are the phone's numbers.
 */
class RiffGlassKitTest {

    @Test fun glassKeepsTheSameContentSizeAcrossQualitiesAndAppliesCallerPaddingOnce() {
        for(quality in GlassQuality.entries) {
            var measured:androidx.compose.ui.unit.IntSize?=null
            val scene=ImageComposeScene(200,200,Density(1f),Dispatchers.Unconfined) {
                RiffTheme(true) {
                    val backdrop=rememberRiffBackdrop()
                    CompositionLocalProvider(LocalRiffBackdrop provides backdrop,
                        LocalGlassStyle provides desktopGlassStyle(quality)) {
                        Box(Modifier.size(100.dp).padding(10.dp).riffGlass(RiffGlassRole.Chrome)) {
                            Box(Modifier.fillMaxSize().onGloballyPositioned{measured=it.size})
                        }
                    }
                }
            }
            try { scene.render(0L).close();assertEquals(androidx.compose.ui.unit.IntSize(80,80),measured,"$quality") }
            finally { scene.close() }
        }
    }

    @Test fun theTokensAreThePhonesNumbers() {
        // kyant-phase6 DesignTokens.kt lines 118–190.
        assertEquals(64.dp, RiffLiquidSwitch.track.width); assertEquals(28.dp, RiffLiquidSwitch.track.height)
        assertEquals(40.dp, RiffLiquidSwitch.thumb.width); assertEquals(24.dp, RiffLiquidSwitch.thumb.height)
        assertEquals(20.dp, RiffLiquidSwitch.travel); assertEquals(2.dp, RiffLiquidSwitch.inset)
        assertEquals(8.dp, RiffLiquidSwitch.blur); assertEquals(5.dp, RiffLiquidSwitch.lensHeight)
        assertEquals(10.dp, RiffLiquidSwitch.lensAmount); assertEquals(4.dp, RiffLiquidSwitch.shadow)
        assertEquals(10.dp, RiffLiquidTabs.lensHeight); assertEquals(14.dp, RiffLiquidTabs.lensAmount)
        assertEquals(8.dp, RiffLiquidTabs.innerShadow); assertEquals(1.2f, RiffLiquidTabs.MAGNIFY)
        assertEquals(4.dp, RiffLiquidTabs.pillInset); assertEquals(16.dp, RiffLiquidTabs.barGrow)
        assertEquals(4.dp, RiffLiquidTabs.panelShift); assertEquals(24.dp, RiffLiquidTabs.copyLens)
        assertEquals(8.dp, RiffLiquidTabs.barGap)
        // Owner, 20 November 2026: the slider thumb is the phone's RiffGlassControl thumb, 30 by 20, 1.3 times held.
        assertEquals(6.dp, RiffLiquidSlider.track); assertEquals(30.dp, RiffLiquidSlider.thumb.width)
        assertEquals(20.dp, RiffLiquidSlider.thumb.height); assertEquals(8.dp, RiffLiquidSlider.blur)
        assertEquals(10.dp, RiffLiquidSlider.lensHeight); assertEquals(14.dp, RiffLiquidSlider.lensAmount)
        assertEquals(4.dp, RiffLiquidSlider.shadow); assertEquals(1.3f, RiffLiquidSlider.PRESSED_SCALE)
        assertEquals(28.dp, RiffGlassPopup.corner); assertEquals(28.dp, RiffMenu.corner)
        assertEquals(22.dp, RiffGlassRoles.menuBlur); assertEquals(230.dp, RiffMenu.minWidth); assertEquals(290.dp, RiffMenu.maxWidth)
        assertEquals(48.dp, RiffMenu.row); assertEquals(24.dp, RiffMenu.icon); assertEquals(20.dp, RiffMenu.edge)
        assertEquals(16.dp, RiffMenu.iconGap); assertEquals(16.dp, RiffMenu.dividerInset)
        // The phone's 1.0 menu is tinted black with a .16 rim (owner, 24 December 2026).
        assertEquals(0xFF000000.toInt(), RiffMenu.tint.toArgb())
        assertEquals(.72f, RiffMenu.tintAlpha); assertEquals(.16f, RiffMenu.rim.alpha, 5e-3f)
        assertEquals(1.dp, RiffMenu.rimWidth)
    }

    /** A floating surface (the rail, the player bar) is opaque, with or without a backdrop, and neutral outside the window. */
    @Test fun aFloatingSurfaceIsOpaque() {
        var drawn = false
        val scene = ImageComposeScene(120, 120, Density(1f), Dispatchers.Unconfined) {
            RiffTheme(false) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    androidx.compose.foundation.layout.Box(Modifier.size(80.dp).riffGlass(RiffGlassRole.Dock)) { drawn = true }
                }
            }
        }
        try {
            scene.render(0L).use { image ->
                val frame = javax.imageio.ImageIO.read(image.encodeToData()!!.use { it.bytes }.inputStream())
                assertEquals(RiffSolidSurface.floating.toArgb(), frame.getRGB(40, 40), "the dock is the opaque floating surface")
            }
        } finally { scene.close() }
        assertTrue(drawn, "the content composed")
    }
}
