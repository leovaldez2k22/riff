package com.musicglass.desktop

import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal fun defaultDesktopMediaSession(): WindowsMediaSession =
    if (DesktopOs.isWindows) NativeWindowsMediaSession() else LinuxMediaSession()

internal fun defaultDesktopPowerAdapter(): PowerAdapter =
    if (DesktopOs.isWindows) WindowsPowerAdapter() else LinuxPowerAdapter()

internal fun defaultDesktopGlobalShortcuts(): GlobalShortcutsAdapter =
    if (DesktopOs.isWindows) WindowsGlobalShortcuts() else LinuxGlobalShortcuts()

/**
 * Non-Windows media session adapter. Keeps Riff's media session lifecycle clean on Linux without touching
 * `riff_windows.dll` or emitting Windows-specific error notices.
 */
internal class LinuxMediaSession : WindowsMediaSession {
    private val events = MutableSharedFlow<MediaRequest>(extraBufferCapacity = 32)
    override val requests: Flow<MediaRequest> = events
    private val mutableCapability = MutableStateFlow<MediaCapability>(MediaCapability.Unbound)
    override val capability: StateFlow<MediaCapability> = mutableCapability
    override fun bind(hwnd: Long) {
        mutableCapability.value = MediaCapability.Active
    }
    override fun publish(snapshot: WindowsMediaSnapshot) = Unit
    override fun setArtwork(file: File?, generation: Long) = Unit
    override fun close() {
        mutableCapability.value = MediaCapability.Closed
    }
}

/**
 * Linux idle-sleep inhibitor while audio is actively playing using `systemd-inhibit` when installed,
 * degrading gracefully on minimal or container environments without error notices.
 */
internal class LinuxPowerAdapter : PowerAdapter {
    private var inhibitor: Process? = null
    private var active = false
    private var closed = false

    @Synchronized
    override fun requestPlaybackExecution(enable: Boolean): Boolean {
        if (closed) return false
        if (enable == active) return true
        if (enable) {
            inhibitor = runCatching {
                ProcessBuilder(
                    "systemd-inhibit",
                    "--what=idle",
                    "--who=Riff",
                    "--why=Riff is playing music",
                    "--mode=block",
                    "sleep",
                    "infinity",
                ).redirectErrorStream(true).start()
            }.getOrNull()
            active = true
        } else {
            inhibitor?.destroy()
            inhibitor = null
            active = false
        }
        return true
    }

    @Synchronized
    override fun close() {
        if (closed) return
        inhibitor?.destroy()
        inhibitor = null
        active = false
        closed = true
    }
}

/** Quiet Linux global-shortcuts stub (Wayland forbids unprompted global hotkeys; media keys go via DE/MPRIS). */
internal class LinuxGlobalShortcuts : GlobalShortcutsAdapter {
    override fun registerShortcut(id: Int, name: String, modifiers: Int, keyCode: Int, action: () -> Unit): ShortcutResult =
        ShortcutResult.Success(id, name)
    override fun unregisterShortcut(id: Int) = Unit
    override fun unregisterAll() = Unit
    override fun close() = Unit
}

/** Switches the default PulseAudio / PipeWire sink via `pactl` when available on Linux. */
internal object LinuxDefaultOutput {
    private val VALID_SINK = Regex("""^[A-Za-z0-9._:@/-]{1,256}$""")
    fun set(endpointId: String): Boolean = runCatching {
        if (!DesktopOs.isLinux || !VALID_SINK.matches(endpointId)) return false
        val proc = ProcessBuilder("pactl", "set-default-sink", endpointId)
            .redirectErrorStream(true)
            .start()
        proc.waitFor(3, TimeUnit.SECONDS) && proc.exitValue() == 0
    }.getOrDefault(false)
}
