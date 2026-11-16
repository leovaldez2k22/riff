package com.musicglass.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Recovery R4.8 (vision 3.1, 3.4): the full player's own numbers. Nine parts of the width are the artwork, seven the
 * controls; the artwork fades into the colour over 30 % of its width, and the layout stacks as on the phone when the
 * window is narrower than [stackBelowAspect] (about 1000 x 800).
 */
internal object RiffImmersive {
    const val leftParts = 9f
    const val rightParts = 7f
    /** The horizontal fade's share of the artwork's width, smoothstepped. */
    const val sideFade = .30f
    /** Below this width / height the player stacks: artwork on top, controls below. */
    const val stackBelowAspect = 1.25f
    val closeSize = 40.dp
    val sidePad = 48.dp
    val columnGap = 20.dp
    val groupGap = 18.dp
    val titleSize = 20.sp
    val artistSize = 17.sp
    val lyricSize = 17.sp
    val circle = 44.dp
    val playCircle = 64.dp
    val transportIcon = 36.dp
    val transportGlyph = 24.dp
    val visualizerHeight = 40.dp
    val stackArtwork = 280.dp
    val pillHeight = 36.dp
    const val lyricAlpha = .72f
    /** The phone's readable tone: 48 % of the artwork's colour. */
    const val toneFactor = .48f
    /** The right column rises this far, in order, while the player opens (M23). */
    val riseDistance = 12.dp
}
