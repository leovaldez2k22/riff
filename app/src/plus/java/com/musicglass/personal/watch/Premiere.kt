package com.musicglass.personal.watch

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The pictures of the premiere, in their order; [text] is what draws them. */
internal enum class PremiereScene(val text: String) {
    Wall(PremiereShaders.WALL), Gems(PremiereShaders.GEMS), Swipes(PremiereShaders.SWIPES), Rings(PremiereShaders.RINGS), Flight(PremiereShaders.FLIGHT), Hall(PremiereShaders.STAGE);
    /** Those that look at the sheet of little pictures. */
    val sheet get() = this == Wall || this == Gems || this == Hall
}

/**
 * The approved intro of Watch (artifacts/prototypes/intro/v5-premiere.html) as numbers: a wall of screens wakes, the camera rushes
 * through film reels, a tower of Shorts, a golden lens and golden gates, and a hall bursts open on the name. Times are in seconds.
 */
internal object Premiere {
    const val GEM = 2.35f; const val TOWER = 4.45f; const val LENS = 6.45f; const val GATES = 8.55f; const val HALL = 10.05f
    /** The hall opens. */
    const val BURST = HALL + 1.15f
    const val END = 17f
    /** When each of the three words stands there. */
    val WHEN = listOf(GEM + .42f to TOWER - .28f, TOWER + .20f to LENS - .28f, LENS + .32f to GATES - .50f)
    const val WORD_GOES = .24f
    private const val TURN = 6.283f

    fun clamp(v: Float) = v.coerceIn(0f, 1f)
    fun seg(t: Float, a: Float, b: Float) = clamp((t - a) / (b - a))
    fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
    fun smooth(k: Float) = k * k * (3 - 2 * k)
    fun out(k: Float) = 1 - (1 - k) * (1 - k) * (1 - k)
    private fun inn(k: Float) = k * k * k
    private val some = FloatArray(1400) { lot(it) }
    private fun lot(n: Int): Float { val v = sin(n * 127.1 + 11.7) * 43758.5453; return (v - floor(v)).toFloat() }
    fun rnd(n: Int) = if (n in some.indices) some[n] else lot(n)

    fun at(t: Float) = when { t < GEM -> PremiereScene.Wall; t < TOWER -> PremiereScene.Gems; t < LENS -> PremiereScene.Swipes; t < GATES -> PremiereScene.Rings; t < HALL -> PremiereScene.Flight; else -> PremiereScene.Hall }

    /** An eye that looks somewhere, [far] times as long as half the screen is high. */
    class Eye { val from = FloatArray(3); var far = 1f; val turn = FloatArray(9)
        fun look(ex: Float, ey: Float, ez: Float, ax: Float, ay: Float, az: Float, roll: Float, far: Float) {
            from[0] = ex; from[1] = ey; from[2] = ez; this.far = far
            var fx = ax - ex; var fy = ay - ey; var fz = az - ez; val fl = sqrt(fx * fx + fy * fy + fz * fz); fx /= fl; fy /= fl; fz /= fl
            var xx = fz; var xz = -fx; val xl = sqrt(xx * xx + xz * xz); xx /= xl; xz /= xl
            val yx = fy * xz; val yy = fz * xx - fx * xz; val yz = -fy * xx; val c = cos(roll); val s = sin(roll)
            turn[0] = xx * c + yx * s; turn[1] = yy * s; turn[2] = xz * c + yz * s; turn[3] = yx * c - xx * s; turn[4] = yy * c; turn[5] = yz * c - xz * s; turn[6] = fx; turn[7] = fy; turn[8] = fz }
        /** Where a point stands on the screen: y from -1 to 1, x by the same measure, and how deep. */
        fun put(x: Float, y: Float, z: Float, into: FloatArray) { val a = x - from[0]; val b = y - from[1]; val c = z - from[2]; val deep = a * turn[6] + b * turn[7] + c * turn[8]
            into[0] = (a * turn[0] + b * turn[1] + c * turn[2]) / deep * far; into[1] = (a * turn[3] + b * turn[4] + c * turn[5]) / deep * far; into[2] = deep }
    }

