package com.musicglass.personal.watch

import kotlin.math.pow
import kotlin.math.log2
import com.musicglass.personal.WATCH_SPEED_MIN
import com.musicglass.personal.WATCH_SPEED_MAX
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** How far a finger goes for the whole of brightness or volume, as a part of the screen's height. */
private const val WHOLE = .75f
/** This far below nothing, brightness is the phone's own again. */
private const val AUTO_AT = -.08f
/** Each step past 100 % takes this much of the way. */
private const val STEP_WAY = .12f
private const val STEP = .25f
internal const val LOUDEST = 2f
internal const val DIMMEST = .01f
/** A slide that was stopped at 100 % lets the next one go on for this long. */
private const val PASS_WITHIN_MS = 5_000L
/** Below this a slide has left the top again, and past this it is held back there. */
private const val DIPPED = .95f; private const val PUSHED = 1.03f
/** One slide across the screen. */
internal const val ACROSS_MS = 180_000L

/** Brightness of the picture: null is the phone's own. One slide past the bottom goes there (owner, 22 December). */
internal fun slidBrightness(from: Float, up: Float): Float? { val to = from + up / WHOLE; return if (to < AUTO_AT) null else to.coerceIn(DIMMEST, 1f) }

/**
 * Volume from 0 to 1, and past it to 2 in steps of 25 %. The first slide always stops at 100 %, wherever it began; one that
 * begins right after such a slide goes on. Lower than 100 %, or a while later, it takes two again (owner, 22 and 25 December).
 */
@Stable internal class SlidVolume {
    private var from = 0f; private var mayPass = false; private var armedMs: Long? = null; private var pushed = false
    var level by mutableStateOf(0f); private set
    fun begin(now: Float, ms: Long) { from = if (now <= 1f) now else 1f + (now - 1f) / STEP * STEP_WAY; level = now; pushed = false; mayPass = now > 1f || now >= 1f && armedMs?.let { ms - it <= PASS_WITHIN_MS } == true }
    fun move(up: Float): Float {
        val to = from + up / WHOLE; if (to < DIPPED) mayPass = false; if (to > PUSHED && !mayPass) pushed = true
        level = when { to <= 1f -> to.coerceAtLeast(0f); !mayPass -> 1f; else -> (1f + STEP * ((to - 1f) / STEP_WAY).roundToInt()).coerceAtMost(LOUDEST) }
        return level
    }
    /** True when this slide was stopped at the top, so the next one may go past it, for a few seconds. */
    fun end(ms: Long): Boolean { armedMs = ms.takeIf { level >= 1f }; return pushed && level == 1f }
    fun reset() { armedMs = null; mayPass = false; if (level > 1f) level = 1f }
}

/** Where a slide of [across] of the screen's width leads, from [fromMs]: three minutes for all of it, or the whole of a shorter video. */
internal fun slidPlace(fromMs: Long, across: Float, lengthMs: Long): Long = (fromMs + (across * minOf(ACROSS_MS, lengthMs)).roundToLong()).coerceIn(0L, (lengthMs - 500).coerceAtLeast(0L))

internal enum class Slide { Brightness, Volume, Place, More, Leave, Speed }
/** What a slide along one side does; null does nothing. */
internal val SIDES = listOf(Slide.Brightness, Slide.Volume, Slide.Speed, null)
/** Speed from [from], in steps of 0.05. */
internal fun slidSpeed(from: Float, up: Float): Float = ((from + up / WHOLE * 1.5f) * 20).roundToInt().coerceIn((WATCH_SPEED_MIN * 20).roundToInt(), (WATCH_SPEED_MAX * 20).roundToInt()) / 20f
/** The speeds Watch offers with one tap. */
internal val WATCH_SPEEDS = listOf(.25f, .5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f, 5f, 6f, 8f)
/** A speed's place on the slider, where doubling it is always the same way, so that the usual ones have room. */
internal fun speedPlace(speed: Float): Float = log2(speed)
/** The speed at [place] of the slider: in steps of 0.05 up to twice, and of a quarter after that. */
internal fun speedAt(place: Float): Float { val speed = 2f.pow(place); val steps = if (speed <= 2f) 20 else 4; return ((speed * steps).roundToInt() / steps.toFloat()).coerceIn(WATCH_SPEED_MIN, WATCH_SPEED_MAX) }

/** What a slide is for, by where it began and which way it went first. */
internal fun slideOf(x: Float, dx: Float, dy: Float, width: Float, live: Boolean, left: Slide? = Slide.Brightness, right: Slide? = Slide.Volume): Slide? = when {
    abs(dx) > abs(dy) * 1.3f -> Slide.Place.takeIf { !live }
    x < width / 3f -> left
    x > width * 2 / 3f -> right
    dy < 0 -> Slide.More
    else -> Slide.Leave
}
