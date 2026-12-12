package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner, 12 December 2026: YouTube Music's live stations shelf on Home, from the 6th to the 10th place, separate from Radio. */
class HomeLiveShelfTest {
    private fun live(id: String) = ProviderHomeCard("Station $id", "Channel", null, videoId = id, kind = CatalogKind.Live)
    private fun song(id: String) = ProviderHomeCard("Song $id", "Artist", null, videoId = id)
    private fun shelf(title: String, vararg cards: ProviderHomeCard) = ProviderHomeSection(title, cards.toList())
    private val stations = shelf("Live radio stations", live("a"), live("b"), live("c"))

    @Test fun aShelfOfStationsOnAirIsTheLiveShelf() {
        assertTrue(liveHomeShelf(stations))
        assertFalse("named live, one on air: recorded concerts with one stream", liveHomeShelf(shelf("Live performances", live("a"), song("x"), song("y"))))
        assertTrue("mostly on air, whatever its name", liveHomeShelf(shelf("Lofi around the clock", live("a"), live("b"), song("x"))))
        assertFalse("songs only, even named live", liveHomeShelf(shelf("Live performances", song("x"), song("y"))))
        assertFalse("one station among songs, not named live", liveHomeShelf(shelf("Quick picks", live("a"), song("x"), song("y"))))
        assertFalse("a single station is not a shelf of them", liveHomeShelf(shelf("Live now", live("a"))))
    }

    @Test fun theLiveShelfMovesToThePlaceDrawnAndTheRestKeepTheirOrder() {
        val others = (1..12).map { shelf("Shelf $it", song("s$it")) }
        val home = others.take(2) + stations + others.drop(2)
        for (place in LIVE_SHELF_PLACES) {
            val placed = withLiveShelfAt(home, place)
            assertSame(stations, placed[place])
            assertEquals(others, placed.filterNot { it === stations })
        }
        assertEquals("the places are the 6th to the 10th", 5..9, LIVE_SHELF_PLACES)
    }

    @Test fun aShortHomeHasItLastAndAHomeWithoutOneIsUnchanged() {
        val short = listOf(stations, shelf("One", song("1")), shelf("Two", song("2")))
        assertSame(stations, withLiveShelfAt(short, 7).last())
        val none = listOf(shelf("One", song("1")), shelf("Two", song("2")))
        assertSame(none, withLiveShelfAt(none, 6))
    }

    @Test fun stationsOnAirAreWideCardsNotSongRows() {
        assertEquals(HomeShelfKind.Wide, homeShelfKind(stations))
    }
}

/** Owner, 12 December 2026: a music video's channel line opens its artist, found by a name without the channel's words. */
class ChannelArtistNameTest {
    @Test fun channelWordsAreTakenOffTheArtistsName() {
        assertEquals("Adela", channelArtistName("AdelaMusicVEVO"))
        assertEquals("Mitski", channelArtistName("Mitski - Topic"))
        assertEquals("TaylorSwift", channelArtistName("TaylorSwiftVEVO"))
        assertEquals("Linkin Park", channelArtistName("Linkin Park Official"))
        assertEquals("Mitski", channelArtistName("Mitski"))
        assertEquals("VEVO", channelArtistName("VEVO"))
    }
}
