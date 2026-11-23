package com.musicglass.personal

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import com.kyant.backdrop.backdrops.emptyBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Owner, 13 Nov: Kyant's liquid switch, and the Kyant glass following the user's own glass settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
class RiffLiquidToggleTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun aScreenReaderHearsASwitchAndCanFlipIt() {
        // Solid quality: the same switch without the GPU capture, which Robolectric cannot draw.
        val settings = AccessibilitySettings(context)
        var flips = 0
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides settings, LocalGlassStyle provides SOLID, LocalMotionPolicy provides STILL) {
                var on by remember { mutableStateOf(false) }
                RiffLiquidToggle(on, { on = it; flips++ }, emptyBackdrop(), "Fixture switch")
            }
        }
        val node = compose.onNodeWithTag("liquid_toggle")
        val config = node.fetchSemanticsNode().config
        assertEquals(Role.Switch, config[SemanticsProperties.Role])
        assertEquals(ToggleableState.Off, config[SemanticsProperties.ToggleableState])
        assertEquals(listOf("Fixture switch"), config[SemanticsProperties.ContentDescription])
        node.performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(1, flips)
        assertEquals(ToggleableState.On, node.fetchSemanticsNode().config[SemanticsProperties.ToggleableState])
    }

    /** 7.2.2: in a settings row the row is the one switch; a tap flips once, a drag across the thumb flips once. */
    @Test fun aSettingsRowWithKyantsSwitchFlipsOncePerTapAndPerDrag() {
        val settings = AccessibilitySettings(context)
        var flips = 0
        var on by mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides settings, LocalGlassStyle provides SOLID, LocalMotionPolicy provides STILL) {
                SettingsToggleRow("Fixture row", on, { on = it; flips++ }, Icons.Rounded.Check, "fixture_row")
            }
        }
        val switches = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).fetchSemanticsNodes()
        assertEquals("the switch adds no second switch for a screen reader", 1, switches.size)
        compose.onNodeWithTag("fixture_row").performClick()
        compose.waitForIdle()
        assertEquals(1, flips); assertTrue(on)
        // Drag the thumb from the right end of the row back to the left, well past the touch slop.
        compose.onNodeWithTag("fixture_row").performTouchInput {
            down(centerRight.copy(x = right - 40f)); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(-12f, 0f)) }; up()
        }
        compose.waitForIdle()
        assertEquals("the drag flips it once and the row does not also take it as a tap", 2, flips); assertTrue(!on)
    }

    @Test fun theGlassFollowsTheUsersIntensityAndFrost() {
        val defaults = kyantGlassLook(intensity = 1.5f, frosted = true, frost = .1f)
        assertEquals(24f, defaults.heightDp, 1e-4f); assertEquals(48f, defaults.amountDp, 1e-4f)
        assertEquals(2f + .1f * 24f, defaults.blurDp, 1e-4f)
        val plain = kyantGlassLook(intensity = 0f, frosted = false, frost = 1.5f)
        assertEquals("no bend at 0 %, and frost off means only the base blur", KyantGlassLook(2f, 0f, 0f), plain)
        val bad = kyantGlassLook(Float.NaN, true, Float.POSITIVE_INFINITY)
        assertTrue(bad.heightDp == 0f && bad.blurDp == 2f)
    }

    private companion object {
        val SOLID = GlassStyle(quality = GlassQuality.Solid)
        val STILL = MotionPolicy(reduced = true, scale = 1f)
    }
}
