package com.musicglass.desktop

import com.musicglass.data.HistoryRepository
import com.musicglass.data.ListeningSpan
import com.musicglass.data.PrivacyPreferences
import com.musicglass.data.PlaylistRepository
import com.musicglass.data.SqliteLibraryRepository
import com.musicglass.data.TrackRecord
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import java.time.ZoneId
import kotlinx.serialization.json.*
import kotlin.test.*

class StorageAndCacheContractTest {
    @Test
    fun databaseRecordsHistoryAndPerformsWalCheckpoint() {
        val tempDir = Files.createTempDirectory("riff-db-test-").toFile()
        val snapshot = buildJsonObject {
            put("schema", 1)
            put("current", "track-1")
            put("position", 12000L)
            putJsonArray("queue") {
                add("track-1")
                add("track-2")
            }
        }
        try {
            SqliteLibraryRepository(tempDir).use { db ->
                db.upsert(TrackRecord("personal", "track-1", "Cinnamon Girl", "Lana Del Rey", durationMs = 218000L))
                val history = HistoryRepository(db, ZoneId.of("UTC"))
                history.record(ListeningSpan("personal", "ev-1", "play-1", "track-1", 1000L, 5000L))
                val recent = history.summary("personal")
                assertEquals(1L, recent.plays)
                assertEquals("track-1", recent.topTracks.single().first.id)
                assertEquals(0L, history.summary("guest").plays)

                DesktopSessionRepository(tempDir).use { session ->
                    session.save(snapshot, 1L)
                    assertEquals(12000L, session.load()?.get("position")?.jsonPrimitive?.long)
                }

                DriverManager.getConnection("jdbc:sqlite:${File(tempDir, "library.sqlite").absolutePath}").use { connection ->
                    connection.createStatement().use { statement ->
                        statement.executeQuery("PRAGMA journal_mode").use { result ->
                            assertTrue(result.next())
                            assertEquals("wal", result.getString(1))
                        }
                        statement.executeQuery("PRAGMA wal_checkpoint(TRUNCATE)").use { result ->
                            assertTrue(result.next())
                            assertEquals(0, result.getInt(1), "Checkpoint must not be busy")
                        }
                    }
                }
                assertEquals(0L, File(tempDir, "library.sqlite-wal").length(), "WAL must be truncated after checkpoint")
            }

            SqliteLibraryRepository(tempDir).use { coldDb ->
                assertEquals(1L, HistoryRepository(coldDb, ZoneId.of("UTC")).summary("personal").plays)
                assertEquals("ok", coldDb.integrity())
            }
            DesktopSessionRepository(tempDir).use { session ->
                assertEquals(snapshot, session.load())
                assertEquals("track-1", session.load()?.get("current")?.jsonPrimitive?.content)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun databasePersistsLibraryPlaylistsAndEncoreStats() {
        val tempDir = Files.createTempDirectory("riff-db-full-").toFile()
        val item = TrackRecord(
            scope = "work", id = "song-101", title = "Starboy", artist = "The Weeknd",
            album = "Starboy", durationMs = 230000L, artworkUrl = "https://example.com/starboy.jpg",
            addedMs = 1700000000L
        )
        var playlistId = ""
        try {
            SqliteLibraryRepository(tempDir).use { db ->
                db.upsert(item)
                val library = db.tracks("work")
                assertEquals(1, library.size)
                assertEquals("song-101", library.single().id)
                assertTrue(db.tracks("guest").isEmpty())

                val playlists = PlaylistRepository(db)
                playlistId = playlists.create("work", "Favorites")
                playlists.add("work", playlistId, item)
                playlists.add("work", playlistId, item.copy(id = "song-102"))
                assertEquals(1, playlists.list("work").size)
                assertEquals(listOf("song-101", "song-102"), playlists.entries("work", playlistId).map { it.track.id })
                assertTrue(playlists.list("guest").isEmpty())

                // Production Encore derives its totals from actual heard spans, each at most 5 seconds.
                db.setPrivacy("work", PrivacyPreferences(retentionDays = 0))
                val history = HistoryRepository(db, ZoneId.of("UTC"))
                val startedMs = 1_791_072_000_000L
                db.transaction {
                    repeat(7200) { i ->
                        history.record(ListeningSpan("work", "span-$i", "play-${i / 46}", item.id, startedMs + i * 5000L, 5000L))
                    }
                }
                val stats = history.summary("work", startedMs, startedMs + 36_000_000L)
                assertEquals(36_000_000L, stats.listenedMs)
                assertEquals("song-101", stats.topTracks.single().first.id)
                assertEquals("The Weeknd", stats.topTracks.single().first.artist)
            }

            SqliteLibraryRepository(tempDir).use { coldDb ->
                // Playlist.add persists its second track too; verify the original library item survives intact.
                assertEquals(item.title, coldDb.get("work", item.id)?.title)
                assertEquals(item.artworkUrl, coldDb.get("work", item.id)?.artworkUrl)
                assertEquals(2, coldDb.tracks("work").size)
                val playlists = PlaylistRepository(coldDb)
                assertEquals(1, playlists.list("work").size)
                assertEquals(2, playlists.entries("work", playlistId).size)
                assertEquals(36_000_000L, HistoryRepository(coldDb, ZoneId.of("UTC")).summary("work").listenedMs)
                assertEquals("ok", coldDb.integrity())
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }
    @Test
    fun audioCacheWritesReadsAndEnforcesQuotas() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "riff-cache-test-" + System.currentTimeMillis())
        tempDir.mkdirs()
        try {
            // 1 KB max cache for testing eviction
            val cache = DesktopAudioCache(tempDir, maxSizeBytes = 1024L)
            val data1 = ByteArray(600) { 1 }
            val complete1 = cache.writeData("track-1", 0L, data1, totalLength = 600L)
            assertTrue(complete1)
            assertTrue(cache.isCached("track-1"))

            // Verify read
            val readBytes = cache.readData("track-1", 0L, 100)
            assertNotNull(readBytes)
            assertEquals(100, readBytes.size)

            // Writing second block that exceeds 1 KB total forces eviction of oldest
            val data2 = ByteArray(600) { 2 }
            cache.writeData("track-2", 0L, data2, totalLength = 600L)

            // Track 1 should be evicted to honor 1 KB quota
            assertFalse(cache.isCached("track-1"))
            assertTrue(cache.isCached("track-2"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun audioCacheUsesSha256HashingAndTracksByteRanges() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "riff-sha256-test-" + System.currentTimeMillis())
        tempDir.mkdirs()
        try {
            val cache = DesktopAudioCache(tempDir, maxSizeBytes = 10L * 1024 * 1024)
            val key = "scope:spotify_yt_12345:high_aac"
            val keyHash = DesktopAudioCache.sha256Hex(key)

            // Write first 1000 bytes
            val chunk1 = ByteArray(1000) { 0x42 }
            val completed1 = cache.writeData(key, 0L, chunk1, totalLength = 2000L)
            assertFalse(completed1, "Resource is not complete yet")

            // Verify file name uses SHA-256 hash
            val targetFile = File(tempDir, "$keyHash.pcm")
            assertTrue(targetFile.exists(), "Cache file must be named using SHA-256 hex hash")
            assertEquals(1000L, targetFile.length())

            val res = cache.getResource(key)
            assertNotNull(res)
            assertEquals(1, res.ranges.size)
            assertEquals(0L, res.ranges[0].startOffset)
            assertEquals(999L, res.ranges[0].endOffset)
            assertTrue(res.hasCoverage(0L, 500))
            assertFalse(res.hasCoverage(500L, 1000))

            // Write second contiguous chunk 1000..1999 to complete the resource
            val chunk2 = ByteArray(1000) { 0x43 }
            val completed2 = cache.writeData(key, 1000L, chunk2, totalLength = 2000L)
            assertTrue(completed2, "Resource must be complete after writing all 2000 bytes")
            assertTrue(cache.isCached(key))
            assertEquals(1, cache.getResource(key)?.ranges?.size, "Contiguous ranges must be merged")
        } finally {
            tempDir.deleteRecursively()
        }
    }

}
