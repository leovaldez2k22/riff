package com.musicglass.personal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 7.1 and 7.2.1: the back button is Kyant glass over the page's background, and Riff's own capture stays off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
class RiffKyantBackdropTest {
    @get:Rule val compose = createComposeRule()

    @Test fun theBackButtonReadsThePageThroughKyantOnly() {
        lateinit var page: RiffBackdrop
        var style by mutableStateOf(GlassStyle())
        compose.setContent {
            page = rememberRiffBackdrop()
            CompositionLocalProvider(LocalPageBackdrop provides page, LocalGlassStyle provides style) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().riffBackdropSource(page))
                    BackHeading("Fixture", onBack = {})
                }
            }
        }
        compose.onNodeWithTag("back").assertHasClickAction()
        assertNotNull("every Riff backdrop carries a Kyant layer", page.kyant)
        assertEquals("one Kyant reader: the back button", 1, page.kyantReaders)
        assertEquals("Riff's own capture is not running for it", 0, page.readers)
        // Solid controls: Riff's opaque drawing, which reads no page at all.
        style = GlassStyle(quality = GlassQuality.Solid)
        compose.waitForIdle()
        assertEquals(0, page.kyantReaders); assertEquals(0, page.readers)
    }

    @Test fun anUnmovedCallSiteStillUsesRiffsCapture() {
        lateinit var page: RiffBackdrop
        compose.setContent {
            page = rememberRiffBackdrop()
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().riffBackdropSource(page))
                Box(Modifier.fillMaxSize().riffGlass(GlassRole.Card, backdrop = page))
            }
        }
        compose.waitForIdle()
        assertEquals(1, page.readers); assertEquals(0, page.kyantReaders)
    }
}
