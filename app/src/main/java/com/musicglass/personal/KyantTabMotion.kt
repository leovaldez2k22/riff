/*
 * Adapted from Kyant0/AndroidLiquidGlass 2.0.1, catalog files components/LiquidBottomTabs.kt, utils/DampedDragAnimation.kt
 * and utils/InteractiveHighlight.kt (https://github.com/Kyant0/AndroidLiquidGlass), licensed under the Apache License,
 * Version 2.0 (http://www.apache.org/licenses/LICENSE-2.0).
 *
 * Modified for Riff (13 November 2026): the demo's Animatables and coroutines are springs stepped once a frame (Riff's
 * LensSpring, the same physics for a unit mass), so the bar's existing frame loop drives it and it can be tested without
 * a clock; Riff's detached Search button is a fifth stop whose spacing differs from the tabs'; reduced motion holds still.
 */
package com.musicglass.personal

import androidx.compose.animation.core.EaseOut
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sign

/** One frame of Kyant's tab pill, in px from the bar's left (the caller mirrors it for right to left). */
internal data class KyantTabFrame(
    val centerX: Float, val width: Float, val height: Float,
    /** Kyant's pressProgress: 0 the resting pill, 1 popped out into clear glass. */
    val press: Float,
    /** The pill's scale, Kyant's jelly springs and its speed squash together, applied in Kyant's layerBlock. */
    val scaleX: Float, val scaleY: Float,
    /** Kyant's interactive highlight on the bar while the pill is held. */
    val glow: Float,
    /** Kyant's panelOffset: the whole bar nudged, at most [RiffLiquidTabs.panelShift], the way the pill is dragged. */
    val panelShift: Float,
)

/**
 * Kyant's bottom-tab pill. Touching the pill presses it at once (pops out 78/56 times, wobbling on its own width and
 * height springs); dragging it moves it a tab per tab width on a stiff spring, stretching with speed and nudging the
 * bar; letting go picks the nearest tab, and the pill shrinks back only once it is almost there. A tab chosen by a tap
 * (or from elsewhere) makes the pill pop, glide there and settle. A touch outside the pill moves nothing until it lifts.
 */
internal class KyantTabMotion(private val tabs: Int = 4, private val search: Boolean = true) {
    private var slot = 1f; private var barWidth = 1f; private var barHeight = 1f
    private var searchCenter = 0f; private var searchSize = 0f; private var inset = 0f; private var shiftMax = 0f
    private var reduced = false; private var placed = false
    private val count get() = if (search) tabs + 1 else tabs
    private val last get() = (count - 1).toFloat()

    private val value = LensSpring(0f); private var target = 0f
    private val press = LensSpring(0f); private var pressTarget = 0f
    private val scaleX = LensSpring(1f); private val scaleY = LensSpring(1f); private var scaleTarget = 1f
    private val velocity = LensSpring(0f); private var measured = 0f; private var previous = 0f
    private val glow = LensSpring(0f); private var glowTarget = 0f
    private val offset = LensSpring(0f)
    private var releasing = false
    private var dragging = false; private var lastX = 0f
    /** The tab the pill belongs to now; the caller selects it. */
    var selected = 0; private set
    /** True while anything still moves: the caller asks for frames only then. */
    var moving = false; private set
    val held get() = dragging

    fun layout(slotPx: Float, barWidthPx: Float, barHeightPx: Float, searchCenterPx: Float, searchSizePx: Float,
        insetPx: Float, shiftPx: Float, selectedIndex: Int, reducedMotion: Boolean) {
        slot = slotPx; barWidth = barWidthPx; barHeight = barHeightPx; searchCenter = searchCenterPx; searchSize = searchSizePx
        inset = insetPx; shiftMax = shiftPx; reduced = reducedMotion
        if (!placed) { selected = selectedIndex; target = selectedIndex.toFloat(); value.snap(target); previous = target; placed = true }
        else if (selectedIndex != selected && !dragging) select(selectedIndex)
    }

    fun stopCenter(index: Int) = if (search && index >= tabs) searchCenter else slot * (index + .5f)
    private fun stopWidth(index: Int) = if (search && index >= tabs) searchSize - 2 * inset else slot - inset
    private fun stopHeight(index: Int) = (if (search && index >= tabs) searchSize else barHeight) - 2 * inset
    private fun between(v: Float, of: (Int) -> Float): Float {
        val i = floor(v).toInt().coerceIn(0, count - 1); val j = (i + 1).coerceAtMost(count - 1)
        val f = (v - i).coerceIn(0f, 1f)
        return of(i) + (of(j) - of(i)) * f
    }
    fun centerAt(v: Float) = between(v) { stopCenter(it) }
    /** The pill's resting width where it stands now. */
    fun pillWidth() = between(value.value) { stopWidth(it) }

    /** The finger came down at [x]: on the pill, Kyant's drag starts and the pill presses at once. */
    fun down(x: Float): Boolean {
        val onPill = abs(x - centerAt(value.value)) <= pillWidth() / 2f
        if (!onPill || reduced) return false
        dragging = true; lastX = x; glowTarget = 1f; press(); moving = true
        return true
    }

