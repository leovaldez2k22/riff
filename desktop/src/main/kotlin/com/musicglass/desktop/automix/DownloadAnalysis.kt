package com.musicglass.desktop.automix

import com.musicglass.data.TrackRecord
import com.musicglass.desktop.*
import java.io.File

/**
 * Local policy and verified lease only. Transfer completion cannot be failed by an optional analysis.
 * Automix plan 2.7 / 2.8 (Task 13.3): when idle and on mains power (not battery saver), also primes whole-song
 * structure at low priority behind [structureEnabled].
 */
internal class DownloadAnalysis(
    directory: File,
    private val policy: () -> Pair<BlendMode, Boolean>,
    private val powerSave: () -> Boolean = ::windowsPowerSave,
    private val onMainsPower: () -> Boolean = ::windowsOnMainsPower,
    private val structureEnabled: () -> Boolean = { true },
    private val analyseAhead: () -> Boolean = { true },
    private val owner: DesktopAutomixAnalysis = DesktopAutomixAnalysis(directory, analyseAhead = analyseAhead),
) : AutoCloseable {
    private class Waiting(val key: String?, val mode: BlendMode, val silence: Boolean, val smart: Boolean, val structure: Boolean,
        val input: () -> DownloadExportLease)
    private val waiting = ArrayDeque<Waiting>()
    private var busy = false
    private var closed = false
    private val doneFile = File(directory, "analysed-downloads.txt")
    private val done: LinkedHashSet<String> by lazy {
        runCatching { doneFile.takeIf { it.isFile && it.length() < 4_000_000 }?.readLines()?.toCollection(LinkedHashSet()) }.getOrNull() ?: LinkedHashSet()
    }

    /**
     * K9: songs wait their turn here, one at a time; the owner's own queue holds eight and dropped the rest. [receipt] is
     * the file's checked fingerprint: a song analysed with it before is not read again at every start.
     */
    fun completed(track: TrackRecord, receipt: String? = null, input: () -> DownloadExportLease) {
        if (!analyseAhead() || track.isEpisode || track.isLive || track.isVideo || powerSave()) return
        val (mode, silence) = policy(); val smart = mode != BlendMode.Crossfade
        if (!smart && !silence) return
        val doStructure = mode == BlendMode.Automix && structureEnabled() && onMainsPower()
        val key = receipt?.let { "$it:$mode:$silence:$doStructure" }
        synchronized(waiting) {
            if (closed || key != null && key in done) return
            waiting += Waiting(key, if (smart) mode else BlendMode.Smart, silence, smart, doStructure, input)
        }
        next()
    }

    private fun next() {
        val job = synchronized(waiting) {
            if (busy || closed) return
            waiting.removeFirstOrNull()?.also { busy = true }
        } ?: return
        val taken = owner.prime(
            mode = job.mode,
            tailOnly = !job.smart,
            includeStructure = job.structure,
            input = {
                val lease = job.input()
                AnalysisFileLease.borrowed(lease.file) { lease.close() }
            },
            allowed = { val p = policy(); analyseAhead() && !powerSave() && (p.first == job.mode || !job.smart && p.first == BlendMode.Crossfade) && p.second == job.silence },
            done = { success ->
                synchronized(waiting) { busy = false; if (success && job.key != null) remember(job.key) }
                next()
            },
        )
        if (!taken) synchronized(waiting) { busy = false; waiting.clear() }
    }

    private fun remember(key: String) {
        if (!done.add(key)) return
        while (done.size > 20_000) done.remove(done.first())
        runCatching { doneFile.parentFile?.mkdirs(); doneFile.writeText(done.joinToString("\n")) }
    }

    override fun close() { synchronized(waiting) { closed = true; waiting.clear() }; owner.close() }
}

/** Windows battery-saver flag. Unknown status conservatively defers optional background work. */
internal fun windowsPowerSave(): Boolean = try {
    val memory = com.sun.jna.Memory(12); memory.clear()
    val result = com.sun.jna.NativeLibrary.getInstance("kernel32").getFunction("GetSystemPowerStatus").invokeInt(arrayOf(memory))
    result == 0 || memory.getByte(3).toInt() != 0
} catch (_: Exception) { true }

/** Windows AC mains-power check (`ACLineStatus == 1` in SYSTEM_POWER_STATUS). Unknown conservatively defers. */
internal fun windowsOnMainsPower(): Boolean = try {
    val memory = com.sun.jna.Memory(12); memory.clear()
    val result = com.sun.jna.NativeLibrary.getInstance("kernel32").getFunction("GetSystemPowerStatus").invokeInt(arrayOf(memory))
    result != 0 && memory.getByte(0).toInt() == 1
} catch (_: Exception) { false }
