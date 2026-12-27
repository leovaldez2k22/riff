package com.musicglass.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.musicglass.data.*
import java.awt.Insets
import java.awt.Rectangle
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*

/** What the hand-run round of 28 December 2026 found and can be checked without a window. */
class NightRoundTest {
    @Test fun escapeClosesWhatOpenedLastAndOnlyThat() {
        val closed = mutableListOf<String>()
        var player by mutableStateOf(false); var panel by mutableStateOf(false); var menu by mutableStateOf(false)
        val scene = ImageComposeScene(100, 100, Density(1f)) {
            EscapeLayer(player) { closed += "player"; player = false }
            EscapeLayer(panel) { closed += "panel"; panel = false }
            EscapeLayer(menu) { closed += "menu"; menu = false }
        }
        var at = 0L
        fun frame() { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); repeat(3) { scene.render(at); at += 16_000_000 } }
        try {
            frame(); assertFalse(EscapeLayers.closeTop(), "nothing is open, so Escape goes on to the page")
            player = true; frame(); menu = true; frame(); panel = true; frame()
            repeat(3) { assertTrue(EscapeLayers.closeTop()); frame() }
            assertEquals(listOf("panel", "menu", "player"), closed)
            assertFalse(EscapeLayers.closeTop())
        } finally { scene.close() }
        assertFalse(EscapeLayers.closeTop(), "a closed window leaves nothing behind")
    }

    @Test fun encoreKnowsASavedPictureFromAnAddress() {
        val key = "a".repeat(64)
        encorePicture(key).let { assertEquals(key, it.artworkKey); assertNull(it.artworkUrl) }
        encorePicture("https://i.ytimg.com/x.jpg").let { assertNull(it.artworkKey); assertEquals("https://i.ytimg.com/x.jpg", it.artworkUrl) }
        encorePicture(null).let { assertNull(it.artworkKey); assertNull(it.artworkUrl) }
        encorePicture("").let { assertNull(it.artworkKey); assertNull(it.artworkUrl) }
    }

    @Test fun aClearedPictureIsAskedForAtItsSongsAddress(): Unit = runBlocking {
        val dir = kotlin.io.path.createTempDirectory("riff-night-").toFile()
        try {
            SqliteLibraryRepository(File(dir, "library")).use { store ->
                val key = "b".repeat(64); val url = "https://example.invalid/cover.jpg"
                store.upsert(TrackRecord(Scopes.GUEST, "youtube:abcdefghijk", "Song", "Singer", sourceKind = "youtube", artworkUrl = url))
                store.setArtwork(Scopes.GUEST, "youtube:abcdefghijk", key)
                assertEquals(url, store.artworkAddress(key)); assertNull(store.artworkAddress("c".repeat(64)))
                val asked = mutableListOf<String>()
                val art = ArtworkRepository(File(dir, "art"), File(dir, "incoming")).also { it.addressOf = { k -> asked += k; null } }
                art.obtain(TrackRecord(Scopes.GUEST, "encore-art:$key", "Song", "", artworkKey = key))
                assertEquals(listOf(key), asked)
            }
        } finally { dir.deleteRecursively() }
    }

    @Test fun theMiniPlayerFirstOpensInTheLowerRightCorner() {
        assertEquals(1536 - 360 - 16 to 864 - 48 - 160 - 16, miniStartPlace(Rectangle(0, 0, 1536, 864), Insets(0, 0, 48, 0), 360, 160))
        assertEquals(1536 + 1920 - 360 - 16 to 1080 - 160 - 16, miniStartPlace(Rectangle(1536, 0, 1920, 1080), Insets(0, 0, 0, 0), 360, 160))
        assertEquals(0 to 0, miniStartPlace(Rectangle(0, 0, 300, 100), Insets(0, 0, 0, 0), 360, 160))
    }

    @Test fun thePlaysWordIsSaidOnce() {
        assertEquals("3.3B", withoutPlaysWord("3.3B plays")); assertEquals("1", withoutPlaysWord("1 play"))
        assertEquals("12M", withoutPlaysWord("12M views")); assertEquals("1.7B", withoutPlaysWord("1.7B"))
    }

    @Test fun signingInAgainAsTheSamePersonKeepsTheQueue(): Unit = runBlocking {
        val accounts = AccountSessionCoordinator(); val said = mutableListOf<Boolean>()
        val sessions = DesktopMusicSessions(File("unused"), accounts, FakeMusicVault(), acceptingMusicProbe)
        sessions.quiesce = { said += it }
        assertTrue(sessions.accept(fakeMusicSession())); assertTrue(sessions.accept(fakeMusicSession())); assertTrue(sessions.accept(fakeMusicSession("somebody-else")))
        assertEquals(listOf(false, true, false), said)
    }

    @Test fun shortcutNamesAreTheKeysOwn() {
        val rows = ShortcutRegistry.helpRows().toMap()
        assertEquals("Alt+[", rows["Decrease lyric offset by 0.1s"]); assertEquals("Alt+]", rows["Increase lyric offset by 0.1s"])
    }
}
