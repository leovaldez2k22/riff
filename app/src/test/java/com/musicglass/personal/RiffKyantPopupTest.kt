package com.musicglass.personal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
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

    @Test fun glassNoticeReadsProvidedOverlayBackdropInsteadOfHome() {
        lateinit var homeBackdrop: RiffBackdrop
        lateinit var overlayBackdrop: RiffBackdrop
        val snackbarData = object : SnackbarData {
            override val visuals = object : SnackbarVisuals {
                override val message = "Liked on YouTube Music"
                override val actionLabel: String? = null
                override val withDismissAction = false
                override val duration = SnackbarDuration.Short
            }
            override fun performAction() {}
            override fun dismiss() {}
        }
        compose.setContent {
            homeBackdrop = rememberRiffBackdrop()
            overlayBackdrop = rememberRiffBackdrop()
            CompositionLocalProvider(
                LocalRiffBackdrop provides homeBackdrop,
                LocalGlassStyle provides GlassStyle(),
            ) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().riffBackdropSource(overlayBackdrop))
                    GlassNotice(snackbarData, backdrop = overlayBackdrop)
                }
            }
        }
        compose.onNodeWithText("Liked on YouTube Music").assertIsDisplayed()
        assertEquals("notice reads the immediate overlay backdrop", 1, overlayBackdrop.kyantReaders)
        assertEquals("notice never falls back to Home's backdrop", 0, homeBackdrop.kyantReaders)
    }

    @Test fun frostedAlertDialogProvidesLocalBackdropInsteadOfHome() {
        lateinit var homeBackdrop: RiffBackdrop
        lateinit var homePageBackdrop: RiffBackdrop
        var innerRiff: RiffBackdrop? = null
        var innerPage: RiffBackdrop? = null
        compose.setContent {
            homeBackdrop = rememberRiffBackdrop()
            homePageBackdrop = rememberRiffBackdrop()
            val layer = rememberGraphicsLayer()
            val frosted = androidx.compose.runtime.remember(layer) { FrostedBackdrop(layer) }
            CompositionLocalProvider(
                LocalFrostedBackdrop provides frosted,
                LocalRiffBackdrop provides homeBackdrop,
                LocalPageBackdrop provides homePageBackdrop,
                LocalGlassStyle provides GlassStyle(),
            ) {
                FrostedAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Sound effects") },
                    text = {
                        innerRiff = LocalRiffBackdrop.current
                        innerPage = LocalPageBackdrop.current
                        Box(Modifier.size(48.dp).riffGlass(GlassRole.Card, backdrop = LocalPageBackdrop.current, kyant = true).testTag("dialog_glass"))
                    },
                    confirmButton = { TextButton(onClick = {}) { Text("Done") } },
                )
            }
        }
        compose.onNodeWithTag("dialog_glass").assertIsDisplayed()
        assertNotNull("dialog provides a local riff backdrop", innerRiff)
        assertNotNull("dialog provides a local page backdrop", innerPage)
        assertNotSame("dialog never leaks Home's riff backdrop", homeBackdrop, innerRiff)
        assertNotSame("dialog never leaks Home's page backdrop", homePageBackdrop, innerPage)
        assertEquals("Home's riff backdrop stays unread", 0, homeBackdrop.kyantReaders)
        assertEquals("Home's page backdrop stays unread", 0, homePageBackdrop.kyantReaders)
        assertEquals("dialog's local backdrop serves inner glass", 1, innerPage!!.kyantReaders)
    }

    @Test fun glassSheetProvidesLocalBackdropInsteadOfHome() {
        lateinit var homeBackdrop: RiffBackdrop
        lateinit var homePageBackdrop: RiffBackdrop
        var innerRiff: RiffBackdrop? = null
        var innerPage: RiffBackdrop? = null
        compose.setContent {
            homeBackdrop = rememberRiffBackdrop()
            homePageBackdrop = rememberRiffBackdrop()
            val layer = rememberGraphicsLayer()
            val frosted = androidx.compose.runtime.remember(layer) { FrostedBackdrop(layer) }
            CompositionLocalProvider(
                LocalFrostedBackdrop provides frosted,
                LocalRiffBackdrop provides homeBackdrop,
                LocalPageBackdrop provides homePageBackdrop,
                LocalGlassStyle provides GlassStyle(),
            ) {
                GlassSheet(onDismissRequest = {}) {
                    innerRiff = LocalRiffBackdrop.current
                    innerPage = LocalPageBackdrop.current
                    Box(Modifier.size(48.dp).riffGlass(GlassRole.Menu, backdrop = LocalRiffBackdrop.current, kyant = true).testTag("sheet_glass"))
                }
            }
        }
        compose.onNodeWithTag("sheet_glass").assertIsDisplayed()
        assertNotNull("sheet provides a local riff backdrop", innerRiff)
        assertNotNull("sheet provides a local page backdrop", innerPage)
        assertNotSame("sheet never leaks Home's riff backdrop", homeBackdrop, innerRiff)
        assertNotSame("sheet never leaks Home's page backdrop", homePageBackdrop, innerPage)
        assertEquals("Home's riff backdrop stays unread", 0, homeBackdrop.kyantReaders)
        assertEquals("Home's page backdrop stays unread", 0, homePageBackdrop.kyantReaders)
        assertEquals("sheet's local backdrop serves inner glass", 1, innerRiff!!.kyantReaders)
    }
}
