package com.musicglass.personal

import android.app.Application
import android.content.ComponentName
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xhdpi")
class ChromeCollapseTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setup() {
        shadowOf(context as Application).declareComponentUnbindable(ComponentName(context, SolverService::class.java))
        context.getSharedPreferences("accessibility_display", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private val track = PlaybackUiState(
        ready = true,
        playing = true,
        wantsPlayback = true,
        mediaId = "yt:collapse001",
        title = "A Very Long Track Title That Needs Clean Ellipsis Truncation",
        artist = "An Equally Long Artist Name For Compact Dock Verification",
        durationMs = 210_000,
        source = "YouTube Music",
        index = 0,
        queue = listOf(
            QueueEntry("yt:collapse001", "A Very Long Track Title That Needs Clean Ellipsis Truncation", "Artist One", queueId = "q1"),
            QueueEntry("yt:collapse002", "Second Song", "Artist Two", queueId = "q2"),
        ),
    )

    // ---- Pure geometry math

    @Test
    fun geometryInterpolatesCleanlyFromTwoRowsToSingleInlineRow() {
        val rowWidth = 380f
        val miniH = 62f
        val navH = 64f
        val gap = 8f

        val expanded = chromeCollapseLayout(rowWidth, miniH, navH, gap, 0f)
        assertEquals(rowWidth - navH - gap, expanded.leftNavWidth, .01f)
        assertEquals(rowWidth, expanded.miniWidth, .01f)
        assertEquals(miniH, expanded.miniHeight, .01f)
        assertEquals(0f, expanded.miniX, .01f)
        assertEquals(miniH + gap, expanded.navY, .01f)
        assertEquals(miniH + gap + navH, expanded.totalHeight, .01f)
        assertEquals(1f, expanded.expandedTabsAlpha, .001f)
        assertEquals(0f, expanded.collapsedIconAlpha, .001f)
        assertEquals(1f, expanded.skipButtonFraction, .001f)

        val mid = chromeCollapseLayout(rowWidth, miniH, navH, gap, .5f)
        assertTrue(mid.leftNavWidth > navH && mid.leftNavWidth < expanded.leftNavWidth)
        assertTrue(mid.miniWidth < rowWidth && mid.miniWidth > rowWidth - 2f * navH - 2f * gap)
        assertTrue(mid.totalHeight > navH && mid.totalHeight < expanded.totalHeight)
        assertEquals(0f, mid.expandedTabsAlpha, .001f)
        assertEquals(0f, mid.skipButtonFraction, .001f)

        val collapsed = chromeCollapseLayout(rowWidth, miniH, navH, gap, 1f)
        assertEquals(navH, collapsed.leftNavWidth, .01f)
        assertEquals(navH, collapsed.leftNavHeight, .01f)
        assertEquals(navH + gap, collapsed.miniX, .01f)
        assertEquals(rowWidth - 2f * navH - 2f * gap, collapsed.miniWidth, .01f)
        assertEquals(navH, collapsed.miniHeight, .01f)
        assertEquals(0f, collapsed.navY, .01f)
        assertEquals(0f, collapsed.miniY, .01f)
        assertEquals(navH, collapsed.totalHeight, .01f)
        assertEquals(rowWidth, collapsed.leftNavWidth + gap + collapsed.miniWidth + gap + collapsed.searchSize, .01f)
        assertEquals(0f, collapsed.expandedTabsAlpha, .001f)
        assertEquals(1f, collapsed.collapsedIconAlpha, .001f)
        assertEquals(0f, collapsed.skipButtonFraction, .001f)
    }

    @Test
    fun collapsedNavTabFallsBackToLastMainTabWhenSearchActive() {
        assertEquals("Home", collapsedNavTabName("Home", "Library"))
        assertEquals("Radio", collapsedNavTabName("Radio", "Home"))
        assertEquals("Library", collapsedNavTabName("Search", "Library"))
        assertEquals("Home", collapsedNavTabName("Search", ""))
    }

    // ---- Scroll controller

    @Test
    fun controllerCollapsesOnDownwardScrollPastThresholdAndExpandsOnUpwardScroll() {
        val controller = ChromeCollapseController(collapseThresholdPx = 100f, expandThresholdPx = 60f)
        assertFalse(controller.collapsed)

        // Sub-threshold downward scroll does not collapse.
        controller.onScroll(consumedX = 0f, consumedY = -40f)
        assertFalse(controller.collapsed)

        // Horizontal carousel swipe is ignored.
        controller.onScroll(consumedX = -150f, consumedY = -70f)
        assertFalse(controller.collapsed)

        // Crossing threshold collapses.
        controller.onScroll(consumedX = 0f, consumedY = -65f)
        assertTrue(controller.collapsed)

        // Small upward jitter stays collapsed.
        controller.onScroll(consumedX = 0f, consumedY = 25f)
        assertTrue(controller.collapsed)

        // Crossing upward threshold expands.
        controller.onScroll(consumedX = 0f, consumedY = 40f)
        assertFalse(controller.collapsed)
    }

    @Test
    fun controllerExpandsOnTopOfListUpwardOverscrollAndResetsWhenDisabled() {
        val controller = ChromeCollapseController(collapseThresholdPx = 80f, expandThresholdPx = 50f)
        controller.connection.onPostScroll(
            consumed = Offset(0f, -90f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput,
        )
        assertTrue(controller.collapsed)

        // User pulls down at top of list (available.y > 0, consumed.y == 0) -> expands cleanly.
        controller.connection.onPostScroll(
            consumed = Offset.Zero,
            available = Offset(0f, 55f),
            source = NestedScrollSource.UserInput,
        )
        assertFalse(controller.collapsed)

        // Collapse again, then disable via Settings -> immediately restores expanded state.
        controller.onScroll(0f, -90f)
        assertTrue(controller.collapsed)
        controller.enabled = false
        assertFalse(controller.collapsed)
        controller.onScroll(0f, -200f)
        assertFalse(controller.collapsed)
    }

    // ---- Settings persistence

    @Test
    fun collapseBottomBarSettingDefaultsToEnabledAndPersists() {
        val settings = AccessibilitySettings(context)
        assertTrue("collapseBottomBar should be enabled by default", settings.collapseBottomBar)

        settings.updateCollapseBottomBar(false)
        assertFalse(settings.collapseBottomBar)

        val reloaded = AccessibilitySettings(context)
        assertFalse(reloaded.collapseBottomBar)

        reloaded.updateCollapseBottomBar(true)
        settings.reload()
        assertTrue(settings.collapseBottomBar)
    }

    // ---- Compose UI: ChromeBar morph & LookSection toggle

    @Test
    fun chromeBarMorphsBetweenStackedTwoRowsAndDockedCompactSingleRow() {
        val model = ShellModel()
        val player = RecordingGateway(track)
        var collapsed by mutableStateOf(false)
        var expandCalls = 0
        compose.setContent {
            CompositionLocalProvider(
                LocalAccessibilitySettings provides AccessibilitySettings(context),
                LocalMotionPolicy provides MotionPolicy(reduced = true, scale = 1f),
            ) {
                RiffTheme {
                    Box(Modifier.fillMaxSize()) {
                        ChromeBar(
                            model = model,
                            compact = true,
                            playback = player.gateway,
                            modifier = Modifier.align(Alignment.BottomCenter),
                            bottomInset = 0f,
                            miniMorph = { 0f },
                            miniDragging = false,
                            onMiniDrag = { _, _ -> },
                            onMiniRelease = {},
                            onMiniBounds = {},
                            onMiniElementBounds = { _, _ -> },
                            onNotice = {},
                            showMini = true,
                            collapsed = collapsed,
                            onExpandNav = { expandCalls++; collapsed = false },
                        )
                    }
                }
            }
        }

        // Expanded state: mini player stacked above full nav pill, both Play and Skip visible.
        compose.onNodeWithTag("mini_player").assertIsDisplayed()
        compose.onNodeWithTag("mini_play").assertIsDisplayed()
        compose.onNodeWithTag("mini_next").assertIsDisplayed()
        compose.onNodeWithTag("tab_home").assertIsDisplayed()
        compose.onNodeWithTag("tab_library").assertIsDisplayed()
        compose.onNodeWithTag("nav_search").assertIsDisplayed()
        compose.onNodeWithTag("nav_collapsed_expand").assertDoesNotExist()

        val expandedMini = compose.onNodeWithTag("mini_player").getUnclippedBoundsInRoot()
        val expandedNav = compose.onNodeWithTag("navigation").getUnclippedBoundsInRoot()
        assertTrue("expanded mini should sit above nav bar", expandedMini.bottom < expandedNav.top)
        assertTrue("expanded nav should be much wider than its height", expandedNav.right - expandedNav.left > 200.dp)

        // Collapse: left nav shrinks to circle, mini docks inline between left circle and Search, skip hides.
        compose.runOnIdle { collapsed = true }
        compose.waitForIdle()

        compose.onNodeWithTag("mini_player").assertIsDisplayed()
        compose.onNodeWithTag("mini_play").assertIsDisplayed()
        compose.onNodeWithTag("mini_next").assertDoesNotExist()
        compose.onNodeWithTag("tab_home").assertDoesNotExist()
        compose.onNodeWithTag("nav_collapsed_expand").assertIsDisplayed()
        compose.onNodeWithTag("nav_search").assertIsDisplayed()

        val dockedMini = compose.onNodeWithTag("mini_player").getUnclippedBoundsInRoot()
        val collapsedNav = compose.onNodeWithTag("navigation").getUnclippedBoundsInRoot()
        val searchCircle = compose.onNodeWithTag("nav_search").getUnclippedBoundsInRoot()

        val navWidth = collapsedNav.right - collapsedNav.left
        val navHeight = collapsedNav.bottom - collapsedNav.top
        assertEquals("collapsed left nav should be circular", navHeight.value, navWidth.value, 1f)
        assertEquals("docked mini should share bottom row top edge", collapsedNav.top.value, dockedMini.top.value, 1f)
        assertEquals("docked mini should share bottom row bottom edge", collapsedNav.bottom.value, dockedMini.bottom.value, 1f)
        assertTrue("docked mini sits to the right of left nav circle", dockedMini.left >= collapsedNav.right + 6.dp)
        assertTrue("docked mini sits to the left of right search circle", dockedMini.right <= searchCircle.left - 6.dp)
        assertTrue("docked mini narrows horizontally", (dockedMini.right - dockedMini.left) < (expandedMini.right - expandedMini.left))

        // Tapping the collapsed nav circle expands back to two rows.
        compose.onNodeWithTag("nav_collapsed_expand").performClick()
        compose.waitForIdle()
        assertEquals(1, expandCalls)
        assertFalse(collapsed)
        compose.onNodeWithTag("mini_next").assertIsDisplayed()
        compose.onNodeWithTag("tab_home").assertIsDisplayed()
    }

    @Test
    fun lookSectionRendersAndTogglesCollapseBottomBarSetting() {
        val model = ShellModel()
        val settings = AccessibilitySettings(context)
        compose.setContent {
            CompositionLocalProvider(
                LocalAccessibilitySettings provides settings,
                LocalMotionPolicy provides MotionPolicy(reduced = true, scale = 1f),
            ) {
                RiffTheme {
                    Box(Modifier.fillMaxSize()) {
                        LookSection(model, 0.dp)
                    }
                }
            }
        }

        val toggle = compose.onNodeWithTag("settings_collapse_bottom_bar")
        toggle.performScrollTo()
        toggle.assertIsDisplayed()
        toggle.assertIsOn()

        toggle.performClick()
        compose.waitForIdle()
        assertFalse(settings.collapseBottomBar)
        toggle.assertIsOff()

        toggle.performClick()
        compose.waitForIdle()
        assertTrue(settings.collapseBottomBar)
        toggle.assertIsOn()
    }
}
