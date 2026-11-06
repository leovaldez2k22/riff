package com.musicglass.desktop

/**
 * PLAN.md Task 3.1 (section 1.3): the playing position, split from [HostSnapshot]. Clock anchors update only this, so
 * a tick doesn't publish a new snapshot. [positionMs] is the content position at [anchorNanos] (`System.nanoTime`).
 */
internal data class PlaybackClock(
    val epoch: Long = 0, val entryId: String? = null, val positionMs: Long = 0, val anchorNanos: Long = 0,
    val rate: Float = 1f, val playing: Boolean = false, val secondaryEntryId: String? = null, val secondaryPositionMs: Long = 0
)

/** The content position at [nowNanos]: moves on at [PlaybackClock.rate] while playing, and holds still otherwise. */
internal fun PlaybackClock.positionAt(nowNanos: Long): Long =
    if (!playing || anchorNanos == 0L) positionMs else positionMs + ((nowNanos - anchorNanos).coerceAtLeast(0) / 1_000_000.0 * rate).toLong()

/**
 * [this] snapshot with the clock's last position when both are for the same entry. The snapshot's own
 * `playbackPositionMs` is a checkpoint that commands refresh; readers that show or wait for time use this until
 * Task 3.2 moves them onto the clock.
 */
internal fun HostSnapshot.withClock(clock: PlaybackClock): HostSnapshot =
    if (clock.entryId == null || clock.entryId != currentEntryId) this
    else copy(playbackPositionMs = clock.positionMs, secondaryEntryId = clock.secondaryEntryId, secondaryPositionMs = clock.secondaryPositionMs)
