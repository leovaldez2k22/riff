package com.musicglass.desktop

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Owner, 10 December 2026: play counts on every song row, from one shared lookup. */
class PlayCountsTest {
    private fun song(i: Int) = ProviderHomeCard("Song $i", "Artist", null, videoId = "vid%08d".format(i).take(11), kind = CatalogKind.Song)

    @Test fun rowsAskingTogetherAreSentAsOneBatch() = runBlocking {
        val posts = CopyOnWriteArrayList<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val counts = PlayCounts(PlayCountEnricher(PlayCountFetcher { url, _ -> posts += url; null }, scope), { false }, scope)
        repeat(30) { counts.want(song(it)) }
        val deadline = System.currentTimeMillis() + 5_000
        while (posts.none { "get_queue" in it } && System.currentTimeMillis() < deadline) delay(20)
        delay(300)
        // 30 rows, 25 to a queue request: two requests, not thirty.
        assertEquals(2, posts.count { "get_queue" in it }, posts.toString())
        counts.close()
    }
    @Test fun nothingIsAskedUnderDataSaverOrForCollections() = runBlocking {
        val posts = CopyOnWriteArrayList<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val saver = PlayCounts(PlayCountEnricher(PlayCountFetcher { url, _ -> posts += url; null }, scope), { true }, scope)
        repeat(5) { saver.want(song(it)) }
        val plain = PlayCounts(PlayCountEnricher(PlayCountFetcher { url, _ -> posts += url; null }, scope), { false }, scope)
        plain.want(ProviderHomeCard("An album", "Artist", null, browseId = "MPREb_x", kind = CatalogKind.Album))
        delay(PLAY_COUNT_GATHER_MS * 4)
        assertTrue(posts.isEmpty(), posts.toString())
        saver.close(); plain.close()
    }
    @Test fun theCountFollowsTheLineUnlessItIsAlreadyThere() {
        assertEquals("Artist \u00b7 1.7B plays", withPlayCount("Artist", "1.7B plays"))
        assertEquals("Artist \u2022 406M views", withPlayCount("Artist \u2022 406M views", "406M plays"))
        assertEquals("Artist", withPlayCount("Artist", null))
        assertEquals("851M plays", withPlayCount("", "851M plays"))
        assertEquals("406M plays", ProviderHomeCard("S", "A", null, videoId = "x", facts = CardFacts(count = "406M views")).printedPlayCount())
        assertNull(ProviderHomeCard("S", "A", null, videoId = "x", facts = CardFacts(count = "12 songs")).printedPlayCount())
    }
}
