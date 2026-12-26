package com.musicglass.personal.watch

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Watch on a tablet that lies down, and under a keyboard. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w1100dp-h760dp-land-mdpi")
class WatchWideTest : WatchOnScreen() {
    private fun press(key: Key) { compose.onNodeWithTag("watch").performKeyInput { pressKey(key) }; compose.waitForIdle() }

    @Test fun whatComesNextStandsBesideThePicture() { show(); openFirst(); waitFor("watch_beside")
        val picture = compose.onNodeWithTag("watch_picture").getUnclippedBoundsInRoot(); val beside = compose.onNodeWithTag("watch_beside").getUnclippedBoundsInRoot()
        assertTrue("$picture $beside", picture.right <= beside.left + 1.dp && beside.top < picture.bottom) }
    @Test fun oneColumnWhenThatIsWanted() { show(prefs = { putBoolean(WatchSwitch.TwoPanes.key, false) }); openFirst(); assertEquals(0, count("watch_beside")) }
    @Test fun keysPlayAndFillTheScreen() { show(); openFirst(); val before = player.state.playing; press(Key.K); assertEquals(!before, player.state.playing); press(Key.F); waitFor("fs_player"); press(Key.Escape); gone("fs_player"); press(Key.Escape); gone("watch_about") }
    @Test fun theSlashLeadsToSearch() { show(); waitFor("watch_card:*"); press(Key.Slash); waitFor("watch_search") }
}