    /** One moment: which picture, seen from where, the numbers it asks for, and what the camera does to it. */
    class Moment {
        var scene = PremiereScene.Wall; val eye = Eye(); val names = arrayOfNulls<String>(8); val values = FloatArray(8); var count = 0; val sign = FloatArray(4)
        /** Seconds since the picture began, and since the hall opened. */
        var since = 0f; var burst = -9f
        var zoom = 0f; val smear = FloatArray(2); var flash = 0f; var dark = 0f; var split = 1f
        private fun say(name: String, value: Float) { names[count] = name; values[count++] = value }
        fun value(name: String): Float { for (n in 0 until count) if (names[n] == name) return values[n]; return 0f }

        /** [wide]: width by height. */
        fun at(t: Float, wide: Float) {
            val fit = min(1f, wide / .4615f); count = 0; zoom = 0f; smear[0] = 0f; smear[1] = 0f; flash = 0f; dark = 0f; split = 1f; burst = -9f; scene = Premiere.at(t)
            when (scene) {
                PremiereScene.Wall -> { since = t; val hot = smooth(seg(t, 1.55f, 1.8f)); val go = inn(seg(t, 1.62f, GEM)); val z = mix(-2.9f, -1.5f, smooth(seg(t, 0f, 1.6f))) + go * 7.2f; val a = .012f * hot * (1 - go)
                    zoom = .9f * go.pow(.7f) * seg(t, 1.65f, 1.9f); flash = .9f * seg(t, GEM - .13f, GEM).pow(2); dark = 1 - smooth(seg(t, 0f, .5f))
                    eye.look(sin(t * 61) * a + mix(-.7f, 0f, smooth(seg(t, 0f, 1.6f))), mix(.75f, 0f, go) + cos(t * 53) * a, min(z, 6.2f), 0f, mix(.42f, 0f, min(1f, go * 3)), 7f, mix(-.02f, .05f, go), 1.62f * fit)
                    say("on", max(0f, t - .45f)); say("hot", hot); say("rim", smooth(seg(t, .35f, .9f))) }
                PremiereScene.Gems -> { val s = t - GEM; since = s; val l = TOWER - GEM; val come = 1 - exp(-s * 5); val w = inn(seg(s, l - .26f, l)); val y = mix(1.25f, .25f, come) - .30f * s; val r = mix(8.5f, 5.1f, come) - s * .42f
                    zoom = .75f * (1 - seg(s, 0f, .32f)).pow(2); smear[0] = -.15f * w; smear[1] = -.62f * w; flash = .8f * (1 - seg(s, 0f, .15f)).pow(2)
                    eye.look(sin(y) * -r, .75f - .35f * s - w * 1.2f, -cos(y) * r, 0f, -.12f - w * 1.6f, 0f, mix(.65f, -.06f, come) - .09f * s, 1.5f * fit); say("wet", 1f); say("come", 1 - exp(-s * 4.2f)) }
                PremiereScene.Swipes -> { val s = t - TOWER; since = s; val l = LENS - TOWER; val w = inn(seg(s, l - .24f, l)); val i = (1 - seg(s, 0f, .26f)).pow(2); var gone = 0f; var fast = 0f; var ping = 1f
                    for (a in SWIPE_AT) { val k = seg(s, a, a + .42f); gone += 1 - 2f.pow(-9 * k) * (1 - k); if (k > 0 && k < 1) fast = (1 - k) * (1 - k) * (1 - k); if (s > a + .10f) ping = seg(s, a + .10f, a + .62f) }
                    smear[0] = .60f * w; smear[1] = -.70f * i - .16f * fast; val a = mix(-.85f, .34f, smooth(seg(s, 0f, l))); val up = out(seg(s, 0f, l))
                    eye.look(sin(a) * 5.9f, mix(-2.9f, .45f, up), -cos(a) * 5.9f + s * .5f, 0f, mix(.35f, -.12f, up), 0f, mix(-.34f, .10f, smooth(seg(s, 0f, l))), 1.86f * fit); say("sc", gone); say("vel", fast); say("ping", out(ping)) }
                PremiereScene.Rings -> { val s = t - LENS; since = s; val l = GATES - LENS; val w = inn(seg(s, l - .26f, l)); val i = (1 - seg(s, 0f, .28f)).pow(2); val k = smooth(seg(s, .1f, l)); val a = mix(-.75f, .35f, k); val r = mix(3.5f, 3.0f, k)
                    smear[0] = .7f * i; smear[1] = .25f * i - .75f * w; flash = .10f * i
                    eye.look(sin(a) * r, mix(3.1f, 1.05f, k) - w * .6f, -cos(a) * r, mix(.1f, 0f, k), mix(.05f, .55f, k) + w * .9f, 0f, mix(-.52f, -.30f, k), 1.5f * fit)
                    say("leaf", smooth(seg(s, .42f, 1.25f))); say("up", out(seg(s, .70f, 1.75f))); say("spin", s * .16f + .3f * (1 - exp(-s * 3))) }
                PremiereScene.Flight -> { val s = t - GATES; since = s; val l = HALL - GATES; val i = (1 - seg(s, 0f, .25f)).pow(2); val w = seg(s, l - .35f, l); val z = s * 5.5f + s * s * 6.5f
                    smear[1] = -.6f * i; zoom = .035f + .6f * w * w; split = 3f; flash = .22f * w.pow(4); eye.look(.22f * sin(s * 3), .20f * cos(s * 2.6f), z, 0f, 0f, z + 6, s * .75f, mix(1.05f, .78f, seg(s, 0f, l)) * fit); say("near", w * w) }
                PremiereScene.Hall -> { val s = t - HALL; since = s; val b = t - BURST; burst = b; val i = (1 - seg(s, 0f, .30f)).pow(2); val rise = out(seg(s, 0f, 1f)); val settle = 1 - exp(-max(0f, b) * 1.6f); val hit = if (b > 0) exp(-b * 7) else 0f
                    val kx = sin(t * 61) * .05f * hit; val ky = cos(t * 53) * .05f * hit; smear[1] = -.55f * i; flash = .10f * exp(-((b - .05f) / .06f).pow(2)); split = 1 + 7 * hit; zoom = .32f * hit + if (b < 0) .10f * seg(s, .8f, 1.1f) else 0f
                    val away = mix(mix(9f, 6.4f, rise), 8.45f, settle) - max(0f, b - 1) * .06f; eye.look(sin(s * .22f) * .35f + kx, mix(mix(6.2f, 1.25f, out(seg(s, 0f, .75f))), 1.75f, settle) + ky, -away, kx * .5f, mix(1.9f, 1.55f, settle) + ky, 0f, 0f, 1.62f * fit)
                    if (b < .12f) { sign[0] = 0f; sign[1] = mix(1.2f, 2.12f, rise); sign[2] = mix(.2f, -1.6f, rise); sign[3] = mix(.35f, 1.10f, rise) * (1 - seg(b, 0f, .12f)) } else sign.fill(0f)
                    say("turn", if (b < 0) mix(-1.5f, 0f, rise) + .10f * sin(s * 3) else .42f * exp(-b * 1.5f) * cos(b * 3.2f) + .06f * sin(b * .9f)); say("slab", if (b < -.32f) 0f else if (b < .20f) 1f else exp(-(b - .20f) * 4.6f))
                    say("got", if (b < -.32f) 0f else max(.02f, out(seg(b, -.32f, .02f)))); say("burst", b); say("glow", mix(.45f, 1f, smooth(seg(b, -.05f, .5f)))); say("wing", if (b < .05f) 0f else seg(b, .05f, 1.35f)) }
            }
        }
    }
    private val SWIPE_AT = floatArrayOf(.10f, .62f, 1.14f)

