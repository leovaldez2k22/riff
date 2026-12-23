package com.musicglass.personal.watch

import com.musicglass.personal.R
import com.musicglass.personal.watch.MeteorShow.Companion.chance
import com.musicglass.personal.watch.MeteorShow.Companion.dab
import com.musicglass.personal.watch.MeteorShow.Companion.ease
import com.musicglass.personal.watch.MeteorShow.Companion.mix
import com.musicglass.personal.watch.MeteorShow.Companion.seg
import com.musicglass.personal.watch.MeteorShow.Companion.tail
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** What the intro says, and when, in seconds. [rise]: how far down the screen it stands. */
internal enum class IntroLine(val title: Int, val more: Int, val from: Float, val to: Float, val rise: Float) {
    Music(R.string.intro_music, R.string.intro_music_more, 1.5f, Intro.TO_SKY - .35f, .69f),
    Name(R.string.intro_name, R.string.intro_name_more, Intro.TO_SKY + .75f, Intro.TO_WATCH - .6f, .16f),
    Watch(R.string.intro_watch, R.string.intro_watch_more, Intro.TO_WATCH + 1f, Intro.TO_BOTH - .1f, .69f);

    /** From 0 to 1 as it comes, and as it goes. */
    fun came(at: Float) = Intro.out(seg(at, from, from + .55f))
    fun went(at: Float) = seg(at, to, to + .35f)
    companion object { fun at(time: Float) = entries.firstOrNull { time > it.from && time < it.to + .35f } }
}

/**
 * The approved intro (artifacts/prototypes/intro, the first mockup) as numbers: headphones of light, a meteor shower past
 * the planet, a screen of light, and the two halves of the chooser, where it ends. Times are in seconds. Meteors come first
 * and carry each picture away; the next one is already behind them.
 */
internal object Intro {
    const val TO_SKY = 4.55f; const val TO_WATCH = 8.75f; const val TO_BOTH = 12.35f
    /** The halves stand where the chooser has them, and can be chosen. */
    const val LANDED = TO_BOTH + 1.25f
    /** The names and the box are there too. */
    const val DONE = TO_BOTH + 1.6f
    private const val PI_F = PI.toFloat()

    fun out(k: Float) = 1 - (1 - k).pow(3)
    private fun spring(k: Float) = 1 - exp(-5.2f * k) * cos(7.2f * k)
    fun inSky(t: Float) = t > TO_SKY + .25f && t < TO_WATCH
    /** The names under the icons: they come last. */
    fun names(t: Float) = out(seg(t, TO_BOTH + .85f, TO_BOTH + 1.4f))

    /** Both icons and the divide on a screen [tall] times as high as wide. From [LANDED] on it is the open chooser. */
    fun places(t: Float, tall: Float): ChooserPlaces {
        val end = chooserPlaces(tall, 1f, 0f, null, 0f, 0f); if (t >= LANDED) return end
        val k = tall / 2.167f; val fit = min(1f, k); val drift = sin(t * .9f) * .025f; val away = floatArrayOf(0f, .34f * k, .6f * fit)
        if (t < TO_SKY + 1) {
            val come = spring(seg(t, .35f, 2.6f)); val go = seg(t, TO_SKY - .15f, TO_SKY + .75f)
            return ChooserPlaces(end.nx, end.ny, floatArrayOf(drift, mix(-.25f, .34f, come) * k, max(.02f, mix(.03f, .80f, come) + t * .012f) * (1 + 2.6f * go * go) * fit), away, -6f)
        }
        if (t < TO_BOTH) {
            val come = spring(seg(t, TO_WATCH - .1f, TO_WATCH + 2.1f))
            return ChooserPlaces(end.nx, end.ny, away, floatArrayOf(-drift, mix(-.1f, .34f, come) * k, max(.02f, mix(.03f, .78f, come) + (t - TO_WATCH) * .012f) * fit), 6f)
        }
        val b = out(seg(t, TO_BOTH, LANDED)); val a = end.listen; val w = end.watch
        return ChooserPlaces(end.nx, end.ny, floatArrayOf(a[0] + end.nx * 3 * (1 - b), a[1] + end.ny * 3 * (1 - b), a[2]), floatArrayOf(mix(-drift, w[0], b), mix(.34f * k, w[1], b), mix(.82f * fit, w[2], b)), mix(3.6f, 0f, b))
    }
    fun flash(t: Float) = if (t < TO_SKY) .5f * (1 - seg(t, .2f, 1.1f)) else if (t > TO_BOTH) .55f * sin(PI_F * seg(t, TO_BOTH, TO_BOTH + 1.5f)) else 0f

