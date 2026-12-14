package com.musicglass.personal

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** Q18-079: at the largest text the open queue had half the window and its heading was cut off. */
class PlayerHeroHeightTest {
    @Test fun theOpenQueueHasTheWholeWindowAboveTheNavigationBar() {
        assertEquals(400.dp, playerHeroHeight(800f, 58.dp, queueOpen = false))
        assertEquals(742.dp, playerHeroHeight(800f, 58.dp, queueOpen = true))
        assertEquals("landscape, short window: never less than the artwork had", 180.dp, playerHeroHeight(360f, 200.dp, queueOpen = true))
    }

    /** Sideways (owner, 10 December 2026): the controls never scroll; too tall for the window, they shrink to fit. */
    @Test fun sidewaysControlsShrinkOnlyWhenTheyDoNotFit() {
        assertEquals(1f, fitScale(300, 400), 0f)
        assertEquals(1f, fitScale(400, 400), 0f)
        assertEquals(.8f, fitScale(500, 400), 1e-6f)
        assertEquals(1f, fitScale(0, 400), 0f)
    }
}
