package com.musicglass.desktop

import androidx.compose.ui.ImageComposeScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Task 13.6: desktop ports of Android 0.40.0 cache reduction tests:
 * `MusicCacheRulesTest`, `MusicCacheRankTest`, `WholeSongLoadingTest`, `LongSongFetchTest`, `StorageScreenTest`,
 * artwork 100 MB cap, and clock-moved forced-sweep census.
 */
class DesktopCacheReductionTest {
    @get:Rule val temp = TemporaryFolder()
    private val now = 1_800_000_000_000L

    private fun entry(
        key: String,
        scope: String? = "account_a",
        trackId: String? = key,
        quality: String? = "AUTO",
        bytes: Long = 4_000_000L,
        daysAgo: Long = 0,
        heard: Boolean = true,
    ) = CacheEntryInfo(key, scope, trackId, quality, bytes, now - daysAgo * CACHE_DAY_MS, heard)

    // --- Stage 0, 1 & 2 (MusicCacheRulesTest) ---

    @Test fun cacheRulesSkipNeverHeardDownloadedScopeQualityAndAge() {
        val entries = listOf(
            entry("k1", trackId = "t1", heard = false, daysAgo = 0),
            entry("k2", trackId = "t2", heard = true, daysAgo = 0),
            entry("k3", trackId = "t3", heard = false, daysAgo = 2),
            entry("k4", trackId = "t4", heard = false, daysAgo = 4),
            entry("k5", scope = "account_b", trackId = "t5", quality = "HIGH", daysAgo = 40),
            entry("k6", trackId = "t6", quality = "HIGH", daysAgo = 1),
            entry("k7", trackId = "t7", quality = null, daysAgo = 1),
        )
        // Rule 4: skip removes only unheard; heard favourites stay
        assertEquals(listOf("k1"), CacheRules.skipped(entries, "account_a", "t1").map { it.key })
        assertTrue(CacheRules.skipped(entries, "account_a", "t2").isEmpty())
        // Rule 4 second half: unheard 2 days kept, 4 days removed
        assertEquals(listOf("k4"), CacheRules.neverHeard(entries, now).map { it.key })
        // Rules 5 & 7: songs of one scope only
        assertEquals(listOf("k2"), CacheRules.ofSongs(entries, "account_a", setOf("t2", "t5")).map { it.key })
        // Rule 6 account: sign-out removes only that scope
        assertEquals(listOf("k5"), CacheRules.ofScope(entries, "account_b").map { it.key })
        // Rule 6 quality: Low always stays in use; untagged left to age expiry
        val inUse = cacheQualitiesInUse(StreamQuality.Medium, StreamQuality.Low)
        assertTrue("LOW" in inUse && "AUTO" in inUse && "HIGH" !in inUse)
        assertEquals(setOf("k5", "k6"), CacheRules.staleQuality(entries, inUse).map { it.key }.toSet())
        // Stage 2: age expiry & Never (0)
        assertEquals(listOf("k5"), CacheRules.aged(entries, now, 30).map { it.key })
        assertTrue(CacheRules.aged(entries, now, 0).isEmpty())
        // Sweep order: never_heard -> downloaded -> quality -> aged, counted once each
        val picks = sweepPicks(entries, now, 30, inUse) { scope, id -> scope == "account_a" && id == "t2" }
        assertEquals(listOf("k4"), picks["never_heard"]!!.map { it.key })
        assertEquals(listOf("k2"), picks["downloaded"]!!.map { it.key })
        assertEquals(setOf("k5", "k6"), picks["quality"]!!.map { it.key }.toSet())
        assertTrue("k5 already taken by quality", picks["aged"]!!.isEmpty())
        // Skip tracker + listened threshold
        assertEquals(30_000L, listenedThresholdMs(200_000L))
        assertEquals(10_000L, listenedThresholdMs(20_000L))
        var skippedPair: Pair<String, String>? = null
        val skips = CacheSkips { s, t -> skippedPair = s to t }
        skips.playing("account_a", "t1")
        skips.moved("account_a", "t2", skipped = true)
        assertEquals("account_a" to "t1", skippedPair)
    }

