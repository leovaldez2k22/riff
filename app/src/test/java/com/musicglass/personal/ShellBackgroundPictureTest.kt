package com.musicglass.personal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * M2: Look & feel drawn over the glow and over gradients, off-device, for the owner to look at
 * (build/reports/backgrounds). The settings row's choices are driven through their tags.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShellBackgroundPictureTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun picture(name: String) {
        compose.mainClock.advanceTimeBy(3_000)
        val view = compose.activity.findViewById<View>(android.R.id.content)
        val drawn = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        File("build/reports/backgrounds").apply { mkdirs() }.resolve("$name.png").outputStream().use { drawn.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `look and feel over the glow and two gradients`() {
        context.getSharedPreferences("accessibility_display", Context.MODE_PRIVATE).edit().clear().commit()
        val settings = AccessibilitySettings(context)
        compose.mainClock.autoAdvance = false
        val palette = mutableStateOf(ambientPalettes[0])
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides settings) {
                RiffTheme {
                    Box(Modifier.fillMaxSize()) {
                        ShellBackdrop(settings.background, { null }, palette)
                        LookSection(ShellModel(), 0.dp)
                    }
                }
            }
        }
        picture("look-glow")
        compose.onNodeWithTag("settings_background_gradient", useUnmergedTree = true).performClick()
        assertEquals(ShellBackground.Nightshade, settings.background)
        picture("look-nightshade")
        compose.onNodeWithTag("settings_background_lagoon", useUnmergedTree = true).performClick()
        assertEquals(ShellBackground.Lagoon, settings.background)
        picture("look-lagoon")
        compose.onNodeWithTag("settings_background_wash", useUnmergedTree = true).performClick()
        assertEquals(ShellBackground.Wash, settings.background)
        picture("look-wash-nothing-playing")
    }
}
