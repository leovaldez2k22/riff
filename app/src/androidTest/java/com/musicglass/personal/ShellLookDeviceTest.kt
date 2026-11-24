package com.musicglass.personal

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Misc fixes M1 and M2 (0.40.0) on the phone: the pages whose explanatory lines were removed, and the shell's background
 * (the dark glow, the artwork wash over the restored queue's cover, two gradients), as screenshots in `files/look/` for
 * the owner. Each background shoots Home, Library and Search; the glow also shoots every Settings section, top and
 * scrolled, so a gap where a line was removed shows.
 *
 * Like [KyantSurfacesDeviceTest]: it never starts playback, never taps by coordinates and never opens the full player;
 * it changes no phone setting, only the debug app's own background choice, which it puts back. Run with media at 0:
 *   adb shell am instrument -w -e class com.musicglass.personal.ShellLookDeviceTest com.musicglass.personal.debug.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(AndroidJUnit4::class)
class ShellLookDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val dir = File(context.filesDir, "look").also { it.deleteRecursively(); it.mkdirs() }
    private val shots = ArrayList<String>()
    private val misses = ArrayList<String>()
    private val backgrounds = listOf("glow", "wash", "nightshade", "glacier")
    private val sections = listOf("sound", "playback", "devices", "look", "lyrics", "downloads", "library", "about")

    private fun shell(command: String): String {
        val pfd = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }.trim()
    }
    private fun settle(ms: Long = 600) { compose.mainClock.advanceTimeBy(ms); Thread.sleep(ms / 3) }
    private fun exists(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(timeoutMs: Long = 10_000, condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) { if (System.currentTimeMillis() > end) return false; settle(100) }
        return true
    }
    private fun back() { shell("input keyevent KEYCODE_BACK"); settle() }
    private fun swipeUp() {
        val metrics = compose.activity.resources.displayMetrics; val x = metrics.widthPixels / 2
        shell("input swipe $x ${(metrics.heightPixels * .72f).toInt()} $x ${(metrics.heightPixels * .30f).toInt()} 300"); settle()
    }
    private fun shot(name: String) {
        settle(1_200)
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: run { misses += "$name: no screenshot"; return }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shots += name
    }
    private fun surface(name: String, block: () -> Unit) { runCatching(block).onFailure { misses += "$name: ${it::class.simpleName} ${it.message?.take(80)}" } }
    private fun openTab(name: String) { compose.onNodeWithTag("tab_$name").performClick(); settle() }
    private fun scrollTo(tag: String) {
        val metrics = compose.activity.resources.displayMetrics
        repeat(20) {
            val row = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
            if (row != null && row.boundsInRoot.height > 0 && row.boundsInRoot.top >= 0 && row.boundsInRoot.bottom < metrics.heightPixels * .8f &&
                compose.onNodeWithTag(tag, useUnmergedTree = true).isDisplayed()) return
            swipeUp()
        }
        throw AssertionError("$tag could not be scrolled into view")
    }

    @Test fun everyBackgroundAndEverySettingsPage() {
        val prefs = context.getSharedPreferences("accessibility_display", android.content.Context.MODE_PRIVATE)
        val before = prefs.getString("shell_background", null); val lastGradient = prefs.getString("last_gradient", null)
        compose.mainClock.autoAdvance = false
        try {
            for (background in backgrounds) {
                prefs.edit().putString("shell_background", background).commit()
                // The choice is read when the app's composition starts: a new activity reads it.
                compose.activityRule.scenario.recreate()
                compose.activityRule.scenario.onActivity { it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                if (!waitFor(20_000) { exists("tab_home") }) { misses += "$background: Home did not open"; continue }
                surface("$background-home") { openTab("home"); openTab("home"); waitFor(8_000) { exists("mini_player") }; shot("$background-home") }
                surface("$background-library") { openTab("library"); shot("$background-library") }
                surface("$background-search") { openTab("search"); shot("$background-search") }
                if (background == "glow") settingsPages()
            }
        } finally {
            prefs.edit().apply { if (before == null) remove("shell_background") else putString("shell_background", before) }
                .apply { if (lastGradient == null) remove("last_gradient") else putString("last_gradient", lastGradient) }.commit()
            File(dir, "index.txt").writeText((shots.map { "shot $it" } + misses.map { "miss $it" }).joinToString("\n") + "\n")
        }
        assertTrue("no screenshot taken; misses: $misses", shots.isNotEmpty())
    }

    private fun settingsPages() {
        surface("settings") { openTab("home"); openTab("home"); compose.onNodeWithTag("home_settings").performClick(); settle(); shot("settings") }
        for (section in sections) surface("settings-$section") {
            if (!exists("settings_group_$section")) { openTab("home"); compose.onNodeWithTag("home_settings").performClick(); settle() }
            scrollTo("settings_group_$section")
            compose.onNodeWithTag("settings_group_$section").performSemanticsAction(SemanticsActions.OnClick) { it() }; settle()
            shot("settings-$section-1"); swipeUp(); shot("settings-$section-2"); swipeUp(); shot("settings-$section-3")
            back()
        }
        back()
    }
}
