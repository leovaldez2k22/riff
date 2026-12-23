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

}
