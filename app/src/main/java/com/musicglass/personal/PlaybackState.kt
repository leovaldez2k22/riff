package com.musicglass.personal

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the player is doing, as one value (Q06). Exactly one applies at a time. */
internal enum class PlaybackStatus {
    /** Nothing is queued. */
    Idle,
    /** The selected song's stream is being looked up; no audio has been requested yet. */
    Resolving,
    Buffering,
    Playing,
    /** A queue is loaded and silent: paused by the user, restored after a restart, or held by the system. */
    Paused,
    /** Playback failed and the app is trying again by itself. */
    Recovering,
    /** The queue played to its end. */
    Ended,
    /** Playback failed and nothing is being retried. */
    Failed,
}

/**
 * Why the app is retrying by itself: looking a stream up again, the same for a live stream, or
 * waiting for the connection. The text is what the service publishes; it never carries content.
 */
internal enum class RecoveryReason(val wire: String) {
    ProviderStream("stream"), LiveProfile("live"), Network("network");
    /** What the user is told while this goes on; null when the retry needs no words. */
    fun notice(): String? = if (this == Network) string(R.string.connection_lost_waiting_to_reconnect) else null
    companion object { fun of(wire: String?) = entries.firstOrNull { it.wire == wire } }
}

internal enum class PlaybackFailureKind {
    Connection,
    CollectionInvalid, CollectionTooLarge, CollectionRejected, CollectionPrepare,
    StreamRejected, StreamCommand, LocalUnavailable, LocalCommand,
    // Decided by recovery (Q07) and published by the service.
    CouldNotPlay, SessionExpired, LocalFileMissing, DownloadInvalid, SolverUnavailable, ServerSilent;
    companion object { fun of(name: String?) = entries.firstOrNull { it.name == name } }
}

/** What the user can do about a failure. */
internal enum class FailureAction(private val labelRes: Int) {
    Retry(R.string.retry), Skip(R.string.skip), SignIn(R.string.sign_in), Redownload(R.string.redownload), RemoveDownload(R.string.remove);
    val label: String get() = string(labelRes)
}

/** A failure the user is told about. [detail] is a fixed code, never provider text, a URL or account data. */
internal data class PlaybackFailure(val kind: PlaybackFailureKind, val detail: String = "") {
    fun message(): String = when (kind) {
        PlaybackFailureKind.Connection -> string(R.string.playback_could_not_connect_x, detail)
        PlaybackFailureKind.CollectionInvalid -> string(R.string.could_not_open_this_collection)
        PlaybackFailureKind.CollectionTooLarge -> string(R.string.this_collection_is_too_large_to_queue)
        PlaybackFailureKind.CollectionRejected -> string(R.string.could_not_open_collection_queue)
        PlaybackFailureKind.CollectionPrepare -> string(R.string.could_not_prepare_collection_queue)
        PlaybackFailureKind.StreamRejected -> string(R.string.provider_playback_is_unavailable)
        PlaybackFailureKind.StreamCommand -> string(R.string.could_not_start_provider_playback)
        PlaybackFailureKind.LocalUnavailable -> string(R.string.this_on_device_audio_file_is_unavailable)
        PlaybackFailureKind.LocalCommand -> string(R.string.could_not_open_this_on_device_audio)
        PlaybackFailureKind.CouldNotPlay -> string(R.string.could_not_play_this_item)
        PlaybackFailureKind.SessionExpired -> string(R.string.sign_in_again_to_access_account_content)
        PlaybackFailureKind.LocalFileMissing -> string(R.string.file_unavailable_on_this_device)
        PlaybackFailureKind.ServerSilent -> string(R.string.server_silent)
        PlaybackFailureKind.DownloadInvalid -> string(R.string.download_incomplete_or_unavailable)
        PlaybackFailureKind.SolverUnavailable -> string(R.string.online_playback_resolver_unavailable)
    }
    fun actions(): List<FailureAction> = when (kind) {
        PlaybackFailureKind.CouldNotPlay, PlaybackFailureKind.ServerSilent -> listOf(FailureAction.Retry, FailureAction.Skip)
        PlaybackFailureKind.SessionExpired -> listOf(FailureAction.SignIn)
        PlaybackFailureKind.LocalFileMissing -> listOf(FailureAction.Skip)
        PlaybackFailureKind.DownloadInvalid -> listOf(FailureAction.Redownload, FailureAction.RemoveDownload)
        PlaybackFailureKind.SolverUnavailable -> listOf(FailureAction.Retry)
        else -> emptyList()
    }
}

/**
 * The broad playback state. It changes when something the user can see or act on changes, not on
 * every position tick: the position is published separately ([PlaybackGateway.positionMs]).
 */
internal data class PlaybackState(
    val status: PlaybackStatus = PlaybackStatus.Idle,
    /** What the user last asked for. It can be true while the status is Resolving, Buffering or Recovering. */
    val desiredPlayWhenReady: Boolean = false,
    /** Raised by every structural change to the queue: replace, add, remove, move. */
    val queueRevision: Long = 0,
    /** The selected entry. Two copies of one recording have different identifiers. */
    val queueItemId: String = "",
    /** Storage key of the owner whose queue is loaded; blank when none is, or when it may not be saved. */
    val owner: String = "",
    val durationMs: Long = 0,
    val failure: PlaybackFailure? = null,
    val recovery: RecoveryReason? = null,
)

/**
 * [held]: the service holds a recovery the user paused. The session shows that player as buffering rather than
 * failed (Q18-020, WaitingSessionPlayer), and for the user it is paused.
 */
