package com.musicglass.personal

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.media3.common.MediaItem

/* The crossfade's settings, its blend modes and how far ahead the next song loads (moved from Crossfade.kt, 20 Nov). */

internal const val CROSSFADE_PREFS = "crossfade"
internal fun crossfadeSeconds(value: Int) = value.coerceIn(1, 12)
/** Automix stage 1 before the choice below: the "Smart crossfade" switch. Still read, for settings saved then. */
internal const val SMART_CROSSFADE_KEY = "smart"

/**
 * How songs blend once Crossfade is on (plan, Feature 20: Settings → Sound → Crossfade / Smart / Automix (beta)).
 * Smart is stage 1, from each song's own end and start; Automix adds stage 2, the blend lined up on the beat.
 */
internal enum class BlendMode(val wire: String) { Crossfade("crossfade"), Smart("smart"), Automix("automix") }
internal const val BLEND_MODE_KEY = "mode"

/** The stored choice; before it existed the "Smart crossfade" switch was the choice between the first two. */
internal fun blendMode(wire: String?, smart: Boolean): BlendMode =
    BlendMode.entries.firstOrNull { it.wire == wire } ?: if (smart) BlendMode.Smart else BlendMode.Crossfade
internal fun blendMode(prefs: SharedPreferences): BlendMode = blendMode(prefs.getString(BLEND_MODE_KEY, null), prefs.getBoolean(SMART_CROSSFADE_KEY, false))

/** Interpret a stored choice without changing it, so returning to Plus restores Automix. */
internal fun effectiveBlendMode(stored: BlendMode): BlendMode =
    if (stored in Edition.blendModes) stored else BlendMode.Smart
internal fun effectiveBlendMode(prefs: SharedPreferences): BlendMode = effectiveBlendMode(blendMode(prefs))

internal fun crossfadeSkipsItem(item:MediaItem):Boolean {
    val extras=item.mediaMetadata.extras
    // Audio items also carry videoUri=null. Presence of the key does not mean there is a video.
    return extras?.getBoolean("live")==true || extras?.getBoolean("video")==true ||
        !extras?.getString("videoUri").isNullOrBlank() || extras?.getBoolean("music",true)==false ||
        !(item.mediaId.startsWith("yt:") || item.mediaId.startsWith("local:"))
}

/** Settings → Audio → Crossfade. Off by default. */
internal class CrossfadeSettings(private val context: Context) {
    companion object {
        @Volatile private var instance:CrossfadeSettings?=null
        fun get(context:Context)=instance?:synchronized(this) {instance?:CrossfadeSettings(context.applicationContext).also {instance=it}}
    }
    private val prefs = context.applicationContext.getSharedPreferences(CROSSFADE_PREFS, Context.MODE_PRIVATE)
    var enabled by mutableStateOf(prefs.getBoolean("enabled", false)); private set
    var seconds by mutableIntStateOf(crossfadeSeconds(prefs.getInt("seconds", 6))); private set
    fun updateEnabled(value: Boolean) { enabled = value; prefs.edit { putBoolean("enabled", value) }; AnalysisAhead.schedule(context) }
    fun updateSeconds(value: Int) { seconds = crossfadeSeconds(value); prefs.edit { putInt("seconds", seconds) } }
    private var storedMode by mutableStateOf(blendMode(prefs))
    val mode: BlendMode get() = effectiveBlendMode(storedMode)
    fun updateMode(value: BlendMode) { storedMode = value; prefs.edit { putString(BLEND_MODE_KEY, value.wire) }; AnalysisAhead.schedule(context) }
    /** Automix plan 2.7: downloads analysed while the phone is idle; on by default (owner, section 9 Q4). */
    var analyseAhead by mutableStateOf(prefs.getBoolean(ANALYSIS_AHEAD_KEY, true)); private set
    fun updateAnalyseAhead(value: Boolean) { analyseAhead = value; prefs.edit { putBoolean(ANALYSIS_AHEAD_KEY, value) }; AnalysisAhead.schedule(context) }
    /** Reads the stored values again, after an import wrote them. */
    fun reload() {
        enabled = prefs.getBoolean("enabled", false); seconds = crossfadeSeconds(prefs.getInt("seconds", 6)); storedMode = blendMode(prefs)
        analyseAhead = prefs.getBoolean(ANALYSIS_AHEAD_KEY, true); AnalysisAhead.schedule(context)
    }
}

/** 4.6.1 (D12): with crossfade off, enough of the next song to open its stream and read its header before it is due. */
internal const val NEXT_SONG_PRELOAD_US = 4_000_000L
private const val CROSSFADE_PRELOAD_US = 12_000_000L
/**
 * Automix plan 2.1 (owner, section 9 Q2): in Smart and Automix on free data, 30 s, so the next song's head can be
 * read from what the player has cached of it before it has ever played.
 */
internal const val SMART_PRELOAD_US = 30_000_000L

/**
 * How much of the next song the player loads ahead, in microseconds; 0 is Media3's default (nothing ahead).
 * Crossfade needs 12 s as before; Smart and Automix 30 s on free data on a phone not short of RAM ([SMART_PRELOAD_US]). Without it a small 4 s start, so a song change does not wait for a connection,
 * but none on paid data (Data Saver or a metered network) and none on a low-RAM phone. D8 (13 Nov): playback holds
 * 65-67 MB of native heap; 4 s of a 160 kbit/s stream is about 80 kB, read through the same cache as the song itself.
 */
internal fun nextSongPreloadUs(crossfade: Boolean, dataSaver: Boolean, metered: Boolean, lowRam: Boolean, smart: Boolean = false): Long = when {
    crossfade && smart && !dataSaver && !metered && !lowRam -> SMART_PRELOAD_US
    crossfade -> CROSSFADE_PRELOAD_US
    dataSaver || metered || lowRam -> 0L
    else -> NEXT_SONG_PRELOAD_US
}