    /** Moving the held pill: Kyant's dragAmount over a tab's width, by the spacing where the pill is. */
    fun move(x: Float) {
        if (!dragging) return
        val dx = x - lastX; lastX = x
        val i = floor(target).toInt().coerceIn(0, (count - 2).coerceAtLeast(0))
        val spacing = ((stopCenter(i + 1) - stopCenter(i)).takeIf { it > 1f } ?: slot).coerceAtLeast(1f)
        target = (target + dx / spacing).coerceIn(0f, last)
        offset.snap(offset.value + dx)
        moving = true
    }

    /** The held pill let go (or the gesture was taken): the nearest tab, which the caller selects. */
    fun up(): Int {
        dragging = false; glowTarget = 0f
        val index = target.roundToInt().coerceIn(0, count - 1)
        selected = index
        animateTo(index)
        return index
    }

    /** A tab chosen by a tap or from elsewhere: Kyant's animateToValue, a press, the glide, then the release. */
    fun select(index: Int) {
        selected = index
        animateTo(index)
    }

    private fun animateTo(index: Int) {
        target = index.toFloat()
        if (reduced) { value.snap(target); moving = true; return }
        press(); release()
        moving = true
    }

    private fun press() { if (reduced) return; releasing = false; pressTarget = 1f; scaleTarget = PRESSED_SCALE }
    private fun release() { releasing = true }

    fun step(seconds: Float) {
        val dt = seconds.coerceIn(0f, .05f)
        if (reduced) {
            value.snap(target); press.snap(0f); scaleX.snap(1f); scaleY.snap(1f); velocity.snap(0f); glow.snap(0f); offset.snap(0f)
            releasing = false; pressTarget = 0f; scaleTarget = 1f; moving = false; return
        }
        value.step(target, dt, VALUE_STIFFNESS, 1f)
        // Kyant shrinks the pill only once it is within 2.5 % of the range of where it is going.
        if (releasing && abs(value.value - target) < RELEASE_NEAR * last.coerceAtLeast(1f)) { releasing = false; pressTarget = 0f; scaleTarget = 1f }
        press.step(pressTarget, dt, PRESS_STIFFNESS, 1f)
        scaleX.step(scaleTarget, dt, SCALE_STIFFNESS, SCALE_X_DAMPING)
        scaleY.step(scaleTarget, dt, SCALE_STIFFNESS, SCALE_Y_DAMPING)
        // Kyant's velocity: the pill's speed over the whole range, tracked while dragged, let go to zero after.
        measured = if (dt > 0f) (value.value - previous) / dt / last.coerceAtLeast(1f) else 0f
        previous = value.value
        velocity.step(if (dragging) measured else 0f, dt, VELOCITY_STIFFNESS, VELOCITY_DAMPING)
        glow.step(glowTarget, dt, GLOW_STIFFNESS, GLOW_DAMPING)
        if (!dragging) offset.step(0f, dt, OFFSET_STIFFNESS, 1f)
        moving = dragging || releasing || abs(value.value - target) > .001f || abs(value.velocity) > .01f ||
            abs(press.value - pressTarget) > .001f || abs(press.velocity) > .01f ||
            abs(scaleX.value - scaleTarget) > .001f || abs(scaleX.velocity) > .01f ||
            abs(scaleY.value - scaleTarget) > .001f || abs(scaleY.velocity) > .01f ||
            abs(velocity.value) > .01f || abs(glow.value - glowTarget) > .001f || abs(glow.velocity) > .01f ||
            abs(offset.value) > .5f
    }

    fun frame(): KyantTabFrame {
        val v = value.value
        // Kyant's layerBlock: the jelly scale, then wider and flatter (or narrower and taller) with the signed speed.
        val speed = velocity.value / 10f
        val sx = scaleX.value / (1f - (speed * .75f).coerceIn(-.2f, .2f))
        val sy = scaleY.value * (1f - (speed * .25f).coerceIn(-.2f, .2f))
        val fraction = (offset.value / barWidth.coerceAtLeast(1f)).coerceIn(-1f, 1f)
        val shift = shiftMax * fraction.sign * EaseOut.transform(abs(fraction))
        return KyantTabFrame(centerAt(v) + shift, between(v) { stopWidth(it) }, between(v) { stopHeight(it) },
            press.value.coerceIn(0f, 1f), sx, sy, glow.value.coerceIn(0f, 1f), shift)
    }

    /** The tab the pill is over now, for the tick as it crosses into another. */
    fun hovered(): Int = value.value.roundToInt().coerceIn(0, count - 1)

    companion object {
        /** Pressed, the pill grows from 56 to 78 dp tall, as Kyant's does. */
        const val PRESSED_SCALE = 78f / 56f
        // Kyant's springs (DampedDragAnimation, InteractiveHighlight, LiquidBottomTabs), unchanged.
        const val VALUE_STIFFNESS = 1_000f
        const val PRESS_STIFFNESS = 1_000f
        const val SCALE_STIFFNESS = 250f
        const val SCALE_X_DAMPING = .6f
        const val SCALE_Y_DAMPING = .7f
        const val VELOCITY_STIFFNESS = 300f
        const val VELOCITY_DAMPING = .5f
        const val GLOW_STIFFNESS = 300f
        const val GLOW_DAMPING = .5f
        const val OFFSET_STIFFNESS = 300f
        const val RELEASE_NEAR = .025f
    }
}
