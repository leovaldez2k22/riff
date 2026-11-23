package com.musicglass.personal

import kotlinx.coroutines.CancellationException

/**
 * Runs the service tick's listening-time write and contains its failures. A full disk or a database error is
 * logged once per kind for each play, not every five seconds, and playback and the tick carry on. Cancellation
 * still cancels.
 */
internal class ListenedWriteFailures(private val log: (String) -> Unit) {
    private val logged = HashSet<String>()

    suspend fun record(newPlay: Boolean, write: suspend () -> Unit) {
        if (newPlay) logged.clear()
        try {
            write()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val type = e::class.simpleName ?: "Exception"
            if (logged.add(type)) runCatching { log("listened_write_failed type=$type") }
        }
    }
}
