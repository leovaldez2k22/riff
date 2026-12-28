package com.musicglass.personal.watch

import android.content.pm.ActivityInfo
import android.view.TextureView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.musicglass.personal.PictureStill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The way between a video's page and full screen, and pulling the page down as a way there. */
class WatchWideWayTest : WatchOnScreen() {
    private fun picture(): Rect = compose.onNodeWithTag("watch_picture", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    private fun opened(): Rect { show(); openFirst(); compose.waitForIdle(); return picture() }
    private fun controls() { if (count("watch_full") == 0) { compose.onNodeWithTag("watch_picture").performTouchInput { click(center) }; waitFor("watch_full") } }
    private fun pull(part: Float, slow: Boolean = true) { compose.onNodeWithTag("watch_details").performTouchInput { down(Offset(centerX, height * .1f)); repeat(20) { moveBy(Offset(0f, height * part / 20), if (slow) 40 else 6) }; if (slow) { advanceEventTime(300); moveBy(Offset(0f, .1f)); advanceEventTime(300); moveBy(Offset(0f, .1f)) }; up() }; compose.waitForIdle() }

    @Test fun aPictureKnowsItsPlaceOnTheScreen() {
        val box = Size(1080f, 607.5f); val screen = Size(1080f, 2400f)
        widePlace(box, screen, 16f / 9, true).let { assertEquals("As high as the screen is wide", 1080f / 607.5f, it.scale, .01f); assertEquals(2400f / 1920f, it.fill, .01f) }
        assertEquals("Upright it stays as wide", 1f, widePlace(box, screen, 16f / 9, false).scale, .001f)
        widePlace(box, screen, 9f / 16, false).let { assertEquals("A tall one grows to the width", 1080f / (607.5f * 9 / 16), it.scale, .01f) }
        assertEquals("A wide film meets the long edges", 2400f / 1080f, widePlace(box, screen, 2.39f, true).scale, .01f)
    }

    @Test fun theButtonGrowsThePictureAndBackShrinksItAgain() {
        val home = opened(); controls(); compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("watch_full").performTouchInput { click() }; compose.mainClock.advanceTimeBy(160)
        assertEquals("Not there yet", 0, count("fs_player")); val between = picture(); assertTrue("On its way down: $between", between.center.y > home.center.y + 20)
        compose.mainClock.autoAdvance = true; waitFor("fs_player"); assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, compose.activity.requestedOrientation)
        waitFor("fs_back"); gone("watch_turns"); compose.mainClock.autoAdvance = false; back(); compose.mainClock.advanceTimeBy(200)
        assertEquals("The page's picture has it at once", 0, count("fs_player")); assertTrue("And is still on its way", picture().center.y > home.center.y + 5)
        compose.mainClock.autoAdvance = true; compose.waitUntil(5_000) { compose.waitForIdle(); picture() == home }
    }

    @Test fun pulledDownThePageOpensFullScreenUpright() {
        val home = opened(); pull(.45f); waitFor("fs_player"); assertEquals("It turns with the phone", ActivityInfo.SCREEN_ORIENTATION_USER, compose.activity.requestedOrientation)
        waitFor("watch_full_lie"); gone("watch_turns"); back(); compose.waitUntil(5_000) { compose.waitForIdle(); count("fs_player") == 0 && picture() == home }
        controls(); tap("watch_full"); waitFor("fs_player"); assertEquals("The button still turns it", ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, compose.activity.requestedOrientation)
    }

    @Test fun aSmallPullLetsThePageReturnAndAThrowIsEnough() {
        val home = opened(); pull(.06f); compose.waitUntil(5_000) { compose.waitForIdle(); picture() == home }; assertEquals(0, count("fs_player"))
        pull(.17f, slow = false); waitFor("fs_player")
    }

    @Test fun thePagesPicturePlaysOnUntilFullScreenHasOneOfItsOwn() {
        val home = opened(); val view = object : TextureView(compose.activity) { override fun isAvailable() = true }; fun plays() { compose.runOnUiThread { PictureStill.shows(view); PictureStill.renewed() }; compose.waitUntil(5_000) { compose.waitForIdle(); PictureStill.moves } }
        try {
            plays(); compose.mainClock.autoAdvance = false; pull(.45f); for (n in 0 until 60) { if (count("fs_player") > 0) break; compose.mainClock.advanceTimeBy(16) }
            compose.mainClock.advanceTimeBy(500); assertEquals(1, count("fs_player")); assertEquals("Not to be seen yet", 0, count("watch_full_lie")); assertNull("Nothing had to stand still", PictureStill.now)
            compose.runOnUiThread { PictureStill.renewed() }; compose.mainClock.advanceTimeBy(500); assertEquals("Now it is", 1, count("watch_full_lie"))
            compose.mainClock.autoAdvance = true; back(); compose.waitUntil(5_000) { compose.waitForIdle(); count("fs_player") == 0 && picture() == home }
            // Turned round before the other surface had anything.
            plays(); compose.mainClock.autoAdvance = false; pull(.45f); for (n in 0 until 60) { if (count("fs_player") > 0) break; compose.mainClock.advanceTimeBy(16) }
            assertEquals(1, count("fs_player")); back(); compose.mainClock.autoAdvance = true; compose.waitUntil(5_000) { compose.waitForIdle(); count("fs_player") == 0 && picture() == home }
        } finally { compose.runOnUiThread { PictureStill.gone(view); PictureStill.forget() } }
    }

    @Test fun switchedOffThePageStaysWhereItIs() {
        show(prefs = { putBoolean(WatchSwitch.PullOpens.key, false) }); openFirst(); compose.waitForIdle(); val home = picture(); pull(.45f); assertEquals(home, picture()); assertEquals(0, count("fs_player"))
    }
}
