package com.musicglass.personal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 8.1 and 8.2: pop-outs are Kyant glass over the app's window, lined up by screen positions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
class RiffKyantPopupTest {
    @get:Rule val compose = createComposeRule()

    @Test fun theSourceIsPlacedByScreenPositionsNotWindowOnes() {
        // The app's window at the screen's top left, a menu 40 px across and 300 px down: the app is drawn 40 left, 300 up.
        assertEquals(Offset(-40f, -300f), screenOffset(source = Offset.Zero, glass = Offset(40f, 300f)))
        assertEquals("a dialog in an inset window", Offset(-10f, -20f), screenOffset(source = Offset(0f, 80f), glass = Offset(10f, 100f)))
    }

    @Test fun aPopOutReadsTheAppOnlyWhileShownAndSolidStillWorks() {
        lateinit var frosted: FrostedBackdrop
        var shown by mutableStateOf(true)
        var style by mutableStateOf(GlassStyle())
        compose.setContent {
            val layer = rememberGraphicsLayer()
            frosted = androidx.compose.runtime.remember { FrostedBackdrop(layer) }
            CompositionLocalProvider(LocalFrostedBackdrop provides frosted, LocalGlassStyle provides style) {
                Box(Modifier.fillMaxSize().frostedBackdropSource(frosted)) {
                    if (shown) Box(Modifier.size(200.dp).frostedPopupBackground().testTag("panel"))
                }
            }
        }
        compose.onNodeWithTag("panel").assertIsDisplayed()
        assertEquals("the menu's glass records the app", 1, frosted.readers)
        style = GlassStyle(quality = GlassQuality.Solid)
        compose.waitForIdle()
        compose.onNodeWithTag("panel").assertIsDisplayed()
        shown = false
        compose.waitForIdle()
        assertEquals("closed: the app stops recording for it", 0, frosted.readers)
    }
}
