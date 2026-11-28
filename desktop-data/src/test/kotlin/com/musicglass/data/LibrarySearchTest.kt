package com.musicglass.data

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.sql.DriverManager
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Task 13.10 (D32): substring library search via FTS5 trigram + LIKE fallback for short words. */
class LibrarySearchTest {
    @get:Rule val temp = TemporaryFolder()

    private fun track(scope: String, id: String, title: String, artist: String = "Artist", album: String = "Album") =
        TrackRecord(
            scope = scope,
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationMs = 180_000L,
            sourceKind = "local",
            sourcePath = "/music/$id.mp3",
            fileIdentity = "id:$id",
            available = true,
            addedMs = 1_000L,
        )

    @Test
    fun substringMatchesAnywhereRequiresAllWordsFoldsAccentsAndIsolatesScopes() {
        val dir = temp.newFolder("search")
        SqliteLibraryRepository(dir).use { repo ->
            repo.upsert(track(Scopes.LOCAL, "t1", "Beat It", "Michael Jackson", "Thriller"))
            repo.upsert(track(Scopes.LOCAL, "t2", "Love Beats", "Studio Band", "Night"))
            repo.upsert(track(Scopes.LOCAL, "t3", "Unbearable", "Indie Trio", "Winter"))
            repo.upsert(track(Scopes.LOCAL, "t4", "Café del Mar", "Beyoncé", "Naïve"))
            repo.upsert(track(Scopes.LOCAL, "t5", "Other Song", "Different", "Record"))
            repo.upsert(track(Scopes.GUEST, "g1", "Unbearable Guest", "Guest Artist", "Guest Album"))

            // "bea" finds prefix, second-word start, and mid-word substring — only in requested scope.
            val bea = repo.search(Scopes.LOCAL, "bea").map { it.title }.toSet()
            assertEquals(setOf("Beat It", "Love Beats", "Unbearable"), bea)

            // Every typed word is required (3+ char + 2-char short word).
            val beaIt = repo.search(Scopes.LOCAL, "bea it").map { it.title }.toSet()
            assertEquals(setOf("Beat It"), beaIt)

            // Short 1-2 char word alone works via LIKE fallback.
            val itOnly = repo.search(Scopes.LOCAL, "it").map { it.title }.toSet()
            assertTrue("Beat It" in itOnly)
            assertTrue("Unbearable Guest" !in itOnly)

            // Case and accents are folded across title, artist, and album.
            assertEquals(listOf("Café del Mar"), repo.search(Scopes.LOCAL, "cafe beyonce").map { it.title })
            assertEquals(listOf("Café del Mar"), repo.search(Scopes.LOCAL, "naive").map { it.title })
            assertEquals(listOf("Café del Mar"), repo.search(Scopes.LOCAL, "CAFÉ").map { it.title })

            // Scopes never mix.
            assertEquals(listOf("Unbearable Guest"), repo.search(Scopes.GUEST, "bea").map { it.title })
        }
    }

    @Test
    fun migrationFromSchema17KeepsExistingLibraryWholeAndEnablesSubstringSearch() {
        val dir = temp.newFolder("migrate17")
        // Build a real schema-18 database, then roll it back to schema 17 (dropping searchable & using unicode61 track_fts).
        SqliteLibraryRepository(dir).use { repo ->
            repo.upsert(track(Scopes.LOCAL, "keep1", "Unbearable Lightness", "Café Orchestra", "Dawn"))
        }
        val url = "jdbc:sqlite:${File(dir, "library.sqlite").absolutePath}"
        DriverManager.getConnection(url).use { conn ->
            conn.createStatement().use { st ->
                st.execute("DROP TRIGGER IF EXISTS track_ai")
                st.execute("DROP TRIGGER IF EXISTS track_ad")
                st.execute("DROP TRIGGER IF EXISTS track_au")
                st.execute("DROP TABLE IF EXISTS track_fts")
                st.execute("ALTER TABLE track DROP COLUMN searchable")
                st.execute("CREATE VIRTUAL TABLE track_fts USING fts5(title,artist,album,scope UNINDEXED,content='track',content_rowid='row_id',tokenize='unicode61 remove_diacritics 2')")
                st.execute("INSERT INTO track_fts(track_fts) VALUES('rebuild')")
                st.execute("PRAGMA user_version=17")
            }
        }
        SqliteLibraryRepository(dir).use { upgraded ->
            assertEquals(18L, upgraded.query("PRAGMA user_version") { it.getLong(1) }.single())
            val kept = upgraded.get(Scopes.LOCAL, "keep1")
            assertEquals("Unbearable Lightness", kept?.title)
            // Substring & accent-folded search works immediately on migrated rows!
            assertEquals(listOf("keep1"), upgraded.search(Scopes.LOCAL, "bea cafe").map { it.id })
        }
    }

    @Test
    fun tenThousandTrackSubstringSearchStaysUnder50Ms() {
        val dir = temp.newFolder("bench10k")
        SqliteLibraryRepository(dir).use { repo ->
            repo.transaction {
                for (i in 0 until 10_000) {
                    val title = when (i) {
                        1234 -> "Beat It"
                        5678 -> "Love Beats"
                        9012 -> "Unbearable"
                        else -> "Track Number $i Symphony"
                    }
                    upsert(track(Scopes.LOCAL, "id-$i", title, "Composer ${i % 200}", "Collection ${i % 100}"))
                }
            }
            // Warm SQLite page cache once, then measure 5 searches and take median.
            assertEquals(3, repo.search(Scopes.LOCAL, "bea").size)
            val timesMs = (1..5).map {
                val start = System.nanoTime()
                val hits = repo.search(Scopes.LOCAL, "bea")
                val elapsed = (System.nanoTime() - start) / 1_000_000.0
                assertEquals(setOf("Beat It", "Love Beats", "Unbearable"), hits.map { it.title }.toSet())
                elapsed
            }.sorted()
            val medianMs = timesMs[2]
            println("LibrarySearchTest 10k tracks median=${"%.2f".format(medianMs)} ms (all=${timesMs.map { "%.2f".format(it) }})")
            assertTrue(medianMs < 50.0, "10,000-track substring search median ${"%.2f".format(medianMs)} ms exceeded 50 ms")
        }
    }
}
