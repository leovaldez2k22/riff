package com.musicglass.personal

import android.content.Context
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.media3.common.DeviceInfo
import androidx.media3.common.Player
import kotlin.math.abs

/**
 * Feature 6 (owner, Q6): two switches, both on by default. Resume after Bluetooth reconnects: when a Bluetooth
 * output going away paused playback, the same output coming back within [BT_RESUME_WINDOW_MS] plays again. Pause on
 * mute: playing music pauses when the media volume reaches zero, and turning it up again plays it (owner, 10 November
 * 2026: always, with no time limit), unless the music was started or a call came in since.
 *
 * Needs no permission: outputs are told apart by what AudioManager reports (its address is anonymised on recent
 * Android, but stays the same for one device), so BLUETOOTH_CONNECT is not asked for.
 */
internal const val BT_RESUME_KEY = "bluetooth_resume"
internal const val MUTE_PAUSE_KEY = "pause_on_mute"
internal const val DEFAULT_BT_RESUME = true
internal const val DEFAULT_PAUSE_ON_MUTE = true
/** Videos of Watch have answers of their own, among Watch's settings: they play on at volume 0 unless that is asked for (owner, 26 December 2026). */
internal const val WATCH_PREFS = "watch"
internal const val WATCH_MUTE_KEY = "mute_pauses"
internal const val WATCH_BT_KEY = "bluetooth_goes_on"
internal const val DEFAULT_WATCH_MUTE = false
internal const val BT_RESUME_WINDOW_MS = 10 * 60_000L
/** How far apart Android's "becoming noisy" pause and the output's removal may arrive and still be one event. */
internal const val BT_PAIR_MS = 3_000L
/** The wait after the output is back, so Android has moved media to it before sound starts. */
private const val BT_SETTLE_MS = 1_500L

/**
 * The resume decision, apart from Android. A pause is "armed" only when a Bluetooth output went away and the player
 * paused for becoming noisy at about the same time. Anything else that changes play or pause, a call, an account
 * switch or a new queue disarms it. Only the same output, back in time and outside a call, resumes, once.
 */
internal class RouteResume(private val windowMs: Long = BT_RESUME_WINDOW_MS) {
    private var gone: Pair<String, Long>? = null
    private var noisyAt: Long? = null
    private var armed: Pair<String, Long>? = null
    val waiting get() = armed != null

    fun routeGone(key: String, now: Long) { gone = key to now; pair() }
    fun noisyPause(now: Long) { noisyAt = now; pair() }
    private fun pair() {
        val g = gone ?: return; val n = noisyAt ?: return
        if (abs(g.second - n) <= BT_PAIR_MS) { armed = g.first to maxOf(g.second, n); gone = null; noisyAt = null }
        else if (g.second < n) gone = null else noisyAt = null
    }
    fun cancel() { armed = null; gone = null; noisyAt = null }

    /** Whether [key] coming back now should resume. Another output leaves the wait in place; a late one ends it. */
    fun routeBack(key: String, now: Long, inCall: Boolean): Boolean {
        val a = armed ?: return false
        if (now - a.second > windowMs || inCall) { cancel(); return false }
        if (a.first != key) return false
        cancel(); return true
    }
}

/**
 * The volume was just turned down to nothing ([previous] above 0, [volume] 0). The watcher hears every system setting,
 * so a change elsewhere (the screen dimming) while music already plays muted must not pause it (13 Nov, phone check).
 */
internal fun shouldPauseOnMute(enabled: Boolean, playing: Boolean, local: Boolean, volume: Int, previous: Int) =
    enabled && playing && local && volume <= 0 && previous > 0
/** Only music the mute paused comes back, on this phone, and only while it is still paused. */
internal fun shouldResumeOnUnmute(enabled: Boolean, mutePaused: Boolean, playWhenReady: Boolean, local: Boolean, volume: Int) =
    enabled && mutePaused && !playWhenReady && local && volume > 0

private val BLUETOOTH_OUTPUTS = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER)

/** Bluetooth outputs music plays through (not the call profile). */
private val BLUETOOTH_MEDIA = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_HEARING_AID)
internal fun bluetoothMedia(outputTypes: Collection<Int>) = outputTypes.any { it in BLUETOOTH_MEDIA }

/**
 * Automix 3.4 (owner, 22 Nov): whether music plays over Bluetooth now. Android 13 and later say where media goes;
 * on Android 12 a connected Bluetooth media output is where it goes.
 */
internal fun mediaOnBluetooth(context: Context): Boolean = runCatching {
    val audio = context.getSystemService(AudioManager::class.java) ?: return false
    val types = if (android.os.Build.VERSION.SDK_INT >= 33)
        audio.getAudioDevicesForAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).build()).map { it.type }
    else audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
    bluetoothMedia(types)
}.getOrDefault(false)

/** One Bluetooth output, the same across its A2DP and call profiles; null for anything else. */
internal fun bluetoothRouteKey(type: Int, sink: Boolean, name: String, address: String): String? =
    if (sink && type in BLUETOOTH_OUTPUTS) "$address|$name" else null

