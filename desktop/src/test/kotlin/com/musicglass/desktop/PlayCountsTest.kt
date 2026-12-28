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
    /** 28 December 2026: "3.3bn plays" read as no number, so an artist's top songs lost their bars. */
    @Test fun britishCountsAreReadAndWrittenLikeTheOthers() {
        kotlin.test.assertEquals(3_300_000_000L, com.musicglass.desktop.countNumber("3.3bn plays"))
        kotlin.test.assertEquals(501_000_000L, com.musicglass.desktop.countNumber("501m monthly audience"))
        kotlin.test.assertEquals("Artist \u00b7 501M monthly audience", com.musicglass.desktop.inRiffDots("Artist \u2022 501m monthly audience"))
        kotlin.test.assertEquals("3.3B plays", com.musicglass.desktop.normalizePlayCountLabel("3.3bn views"))
        kotlin.test.assertEquals("28.7M", com.musicglass.desktop.inRiffCounts("28.7m"))
        // 28 December 2026: a card's count has a non-breaking space before "plays", so an artist's Top songs still said
        // "3.3bn" and "2.5bn".
        kotlin.test.assertEquals("3.3B plays", com.musicglass.desktop.inRiffCounts("3.3bn\u00a0plays"))
        kotlin.test.assertEquals("2.5B", com.musicglass.desktop.CardFacts(count = com.musicglass.desktop.inRiffCounts("2.5bn\u00a0plays"), number = 2_500_000_000L).short)
        // Home's Song mixes put the count after the artist themselves, and said "3.6bn plays".
        kotlin.test.assertEquals("ZAYN \u00b7 3.6B plays", com.musicglass.desktop.homeSongLine(com.musicglass.desktop.ProviderHomeCard("Dusk Till Dawn", "ZAYN", null,
            videoId = "abcdefghijk", kind = com.musicglass.desktop.CatalogKind.Song, facts = com.musicglass.desktop.CardFacts(count = "3.6bn plays"))))
        kotlin.test.assertEquals("Song \u00b7 blink-182 \u00b7 Route 66b", com.musicglass.desktop.inRiffDots("Song \u2022 blink-182 \u2022 Route 66b"))
    }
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
        assertEquals("Artist \u00b7 406M views", withPlayCount("Artist \u2022 406M views", "406M plays"))
        assertEquals("Artist", withPlayCount("Artist", null))
        assertEquals("851M plays", withPlayCount("", "851M plays"))
        assertEquals("406M plays", ProviderHomeCard("S", "A", null, videoId = "x", facts = CardFacts(count = "406M views")).printedPlayCount())
        assertNull(ProviderHomeCard("S", "A", null, videoId = "x", facts = CardFacts(count = "12 songs")).printedPlayCount())
    }
}
