package com.musicglass.data

import kotlin.io.path.createTempDirectory
import kotlin.test.*

class PagedLibraryReadTest {
    @Test
    fun pagesPreserveEveryTrackFieldAndScopeAcrossRestart() {
        val directory = createTempDirectory("riff-library-page-").toFile()
        val first = TrackRecord(
            scope = "local", id = "first", title = "alpha", artist = "Artist", album = "Album",
            durationMs = 123456L, sourceKind = "youtube", sourcePath = "riff://stream/recording",
            fileIdentity = "recording-identity", artistId = "artist-id", albumId = "album-id",
            artworkKey = "art-key", artworkUrl = "https://example.com/art.jpg", available = false,
            codec = "opus", addedMs = 1234L, isEpisode = true
        )
        val second = TrackRecord("local", "second", "Beta", addedMs = 5678L)
        try {
            SqliteLibraryRepository(directory).use { store ->
                store.upsertAll(sequenceOf(second, first, first.copy(scope = "guest", title = "Private")))
                assertEquals(listOf(first), store.tracks("local", 1))
                assertEquals(listOf(second), store.tracks("local", 1, 1))
                assertTrue(store.tracks("local", 1, 2).isEmpty())
                assertEquals(listOf("Private"), store.tracks("guest").map { it.title })
            }
            SqliteLibraryRepository(directory).use { store ->
                assertEquals(listOf(first, second), store.tracks("local"))
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun cachedRowsRespectConflictUpdatesRollbackAndExternalCommits() {
        val directory = createTempDirectory("riff-library-cache-").toFile()
        val original = TrackRecord(
            "local", "recording", "Original", artworkKey = "kept-art", addedMs = 10L, isEpisode = true
        )
        try {
            SqliteLibraryRepository(directory).use { store ->
                store.upsertAll(sequenceOf(original))
                assertEquals(original, store.tracks("local").single())
                assertTrue(store.tracks("local", 1, Long.MAX_VALUE).isEmpty())
                store.upsertAll(sequenceOf(original.copy(title = "Updated", artworkKey = null, addedMs = 20L, isEpisode = false)))
                val updated = original.copy(title = "Updated")
                assertEquals(updated, store.tracks("local").single())
                assertFailsWith<IllegalStateException> {
                    store.transaction {
                        upsertAll(sequenceOf(updated.copy(title = "Rolled back")))
                        assertEquals("Rolled back", tracks("local").single().title)
                        error("Injected rollback")
                    }
                }
                assertEquals(updated, store.tracks("local").single())
                java.sql.DriverManager.getConnection("jdbc:sqlite:${directory.resolve("library.sqlite").absolutePath}").use { connection ->
                    connection.createStatement().use { it.executeUpdate("UPDATE track SET title='External' WHERE scope='local' AND id='recording'") }
                }
                assertEquals(updated.copy(title = "External"), store.tracks("local").single())
                store.setArtwork("local", "recording", "new-art")
                assertEquals("new-art", store.tracks("local").single().artworkKey)
                store.upsert(TrackRecord("local", "new", "AAA"))
                assertEquals(listOf("new", "recording"), store.tracks("local").map { it.id })
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun librariesBeyondTheCacheCapStillReadTheirFirstAndLastPages() {
        val directory = createTempDirectory("riff-library-page-cap-").toFile()
        try {
            SqliteLibraryRepository(directory).use { store ->
                store.upsertAll((0..50_000).asSequence().map { index ->
                    TrackRecord("local", "track-$index", index.toString().padStart(5, '0'), addedMs = index.toLong())
                })
                assertEquals(50_001L, store.count("local"))
                assertEquals(listOf("track-0", "track-1"), store.tracks("local", 2).map { it.id })
                assertEquals(listOf("track-49999", "track-50000"), store.tracks("local", 2, 49_999).map { it.id })
                assertTrue(store.tracks("local", 1, 50_001).isEmpty())
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun longIdentifiersStillPageWhenTheOrderingSnapshotExceedsItsByteBudget() {
        val directory = createTempDirectory("riff-library-long-identifiers-").toFile()
        val prefix = "x".repeat(32_760)
        try {
            SqliteLibraryRepository(directory).use { store ->
                store.upsertAll((0 until 130).asSequence().map { index ->
                    TrackRecord("local", prefix + index.toString().padStart(8, '0'), index.toString().padStart(3, '0'))
                })
                assertEquals(130L, store.count("local"))
                assertEquals(listOf("128", "129"), store.tracks("local", 2, 128).map { it.title })
                assertEquals(32_768, store.tracks("local", 1).single().id.length)
            }
        } finally {
            directory.deleteRecursively()
        }
    }

}
