package com.musicglass.personal.watch

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The chat stays at its newest line, also when many come at once, and waits while the user reads further up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class WatchChatFollowTest {
    @get:Rule val compose = createComposeRule()

    @Test fun manyLinesAtOnceAreFollowedUntilTheUserScrollsAway() {
        val list = LazyListState(); var lines by mutableStateOf((1..40).toList()); var follows = false
        compose.setContent { follows = followsNewest(list, lines.last().toString(), null)
            LazyColumn(Modifier.fillMaxSize().testTag("chat"), list, reverseLayout = true) { items(lines.asReversed(), { it }) { Box(Modifier.fillMaxWidth().height(60.dp)) } } }
        fun more() { compose.runOnIdle { lines = lines + (lines.last() + 1..lines.last() + 12) }; compose.waitForIdle() }
        repeat(3) { more(); assertTrue(follows); assertEquals(0, list.firstVisibleItemIndex) }
        compose.onNodeWithTag("chat").performTouchInput { swipeDown() }; compose.waitForIdle(); assertFalse(follows)
        val read = lines.asReversed()[list.firstVisibleItemIndex]; more(); assertFalse(follows); assertEquals(read, lines.asReversed()[list.firstVisibleItemIndex])
        repeat(8) { compose.onNodeWithTag("chat").performTouchInput { swipeUp() }; compose.waitForIdle() }; assertTrue(follows)
        more(); assertEquals(0, list.firstVisibleItemIndex)
    }
}
