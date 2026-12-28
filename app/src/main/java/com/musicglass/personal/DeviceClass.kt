package com.musicglass.personal

import android.app.ActivityManager
import android.content.Context

/** 1.0: how much the phone draws. Automatic follows [DeviceClass]; heat and battery saver never change it (owner, 13 Nov). */
internal enum class VisualEffects(val key: String) { Automatic("automatic"), Full("full"), Light("light") }
internal fun visualEffectsFrom(key: String?): VisualEffects = VisualEffects.entries.firstOrNull { it.key == key } ?: VisualEffects.Automatic

/**
 * Whether this is a modest phone: Android calls it a low-memory one, or it has 4 GB or less. It is decided the first
 * time the app opens and kept, so the look never changes in use or between two starts.
 */
internal object DeviceClass {
    /** A 4 GB phone tells apps of about 3.6 to 3.9, for the system keeps some; a 6 GB phone tells of over 5. */
    private const val MODEST_BYTES = 4_300_000_000L
    private const val KEY = "device_modest"
    fun modest(totalBytes: Long, lowRam: Boolean): Boolean = lowRam || totalBytes in 1..MODEST_BYTES
    fun modest(context: Context): Boolean {
        val prefs = context.getSharedPreferences("device", Context.MODE_PRIVATE)
        if (prefs.contains(KEY)) return prefs.getBoolean(KEY, false)
        val manager = context.getSystemService(ActivityManager::class.java) ?: return false
        val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
        return modest(memory.totalMem, manager.isLowRamDevice).also { prefs.edit().putBoolean(KEY, it).apply() }
    }
}
