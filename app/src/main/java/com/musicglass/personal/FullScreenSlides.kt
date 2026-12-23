package com.musicglass.personal

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What one finger does over a full-screen picture at its fit size, for a player that wants more than a drag down to leave.
 * Nothing of it runs while the screen is locked, the picture is zoomed or TalkBack is on.
 */
internal interface FullScreenSlides {
    /** A finger that began at [from] has moved by [by]. True takes the slide: it neither taps nor leaves full screen. */
    fun move(from: Offset, by: Offset, area: Size): Boolean
    fun end(cancelled: Boolean)
    /** A finger that stays still for a moment; false when it is lifted. */
    fun hold(on: Boolean)
    /** Whether two fingers zoom, whether a video begins filling the screen, and whether reaching it is felt. */
    val pinches: Boolean get() = true
    val fills: Boolean get() = false
    val felt: Boolean get() = true
    /** What is shown of a slide, over the picture and under the controls. */
    @Composable fun BoxScope.Marks()
}

/** A stretch of the timeline in a colour of its own. */
internal data class BarMark(val startMs: Long, val endMs: Long, val color: androidx.compose.ui.graphics.Color)

/** Loudness past the phone's own, asked for by a screen for as long as it shows a video; 1 is none. The booster in Settings is apart. */
internal val screenGain = MutableStateFlow(1f)

/** The colour of the line, the dot and what is chosen in a full-screen player: pink in Listen, Watch brings its own. */
internal val LocalFullScreenTint = androidx.compose.runtime.staticCompositionLocalOf { RiffFullPlayer.pink }
