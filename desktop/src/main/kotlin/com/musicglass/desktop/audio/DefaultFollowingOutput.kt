package com.musicglass.desktop

/**
 * Owner, 20 November (bug 7): changing the output in Windows' sound menu stopped the song. While Riff follows the
 * Windows default, Windows invalidates the stream when the default changes, and that read as a lost device (pause).
 *
 * This output tells the two apart. If the device it opened on is still active and another one is now the default, the
 * owner switched: it reopens on the new default and carries on, counting the frames the old one never played as
 * presented so the clock and the lyrics stay with the music. If the device it opened on is gone (headphones unplugged),
 * the loss still surfaces and playback pauses, as before.
 */
internal class DefaultFollowingOutput(
    private val open: () -> PcmOutput,
    private val defaultId: () -> String?,
    private val active: (String) -> Boolean,
) : PcmOutput {
    private var inner: PcmOutput = open()
    private var openedOn: String? = runCatching(defaultId).getOrNull()
    private var playing = false
    private var base = 0L
    private var written = 0L
    private var scheduling: AutoCloseable? = null
    /** How many times the output moved to a new default; read by the diagnostics and the tests. */
    @Volatile var switches = 0; private set

    override val sampleRate get() = inner.sampleRate
    override val channels get() = inner.channels
    override val producerSchedulingActive get() = scheduling != null

    private fun <T> followed(operation: (PcmOutput) -> T): T = try { operation(inner) } catch (lost: AudioDeviceLostException) {
        if (!switched()) throw lost
        operation(inner)
    }

    /** True after moving to the new default; false when this was a real loss. */
    private fun switched(): Boolean {
        val was = openedOn ?: return false
        val now = runCatching(defaultId).getOrNull() ?: return false
        if (now == was || !runCatching { active(was) }.getOrDefault(false)) return false
        runCatching { inner.close() }
        base += written; written = 0
        inner = open(); openedOn = now; switches++
        if (playing) inner.setPlaying(true)
        return true
    }

    override fun write(samples: FloatArray, offsetFrames: Int, frames: Int): Int =
        followed { it.write(samples, offsetFrames, frames) }.also { if (it > 0) written += it }
    override fun setPlaying(playing: Boolean) { this.playing = playing; followed { it.setPlaying(playing) } }
    override fun reset() { followed { it.reset() }; base = 0; written = 0 }
    override fun presentedFrames(): Long = base + followed { it.presentedFrames() }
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
