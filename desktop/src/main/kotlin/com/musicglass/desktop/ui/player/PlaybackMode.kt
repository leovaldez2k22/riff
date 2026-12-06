package com.musicglass.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key

/**
 * 0.50.0 Phase 7.3 (T7.3), ported from `app/src/main/java/com/musicglass/personal/PlaybackMode.kt`,
 * `FullScreenPlayerState.kt` and `EpisodeDetails.kt` (the visual quality cap).
 *
 * On desktop the player is the same window: there is no ExoPlayer to reconfigure, so the mode is a controller the
 * Theater, the Radio Room and the episode player share, and the video decoder is flushed through [onFlush] the moment a
 * quality changes. The phone's rules are kept exactly, because they are the tested part: Listen/Watch/Sound only,
 * 1080p default with the same seven choices, and the 30 s live-edge threshold.
 */

/** Whether what plays is listened to, watched, or has no picture worth watching (a cover with sound). */
internal enum class PlaybackMode { Listen, Watch, SoundOnly }

/** Only live streams and what is not music can have a picture. */
internal fun takesPicture(live: Boolean, music: Boolean) = live || !music

/** A station or episode on a metered connection starts in Listen even when Watch was chosen last time. */
internal fun startsWatching(chosen: Boolean, metered: Boolean) = chosen && !metered

/**
 * The visual quality cap, the phone's `VideoQuality`. `Auto` lets the decoder pick; everything else caps the height.
 * 1080p is the default, as on mobile.
 */
internal enum class VideoQuality(val key: String, val label: String, val maxHeight: Int, val maxWidth: Int) {
    Auto("auto", "Auto", 1080, 1920),
    P1080("1080", "1080p", 1080, 1920),
    P720("720", "720p", 720, 1280),
    P480("480", "480p", 480, 854),
    P360("360", "360p", 360, 640),
    P240("240", "240p", 240, 426),
    P144("144", "144p", 144, 256);

    companion object {
        /** The stored value may be a label ("1080p") or a key ("1080"); either finds the choice. */
        fun of(key: String?): VideoQuality = entries.firstOrNull { it.key == key || it.label.equals(key, ignoreCase = true) }
            ?: DEFAULT_VIDEO_QUALITY
    }
}

internal val DEFAULT_VIDEO_QUALITY = VideoQuality.P1080
internal const val DEFAULT_VIDEO_QUALITY_KEY = "1080p"

/** The choice stored in `settings.json`: the label the Settings page shows ("1080p"), or its short key ("1080"). */
internal fun checkedVideoQuality(value: String?): String {
    val text = value?.trim()?.lowercase() ?: return DEFAULT_VIDEO_QUALITY_KEY
    return VideoQuality.entries.firstOrNull { it.label.lowercase() == text || it.key == text }?.label ?: DEFAULT_VIDEO_QUALITY_KEY
}

/** All video qualities on every network: desktop has no cellular cap. */
internal fun allowedQualities(): List<VideoQuality> = VideoQuality.entries

/** Effective (width, height) a decoder is capped to. */
internal fun effectiveVideoSize(choice: VideoQuality): Pair<Int, Int> = choice.maxWidth to choice.maxHeight

internal enum class QualitySwitchAction { None, FlushSeek, ReloadStream }

/**
 * What a manual quality change must do immediately so old-resolution frames are not shown: flush the decoder and seek
 * in place for an HLS stream, reload the stream for a progressive one. [wanted] is whether a picture is shown at all;
 * nothing is flushed for a listener.
 */
internal fun qualitySwitchAction(wanted: Boolean, able: Boolean, has: Boolean, qualityChanged: Boolean, hls: Boolean): QualitySwitchAction = when {
    !qualityChanged || !wanted || !able || !has -> QualitySwitchAction.None
    hls -> QualitySwitchAction.FlushSeek
    else -> QualitySwitchAction.ReloadStream
}

/**
 * The shared Listen/Watch/Sound only choice plus the quality cap and captions. [onFlush] is the decoder's buffer-flush
 * hook: it runs exactly when a visible picture's quality changed, never while listening.
 */
internal class PlaybackModeController(
    initial: PlaybackMode = PlaybackMode.Listen,
    quality: VideoQuality = DEFAULT_VIDEO_QUALITY,
    captions: Boolean = false,
    private val onFlush: () -> Unit = {},
) {
    var mode by mutableStateOf(initial); private set
    var quality by mutableStateOf(quality); private set
    var captions by mutableStateOf(captions); private set
    /** Rises when a picture was asked for and could not be had; Listen goes on. */
    var failures by mutableStateOf(0); private set

    val watch: Boolean get() = mode == PlaybackMode.Watch
    val soundOnly: Boolean get() = mode == PlaybackMode.SoundOnly

    fun listen() { mode = PlaybackMode.Listen }
    fun watchPicture() { if (mode != PlaybackMode.SoundOnly) mode = PlaybackMode.Watch }
    /** An episode whose frames do not vary: Watch is not offered, and the player says "Sound only". */
    fun markSoundOnly() { mode = PlaybackMode.SoundOnly }
    fun failed() { mode = PlaybackMode.Listen; failures++ }
    fun toggleCaptions() { captions = !captions }

    /** A new item: the last choice for its kind, and never Watch for a still film. */
    fun start(chosenWatch: Boolean, metered: Boolean, still: Boolean) {
        mode = when {
            still -> PlaybackMode.SoundOnly
            !takesPictureFor(chosenWatch, metered) -> PlaybackMode.Listen
            else -> PlaybackMode.Watch
        }
    }

    /**
     * Chooses a new cap. Returns the immediate flush action and, when a visible picture changed quality, runs
     * [onFlush] once, so no old-resolution frame survives the switch.
     */
    fun setQuality(next: VideoQuality, able: Boolean = true, has: Boolean = true, hls: Boolean = false): QualitySwitchAction {
        if (next == quality) return QualitySwitchAction.None
        quality = next
        val action = qualitySwitchAction(watch, able, has, true, hls)
        if (action != QualitySwitchAction.None) onFlush()
        return action
    }
}

