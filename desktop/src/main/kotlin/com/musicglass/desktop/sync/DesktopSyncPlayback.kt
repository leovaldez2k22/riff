package com.musicglass.desktop.sync

import com.musicglass.data.Scopes
import com.musicglass.desktop.DesktopCommand
import com.musicglass.desktop.EmptyDesktopTrack
import com.musicglass.desktop.HostSnapshot
import com.musicglass.desktop.RepeatMode
import com.musicglass.desktop.RiffColors
import com.musicglass.desktop.SleepMode
import com.musicglass.desktop.SleepPlan
import com.musicglass.desktop.SongItem
import com.musicglass.desktop.asPresented
import com.musicglass.sync.HandoffState
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.QueueEdit
import com.musicglass.sync.QueueEditResult
import com.musicglass.sync.QueueEntry as SyncQueueEntry
import com.musicglass.sync.QueueSnapshot
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncSession
import com.musicglass.sync.SyncSong
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private val SYNC_VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/** Extracts the 11-character YouTube video id from a desktop [SongItem], or null for local files and live streams. */
internal fun SongItem.syncVideoId(): String? {
    if (isLive) return null
    val raw = playbackSource.removePrefix("youtube:")
    return raw.takeIf { playbackSource.startsWith("youtube:") && it.matches(SYNC_VIDEO_ID) }
}

/** Converts a desktop [SongItem] into a protocol [SyncSong]. Never carries stream addresses. */
internal fun SongItem.toSyncSong(): SyncSong? {
    val videoId = syncVideoId() ?: return null
    return SyncSong(
        id = videoId,
        title = title.take(180),
        artist = artist.take(180),
        artworkUrl = artworkUrl.orEmpty().take(500),
        durationMs = durationMs.coerceAtLeast(0L),
    )
}

/** Converts a protocol [SyncSong] into a desktop [SongItem]; desktop resolves its own stream locally. */
internal fun SyncSong.toDesktopSong(scope: String = Scopes.GUEST): SongItem? {
    val videoId = id.takeIf { it.matches(SYNC_VIDEO_ID) } ?: return null
    val safeArt = artworkUrl.takeIf { it.startsWith("https://") && it.length <= 512 }
        ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
    return SongItem(
        id = "youtube:$videoId",
        title = title.take(180).ifBlank { videoId },
        artist = artist.take(180),
        album = "",
        durationMs = durationMs.coerceAtLeast(0L),
        dominantColor = RiffColors.raised,
        deckMesh = EmptyDesktopTrack.deckMesh,
        lyrics = emptyList(),
        scope = scope,
        artworkKey = null,
        available = true,
        artworkUrl = safeArt,
    )
}

internal fun syncRepeatFromDesktop(mode: RepeatMode): Int = when (mode) {
    RepeatMode.One -> HandoffState.REPEAT_ONE
    RepeatMode.All -> HandoffState.REPEAT_ALL
    RepeatMode.Off -> HandoffState.REPEAT_OFF
}

internal fun desktopRepeatFromSync(repeat: Int): RepeatMode = when (repeat) {
    HandoffState.REPEAT_ONE -> RepeatMode.One
    HandoffState.REPEAT_ALL -> RepeatMode.All
    else -> RepeatMode.Off
}

/** Builds a [HandoffState] from desktop's current queue (up to 2,000 transferable songs around the current one). */
internal fun handoffFromDesktop(snapshot: HostSnapshot, positionMs: Long, account: String): HandoffState? {
    val shown = snapshot.asPresented()
    if (shown.queueEntries.isEmpty() || shown.currentTrack.isLive) return null
    val currentIndex = shown.queueEntries.indexOfFirst { it.queueId == shown.currentEntryId }
        .takeIf { it >= 0 } ?: return null
    val current = shown.queueEntries[currentIndex].song.toSyncSong() ?: return null
    val before = shown.queueEntries.take(currentIndex).mapNotNull { it.song.toSyncSong() }.takeLast(500)
    val after = shown.queueEntries.drop(currentIndex + 1).mapNotNull { it.song.toSyncSong() }.take(1_499)
    return HandoffState(
        queue = before + current + after,
        index = before.size,
        positionMs = positionMs.coerceAtLeast(0L),
        shuffle = shown.isShuffle,
        repeat = syncRepeatFromDesktop(shown.repeatMode),
        account = account,
    )
}

