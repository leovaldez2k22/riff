package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Recovery R4.2: the one glass family. Each role registers exactly one Kyant reader at Full and none at Solid, the lens
 * follows the quality, and the tokens are the phone's numbers.
 */
class RiffGlassKitTest {
    private fun style(quality: GlassQuality = GlassQuality.Full, intensity: Float = 1.5f, frosted: Boolean = true,
        frost: Float = .1f) = GlassStyle(intensity, frosted, frost, quality)

    /** The reader counts while a role is composed, as (shell readers, page readers); both are 0 after it leaves. */
    private fun readersAfterComposing(role: RiffGlassRole, quality: GlassQuality, readPage: Boolean = false): Pair<Int, Int> {
        var backdrop: RiffBackdrop? = null
        val scene = ImageComposeScene(200, 200, Density(1f), Dispatchers.Unconfined) {
            RiffTheme(false) {
                val b = rememberRiffBackdrop()
                backdrop = b
                CompositionLocalProvider(LocalRiffBackdrop provides b, LocalGlassStyle provides desktopGlassStyle(quality)) {
                    RiffGlassSurface(role, Modifier.size(100.dp), readPage = readPage, content = {})
                }
            }
        }
        val during = try { scene.render(0L).close(); backdrop!!.kyantReaders to backdrop!!.pageReaders } finally { scene.close() }
        assertEquals(0, backdrop!!.kyantReaders, "the shell reader count returns to 0 after the surface leaves")
        assertEquals(0, backdrop!!.pageReaders, "the page reader count returns to 0 after the surface leaves")
        return during
    }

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

    @Test fun everyRoleRegistersExactlyOneReaderAtFullAndNoneAtSolid() {
        for (role in RiffGlassRole.entries) {
            // A pop-up bends the page and the background under it, so it reads both layers.
            assertEquals(if (role == RiffGlassRole.Popup) 1 to 1 else 1 to 0, readersAfterComposing(role, GlassQuality.Full),
                "$role at Full reads its backdrop (a pop-up reads the page and the background, owner 20 November)")
            assertEquals(0 to 0, readersAfterComposing(role, GlassQuality.Solid), "$role at Solid reads nothing")
        }
    }

    @Test fun frostUsesLightweightSurfacesForHighCountRolesAndSkipsDockPageRecording() {
        for (role in listOf(RiffGlassRole.Card, RiffGlassRole.Chip, RiffGlassRole.Pill, RiffGlassRole.Field, RiffGlassRole.Control)) {
            assertTrue(usesLightweightGlass(role, GlassQuality.Frost), "$role should use lightweight glass at Frost")
            assertEquals(0 to 0, readersAfterComposing(role, GlassQuality.Frost), "$role at Frost registers zero backdrop readers")
        }
        assertEquals(1 to 0, readersAfterComposing(RiffGlassRole.Dock, GlassQuality.Frost, readPage = true),
            "Dock at Frost reads shell backdrop only so the stage is not re-recorded every frame")
        assertEquals(1 to 1, readersAfterComposing(RiffGlassRole.Dock, GlassQuality.Full, readPage = true),
            "Dock at Full still reads both shell and live page")
        assertEquals(1 to 1, readersAfterComposing(RiffGlassRole.Popup, GlassQuality.Frost),
            "Popup at Frost still blurs the live page behind it")
    }

    @Test fun theLensFollowsTheRoleAndTheQuality() {
        val full = style()
        assertEquals(1.5f * 16f to 1.5f * 32f, glassLensFor(RiffGlassRole.Chrome, full), "Chrome is the user's own bend")
        assertEquals(24f * .6f to 48f * .6f, glassLensFor(RiffGlassRole.Card, full), "Card is six tenths of it")
        assertEquals(RiffLiquidTabs.lensHeight.value to RiffLiquidTabs.lensAmount.value, glassLensFor(RiffGlassRole.Pill, full))
        assertEquals(RiffLiquidTabs.lensHeight.value to RiffLiquidTabs.lensAmount.value, glassLensFor(RiffGlassRole.Chip, full))
        assertNull(glassLensFor(RiffGlassRole.Field, full), "a field is flat")
        assertNotNull(glassLensFor(RiffGlassRole.Popup, full), "a pop-up bends")
        assertEquals(RiffLiquidSwitch.lensHeight.value to RiffLiquidSwitch.lensAmount.value, glassLensFor(RiffGlassRole.Control, full))
        for (role in RiffGlassRole.entries) {
            assertNull(glassLensFor(role, style(GlassQuality.Frost)), "$role has no lens at Frost")
            assertNull(glassLensFor(role, style(GlassQuality.Reduced)), "$role has no lens when reduced")
            assertNull(glassLensFor(role, style(GlassQuality.Solid)), "$role has no lens at Solid")
        }
    }

    @Test fun thePopupBlurFollowsTheUsersFrost() {
        // DesignTokens.kt in kyant-phase6: RiffMenu.blur = 22.dp at 100 % Frost, KyantProof.BLUR_BASE = 2f.
        assertEquals(RiffGlassRoles.menuBlur.value, glassBlurFor(RiffGlassRole.Popup, style(frost = .1f)), "default frost is 22 dp")
        assertEquals(KyantLook.BLUR_BASE, glassBlurFor(RiffGlassRole.Popup, style(frost = 0f)), "no frost is the base blur")
        assertEquals(4f, glassBlurFor(RiffGlassRole.Card, style(intensity = 0f, frost = 0f)), "Card is the base 2 plus 2")
        assertEquals(4.4f, glassBlurFor(RiffGlassRole.Chrome, style()), "the look is base 4.4")
        assertEquals(6.4f, glassBlurFor(RiffGlassRole.Card, style()), "base 4.4 plus 2")
        assertEquals(8.4f, glassBlurFor(RiffGlassRole.Field, style()), "base 4.4 plus 4")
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
        assertEquals(0xFF2A2C31.toInt(), RiffMenu.tint.toArgb())
        assertEquals(.72f, RiffMenu.tintAlpha); assertEquals(.10f, RiffMenu.rim.alpha, 5e-3f)
        assertEquals(1.dp, RiffMenu.rimWidth)
    }

    @Test fun aRoleWithoutABackdropFallsBackToSolid() {
        var readers = -1
        var drawn = false
        val scene = ImageComposeScene(120, 120, Density(1f), Dispatchers.Unconfined) {
            RiffTheme(false) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    // No LocalRiffBackdrop: a surface outside the shell must still draw an opaque card.
                    androidx.compose.foundation.layout.Box(Modifier.size(80.dp).riffGlass(RiffGlassRole.Card)) { drawn = true }
                }
            }
        }
        try {
            scene.render(0L).use { image ->
                val frame = javax.imageio.ImageIO.read(image.encodeToData()!!.use { it.bytes }.inputStream())
                assertEquals(RiffColors.raised.toArgb(), frame.getRGB(40, 40),
                    "the fallback is the role's solid colour")
            }
        } finally { scene.close() }
        assertTrue(drawn, "the content composed")
        assertEquals(-1, readers)
    }
}
