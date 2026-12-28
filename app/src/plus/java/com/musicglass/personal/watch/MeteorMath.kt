package com.musicglass.personal.watch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Where the crossing is: [t] from 0 to 1, and how long it has [held] in the sky, in parts of its length, for a page that was not ready. */
internal data class MeteorMoment(val t: Float, val held: Float)

/** The old page is swept away before this, the new one lands after it. */
internal const val METEOR_HOLD = .4f
internal const val METEOR_MS = 1_600f
internal const val METEOR_SHORT_MS = 900f
/** The sky waits no longer than this in all; the page then comes as it is. */
internal const val METEOR_MOST_MS = 2_400f

/** [releasedMs]: when the sky could open onto the new page, null while it cannot. It never opens before the hold. */
internal fun meteorMoment(elapsedMs: Float, releasedMs: Float?, lengthMs: Float = METEOR_MS): MeteorMoment {
    val holdAt = METEOR_HOLD * lengthMs; val until = (releasedMs ?: Float.MAX_VALUE).coerceAtLeast(holdAt)
    return if (elapsedMs < until) MeteorMoment(min(elapsedMs, holdAt) / lengthMs, max(0f, elapsedMs - holdAt) / lengthMs)
    else (until - holdAt).let { waited -> MeteorMoment(((elapsedMs - waited) / lengthMs).coerceIn(0f, 1f), waited / lengthMs) }
}
/** The page is there, or it is [built] but slow to fill and the sky has waited long enough. While the old page still stands under it, only [METEOR_LAST_MS] ends the wait. */
internal fun meteorReleased(elapsedMs: Float, ready: Boolean, built: Boolean, lengthMs: Float = METEOR_MS): Boolean =
    ready || elapsedMs >= (if (built) METEOR_MOST_MS else METEOR_LAST_MS) - lengthMs * (1 - METEOR_HOLD)
internal const val METEOR_LAST_MS = 8_000f

/** The light of one frame: triangles of [STRIDE] numbers a corner, in units of a 360 wide screen until they are placed. */
internal class MeteorLights {
    val data = FloatArray(MOST * 6 * STRIDE); var count = 0; private set
    var wide = 360f; var high = 780f
    fun clear() { count = 0 }
    /** Corners go round: [corners] is x, y four times; kind 1 (comet) has its own places in the picture. */
    fun add(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float, kind: Float, color: Int, alpha: Float, second: Int = color, extra: Float = 0f) {
        if (count >= MOST || alpha <= .002f) return
        // The colours are the same at every corner, and two corners stand twice: worked out once each, this runs a thousand times a frame.
        val low = if (kind == 1f) 0f else -1f; val same = same; same[0] = kind; same[1] = part(color, 16); same[2] = part(color, 8); same[3] = part(color, 0); same[4] = min(1f, alpha)
        if (kind == 2f) { same[5] = extra; same[6] = 0f; same[7] = 0f } else if (second == color) { same[5] = same[1]; same[6] = same[2]; same[7] = same[3] } else { same[5] = part(second, 16); same[6] = part(second, 8); same[7] = part(second, 0) }
        val at = count * 6 * STRIDE; corner(at, x0, y0, low, low); corner(at + STRIDE, x1, y1, 1f, low); corner(at + 2 * STRIDE, x2, y2, 1f, 1f); corner(at + 5 * STRIDE, x3, y3, low, 1f)
        System.arraycopy(data, at, data, at + 3 * STRIDE, STRIDE); System.arraycopy(data, at + 2 * STRIDE, data, at + 4 * STRIDE, STRIDE)
        count++
    }
    private val same = FloatArray(STRIDE - 4)
    private fun corner(at: Int, x: Float, y: Float, u: Float, v: Float) { data[at] = x / wide * 2 - 1; data[at + 1] = 1 - y / high * 2; data[at + 2] = u; data[at + 3] = v; System.arraycopy(same, 0, data, at + 4, STRIDE - 4) }
    private fun part(color: Int, by: Int) = (color shr by and 0xFF) / 255f
    companion object { const val MOST = 1_500; const val STRIDE = 12 }
}

