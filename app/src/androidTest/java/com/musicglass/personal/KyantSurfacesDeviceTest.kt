package com.musicglass.personal

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Kyant migration, the owner's acceptance: each glass surface on the phone in Full, Frost and Solid, as screenshots in
 * `files/kyant/` for a gallery. Covers Home (cards, chips, the mini player, the tab bar), Home scrolled, Search,
 * Library, the full player (seek thumb), and the What's New sheet, at rest and dragged while open.
 *
 * It never starts playback and never taps by coordinates: the full player opens by its semantics and closes with Back,
 * so its volume slider is never touched. It changes no phone setting (no rotation, so the landscape rail is not
 * covered); it changes only the debug app's own glass switches, and puts them back. Run with media at 0:
 *   adb shell am instrument -w -e class com.musicglass.personal.KyantSurfacesDeviceTest com.musicglass.personal.debug.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(AndroidJUnit4::class)
class KyantSurfacesDeviceTest {
    /** Riff's full edition asks "Listen or Watch" on its first start; here it has been asked already. */
    @get:Rule(order = 0) val answered = object : org.junit.rules.ExternalResource() { override fun before() { InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("watch", 0).edit().putBoolean("side_asked", true).commit() } }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val dir = File(context.filesDir, "kyant").also { it.deleteRecursively(); it.mkdirs() }
    private val shots = ArrayList<String>()
    private val misses = ArrayList<String>()

    /** Full: liquid glass; Frost: frosted glass; Solid: solid controls. Each is (frosted_glass, solid_controls). */
    private val styles = listOf("full" to (false to false), "frost" to (true to false), "solid" to (false to true))

    private fun shell(command: String): String {
        val pfd = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }.trim()
    }
    /** Home and the player animate forever, so the test drives Compose's clock itself (as UiRegressionInstrumentation). */
    private fun settle(ms: Long = 600) { compose.mainClock.advanceTimeBy(ms); Thread.sleep(ms / 3) }
    private fun exists(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(timeoutMs: Long = 10_000, condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) { if (System.currentTimeMillis() > end) return false; settle(100) }
        return true
    }
    private fun back() { shell("input keyevent KEYCODE_BACK"); settle() }

    private fun shot(name: String) {
        settle(1_200)
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: run { misses += "$name: no screenshot"; return }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shots += name
    }

    /** Runs one surface; one that cannot be reached is noted and the next one goes on. */
    private fun surface(name: String, block: () -> Unit) {
        runCatching(block).onFailure { misses += "$name: ${it::class.simpleName} ${it.message?.take(80)}" }
    }

    private fun openTab(name: String) { compose.onNodeWithTag("tab_$name").performClick(); settle() }

    /** Settings rows sit on their section's page: open the section from the opening page, then scroll to the row. */
    private fun scrollTo(tag: String) {
        val metrics = compose.activity.resources.displayMetrics
        repeat(20) {
            val row = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
            if (row != null && row.boundsInRoot.height > 0 && row.boundsInRoot.top >= 0 && row.boundsInRoot.bottom < metrics.heightPixels * .8f &&
                compose.onNodeWithTag(tag, useUnmergedTree = true).isDisplayed()) return
            val x = metrics.widthPixels / 2
            shell("input swipe $x ${(metrics.heightPixels * .72f).toInt()} $x ${(metrics.heightPixels * .38f).toInt()} 250")
            settle()
        }
        throw AssertionError("$tag could not be scrolled into view")
    }

    @Test fun everyGlassSurfaceInEveryStyle() {
        val prefs = context.getSharedPreferences("accessibility_display", android.content.Context.MODE_PRIVATE)
        val frosted = prefs.getBoolean("frosted_glass", FROSTED_GLASS_DEFAULT)
        val solid = prefs.getBoolean("solid_controls", false)
        compose.mainClock.autoAdvance = false
        compose.activityRule.scenario.onActivity { it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        try {
            for ((style, switches) in styles) {
                prefs.edit().putBoolean("frosted_glass", switches.first).putBoolean("solid_controls", switches.second).commit()
                // The settings are read when the app's composition starts: a new activity reads the new style.
                compose.activityRule.scenario.recreate()
                compose.activityRule.scenario.onActivity { it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                if (!waitFor(20_000) { exists("tab_home") }) { misses += "$style: Home did not open"; continue }
                surfaces(style)
            }
        } finally {
            prefs.edit().putBoolean("frosted_glass", frosted).putBoolean("solid_controls", solid).commit()
            File(dir, "index.txt").writeText((shots.map { "shot $it" } + misses.map { "miss $it" }).joinToString("\n") + "\n")
        }
        assertTrue("no screenshot taken; misses: $misses", shots.isNotEmpty())
    }

    private fun surfaces(style: String) {
        surface("$style-home") {
            openTab("home"); openTab("home")
            waitFor(10_000) { exists("mini_player") }
            shot("$style-home")
            val metrics = compose.activity.resources.displayMetrics; val x = metrics.widthPixels / 2
            shell("input swipe $x ${(metrics.heightPixels * .7f).toInt()} $x ${(metrics.heightPixels * .35f).toInt()} 300")
            shot("$style-home-scrolled")
        }
        surface("$style-search") { openTab("search"); shot("$style-search") }
        surface("$style-library") { openTab("library"); shot("$style-library") }
        surface("$style-player") {
            openTab("home")
            if (!exists("mini_player")) throw AssertionError("no restored queue, so no mini player")
            compose.onNode(hasContentDescription("Open player:", substring = true)).performClick()
            if (!waitFor(5_000) { exists("player_close") }) throw AssertionError("the full player did not open")
            shot("$style-player")
            back()
            waitFor(5_000) { !exists("player_close") }
        }
        surface("$style-whats-new") {
            openTab("home"); openTab("home")
            compose.onNodeWithTag("home_settings").performClick(); settle()
            scrollTo("settings_group_about")
            compose.onNodeWithTag("settings_group_about").performSemanticsAction(SemanticsActions.OnClick) { it() }; settle()
            scrollTo("settings_whats_new")
            compose.onNodeWithTag("settings_whats_new", useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick) { it() }
            if (!waitFor(5_000) { exists("whats_new") }) throw AssertionError("What's New did not open")
            shot("$style-whats-new")
            // Held a third of the way down, so the glass is seen while the sheet moves.
            compose.onNodeWithTag("whats_new", useUnmergedTree = true).performTouchInput { down(topCenter.copy(y = topCenter.y + 40f)); moveBy(androidx.compose.ui.geometry.Offset(0f, height / 3f)) }
            shot("$style-whats-new-dragged")
            compose.onNodeWithTag("whats_new", useUnmergedTree = true).performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, -height / 3f)); up() }
            settle()
            if (exists("whats_new")) back()
            back(); back()
        }
    }
}
