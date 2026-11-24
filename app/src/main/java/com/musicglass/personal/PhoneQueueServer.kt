package com.musicglass.personal

import com.musicglass.sync.QueueEdit
import com.musicglass.sync.QueueEditResult
import com.musicglass.sync.QueueSnapshot
import com.musicglass.sync.QueueEntry as SyncQueueEntry
import java.util.concurrent.atomic.AtomicLong

/**
 * Phase 7: reverse touch remote on the phone (shared across Riff and Riff+, 0 bytes extra).
 * Lets a paired laptop watch and edit the phone's queue over `:riff-sync` protocol 1 using occurrence ids
 * (`QueueEntry.queueId`). Held behind a default-off switch ([enabled]) until the cross-device check with
 * desktop Task 15.10 passes.
 */
internal class PhoneQueueServer(
    private val playback: () -> PlaybackGateway?,
    private val sendSnapshot: (QueueSnapshot) -> Unit,
    private val runSync: (() -> QueueEditResult) -> QueueEditResult = { it() },
    private val enabled: () -> Boolean = { false },
    private val blendLocked: (PlaybackUiState, Long) -> Boolean = ::isBlendLockedForQueueEdit,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val scheduleFlush: (Long, () -> Unit) -> Unit = { _, action -> action() },
    private val debounceMs: Long = QUEUE_SNAPSHOT_DEBOUNCE_MS,
) {
    private val lock = Any()
    private val revisionCounter = AtomicLong(0L)
    @Volatile private var peerWatching = false
    private var lastSentSignature: Pair<List<String>, String?>? = null
    private var lastSentAtMs = Long.MIN_VALUE
    private var flushScheduled = false

    val revision: Long get() = revisionCounter.get()
    val watching: Boolean get() = peerWatching

    fun reset() {
        synchronized(lock) {
            peerWatching = false
            lastSentSignature = null
            lastSentAtMs = Long.MIN_VALUE
            flushScheduled = false
        }
    }

    /** Handles `queue_watch`: returns false when disabled; sends the current snapshot at once when turned on. */
    fun onQueueWatch(on: Boolean): Boolean {
        if (!enabled()) {
            peerWatching = false
            return false
        }
        val snapshotToSend = synchronized(lock) {
            peerWatching = on
            if (!on) {
                flushScheduled = false
                null
            } else {
                val snap = buildSnapshotLocked(bumpIfChanged = true)
                lastSentAtMs = clockMs()
                flushScheduled = false
                snap
            }
        }
        if (snapshotToSend != null) sendSnapshot(snapshotToSend)
        return true
    }

    /** Called on playback/queue state changes; sends updated snapshots to a watching laptop at most every [debounceMs]. */
    fun onStateChanged(state: PlaybackUiState) {
        if (!enabled() || !peerWatching) return
        val now = clockMs()
        var sendNow: QueueSnapshot? = null
        var scheduleDelay = -1L
        synchronized(lock) {
            if (!peerWatching) return
            val sig = signatureOf(state)
            if (sig == lastSentSignature) return
            val elapsed = if (lastSentAtMs == Long.MIN_VALUE) debounceMs else now - lastSentAtMs
            if (elapsed >= debounceMs) {
                sendNow = buildSnapshotFromStateLocked(state, bumpIfChanged = true)
                lastSentAtMs = now
                flushScheduled = false
            } else if (!flushScheduled) {
                flushScheduled = true
                scheduleDelay = (debounceMs - elapsed).coerceAtLeast(1L)
            }
        }
        if (sendNow != null) {
            sendSnapshot(sendNow)
        } else if (scheduleDelay > 0L) {
            scheduleFlush(scheduleDelay) {
                val delayed = synchronized(lock) {
                    flushScheduled = false
                    if (!peerWatching || !enabled()) null
                    else {
                        val snap = buildSnapshotLocked(bumpIfChanged = true)
                        if (snap != null) lastSentAtMs = clockMs()
                        snap
                    }
                }
                if (delayed != null) sendSnapshot(delayed)
            }
        }
    }

    /** Handles `queue_edit`: applies Move, Remove, Jump or PlayNext by occurrence id (`QueueEntry.queueId`). */
    fun onQueueEdit(edit: QueueEdit): QueueEditResult {
        if (!enabled()) return QueueEditResult.off(edit)
        val result = runSync { applyEditLocked(edit) }
        if (result.status == QueueEditResult.Status.OK && peerWatching) {
            val snap = synchronized(lock) {
                val s = buildSnapshotLocked(bumpIfChanged = false)
                if (s != null) lastSentAtMs = clockMs()
                s
            }
            if (snap != null) sendSnapshot(snap)
        }
        return result
    }

    private fun applyEditLocked(edit: QueueEdit): QueueEditResult {
        val gateway = playback() ?: return QueueEditResult(edit.requestId, QueueEditResult.Status.REFUSED, revision)
        val state = gateway.state
        if (state.live || blendLocked(state, gateway.currentPositionMs())) {
            return QueueEditResult(edit.requestId, QueueEditResult.Status.REFUSED, revision)
        }
        val queue = state.queue
        val idx = queue.indexOfFirst { it.queueId == edit.entryId }
        if (idx < 0) {
            return QueueEditResult(edit.requestId, QueueEditResult.Status.GONE, revision)
        }
        when (edit) {
            is QueueEdit.Move -> {
                val target = if (edit.afterEntryId == null) {
                    0
                } else {
                    val afterIdx = queue.indexOfFirst { it.queueId == edit.afterEntryId }
                    if (afterIdx < 0) return QueueEditResult(edit.requestId, QueueEditResult.Status.GONE, revision)
                    if (idx < afterIdx) afterIdx else (afterIdx + 1).coerceAtMost(queue.lastIndex)
                }
                if (idx != target) gateway.moveQueueItem(idx, target)
            }
            is QueueEdit.Remove -> {
                if (queue.size <= 1) return QueueEditResult(edit.requestId, QueueEditResult.Status.REFUSED, revision)
                gateway.removeQueueItem(idx)
            }
            is QueueEdit.Jump -> {
                gateway.seekQueueItem(idx)
            }
            is QueueEdit.PlayNext -> {
                val target = (if (idx <= state.index) state.index else state.index + 1).coerceIn(0, queue.lastIndex)
                if (idx != target) gateway.moveQueueItem(idx, target)
            }
        }
        val newRev = synchronized(lock) {
            val rev = revisionCounter.incrementAndGet()
            lastSentSignature = signatureOf(gateway.state)
            rev
        }
        return QueueEditResult(edit.requestId, QueueEditResult.Status.OK, newRev)
    }

    private fun buildSnapshotLocked(bumpIfChanged: Boolean): QueueSnapshot? {
        val state = playback()?.state ?: return QueueSnapshot(revisionCounter.get(), emptyList(), null)
        return buildSnapshotFromStateLocked(state, bumpIfChanged)
    }

    private fun buildSnapshotFromStateLocked(state: PlaybackUiState, bumpIfChanged: Boolean): QueueSnapshot {
        val sig = signatureOf(state)
        if (bumpIfChanged && sig != lastSentSignature) {
            revisionCounter.incrementAndGet()
            lastSentSignature = sig
        }
        return phoneQueueSnapshot(state, revisionCounter.get())
    }

    private fun signatureOf(state: PlaybackUiState): Pair<List<String>, String?> {
        val ids = state.queue.mapNotNull { e -> e.syncSong()?.let { e.queueId } }
        val current = state.queue.getOrNull(state.index)?.queueId?.takeIf { it in ids }
        return ids to current
    }

    companion object {
        const val QUEUE_SNAPSHOT_DEBOUNCE_MS = 250L
        const val BLEND_LOCK_WINDOW_MS = 3_000L
    }
}

