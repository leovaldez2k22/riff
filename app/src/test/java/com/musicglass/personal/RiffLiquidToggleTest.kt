package com.musicglass.personal

import android.content.Context
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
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

    /** Owner, 25 December: the thumb goes with the finger, and a list still scrolls from it. */
    @Test fun aFingerThatScrollsFromTheSwitchLeavesItAsItIs() {
        var asked = 0
        lateinit var scroll: ScrollState
        compose.setContent {
            CompositionLocalProvider(LocalGlassStyle provides SOLID, LocalMotionPolicy provides STILL) {
                scroll = rememberScrollState()
                Column(Modifier.size(200.dp).verticalScroll(scroll)) {
                    GlassSwitch(false, Modifier.testTag("fixture_switch")) { asked++ }
                    Spacer(Modifier.height(900.dp))
                }
            }
        }
        // Up the page first, and then swaying further to the side than the switch is long.
        compose.onNodeWithTag("fixture_switch").performTouchInput {
            down(center); repeat(6) { moveBy(Offset(1f, -14f)) }; repeat(8) { moveBy(Offset(14f, -2f)) }; up()
        }
        compose.waitForIdle()
        assertEquals("scrolling is not a drag of the thumb", 0, asked); assertTrue("the list went with the finger", scroll.value > 0)
    }

    @Test fun fromRightToLeftTheThumbIsDraggedTheOtherWay() {
        val asked = ArrayList<Boolean>()
        compose.setContent {
            CompositionLocalProvider(LocalGlassStyle provides SOLID, LocalMotionPolicy provides STILL, LocalLayoutDirection provides LayoutDirection.Rtl) {
                var on by remember { mutableStateOf(false) }
                GlassSwitch(on, Modifier.testTag("fixture_switch")) { on = it; asked += it }
            }
        }
        fun drag(x: Float) { compose.onNodeWithTag("fixture_switch").performTouchInput { down(center); repeat(10) { moveBy(Offset(x, 0f)) }; up() }; compose.waitForIdle() }
        drag(12f); assertEquals("off lies at the right here", emptyList<Boolean>(), asked)
        drag(-12f); assertEquals(listOf(true), asked)
        drag(12f); assertEquals(listOf(true, false), asked)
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
