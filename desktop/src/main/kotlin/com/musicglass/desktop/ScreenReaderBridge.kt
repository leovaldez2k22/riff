package com.musicglass.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.win32.W32APIOptions

/**
 * Lag audit (11 December 2026): the Java Access Bridge used to be loaded at every start, which costs the UI toolkit's
 * start-up time and keeps an accessibility tree in step for nobody. It is now asked for only when Windows reports a
 * screen reader (SPI_GETSCREENREADER, which NVDA, JAWS and Narrator set), before the UI toolkit starts.
 */
internal object ScreenReaderBridge {
    private const val SPI_GETSCREENREADER = 0x0046
    private const val BRIDGE_PROPERTY = "javax.accessibility.assistive_technologies"
    private const val BRIDGE = "com.sun.java.accessibility.AccessBridge"

    private interface User32 : Library {
        fun SystemParametersInfoW(action: Int, param: Int, result: IntArray, winIni: Int): Boolean
    }

    /** True when Windows says a screen reader is running; false off Windows or when the question fails. */
    fun screenReaderRunning(): Boolean = runCatching {
        if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) return false
        val user32 = Native.load("user32", User32::class.java, W32APIOptions.DEFAULT_OPTIONS)
        val out = IntArray(1)
        user32.SystemParametersInfoW(SPI_GETSCREENREADER, 0, out, 0) && out[0] != 0
    }.getOrDefault(false)

    /** Call before anything starts the UI toolkit. An explicit -D setting is left as it is. */
    fun configure(running: Boolean = screenReaderRunning()) {
        if (System.getProperty(BRIDGE_PROPERTY) != null) return
        if (running) System.setProperty(BRIDGE_PROPERTY, BRIDGE)
    }
}
