package com.musicglass.personal

import androidx.compose.ui.geometry.Offset
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.tanh

/**
 * Covers on one field: a honeycomb filled from the middle outwards, so place 0 is in the middle and each next one is as near
 * as there is room. Everything here is in dp, without Compose, so it can be tested.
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
    fun near(places: List<Offset>, middle: Offset): List<Int> = places.indices.filter { (places[it] - middle).getDistance() < SEEN + STEP }

    /** Where a cover [dx], [dy] from the field's middle is drawn, from the middle of the screen. Null where it cannot be seen. */
    fun spot(dx: Float, dy: Float, grown: Float = 1f): Spot? {
        val r = hypot(dx, dy); val z = SWELL * r / REACH
        if (z > GONE) return null
        val t = tanh(z); val bend = if (r < 1f) SWELL else REACH * t / r
        val side = SWELL * (1 - t * t) * STEP * .9f + 44f * exp(-r * r / 2600f)
        return Spot(dx * bend * grown, dy * bend * grown, side * (.4f + .6f * grown) / SIDE, ((GONE - z) * 1.6f).coerceIn(0f, 1f))
    }

    /** The place an arrow key leads to from [from]. */
    fun step(places: List<Offset>, from: Int, right: Int, down: Int): Int =
        places.getOrNull(from)?.let { nearest(places, it + Offset(right * STEP * .95f, down * STEP * .95f)) } ?: 0

    /** Whether the edge of what is loaded can be seen from [at], so that more should be. */
    fun nearEdge(places: List<Offset>, at: Offset): Boolean = places.isEmpty() || at.getDistance() > (places.last().getDistance() - SEEN * .6f)
}
