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
                fun names() = store.query("SELECT title FROM track WHERE scope='local' AND available=1 ORDER BY title") { it.getString(1) }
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
}
