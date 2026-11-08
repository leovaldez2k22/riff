package com.musicglass.desktop

/**
 * Cross-platform contracts for desktop OS integrations (System Tray, Power, Shortcuts).
 */

enum class OSPlaybackStatus {
    STOPPED,
    PLAYING,
    PAUSED
}

interface TrayListener {
    fun onRestoreWindow()
    fun onTogglePlayPause()
    fun onNext()
    fun onPrevious()
    fun onQuit()
}

interface TrayAdapter : AutoCloseable {
    fun initTray(title: String, listener: TrayListener)
    fun updateTooltip(tooltip: String)
    fun updatePlaybackStatus(status: OSPlaybackStatus)
    fun isSupported(): Boolean
    fun isReady(): Boolean = isSupported()
    fun removeTray()
}

interface PowerAdapter : AutoCloseable {
    /**
     * Prevents system sleep during active playback.
     * Display sleep is always allowed so the screen can turn off.
     */
    fun requestPlaybackExecution(enable: Boolean): Boolean
}

sealed class ShortcutResult {
    data class Success(val id: Int, val name: String) : ShortcutResult()
    data class Conflict(val id: Int, val name: String, val errorCode: Int) : ShortcutResult()
}

interface GlobalShortcutsAdapter : AutoCloseable {
    fun registerShortcut(id: Int, name: String, modifiers: Int, keyCode: Int, action: () -> Unit): ShortcutResult
    fun unregisterShortcut(id: Int)
    fun unregisterAll()
}

internal fun shouldHideOnClose(enabled:Boolean,tray:TrayAdapter):Boolean=enabled&&tray.isReady()
