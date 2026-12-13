package com.musicglass.personal

import android.content.Context

/**
 * Preference files the window's first frames read on the main thread: MainActivity.onCreate (removeRetiredContent reads
 * music_collections before setContent), the start-up logo and RiffApp's first composition (accessibility_display,
 * music_collections' saved lists, crossfade), and the provider built for Home's prefetch (provider_session, the stream
 * settings). Android parses a whole file on its first read and the main thread waits for that; asked for here, when the
 * process starts, the files are parsed on Android's own loader threads while the activity is still being created.
 */
internal val STARTUP_PREFERENCE_FILES = listOf(
    "music_collections", "accessibility_display", "provider_session", "playback_mode",
    CROSSFADE_PREFS, DATA_SAVER_PREFS, STREAM_QUALITY_PREFS, APPEARANCE_PREFS,
)

/** Starts loading [STARTUP_PREFERENCE_FILES] off the caller's thread. Waits for nothing and changes nothing. */
internal fun warmStartupPreferences(context: Context, files: List<String> = STARTUP_PREFERENCE_FILES) {
    val app = context.applicationContext
    Thread({ for (name in files) runCatching { app.getSharedPreferences(name, Context.MODE_PRIVATE) } }, "riff-prefs-warm")
        .apply { isDaemon = true }.start()
}

// ComponentCallbacks2 levels, as numbers: the named constants below BACKGROUND are deprecated from API 34 although
// Android 11 to 13 still send them.
private const val TRIM_RUNNING_LOW = 10
private const val TRIM_RUNNING_CRITICAL = 15
private const val TRIM_BACKGROUND = 40

/**
 * Whether Android's [level] asks for the page caches back: the process has no screen and no playing service
 * (BACKGROUND and above), or the phone is short of memory while Riff runs (RUNNING_LOW, RUNNING_CRITICAL).
 * UI_HIDDEN alone keeps them, so coming back to Riff after a moment never reloads anything.
 */
internal fun trimsPageMemory(level: Int): Boolean =
    level >= TRIM_BACKGROUND || level == TRIM_RUNNING_LOW || level == TRIM_RUNNING_CRITICAL

/**
 * Gives back memory that is only a convenience: catalogue pages and searches not on show (Home, Podcasts and Radio
 * stay, see [PageMemoryCache.trim]), the player's cached backdrops and the shared small cover samples. Coil trims
 * its own picture cache. Nothing here is built if it was not built already.
 */
internal fun trimProcessMemory(level: Int) {
    if (!trimsPageMemory(level)) return
    val pages = AppContainer.existing()?.existingProvider()?.trimPageMemory() ?: 0
    trimPlayerBackdrops()
    trimArtworkSamples()
    trimArtworkMemoryCache()
    Edition.trimMemory()
    runCatching { android.database.sqlite.SQLiteDatabase.releaseMemory() }
    diagnosticLogcat("RiffMemory", "memory_trim state=$level entries=$pages")
}
