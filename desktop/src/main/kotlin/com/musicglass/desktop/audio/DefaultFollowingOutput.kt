package com.musicglass.desktop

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
 */
internal class DefaultFollowingOutput(
    private val open: () -> PcmOutput,
    private val defaultId: () -> String?,
    private val active: (String) -> Boolean,
    private val settleMs: Long = BLUETOOTH_SETTLE_MS,
    private val pause: (Long) -> Unit = { Thread.sleep(it) },
) : PcmOutput {
    private var inner: PcmOutput = steadyOpen()
    private var openedOn: String? = runCatching(defaultId).getOrNull()
    /** How many times the same device was reopened after a blip; read by the diagnostics and the tests. */
    @Volatile var reopens = 0; private set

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
    private var playing = false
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
    /** How many times the output moved to a new default; read by the diagnostics and the tests. */
    @Volatile var switches = 0; private set

    override val sampleRate get() = inner.sampleRate
    override val channels get() = inner.channels
    override val producerSchedulingActive get() = scheduling != null

    private fun <T> followed(operation: (PcmOutput) -> T): T = try { operation(inner) } catch (lost: AudioDeviceLostException) {
        if (!switched()) throw lost
        operation(inner)
    }

    /** True after moving to the new default or reopening the same device; false when this was a real loss. */
    private fun switched(): Boolean {
        val was = openedOn ?: return false
        // A Bluetooth reconnect can leave Windows with no default for a moment; wait for one within the settle time.
        var now = runCatching(defaultId).getOrNull()
        var waited = 0L
        while (now == null && waited < settleMs) { pause(SETTLE_STEP_MS); waited += SETTLE_STEP_MS; now = runCatching(defaultId).getOrNull() }
        // A Bluetooth device can leave Windows' list for a moment as it reconnects; a device really gone stays gone.
        fun present() = runCatching { active(was) }.getOrDefault(false)
        while (!present() && waited < settleMs) { pause(SETTLE_STEP_MS); waited += SETTLE_STEP_MS }
        if (!present()) return false
        if (now == null) now = runCatching(defaultId).getOrNull()
        if (now == null) return false
        runCatching { inner.close() }
        base += written; written = 0
        inner = steadyOpen(); openedOn = now
        if (now == was) reopens++ else switches++
        fresh = true; startPending = playing
        return true
    }

    override fun write(samples: FloatArray, offsetFrames: Int, frames: Int): Int {
        val count = followed { it.write(samples, offsetFrames, frames) }
        if (count > 0) {
            written += count; fresh = false
            if (startPending) { startPending = false; followed(::start) }
        }
        return count
    }
    /** Starts [output], unless it is a reopened sink with no audio yet: then the next write starts it. */
    private fun start(output: PcmOutput) { if (fresh) startPending = true else output.setPlaying(true) }
    override fun setPlaying(playing: Boolean) {
        this.playing = playing
        if (playing) followed(::start) else { startPending = false; followed { it.setPlaying(false) } }
    }
    override fun reset() { followed { it.reset() }; base = 0; written = 0 }
    // Audit W2 (22 November 2026): the base is read after the sink, which may reopen and move it, never before.
    override fun presentedFrames(): Long { val frames = followed { it.presentedFrames() }; return base + frames }
    override fun underrunFrames(): Long = inner.underrunFrames()
    override fun schedulingTelemetry() = inner.schedulingTelemetry()
    override fun acquireProducerScheduling(): AutoCloseable {
        val registration = inner.acquireProducerScheduling()
        val handle = AutoCloseable { registration.close(); scheduling = null }
        scheduling = handle
        return handle
    }
    override fun close() = inner.close()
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