/** Builds desktop's live [NowPlaying] for a watching phone, including local tracks so remote sound/transport stays live. */
internal fun nowPlayingFromDesktop(snapshot: HostSnapshot, positionMs: Long, nowMs: Long): NowPlaying? {
    val shown = snapshot.asPresented()
    if (shown.currentEntryId == null || shown.currentTrack.id.isBlank()) return null
    val song = shown.currentTrack.toSyncSong() ?: SyncSong(
        id = shown.currentTrack.id.take(64),
        title = shown.currentTrack.title.take(180),
        artist = shown.currentTrack.artist.take(180),
        artworkUrl = shown.currentTrack.artworkUrl.orEmpty().take(500),
        durationMs = shown.currentTrack.durationMs.coerceAtLeast(0L),
    )
    return NowPlaying(
        songId = song.id,
        title = song.title,
        artist = song.artist,
        artworkUrl = song.artworkUrl,
        positionMs = positionMs.coerceAtLeast(0L),
        durationMs = song.durationMs,
        playing = shown.isPlaying && !shown.isBuffering,
        sentAt = nowMs,
        shuffle = shown.isShuffle,
        repeat = syncRepeatFromDesktop(shown.repeatMode),
        volume = shown.volume,
    )
}

/** Builds a [QueueSnapshot] using desktop's own occurrence ids (`queueId`) for Task 14.12 (Touch remote). */
internal fun queueSnapshotFromDesktop(snapshot: HostSnapshot): QueueSnapshot {
    val shown = snapshot.asPresented()
    val entries = shown.queueEntries.map { entry ->
        val song = entry.song.toSyncSong() ?: SyncSong(
            id = entry.song.id.take(64),
            title = entry.song.title.take(180),
            artist = entry.song.artist.take(180),
            artworkUrl = entry.song.artworkUrl.orEmpty().take(500),
            durationMs = entry.song.durationMs.coerceAtLeast(0L),
        )
        SyncQueueEntry(entry.queueId, song)
    }
    val current = shown.currentEntryId?.takeIf { id -> entries.any { it.entryId == id } }
    return QueueSnapshot(snapshot.queueRevision, entries, current)
}

/**
 * Applies a remote [QueueEdit] on the host actor's snapshot (PLAN.md Task 14.12, Risk 1 single queue owner).
 * Returns the [QueueEditResult] after dispatching the exact host command (or `GONE`/`REFUSED` with no change).
 */
internal fun applyDesktopQueueEdit(
    snapshot: HostSnapshot,
    edit: QueueEdit,
    dispatch: (DesktopCommand) -> HostSnapshot,
): QueueEditResult {
    val shown = snapshot.asPresented()
    // Refuse on a live stream or while a crossfade/Automix blend is active in its tail.
    if (shown.currentTrack.isLive || snapshot.secondaryEntryId != null || snapshot.presentation?.secondary == true) {
        return QueueEditResult(edit.requestId, QueueEditResult.Status.REFUSED, snapshot.queueRevision)
    }
    val entries = snapshot.queueEntries
    val existingIndex = entries.indexOfFirst { it.queueId == edit.entryId }
    if (existingIndex < 0) {
        return QueueEditResult(edit.requestId, QueueEditResult.Status.GONE, snapshot.queueRevision)
    }
    return when (edit) {
        is QueueEdit.Remove -> {
            val after = dispatch(DesktopCommand.RemoveQueueEntry(edit.entryId))
            QueueEditResult(edit.requestId, QueueEditResult.Status.OK, after.queueRevision)
        }
        is QueueEdit.Jump -> {
            val after = dispatch(DesktopCommand.PlayQueueEntry(edit.entryId, snapshot.queueRevision))
            QueueEditResult(edit.requestId, QueueEditResult.Status.OK, after.queueRevision)
        }
        is QueueEdit.PlayNext -> {
            val currentIdx = entries.indexOfFirst { it.queueId == shown.currentEntryId }
            val rawTarget = if (currentIdx < 0) 0 else if (existingIndex < currentIdx) currentIdx else currentIdx + 1
            val target = rawTarget.coerceIn(0, (entries.size - 1).coerceAtLeast(0))
            val after = dispatch(DesktopCommand.MoveQueueEntryToPosition(edit.entryId, target, snapshot.queueRevision))
            QueueEditResult(edit.requestId, QueueEditResult.Status.OK, after.queueRevision)
        }
        is QueueEdit.Move -> {
            val targetIndex = if (edit.afterEntryId == null) {
                0
            } else {
                val anchorIdx = entries.indexOfFirst { it.queueId == edit.afterEntryId }
                if (anchorIdx < 0) {
                    return QueueEditResult(edit.requestId, QueueEditResult.Status.GONE, snapshot.queueRevision)
                }
                if (existingIndex < anchorIdx) anchorIdx else (anchorIdx + 1).coerceAtMost(entries.size - 1)
            }
            val after = dispatch(DesktopCommand.MoveQueueEntryToPosition(edit.entryId, targetIndex, snapshot.queueRevision))
            QueueEditResult(edit.requestId, QueueEditResult.Status.OK, after.queueRevision)
        }
    }
}