private fun AudioDeviceInfo.routeKey() = bluetoothRouteKey(type, isSink, productName?.toString().orEmpty(), address.orEmpty())

private fun inCall(mode: Int) = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION ||
    mode == AudioManager.MODE_RINGTONE || mode == AudioManager.MODE_CALL_SCREENING

/** The Android side: listens only while the service runs; [release] stops every callback. */
internal class RouteWatch(context: Context, private val player: Player, private val events: PlaybackEventLog,
    private val isLocal: () -> Boolean = { player.deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_LOCAL }) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(AUDIO_BOOST_PREFS, Context.MODE_PRIVATE)
    private val watchPrefs = app.getSharedPreferences(WATCH_PREFS, Context.MODE_PRIVATE)
    /** What plays now decides whose settings count: Listen's, or Watch's for its videos. */
    private val watching get() = PlaybackModes.watches(player.currentMediaItem)
    private val pausesOnMute get() = if (watching) watchPrefs.getBoolean(WATCH_MUTE_KEY, DEFAULT_WATCH_MUTE) else prefs.getBoolean(MUTE_PAUSE_KEY, DEFAULT_PAUSE_ON_MUTE)
    private val resumesOnBluetooth get() = if (watching) watchPrefs.getBoolean(WATCH_BT_KEY, DEFAULT_BT_RESUME) else prefs.getBoolean(BT_RESUME_KEY, DEFAULT_BT_RESUME)
    private val audioManager = app.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val resume = RouteResume()
    /** The mute paused the music; cleared when it plays again for any reason, a call, or [cancel]. */
    private var mutePaused = false
    /** Whether that was a video of Watch, or what Bluetooth going away stopped: the other side's music never starts in its place. */
    private var stoppedWatching = false
    /** The music volume when the watcher last looked, so only a change to 0 counts as muting. */
    private var lastLevel = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    private val settle = Runnable {
        if (player.playbackState != Player.STATE_IDLE && player.mediaItemCount > 0 && !player.playWhenReady && watching == stoppedWatching) {
            events.append("bluetooth_resume"); player.play()
        }
    }
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            if (!resumesOnBluetooth) return
            removed.firstNotNullOfOrNull { it.routeKey() }?.let { resume.routeGone(it, SystemClock.elapsedRealtime()) }
        }
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (!resume.waiting || !resumesOnBluetooth) return
            val now = SystemClock.elapsedRealtime(); val call = inCall(audioManager.mode)
            if (added.mapNotNull { it.routeKey() }.distinct().any { resume.routeBack(it, now, call) }) {
                handler.removeCallbacks(settle); handler.postDelayed(settle, BT_SETTLE_MS)
            }
        }
    }
    // Android 11 has no mode listener (API 31): a call there is still caught when a route comes back (inCall above).
    private val modes: Any? = if (android.os.Build.VERSION.SDK_INT >= 31) modeListener { mode -> if (inCall(mode)) cancel() } else null
    private val stopVolume: () -> Unit = SystemVolumeObserver.watch(app) { level ->
        val local = isLocal()
        val enabled = pausesOnMute
        val previous = lastLevel; lastLevel = level
        if (mutePaused && level > 0) {
            val back = shouldResumeOnUnmute(enabled, true, player.playWhenReady, local, level) &&
                player.playbackState != Player.STATE_IDLE && player.mediaItemCount > 0 && watching == stoppedWatching
            mutePaused = false
            if (back) { events.append("unmute_resume"); player.play() }
        } else if (shouldPauseOnMute(enabled, player.isPlaying, local, level, previous)) {
            events.append("mute_pause"); stoppedWatching = watching; player.pause(); mutePaused = true
        }
    }

    init {
        audioManager.registerAudioDeviceCallback(devices, handler)
        if (android.os.Build.VERSION.SDK_INT >= 31) audioManager.addOnModeChangedListener(app.mainExecutor, modes as AudioManager.OnModeChangedListener)
    }

    /** From the player's listener: a pause for becoming noisy may be resumed; any other change ends the wait. */
    fun playWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) {
            if (resumesOnBluetooth) { stoppedWatching = watching; resume.noisyPause(SystemClock.elapsedRealtime()) }
        } else { resume.cancel(); handler.removeCallbacks(settle) }
        // The mute's own pause arrives here too; only playing again (by anyone) ends the wait for the volume.
        if (playWhenReady) mutePaused = false
    }
    fun cancel() { resume.cancel(); handler.removeCallbacks(settle); mutePaused = false }

    fun release() {
        cancel()
        runCatching { audioManager.unregisterAudioDeviceCallback(devices) }
        if (android.os.Build.VERSION.SDK_INT >= 31) runCatching { audioManager.removeOnModeChangedListener(modes as AudioManager.OnModeChangedListener) }
        runCatching { stopVolume() }
    }
}

/** The audio mode listener, built only on Android 12+ so Android 11 never loads its interface. */
@androidx.annotation.RequiresApi(31)
internal fun modeListener(changed: (Int) -> Unit): AudioManager.OnModeChangedListener = AudioManager.OnModeChangedListener { changed(it) }
