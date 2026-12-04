package com.musicglass.personal

import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/** 0.46.0: the pages that take their colour from the cover in view. */
internal object PageColour {
    /** Second lines on a coloured page: the faintest text allowed there. */
    val dim = Color.White.copy(alpha = .86f)
    /** Round buttons and raised rows on the colour. */
    val button = Color.Black.copy(alpha = .2f)
    /** Under a row that is picked up, over the page colour. */
    val held = Color.Black.copy(alpha = .34f)
    /** Over a glass bar, whose words stand on whatever passes under it. */
    val bar = Color.Black.copy(alpha = .3f)
    const val CONTRAST = 4.5
    const val EASE_MS = 500
}

/**
 * [cover]'s colour as a page under white text: as bright as the rest of Riff draws it, and darker only where [PageColour.dim]
 * would not reach 4.5 to 1 (white, yellow and pale covers).
 */
internal fun pageTone(cover: Color): Color {
    var tone = cover.readableArtworkTone()
    while (contrastRatio(PageColour.dim.compositeOver(tone), tone) < PageColour.CONTRAST) tone = Color(tone.red * .95f, tone.green * .95f, tone.blue * .95f)
    return tone
}

/** The page colour of the cover at [url], easing from the one before it. Read it while drawing, not while composing. */
@Composable internal fun rememberPageTone(url: String?): State<Color> =
    animateColorAsState(pageTone(rememberArtworkTargetColorState(url).value), GlassMotion.timed(PageColour.EASE_MS, LocalMotionPolicy.current), label = "page colour")
