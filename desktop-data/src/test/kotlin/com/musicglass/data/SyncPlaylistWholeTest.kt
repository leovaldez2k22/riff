package com.musicglass.data

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.Json

/**
 * Audit revision, 30 November 2026 (High): a synced playlist that holds only part of a playlist must not replace the
 * laptop's copy, or the songs it left out are deleted here.
 */
class SyncPlaylistWholeTest {
    private fun song(pid: String, i: Int) = buildJsonObject {
        put("t", "phone_song"); put("pid", pid); put("id", "vid%08d".format(i)); put("title", "Song $i"); put("artist", "Artist")
    }

    private fun body(pid: String, songs: Int, declared: Int?) = buildJsonObject {
        put("name", "Road Trip"); put("at", 1_730_000_000_000L)
        declared?.let { put("n", it) }
        put("songs", buildJsonArray { repeat(songs) { add(song(pid, it)) } })
    }.toString().toByteArray()

    private fun withPlaylist(block: (SqliteLibraryRepository, String) -> Unit) {
        val dir = Files.createTempDirectory("riff-sync-playlist-whole").toFile()
        try {
            SqliteLibraryRepository(dir).use { db ->
                val tracks = (0 until 3).map { TrackRecord(Scopes.GUEST, "youtube:keep%07d".format(it), "Kept $it", sourceKind = "youtube") }
                block(db, PlaylistRepository(db).createFromTracks(Scopes.GUEST, "Road Trip", tracks))
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun aPartialRecordLeavesTheLaptopsCopyAlone() = withPlaylist { db, id ->
        val bridge = SyncDataBridge(db, now = { 1_730_000_000_000L })
        assertNull(bridge.applySqlRecord("playlist", Scopes.GUEST, id, body(id, songs = 2, declared = 10)))
        assertEquals(3L, PlaylistRepository(db).count(Scopes.GUEST, id))
    }

    @Test fun anOlderSendersCutShortRecordIsRefused() = withPlaylist { db, id ->
        val bridge = SyncDataBridge(db, now = { 1_730_000_000_000L })
        // The 0.40.0 laptop stopped at exactly 5,000 songs and said nothing.
        assertNull(bridge.applySqlRecord("playlist", Scopes.GUEST, id, body(id, songs = 5_000, declared = null)))
        assertEquals(3L, PlaylistRepository(db).count(Scopes.GUEST, id))
    }

    @Test fun aWholeRecordReplacesTheCopyAndIsLoggedWithItsCount() = withPlaylist { db, id ->
        val bridge = SyncDataBridge(db, now = { 1_730_000_000_000L })
        val stored = assertNotNull(bridge.applySqlRecord("playlist", Scopes.GUEST, id, body(id, songs = 2, declared = 2)))
        assertEquals(2L, PlaylistRepository(db).count(Scopes.GUEST, id))
        val echoed = Json.parseToJsonElement(String(stored)).jsonObject
        assertEquals(2, echoed["n"]!!.jsonPrimitive.int)
        assertEquals(2, echoed["songs"]!!.jsonArray.size)
    }

    @Test fun anOlderSendersShortRecordStillApplies() = withPlaylist { db, id ->
        val bridge = SyncDataBridge(db, now = { 1_730_000_000_000L })
        assertNotNull(bridge.applySqlRecord("playlist", Scopes.GUEST, id, body(id, songs = 1, declared = null)))
        assertEquals(1L, PlaylistRepository(db).count(Scopes.GUEST, id))
    }
}
