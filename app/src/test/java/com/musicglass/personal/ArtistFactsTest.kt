package com.musicglass.personal

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 0.46.0: artist pages as YouTube sent them, signed out, on 4 December 2026, with everything the page does not show and the
 * biographies taken out: ABBA and Charli XCX (everything), Tame Impala (no link for albums), Sea Power (few of some things)
 * and Rock Burwell (five songs and three singles, no audience, no biography).
 */
@RunWith(RobolectricTestRunner::class)
class ArtistFactsTest {
    private fun page(name: String) = catalogPage(Json.parseToJsonElement(requireNotNull(javaClass.getResourceAsStream("/quality/artists/$name.json")).reader().readText()))

    @Test fun topSongsCarryPlaysAndTheirAlbum() {
        val songs = artistSections(page("abba").shelves).songs!!
        assertEquals(5, songs.cards.size)
        val first = songs.cards.first()
        assertEquals("851M plays", first.facts?.count); assertEquals(851_000_000L, first.facts?.number); assertEquals("851M", first.facts?.short)
        assertEquals("Super Trouper", first.album); assertEquals("ABBA", first.subtitle); assertNotNull(first.albumId)
        assertTrue(songs.more!!.browseId.startsWith("VL"))
        assertTrue("the longest bar is the most played, wherever it stands", playShares(songs.cards)!!.max() == 1f)
    }

    @Test fun thePartsAreToldApartInEveryPage() {
        for (name in listOf("abba", "tame", "sea", "charli")) {
            val s = artistSections(page(name).shelves)
            assertTrue(name, s.albums!!.cards.all { it.facts?.year != null } && s.singles!!.cards.all { it.kind == CatalogKind.Album })
            assertEquals(name, "Albums", s.albums?.title); assertEquals(name, "Singles & EPs", s.singles?.title)
            assertEquals(name, "Videos", s.videos?.title); assertEquals(name, "Live performances", s.live?.title)
            assertEquals(name, "Fans might also like", s.similar?.title)
            assertTrue(name, s.videos!!.cards.all { it.facts?.number != null && it.facts.count!!.endsWith("views") })
        }
        assertNull("no link, no See all", artistSections(page("tame").shelves).albums?.more)
    }

    @Test fun aSmallArtistHasOnlyWhatThereIs() {
        val page = page("rock"); val s = artistSections(page.shelves)
        assertEquals(5, s.songs?.cards?.size); assertEquals(3, s.singles?.cards?.size)
        assertNull(s.albums); assertNull(s.videos); assertNull(s.live); assertNull(s.similar); assertEquals(emptyList<ProviderHomeSection>(), s.others)
        assertEquals("", page.artist?.audience); assertEquals("", page.description); assertNotNull(page.artist?.radio)
    }

    @Test fun theHeaderCarriesAudienceAndStation() {
        val facts = page("abba").artist!!
        assertEquals("283M monthly audience", facts.audience); assertEquals("7,146,539,479 views", facts.views)
        assertTrue(facts.radio!!.playlistId.startsWith("RDEM"))
        assertNull("an album has no artist header", page("album").artist)
    }

    @Test fun anAlbumsSongsCarryPlaysAndLengths() {
        val songs = page("album").albumTracks
        assertTrue(songs.size > 5); assertTrue(songs.all { it.durationMs != null })
        assertTrue("the most played has the whole bar", songs.mapNotNull { it.facts?.number }.isNotEmpty())
    }

    @Test fun countsAreReadOnlyWhereTheyAreSure() {
        assertEquals(851_000_000L, countNumber("851M plays")); assertEquals(4_500_000L, countNumber("4.5M views")); assertEquals(1_000_000_000L, countNumber("1B plays"))
        assertEquals(7_146_539_479L, countNumber("7,146,539,479 views")); assertEquals(12L, countNumber("12 plays"))
        assertNull("German shortens otherwise", countNumber("851 Mio. Wiedergaben")); assertNull(countNumber("plays")); assertNull(countNumber("3 songs"))
    }

    @Test fun withoutACountForEachThereAreNoBars() {
        fun card(n: Long?) = ProviderHomeCard("s", "a", null, facts = n?.let { CardFacts("$it plays", it) })
        assertEquals(listOf(1f, .5f), playShares(listOf(card(10), card(5))))
        assertNull(playShares(listOf(card(10), card(null)))); assertNull(playShares(listOf(card(10)))); assertNull(playShares(emptyList()))
    }
}