/** A piece of a page: where it stands, in units, and how it is thrown right now. */
internal class MeteorPiece(val left: Float, val top: Float, val width: Float, val height: Float, val index: Int) {
    val x = left + width / 2; val y = top + height / 2
    /** Four corners as x, y, z, w for the chip, in the order of a strip. */
    val corners = FloatArray(16); var alpha = 1f; var round = 0f; var sheen = 0f; var depth = 0f
}

/** The approved mockup's meteor shower, as numbers. [back]: from Watch to Listen, the other way across. */
internal class MeteorShow(private val back: Boolean, private val high: Float, few: Boolean = false) {
    /** Fewer meteors, sparks and bits: set when a frame takes too long. */
    internal var few = few
    private val side = if (back) -1f else 1f; private val fromX = if (back) 340f else 20f
    private class Lane(val angle: Float, val delay: Float, val color: Int)
    private val lanes = listOf(.1f, .02f, .17f, .06f, .2f, 0f, .13f, .04f, .16f, .09f).mapIndexed { i, d -> Lane(.5f + i * .128f, d * .6f, i * 7 % 10) }
    private val waves = floatArrayOf(.02f, METEOR_HOLD)
    private fun rayX(angle: Float, r: Float) = fromX + side * cos(angle) * r
    private fun rayY(angle: Float, r: Float) = FROM_Y + sin(angle) * r
    private fun far(u: Float) = 60 + 1100 * max(0f, u).pow(1.8f)
    fun pieces(columns: Int = 3): List<MeteorPiece> { val rows = (high / 150f).roundToInt().coerceIn(3, 7); val w = 360f / columns; val h = high / rows
        return List(columns * rows) { MeteorPiece(it % columns * w, it / columns * h, w, h, it) } }

    private var strikeAt = 0f; private var strikeColor = 0; private var strikeAngle = 0f
    private fun strike(piece: MeteorPiece, wave: Int) { val x = (piece.x - fromX) * side; val y = piece.y - FROM_Y; strikeAngle = atan2(y, x)
        val lane = lanes[((strikeAngle - .5f) / .128f).roundToInt().coerceIn(0, 9)]; strikeColor = lane.color
        strikeAt = waves[wave] + lane.delay + LENGTH * (max(0f, hypot(x, y) - 60) / 1100).pow(1 / 1.8f) }

