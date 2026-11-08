package com.musicglass.desktop

import com.musicglass.data.SqliteLibraryRepository
import com.musicglass.data.TrackRecord
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.system.measureTimeMillis
import kotlin.test.*

class LargeLibraryBenchmarkTest {
    @Test
    fun benchmarkLargeLibraryScaleAndColdRecovery() {
        val tempDir = Files.createTempDirectory("riff-library-bench").toFile()
        val scope = "account-primary"
        val count = 50_000
        var queryTimeMs = 0L
        try {
            SqliteLibraryRepository(tempDir).use { db ->
                val insertTimeMs = measureTimeMillis {
                    db.upsertAll((0 until count).asSequence().map { i ->
                        TrackRecord(
                            scope = scope,
                            id = "track-$i",
                            title = "Track Title ${i.toString().padStart(5, '0')}",
                            artist = if (i % 2 == 0) "Artist Even" else "Artist Odd",
                            album = "Album ${i / 10}",
                            durationMs = 180_000L + (i % 5000),
                            addedMs = 1_700_000_000_000L + i
                        )
                    })
                }
                println("Inserted 50,000 library items in ${insertTimeMs}ms")

                // The real repository caps each page at 5,000 and orders by title, then ID.
                var items: List<TrackRecord> = emptyList()
                queryTimeMs = measureTimeMillis { items = readAll(db, scope, count) }
                println("Queried 50,000 library items in ${queryTimeMs}ms")
                assertEquals(count, items.size)
                assertEquals((0 until count).map { "track-$it" }, items.map { it.id })

                val checkpointTimeMs = measureTimeMillis {
                    DriverManager.getConnection("jdbc:sqlite:${tempDir.resolve("library.sqlite").absolutePath}").use { connection ->
                        connection.createStatement().use { statement ->
                            statement.executeQuery("PRAGMA wal_checkpoint(TRUNCATE)").use { result ->
                                assertTrue(result.next())
                                assertEquals(0, result.getInt(1), "Checkpoint must not be busy")
                            }
                        }
                    }
                }
                println("Checkpointed WAL for 50,000 items in ${checkpointTimeMs}ms")
                assertEquals(0L, tempDir.resolve("library.sqlite-wal").length())
            }

            val coldRecoveryTimeMs = measureTimeMillis {
                SqliteLibraryRepository(tempDir).use { recoveredDb ->
                    val recoveredItems = readAll(recoveredDb, scope, count)
                    assertEquals(count, recoveredItems.size)
                    assertEquals((0 until count).map { "track-$it" }, recoveredItems.map { it.id })
                    assertEquals("track-${count - 1}", recoveredItems.maxBy { it.addedMs }.id)
                    assertEquals("ok", recoveredDb.integrity())
                }
            }
            println("Cold recovered 50,000 items in ${coldRecoveryTimeMs}ms")
            assertTrue(queryTimeMs < 100, "50k items query must execute under 100ms (actual: ${queryTimeMs}ms)")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun readAll(db: SqliteLibraryRepository, scope: String, count: Int): List<TrackRecord> =
        buildList {
            for (offset in 0 until count step 5000) {
                addAll(db.tracks(scope, 5000, offset.toLong()))
            }
        }
}
