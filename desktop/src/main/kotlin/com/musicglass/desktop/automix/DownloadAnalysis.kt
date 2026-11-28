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
    fun completed(track: TrackRecord, input: () -> DownloadExportLease) {
        if (!analyseAhead() || track.isEpisode || track.isLive || track.isVideo || powerSave()) return
        val (mode, silence) = policy(); val smart = mode != BlendMode.Crossfade
        if (!smart && !silence) return
        val doStructure = mode == BlendMode.Automix && structureEnabled() && onMainsPower()
        owner.prime(
            mode = if (smart) mode else BlendMode.Smart,
            tailOnly = !smart,
            includeStructure = doStructure,
            input = {
                val lease = input()
                AnalysisFileLease.borrowed(lease.file) { lease.close() }
            },
            allowed = { val p = policy(); analyseAhead() && !powerSave() && p.first == mode && p.second == silence },
        )
    }

    override fun close() = owner.close()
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
