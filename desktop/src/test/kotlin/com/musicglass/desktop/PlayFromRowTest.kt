package com.musicglass.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Owner, 27 November 2026: a playlist row played its song alone; the phone queues the whole list from it. */
class PlayFromRowTest {
    private fun song(id: String, available: Boolean = true) = FixtureTracks.cinnamonGirl.copy(id = id, title = id, available = available)

    @Test fun aRowPlaysTheWholeListFromItself() {
        val list = listOf(song("a"), song("b"), song("c"), song("d"))
        assertEquals(list to 2, playFromRow(list, 2))
    }

    @Test fun unavailableSongsStayOutAndTheStartFollowsThem() {
        val list = listOf(song("a"), song("x", available = false), song("b"), song("c"))
        val (tracks, start) = playFromRow(list, 2)!!
        assertEquals(listOf("a", "b", "c"), tracks.map { it.id })
        assertEquals("b", tracks[start].id)
        assertNull(playFromRow(list, 1))
        assertNull(playFromRow(list, 9))
    }
}
