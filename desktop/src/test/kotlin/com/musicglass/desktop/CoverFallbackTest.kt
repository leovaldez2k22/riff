package com.musicglass.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

/** Owner, 10 December 2026: the phone's 20 stand-in covers for collections without a picture. */
class CoverFallbackTest {
    @Test fun everyStandInCoverDecodes() {
        // Keys chosen so each of the 20 indices is hit.
        val keys = generateSequence(0) { it + 1 }.map { "k$it" }.distinctBy { coverFallbackIndex(it) }.take(COVER_FALLBACK_COUNT).toList()
        assertEquals(COVER_FALLBACK_COUNT, keys.size)
        for (key in keys) assertNotNull(coverFallbackBitmap(key), key).also { assertEquals(true, it.width > 0 && it.height > 0) }
        assertSame(coverFallbackBitmap(keys[0]), coverFallbackBitmap(keys[0]), "decoded once and kept")
    }
    @Test fun theSameKeyPicksTheSameCoverAsThePhone() {
        // The phone: Math.floorMod(key.hashCode(), 20).
        for (key in listOf("MPREb_abc", "VLPL123", "Lofi:Artist", "")) assertEquals(Math.floorMod(key.hashCode(), 20), coverFallbackIndex(key))
    }
    @Test fun onlyCollectionsGetAStandIn() {
        val album = ProviderHomeCard("An album", "Artist", null, browseId = "MPREb_x")
        val song = ProviderHomeCard("A song", "Artist", null, videoId = "dQw4w9WgXcQ")
        assertEquals("MPREb_x", album.collectionFallbackKey()); assertNull(song.collectionFallbackKey())
    }
}
