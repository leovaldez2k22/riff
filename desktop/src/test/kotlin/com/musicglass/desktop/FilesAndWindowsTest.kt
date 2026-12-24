package com.musicglass.desktop

import com.musicglass.data.*
import com.musicglass.desktop.os.*
import com.sun.jna.Memory
import java.awt.Color
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.*

/** Step 11 of the revamp (25 December 2026): watched folders, kept and forgotten downloads, the taskbar and the start of Windows. */
class FilesAndWindowsTest {
    @get:Rule val folder = TemporaryFolder()
    private fun song(n: Int, ms: Long = 200_000) = FixtureTracks.cinnamonGirl.copy(id = "youtube:" + "$n".padStart(11, 'x'), title = "Song $n", artist = "Band", durationMs = ms, scope = "guest", sourcePath = null)
    private fun waitFor(what: String, ready: () -> Boolean) { val end = System.nanoTime() + 20_000_000_000; while (!ready()) { check(System.nanoTime() < end) { what }; Thread.sleep(20) } }

    @Test fun aFolderThatIsNoLongerWatchedKeepsItsFilesAndComesBackWithTheSameSongs() {
        val music = folder.newFolder("Music"); val files = listOf("one.mp3", "two.mp3").map { File(music, it).apply { writeText(name) } }
        SqliteLibraryRepository(folder.newFolder("library")).use { store ->
            val root = LocalRoot("root", music.path)
            val scanner = LibraryScanner(store, { file -> TrackRecord(Scopes.LOCAL, file.path, file.nameWithoutExtension, artist = "A", durationMs = 1000, sourcePath = file.path, fileIdentity = file.name) })
            fun scan() = runBlocking { scanner.scan(root).toList() }.last()
            assertEquals(2, scan().fresh); assertEquals(0, scan().fresh, "nothing is new the second time")
            assertEquals(RootSummary(2, 14), store.rootSummaries()["root"])
            val before = store.tracks(Scopes.LOCAL).map { it.id }.toSet()
            store.forgetRoot("root")
            assertTrue(store.roots().isEmpty()); assertTrue(store.tracks(Scopes.LOCAL).none { it.available }); assertTrue(files.all { it.readText() == it.name }, "no file is touched")
            scan()
            assertEquals(before, store.tracks(Scopes.LOCAL).filter { it.available }.map { it.id }.toSet())
        }
    }
    @Test fun theCardsFollowTheFolders() {
        val seen = CopyOnWriteArrayList<List<WatchedFolderInfo>>(); val music = folder.newFolder("Empty")
        DesktopAudioBridge(runtimeFactory = { DesktopAudioRuntime(emit = it, outputFactory = { TestPcmOutput() }) }).use { bridge ->
            DesktopLibraryController(folder.newFolder("data"), bridge, publish = {}, progress = {}, folders = seen::add).use { data ->
                data.register(music)
                waitFor("the folder is watched: $seen") { seen.lastOrNull()?.singleOrNull()?.state == WatchedFolderState.Watching }
                assertTrue(seen.any { it.singleOrNull()?.state == WatchedFolderState.Scanning })
                val card = seen.last().single(); assertEquals(music.canonicalPath, card.path)
                assertTrue(music.delete()); data.rescan(card.id)
                waitFor("the missing folder is named: $seen") { seen.last().singleOrNull()?.state == WatchedFolderState.Unavailable }
                music.mkdirs(); data.stopWatching(card.id)
                waitFor("the card goes: $seen") { seen.last().isEmpty() }
                Thread.sleep(600); assertTrue(seen.last().isEmpty(), "nothing brings it back"); assertTrue(music.isDirectory)
            }
        }
        val scan = ScanProgress("r", 30, 20, 2, fresh = 7)
        assertEquals(WatchedFolderInfo("r", "D:\\M", 100, 5, WatchedFolderState.Scanning, 22, 100, 7), watchedFolder(LocalRoot("r", "D:\\M"), RootSummary(100, 5), scan, lost = true))
        assertTrue("D:\\Music\\Old".isInside("D:\\music")); assertFalse("D:\\Music2".isInside("D:\\Music"))
    }
    @Test fun aKeptPlaylistStaysUnderItsLimitAndLeavesRemovedSongsAlone() {
        val songs = List(5) { song(it) }; val each = guessedBytes(songs[0]); assertEquals(4_000_000, each)
        assertEquals(songs, keptPlan(songs, emptySet(), emptyMap(), each * 5).songs)
        keptPlan(songs, emptySet(), mapOf(songs[0].id to each * 2), each * 4).let { assertEquals(songs.subList(1, 3), it.songs); assertTrue(it.full) }
        keptPlan(songs, setOf(songs[1].id), emptyMap(), each * 5).let { assertEquals(songs - songs[1], it.songs, "a removed song does not come back"); assertFalse(it.full) }
        assertTrue(keptPlan(listOf(song(1).copy(sourcePath = "C:/a.mp3", scope = "local", id = "a")), emptySet(), emptyMap(), each).songs.isEmpty())
        assertTrue(KEEP_LIMITS.all { it < DOWNLOADS_LIMIT })
    }
    @Test fun onlySongsThatWerePlayedLongAgoAreForgotten() {
        val today = 20_000L; val day = 86_400_000L
        fun row(n: Int, bytes: Long, downloaded: Long, state: DownloadState = DownloadState.Complete) = DesktopDownloadItem(DownloadJob("guest", song(n).id, state, bytes, bytes, updatedMs = downloaded * day), song(n))
        val rows = listOf(row(1, 5, today - 200), row(2, 9, today - 200), row(3, 7, today - 200), row(4, 8, today - 10), row(5, 6, today - 200, DownloadState.Failed), row(6, 3, today - 200))
        val heard = mapOf(1 to 100, 2 to 95, 3 to 20, 4 to 300, 5 to 300).entries.associate { song(it.key).id to today - it.value }
        assertEquals(listOf(song(2).id, song(1).id), forgottenDownloads(rows, heard, today).map { it.job.trackId }, "the largest first; 6 was never played")
    }
    @Test fun theTaskbarButtonsAreReadFromWindowsMessages() {
        assertEquals(TaskbarButton.Previous, taskbarPress(WM_COMMAND, 0x18005200)); assertEquals(TaskbarButton.Like, taskbarPress(WM_COMMAND, 0x18005203))
        assertNull(taskbarPress(WM_COMMAND, 0x5200)); assertNull(taskbarPress(WM_COMMAND, 0x18005204)); assertNull(taskbarPress(0x112, 0x18005200))
        Memory(THUMB_BUTTON_BYTES * 2).use { rows ->
            rows.clear(); writeThumbButton(rows, THUMB_BUTTON_BYTES, 7, null, "Next", enabled = false)
            assertEquals(7, rows.getInt(THUMB_BUTTON_BYTES + 4)); assertEquals("Next", rows.getWideString(THUMB_BUTTON_BYTES + 24)); assertEquals(1, rows.getInt(THUMB_BUTTON_BYTES + 544))
        }
        val state = TaskbarState(hasSong = true, playing = false, saved = false)
        fun ink(button: TaskbarButton, state: TaskbarState) = taskbarGlyph(button, state, 24, Color.WHITE).let { image -> (0 until 24 * 24).count { image.getRGB(it % 24, it / 24) ushr 24 > 128 } }
        TaskbarButton.entries.forEach { assertTrue(ink(it, state) in 30..400, "$it: ${ink(it, state)}") }
        assertTrue(ink(TaskbarButton.Like, state.copy(saved = true)) > ink(TaskbarButton.Like, state) * 3 / 2); assertNotEquals(ink(TaskbarButton.Play, state), ink(TaskbarButton.Play, state.copy(playing = true)))
    }
    /** Built with Windows' own objects and thrown away before it is saved: nothing on this PC changes. */
    @Test fun windowsAcceptsTheJumpListAndTheStartupShortcut() {
        org.junit.Assume.assumeTrue(System.getProperty("os.name").startsWith("Windows"))
        val exe = File(System.getenv("WINDIR"), "System32/notepad.exe")
        assertTrue(WindowsJumpList.show(exe, commit = false))
        val link = File(folder.newFolder("Startup"), "Riff.lnk")
        assertTrue(WindowsStartup.set(true, exe, link)); assertEquals(exe.absolutePath.lowercase(), WindowsShortcutIconSync.readShortcutInfo(link)?.first?.lowercase())
        assertTrue(link.readBytes().toString(Charsets.UTF_16LE).contains(WindowsStartup.ARGUMENT) || link.readBytes().drop(1).toByteArray().toString(Charsets.UTF_16LE).contains(WindowsStartup.ARGUMENT))
        assertTrue(WindowsStartup.set(false, exe, link)); assertFalse(link.exists()); assertTrue(WindowsStartup.set(false, exe, link))
        assertEquals(DesktopCommand.NextTrack, JumpTask.of("riff:next")?.command); assertNull(JumpTask.of("riff:quit"))
        assertEquals(listOf("riff:play"), SingleInstance.forwardable(listOf("riff:play", "riff:other", "--with-windows")))
    }
}
