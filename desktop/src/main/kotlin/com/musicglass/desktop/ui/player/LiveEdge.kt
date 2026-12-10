package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay

/**
 * Owner's bug round, 10 December 2026 (RA3): a paused live station resumes where it was left, so after a pause the
 * sound runs behind the broadcast. This keeps how far behind: the time a live station spent paused since it was
 * started or brought back to the live point. Plain logic, so a test can drive it with any clock.
 */
internal class LiveEdgeClock {
    private var id: String? = null
    private var started = false
    private var behindMs = 0L
    private var pausedAt: Long? = null

    fun update(trackId: String, live: Boolean, playing: Boolean, buffering: Boolean, nowMs: Long) {
        if (!live) { id = null; started = false; behindMs = 0L; pausedAt = null; return }
        if (trackId != id) { id = trackId; started = playing; behindMs = 0L; pausedAt = null; return }
        if (playing) {
            pausedAt?.let { behindMs += (nowMs - it).coerceAtLeast(0L) }
            pausedAt = null
            started = true
        } else if (started && !buffering && pausedAt == null) pausedAt = nowMs
    }

    /** How far behind the live point [trackId] is heard, 0 at the live point. */
    fun behind(trackId: String, nowMs: Long): Long =
        if (trackId != id) 0L else behindMs + (pausedAt?.let { (nowMs - it).coerceAtLeast(0L) } ?: 0L)

    /** Go live: the station is started again at the live point. */
    fun reset(trackId: String) { if (trackId == id) { behindMs = 0L; pausedAt = null } }
}

internal object LiveEdge {
    val clock = LiveEdgeClock()
    /** Bumped on every change, so the composables reading [behindState] read again. */
    val changes = mutableLongStateOf(0L)
}

/** Feeds the playing track's state to [LiveEdge]; composed once, where the player bar is. */
@Composable
internal fun TrackLiveEdge(trackId: String, live: Boolean, playing: Boolean, buffering: Boolean) {
    LaunchedEffect(trackId, live, playing, buffering) {
        LiveEdge.clock.update(trackId, live, playing, buffering, System.currentTimeMillis())
        LiveEdge.changes.longValue++
    }
}

/**
 * The station's offset from the live point as [shouldGoLive] reads it: the usual [LIVE_TARGET_OFFSET_MS] plus the time
 * spent paused. Re-read once a second, which is all a paused clock needs.
 */
@Composable
internal fun rememberLiveOffset(trackId: String): State<Long> =
    produceState(LIVE_TARGET_OFFSET_MS, trackId, LiveEdge.changes.longValue) {
        while (true) {
            value = LIVE_TARGET_OFFSET_MS + LiveEdge.clock.behind(trackId, System.currentTimeMillis())
            delay(LIVE_EDGE_TICK_MS)
        }
    }

/** Goes back to the live point: the station is started again rather than sought (a seek on a live stream timed out). */
internal fun goLive(track: SongItem, dispatch: (DesktopCommand) -> Unit, heardId: String = track.id) {
    LiveEdge.clock.reset(heardId)
    LiveEdge.changes.longValue++
    dispatch(DesktopCommand.PlayTrack(track.copy(isLive = true)))
}

private const val LIVE_EDGE_TICK_MS = 1_000L
