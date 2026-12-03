package com.musicglass.personal

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Item 15: the device's name sat under the middle icon and pushed it above the other two. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayerBottomRowTest {
    @get:Rule val compose = createComposeRule()
    private var name by mutableStateOf<String?>("")
    private var remote by mutableStateOf(false)
    private val asked = mutableListOf<String>()

    private fun show() = compose.setContent { Box(Modifier.width(320.dp)) {
        PlayerBottomRow(OutputKind.Headphones, name, remote, "Change output", "Open queue", { asked += "lyrics" }, { asked += "output" }, {}, { asked += "queue" })
    } }

    private fun centre(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot().let { (it.top + it.bottom) / 2f }

    @Test fun theThreeIconsShareOneLineWhateverTheNameIs() {
        show()
        for (next in listOf(null, "", "TV", "Somebody's very long headphones name that cannot fit")) {
            name = next
            compose.waitForIdle()
            val line = centre("player_output_icon")
            assertEquals("lyrics with $next", line, centre("player_lyrics_icon"))
            assertEquals("queue with $next", line, centre("player_queue_icon"))
            assertEquals(72.dp, compose.onNodeWithTag("player_output").getBoundsInRoot().let { it.bottom - it.top })
        }
    }

    @Test fun everyButtonAnswersAndTheQueueRestsWhileTheLaptopIsControlled() {
        show()
        listOf("player_lyrics", "player_output", "player_queue_bottom").forEach { compose.onNodeWithTag(it).assertIsEnabled().performClick() }
        assertEquals(listOf("lyrics", "output", "queue"), asked)
        remote = true
        compose.waitForIdle()
        compose.onNodeWithTag("player_queue_bottom").assertIsNotEnabled()
        compose.onNodeWithTag("player_output").assertIsEnabled()
    }
}
