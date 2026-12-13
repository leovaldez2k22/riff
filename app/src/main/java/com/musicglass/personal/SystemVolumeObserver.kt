package com.musicglass.personal

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Single process-wide [ContentObserver] for `AudioManager.STREAM_MUSIC` volume changes.
 *
 * `Settings.System.CONTENT_URI` with `notifyForDescendants = true` fires for every system setting write
 * (including auto-brightness adjustments). Sharing one observer and filtering to actual `STREAM_MUSIC` changes
 * eliminates 3× redundant Binder / `AudioManager.getStreamVolume` calls across `AudioOutputControls`,
 * `RouteWatch`, and `WifiSyncLink`.
 */
internal object SystemVolumeObserver {
    private val lock = Any()
    private val listeners = CopyOnWriteArraySet<(Int) -> Unit>()
    private var appContext: Context? = null
    private var observer: ContentObserver? = null
    @Volatile private var lastLevel: Int = -1

    fun watch(context: Context, onChanged: (Int) -> Unit): () -> Unit {
        val app = context.applicationContext
        synchronized(lock) {
            listeners += onChanged
            if (observer == null) {
                val audio = app.getSystemService(AudioManager::class.java)
                lastLevel = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: -1
                val created = object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        val level = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: return
                        if (level == lastLevel) return
                        lastLevel = level
                        listeners.forEach { it(level) }
                    }
                }
                runCatching { app.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, created) }
                appContext = app
                observer = created
            }
        }
        return {
            synchronized(lock) {
                listeners -= onChanged
                if (listeners.isEmpty()) {
                    observer?.let { obs -> runCatching { appContext?.contentResolver?.unregisterContentObserver(obs) } }
                    observer = null
                    appContext = null
                    lastLevel = -1
                }
            }
        }
    }

    /** Test helper: whether the shared ContentObserver is currently registered with Android. */
    internal val isRegistered: Boolean get() = synchronized(lock) { observer != null }
}
