package com.musicglass.desktop

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Owner, 20 November (bug 7): changing the output in Windows' sound menu stopped the song. While Riff follows the
 * Windows default, Windows invalidates the stream when the default changes, and that read as a lost device (pause).
 *
 * This output tells the two apart. If the device it opened on is still active and another one is now the default, the
 * owner switched: it reopens on the new default and carries on, counting the frames the old one never played as
 * presented so the clock and the lyrics stay with the music. If the device it opened on is gone (headphones unplugged),
 * the loss still surfaces and playback pauses, as before.
 *
 * Owner, 22 November 2026: with Bluetooth headphones the song sometimes stopped and would not play again, saying the
 * Windows audio endpoint was unavailable. A Bluetooth device drops its stream for a moment when it reconnects or changes
 * profile (a call app opening its microphone), while it stays the default; that read as a loss, and Play then failed again
 * while the device was still coming back. Now the same device is reopened, and every open waits up to [settleMs] for the
 * device to come back before the loss surfaces.
 *
 * AUDIO-11 (0.50.0): that settle and the open itself used to run inside `write()`, on the mixer's thread, so a Bluetooth
 * reconnect stalled the mixer for up to two seconds and a Windows endpoint open could stall it for longer. Both now run on
 * a background swap thread. `write()` never waits more than [swapWaitMs] for a swap already under way: while the
 * replacement opens it returns 0 (the mixer's own backpressure step) or keeps writing to the old sink while that still
 * accepts frames, and the replacement is swapped in atomically once it opens. A swap whose retries run out is kept as a
 * failure, and the next call reports `AUDIO_DEVICE_LOST` exactly as before.
 */
internal class DefaultFollowingOutput(
    private val open: () -> PcmOutput,
    private val defaultId: () -> String?,
    private val active: (String) -> Boolean,
    private val settleMs: Long = BLUETOOTH_SETTLE_MS,
    private val pause: (Long) -> Unit = { Thread.sleep(it) },
    /** How long a call waits for a swap already opening. The settle and the open never run on this thread. */
    private val swapWaitMs: Long = ROUTE_SWAP_WAIT_MS,
) : PcmOutput {
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val lock = java.lang.Object()
    @Volatile private var inner: PcmOutput = steadyOpen()
    private var openedOn: String? = runCatching(defaultId).getOrNull()
    /** How many times the same device was reopened after a blip; read by the diagnostics and the tests. */
    @Volatile var reopens = 0; private set
    /** How many times the output moved to a new default; read by the diagnostics and the tests. */
    @Volatile var switches = 0; private set

    /** A route swap running on its own thread; [done] is counted down once [failure] is final. */
    private class Swap {
        val done = CountDownLatch(1)
        @Volatile var failure: AudioDeviceLostException? = null
    }

    private enum class Recovery { SWAPPED, PENDING, FAILED }

    @Volatile private var playing = false
    private var base = 0L
    private var written = 0L
    private var scheduling: AutoCloseable? = null
    /*
     * Audit W1 (22 November 2026): a freshly opened WASAPI sink starts only once it holds audio, and its Start waits up to
     * five seconds for that. Starting it inside the recovery, before the mixer could write again, stalled for those five
     * seconds and then faulted. A reopened sink is now started by the first write that gives it audio.
     */
    private var fresh = false
    private var startPending = false
    /** Set by an exhausted swap; every later call reports it so the mixer faults with AUDIO_DEVICE_LOST. */
    @Volatile private var failure: AudioDeviceLostException? = null
    private var swap: Swap? = null
    private var swapThread: Thread? = null
    private var closed = false

    override val sampleRate get() = inner.sampleRate
    override val channels get() = inner.channels
    override val producerSchedulingActive get() = scheduling != null

    /** Opens, retrying while the endpoint is briefly unavailable; the last failure surfaces after [settleMs]. */
    private fun steadyOpen(): PcmOutput {
        var waited = 0L
        while (true) {
            try { return open() } catch (lost: AudioDeviceLostException) {
                if (waited >= settleMs) throw lost
                pause(SETTLE_STEP_MS); waited += SETTLE_STEP_MS
            }
        }
    }

    /**
     * AUDIO-11: decides and opens away from the mixer. Exactly one swap runs at a time; every caller that meets the lost
     * sink joins it. The old sink is closed only after the replacement owns the output, so a failed swap never leaves
     * the mixer without the sink it had.
     */
    private fun startSwap(): Swap? = synchronized(lock) {
        if (closed || failure != null) return@synchronized null
        swap?.let { return@synchronized it }
        val job = Swap()
        swap = job
        val was = openedOn
        val thread = Thread({ runSwap(job, was) }, "RiffRouteSwap")
        thread.isDaemon = true
        swapThread = thread
        try { thread.start() } catch (error: Throwable) {
            swap = null; swapThread = null; failure = AudioDeviceLostException(error); return@synchronized null
        }
        job
    }

    private fun runSwap(job: Swap, was: String?) {
        var replacement: PcmOutput? = null
        var oldToClose: PcmOutput? = null
        var transferred = false
        var lost: AudioDeviceLostException? = null
        try {
            var waited = 0L
            var next = runCatching(defaultId).getOrNull()
            // A Bluetooth reconnect can leave Windows with no default for a moment; wait for one within the settle time.
            while (next == null && waited < settleMs) { pause(SETTLE_STEP_MS); waited += SETTLE_STEP_MS; next = runCatching(defaultId).getOrNull() }
            // A Bluetooth device can leave Windows' list for a moment as it reconnects; a device really gone stays gone.
            fun present() = runCatching { was != null && active(was) }.getOrDefault(false)
            while (!present() && waited < settleMs) { pause(SETTLE_STEP_MS); waited += SETTLE_STEP_MS }
            // A default can appear while the old device is being waited for; ask once more, as the old path did.
            val selected = next ?: runCatching(defaultId).getOrNull()
            when {
                !present() -> lost = AudioDeviceLostException(IOException("The Windows audio endpoint is no longer available"))
                selected == null -> lost = AudioDeviceLostException(IOException("Windows has no default audio endpoint"))
                else -> {
                    val opened = steadyOpen()
                    replacement = opened
                    synchronized(lock) {
                        if (!closed) {
                            oldToClose = inner
                            inner = opened
                            openedOn = selected
                            base += written
                            written = 0
                            fresh = true
                            startPending = playing
                            if (selected == was) reopens++ else switches++
                            failure = null
                            transferred = true
                            replacement = null // the output now owns it
                        }
                    }
                    // Closing a WASAPI sink can take its own moment; never under the lock and never on the mixer.
                    // It happens before the swap is announced so a caller that sees the swap also sees the old sink gone.
                    oldToClose?.let { runCatching { it.close() } }
                }
            }
        } catch (lostError: AudioDeviceLostException) {
            lost = lostError
        } catch (error: Throwable) {
            lost = AudioDeviceLostException(error)
        } finally {
            replacement?.let { runCatching { it.close() } }
            val outcome = if (transferred) null else lost ?: AudioDeviceLostException(IOException("The audio output was closed"))
            synchronized(lock) {
                job.failure = outcome
                if (outcome != null && !closed) failure = outcome
                if (swap === job) swap = null
                if (swapThread === Thread.currentThread()) swapThread = null
                lock.notifyAll()
            }
            job.done.countDown()
        }
    }

    /** Joins a swap already under way for at most [swapWaitMs]; the settle itself never runs on this thread. */
    private fun recoverAfterLoss(): Recovery {
        if (closed) return Recovery.FAILED
        failure?.let { return Recovery.FAILED }
        if (synchronized(lock) { openedOn } == null) return Recovery.FAILED
        val job = startSwap() ?: return if (failure != null) Recovery.FAILED else Recovery.PENDING
        if (job.done.count != 0L) {
            try { job.done.await(swapWaitMs, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        }
        return when {
            job.failure != null -> Recovery.FAILED
            job.done.count == 0L -> Recovery.SWAPPED
            else -> Recovery.PENDING
        }
    }

    /** Runs [operation] on the current sink; a loss swaps in a replacement and runs it once more. Null while one opens. */
    private fun <T> followedOrNull(operation: (PcmOutput) -> T): T? {
        val output = inner
        return try {
            operation(output)
        } catch (lost: AudioDeviceLostException) {
            // A swap on another thread may already have replaced the sink this call started on; use it, not a new swap.
            val current = inner
            if (current !== output) return operation(current)
            when (recoverAfterLoss()) {
                Recovery.SWAPPED -> operation(inner)
                Recovery.PENDING -> null
                Recovery.FAILED -> throw failure ?: lost
            }
        }
    }

    /** The sink that accepted a write and the count, or null while a swap is opening. The sink may no longer be current. */
    private fun writeToCurrent(samples: FloatArray, offsetFrames: Int, frames: Int): Pair<PcmOutput, Int>? {
        val output = inner
        return try {
            output to output.write(samples, offsetFrames, frames)
        } catch (lost: AudioDeviceLostException) {
            val current = inner
            if (current !== output) return current to current.write(samples, offsetFrames, frames)
            when (recoverAfterLoss()) {
                Recovery.SWAPPED -> inner.let { sink -> sink to sink.write(samples, offsetFrames, frames) }
                Recovery.PENDING -> null
                Recovery.FAILED -> throw failure ?: lost
            }
        }
    }

    override fun write(samples: FloatArray, offsetFrames: Int, frames: Int): Int {
        val (sink, count) = writeToCurrent(samples, offsetFrames, frames) ?: return 0
        if (count > 0) {
            val startNow = synchronized(lock) {
                written += count
                // Only a write that landed on the current sink proves it holds audio; a swap may have moved on.
                if (sink === inner) {
                    fresh = false
                    startPending.also { if (it) startPending = false }
                } else false
            }
            if (startNow) {
                try { start(inner) } catch (lost: AudioDeviceLostException) {
                    when (recoverAfterLoss()) {
                        Recovery.SWAPPED -> start(inner)
                        Recovery.PENDING -> Unit
                        Recovery.FAILED -> throw failure ?: lost
                    }
                }
            }
        }
        return count
    }

    /** Starts [output], unless it is a reopened sink with no audio yet: then the next write starts it. */
    private fun start(output: PcmOutput) {
        val isFresh = synchronized(lock) { fresh }
        if (isFresh) synchronized(lock) { startPending = true } else output.setPlaying(true)
    }

    override fun setPlaying(playing: Boolean) {
        this.playing = playing
        if (playing) {
            try { start(inner) } catch (lost: AudioDeviceLostException) {
                when (recoverAfterLoss()) {
                    Recovery.SWAPPED -> start(inner)
                    Recovery.PENDING -> Unit // the swap records startPending = playing
                    Recovery.FAILED -> throw failure ?: lost
                }
            }
        } else {
            synchronized(lock) { startPending = false }
            try { inner.setPlaying(false) } catch (lost: AudioDeviceLostException) {
                when (recoverAfterLoss()) {
                    Recovery.SWAPPED -> inner.setPlaying(false)
                    Recovery.PENDING -> Unit
                    Recovery.FAILED -> throw failure ?: lost
                }
            }
        }
    }

    override fun reset() {
        followedOrNull { it.reset() }
        // A reset while the replacement opens must still leave the clock at zero when it lands.
        synchronized(lock) { base = 0; written = 0 }
    }

    // Audit W2 (22 November 2026): the base is read with the sink and after a possible reopen, never before it.
    override fun presentedFrames(): Long {
        val (output, baseFrames) = synchronized(lock) { inner to base }
        return try {
            baseFrames + output.presentedFrames()
        } catch (lost: AudioDeviceLostException) {
            // A swap on another thread may already have replaced the sink this query read; use the moved base with it.
            val (current, moved) = synchronized(lock) { inner to base }
            if (current !== output) return moved + current.presentedFrames()
            when (recoverAfterLoss()) {
                Recovery.SWAPPED -> synchronized(lock) { inner to base }.let { (sink, baseNow) -> baseNow + sink.presentedFrames() }
                // While the replacement opens, frames already written count as heard, as they do on a switch.
                Recovery.PENDING -> synchronized(lock) { base + written }
                Recovery.FAILED -> throw failure ?: lost
            }
        }
    }

    override fun underrunFrames(): Long = followedOrNull { it.underrunFrames() } ?: 0
    override fun schedulingTelemetry() = inner.schedulingTelemetry()
    override fun acquireProducerScheduling(): AutoCloseable {
        val registration = inner.acquireProducerScheduling()
        val handle = AutoCloseable { registration.close(); scheduling = null }
        scheduling = handle
        return handle
    }

    /** AUDIO-11: cancels a swap, joins it briefly, and closes whatever sink still exists; a slow open closes its own. */
    override fun close() {
        var thread: Thread? = null
        var output: PcmOutput? = null
        synchronized(lock) {
            if (closed) return
            closed = true
            thread = swapThread
            output = inner
            lock.notifyAll()
        }
        thread?.interrupt()
        if (thread != null && thread !== Thread.currentThread()) runCatching { thread.join(ROUTE_SWAP_CLOSE_JOIN_MS) }
        output?.let { runCatching { it.close() } }
    }
}

/** The default-following output on the real Windows endpoints. */
internal fun windowsDefaultFollowingOutput(): PcmOutput = DefaultFollowingOutput(
    open = { WasapiPcmOutput(null) },
    defaultId = { NativeAudio.listEndpoints().firstOrNull { it.isDefault }?.id },
    active = { id -> NativeAudio.listEndpoints().any { it.id == id } },
)

/** A device picked in Riff: the same reopening after a Bluetooth blip, never a move to another device. */
internal fun windowsPinnedOutput(id: String): PcmOutput = DefaultFollowingOutput(
    open = { WasapiPcmOutput(id) },
    defaultId = { id },
    active = { candidate -> NativeAudio.listEndpoints().any { it.id == candidate } },
)

/** How long a Bluetooth device may take to come back before its loss pauses the song, and the step between tries. */
internal const val BLUETOOTH_SETTLE_MS = 2000L
internal const val SETTLE_STEP_MS = 200L
/**
 * AUDIO-11: the most a mixer-thread call waits for a swap that is already opening. This is not a settle: a slow endpoint
 * open finishes on the background thread and later calls use the replacement.
 */
internal const val ROUTE_SWAP_WAIT_MS = 50L
/** How long close() joins a swap thread; a slow open that outlives it closes its own replacement. */
private const val ROUTE_SWAP_CLOSE_JOIN_MS = 250L

/**
 * The route watcher, following the default, reports the old default as gone when the default moves. A device that is
 * still active and is no longer the default was switched away from, not lost, so that row is dropped; a row for a
 * device that really went away stays. [endpoints] is read only when a row says a device is gone.
 */
internal fun dropSwitchedAwayRows(rows: List<AudioEvent.OutputRoute>, followingDefault: Boolean,
    endpoints: () -> List<AudioEndpoint>): List<AudioEvent.OutputRoute> {
    if (!followingDefault || rows.none { !it.available && !it.interrupted }) return rows
    val now = runCatching(endpoints).getOrNull() ?: return rows
    return rows.filterNot { row ->
        !row.available && !row.interrupted && now.any { it.id == row.endpointId && !it.isDefault } && now.any { it.isDefault }
    }
}

internal sealed interface PinnedOutputVerdict {
    /** The pick stands; [defaultSeen] is Windows' default to compare later checks with. */
    data class Keep(val defaultSeen: String?) : PinnedOutputVerdict
    /** Follow Windows: drop the pick. */
    data object Clear : PinnedOutputVerdict
}

/**
 * Owner, 20 November (bug 7, "follow Windows"): a device picked in Riff gives way to Windows. The pick is dropped once
 * the device is no longer connected, or once Windows' default differs from the one seen when the pick was first
 * checked ([defaultWhenPicked]; null on the first check, which only records it).
 */
internal fun pinnedOutputVerdict(pick: String, endpoints: List<AudioEndpoint>, defaultWhenPicked: String?): PinnedOutputVerdict {
    if (endpoints.none { it.id == pick }) return PinnedOutputVerdict.Clear
    val now = endpoints.firstOrNull { it.isDefault }?.id ?: return PinnedOutputVerdict.Keep(defaultWhenPicked)
    if (defaultWhenPicked != null && now != defaultWhenPicked) return PinnedOutputVerdict.Clear
    return PinnedOutputVerdict.Keep(now)
}

/** How often a device picked in Riff is checked against Windows (bug 7). */
internal const val PICK_CHECK_MS = 2000L
