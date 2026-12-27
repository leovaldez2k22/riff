package com.musicglass.personal.watch

import kotlin.math.max
import kotlin.math.pow

/**
 * The intro of Riff 1.0, seen once, on the first start (owner, 26 December 2026): a film (res/raw/intro_film.mp4, made by
 * scripts/intro-film) that is cut in two along the slant of the chooser, which stands behind it. The film is only played, so it
 * asks nearly nothing of the phone; the words and the cut lie over it. Times are in seconds and are the film's own.
 */
internal object Intro {
    /** When each of the three words stands there: videos between reels of film, Shorts on their tower, a live lens. */
    val WHEN = listOf(2.77f to 4.17f, 4.65f to 6.17f, 6.77f to 8.05f)
    const val WORD_GOES = .24f
    /** The hall opens, and what the name is. */
    const val BURST = 11.2f; const val NAMED = BURST + .42f
    /** A blade of light runs along the slant; Skip leads here. */
    const val CUT = 15f
    /** The film comes apart. It still runs in both halves as they crack open, and stands still once they fly. */
    const val PART = CUT + .22f; const val STANDS = PART + .28f
    /** The halves are gone and the chooser can be used. */
    const val LANDED = PART + .95f
    /** The names and the box are there too. */
    const val DONE = LANDED + .4f
    /** The film as it was made. */
    const val WIDE = 864; const val HIGH = 1920

    fun clamp(v: Float) = v.coerceIn(0f, 1f)
    fun seg(t: Float, a: Float, b: Float) = clamp((t - a) / (b - a))
    fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
    fun smooth(k: Float) = k * k * (3 - 2 * k)
    fun out(k: Float) = 1 - (1 - k).pow(3)

    /** How far each half of the film has gone from the middle, in halves of the screen's width: first a crack, then all the way. */
    fun apart(t: Float, tall: Float) = if (t <= PART) 0f else .05f * out(seg(t, PART, PART + .16f)) + (.5f + 1.05f * tall) * seg(t, PART + .10f, LANDED).pow(2.3f)
    /** How far the blade has run. */
    fun blade(t: Float) = smooth(seg(t, CUT, PART))
    /** The names under the icons: they come last. */
    fun names(t: Float) = out(seg(t, LANDED - .25f, DONE))
    /** The light on the divide as the film comes apart. */
    fun flash(t: Float) = if (t < PART) 0f else .95f * (1 - seg(t, PART, DONE)).pow(2)
    /** Both icons and the divide: they come forward as they are uncovered, a little too far, and from [LANDED] on it is the open chooser. */
    fun places(t: Float, tall: Float): ChooserPlaces { val end = chooserPlaces(tall, 1f, 0f, null, 0f, 0f); val k = seg(t, PART + .05f, LANDED) - 1; val near = max(.05f, 1 + 2.4f * k * k * k + 1.4f * k * k) * .5f + .5f
        for (at in listOf(end.listen, end.watch)) at[2] *= near; return end }
}
