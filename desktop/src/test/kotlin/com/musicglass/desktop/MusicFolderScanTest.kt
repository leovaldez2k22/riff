package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.*
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import kotlin.test.*

/** Desktop list N2 (22 December 2026): one folder Windows will not open used to end the scan of the whole music folder. */
class MusicFolderScanTest {
    private fun probe(file: File) = TrackRecord(Scopes.LOCAL, "file:${file.name}", file.nameWithoutExtension, "Artist", "Album",
        durationMs = 1000, sourcePath = file.path, fileIdentity = file.name)

    /** Takes away the right to list [folder] while [work] runs, as a folder of another Windows user has. */
    private fun closed(folder: File, work: () -> Unit) {
        val view = Files.getFileAttributeView(folder.toPath(), AclFileAttributeView::class.java)
        assumeTrue("Windows access rights", view != null)
        val before = view.acl
        view.acl = listOf(AclEntry.newBuilder().setType(AclEntryType.DENY).setPrincipal(view.owner)
            .setPermissions(AclEntryPermission.LIST_DIRECTORY).build()) + before
        try { work() } finally { view.acl = before }
    }

    @Test fun aFolderThatCannotBeOpenedIsSkippedAndItsSongsAreKept() {
        val base = kotlin.io.path.createTempDirectory("riff-folders").toFile()
        val music = File(base, "Music").apply { mkdirs() }
        listOf("a/one.mp3", "locked/two.mp3", "z/deep/three.mp3").forEach { File(music, it).apply { parentFile.mkdirs(); writeText(name) } }
        try {
            SqliteLibraryRepository(File(base, "library")).use { store ->
                val root = LocalRoot("root", music.path)
                store.registerRoot(root)
                fun names() = store.tracks(Scopes.LOCAL).filter { it.available }.map { it.title }.sorted()
                val scanner = LibraryScanner(store, ::probe)
                assertNull(runBlocking { scanner.scan(root).toList() }.last().error)
                assertEquals(listOf("one", "three", "two"), names())
                File(music, "z/deep/four.mp3").writeText("four")
                closed(File(music, "locked")) {
                    val last = runBlocking { scanner.scan(root).toList() }.last()
                    assertTrue(last.complete)
                    assertEquals(listOf("four", "one", "three", "two"), names(), "the rest is scanned, and the closed folder's song stays")
                    assertTrue(store.scanIssues().any { "locked" in it.first || "locked" in it.second }, "the folder is named: ${store.scanIssues()}")
                }
            }
        } finally { base.deleteRecursively() }
    }
    /** N3 (23 December 2026): songs saved before Riff read disc numbers. */
    @Test fun onlySongsThatNeedADiscNumberAreReadAgainAndOnlyOnce() {
        val base = kotlin.io.path.createTempDirectory("riff-discs").toFile()
        val music = File(base, "Music").apply { mkdirs() }
        // name: album, disc, track
        val tags = mapOf("d1t1" to Triple("Double", 0, 1), "d1t2" to Triple("Double", 0, 2), "d2t1" to Triple("Double", 2, 1), "d2t2" to Triple("Double", 2, 2),
            "d2t3" to Triple("Double", 2, 3), "one" to Triple("Single", 0, 1), "two" to Triple("Single", 0, 2))
        tags.keys.forEach { File(music, "$it.mp3").writeText(it) }
        try {
            SqliteLibraryRepository(File(base, "library")).use { store ->
                val root = LocalRoot("root", music.path); store.registerRoot(root)
                val read = java.util.Collections.synchronizedList(ArrayList<String>()); var knowsDiscs = false
                val scanner = LibraryScanner(store, { file ->
                    val name = file.nameWithoutExtension; val (album, disc, track) = tags.getValue(name); read += name
                    TrackRecord(Scopes.LOCAL, file.path, name, "Artist", album, durationMs = 1000, sourcePath = file.path, trackNumber = track, discNumber = if (knowsDiscs) disc else null)
                })
                fun scan() = read.apply { clear(); assertNull(runBlocking { scanner.scan(root).toList() }.last().error) }.sorted()
                fun album() = store.tracks(Scopes.LOCAL).first { it.album == "Double" }.albumId!!.let { id -> store.collection(Scopes.LOCAL, "album", id).map { it.title } }
                assertEquals(tags.keys.sorted(), scan())
                val ids = store.tracks(Scopes.LOCAL).associate { it.title to it.id }
                knowsDiscs = true
                val double = listOf("d1t1", "d1t2", "d2t1", "d2t2", "d2t3")
                assertEquals(double, scan(), "only the album in which track numbers repeat")
                assertEquals(double, album())
                assertEquals(emptyList(), scan(), "nothing is read a third time")
                assertEquals(ids, store.tracks(Scopes.LOCAL).associate { it.title to it.id }, "the songs keep their place in playlists")
            }
        } finally { base.deleteRecursively() }
    }

    @Test fun aDiscNumberIsReadFromTheFifthTag() {
        fun tags(disc: String?) = listOf("Title", "Artist", "Album", "1/10", disc)
        assertEquals(listOf(2, 2, 0, 0, 0), listOf("2", " 2/3", null, "side B", "0").map { discNumber(tags(it)) })
        assertNull(discNumber(tags("2").take(4)), "an older riff_audio.dll says nothing about discs")
    }
}