    /** The planet as x, y, z before the eye. */
    fun planet(t: Float, into: FloatArray) {
        val a = out(seg(t, TO_SKY, TO_SKY + 2)); val z = ease(seg(t, TO_WATCH - .9f, TO_WATCH + .6f)); val far = seg(t, TO_SKY, TO_WATCH); val deep = mix(9f, 4.6f, a) - .7f * far
        into[0] = (mix(.8f, .16f, a) - .3f * far) * deep / 1.9f; into[1] = (mix(-2f, -.46f, a) - 1.5f * z) * deep / 1.9f; into[2] = deep
    }
    fun skyTime(t: Float) = (t - TO_SKY) * 1.15f + 1.4f
    fun aurora(t: Float) = seg(t, TO_SKY, TO_SKY + .9f)

    private class Lane(val angle: Float, val delay: Float, val color: Int)
    private val lanes = listOf(.1f, .02f, .17f, .06f, .2f, 0f, .13f, .04f, .16f, .09f).mapIndexed { i, d -> Lane(.5f + i * .128f, d * 1.1f, i * 7 % 10) }
    private val waves = floatArrayOf(TO_SKY - .62f, TO_WATCH - .62f)
    // All meteors come from one far point up on the left and grow towards the viewer.
    private fun x(angle: Float, r: Float) = 20 + cos(angle) * r
    private fun y(angle: Float, r: Float) = -160 + sin(angle) * r
    private fun far(u: Float) = 60 + 1100 * max(0f, u).pow(1.8f)

    /** The meteors of the moment [t], on a screen 360 wide. [few] on a phone with light effects. */
    fun lights(l: MeteorLights, t: Float, few: Boolean) {
        val from = TO_SKY - .6f; val to = TO_WATCH + .7f; if (t < from || t > to + .3f) return
        val now = t - from; val end = 1 - seg(t, to - .6f, to + .2f)
        for (i in 0 until if (few) 50 else 110) {
            val span = .55f + chance(i) * .45f; val phase = chance(i + 400) * span; val n = floor((now - phase) / span).toInt(); if (n < 0) continue
            val q = (now - phase - n * span) / span; val a = .2f + chance(i * 31 + n * 17) * 1.6f
            fun at(v: Float) = 30 + 1500 * max(0f, v).pow(2.1f)
            val r = at(q); val z = r / 760; val w = (.5f + chance(i + 90).pow(3) * 2.6f) * (.2f + z); val c = (i + n * 3) % 10; val al = end * seg(q, 0f, .15f); val hx = x(a, r); val hy = y(a, r); val e = at(q - .1f - chance(i + 50) * .1f)
            tail(l, hx, hy, x(a, e), y(a, e), w * 1.25f, c, al); dab(l, MeteorShow.HUES[c], hx, hy, w * 12, al); dab(l, MeteorShow.WHITE, hx, hy, w * 4.5f, al)
        }
        waves.forEachIndexed { w, at -> lanes.forEachIndexed { li, lane ->
            val u = (t - at - lane.delay) / .85f; if (u <= 0 || u >= 1.3f) return@forEachIndexed
            val r = far(u); val z = .12f + r / 620; val c = (lane.color + w * 5) % 10; val hue = MeteorShow.HUES[c]; val hx = x(lane.angle, r); val hy = y(lane.angle, r); val e = far(u - .42f); val size = 19 * z; val al = min(1f, u * 5)
            tail(l, hx, hy, x(lane.angle, e), y(lane.angle, e), size * 1.2f, c, al)
            for (k in 0 until if (few) 8 else 22) { val b = (chance(li * 40 + k + w * 9) + now * 1.3f) % 1f; val rr = mix(r, e, b * .8f); val s = (chance(li * 7 + k * 3) - .5f) * size * 3.4f * b
                dab(l, MeteorShow.HUES[if (k % 3 != 0) c else (c + 1) % 10], x(lane.angle, rr) + sin(lane.angle) * s, y(lane.angle, rr) - cos(lane.angle) * s, (3 + chance(k) * 9) * z * (1 - b * .6f), al * (1 - b)) }
            dab(l, hue, hx, hy, size * 9, al); dab(l, hue, hx, hy, size * 6, al); dab(l, MeteorShow.WHITE, hx, hy, size * 4.8f, al); dab(l, MeteorShow.WHITE, hx, hy, size * 3, al); dab(l, hue, hx, hy, size * 20, al * .4f)
        } }
        // One warm flash hides the moment the picture changes.
        for (at in floatArrayOf(TO_SKY + .25f, TO_WATCH)) { val f = max(0f, 1 - abs(t - at) / .42f); if (f <= 0) continue; val y = l.high * .54f
            dab(l, MeteorShow.HUES[9], 180f, y, 1700f, f * f * .62f); dab(l, MeteorShow.HUES[8], 180f, y, 1300f, f * f * .55f); dab(l, MeteorShow.WHITE, 180f, y, 620f, f * f * .5f) }
    }
}