    // --- Stage 3 (MusicCacheRankTest) ---

    @Test fun playCountAwareEvictionRankAndPersistentOrder() {
        val base = now - 10 * CACHE_DAY_MS
        assertEquals(base, cacheRank(base, 0))
        assertEquals(base + 3 * CACHE_DAY_MS, cacheRank(base, 1))
        assertEquals(base + 60 * CACHE_DAY_MS, cacheRank(base, 20))
        assertEquals("capped at 20 plays", cacheRank(base, 20), cacheRank(base, 100))

        // Real PersistentAudioBlocks evicts lowest-ranked (0 plays) before frequently played (10 plays)
        val root = temp.newFolder("verified-blocks")
        val payload = ByteArray(262_144) { 7 }
        PersistentAudioBlocks(root, "rep-fav", budget = 10_000_000L, entryTag = CacheEntryTag("guest", "fav", "AUTO")).use { b ->
            b.write(0, payload.size.toLong(), payload)
        }
        Thread.sleep(20)
        PersistentAudioBlocks(root, "rep-once", budget = 10_000_000L, entryTag = CacheEntryTag("guest", "once", "AUTO")).use { b ->
            b.write(0, payload.size.toLong(), payload)
        }
        // Trigger eviction with a tight budget so one existing folder must go; "fav" has 10 plays so "once" is evicted first
        PersistentAudioBlocks(
            root, "rep-new",
            budget = 4_500_000L,
            entryTag = CacheEntryTag("guest", "new", "AUTO"),
            playCounts = { mapOf(("guest" to "fav") to 10) },
        ).use { b -> b.write(0, payload.size.toLong(), payload) }
        val store = DesktopCacheStore(root)
        val remaining = store.entries().mapNotNull { it.trackId }.toSet()
        assertTrue("favourite with 10 plays survives eviction: $remaining", "fav" in remaining)
        assertFalse("0-play entry evicted first: $remaining", "once" in remaining)
    }

    // --- Stage 4 & 4b / Phase 15.18 (WholeSongLoadingTest & LongSongFetchTest) ---

    @Test fun wholeSongAndLongSongFetchRules() {
        assertTrue(wholeSongAllowed(dataSaver = false, metered = false))
        assertTrue("Phase 15.18: metered network allows whole-song loading when Data saver is off", wholeSongAllowed(dataSaver = false, metered = true))
        assertFalse(wholeSongAllowed(dataSaver = true, metered = false))
        assertFalse(wholeSongAllowed(dataSaver = true, metered = true))
        assertNull(desktopAheadLimitMs(dataSaver = false, metered = false))
        assertNull(desktopAheadLimitMs(dataSaver = false, metered = true))
        assertEquals(DATA_SAVER_AHEAD_MS, desktopAheadLimitMs(dataSaver = true, metered = false))
        assertEquals(DATA_SAVER_AHEAD_MS, desktopAheadLimitMs(dataSaver = true, metered = true))
        // Stage 4b: 14 min+ tracks use long-song piece policy; no 15-min cap
        assertFalse(longSongPieces("key", 10 * 60_000L))
        assertTrue(longSongPieces("key", 20 * 60_000L))
        assertFalse(longSongPieces(null, 20 * 60_000L))
        assertTrue(longSongFetchWanted(offered = true, playing = true, dataSaver = false, metered = false))
        assertTrue("Phase 15.18: long-song fetch runs on metered connection with Data saver off", longSongFetchWanted(offered = true, playing = true, dataSaver = false, metered = true))
        assertFalse(longSongFetchWanted(offered = true, playing = true, dataSaver = true, metered = true))
        assertFalse(longSongFetchWanted(offered = true, playing = false, dataSaver = false, metered = false))
    }

    // --- Stage 0, 2 & 6: Forced sweep with clock moved forward + census + protection + downloads preserved ---

