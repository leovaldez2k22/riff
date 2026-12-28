package com.musicglass.personal

import androidx.media3.common.Player
import androidx.media3.common.Timeline
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * A queue captured on the main thread, waiting to be written. [queueRevision] changes only when the queue itself (its
 * songs, radio seed or title) does, so a save that only moves the position writes a checkpoint (3.2.1).
 */
internal class PendingSnapshot(val sequence: Long, val ticket: ScopeTicket, val snapshot: PlaybackSnapshot, val queueRevision: Long)

/**
 * Saving and loading the queue for the owner it belongs to. The queue is captured on the main thread and written by
 * one writer on [io], in the order it was captured; a routine save is skipped when a newer one exists, and one that
 * would store exactly what the last one did is not sent. Owned by the playback service. What a loaded queue does to
 * the player is the service's business, not this class's.
 */
internal class PlaybackPersistence(private val snapshots: PlaybackSnapshotRepository,
    private val stateReady: () -> Deferred<Unit>, private val currentScope: () -> String, private val radioSeed: () -> String?,
    private val io: CoroutineDispatcher = Dispatchers.IO, private val flushWaitMs: Long = FLUSH_WAIT_MS,
    /** Fixed words only: why a save failed, once per kind in a row (3.2.2). */
    private val events: (String) -> Unit = {}, private val radioMix: () -> String? = { null }) {
    private sealed interface Write {
        /** [force]: written even when a newer capture exists. [done] hears the outcome. */
        class Save(val pending: PendingSnapshot, val force: Boolean = false, val done: CompletableDeferred<StoreOutcome>? = null) : Write
        class Clear(val sequence: Long, val scope: String) : Write
    }
    /** Owner of the queue now in the player, with its epoch; null when it is empty or may not be saved. */
    private var ticket: ScopeTicket? = null
    // Writes are applied in order on IO. A routine save is skipped when a newer one exists.
    private val writes = Channel<Write>(Channel.UNLIMITED)
    /**
     * The writer's own scope (3.2.3), not the service's: the service cancels its scope right after asking for the last
     * save, and that save must still be written. The writer ends once [writes] is closed and drained.
     */
    private val writer = CoroutineScope(SupervisorJob() + io)
    private val lastSave = ConcurrentHashMap<String, Long>()
    private val sequence = AtomicLong()
    private val writeLock = Any()
    private var cachedTimeline: Timeline? = null
    private var cachedQueue: List<SavedQueueItem> = emptyList()
    private var cachedIds: List<String> = emptyList()
    private var queueRevision = 0L
    private var bodySeed: String? = null
    private var bodyMix: String? = null
    private var bodyTitle = ""
    /** What the last routine save sent: owner, queue revision and checkpoint. The same again is not sent (3.2.1). */
    @Volatile private var lastSent: Any? = null
    /** The sequence of the newest capture known to be stored (3.2.2), so a restore older than expected can be explained. */
    @Volatile var lastStored = 0L
        private set
    private var lastFailure: String? = null
    /** Set when the session is being torn down: nothing captured after this may replace what was flushed. */
    var closed = false
        private set

    /** The owner whose queue is in the player, or empty. */
    val owner get() = ticket?.scope.orEmpty()

    /** Starts the writer. It ends when the persistence is closed. */
    fun start() {
        writer.launch {
            for (write in writes) when (write) {
                is Write.Save -> {
                    val outcome = runCatching { persist(write) }.getOrElse { StoreOutcome.Failed(it::class.simpleName ?: "error") }
                    record(write.pending, outcome)
                    write.done?.complete(outcome)
                }
                // An owner that saved again after emptying its queue keeps the newer queue.
                is Write.Clear -> runCatching { synchronized(writeLock) { if ((lastSave[write.scope] ?: -1) < write.sequence) snapshots.clear(write.scope) } }
            }
        }
    }

    /** What a write did (3.2.2): stored, or why not, said once per kind rather than every five seconds. */
    private fun record(pending: PendingSnapshot, outcome: StoreOutcome) {
        when (outcome) {
            StoreOutcome.Done -> { lastStored = maxOf(lastStored, pending.sequence); lastFailure = null }
            is StoreOutcome.Failed -> {
                // The same state is sent again at the next routine save rather than skipped as already sent.
                lastSent = null
                if (outcome.kind != lastFailure) { lastFailure = outcome.kind; events("queue_save_failed reason=${outcome.kind}") }
            }
            else -> {}
        }
    }

    /**
     * The queue as it is now, ready to store. Runs on the main thread and never touches the database. A [routine]
     * capture returns null when it would store exactly what the last routine one did (a paused player, 3.2.1).
     */
    fun capture(player: Player, routine: Boolean = false): PendingSnapshot? {
        if (closed) return null
        // Watch's video is in the player: Listen's saved queue stays as it was, to come back to.
        if (isWatch(player.currentMediaItem)) { ticket = null; lastSent = null; return null }
        if (player.mediaItemCount == 0) {
            // An emptied queue clears only its own owner; another owner's saved queue is untouched.
            val cleared = sequence.incrementAndGet()
            ticket?.let { writes.trySend(Write.Clear(cleared, it.scope)) }; ticket = null; lastSent = null
            return null
        }
        var queueChanged = false
        if (cachedTimeline !== player.currentTimeline) {
            cachedTimeline = player.currentTimeline
            cachedQueue = (0 until player.mediaItemCount).map { i -> val item = player.getMediaItemAt(i); val m = item.mediaMetadata; val e = m.extras
                SavedQueueItem(item.mediaId, m.title?.toString().orEmpty(), m.artist?.toString().orEmpty(), m.artworkUri?.toString(),
                    m.albumTitle?.toString().orEmpty(), e?.getString("artistId"), e?.getString("albumId"), e?.getBoolean("live") == true,
                    item.localConfiguration?.uri?.toString()?.takeIf { item.mediaId.startsWith("local:") }, e?.getBoolean("music", true) != false,
                    m.durationMs?.takeIf { it > 0 } ?: 0, e?.getBoolean(AUTOMATIC) == true) }
            cachedIds = cachedQueue.map { it.mediaId }
            queueChanged = true
        }
        val seed = radioSeed(); val mix = radioMix(); val title = player.playlistMetadata.title?.toString().orEmpty()
        if (queueChanged || seed != bodySeed || mix != bodyMix || title != bodyTitle) { bodySeed = seed; bodyMix = mix; bodyTitle = title; queueRevision = queueRevisions.incrementAndGet() }
        val queueOwner = queueOwnerKey(cachedIds, currentScope())
        if (queueOwner != ticket?.scope) {
            // The user replaced one kind of queue with another; the earlier one is no longer resumable.
            val cleared = sequence.incrementAndGet()
            ticket?.let { writes.trySend(Write.Clear(cleared, it.scope)) }
            ticket = queueOwner?.let(snapshots::ticket)
        }
        val current = ticket ?: return null
        val snapshot = PlaybackSnapshot(cachedQueue, player.currentMediaItemIndex.coerceAtLeast(0),
            player.currentPosition.coerceAtLeast(0), player.shuffleModeEnabled, player.repeatMode, seed, title, knownDurationMs(player), mix)
        if (routine) {
            val sent = Triple(current, queueRevision, snapshot.checkpoint())
            if (sent == lastSent) return null
            lastSent = sent
        }
        val saved = sequence.incrementAndGet(); lastSave[current.scope] = saved
        return PendingSnapshot(saved, current, snapshot, queueRevision)
    }

    /** A routine save: queued behind earlier writes. */
    fun save(player: Player) { capture(player, routine = true)?.let { writes.trySend(Write.Save(it)) } }

    private fun persist(write: Write.Save): StoreOutcome = synchronized(writeLock) {
        val pending = write.pending
        if (!write.force && pending.sequence != sequence.get()) StoreOutcome.Superseded
        else snapshots.save(pending.ticket, pending.snapshot, pending.queueRevision)
    }

    /**
     * Lifecycle handoff, after which nothing more is saved. The last state goes to the same writer as every other
     * save, so the order holds, and the main thread waits a bounded time for it (3.2.3): Android gives no later
     * moment to finish it. If the process ends first, the last routine save stands.
     *
     * The bound is real. The write takes a lock and runs synchronous SQLite, neither of which a coroutine timeout can
     * interrupt, so the main thread waits on a latch that gives up at [flushWaitMs] whether or not the write has
     * finished. A write still running then completes if the process lives on.
     */
    fun flushAndClose(player: Player?) {
        if (closed) return
        val pending = player?.let(::capture); closed = true
        val done = CompletableDeferred<StoreOutcome>()
        val sent = pending != null && writes.trySend(Write.Save(pending, force = true, done = done)).isSuccess
        writes.close()
        if (!sent) return
        val latch = CountDownLatch(1)
        done.invokeOnCompletion { latch.countDown() }
        latch.await(flushWaitMs, TimeUnit.MILLISECONDS)
    }

    /** Writes [pending] now, whatever was captured after it, and says how it went. For a queue about to leave the player. */
    suspend fun commit(pending: PendingSnapshot): StoreOutcome {
        val done = CompletableDeferred<StoreOutcome>()
        if (writes.trySend(Write.Save(pending, force = true, done = done)).isFailure)
            return withContext(io) { synchronized(writeLock) { snapshots.save(pending.ticket, pending.snapshot) } }
        return done.await()
    }

    /** [pending] is written whatever is captured after it, without waiting for it. */
    fun keep(pending: PendingSnapshot) { writes.trySend(Write.Save(pending, force = true)) }

    /** The queue in the player is now [ownerKey]'s, as loaded. */
    fun adopt(ownerKey: String) { ticket = snapshots.ticket(ownerKey) }
    /** The player's queue was removed without being emptied by its owner; that owner's saved queue stays. */
    fun release() { ticket = null }

    /** The saved queue for the active owner or for the device, whichever is newer. Waits for older state to be moved first. */
    suspend fun loadNewest(): StoredSnapshot? = withContext(io) {
        try {
            stateReady().await()
            snapshots.newest(listOfNotNull(currentScope().takeIf { it != UNVERIFIED_SCOPE_KEY }, DEVICE_LOCAL_SCOPE_KEY))
        } catch (failure: Exception) {
            // A caller that was cancelled stays cancelled; a migration that was itself cancelled is only "nothing saved".
            coroutineContext.ensureActive(); null
        }
    }
    suspend fun load(ownerKey: String): StoredSnapshot? = withContext(io) { runCatching { snapshots.load(ownerKey) }.getOrNull() }

    private companion object {
        const val FLUSH_WAIT_MS = 1500L
        /** Revisions for the whole process: a new service never reuses one the repository already holds. */
        val queueRevisions = AtomicLong(System.currentTimeMillis())
    }
}

/** The selected song's length: the player's once it knows it, else the one the restored item carries (Q18-019); 0 when neither does. */
internal fun knownDurationMs(player: androidx.media3.common.Player): Long =
    player.duration.takeIf { it > 0 } ?: player.currentMediaItem?.mediaMetadata?.durationMs?.takeIf { it > 0 } ?: 0