/**
 * PLAN.md Tasks 14.9, 14.10, and 14.12: desktop's [SyncPeerHandler] for playback handoff, remote control,
 * latest-to-play arbitration, shared sleep timer with echo guard, phone-call pause/resume, and inactive-by-default
 * touch remote queue watching/editing.
 */
internal class DesktopPlaybackSyncHandler(
    private val peer: PairedPeer,
    private val session: SyncSession,
    private val snapshotProvider: () -> HostSnapshot,
    private val dispatch: (DesktopCommand) -> Unit,
    private val dispatchSync: (DesktopCommand) -> HostSnapshot,
    private val isTouchRemoteEnabled: () -> Boolean,
    private val watchers: MutableMap<String, SyncSession>,
    private val onSleepTimerFromPeer: (Long) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
    private val onRequestHandoff: () -> Unit = {},
    private val onProjectLyrics: () -> Unit = {},
    private val applyHandoff: ((DesktopCommand.ApplySyncHandoff, () -> Unit) -> Unit)? = null,
) : SyncPeerHandler {
    @Volatile private var resumeAfterCall = false

    override fun onHandoff(state: HandoffState): Boolean {
        val command = handoffCommand(state) ?: return false
        dispatch(command)
        dispatch(DesktopCommand.OsCapabilityNotice("Continued from ${peer.name}"))
        return true
    }

    override fun onHandoff(state: HandoffState, onTaken: () -> Unit) {
        val apply = applyHandoff
        if (apply == null) {
            super.onHandoff(state, onTaken)
            return
        }
        val command = handoffCommand(state) ?: return
        apply(command) {
            onTaken()
            dispatch(DesktopCommand.OsCapabilityNotice("Continued from ${peer.name}"))
        }
    }

    private fun handoffCommand(state: HandoffState): DesktopCommand.ApplySyncHandoff? {
        val converted = state.queue.map { it.toDesktopSong() }
        if (converted[state.index] == null) return null
        return DesktopCommand.ApplySyncHandoff(
            tracks = converted.filterNotNull(),
            startIndex = converted.take(state.index).count { it != null },
            positionMs = state.positionMs,
            shuffle = state.shuffle,
            repeat = desktopRepeatFromSync(state.repeat),
        )
    }

    override fun onHandedOff() {
        dispatch(DesktopCommand.SetPlaying(false))
        dispatch(DesktopCommand.OsCapabilityNotice("Playing on ${peer.name}"))
    }

    override fun onRemote(command: RemoteCommand) {
        when (command) {
            RemoteCommand.RequestHandoff -> onRequestHandoff()
            is RemoteCommand.SetVolume -> dispatch(DesktopCommand.SetVolume(command.volume))
            RemoteCommand.ToggleShuffle -> dispatch(DesktopCommand.ToggleShuffle)
            RemoteCommand.CycleRepeat -> dispatch(DesktopCommand.ToggleRepeat)
            RemoteCommand.ProjectLyrics -> onProjectLyrics()
            RemoteCommand.Play -> dispatch(DesktopCommand.SetPlaying(true))
            RemoteCommand.Pause -> dispatch(DesktopCommand.SetPlaying(false))
            RemoteCommand.Next -> dispatch(DesktopCommand.NextTrack)
            RemoteCommand.Previous -> dispatch(DesktopCommand.PreviousTrack)
            is RemoteCommand.Seek -> dispatch(DesktopCommand.SeekTo(command.positionMs))
            is RemoteCommand.PlayOn -> {
                val tracks = command.songs.mapNotNull { it.toDesktopSong() }
                if (tracks.isNotEmpty()) {
                    dispatch(DesktopCommand.PlayCollection(tracks, 0))
                    dispatch(DesktopCommand.OsCapabilityNotice("Playing from ${peer.name}"))
                }
            }
            is RemoteCommand.AddToQueue -> {
                val tracks = command.songs.mapNotNull { it.toDesktopSong() }
                if (tracks.isNotEmpty()) {
                    dispatch(DesktopCommand.AddTracksToQueue(tracks))
                    dispatch(DesktopCommand.OsCapabilityNotice("Added ${tracks.size} from ${peer.name}"))
                }
            }
            is RemoteCommand.SleepTimer -> {
                onSleepTimerFromPeer(command.endsAt)
                val now = clock()
                if (command.endsAt <= 0L) {
                    dispatch(DesktopCommand.SetSleepTimer(SleepPlan()))
                } else if (command.endsAt > now) {
                    val capped = minOf(command.endsAt, now + 86_400_000L - 1_000L)
                    dispatch(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Deadline, capped)))
                }
            }
            is RemoteCommand.CallStarted -> {
                val current = snapshotProvider()
                val playing = current.isPlaying || current.playWhenReady
                resumeAfterCall = command.resumeAfter && playing
                if (playing) dispatch(DesktopCommand.SetPlaying(false))
            }
            RemoteCommand.CallEnded -> {
                if (resumeAfterCall) {
                    resumeAfterCall = false
                    dispatch(DesktopCommand.SetPlaying(true))
                }
            }
        }
    }

    override fun onOtherPlaying() {
        // Owner, 24 November 2026: phone and desktop can play music simultaneously independently;
        // only explicit handoff (onHandedOff) pauses the source device.
    }

    override fun onQueueWatch(on: Boolean): Boolean {
        if (!isTouchRemoteEnabled()) {
            watchers.remove(peer.id)
            return false
        }
        if (on) {
            watchers[peer.id] = session
            runCatching { session.sendQueue(queueSnapshotFromDesktop(snapshotProvider())) }
        } else {
            watchers.remove(peer.id)
        }
        return true
    }

    override fun onQueueEdit(edit: QueueEdit): QueueEditResult {
        if (!isTouchRemoteEnabled()) return QueueEditResult.off(edit)
        val result = applyDesktopQueueEdit(snapshotProvider(), edit, dispatchSync)
        if (result.status == QueueEditResult.Status.OK && watchers.containsKey(peer.id)) {
            runCatching { session.sendQueue(queueSnapshotFromDesktop(snapshotProvider())) }
        }
        return result
    }

    override fun onClosed(failure: SyncFailure?) {
        watchers.remove(peer.id)
    }
}