    @Test fun forcedSweepWithClockMovedForwardUpdatesCensusAndProtectsActiveAndDownloads() {
        DesktopCacheProtection.clearForTest()
        val dataRoot = temp.newFolder("riff-data")
        val blocksRoot = File(dataRoot, "audio-cache/verified-blocks")
        val downloadsDir = File(dataRoot, "downloads").apply { mkdirs() }
        val downloadedFile = File(downloadsDir, "keep-me.m4a").apply { writeBytes(ByteArray(12_345) { 3 }) }
        val payload = ByteArray(1024) { 9 }

        PersistentAudioBlocks(blocksRoot, "rep-old", entryTag = CacheEntryTag("account_a", "old_song", "AUTO")).use { it.write(0, 1024, payload) }
        PersistentAudioBlocks(blocksRoot, "rep-prot", entryTag = CacheEntryTag("account_a", "playing_song", "AUTO")).use { it.write(0, 1024, payload) }
        PersistentAudioBlocks(blocksRoot, "rep-unheard", entryTag = CacheEntryTag("account_a", "unheard_song", "AUTO")).use { it.write(0, 1024, payload) }

        val store = DesktopCacheStore(blocksRoot)
        assertEquals(1, store.markHeard("account_a", "old_song"))
        assertEquals(1, store.markHeard("account_a", "playing_song"))
        DesktopCacheProtection.hold("player", setOf("playing_song"))
        try {
            val baseNow = System.currentTimeMillis()
            val beforeCensus = cacheCensus(store.entries(), baseNow) { _, _ -> false }
            assertTrue("before census lists 3 songs: $beforeCensus", beforeCensus.contains("songs=3") && beforeCensus.contains("unheard=1"))

            // Move clock forward 35 days and run forced sweep
            val futureNow = baseNow + 35 * CACHE_DAY_MS
            val sweepLine = store.sweep(nowMs = futureNow, maxAgeDays = 30, force = true)
            assertNotNull(sweepLine)
            assertTrue("sweep removed 1 unheard and 1 aged: $sweepLine", sweepLine!!.contains("never_heard=1") && sweepLine.contains("aged=1"))
            // 24-hour guard blocks an unforced immediate second sweep
            assertNull(store.sweep(nowMs = futureNow + 60_000L, maxAgeDays = 30, force = false))

            val afterCensus = cacheCensus(store.entries(), futureNow) { _, _ -> false }
            assertTrue("protected song survived: $afterCensus", afterCensus.contains("songs=1"))
            assertTrue("downloads are never touched", downloadedFile.isFile && downloadedFile.length() == 12_345L)
        } finally {
            DesktopCacheProtection.clearForTest()
        }
    }

    // --- Stage 5 & 6: 100 MB artwork cap & offscreen StorageSettingsCard render ---

    @Test fun artworkLimitIs100MbAndStorageCardRendersOffscreen() {
        assertEquals(100L * 1024 * 1024, ARTWORK_DISK_LIMIT_BYTES)
        val dataRoot = temp.newFolder("riff-storage-ui")
        File(dataRoot, "lyrics").apply { mkdirs(); File(this, "a.lrc").writeText("[00:01.00]hello") }
        File(dataRoot, "cover-art").apply { mkdirs(); File(this, "cover.png").writeBytes(ByteArray(2048)) }
        val sizes = measureDesktopStorage(dataRoot, downloadCount = 4, downloadBytes = 24_000_000L)
        assertEquals(4, sizes.downloads)
        assertTrue(sizes.lyricsBytes > 0L)
        assertTrue(sizes.artworkBytes == 2048L)

        val scene = ImageComposeScene(width = 1100, height = 1400) {
            RiffTheme(reducedMotion = true) {
                StorageSettingsCard(dataRoot = dataRoot, downloadCount = 4, downloadBytes = 24_000_000L)
            }
        }
        try {
            scene.render()
            val text = scene.renderedText().joinToString("\n")
            assertTrue("renders Storage heading", text.contains("Storage"))
            assertTrue("renders Downloads row", text.contains("Downloads"))
            assertTrue("renders Playback cache row", text.contains("Playback cache"))
            assertTrue("renders age choices", text.contains("30 days") && text.contains("Never"))
            assertTrue("zero AWT windows opened", java.awt.Window.getWindows().isEmpty())
        } finally {
            scene.close()
        }
    }
}
