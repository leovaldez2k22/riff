package com.musicglass.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.win32.W32APIOptions

/**
 * Lag audit (11 December 2026 + 13 December 2026): the Java Access Bridge spawns `EventQueueMonitor-ComponentEvtDispatch`
 * which locks `Component$AWTTreeLock` on every mouse move (causing 150–1,250 ms UI stalls). On Windows 11,
 * `SPI_GETSCREENREADER` often stays `1` even when no screen reader is running (set by UIA tools or leftover flags),
 * so we require BOTH `SPI_GETSCREENREADER` and a running screen-reader process before enabling AccessBridge, and
 * explicitly set `javax.accessibility.assistive_technologies=""` otherwise so the JDK never falls back to a global
 * `.accessibility.properties` file.
 */
internal object ScreenReaderBridge {
    private const val SPI_GETSCREENREADER = 0x0046
    private const val SPI_GETCLIENTAREAANIMATION = 0x1042
    private const val BRIDGE_PROPERTY = "javax.accessibility.assistive_technologies"
    private const val BRIDGE = "com.sun.java.accessibility.AccessBridge"
    private val KNOWN_SCREEN_READERS = setOf(
        "narrator.exe", "nvda.exe", "jfw.exe", "zoomtext.exe", "supernova.exe", "fusion.exe", "sa.exe",
    )

    private interface User32 : Library {
        fun SystemParametersInfoW(action: Int, param: Int, result: IntArray, winIni: Int): Boolean
    }

    internal fun hasRunningScreenReaderProcess(): Boolean = runCatching {
        ProcessHandle.allProcesses().use { stream ->
            stream.anyMatch { proc ->
                val cmd = proc.info().command().orElse("")
                val exe = cmd.substringAfterLast('\\').substringAfterLast('/').lowercase()
                exe in KNOWN_SCREEN_READERS
            }
        }
    }.getOrDefault(false)

    /** True only when Windows reports SPI_GETSCREENREADER AND a known screen reader process is actually running. */
    fun screenReaderRunning(): Boolean = runCatching {
        if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) return false
        val user32 = Native.load("user32", User32::class.java, W32APIOptions.DEFAULT_OPTIONS)
        val out = IntArray(1)
        val flag = user32.SystemParametersInfoW(SPI_GETSCREENREADER, 0, out, 0) && out[0] != 0
        flag && hasRunningScreenReaderProcess()
    }.getOrDefault(false)

    /** Windows' "Animation effects" switch; true when it cannot be read. */
    fun windowsAnimates(): Boolean = runCatching {
        if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) return true
        val out = IntArray(1)
        val user32 = Native.load("user32", User32::class.java, W32APIOptions.DEFAULT_OPTIONS)
        !user32.SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION, 0, out, 0) || out[0] != 0
    }.getOrDefault(true)

    /** Riff was started without the bridge a screen reader needs; it can only be loaded at the start. */
    val missing: Boolean get() = System.getProperty(BRIDGE_PROPERTY).isNullOrEmpty()

    /** Call before anything starts the UI toolkit. An explicit -D setting is left as it is. */
    fun configure(running: Boolean = screenReaderRunning()) {
        if (System.getProperty(BRIDGE_PROPERTY) != null) return
        System.setProperty(BRIDGE_PROPERTY, if (running) BRIDGE else "")
    }
}
