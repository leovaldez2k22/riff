package com.musicglass.desktop

/**
 * Start-up timeline (11 December 2026): one mark per phase, in milliseconds since the JVM started, so a launch can say
 * where its time went instead of only when the shell was ready. Each phase is marked once (the first time it happens)
 * from whichever thread reaches it; [summary] is printed once with the shell-ready line (`RIFF_STARTUP_TRACE`). With
 * `-Driff.startupTrace=true` every mark is also printed as it happens. Costs one `nanoTime` and a map write per phase.
 *
 * The phases, in the order a cold launch normally reaches them:
 * - `main`: `main()` entered (everything before is the JVM and the class path);
 * - `instance`: the single-instance lock is held; `bootstrap`: window geometry and settings read;
 * - `app`: Compose's `application {}` entered (the UI toolkit is up); `host`: [DesktopHost] built on its own thread;
 * - `host-joined`: the window's composition has the host (it waits here if the host is still being built);
 * - `window-frame`: the window's first frame drawn; `initialized`: the host's actor has opened the library;
 * - `shell-composed`: the workspace's first layout beneath the start-up overlay; `home-feed`: Home shows a feed;
 * - `shell-drawn`: the wave is over and the workspace is drawn beneath the still opaque logo; `dissolve`: the logo fades;
 * - `overlay-done`: the start-up overlay has gone; the shell-ready line follows.
 */
internal object StartupTrace {
    private val jvmStartMs = runCatching { java.lang.management.ManagementFactory.getRuntimeMXBean().startTime }.getOrDefault(System.currentTimeMillis())
    // The JVM's start in nanoTime's terms, so marks keep nanoTime's resolution.
    private val originNanos = System.nanoTime() - (System.currentTimeMillis() - jvmStartMs) * 1_000_000
    private val marks = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val printEach = System.getProperty("riff.startupTrace") == "true"
    private val printed = java.util.concurrent.atomic.AtomicBoolean()

    fun mark(phase: String) {
        val at = (System.nanoTime() - originNanos) / 1_000_000
        if (marks.putIfAbsent(phase, at) == null && printEach) println("RIFF_STARTUP_MARK $phase ms=$at thread=${Thread.currentThread().name}")
    }

    fun at(phase: String): Long? = marks[phase]

    /** Marks in time order, as `phase=ms`. */
    fun summary(): String = marks.entries.sortedBy { it.value }.joinToString(" ") { "${it.key}=${it.value}" }

    /** Prints the timeline once; returns false if it was already printed. */
    fun printOnce(): Boolean = printed.compareAndSet(false, true).also { if (it) println("RIFF_STARTUP_TRACE ${summary()}") }

    internal fun clearForTest() { marks.clear(); printed.set(false) }
}
