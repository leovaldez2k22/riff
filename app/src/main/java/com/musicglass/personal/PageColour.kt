package com.musicglass.personal

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp

/** 0.46.0: the pages that take their colour from the cover in view. */
internal object PageColour {
    /** Second lines on a coloured page: the faintest text allowed there. */
    val dim = Color.White.copy(alpha = .86f)
    /** Round buttons and raised rows on the colour. */
    val button get() = if (BlackPages.on) Color.White.copy(alpha = .12f) else Color.Black.copy(alpha = .2f)
    /** Under a row that is picked up, over the page colour. */
    val held get() = if (BlackPages.on) Color.White.copy(alpha = .14f) else Color.Black.copy(alpha = .34f)
    /** Over a glass bar, whose words stand on whatever passes under it. */
    val bar = Color.Black.copy(alpha = .3f)
    /** Where a cover is about to be. */
    val slot = Color.White.copy(alpha = .08f)
    const val CONTRAST = 4.5
    /** The artist page: deeper, so its rows and records stand out (the prototype's own colours measure this). */
    const val DEEP = 8.4
    /** Encore: its lower half is words on the bare page. */
    const val ENCORE = 6.0
    const val EASE_MS = 500
    /** The strongest channel of the darkest page. */
    const val DARKEST = .2f
}

/**
 * [cover]'s colour as a page under white text: as bright as the rest of Riff draws it, and darker only where [PageColour.dim]
 * would not reach 4.5 to 1 (white, yellow and pale covers). A black cover gives dark grey, so buttons still stand out.
 */
internal fun pageTone(cover: Color, contrast: Double = PageColour.CONTRAST): Color {
    var tone = cover.readableArtworkTone().let { if (maxOf(it.red, it.green, it.blue) >= PageColour.DARKEST) it else lerp(it, Color.White, (PageColour.DARKEST - maxOf(it.red, it.green, it.blue)) / (1f - maxOf(it.red, it.green, it.blue))) }
    while (contrastRatio(PageColour.dim.compositeOver(tone), tone) < contrast) tone = Color(tone.red * .95f, tone.green * .95f, tone.blue * .95f)
    return tone
}

/**
 * Pages are pure black, whatever is on them (owner, 24 December 2026), while [ShellBackground.Black] is chosen. With any
 * other background they take the colour of their cover, as before. The player, posters and cards keep their colours.
 */
internal object BlackPages {
    var on by mutableStateOf(false)
    val ground: State<Color> = mutableStateOf(Color.Black)
}

/** The ground of a whole page about the cover at [url]: black, or the cover's colour. */
@Composable internal fun rememberPageGround(url: String?, contrast: Double = PageColour.CONTRAST): State<Color> =
    if (BlackPages.on) BlackPages.ground else rememberPageTone(url, contrast)

/** The page colour of the cover at [url], easing from the one before it. Read it while drawing, not while composing. */
@Composable internal fun rememberPageTone(url: String?, contrast: Double = PageColour.CONTRAST): State<Color> =
    animateColorAsState(pageTone(rememberArtworkTargetColorState(url).value, contrast), GlassMotion.timed(PageColour.EASE_MS, LocalMotionPolicy.current), label = "page colour")

/** How much black a ground in [cover]'s own colours needs under white words, with [light] more white on it. Never none. */
internal fun coverShade(cover: Color, light: Float = 0f): Color {
    var shade = .1f
    while (shade < .8f) {
        val ground = Color.White.copy(alpha = light).compositeOver(Color.Black.copy(alpha = shade).compositeOver(cover.copy(alpha = 1f)))
        if (contrastRatio(PageColour.dim.compositeOver(ground), ground) >= PageColour.CONTRAST) break
        shade += .04f
    }
    return Color.Black.copy(alpha = shade)
}
