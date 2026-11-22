package com.musicglass.desktop

import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Owner, 22 November 2026: Quick picks stops repeating speed dial and is topped up from its first song's radio. */
class HomePicksRefillTest {
    private fun song(id: String) = ProviderHomeCard("Song $id", "Song · Artist", null, videoId = id)
    private val picks = ProviderHomeSection("Quick picks", (1..6).map { song("pick${it}aaaaaa") })

    @Test fun takenSongsAreReplacedFromTheRefillUpToTheShelfsLength() {
        val speed = picks.cards.take(4)
        val refill = listOf(picks.cards[0], picks.cards[5], song("radio1aaaaa"), song("radio2aaaaa"), song("radio3aaaaa"), song("radio4aaaaa"), song("radio5aaaaa"))
        val shown = withoutSpeedDialSongs(picks, speed, refill)!!
        assertEquals(picks.cards.drop(4) + listOf(song("radio1aaaaa"), song("radio2aaaaa"), song("radio3aaaaa"), song("radio4aaaaa")), shown.cards,
            "its own untaken songs first, then radio songs that are neither in speed dial nor already shown, to six")
        assertTrue(shown.cards.none { it in speed })
        assertEquals(picks, withoutSpeedDialSongs(picks, listOf(song("elsewhere11")), refill), "nothing taken: the shelf as the provider gave it")
        assertNull(withoutSpeedDialSongs(picks, picks.cards), "all taken and no refill yet: no shelf")
        assertEquals("pick1aaaaaa", quickPicksSeed(picks))
    }

    /** Owner, 22 November 2026: Song mixes and other shelves no longer repeat speed dial's songs, nor a song's own mix. */
    @Test fun otherShelvesLeaveOutWhatSpeedDialShows() {
        val mixes = ProviderHomeSection("Song mixes", (1..6).map { song("pick${it}aaaaaa") })
        assertTrue(isSongMixesShelf(mixes) && !isPicksShelf(mixes))
        val speed = mixes.cards.take(4)
        assertEquals(mixes.cards.drop(4) + song("radio1aaaaa"), withoutSpeedDialSongs(mixes, speed, listOf(song("radio1aaaaa")))!!.cards.take(3))
        val mix = ProviderHomeCard("Mix", "Mix", null, browseId = "RDAMVMpick1aaaaaa", kind = CatalogKind.Playlist)
        val other = ProviderHomeSection("Albums for you", listOf(mix, ProviderHomeCard("Album", "", null, browseId = "MPREb_x", kind = CatalogKind.Album)))
        assertEquals(listOf("Album"), withoutSpeedDialRepeats(other, speed)!!.cards.map { it.title }, "a speed dial song's own mix is left out")
        assertNull(withoutSpeedDialRepeats(ProviderHomeSection("Again", speed), speed), "nothing left: no shelf")
    }

    @Test fun theHostFetchesTheRadioOncePerSeed() {
        val directory = kotlin.io.path.createTempDirectory("riff-picks-refill-").toFile()
        val asked = CopyOnWriteArrayList<DesktopCommand.BrowseProvider>()
        val host = DesktopHost(directory = directory, lyricsLookup = LocalOnlyTestLyricsLookup, initialState = HostSnapshot(searchSuggestionsEnabled = false),
            enableDataLayer = false, searchProvider = { emptyList() }, catalogGateway = { request ->
                asked += request
                DesktopCatalogPage(listOf(song("pick1aaaaaa"), song("radio1aaaaa"), song("radio2aaaaa")), null)
            })
        try {
            host.dispatch(DesktopCommand.RefillHomePicks("pick1aaaaaa"))
            val deadline = System.nanoTime() + 20_000_000_000
            while (host.snapshot.homePicksRefill.cards.isEmpty()) { check(System.nanoTime() < deadline) { "no refill" }; Thread.sleep(5) }
            host.dispatch(DesktopCommand.RefillHomePicks("pick1aaaaaa"))
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            assertEquals(1, asked.size, "one request per seed")
            assertEquals("pick1aaaaaa", asked.single().radioVideoId)
            assertEquals(listOf("radio1aaaaa", "radio2aaaaa"), host.snapshot.homePicksRefill.cards.map { it.videoId }, "the seed itself is left out")
        } finally { host.close(); directory.deleteRecursively() }
    }
}
