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
 * - `window-frame`: the window's first frame drawn; `chrome`: Windows caption chrome installed (the wave waits for it); `initialized`: the host's actor has opened the library;
 * - `shell-composed`: the workspace's first layout beneath the start-up overlay; `home-feed`: Home shows a feed;
 * - `shell-drawn`: the wave is over and the workspace is drawn beneath the still opaque logo; `dissolve`: the logo fades;
 * - `overlay-done`: the start-up overlay has gone; the shell-ready line follows.
 *
 * Owner, 12 December 2026 ("the animation that plays still lags a lot"): every frame of the start-up overlay is also
 * logged by phase ([frame]) and printed with the trace as `RIFF_STARTUP_FRAMES`: where each phase began, how many frames
 * it had, and every gap between frames in milliseconds, so a stutter can be matched to a profile by its time.
 */
internal object StartupTrace {
    private val jvmStartMs = runCatching { java.lang.management.ManagementFactory.getRuntimeMXBean().startTime }.getOrDefault(System.currentTimeMillis())
    // The JVM's start in nanoTime's terms, so marks keep nanoTime's resolution.
    private val originNanos = System.nanoTime() - (System.currentTimeMillis() - jvmStartMs) * 1_000_000
    private val marks = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val shellReadyState = kotlinx.coroutines.flow.MutableStateFlow(false)
    val shellReadyFlow: kotlinx.coroutines.flow.StateFlow<Boolean> = shellReadyState
    private val printEach = System.getProperty("riff.startupTrace") == "true"
    private val printed = java.util.concurrent.atomic.AtomicBoolean()

    fun mark(phase: String) {
        val at = (System.nanoTime() - originNanos) / 1_000_000
        if (marks.putIfAbsent(phase, at) == null && printEach) println("RIFF_STARTUP_MARK $phase ms=$at thread=${Thread.currentThread().name}")
        if (phase == "shell-ready") shellReadyState.value = true
    }

    fun at(phase: String): Long? = marks[phase]

    private const val MAX_FRAMES = 2_000
    private class Frame(val phase: String, val at: Long, val cpu: Long)
    private val frameLog = java.util.concurrent.ConcurrentLinkedQueue<Frame>()
    private val threadCpu = runCatching { java.lang.management.ManagementFactory.getThreadMXBean() }.getOrNull()

    /**
     * One frame of the start-up overlay in [phase] (`pre`, `wave`, `hold`, `draw`, `fade`), called on the UI thread; a few
     * hundred at most per launch. It also notes the UI thread's own processor time, so a slow frame can tell work on
     * the UI thread from waiting (for the processor, the GPU or a lock).
     */
    fun frame(phase: String) {
        if (printed.get() || frameLog.size >= MAX_FRAMES) return
        if (sampleUi && uiSampler == null) startUiSampler(Thread.currentThread())
        val cpu = runCatching { threadCpu?.currentThreadCpuTime ?: -1L }.getOrDefault(-1L)
        frameLog.add(Frame(phase, System.nanoTime() - originNanos, cpu))
    }

    /**
     * Per phase, in order: `phase@startMs n=frames slow=gaps over 50 ms max=ms gaps=a,b,...`, each gap in milliseconds;
     * a gap over 50 ms is written `wall/cpu`, with the UI thread's processor time in it. The first gap of a phase is
     * measured from the last frame of the one before it.
     */
    fun frameSummary(): String {
        val log = frameLog.toList()
        if (log.isEmpty()) return ""
        val phases = LinkedHashMap<String, MutableList<Long>>()
        val gaps = LinkedHashMap<String, MutableList<Pair<Long, Long>>>()
        var previous: Frame? = null
        for (frame in log) {
            phases.getOrPut(frame.phase) { mutableListOf() } += frame.at
            previous?.let {
                val cpu = if (frame.cpu >= 0 && it.cpu >= 0) (frame.cpu - it.cpu) / 1_000_000 else -1
                gaps.getOrPut(frame.phase) { mutableListOf() } += (frame.at - it.at) / 1_000_000 to cpu
            }
            previous = frame
        }
        return phases.entries.joinToString(" | ") { (phase, times) ->
            val g = gaps[phase].orEmpty()
            val written = g.joinToString(",") { (wall, cpu) -> if (wall > 50 && cpu >= 0) "$wall/$cpu" else "$wall" }
            "$phase@${times.first() / 1_000_000}ms n=${times.size} slow=${g.count { it.first > 50 }} max=${g.maxOfOrNull { it.first } ?: 0} gaps=$written"
        }
    }