/** Builds a `:riff-sync` [QueueSnapshot] from the phone's [PlaybackUiState], preserving each entry's occurrence id. */
internal fun phoneQueueSnapshot(state: PlaybackUiState, revision: Long): QueueSnapshot {
    if (state.live) return QueueSnapshot(revision, emptyList(), null)
    val syncEntries = state.queue.mapNotNull { entry ->
        val song = entry.syncSong() ?: return@mapNotNull null
        SyncQueueEntry(entry.queueId, song)
    }.take(QueueSnapshot.QUEUE_PART_ENTRIES * QueueSnapshot.QUEUE_MAX_PARTS)
    val currentId = state.queue.getOrNull(state.index)?.queueId?.takeIf { id -> syncEntries.any { it.entryId == id } }
    return QueueSnapshot(revision, syncEntries, currentId)
}

/** Refuses queue edits in the final seconds of a song while a blend into the next song is active. */
internal fun isBlendLockedForQueueEdit(state: PlaybackUiState, positionMs: Long, crossfadeOn: Boolean = false): Boolean {
    if (state.live) return true
    if (!crossfadeOn || state.queue.size <= 1 || state.index >= state.queue.lastIndex) return false
    val remaining = state.durationMs - positionMs
    return state.durationMs > 0L && remaining in 0L..PhoneQueueServer.BLEND_LOCK_WINDOW_MS
}
