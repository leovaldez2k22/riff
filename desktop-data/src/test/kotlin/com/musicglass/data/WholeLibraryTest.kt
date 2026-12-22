package com.musicglass.data

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*

/** Desktop list, 23 December 2026: J7, J9, K11, L1 and N12, on a library of its own. */
class WholeLibraryTest {
    private fun rig(work: (File, SqliteLibraryRepository) -> Unit) {
        val root = kotlin.io.path.createTempDirectory("riff-whole-").toFile()
        try { SqliteLibraryRepository(File(root, "db")).use { work(root, it) } } finally { root.deleteRecursively() }
    }
    private fun local(id: String, artist: String, album: String, number: Int? = null, folder: String = "C:\\Music\\Album") =
        TrackRecord(Scopes.LOCAL, id, id, artist, album, 1000, sourcePath = "$folder\\$id.mp3", fileIdentity = "disk-$id", trackNumber = number)
    private fun online(id: String) = TrackRecord(Scopes.LOCAL, "youtube:$id", "Song $id", "Artist", sourceKind = "youtube")

    @Test fun aGuestDoesNotSplitAnAlbum() = rig { _, db ->
        listOf("one" to "Mira", "two" to "Mira feat. Dev", "three" to "Mira", "four" to "Mira & Asha").forEach { (id, artist) -> db.upsert(local(id, artist, "Rain")) }
        db.upsert(local("other", "Kabir", "Rain"))
        assertEquals(2, db.joinSplitAlbums())
        val rain = db.get(Scopes.LOCAL, "one")!!.albumId!!
        assertEquals(4, db.collection(Scopes.LOCAL, "album", rain).size, "another artist's album of the same name stays apart")
        assertEquals("Mira", db.collectionRecords(Scopes.LOCAL, LibraryCollectionKind.ALBUM, listOf(rain)).single().subtitle)
        assertEquals(0, db.joinSplitAlbums(), "nothing is left to do")
        // The guest's song is saved again, as a cover search does: it stays, and the album keeps its artist.
        db.upsert(db.get(Scopes.LOCAL, "two")!!)
        assertEquals("Mira", db.collectionRecords(Scopes.LOCAL, LibraryCollectionKind.ALBUM, listOf(rain)).single().subtitle)
    }

    @Test fun aNumberedCompilationIsOneAlbumAndTwoHitsAlbumsAreNot() = rig { _, db ->
        listOf("A", "B", "C").forEachIndexed { i, artist -> db.upsert(local("c$i", artist, "Summer", i + 1)) }
        listOf("Queen", "Abba").forEach { artist -> (1..2).forEach { db.upsert(local("$artist$it", artist, "Greatest Hits", it, "C:\\Music\\Downloads")) } }
        db.joinSplitAlbums()
        assertEquals(1, (0..2).map { db.get(Scopes.LOCAL, "c$it")!!.albumId }.distinct().size)
        assertEquals(2, listOf("Queen1", "Queen2", "Abba1", "Abba2").map { db.get(Scopes.LOCAL, it)!!.albumId }.distinct().size)
    }

    @Test fun onlyLocalSongsAskTheLocalLibraryToBeReadAgain() = rig { _, db ->
        val before = db.localTrackRevisions.value
        db.upsert(TrackRecord(Scopes.GUEST, "youtube:abcdefghijk", "Online", "Someone", "Album", sourceKind = "youtube"))
        assertEquals(before, db.localTrackRevisions.value)
        db.upsert(local("one", "Mira", "Rain"))
        assertTrue(db.localTrackRevisions.value > before)
    }

    @Test fun aSongMovesToAnyPlaceInAPlaylist() = rig { _, db ->
        val lists = PlaylistRepository(db)
        val id = lists.createFromTracks(Scopes.LOCAL, "Mix", listOf("a", "b", "c", "d").map { local(it, "Artist", "Album") })
        fun order() = lists.entries(Scopes.LOCAL, id).joinToString("") { it.track.id }
        fun entry(song: String) = lists.entries(Scopes.LOCAL, id).first { it.track.id == song }.entryId
        lists.moveTo(Scopes.LOCAL, id, entry("d"), 0); assertEquals("dabc", order())
        lists.moveTo(Scopes.LOCAL, id, entry("d"), 2); assertEquals("abdc", order())
        lists.moveTo(Scopes.LOCAL, id, entry("a"), 99); assertEquals("bdca", order())
        lists.moveTo(Scopes.LOCAL, id, "missing", 0); assertEquals("bdca", order())
    }

    @Test fun olderPlaysAndTheSearchReachAllOfHistory() = rig { _, db ->
        val history = HistoryRepository(db)
        val start = System.currentTimeMillis() - 700_000_000L
        db.transaction { repeat(701) { i ->
            val song = online("song%07d".format(i % 7)).copy(title = if (i == 3) "R\u00eaverie" else "Song ${i % 7}", id = if (i == 3) "youtube:rareSong001" else "youtube:song%07d".format(i % 7))
            if (get(song.scope, song.id) == null) upsert(song)
            history.record(ListeningSpan(Scopes.LOCAL, "s$i", "o$i", song.id, start + i * 10_000L, 5000))
        } }
        val seen = generateSequence(0L) { it + 200 }.map { history.recentOccurrences(listOf(Scopes.LOCAL), it, 200) }.takeWhile { it.isNotEmpty() }.flatten().toList()
        assertEquals(701, seen.distinctBy { it.occurrence }.size)
        assertEquals("o3", history.recentOccurrences(listOf(Scopes.LOCAL), 0, 200, "reverie").single().occurrence, "the 698th newest play is found, without its accent")
        assertEquals(1L, history.countOccurrences(Scopes.LOCAL, "REVERIE artist"))
        assertEquals(0L, history.countOccurrences(Scopes.LOCAL, "100%"))
        assertEquals(701L, history.countOccurrences(Scopes.LOCAL, ""))
    }

    @Test fun playlistsAndSavedSongsOfThisPcSurviveABackup() = rig { root, db ->
        val lists = PlaylistRepository(db)
        val mix = lists.createFromTracks(Scopes.LOCAL, "Mix", listOf(online("song0000001"), local("file", "Artist", "Album"), online("song0000002"), online("song0000001")))
        lists.toggleSaved(online("song0000003")); lists.toggleSaved(online("song0000004"))
        val file = File(root, "backup.jsonl")
        val out = runBlocking { DesktopBackupExporter(db).export(file) }
        assertEquals(2, out.counts["phone_list"]); assertEquals(5, out.counts["phone_song"])
        assertEquals(1, out.skipped["phone_song"], "a file on this PC cannot travel, and is counted")
        SqliteLibraryRepository(File(root, "fresh")).use { fresh ->
            val importer = AndroidBackupImporter(fresh)
            PlaylistRepository(fresh).toggleSaved(online("song0000003"))
            runBlocking { importer.import(importer.preview(file)) }
            val back = PlaylistRepository(fresh)
            assertEquals(listOf("Mix", "Saved locally"), back.list(Scopes.LOCAL).map { it.title }.sorted())
            assertEquals(emptyList(), back.list(Scopes.GUEST))
            assertEquals(listOf("youtube:song0000001", "youtube:song0000002", "youtube:song0000001"), back.entries(Scopes.LOCAL, mix).map { it.track.id })
            assertTrue(back.isSaved("youtube:song0000003") && back.isSaved("youtube:song0000004"))
            val again = runBlocking { importer.import(importer.preview(file)) }
            assertEquals(0, again.added, "a second time adds nothing")
            assertEquals(2, back.list(Scopes.LOCAL).size)
        }
    }
}
