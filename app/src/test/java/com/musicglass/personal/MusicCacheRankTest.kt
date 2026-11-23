package com.musicglass.personal

import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import java.io.File
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test

/** Cache reduction, stage 3: the free-space floor's order counts plays. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class MusicCacheRankTest {
    private val day = 86_400_000L
    private val cache = Proxy.newProxyInstance(Cache::class.java.classLoader, arrayOf(Cache::class.java)) { _, m, _ -> error("unexpected ${m.name}") } as Cache
    private fun key(id: String) = audioStreamCacheKey("me", id, 251, "audio/webm", 128_000, sabr = false)
    private fun span(id: String, touchedDay: Long) = CacheSpan(key(id), 0, 10, touchedDay * day, File("$id.v3.exo"))
    private fun evictor() = FreeSpaceCacheEvictor(File("."), keepFree = 0) { Long.MAX_VALUE }
    private fun FreeSpaceCacheEvictor.order() = orderForTest().map { parseAudioCacheKey(it.key)!!.second }

    @Test fun `three days per play, at most twenty plays`() {
        assertEquals(10L, cacheRank(10, 0))
        assertEquals(10 + 3 * day, cacheRank(10, 1))
        assertEquals(10 + 60 * day, cacheRank(10, 20))
        assertEquals(10 + 60 * day, cacheRank(10, 500))
    }

    @Test fun `with no counts the order is least recently used, as before`() {
        val e = evictor()
        listOf(span("c", 30), span("a", 10), span("b", 20)).forEach { e.onSpanAdded(cache, it) }
        assertEquals(listOf("a", "b", "c"), e.order())
    }

    @Test fun `a much-played song outlasts newer songs heard once, and counts re-rank spans already held`() {
        val e = evictor()
        listOf(span("favourite", 10), span("new", 20), span("newer", 25)).forEach { e.onSpanAdded(cache, it) }
        e.setPlays(mapOf(("me" to "favourite") to 5, ("you" to "new") to 20))
        // 10 + 15 days = 25, tied with newer's 25, so the span order breaks it; new's plays are another scope's.
        assertEquals("new", e.order().first())
        e.played("me", "favourite")
        assertEquals(listOf("new", "newer", "favourite"), e.order())
        e.setPlays(emptyMap())
        assertEquals(listOf("favourite", "new", "newer"), e.order())
        // A removed span leaves the order whatever its rank was.
        e.played("me", "new"); e.onSpanRemoved(cache, e.orderForTest().first { parseAudioCacheKey(it.key)!!.second == "new" })
        assertEquals(listOf("favourite", "newer"), e.order())
    }
}
