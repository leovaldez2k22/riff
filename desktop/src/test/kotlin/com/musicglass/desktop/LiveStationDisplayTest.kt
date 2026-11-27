package com.musicglass.desktop

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Night 27 November 2026: a live station is not offered "Save on this PC"; a song still is. */
class LiveStationDisplayTest {
    private val song = EmptyDesktopTrack.copy(id = "youtube:abcdefghijk", title = "Song", artist = "Artist", scope = "guest")

    @Test fun `a live station's menu has no local save but a song's does`() {
        assertTrue(songActions(song, ActionContext({})).any { it.id == "save" })
        assertFalse(songActions(song.copy(isLive = true), ActionContext({})).any { it.id == "save" })
    }

    @Test fun `the live label replaces the clock`() {
        kotlin.test.assertEquals("LIVE", LIVE_TIME_LABEL)
    }
}