    /** The old page's pieces are knocked loose and tumble away; some fly past the viewer. False once it is gone. */
    fun leave(p: MeteorPiece, t: Float): Boolean {
        strike(p, 0); val u = seg(t, strikeAt, strikeAt + .26f); if (u >= 1f) return false
        if (u <= 0f) { place(p, 0f, 0f, 0f, 0f, 0f, 0f); p.alpha = 1f; return true }
        val r = chance(p.index + 30) - .5f; val q = chance(p.index + 60) - .5f; val near = p.index % 3 != 1; val d = u.pow(1.4f) * if (near) 360 else 230
        place(p, side * cos(strikeAngle) * d + r * 150 * u, sin(strikeAngle) * d * .8f - 60 * sin(PI_F * u) * if (near) 1f else .3f, if (near) 470 * u.pow(1.5f) else -1500 * u.pow(1.3f), (q * 260 + 60) * u, (r * 300 + side * 70) * u, r * 120 * u)
        p.alpha = 1 - seg(u, if (near) .72f else .6f, 1f); return true
    }
    /** The new page's pieces come out of the depth and settle into place. False before they are to be seen. */
    fun land(p: MeteorPiece, t: Float): Boolean {
        strike(p, 1); val u = seg(t, strikeAt - .05f, min(.97f, strikeAt + .17f)); if (u <= 0f) return false
        val o = 1 - back(u); val r = chance(p.index + 70) - .5f; val q = chance(p.index + 90) - .5f
        place(p, -side * cos(strikeAngle) * o * 170, -sin(strikeAngle) * o * 210, -1100 * (1 - u).pow(2.2f) + 60 * sin(PI_F * u), (q * 90 - 55) * o, (r * 160 - side * 45) * o, r * 70 * o)
        p.alpha = seg(u, 0f, .2f); return true
    }
    private fun place(p: MeteorPiece, dx: Float, dy: Float, dz: Float, turnX: Float, turnY: Float, turnZ: Float) {
        val a = 40 * sin(turnX / 40) * RAD; val b = 42 * sin(turnY / 42) * RAD; val c = turnZ * RAD
        val sa = sin(a); val ca = cos(a); val sb = sin(b); val cb = cos(b); val sc = sin(c); val cc = cos(c)
        for (n in 0 until 4) { val x = p.width / 2 * if (n % 2 == 0) -1 else 1; val y = p.height / 2 * if (n < 2) -1 else 1
            val x1 = x * cc - y * sc; val y1 = x * sc + y * cc; val x2 = x1 * cb; val z2 = -x1 * sb; val y3 = y1 * ca - z2 * sa; val z3 = y1 * sa + z2 * ca
            val w = max(.12f, 1 - (z3 + dz) / DEEP); val eyeX = 180f; val eyeY = high * .42f
            val sx = (p.x + x2 + dx - eyeX) + eyeX * w; val sy = (p.y + y3 + dy - eyeY) + eyeY * w
            p.corners[n * 4] = sx / 180f - w; p.corners[n * 4 + 1] = w - sy / high * 2; p.corners[n * 4 + 2] = 0f; p.corners[n * 4 + 3] = w }
        p.depth = dz; p.round = min(1f, (abs(dx) + abs(dy) + abs(dz)) / 60f) * 14f; p.sheen = min(1f, abs(a + b) / RAD / 70)
    }

