package com.musicglass.personal

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Tells when the screen has come to rest: nobody touched it for a moment, and the thread that draws has nothing to do. */
internal object ScreenRest {
    @Volatile private var touchedAtMs = 0L
    fun touched() { touchedAtMs = SystemClock.elapsedRealtime() }
    /** How much longer to wait at [nowMs] when the last touch was at [touchedMs]. */
    fun leftMs(nowMs: Long, touchedMs: Long): Long = if (touchedMs == 0L) 0L else (touchedMs + REST_MS - nowMs).coerceIn(0L, REST_MS)
    /** Returns once it is at rest, and in any case after [MOST_MS]. */
    suspend fun wait() {
        val done = CompletableDeferred<Unit>(); waiting = done
        withTimeoutOrNull(MOST_MS) { coroutineScope {
            val looking = launch {
                while (true) { val left = leftMs(SystemClock.elapsedRealtime(), touchedAtMs); if (left <= 0L) break; delay(left) }
                Handler(Looper.getMainLooper()).post { Looper.myQueue().addIdleHandler { done.complete(Unit); false } }
            }
            done.await(); looking.cancel()
        } }
    }
    /** Somebody asked for a song: whatever waits for rest goes on at once. */
    fun hurry() { waiting?.complete(Unit) }
    @Volatile private var waiting: CompletableDeferred<Unit>? = null
    /** Long enough for a list thrown by a finger to come to a stop. */
    private const val REST_MS = 1_500L
    private const val MOST_MS = 6_000L
}
