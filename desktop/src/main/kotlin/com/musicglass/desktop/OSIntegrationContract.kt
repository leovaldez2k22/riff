package com.musicglass.desktop

/**
 * Cross-platform contracts for desktop OS integrations (System Tray, Power, Shortcuts).
 */

enum class OSPlaybackStatus {
    STOPPED,
    PLAYING,
    PAUSED
}

/** R4.10: what the tray menu shows besides the transport. */
data class TrayState(
    val title: String = "", val artist: String = "", val playing: Boolean = false,
    val liked: Boolean = false, val saved: Boolean = false, val repeatOne: Boolean = false,
    val sleepLabel: String? = null,
)

interface TrayListener {
    fun onRestoreWindow()
    fun onTogglePlayPause()
    fun onNext()
    fun onPrevious()
    fun onQuit()
    /** R4.10: the menu's own actions. The default keeps older adapters compiling. */
    fun onToggleLike() {}
    fun onToggleRepeat() {}
    fun onOpenMiniPlayer() {}
    fun onSleepTimer() {}
    fun usesCustomMenu():Boolean=false
    fun onShowMenu(x:Int,y:Int) {}
}

interface TrayAdapter : AutoCloseable {
    fun initTray(title: String, listener: TrayListener)
    fun updateTooltip(tooltip: String)
    fun updatePlaybackStatus(status: OSPlaybackStatus)
    /** R4.10: the song row and the toggle labels of the tray menu. */
    fun updateTrayState(state: TrayState) {}
    /** PLAN.md Task 15.3: updates the tray icon to match the chosen desktop icon style and colour. */
    fun updateIcon(image: java.awt.Image) {}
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