internal fun playbackStatus(itemCount: Int, playerState: Int, playWhenReady: Boolean, isPlaying: Boolean,
    failed: Boolean, recovering: Boolean, resolving: Boolean, held: Boolean = false): PlaybackStatus = when {
    itemCount == 0 -> PlaybackStatus.Idle
    recovering -> PlaybackStatus.Recovering
    failed -> PlaybackStatus.Failed
    held && !playWhenReady -> PlaybackStatus.Paused
    playerState == Player.STATE_ENDED -> PlaybackStatus.Ended
    isPlaying -> PlaybackStatus.Playing
    playerState == Player.STATE_BUFFERING -> if (resolving) PlaybackStatus.Resolving else PlaybackStatus.Buffering
    else -> PlaybackStatus.Paused
}

/** The identifier of this queue entry, given when it entered the queue. Blank for an item that was never queued. */
internal fun MediaItem.entryId(): String = mediaMetadata.extras?.getString(ENTRY_ID).orEmpty()
internal const val ENTRY_ID = "entryId"

/**
 * Order of the commands that reach the playback service. Used on the main thread only.
 *
 * Every command gets a ticket when it arrives. Work for it may finish later, after reading a file;
 * before it touches the queue it asks whether it still applies. A request to replace the queue makes
 * every earlier request obsolete, and a pause or play made after a request decides whether it may
 * start playback.
 */
internal class PlaybackCommandOrder {
    data class Ticket(val sequence: Long, val replaces: Boolean)
    var queueRevision = 0L; private set
    var commandSequence = 0L; private set
    private var newestReplace = 0L
    private var transportSequence = 0L
    private var transportPlay = false

    fun arrive(replaces: Boolean): Ticket = Ticket(++commandSequence, replaces).also { if (replaces) newestReplace = it.sequence }
    /** The user pressed play or pause, from the app, the notification, a headset or a widget. */
    fun userIntent(play: Boolean) { transportSequence = ++commandSequence; transportPlay = play }
    fun edited(): Long = ++queueRevision
    /** A later request replaces the queue this one was meant for. */
    fun superseded(ticket: Ticket) = newestReplace > ticket.sequence
    /** Whether a request that asked to start playing may. A pause made after it wins; so does a play made after that. */
    fun autoplay(ticket: Ticket, requested: Boolean) = if (transportSequence > ticket.sequence) requested && transportPlay else requested
}

/**
 * Applies queue commands one at a time, in the order they arrived, on [scope]'s dispatcher (the main
 * thread in the service). [R] is the answer given to whoever sent the command.
 */
internal class OrderedCommands<R>(private val scope: CoroutineScope, private val order: PlaybackCommandOrder,
    private val cancelled: R, private val failed: R) {
    private val lane = Mutex()

    /**
     * [prepare] is the slow part and may suspend; [apply] changes the queue. A command that a later
     * replacement has made obsolete is answered [cancelled], whether that happened before it started
     * or while it was preparing. [done] is called exactly once.
     */
    fun <P> submit(replaces: Boolean, onSuperseded: () -> Unit = {}, prepare: suspend () -> P,
        apply: (PlaybackCommandOrder.Ticket, P) -> R, done: (R) -> Unit) {
        val ticket = order.arrive(replaces)
        var answered = false
        fun answer(result: R) { if (!answered) { answered = true; done(result) } }
        scope.launch {
            answer(lane.withLock {
                // A command that throws is answered as failed; it must not take the service down or block the lane.
                try {
                    if (order.superseded(ticket)) { onSuperseded(); cancelled }
                    else {
                        val prepared = prepare()
                        if (order.superseded(ticket)) { onSuperseded(); cancelled } else apply(ticket, prepared)
                    }
                } catch (error: kotlinx.coroutines.CancellationException) { throw error }
                catch (_: Exception) { failed }
            })
        }.invokeOnCompletion { answer(failed) }
    }
}

/** Where selection goes when entries are removed from the queue. */
internal sealed interface RemovalPlan {
    /** The queue becomes empty: pause, then remove. */
    data object Empties : RemovalPlan
    /** The player's own handling is right: the current entry stays, or the entry that follows takes over. */
    data object Proceed : RemovalPlan
    /** Nothing follows the current entry: select [index] at its start, paused, then remove. */
    data class SelectBefore(val index: Int) : RemovalPlan
}

/**
 * Removing the current entry selects the survivor that follows it in play order, otherwise the one
 * before it. Removing the only entry leaves an empty, paused queue. [next] and [previous] are the
 * player's own neighbours, so shuffle and repeat are respected.
 */
internal fun removalPlan(count: Int, current: Int, removed: Int, next: Int, previous: Int): RemovalPlan = when {
    count <= 1 -> RemovalPlan.Empties
    removed != current || next != C.INDEX_UNSET -> RemovalPlan.Proceed
    previous == C.INDEX_UNSET -> RemovalPlan.Proceed
    else -> RemovalPlan.SelectBefore(previous)
}

/** Removal of several entries at once (every copy of a hidden song), in list order with shuffle off. */
internal fun removalPlan(count: Int, current: Int, removed: Set<Int>): RemovalPlan = when {
    removed.size >= count -> RemovalPlan.Empties
    current !in removed || (current + 1 until count).any { it !in removed } -> RemovalPlan.Proceed
    else -> (current - 1 downTo 0).firstOrNull { it !in removed }?.let { RemovalPlan.SelectBefore(it) } ?: RemovalPlan.Proceed
}

/** A song in the queue. */
@androidx.compose.runtime.Immutable internal data class QueueEntry(val mediaId: String, val title: String, val artist: String, val artworkUrl: String? = null,val queueId:String="",
    /** Its length when known; null for a song YouTube Music listed without one (13 Nov, the queue's time left). */
    val durationMs: Long? = null,
    /** Autoplay added it; the user did not choose it. */
    val automatic: Boolean = false)