    fun lights(l: MeteorLights, moment: MeteorMoment, old: List<MeteorPiece>, new: List<MeteorPiece>) {
        val t = moment.t; val hold = moment.held; val now = t + hold; val end = 1 - seg(t, .86f, 1f)
        for (i in 0 until if (few) 50 else 120) {
            val span = .26f + chance(i) * .2f; val phase = chance(i + 400) * span; val n = floor((now - phase) / span).toInt(); if (n < 0) continue
            val born = phase + n * span; val q = (now - born) / span; if (born > .74f + hold) continue
            val a = .2f + chance(i * 31 + n * 17) * 1.6f
            fun at(k: Float) = 30 + 1500 * max(0f, k).pow(2.1f)
            val r = at(q); val z = r / 760; val w = (.5f + chance(i + 90).pow(3) * 2.6f) * (.2f + z); val c = (i + n * 3) % 10; val al = end * seg(q, 0f, .15f)
            val e = at(q - .1f - chance(i + 50) * .1f); val hx = rayX(a, r); val hy = rayY(a, r)
            tail(l, hx, hy, rayX(a, e), rayY(a, e), w * 1.25f, c, al); dab(l, HUES[c], hx, hy, w * 12, al); dab(l, WHITE, hx, hy, w * 4.5f, al)
        }
        for (w in 0..1) lanes.forEachIndexed { li, lane ->
            val u = (t - waves[w] - lane.delay) / LENGTH; if (u <= 0 || u >= 1.25f) return@forEachIndexed
            val r = far(u); val z = .12f + r / 620; val c = (lane.color + w * 5) % 10; val hx = rayX(lane.angle, r); val hy = rayY(lane.angle, r); val e = far(u - .42f); val size = 17 * z; val al = min(1f, u * 5)
            tail(l, hx, hy, rayX(lane.angle, e), rayY(lane.angle, e), size * 1.2f, c, al)
            for (k in 0 until if (few) 8 else 22) { val b = (chance(li * 40 + k + w * 9) + now * 2.2f) % 1f; val rr = mix(r, e, b * .8f); val s = (chance(li * 7 + k * 3) - .5f) * size * 3.4f * b
                dab(l, HUES[if (k % 3 != 0) c else (c + 1) % 10], rayX(lane.angle, rr) + sin(lane.angle) * s, rayY(lane.angle, rr) - side * cos(lane.angle) * s, (3 + chance(k) * 9) * z * (1 - b * .6f), al * (1 - b)) }
            dab(l, HUES[c], hx, hy, size * 9, al); dab(l, HUES[c], hx, hy, size * 6, al); dab(l, WHITE, hx, hy, size * 4.8f, al); dab(l, WHITE, hx, hy, size * 3, al); dab(l, HUES[c], hx, hy, size * 20, al * .4f)
        }
        // A tilted shock ring and sparks wherever a piece is knocked loose or lands.
        for (w in 0..1) (if (w == 0) old else new).forEachIndexed { i, p ->
            strike(p, w); val u = seg(t, strikeAt, strikeAt + .13f); if (u <= 0 || u >= 1) return@forEachIndexed
            val f = (1 - u).pow(1.5f); val q = 1 - (1 - u).pow(3); val k = (strikeColor + w * 5 + i) % 10; val z = .6f + (p.y - FROM_Y) / 900
            dab(l, HUES[k], p.x, p.y, 150 * z * (.5f + q), f * f * .9f)
            if (i % 2 == 0) { val rx = (10 + q * 72) * z / .8f; val ry = (4 + q * 28) * z / .8f; val turn = side * (strikeAngle - 1.57f) + (chance(i) - .5f); val cs = cos(turn); val sn = sin(turn)
                fun px(a: Float, b: Float) = p.x + a * rx * cs - b * ry * sn
                fun py(a: Float, b: Float) = p.y + a * rx * sn + b * ry * cs
                l.add(px(-1f, -1f), py(-1f, -1f), px(1f, -1f), py(1f, -1f), px(1f, 1f), py(1f, 1f), px(-1f, 1f), py(-1f, 1f), 2f, HUES[k], f * .6f, extra = (.03f + .16f * f)) }
            for (y in 0 until if (few) 4 else 9) { val b = y / 9f * TAU + chance(i * 9 + y) * 2; val near = 1 + q * chance(i + y * 3) * 1.8f; val r = (10 + q * (40 + chance(i + y * 5) * 58)) * near
                dab(l, HUES[(k + y) % 10], p.x + cos(b) * r, p.y + sin(b) * r + q * q * 24, (13 * f + 2) * near, f) }
        }
        // Soft sparks close to the lens, and sparkles as the new page settles.
        for (i in 0 until 16) { val span = .5f + chance(i + 5) * .4f; val q = (now / span + chance(i + 11)) % 1f; val r = 200 + 1300 * q * q; val a = .35f + chance(i + 77) * 1.3f; dab(l, HUES[i % 10], rayX(a, r), rayY(a, r), 30 + 120 * q * q, sin(PI_F * q) * seg(t, .05f, .2f) * end * .3f) }
        for (i in 0 until 22) { val s = .56f + chance(i + 700) * .27f; val v = sin(PI_F * seg(t, s, s + .17f)); if (v <= .01f) continue
            val x = 20 + chance(i + 800) * 320; val y = 40 + chance(i + 900) * (high - 80); val r = v * (5 + chance(i + 60) * 13); l.add(x - r, y - r, x + r, y - r, x + r, y + r, x - r, y + r, 3f, if (i % 3 != 0) HUES[i % 10] else WHITE, v); dab(l, HUES[i % 10], x, y, r * 3, v * .6f) }
    }
    /** The planet swings up out of the depth, passes close, then falls away as the new page lands: x, y, z. */
    fun planet(m: MeteorMoment, into: FloatArray) { val t = m.t; val a = 1 - (1 - seg(t, .03f, .46f)).pow(3); val z = ease(seg(t, .6f, .97f)); val deep = mix(8f, 4.7f, a) - m.held * .25f - .5f * seg(t, .4f, .8f)
        into[0] = (mix(.75f, .10f, a) - .16f * seg(t, .3f, 1f) - m.held * .03f) * deep / 1.9f; into[1] = (mix(-2f, -.52f, a) - 1.5f * z) * deep / 1.9f; into[2] = deep }