private fun takesPictureFor(chosenWatch: Boolean, metered: Boolean) = chosenWatch && !metered

/** What a key does in the Theater. */
internal enum class TheaterAction {
    ToggleControls, PlayPause, SeekBack, SeekForward, Exit, ToggleFill, ToggleCaptions, ToggleSoundOnly, NextSpeed, SleepTimer, VolumeUp, VolumeDown,
}

/**
 * The Theater's keyboard map, as the phone's gestures are: `Space` plays or pauses, `Left`/`Right` go back 15 s and on
 * 30 s, `Escape` leaves, `F` fills, `C` toggles captions, `M` goes sound only, `T` is the sleep timer, and the up/down
 * arrows move the volume. Null for every other key, so typing elsewhere is never stolen.
 */
internal fun theaterAction(key: Key): TheaterAction? = when (key) {
    Key.Spacebar, Key.Enter -> TheaterAction.PlayPause
    Key.DirectionLeft -> TheaterAction.SeekBack
    Key.DirectionRight -> TheaterAction.SeekForward
    Key.Escape -> TheaterAction.Exit
    Key.F -> TheaterAction.ToggleFill
    Key.C -> TheaterAction.ToggleCaptions
    Key.M -> TheaterAction.ToggleSoundOnly
    Key.T -> TheaterAction.SleepTimer
    Key.DirectionUp -> TheaterAction.VolumeUp
    Key.DirectionDown -> TheaterAction.VolumeDown
    Key.MoveHome -> TheaterAction.ToggleControls
    else -> null
}

/** The phone's constants, shared by the Theater and its tests. */
internal const val FS_HIDE_DELAY_MS = 3_000L
internal const val FS_SINGLE_TAP_DELAY_MS = 250L
internal const val FS_DOUBLE_TAP_CHAIN_MS = 750L
internal const val FS_BACK_SECONDS = 15
internal const val FS_FORWARD_SECONDS = 30
internal val FS_SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
internal val FS_SLEEP_PRESETS = listOf(0, 15, 30, 45, 60)

/**
 * The Theater's 3 s auto-hide. Controls show on any interaction, and hide three seconds later only while something
 * plays and nothing holds them: pausing, scrubbing, a pinned panel, or a locked screen keeps them up. [nowMs] is
 * monotonic test time, so the machine is deterministic and headless.
 */
internal class ControlsAutoHide(private val delayMs: Long = FS_HIDE_DELAY_MS) {
    var visible by mutableStateOf(true); private set
    private var shownAt = 0L

    /** A pointer or key touched the page: show the controls and restart the three seconds. */
    fun interaction(nowMs: Long) { visible = true; shownAt = nowMs }
    fun toggle(nowMs: Long) { if (visible) visible = false else { visible = true; shownAt = nowMs } }
    fun hide() { visible = false }

    /**
     * Advances the clock. The controls hide at exactly [delayMs] after the last interaction, or as soon as something
     * starts holding them (a seek) they stay. Called from a LaunchedEffect on every tick; a no-op when already hidden.
     */
    fun update(nowMs: Long, playing: Boolean, scrubbing: Boolean = false, panelOpen: Boolean = false, locked: Boolean = false) {
        val held = scrubbing || panelOpen || locked || !playing
        if (held) { visible = true; shownAt = nowMs; return }
        if (visible && nowMs - shownAt >= delayMs) visible = false
    }
}

/** Accumulates repeated left (−15 s) or right (+30 s) double-clicks into one growing skip, as the phone does. */
internal class DoubleTapAccumulator {
    var totalSeconds: Int = 0
        private set
    private var lastForward: Boolean? = null
    private var lastAtMs = 0L

    fun tap(forward: Boolean, nowMs: Long): Int {
        val step = if (forward) FS_FORWARD_SECONDS else -FS_BACK_SECONDS
        totalSeconds = if (lastForward == forward && nowMs - lastAtMs <= FS_DOUBLE_TAP_CHAIN_MS) totalSeconds + step else step
        lastForward = forward
        lastAtMs = nowMs
        return totalSeconds
    }

    fun clear() { totalSeconds = 0; lastForward = null; lastAtMs = 0L }
}

/** A double-click on either outer third of the Theater: -15 s on the left, +30 s on the right. */
internal fun theaterSkipAt(x: Float, width: Float): Int = when {
    width <= 0f -> 0
    x < width / 3f -> -FS_BACK_SECONDS
    x > width * 2f / 3f -> FS_FORWARD_SECONDS
    else -> 0
}