    /** Glass and gold that fly out, glitter that rains, dust in the air: six corners each, every corner x, y, across, along and a colour. */
    class Bits {
        val data = FloatArray(MOST * 6 * STRIDE); var count = 0; private set
        private var wide = 1f; private val p = FloatArray(3); private val q = FloatArray(3); private val c = FloatArray(3)
        private fun corner(at: Int, x: Float, y: Float, u: Float, v: Float, r: Float, g: Float, b: Float, a: Float) { val d = data; d[at] = x / wide; d[at + 1] = y; d[at + 2] = u; d[at + 3] = v; d[at + 4] = min(6f, r); d[at + 5] = min(6f, g); d[at + 6] = min(6f, b); d[at + 7] = a }
        private fun quad(x: Float, y: Float, ax: Float, ay: Float, bx: Float, by: Float, r: Float, g: Float, b: Float, a: Float, soft: Boolean) {
            if (count == MOST) return; val at = count++ * 6 * STRIDE
            // A hard one says so by standing far outside its own round.
            fun one(n: Int, i: Float, j: Float) = corner(at + n * STRIDE, x + ax * i + bx * j, y + ay * i + by * j, if (soft) i else 9f, if (soft) j else 9f, r, g, b, a)
            one(0, -1f, -1f); one(1, 1f, -1f); one(2, 1f, 1f); one(3, -1f, -1f); one(4, 1f, 1f); one(5, -1f, 1f) }
        /** A streak from [q] to [p]. */
        private fun line(w: Float, r: Float, g: Float, b: Float, a: Float) { if (p[2] < .4f || q[2] < .4f) return; val x = p[0] - q[0]; val y = p[1] - q[1]; val l = sqrt(x * x + y * y) + 1e-4f; val h = l / 2 + w
            quad((p[0] + q[0]) / 2, (p[1] + q[1]) / 2, x / l * h, y / l * h, -y / l * w, x / l * w, r, g, b, a, true) }

