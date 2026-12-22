package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*

/** Desktop list, 23 December 2026: J6, J9, K4 and L13. Lists have no hidden end, and a folder check opens only what changed. */
class WholeListsTest {
    @Test fun everyPageIsRead() {
        for (size in listOf(0, 1, 4, 5, 6, 10, 11)) {
            val all = List(size) { it }
            assertEquals(all, allPages(5) { limit, offset -> all.drop(offset.toInt()).take(limit) })
        }
    }

    @Test fun aLongListPlaysFromTheChosenSong() {
        val songs = List(30) { FixtureTracks.all.first().copy(id = "song$it") }
        assertEquals(songs to 7, queueShare(songs, 7, false, most = 30))
        queueShare(songs, 12, false, most = 10).let { (list, at) -> assertEquals("song12", list[at].id); assertEquals(0, at); assertEquals(10, list.size) }
        queueShare(songs, 27, false, most = 10).let { (list, at) -> assertEquals("song27", list[at].id); assertEquals("song20", list.first().id) }
        queueShare(songs, 12, true, most = 10).let { (list, at) -> assertEquals("song12", list[at].id); assertEquals(10, list.distinctBy { it.id }.size) }
    }

    /** M1: with only the drive's free space as a limit, opening songs and writing pieces never reads the whole cache. */
    @Test fun openingSongsDoesNotWalkTheCache() {
        val root = kotlin.io.path.createTempDirectory("riff-walks").toFile()
        try {
            PersistentAudioBlocks.forgetCountForTest(root)
            val before = PersistentAudioBlocks.walks
            repeat(12) { song ->
                PersistentAudioBlocks(root, "song-$song", budget = 0, keepFreeBytes = 1_000, usableSpace = { 1_000_000_000L }).use { cache ->
                    cache.write(0, 1024, ByteArray(1024) { song.toByte() })
                    assertEquals(1024, cache.read(0)!!.bytes.size)
                }
            }
            assertEquals(before, PersistentAudioBlocks.walks)
        } finally { root.deleteRecursively() }
    }

    @Test fun oneChangedFileIsTheOnlyOneOpened() {
        val base = kotlin.io.path.createTempDirectory("riff-check").toFile()
        val music = File(base, "Music").apply { mkdirs() }
        repeat(40) { File(music, "song$it.mp3").writeText("song $it") }
        try { SqliteLibraryRepository(File(base, "library")).use { store ->
            val root = LocalRoot("root", music.path); store.registerRoot(root)
            var opened = 0
            val scanner = LibraryScanner(store, { file -> synchronized(this) { opened++ }
                TrackRecord(Scopes.LOCAL, "file:${file.name}", file.readText(), "Artist", "Album", durationMs = 1000, sourcePath = file.path, fileIdentity = file.name) })
            fun scan() = runBlocking { scanner.scan(root).toList() }.last()
            assertEquals(40L, scan().imported); assertEquals(40, opened)
            val before = store.localTrackRevisions.value
            assertEquals(40L, scan().imported)
            assertEquals(40, opened, "nothing changed, so nothing is opened")
            assertEquals(before, store.localTrackRevisions.value, "and the library is not read again")
            File(music, "song5.mp3").apply { writeText("a longer name"); setLastModified(System.currentTimeMillis() + 5_000) }
            File(music, "song6.mp3").delete()
            scan()
            assertEquals(41, opened)
            assertEquals(39, store.tracks(Scopes.LOCAL).count { it.available })
            assertTrue(store.tracks(Scopes.LOCAL).any { it.title == "a longer name" })
        } } finally { base.deleteRecursively() }
    }
}