    /** Marks in time order, as `phase=ms`. */
    fun summary(): String = marks.entries.sortedBy { it.value }.joinToString(" ") { "${it.key}=${it.value}" }

    /** Prints the timeline once; returns false if it was already printed. */
    fun printOnce(): Boolean = printed.compareAndSet(false, true).also {
        if (it) {
            println("RIFF_STARTUP_TRACE ${summary()}")
            frameSummary().takeIf(String::isNotEmpty)?.let { frames -> println("RIFF_STARTUP_FRAMES $frames") }
            printSlowFrameSamples()
        }
    }

    // Diagnostics only, off unless RIFF_STARTUP_SAMPLER=1: the UI thread's stack every 4 ms while the overlay plays,
    // printed for each frame over 50 ms (Java Flight Recorder samples the UI thread too rarely to tell a frame's work).
    private val sampleUi = System.getenv("RIFF_STARTUP_SAMPLER") == "1"
    @Volatile private var uiSampler: Thread? = null
    private class Sample(val at: Long, val state: Thread.State, val stack: Array<StackTraceElement>)
    private val samples = java.util.concurrent.ConcurrentLinkedQueue<Sample>()

    private fun startUiSampler(ui: Thread) {
        uiSampler = Thread({
            while (!printed.get() && samples.size < 5_000) {
                samples.add(Sample(System.nanoTime() - originNanos, ui.state, ui.stackTrace))
                runCatching { Thread.sleep(4) }
            }
        }, "RiffStartupSampler").apply { isDaemon = true; priority = Thread.MAX_PRIORITY; start() }
    }

    private fun printSlowFrameSamples() {
        if (!sampleUi) return
        val log = frameLog.toList()
        val all = samples.toList()
        for ((a, b) in log.zipWithNext()) {
            val wallMs = (b.at - a.at) / 1_000_000
            if (wallMs <= 50) continue
            val inFrame = all.filter { it.at in a.at until b.at }
            val states = inFrame.groupingBy { it.state }.eachCount()
            println("RIFF_SLOW_FRAME ${b.phase} at=${a.at / 1_000_000} wall=$wallMs cpu=${(b.cpu - a.cpu) / 1_000_000} samples=${inFrame.size} $states")
            val grouped = inFrame.groupBy { describe(it.stack) }.entries.sortedByDescending { it.value.size }
            grouped.take(6).forEach { (stack, list) -> println("    ${list.size}  $stack") }
            grouped.firstOrNull()?.value?.first()?.stack?.take(40)?.forEach { println("        at $it") }
        }
    }

    /** The top frame, and the innermost Riff and Compose frames beneath it. */
    private fun describe(stack: Array<StackTraceElement>): String {
        if (stack.isEmpty()) return "-"
        fun e(x: StackTraceElement) = "${x.className.substringAfterLast('.')}.${x.methodName}"
        val top = stack.take(3).joinToString(" < ") { e(it) }
        val riff = stack.firstOrNull { it.className.startsWith("com.musicglass") }?.let { " | riff " + e(it) }.orEmpty()
        val compose = stack.firstOrNull { it.className.startsWith("androidx.compose.ui.") || it.className.startsWith("androidx.compose.runtime.") }
            ?.let { " | compose " + e(it) }.orEmpty()
        return top + riff + compose
    }

    internal fun clearForTest() { marks.clear(); frameLog.clear(); printed.set(false); shellReadyState.value = false }
}

/**
 * Owner, 12 December 2026 ("starting a song for the first time ... is pretty poor"): the session's first press on play
 * (or a song chosen) to its first sound, logged once as `RIFF_FIRST_PLAY ms=...`.
 */
internal object FirstPlayTrace {
    @Volatile private var askedAt = 0L
    @Volatile private var reported = false
    fun asked() { if (!reported && askedAt == 0L) askedAt = System.nanoTime() }
    fun played() {
        val at = askedAt
        if (reported || at == 0L) return
        reported = true
        System.err.println("RIFF_FIRST_PLAY ms=${(System.nanoTime() - at) / 1_000_000}")
    }
}

/**
 * Owner, 12 December 2026: a surface's first open in the session, its frames for [FIRST_OPEN_WINDOW_MS] logged once as
 * `RIFF_FIRST_OPEN <name> n= max= gaps=`. A gap over 50 ms is written `wall/cpu/gc`: the UI thread's own CPU time and the
 * garbage collector's pause time inside it, so work on the UI thread, a collection and waiting (for the GPU or the
 * processor) can be told apart. With `RIFF_STARTUP_SAMPLER=1` the UI thread's stacks in each slow frame are printed too.
 */
