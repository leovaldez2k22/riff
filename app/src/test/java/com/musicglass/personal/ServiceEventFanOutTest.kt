package com.musicglass.personal

import androidx.media3.common.Player
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Roadmap 3.1.1: a blend's volume steps do not save the queue, redraw widgets or look ahead. */
class ServiceEventFanOutTest {
    // Player.Events wraps an Android SparseBooleanArray, which plain unit tests lack; the flags themselves are tested.
    private fun events(vararg e: Int) = e

    @Test fun volumeAndLoadingAloneAreIncidental() {
        assertTrue(onlyIncidental(events(Player.EVENT_VOLUME_CHANGED)))
        assertTrue(onlyIncidental(events(Player.EVENT_VOLUME_CHANGED, Player.EVENT_IS_LOADING_CHANGED)))
    }

    @Test fun anythingStructuralAmongThemIsNot() {
        assertFalse(onlyIncidental(events(Player.EVENT_VOLUME_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)))
        assertFalse(onlyIncidental(events(Player.EVENT_IS_PLAYING_CHANGED)))
        assertFalse(onlyIncidental(events(Player.EVENT_POSITION_DISCONTINUITY)))
        assertFalse(onlyIncidental(events(Player.EVENT_MEDIA_METADATA_CHANGED)))
        assertFalse("no events at all is not a reason to skip", onlyIncidental(events()))
    }
}