    companion object {
        private const val FROM_Y = -160f; private const val LENGTH = .3f; private const val DEEP = 760f
        private const val PI_F = PI.toFloat(); private const val TAU = PI_F * 2; private const val RAD = PI_F / 180
        const val WHITE = 0xFFFFFF
        fun dab(l: MeteorLights, color: Int, x: Float, y: Float, size: Float, alpha: Float) { if (alpha <= 0 || size <= 0) return; val r = size / 2; l.add(x - r, y - r, x + r, y - r, x + r, y + r, x - r, y + r, 0f, color, alpha) }
        fun tail(l: MeteorLights, hx: Float, hy: Float, ex: Float, ey: Float, w: Float, c: Int, alpha: Float) {
            val x = hx - ex; val y = hy - ey; val long = hypot(x, y).coerceAtLeast(1f); val f = max(w * .35f, if (w < 6) long * .045f else 0f); val dx = x / long; val dy = y / long
            val tx = hx + dx * f; val ty = hy + dy * f; val bx = hx - dx * long; val by = hy - dy * long; val px = -dy * w * 3.4f; val py = dx * w * 3.4f
            l.add(tx - px, ty - py, tx + px, ty + py, bx + px, by + py, bx - px, by - py, 1f, HUES[c], alpha, HUES[(c + 1) % 10])
        }
        val HUES = intArrayOf(0xFF4FA3, 0xFF6B4A, 0xFFB02E, 0xFFE45C, 0xA8F03C, 0x2FE6A0, 0x30D5FF, 0x4F86FF, 0x9A63FF, 0xF050FF)
        fun seg(v: Float, a: Float, b: Float) = ((v - a) / (b - a)).coerceIn(0f, 1f)
        fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
        fun ease(k: Float) = if (k < .5f) 4 * k * k * k else 1 - (2 - 2 * k).pow(3) / 2
        private fun back(k: Float) = 1 + 2.4f * (k - 1).pow(3) + 1.4f * (k - 1).pow(2)
        /** The same number for the same [n], every time. */
        fun chance(n: Int): Float { val x = sin(n * 127.1 + 311.7) * 43758.5453; return (x - floor(x)).toFloat() }

        /** One soft comet: a round nose, a white-hot core and a tail without edges. Red says how much of the first colour, green how white, blue how bright. */
        fun comet(wide: Int, high: Int): ByteArray { val out = ByteArray(wide * high * 4)
            for (y in 0 until high) { val v = (y + .5f) / high; val k = 1 - v; val nose = if (v < .07f) sqrt(1 - (1 - v / .07f).pow(2)) else 1f; val w = nose * (.36f * k.pow(.75f) + .012f); val rise = ease(min(1f, v / .07f)); val body = k.pow(1.45f) * rise; val core = k.pow(3.2f) * rise
                for (x in 0 until wide) { val u = abs((x + .5f) / (wide / 2f) - 1); val g1 = exp(-2.4f * (u / w).pow(2)) * body; val g2 = exp(-2.6f * (u / (w * .42f)).pow(2)) * core; val g3 = exp(-7 * u * u) * body * .10f * nose * min(1f, (1 - u) * 6); val at = (y * wide + x) * 4
                    out[at] = byte(min(1f, k * 1.25f)); out[at + 1] = byte(min(1f, g2 * 1.15f)); out[at + 2] = byte(min(1f, g1 * .86f + g2 + g3)); out[at + 3] = -1 } }
            return out }
        private fun byte(part: Float) = (part * 255).roundToInt().toByte()
    }
}
