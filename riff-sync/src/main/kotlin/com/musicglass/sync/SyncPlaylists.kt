package com.musicglass.sync

/**
 * How a playlist travels whole, or not at all (audit revision, 30 November 2026, High: "oversized playlists are
 * truncated and then applied as complete replacements").
 *
 * A playlist record replaces the receiver's copy entry for entry, so a record that carries only part of a playlist
 * would delete the rest on the other device. A sender therefore states how many songs the playlist holds (`"n"`), and
 * a receiver applies a record only when every one of them arrived. A playlist too large for one record (more than
 * [SYNC_PLAYLIST_MAX_SONGS] songs, or more than [SYNC_PLAYLIST_MAX_BYTES] encoded) is still listed, marked partial,
 * so the change log never reads it as deleted; every receiver leaves its own copy alone.
 */
const val SYNC_PLAYLIST_MAX_BYTES = 700 * 1024
const val SYNC_PLAYLIST_MAX_SONGS = 5_000

/** The field that carries the playlist's full song count. */
const val SYNC_PLAYLIST_COUNT_FIELD = "n"

/**
 * A 0.40.0 sender cut a long playlist short without saying so: at [SYNC_PLAYLIST_MAX_SONGS] songs (the laptop) or just
 * under [SYNC_PLAYLIST_MAX_BYTES] (both). One song entry is well under this margin, so a cut body always lands inside it.
 */
internal const val SYNC_PLAYLIST_LEGACY_MARGIN = 4 * 1024

/**
 * True when a received playlist record holds the whole playlist, so it may replace the receiver's copy.
 *
 * @param sent the number of song entries in the record's `songs` array.
 * @param declared the record's [SYNC_PLAYLIST_COUNT_FIELD], or null when the sender predates it (0.40.0).
 * @param bodyBytes the size of the record body.
 */
fun syncPlaylistComplete(sent: Int, declared: Int?, bodyBytes: Int): Boolean = when {
    sent < 0 || sent > SYNC_PLAYLIST_MAX_SONGS -> false
    declared != null -> declared == sent
    // An older sender: refuse anything that could have been cut at either of its limits.
    else -> sent < SYNC_PLAYLIST_MAX_SONGS && bodyBytes <= SYNC_PLAYLIST_MAX_BYTES - SYNC_PLAYLIST_LEGACY_MARGIN
}

/**
 * How many of [entryBytes] (each song entry's encoded size, in order) fit in one record after [headerBytes]; the
 * sender sends exactly that many and declares the full count, so a shorter record is visibly partial.
 */
fun syncPlaylistFitting(headerBytes: Int, entryBytes: Sequence<Int>): Int {
    var bytes = headerBytes
    var kept = 0
    for (size in entryBytes) {
        if (kept >= SYNC_PLAYLIST_MAX_SONGS || bytes + size > SYNC_PLAYLIST_MAX_BYTES) break
        bytes += size
        kept++
    }
    return kept
}
