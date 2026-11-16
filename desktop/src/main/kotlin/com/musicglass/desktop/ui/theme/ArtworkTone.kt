package com.musicglass.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color

/**
 * Recovery R4.8 (M9): the page colour the full player fills itself with. The phone's `readableArtworkTone` was 48 % of
 * the artwork's dominant colour since the owner's 24 October decision; it moves to a new song over `artworkMs`.
 */
internal fun Color.readableTone() = Color(red * RiffImmersive.toneFactor, green * RiffImmersive.toneFactor,
    blue * RiffImmersive.toneFactor)

@Composable
internal fun rememberArtworkTone(track: SongItem): State<Color> {
    val motion = LocalMotionPolicy.current
    return animateColorAsState(track.dominantColor.readableTone(),
        GlassMotion.timed(GlassMotion.artworkMs, motion), label = "player tone")
}

/** The player's colour for the surfaces above it (the chip faces and the Play pill's text read it). */
internal val LocalPageTint = androidx.compose.runtime.compositionLocalOf { RiffColors.ink }
