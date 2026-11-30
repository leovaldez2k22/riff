package com.musicglass.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audit revision, 30 November 2026: a playlist record replaces the receiver's copy only when it holds every song. */
class SyncPlaylistsTest {
    @Test fun aRecordThatDeclaresEverySongIsWhole() {
        assertTrue(syncPlaylistComplete(sent = 3, declared = 3, bodyBytes = 400))
        assertTrue(syncPlaylistComplete(sent = 0, declared = 0, bodyBytes = 40))
        // A whole record may sit close to the byte ceiling: its count, not its size, says it is whole.
        assertTrue(syncPlaylistComplete(sent = 4_000, declared = 4_000, bodyBytes = SYNC_PLAYLIST_MAX_BYTES - 10))
    }

    @Test fun aRecordThatCarriesFewerSongsThanItDeclaresIsRefused() {
        assertFalse(syncPlaylistComplete(sent = 2, declared = 10, bodyBytes = 400))
        assertFalse(syncPlaylistComplete(sent = 0, declared = 6_000, bodyBytes = 40))
        assertFalse("a bad count is not a whole record", syncPlaylistComplete(sent = 2, declared = -1, bodyBytes = 400))
    }

    @Test fun moreSongsThanOneRecordMayHoldAreRefused() {
        assertFalse(syncPlaylistComplete(sent = SYNC_PLAYLIST_MAX_SONGS + 1, declared = SYNC_PLAYLIST_MAX_SONGS + 1, bodyBytes = 400))
    }

    @Test fun anOlderSendersRecordIsRefusedWhereItCouldHaveBeenCutShort() {
        assertTrue(syncPlaylistComplete(sent = 12, declared = null, bodyBytes = 3_000))
        // The 0.40.0 laptop stopped at 5,000 songs; both apps stopped just under the byte ceiling.
        assertFalse(syncPlaylistComplete(sent = SYNC_PLAYLIST_MAX_SONGS, declared = null, bodyBytes = 3_000))
        assertFalse(syncPlaylistComplete(sent = 1_000, declared = null, bodyBytes = SYNC_PLAYLIST_MAX_BYTES - 100))
    }

    @Test fun theSenderFitsSongsByBytesAndByCount() {
        assertEquals(3, syncPlaylistFitting(100, sequenceOf(10, 10, 10)))
        assertEquals(2, syncPlaylistFitting(SYNC_PLAYLIST_MAX_BYTES - 25, sequenceOf(10, 10, 10)))
        assertEquals(0, syncPlaylistFitting(SYNC_PLAYLIST_MAX_BYTES, sequenceOf(1)))
        assertEquals(SYNC_PLAYLIST_MAX_SONGS, syncPlaylistFitting(0, generateSequence { 1 }))
    }
}
