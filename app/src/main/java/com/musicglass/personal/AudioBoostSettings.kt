package com.musicglass.personal

import android.content.Context
import androidx.core.content.edit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal const val AUDIO_BOOST_PREFS = "audio_boost"
internal fun boostPercent(value: Int) = value.coerceIn(100, 300)
internal fun boostGain(enabled: Boolean, percent: Int) = if (enabled) boostPercent(percent) / 100f else 1f
internal const val NORMALIZE_KEY = "normalize"

/** Audio preferences shared by Settings and the playback service. Disabled by default. */
internal class AudioBoostSettings(private val context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(AUDIO_BOOST_PREFS, Context.MODE_PRIVATE)
    var enabled by mutableStateOf(prefs.getBoolean("enabled", false)); private set
    var percent by mutableIntStateOf(boostPercent(prefs.getInt("percent", 200))); private set
    /** Normalize volume. Off for new installs and after an update. */
    var normalize by mutableStateOf(prefs.getBoolean(NORMALIZE_KEY, false)); private set
    fun updateNormalize(value: Boolean) { normalize = value; prefs.edit {putBoolean(NORMALIZE_KEY, value)} }
    /** Feature 9: skip the silence at the end of songs; or, Media3's own, every silence. Both on by default. */
    var skipEndSilence by mutableStateOf(prefs.getBoolean(SKIP_END_SILENCE_KEY, false)); private set
    var skipAllSilence by mutableStateOf(prefs.getBoolean(SKIP_ALL_SILENCE_KEY, false)); private set
    fun updateSkipEndSilence(value: Boolean) { skipEndSilence = value; prefs.edit {putBoolean(SKIP_END_SILENCE_KEY, value)}; AnalysisAhead.schedule(context) }
    fun updateSkipAllSilence(value: Boolean) { skipAllSilence = value; prefs.edit {putBoolean(SKIP_ALL_SILENCE_KEY, value)} }
    /** Feature 6: resume after Bluetooth reconnects, and pause on mute. Both on by default. */
    var bluetoothResume by mutableStateOf(prefs.getBoolean(BT_RESUME_KEY, DEFAULT_BT_RESUME)); private set
    var pauseOnMute by mutableStateOf(prefs.getBoolean(MUTE_PAUSE_KEY, DEFAULT_PAUSE_ON_MUTE)); private set
    fun updateBluetoothResume(value: Boolean) { bluetoothResume = value; prefs.edit {putBoolean(BT_RESUME_KEY, value)} }
    fun updatePauseOnMute(value: Boolean) { pauseOnMute = value; prefs.edit {putBoolean(MUTE_PAUSE_KEY, value)} }
    fun updateEnabled(value: Boolean) { enabled = value; prefs.edit {putBoolean("enabled", value)} }
    fun updatePercent(value: Int) { percent = boostPercent(value); prefs.edit {putInt("percent", percent)} }
}
