package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchBestSongTest {
    private fun song(id: String, title: String, by: String) = ProviderHomeCard(title, by, null, videoId = id)
    private fun artist(name: String) = ProviderHomeCard(name, "Artist", null, browseId = "UC$name", kind = CatalogKind.Artist)
    private val stars = song("ats", "All the Stars", "Kendrick Lamar & SZA")
    private val cover = song("cover", "All the Stars (cover)", "Someone")

    @Test fun theSongMissingFromAllGoesFirst() {
        val all = listOf(cover, song("x", "Stars", "Other"))
        assertEquals(listOf("ats", "cover", "x"), searchTogether(all, listOf(stars), "all the stars").map { it.videoId })
    }

    @Test fun aSongFurtherDownMovesUpAndIsNotShownTwice() {
        val all = listOf(cover, stars)
        assertEquals(listOf("ats", "cover"), searchTogether(all, listOf(stars), "all the stars").map { it.videoId })
    }

    @Test fun theArtistInTheQueryCounts() {
        val song = song("abba", "Slipping Through My Fingers", "ABBA")
        assertEquals("abba", searchTogether(listOf(artist("ABBA")), listOf(song), "slipping through my fingers abba").first().videoId)
    }

    @Test fun anArtistThatIsExactlyTheQueryKeepsTheTop() {
        val all = listOf(artist("ABBA"), song("w", "Waterloo", "ABBA"))
        val merged = searchTogether(all, listOf(song("d", "Dancing Queen ABBA", "ABBA")), "abba")
        assertEquals(listOf("ABBA", "Dancing Queen ABBA", "Waterloo"), merged.map { it.title })
    }

    @Test fun aSongWithoutTheWordsChangesNothing() {
        val all = listOf(cover)
        assertSame(all, searchTogether(all, listOf(song("n", "Something Else", "Other")), "all the stars"))
    }

    @Test fun aSongAlreadyFirstChangesNothing() {
        val all = listOf(stars, cover)
        assertSame(all, searchTogether(all, listOf(stars), "all the stars"))
    }

    // ---- YouTube Music's own answers of 22 December 2026, signed out

    private val real by lazy { javaClass.getResource("/search/real-answers.tsv")!!.readText().trim().lines().map { it.split('\t') } }
    private fun answer(query: String, part: String) = real.filter { it[0] == query && it[1] == part }.map { (_, _, kind, title, by, id) ->
        val song = kind == "Song" || kind == "Video"
        ProviderHomeCard(title, by, null, videoId = id.takeIf { song }, browseId = id.takeUnless { song }, kind = if (song) CatalogKind.Song else CatalogKind.valueOf(kind), musicVideo = kind == "Video") }
    private operator fun List<String>.component6() = this[5]
    private fun together(query: String, mine: Set<String> = emptySet()) = searchTogether(answer(query, "all"), answer(query, "songs"), query, mine)

    @Test fun everySongOfTheNameIsThereWhoeverMadeIt() {
        val view = searchView(together("everything is romantic"))
        assertEquals("Orchestra Club", view.best!!.subtitle)
        assertTrue("Charli xcx's is on the page itself: ${view.sameName.map { it.subtitle }}", view.sameName.take(3).any { it.title == "Everything is romantic" && it.subtitle == "Charli xcx" })
    }
    @Test fun anArtistYouListenToComesFirst() {
        val best = searchView(together("everything is romantic", setOf("charli xcx"))).best!!
        assertEquals("Charli xcx", best.subtitle); assertEquals("everything is romantic", nameKey(best.title))
    }
    @Test fun afterDarkIsMrKittys() = assertEquals("Mr.Kitty", together("after dark").first().subtitle)
    @Test fun afterDarkIsFoundWhenAnotherSongOfTheNameIsFirst() {
        // What the owner saw: a namesake on top of the answer for everything, and the known one nowhere in it.
        val all = listOf(song("other", "After Dark", "Someone Else")) + answer("after dark", "all").filterNot { it.subtitle == "Mr.Kitty" }
        val view = searchView(searchTogether(all, answer("after dark", "songs"), "after dark"))
        assertTrue(view.sameName.take(2).any { it.subtitle == "Mr.Kitty" })
    }
    @Test fun aNamedArtistStaysOnTopEvenByHalfTheName() = listOf("taylor swift" to "Taylor Swift", "taylor" to "Taylor Swift", "weeknd" to "The Weeknd").forEach { (query, name) ->
        val first = together(query).first(); assertEquals(query, CatalogKind.Artist, first.kind); assertEquals(name, first.title) }
    @Test fun nothingIsLostOrShownTwice() = real.map { it[0] }.distinct().forEach { query ->
        val keys = together(query).map { it.key() }; assertEquals(query, keys.distinct(), keys)
        assertTrue(query, keys.containsAll(answer(query, "all").map { it.key() }))
    }
    @Test fun aSongComesBeforeItsVersionsAndGuestsAreNoVersion() {
        val all = listOf(song("live", "Hello (Live)", "A"), song("feat", "Hello (feat. B)", "C"), song("own", "Hello", "D"))
        assertEquals(listOf("feat", "own", "live"), searchTogether(all, emptyList(), "hello").map { it.videoId })
    }

    // ---- songs that exist only as videos

    @Test fun aVideoStandsInOnlyForASongThatIsMissing() {
        val clip = song("clip", "Unreleased Thing", "Someone").copy(musicVideo = true); val near = song("near", "Another Thing", "Someone")
        assertEquals(setOf("clip"), songsOnlyAsVideos(listOf(near, clip), "unreleased thing"))
        val view = searchView(listOf(near, clip), setOf("clip")); assertEquals(listOf("clip"), view.shelves.single().second.map { it.videoId }); assertEquals(SearchShelf.Songs, view.shelves.single().first)
        assertTrue("The song itself is there", songsOnlyAsVideos(listOf(song("real", "Unreleased Thing", "Someone"), clip), "unreleased thing").isEmpty())
        assertTrue("An artist was meant", songsOnlyAsVideos(listOf(artist("Someone"), clip), "someone").isEmpty())
    }
}
