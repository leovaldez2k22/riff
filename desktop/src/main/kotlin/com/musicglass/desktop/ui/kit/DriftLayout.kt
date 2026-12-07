package com.musicglass.desktop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.tanh

/**
 * 0.50.0 Phase 2.4 (T4.4), ported from `app/src/main/java/com/musicglass/personal/DriftLayout.kt`: covers on one field,
 * a honeycomb filled from the middle outwards, so place 0 is in the middle and each next one is as near as there is room.
 * Everything here is in dp, without Compose, so it can be tested; the desktop adds whole-field zoom and wheel mapping.
 */
internal object DriftLayout {
    /** From one cover's middle to the next one's, before the field is bent. */
    const val STEP = 116f
    private const val ROW = .866f
    /** The field is bent like a lens: what is in the middle swells and what is far away comes together. */
    const val SWELL = 1.55f
    private const val REACH = 410f
    private const val GONE = 2.4f
    /** Nothing further from the middle than this is drawn. */
    const val SEEN = GONE * REACH / SWELL
    /** The side a cover is laid out with; [Spot.scale] makes it the size it is seen in. */
    const val SIDE = 200f

    data class Spot(val x: Float, val y: Float, val scale: Float, val alpha: Float)

    private val rings = arrayOf(1 to 0, 0 to 1, -1 to 1, -1 to 0, 0 to -1, 1 to -1)

    /** The first [count] places. */
    fun places(count: Int): List<Offset> {
        val out = ArrayList<Offset>(count)
        if (count > 0) out += Offset.Zero
        var ring = 1
        while (out.size < count) {
            var q = 0; var s = -ring
            for ((dq, ds) in rings) repeat(ring) { if (out.size < count) out += Offset(STEP * (q + s / 2f), STEP * s * ROW); q += dq; s += ds }
            ring++
        }
        return out
    }

    fun nearest(places: List<Offset>, to: Offset): Int = places.indices.minByOrNull { (places[it] - to).getDistanceSquared() } ?: 0

    /** Those that can be seen while the field's middle is within a step of [middle]. */
    fun near(places: List<Offset>, middle: Offset, reachX: Float = REACH, reachY: Float = REACH): List<Int> {
        val seen = GONE * maxOf(reachX, reachY) / SWELL + STEP
        return places.indices.filter { (places[it] - middle).getDistance() < seen }
    }

    /** Where a cover [dx], [dy] from the field's middle is drawn, from the middle of the screen. Null where it cannot be seen. */
    fun spot(
        dx: Float,
        dy: Float,
        grown: Float = 1f,
        reachX: Float = REACH,
        reachY: Float = REACH,
        scaleFactor: Float = 1f,
        minSide: Float = 0f,
    ): Spot? {
        val u = dx * SWELL / reachX
        val v = dy * SWELL / reachY
        val z = hypot(u, v)
        if (z > GONE) return null
        val t = tanh(z)
        val k = if (z < 1e-4f) 1f else t / z
        val x = reachX * u * k
        val y = reachY * v * k
        val side = (SWELL * (1f - t * t) * STEP * .9f + 44f * exp(-(dx * dx + dy * dy) / 2600f)) * scaleFactor
        if (side < minSide) return null
        return Spot(x * grown, y * grown, side * (.4f + .6f * grown) / SIDE, ((GONE - z) * 1.6f).coerceIn(0f, 1f))
    }

    /** The place an arrow key leads to from [from]. */
    fun step(places: List<Offset>, from: Int, right: Int, down: Int): Int =
        places.getOrNull(from)?.let { nearest(places, it + Offset(right * STEP * .95f, down * STEP * .95f)) } ?: 0

    /** Whether the edge of what is loaded can be seen from [at], so that more should be. */
    fun nearEdge(places: List<Offset>, at: Offset): Boolean = places.isEmpty() || at.getDistance() > (places.last().getDistance() - SEEN * .6f)

    /**
     * The places a field shows with its middle at [middle], [zoom] applied about the screen's middle. [width] and [height]
     * are the field's own dp; [spare] keeps a cover composed while it slides in.
     */
    fun visible(
        places: List<Offset>,
        middle: Offset,
        width: Float,
        height: Float,
        spare: Float = 110f,
        zoom: Float = 1f,
        reachX: Float = REACH,
        reachY: Float = REACH,
        scaleFactor: Float = 1f,
        minSide: Float = 0f,
    ): List<Int> {
        val z = zoom.coerceIn(.1f, 10f)
        return near(places, middle, reachX, reachY).filter { i ->
            val away = places[i] - middle
            val spot = spot(away.x, away.y, reachX = reachX, reachY = reachY, scaleFactor = scaleFactor, minSide = minSide) ?: return@filter false
            // The whole field is drawn at [zoom]: its lens position and its cover size both scale.
            val half = SIDE * spot.scale * z / 2f
            kotlin.math.abs(spot.x * z) < width / 2f + half + spare && kotlin.math.abs(spot.y * z) < height / 2f + half + spare
        }
    }

    /** What one wheel notch does: Ctrl zooms about the middle, otherwise the field pans by the notch. */
    data class Wheel(val pan: Offset, val zoom: Float)

    fun wheel(delta: Offset, ctrl: Boolean, zoom: Float, minZoom: Float = .55f, maxZoom: Float = 2.6f, panStep: Float = 18f, zoomStep: Float = .0016f): Wheel =
        if (ctrl) Wheel(Offset.Zero, (zoom - delta.y * zoomStep).coerceIn(minZoom, maxZoom))
        else Wheel(Offset(delta.x * panStep, delta.y * panStep), zoom)

    /** The keyboard action of a key, for the field and for its tests. */
    enum class KeyAction { None, Left, Right, Up, Down, Open, Escape }

    fun keyAction(key: Key): KeyAction = when (key) {
        Key.DirectionLeft, Key.NumPadDirectionLeft -> KeyAction.Left
        Key.DirectionRight, Key.NumPadDirectionRight -> KeyAction.Right
        Key.DirectionUp, Key.NumPadDirectionUp -> KeyAction.Up
        Key.DirectionDown, Key.NumPadDirectionDown -> KeyAction.Down
        Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar -> KeyAction.Open
        Key.Escape -> KeyAction.Escape
        else -> KeyAction.None
    }
}
