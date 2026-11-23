package com.musicglass.personal

import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Cache reduction, stage 0: tags, the listing, protection, removal and the census. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [36])
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class MusicCacheEntriesTest {
    private val folder: File = Files.createTempDirectory("music-cache").toFile()
    private val database = StandaloneDatabaseProvider(RuntimeEnvironment.getApplication())
    private var cache = SimpleCache(folder, NoOpCacheEvictor(), database)
    private val index = CachedStreamIndex(File(folder.parentFile, "${folder.name}-index.tsv"))

    @After fun tearDown() { CacheProtection.clearForTest(); cache.release() }

    private fun key(scope: String, id: String) = audioStreamCacheKey(scope, id, 251, "audio/webm", 144_000, sabr = false)
    /** Writes through the cache as playback does, from a stand-in network. */
    private fun write(key: String, bytes: Int) {
        val source = CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory { ByteArrayDataSource(ByteArray(bytes) { 7 }) }.createDataSource()
        source.open(DataSpec.Builder().setUri("https://x").setKey(key).build())
        val buffer = ByteArray(4_096)
        while (source.read(buffer, 0, buffer.size) >= 0) { /* written through */ }
        source.close()
    }

    @Test fun `a song's key names its scope and video id, other keys none`() {
        assertEquals("me" to "abc", parseAudioCacheKey(key("me", "abc")))
        assertEquals("device-local" to "abc", parseAudioCacheKey(audioStreamCacheKey("device-local", "abc", 251, "audio/webm", 1, sabr = true)))
        assertNull(parseAudioCacheKey("lyrics:abc"))
    }

    @Test fun `tags survive the cache being opened again`() {
        val k = key("me", "src")
        write(k, 1_000)
        tagCacheEntry(cache, k, "me", "track", "High")
        cache.release()
        cache = SimpleCache(folder, NoOpCacheEvictor(), database)
        val entry = listCacheEntries(cache, emptyMap()).single()
        assertEquals("track", entry.trackId); assertEquals("me", entry.scope); assertEquals("High", entry.quality)
        assertFalse("not heard until a play counts as listened", entry.heard)
        assertEquals(1, markCacheHeard(cache, "me", "track"))
        cache.release()
        cache = SimpleCache(folder, NoOpCacheEvictor(), database)
        assertTrue(listCacheEntries(cache, emptyMap()).single().heard)
    }

    @Test fun `the listing reports bytes and last played, and names an untagged entry from the index or its key`() {
        val before = System.currentTimeMillis()
        write(key("me", "a"), 1_500); write(key("me", "b"), 700)
        val entries = listCacheEntries(cache, mapOf(key("me", "a") to IndexedSong("me", "trackA", "Low"))).associateBy { it.key }
        val a = entries.getValue(key("me", "a")); val b = entries.getValue(key("me", "b"))
        assertEquals(1_500, a.bytes); assertEquals("trackA", a.trackId); assertEquals("Low", a.quality)
        assertEquals("b", b.trackId); assertNull(b.quality)
        assertTrue("an entry from before the tags counts as heard", a.heard && b.heard)
        assertTrue(a.lastPlayedMs >= before)
    }

    @Test fun `heard is per scope and a second tag keeps it`() {
        write(key("me", "x"), 10); write(key("you", "x"), 10)
        tagCacheEntry(cache, key("me", "x"), "me", "x", "High"); tagCacheEntry(cache, key("you", "x"), "you", "x", "High")
        assertEquals(1, markCacheHeard(cache, "me", "x"))
        assertEquals(0, markCacheHeard(cache, "me", "x"))
        tagCacheEntry(cache, key("me", "x"), "me", "x", "Medium")
        val heard = listCacheEntries(cache, emptyMap()).associate { it.scope to it.heard }
        assertEquals(mapOf("me" to true, "you" to false), heard)
    }

    @Test fun `removal takes the entry and its index line, and never a protected song`() {
        write(key("me", "gone"), 100); write(key("me", "playing"), 100)
        index.put("me", "gone", "High", CachedStreamEntry(key("me", "gone"), 251, "audio/webm", 144_000, 100, 1_000, null, null, false))
        CacheProtection.hold("player", setOf("playing"))
        val removed = removeCacheEntries(cache, index, listCacheEntries(cache, emptyMap()))
        assertEquals(listOf(key("me", "gone")), removed.map { it.key })
        assertEquals(setOf(key("me", "playing")), cache.keys)
        assertNull(index.get("me", "gone", "High"))
        CacheProtection.release("player")
        assertEquals(1, removeCacheEntries(cache, index, listCacheEntries(cache, emptyMap())).size)
    }

    @Test fun `the census line counts ages, unheard and downloaded songs, and the event log keeps it`() {
        val day = 86_400_000L; val now = 100 * day
        val entries = listOf(
            CacheEntryInfo("k1", "me", "a", "High", 1_048_576, now - 1 * day, heard = true),
            CacheEntryInfo("k2", "me", "b", "High", 2_097_152, now - 40 * day, heard = false),
            CacheEntryInfo("k3", "me", "c", null, 1_048_576, now - 95 * day, heard = true),
            CacheEntryInfo("other", null, null, null, 524_288, now, heard = true))
        val line = cacheCensus(entries, now) { _, id -> id == "c" }
        assertEquals("cache_census entries=4 songs=3 mb=4.5 over_7d_mb=3.0 over_30d_mb=3.0 over_90d_mb=1.0" +
            " unheard=1 unheard_mb=2.0 downloaded=1 downloaded_mb=1.0 untagged=1", line)
        assertEquals(line, DiagnosticEvent.parse(line).toString())
    }

    @Test fun `a play is heard once, at the listened threshold, and again on the next play`() {
        val marked = mutableListOf<String>()
        val heard = CacheHeard { scope, id -> marked += "$scope/$id" }
        heard.tick("me", "a", 200_000, 5_000, newPlay = true)
        repeat(4) { heard.tick("me", "a", 200_000, 5_000, newPlay = false) }
        assertEquals(emptyList<String>(), marked)
        heard.tick("me", "a", 200_000, 5_000, newPlay = false)
        repeat(3) { heard.tick("me", "a", 200_000, 5_000, newPlay = false) }
        assertEquals(listOf("me/a"), marked)
        heard.tick("me", "short", 20_000, 5_000, newPlay = true)
        heard.tick("me", "short", 20_000, 5_000, newPlay = false)
        assertEquals("half of a short song is enough", listOf("me/a", "me/short"), marked)
        assertEquals(30_000L, listenedThresholdMs(200_000)); assertEquals(10_000L, listenedThresholdMs(20_000))
    }
}