internal object FirstOpenTrace {
    private val seen = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val sample = System.getenv("RIFF_STARTUP_SAMPLER") == "1"
    val samplingEnabled: Boolean get() = sample
    fun first(name: String): Boolean = seen.add(name)
    private fun gcMs() = java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().sumOf { it.collectionTime.coerceAtLeast(0) }
    suspend fun frames(name: String) {
        val threads = java.lang.management.ManagementFactory.getThreadMXBean()
        val ui = Thread.currentThread()
        val samples = java.util.concurrent.ConcurrentLinkedQueue<Pair<Long, Array<StackTraceElement>>>()
        // With the sampler on, each sample also names what the UI thread waits for (a lock and its holder's stack), and
        // what the drawing threads are doing, so a frame where the UI thread itself is idle or blocked can be read.
        val waits = java.util.concurrent.ConcurrentLinkedQueue<Pair<Long, String>>()
        val drawing = java.util.concurrent.ConcurrentLinkedQueue<Pair<Long, String>>()
        val sampling = java.util.concurrent.atomic.AtomicBoolean(sample)
        fun top(stack: Array<StackTraceElement>, n: Int) = stack.take(n).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}" }
        if (sample) Thread({
            while (sampling.get() && samples.size < 2_000) {
                val at = System.nanoTime()
                samples.add(at to ui.stackTrace)
                runCatching {
                    val info = threads.getThreadInfo(ui.id, 0)
                    if (info != null && info.lockOwnerId >= 0) {
                        val owner = threads.getThreadInfo(info.lockOwnerId, 6)
                        waits.add(at to "${info.threadState} on ${info.lockName?.substringAfterLast('.')} held by ${owner?.threadName}: ${owner?.stackTrace?.let { top(it, 6) }}")
                    }
                }
                for ((thread, stack) in Thread.getAllStackTraces()) {
                    val name = thread.name
                    if (thread !== ui && (name.contains("skiko", true) || name.contains("render", true) || name.contains("redraw", true) || name.contains("D3D")) && stack.isNotEmpty())
                        drawing.add(at to "$name: ${top(stack, 4)}")
                }
                runCatching { Thread.sleep(4) }
            }
        }, "RiffFirstOpenSampler").apply { isDaemon = true; priority = Thread.MAX_PRIORITY; start() }
        val gaps = StringBuilder()
        val slow = mutableListOf<Pair<Long, Long>>()
        var count = 0
        var longest = 0L
        val started = System.nanoTime()
        var last = started
        var lastCpu = runCatching { threads.currentThreadCpuTime }.getOrDefault(0L)
        var lastGc = gcMs()
        while (System.nanoTime() - started < FIRST_OPEN_WINDOW_MS * 1_000_000) {
            androidx.compose.runtime.withFrameNanos { }
            val now = System.nanoTime()
            val cpu = runCatching { threads.currentThreadCpuTime }.getOrDefault(0L)
            val gc = gcMs()
            val gap = (now - last) / 1_000_000
            if (count > 0) gaps.append(',')
            gaps.append(gap)
            if (gap > FIRST_OPEN_SLOW_MS) { gaps.append('/').append((cpu - lastCpu) / 1_000_000).append('/').append(gc - lastGc); slow += last to now }
            longest = maxOf(longest, gap)
            count++
            last = now; lastCpu = cpu; lastGc = gc
        }
        sampling.set(false)
        System.err.println("RIFF_FIRST_OPEN $name n=$count max=$longest gaps=$gaps")
        if (sample) for ((from, to) in slow) {
            val inFrame = samples.filter { it.first in from until to }
            System.err.println("RIFF_FIRST_OPEN_SLOW $name wall=${(to - from) / 1_000_000} samples=${inFrame.size}")
            inFrame.groupBy { (_, stack) -> stack.take(4).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}" } +
                (stack.firstOrNull { it.className.startsWith("com.musicglass") }?.let { " | riff ${it.className.substringAfterLast('.')}.${it.methodName}" } ?: "") }
                .entries.sortedByDescending { it.value.size }.take(5).forEach { (stack, list) -> System.err.println("    ${list.size}  $stack") }
            waits.filter { it.first in from until to }.groupingBy { it.second }.eachCount().entries.sortedByDescending { it.value }.take(3)
                .forEach { (what, n) -> System.err.println("    wait $n  $what") }
            drawing.filter { it.first in from until to }.groupingBy { it.second }.eachCount().entries.sortedByDescending { it.value }.take(4)
                .forEach { (what, n) -> System.err.println("    draw $n  $what") }
        }
    }
}
private const val FIRST_OPEN_WINDOW_MS = 1_200L
private const val FIRST_OPEN_SLOW_MS = 50L