        fun at(now: Moment, t: Float, wide: Float) { count = 0; this.wide = wide
            when (now.scene) { PremiereScene.Gems -> if (now.since < 1.1f) shards(now); PremiereScene.Flight -> stars(now); PremiereScene.Rings -> dust(now, t); PremiereScene.Wall -> sparks(now, t)
                PremiereScene.Hall -> { if (now.burst > .25f) { fountains(now); fireworks(now) }; if (now.burst > 0) glitter(now) }; PremiereScene.Swipes -> Unit } }

        private fun shards(now: Moment) { val s = now.since; val m = now.eye.turn; val e = now.eye.from
            for (i in 0 until 90) { val a = rnd(i) * TURN; val r = .5f + rnd(i + 50) * 2.6f; val z = 8 - (mix(5.5f, -3f, rnd(i + 9)) + s * (5 + rnd(i + 20) * 9)); val x = cos(a) * r * (1 + s); val y = sin(a) * r * (1 + s)
                now.eye.put(e[0] + m[0] * x + m[3] * y + m[6] * z, e[1] + m[1] * x + m[4] * y + m[7] * z, e[2] + m[2] * x + m[5] * y + m[8] * z, p); if (p[2] < .5f) continue
                val w = s * (5 + rnd(i) * 8) + i; val n = abs(sin(w)); val n6 = n.pow(6); val g = (.03f + .09f * rnd(i + 3)) * now.eye.far / p[2] * 1.6f; val th = w * .5f
                quad(p[0], p[1], cos(th) * g, sin(th) * g, -sin(th) * g * (.2f + n), cos(th) * g * (.2f + n), .5f + 2 * n6, 1.1f + 2.4f * n6, 2.4f + 3 * n6, .55f * (1 - seg(s, .6f, 1.1f)), false) } }
        private fun stars(now: Moment) { val s = now.since; val e = now.eye.from[2]; val g = .25f + s * .9f
            for (i in 0 until 120) { val a = rnd(i) * TURN; val r = .35f + rnd(i + 60) * 1.3f; val z = e + ((rnd(i + 30) * 14 - e * (.3f + rnd(i + 4) * .5f)) % 14 + 14) % 14; val x = cos(a) * r; val y = sin(a) * r; now.eye.put(x, y, z, p); now.eye.put(x, y, z + g, q)
                val w = .0035f * now.eye.far / max(1f, p[2]) * 2.4f; if (i % 3 != 0) line(w, 1.4f, 2.4f, 5f, .8f) else line(w, 5f, 2.8f, 1f, .8f) } }
        private fun dust(now: Moment, t: Float) = repeat(46) { i -> val a = rnd(i) * TURN + t * .35f * (.5f + rnd(i + 5)); val r = .35f + rnd(i + 9) * 2.1f; now.eye.put(cos(a) * r, ((rnd(i + 20) * 2.2f + t * .45f * (.4f + rnd(i + 31))) % 2.2f) - .05f, sin(a) * r, p)
            if (p[2] >= .3f) { val z = (.010f + .018f * rnd(i + 44)) * now.eye.far / p[2] * (if (p[2] < 1.6f) 1.9f else 1f); if (i % 3 != 0) quad(p[0], p[1], z, 0f, 0f, z, 3f, 3.6f, 5f, .85f, true) else quad(p[0], p[1], z, 0f, 0f, z, 4f, 2.6f, 1.2f, .85f, true) } }
        private fun sparks(now: Moment, t: Float) {
            if (t > .75f) for (i in 0 until 90) { val k = (t - .75f - rnd(i) * .75f) / .95f; if (k < 0 || k > 1) continue; val x = (rnd(i + 5) - .5f) * 2.6f
                fun fall(u: Float, into: FloatArray) = now.eye.put(x + (rnd(i + 8) - .5f) * u * 1.6f, 3.1f - .25f * abs(x) - 4.2f * u * u - .3f * u, 4.6f - rnd(i + 2) * .5f, into)
                fall(k, p); fall(max(0f, k - .05f), q); line(.0045f, 4f, 2.4f * (1 - k) + .9f, .6f + 2.6f * (1 - k) * (1 - k), 1 - k) }
            val rim = now.value("rim"); for (i in 0 until 34) { now.eye.put((rnd(i) - .5f) * 4, (rnd(i + 7) - .5f) * 5 + sin(t * .4f + i) * .12f, 1 + rnd(i + 3) * 4.5f, p); if (p[2] < .3f) continue; val z = (.010f + .012f * rnd(i + 4)) * now.eye.far / p[2]; quad(p[0], p[1], z, 0f, 0f, z, .5f, 1.2f, 3f, .30f * rim, true) } }
        private fun fountains(now: Moment) { val b = now.burst; val life = .95f
            for (side in 0..1) for (i in 0 until 110) { val own = rnd(i + side * 200); val k = (b + own * life) % life; if (b - k < .25f) { continue }; val m = floor((b + own * life) / life).toInt() * 31 + i; val a = (rnd(m) - .5f) * .55f; val v = 5.2f + rnd(m + 7) * 2.6f; val way = if (side == 1) 1f else -1f
                fun flies(u: Float, into: FloatArray) = now.eye.put(way * 1.72f + a * v * u * .62f - way * u * .35f, .25f + v * u - 5.4f * u * u, -.9f + (rnd(m + 3) - .5f) * u * 1.6f, into)
                val left = 1 - k / life; flies(k, p); flies(max(0f, k - .085f), q); line((.022f + .020f * left) * now.eye.far / 8, 6f, 3f * left + 1.1f, .25f + 2.6f * left * left, left) } }
        private fun fireworks(now: Moment) { val b = now.burst
            for (j in 0 until SHOTS.size / 5) { val x = SHOTS[j * 5 + 1]; val y = SHOTS[j * 5 + 2]; val z = SHOTS[j * 5 + 3]; val h = SHOTS[j * 5 + 4]; val u = b - SHOTS[j * 5]; if (u < -.55f || u > 1.7f) continue
                if (u < 0) { val k = 1 + u / .55f; fun climbs(v: Float, into: FloatArray) { now.eye.put(x * (.6f + .4f * v), mix(.5f, y, out(clamp(v))), z, into) }; climbs(k, p); climbs(k - .10f, q); line(.010f, 4f, 3f, 2f, .9f); continue }
                val f = max(0f, 1 - u / .22f); now.eye.put(x, y, z, p); for (n in 0..2) c[n] = .12f + 3.2f * (.5f + .5f * cos(TURN * (h + n / 3f))).pow(2.2f); if (f > 0) quad(p[0], p[1], .55f * f, 0f, 0f, .55f * f, 3f, 3f, 4f, f * .8f, true); val k = 1 - u / 1.7f
                for (i in 0 until 96) { val n = i + j * 100; val up = rnd(n) * 2 - 1; val a = rnd(n + 9) * TURN; val r = sqrt(1 - up * up); val v = (if (i % 3 != 0) 3.7f else 2.1f) * (.85f + .3f * rnd(n + 4)); val dx = cos(a) * r; val dz = sin(a) * r
                    fun flies(w: Float, into: FloatArray) { val far = (1 - exp(-w * 2.6f)) * v * .62f; now.eye.put(x + dx * far, y + up * far - .42f * w * w, z + dz * far, into) }
                    val dim = if (u > .8f && rnd(n + floor(u * 22).toInt()) > .5f) .25f else 1f; val lit = 1.1f + 1.9f * k; flies(u, p); flies(max(0f, u - .13f - .10f * u), q)
                    val own = i % 3 != 0; line(.0034f + .0042f * k, (if (own) c[0] else 5f) * lit, (if (own) c[1] else 3.6f) * lit, (if (own) c[2] else 1.6f) * lit, clamp(k * 1.5f) * dim) } } }
        private fun glitter(now: Moment) { val b = now.burst; val q1 = (1 - exp(-b * 2.1f)) / 2.1f; val gone = clamp(1.15f - b * .16f) * clamp(b * 20)
            for (i in 0 until 430) { val a = rnd(i) * TURN; val e = rnd(i + 300) * 1.9f - .55f; val v = 2.4f + rnd(i + 600) * 5.2f; val fall = if (b < .25f) 0f else .32f * (b - .25f).pow(1.6f) * (.6f + rnd(i + 90)); val flat = cos(e * .8f)
                val x = cos(a) * flat * (1 + v * q1 * .62f) + .12f * sin(b * 1.7f + i); val y = 2 + sin(e) * (.7f + v * q1 * .75f) - fall; val z = sin(a) * flat * .8f * v * q1 * .7f - .7f; if (y < .02f) continue
                now.eye.put(x, y, z, p); if (p[2] < .6f || z > -.3f && abs(x) < 1.6f && abs(y - 2.12f) < 1.1f) continue
                val w = b * (3 + rnd(i + 40) * 7) + i; val n = abs(sin(w)); val m = abs(cos(w * .7f + i)); val size = (.030f + .065f * rnd(i + 70).pow(2)) * now.eye.far / p[2]; val th = w * .6f; val spark = n.pow(14) * 5; val l = .22f + .9f * n + spark; val tone = TONES[i % 5]
                quad(p[0], p[1], cos(th) * size * (.25f + m), sin(th) * size * (.25f + m), -sin(th) * size * .55f * (.15f + n), cos(th) * size * .55f * (.15f + n), tone[0] * l, tone[1] * l, tone[2] * l, gone, false)
                if (spark > 1.4f) quad(p[0], p[1], size * 3.4f, 0f, 0f, size * 3.4f, 2f, 2.6f, 4f, .5f, true) } }
        companion object { const val MOST = 2400; const val STRIDE = 8
            /** Each rocket: when, where to, and its colour. */
            private val SHOTS = floatArrayOf(.55f, -1.5f, 6.2f, 1.5f, .02f, .80f, 1.6f, 5.7f, 1.2f, .55f, 1.25f, .1f, 6.9f, 1.8f, .88f, 1.75f, -1.8f, 5.5f, .8f, .62f, 2.05f, 1.5f, 6.6f, 1.5f, .10f, 2.65f, -.7f, 6.4f, 1.4f, .58f,
                3.05f, 1.8f, 5.6f, 1.0f, .94f, 3.6f, -1.6f, 6.6f, 1.5f, .12f, 3.95f, .8f, 6.0f, 1.4f, .6f, 4.55f, -.2f, 6.9f, 1.8f, .88f, 5.0f, 1.6f, 6.1f, 1.2f, .05f)
            private val TONES = listOf(floatArrayOf(1.9f, 1.1f, .45f), floatArrayOf(.10f, .45f, 1.9f), floatArrayOf(1.5f, 1.8f, 2.3f), floatArrayOf(.35f, .9f, 2.2f), floatArrayOf(1.7f, .75f, .25f)) }
    }
}
