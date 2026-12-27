package com.musicglass.desktop

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Android's PlaybackRecovery, the part the desktop lacked (parity register, MusicPlaybackService (3), 26 November 2026).
 * A streamed song that fails is not skipped or left paused while the network is down: Riff waits for a connection
 * that stays up, then loads the same song again at its position. While online it retries a few times before the
 * old path (skip an automatic entry, else pause with the message) decides.
 *
 * Adapted: Windows gives the JVM no "validated network" callback, so the connection is polled ([online]); Android's
 * per-cause actions (attestation, profile exclusion) stay in the desktop's own stream resolver, so every retry here
 * is a reload of the same entry.
 */
internal object StreamRecoveryPolicy {
    /** Automatic attempts for one entry while online, as Android's RecoveryPolicy.MAX_ATTEMPTS. */
    const val MAX_ATTEMPTS = 3
    /** Before the first, second and third attempt (Android's delaysMs). */
    val delaysMs = listOf(0L, 1_000L, 3_000L)
    /** A connection must stay up this long before it is used (Android's STABLE_ONLINE_MS). */
    const val STABLE_ONLINE_MS = 500L
    /** How often the connection is checked while waiting. Android is woken by a callback and polls every 15 s. */
    const val OFFLINE_POLL_MS = 2_000L
    /** Playback this long after a recovery ends the episode; an earlier failure continues it (Android's SETTLED_MS). */
    const val SETTLED_MS = 10_000L
}

/** Android's connection_lost_waiting_to_reconnect, word for word. */
internal const val CONNECTION_LOST_WAITING = "Connection lost; waiting to reconnect"

/** The engine's fault codes for a source that could not be read or was never provided. */
internal val RECOVERABLE_STREAM_FAULTS = setOf("SOURCE_IO_FAILED", "SOURCE_UNAVAILABLE", "TRACK_UNAVAILABLE", "STREAM_UNAVAILABLE")

/** How many of its own picks Riff passes over before it stops and says so (28 December 2026). */
internal const val REFUSED_PASSES = 3

/** A failed audio command, with the engine's error code when it gave one. */
internal class AudioSendFailure(val code: String?, message: String) : IllegalStateException(message)

internal fun audioErrorCode(result: com.musicglass.desktop.AudioResult): String? = result.details?.let {
    runCatching { kotlinx.serialization.json.Json.parseToJsonElement(it).let { json ->
        (json as? kotlinx.serialization.json.JsonObject)?.get("errorCode")?.let { code -> (code as? kotlinx.serialization.json.JsonPrimitive)?.content } } }.getOrNull()
}

/** Every call is made on the host actor; [Host.retry] and [Host.waiting] are too (through [enqueue]). */
internal class StreamRecovery(
    private val scope: CoroutineScope,
    private val online: () -> Boolean,
    private val wait: suspend (Long) -> Unit,
    private val now: () -> Long,
    private val enqueue: (() -> Unit) -> Unit,
    private val host: Host,
) {
    interface Host {
        /** [entry] is still the selected entry. */
        fun selected(entry: String): Boolean
        /** Show that playback waits for the connection; keep the play intent. */
        fun waiting(entry: String)
        /** Load [entry] again at its position and play. */
        fun retry(entry: String)
    }

    private var entry: String? = null
    private var attempts = 0
    private var playedAt: Long? = null
    private var job: Job? = null

    /** True while a wait or a delayed retry is pending: the play intent belongs to the recovery, not the engine. */
    var active = false; private set

    /**
     * The engine failed [failed] while the user wanted playback. True when recovery took it over; false leaves it to
     * the old path (the attempts are spent, the entry is not streamed, or nothing was wanted).
     */
    fun failed(failed: String, remote: Boolean, wanted: Boolean): Boolean {
        if (!remote || !wanted) { clear(); return false }
        val settled = playedAt?.let { now() - it >= StreamRecoveryPolicy.SETTLED_MS } == true
        if (entry != failed || settled) { cancel(); entry = failed; attempts = 0 }
        playedAt = null
        if (active) return true
        if (!online()) { awaitOnline(failed); return true }
        if (attempts >= StreamRecoveryPolicy.MAX_ATTEMPTS) { clear(); return false }
        val delay = StreamRecoveryPolicy.delaysMs[attempts]
        attempts++
        active = true
        job = scope.launch {
            if (delay > 0) wait(delay)
            enqueue {
                if (!active || entry != failed) return@enqueue
                active = false
                if (!host.selected(failed)) { clear(); return@enqueue }
                // The connection went away during the delay: the attempt was not made.
                if (!online()) { attempts--; awaitOnline(failed); return@enqueue }
                host.retry(failed)
            }
        }
        return true
    }

    /** [playing] reached the speaker. A failure soon after continues the episode; a later one starts a new one. */
    fun played(playing: String?) {
        if (playing != null && playing == entry && playedAt == null) playedAt = now()
    }

    /** The user paused, or another entry was selected: whatever was pending is dropped. */
    fun clear() { cancel(); entry = null; attempts = 0; playedAt = null }

    private fun cancel() { job?.cancel(); job = null; active = false }

    private fun awaitOnline(failed: String) {
        active = true
        host.waiting(failed)
        job = scope.launch {
            while (true) {
                while (!online()) wait(StreamRecoveryPolicy.OFFLINE_POLL_MS)
                wait(StreamRecoveryPolicy.STABLE_ONLINE_MS)
                if (online()) break
            }
            enqueue {
                if (!active || entry != failed) return@enqueue
                active = false
                if (!host.selected(failed)) { clear(); return@enqueue }
                host.retry(failed)
            }
        }
    }
}