/**
 * Debounces desktop queue snapshot broadcasts (~250 ms) to watching phones when touch remote is enabled,
 * and tracks sleep-timer echo suppression + now-playing cadence for Task 14.10 & 14.12.
 */
internal class DesktopSyncPlaybackCoordinator(
    private val controller: DesktopWifiSyncController,
    private val scheduler: ScheduledExecutorService,
    private val debounceMs: Long = 250L,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val queueWatchers = ConcurrentHashMap<String, SyncSession>()
    @Volatile var lastSleepEndsAt: Long = 0L
    private var lastPlaying = false
    private var lastNowPlaying: NowPlaying? = null
    private var lastRecipients = emptySet<String>()
    private var lastQueueRevision = -1L
    private var pendingQueuePush: ScheduledFuture<*>? = null

    @Synchronized
    fun onHostState(snapshot: HostSnapshot, positionMs: Long) {
        val now = clock()
        val playing = snapshot.isPlaying && !snapshot.isBuffering
        val recipients = controller.state.value.connectedPhoneIds

        // Owner, 24 November 2026: starting local playback no longer auto-pauses the paired phone so both devices
        // can play music independently unless explicitly handing off or controlling the other device.

        // Shared sleep timer with echo guard (Task 14.10)
        val ends = if (snapshot.sleep.mode == SleepMode.Deadline) snapshot.sleep.deadlineMs else 0L
        if ((ends == 0L) != (lastSleepEndsAt == 0L) || abs(ends - lastSleepEndsAt) > 90_000L) {
            lastSleepEndsAt = ends
            for (phoneId in controller.state.value.connectedPhoneIds) {
                controller.sendRemote(phoneId, RemoteCommand.SleepTimer(ends))
            }
        }

        lastPlaying = playing
        val current = nowPlayingFromDesktop(snapshot, positionMs, now)
        val previous = lastNowPlaying
        val changed = previous?.copy(positionMs = positionMs, sentAt = now) != current
        val jumped = previous != null && abs(previous.positionAt(now) - positionMs) > 750
        if (recipients != lastRecipients || changed || jumped ||
            (playing && previous != null && now - previous.sentAt >= 5_000L)) {
            lastRecipients = recipients
            lastNowPlaying = current
            controller.broadcastNowPlaying(current)
        }

        // Debounced queue snapshot push (~250 ms) to touch-remote watchers when enabled (Task 14.12)
        if (controller.phones.isTouchRemoteEnabled() && queueWatchers.isNotEmpty() && snapshot.queueRevision != lastQueueRevision) {
            lastQueueRevision = snapshot.queueRevision
            val snap = queueSnapshotFromDesktop(snapshot)
            pendingQueuePush?.cancel(false)
            pendingQueuePush = scheduler.schedule(
                {
                    for ((_, s) in queueWatchers) {
                        if (s.open) runCatching { s.sendQueue(snap) }
                    }
                },
                debounceMs,
                TimeUnit.MILLISECONDS,
            )
        }
    }
}
