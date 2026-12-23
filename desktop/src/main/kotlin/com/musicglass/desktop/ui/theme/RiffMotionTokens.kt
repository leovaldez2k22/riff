package com.musicglass.desktop

import androidx.compose.ui.unit.dp

/**
 * Recovery R4.1: the numbers every animated moment reads, so no screen writes its own. Durations live in [GlassMotion];
 * these are the distances, fractions and delays the motion catalogue names.
 */
internal object RiffMotionTokens {
    /** How far a page's sections rise as they arrive (the phone's `RiffSettings.enterRise`). */
    val enterRise = 18.dp
    /** The white hover wash on rows and tiles, 6 %. */
    const val hoverWash = 0.06f
    /** A pressed surface's scale (phone bento squeeze). */
    const val pressScale = 0.97f
    /** Subtle interactive lift when hovering clickable controls/cards (no glow wash). */
    const val hoverLiftScale = 1.018f
    /** Dynamic route & tab scale transitions. */
    const val routeEnterScale = 0.985f
    const val routeExitScale = 1.015f
    const val deeperEnterScale = 0.96f
    const val deeperExitScale = 1.03f
    const val tabEnterScale = 0.982f
    const val tabExitScale = 0.99f
    /** An icon's resting alpha, lifted to 1 while hovered. */
    const val iconRestAlpha = 0.72f
    /** M23/M25: the full player's panels rise this far. */
    val panelRise = 12.dp
    /** M46: a menu's contents rise this far as it unfolds. */
    val menuRise = 4.dp
    /** M54: a notice travels this much of its own height. */
    const val noticeTravelFraction = 1f / 6f
    /** M2: a deeper page slides this much of the width. */
    const val pageSlideFraction = 1f / 12f
    /** How far the rail, the Back button and the player bar slide as they come and go. */
    val shellPartTravel = 40.dp
    /** The page that leaves moves only this much of that, as it is gone long before the new one lands. */
    const val pageLeaveShare = 0.4f
    /**
     * Owner, 12 December 2026 ("add more dynamic modern animations and transitions all over the app"): a rail section
     * (a kept page) arrives rising this far from a slightly smaller scale, rather than only fading in.
     */
    val keptPageRise = 22.dp
    const val keptPageEnterScale = 0.975f
    const val minimizeGpuTrimDelayMs = 250L
    /** The artist page's record shelf glides between records on a spring with this damping and stiffness. */
    const val shelfDamping = 0.78f
    const val shelfStiffness = 260f
    /** A record's songs turn over from this scale, and its title slides this far, as the shelf moves. */
    const val recordTurnScale = 0.9f
    val recordTitleSlide = 28.dp
    const val recordTitleDim = 0.6f
    const val tooltipDelayMs = 500
    /** M22: the volume pill waits this long after the pointer leaves both the icon and the pill. */
    const val volumeCloseDelayMs = 250
    /** R4.1: the living glow rechecks its band every minute. */
    const val ambientTickMs = 60_000L
    /** R4.21: typing the playback speed settles before one command is sent. */
    const val playbackDebounceMs = 120L
    const val noticeMs = 4000
    const val noticeUndoMs = 6000
    /** G18: how much of the picture is gone when it has been pulled all the way down. */
    const val pulledPictureFade = .6f
    /** M58: the placeholder shimmer sweeps every 1600 ms. */
    const val shimmerMs = 1600
}
