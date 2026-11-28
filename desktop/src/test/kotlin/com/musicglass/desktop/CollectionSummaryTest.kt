package com.musicglass.desktop

import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.test.*

/** Android ProviderCatalog Q18-093, Q18-095 and Q18-038's header count, as desktop states them (night of 23 November). */
class CollectionSummaryTest {
    private fun songs(vararg minutes: Int) = minutes.map { it * 60_000L }

    @Test fun aCompleteCollectionStatesSongsAndLengthInHoursAndMinutes() {
        assertEquals("3 songs · 5 h 42 min", collectionSummary(null, songs(120, 120, 102), complete = true))
        assertEquals("1 song · 4 min", collectionSummary(null, songs(4), complete = true))
        assertEquals("2 songs · 1 min", collectionSummary(null, listOf(10_000L, 5_000L), complete = true), "never 0 min")
        assertEquals("2 songs", collectionSummary(null, listOf(0L, 0L), complete = true), "no length when none is known")
        assertNull(collectionSummary(940, emptyList(), complete = true))
    }

    @Test fun whilePagesLoadTheHeadersCountLeadsAndTheLineSaysSoFar() {
        assertEquals("940 songs · 6 min so far", collectionSummary(940, songs(3, 3), complete = false))
        assertEquals("2 songs · 6 min so far", collectionSummary(null, songs(3, 3), complete = false))
    }

    @Test fun onceAllAreInSongsTheHeaderCountedButYouTubeDoesNotListAreNamed() {
        assertEquals("2 songs · 6 min · 938 unavailable", collectionSummary(940, songs(3, 3), complete = true))
        assertEquals("2 songs · 6 min", collectionSummary(2, songs(3, 3), complete = true))
    }

    @Test fun aLocalCollectionsOwnTotalCountsWhenMoreThanItsLoadedPage() {
        assertEquals("1200 songs · 6 min", collectionSummary(null, songs(3, 3), complete = true, listed = 1200))
    }

    @Test fun theHeaderCountIsReadExactlyAndAFloorIsNotACount() {
        fun header(text: String) = Json.parseToJsonElement("""{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Mix"}]},"secondSubtitle":{"runs":[{"text":"$text"}]}}}""")
        assertEquals(1234, collectionHeaderSongCount(header("1,234 songs • 72+ hours")))
        assertEquals(1, collectionHeaderSongCount(header("1 song • 3 minutes")))
        assertEquals(815, collectionHeaderSongCount(header("815 tracks")))
        assertNull(collectionHeaderSongCount(header("100+ songs")))
        assertNull(collectionHeaderSongCount(header("2026")))
        assertEquals(1234, parseDesktopCatalogPage(header("1,234 songs")).headerSongCount)
    }

    @Test fun anOwnedPlaylistTakesItsTitleFromTheInnerHeaderNotTheEditWrapper() {
        // Owner, 27 November 2026: Chill Music showed "Discover" and no art; the edit wrapper's own title is not the playlist's.
        val body = Json.parseToJsonElement("""{"musicEditablePlaylistDetailHeaderRenderer":{"editHeader":{"musicPlaylistEditHeaderRenderer":{"title":{"runs":[{"text":"Discover"}]}}},"header":{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Chill Music"}]}}}}}""")
        val page = parseDesktopCatalogPage(body)
        assertEquals("Chill Music", page.title)
        assertTrue(page.editable)
    }
}
