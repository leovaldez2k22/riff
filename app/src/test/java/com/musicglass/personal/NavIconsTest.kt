package com.musicglass.personal

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NavIconsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun allFiveTabsHaveDistinctTwoToneVectorsOn32Grid() {
        val tabs = listOf("Home", "Podcasts", "Radio", "Library", "Search")
        val vectors = tabs.map(NavIcons::forTab)
        assertEquals(tabs.size, vectors.toSet().size)
        vectors.forEach { icon ->
            assertEquals(32f, icon.viewportWidth, 0f)
            assertEquals(32f, icon.viewportHeight, 0f)
            assertEquals(RiffSpace.icon, icon.defaultWidth)
            assertEquals(RiffSpace.icon, icon.defaultHeight)
            assertTrue("expected non-empty paths for ${icon.name}", icon.root.size > 0)
        }
        assertSame(NavIcons.Search, NavIcons.forTab("Unknown"))
    }

    @Test fun navFaceDrawsEachTabInRestAndPinkLensTint() {
        compose.setContent {
            val settings = AccessibilitySettings(LocalContext.current)
            CompositionLocalProvider(LocalAccessibilitySettings provides settings) {
                NavFace("Home", tint = null, showLabel = true)
                NavFace("Podcasts", tint = Pink, showLabel = true)
                NavFace("Radio", tint = null, showLabel = true)
                NavFace("Library", tint = Pink, showLabel = true)
                NavFace("Search", tint = Pink, showLabel = false)
            }
        }
        compose.onNodeWithText("Home").assertExists()
        compose.onNodeWithText("Podcasts").assertExists()
        compose.onNodeWithText("Radio").assertExists()
        compose.onNodeWithText("Library").assertExists()
    }
}
