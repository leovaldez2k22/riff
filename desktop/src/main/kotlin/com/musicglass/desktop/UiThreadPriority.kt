package com.musicglass.desktop

/**
 * Owner, 12 December 2026 ("the animation that plays still lags a lot"): on a busy machine the start-up wave's frames
 * came 0.3-1.7 s apart while the UI thread mostly waited for the processor, and Riff's own background threads (catalog
 * parsing, cover decoding, the player backdrop) had about three times its share (perf-profile-2026-12-11.md, run 9).
 * The UI thread, and Skia's threads that hand its frames to Direct3D, run one step above normal priority (Java 8,
 * Windows THREAD_PRIORITY_ABOVE_NORMAL): they are served first when they have work, and give the processor back as soon
 * as a frame is done, so the background work still runs between frames.
 */
internal object UiThreadPriority {
    const val PRIORITY = Thread.NORM_PRIORITY + 3
    /** `RIFF_UI_PRIORITY=off` leaves every thread at its usual priority, for comparing launches. */
    private val enabled = System.getenv("RIFF_UI_PRIORITY") != "off"

    /** Call on the UI thread. */
    fun raiseCurrent() {
        if (enabled) runCatching { Thread.currentThread().priority = PRIORITY }
    }

    /** Raises Skia's render threads (named `skiko…`), which exist once the window has drawn; returns how many. */
    fun raiseRenderThreads(): Int = if (!enabled) 0 else runCatching {
        var root = Thread.currentThread().threadGroup
        while (root.parent != null) root = root.parent
        val threads = arrayOfNulls<Thread>(root.activeCount() * 2 + 16)
        val count = root.enumerate(threads, true)
        threads.take(count).filterNotNull().filter { it.name.startsWith("skiko") }.onEach { it.priority = PRIORITY }.size
    }.getOrDefault(0)
}
