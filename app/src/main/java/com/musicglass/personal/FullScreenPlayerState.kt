package com.musicglass.personal

/**
 * Pure state and rules for the shared full-screen video player (Podcasts and Radio, review 3.1, 4.2, 4.3).
 */

internal enum class VideoQuality(val key: String, val maxHeight: Int, val maxWidth: Int, val labelRes: Int) {
    Auto("auto", 1080, 1920, R.string.fs_quality_auto),
    P2160("2160", 2160, 3840, R.string.fs_quality_2160p),
    P1440("1440", 1440, 2560, R.string.fs_quality_1440p),
    P1080("1080", 1080, 1920, R.string.fs_quality_1080p),
    P720("720", 720, 1280, R.string.fs_quality_720p),
    P480("480", 480, 854, R.string.fs_quality_480p),
    P360("360", 360, 640, R.string.fs_quality_360p),
    P240("240", 240, 426, R.string.fs_quality_240p),
    P144("144", 144, 256, R.string.fs_quality_144p),
}

/** All video qualities are available on both Wi-Fi and mobile data (no hardcoded 480p cellular cap). */
/** Listen's podcasts and stations stop at 1080p; Watch ([sharper]) goes on. */
internal fun allowedQualities(metered: Boolean, sharper: Boolean = false): List<VideoQuality> = VideoQuality.entries.filter { sharper || it.maxHeight <= 1080 }

/** Effective (width, height) passed to ExoPlayer track selection with no cellular resolution cap. */
internal fun effectiveVideoSize(choice: VideoQuality, metered: Boolean): Pair<Int, Int> =
    choice.maxWidth to choice.maxHeight

/** Decision 53: Radio stations intentionally play 30 s behind the live edge. */
internal const val LIVE_TARGET_OFFSET_MS = 30_000L
/** "Behind live" means more than 30 s beyond the intentional 30 s station offset. */
internal const val GO_LIVE_THRESHOLD_MS = 30_000L

internal fun extraBehindLiveMs(liveOffsetMs: Long): Long = (liveOffsetMs - LIVE_TARGET_OFFSET_MS).coerceAtLeast(0L)
internal fun shouldShowGoLive(liveOffsetMs: Long): Boolean = extraBehindLiveMs(liveOffsetMs) > GO_LIVE_THRESHOLD_MS
internal fun formatBehindLive(liveOffsetMs: Long): String = string(R.string.fs_behind_live, episodeClock(extraBehindLiveMs(liveOffsetMs)))

/** Clamps a Radio DVR scrub/seek target to the station's retained window [0, windowMs]. */
internal fun clampLiveSeekMs(targetMs: Long, windowMs: Long): Long = targetMs.coerceIn(0L, windowMs.coerceAtLeast(0L))

internal const val FS_HIDE_DELAY_MS = 3_000L
/** How long the controls stay by themselves; Watch has a setting for it, and null leaves them until they are tapped away. */
internal val LocalControlsStay = androidx.compose.runtime.staticCompositionLocalOf<Long?> { FS_HIDE_DELAY_MS }
/** Rises when something other than a finger wants the controls: the arrows of a remote control. */
internal val LocalControlsAsked = androidx.compose.runtime.compositionLocalOf { 0 }
/** How soon after a tap a second one at the same side makes the two a skip. */
internal const val FS_DOUBLE_TAP_MS = 300L
internal const val FS_DOUBLE_TAP_CHAIN_MS = 1_100L
internal const val FS_UNLOCK_HOLD_MS = 600L
internal const val FS_BACK_SECONDS = 15
internal const val FS_FORWARD_SECONDS = 30

internal val FS_SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
internal val FS_SLEEP_PRESETS = listOf(0, 15, 30, 45, 60)

/** Accumulates repeated left (−15 s) or right (+30 s) double-taps within [FS_DOUBLE_TAP_CHAIN_MS]. */
internal class DoubleTapAccumulator(private val back: Int = FS_BACK_SECONDS, private val ahead: Int = FS_FORWARD_SECONDS) {
    var totalSeconds: Int = 0
        private set
    private var lastForward: Boolean? = null
    private var lastAtMs: Long = 0L

    fun tap(forward: Boolean, nowMs: Long): Int {
        val step = if (forward) ahead else -back
        totalSeconds = if (lastForward == forward && nowMs - lastAtMs <= FS_DOUBLE_TAP_CHAIN_MS) {
            totalSeconds + step
        } else {
            step
        }
        lastForward = forward
        lastAtMs = nowMs
        return totalSeconds
    }

    fun clear() {
        totalSeconds = 0
        lastForward = null
        lastAtMs = 0L
    }
}
