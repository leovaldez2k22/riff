package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicglass.data.encore.EncoreItem
import com.musicglass.data.encore.ENCORE_GENRE_KIND
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Encore's heap, ported from Android's HeapPhysics.kt for 0.50.0 Phase 8 (T7.4). What little physics fourteen covers
 * need: squares or balls fall, slide, stack and come to rest between two walls and on a floor. Contacts are solved by
 * impulses kept from step to step, in fixed steps and a fixed order, so the same covers always make the same heap.
 * Lengths are dp. Pure Kotlin: no Android and no sensor.
 *
 * Desktop additions: `settled` and `stepsToSettle` expose when the world stops moving, so the page's
 * frame loop can stop ticking entirely and the heap costs 0% CPU while it lies still. Input is the mouse only.
 */

internal class HeapBody(val size: Float, val ball: Boolean, var x: Float, var y: Float, var angle: Float) {
    val half = size / 2
    var vx = 0f
    var vy = 0f
    var spin = 0f
    internal var seenX = Float.MAX_VALUE
    internal var seenY = 0f
    internal var seenA = 0f
    internal val mass = if (ball) PI.toFloat() * half * half else size * size
    internal val im = 1f / mass
    internal val ii = 1f / (if (ball) mass * half * half / 2 else mass * size * size / 6)
    internal var c = cos(angle)
    internal var s = sin(angle)

    internal fun turn() {
        c = cos(angle)
        s = sin(angle)
    }

    /** Corner [i] of a square, from the middle. */
    internal fun cornerX(i: Int): Float {
        val px = if (i == 0 || i == 3) -half else half
        val py = if (i < 2) -half else half
        return c * px - s * py
    }

    internal fun cornerY(i: Int): Float {
        val px = if (i == 0 || i == 3) -half else half
        val py = if (i < 2) -half else half
        return s * px + c * py
    }

    fun holds(px: Float, py: Float): Boolean {
        val dx = px - x
        val dy = py - y
        return if (ball) hypot(dx, dy) <= half
        else abs(c * dx + s * dy) <= half && abs(-s * dx + c * dy) <= half
    }
}

/** The normal goes from [a] to [b]; without a [b] it goes into the wall. */
private class Touch(val a: HeapBody, val b: HeapBody?, val id: Int, val nx: Float, val ny: Float, val px: Float, val py: Float,
    val gap: Float, val rub: Float) {
    var pn = 0f
    var pt = 0f
    var mn = 0f
    var mt = 0f
    var bias = 0f
    val ax = px - a.x
    val ay = py - a.y
    val bx = if (b == null) 0f else px - b.x
    val by = if (b == null) 0f else py - b.y
}

internal class HeapWorld(val width: Float, val height: Float) {
    val bodies = ArrayList<HeapBody>()

    /** Sideways gravity, -1 to 1. Desktop never feeds it a sensor; a caller may lean the heap deliberately. */
    var lean = 0f
        private set

    /** True when nothing moves any more: no step is needed until something stirs the heap. */
    var resting = false
        private set

    /** The animation's sleep threshold: while this is true, a frame loop must stop asking for frames. */
    val settled: Boolean get() = resting

    private var grip = 1f
    private var sinceStir = 0
    private var kept = HashMap<Long, Touch>()
    private var held: HeapBody? = null
    private var heldX = 0f
    private var heldY = 0f
    private var toX = 0f
    private var toY = 0f

    fun stir() {
        resting = false
        sinceStir = 0
    }

    fun tilt(value: Float) {
        val v = if (abs(value) < LEAN_LEAST) 0f else value.coerceIn(-1f, 1f)
        if (abs(v - lean) > LEAN_STEP || (v == 0f && lean != 0f)) {
            lean = v
            stir()
        }
    }

    fun at(x: Float, y: Float): HeapBody? = bodies.lastOrNull { it.holds(x, y) }

    fun grab(body: HeapBody, x: Float, y: Float) {
        held = body
        val dx = x - body.x
        val dy = y - body.y
        heldX = body.c * dx + body.s * dy
        heldY = -body.s * dx + body.c * dy
        drag(x, y)
    }

    fun drag(x: Float, y: Float) {
        toX = x.coerceIn(10f, width - 10f)
        toY = y.coerceIn(10f, height - 10f)
        stir()
    }

    /** Let go: it keeps its speed, up to a limit. */
    fun release() {
        held?.let { b ->
            val v = hypot(b.vx, b.vy)
            if (v > THROW) {
                b.vx *= THROW / v
                b.vy *= THROW / v
            }
        }
        held = null
        stir()
    }

    val grabbed get() = held

    /** The page moved under the heap. */
    fun nudge(dy: Float) {
        stir()
        bodies.forEachIndexed { i, b ->
            b.vx += (if (i % 2 == 0) 1f else -1f) * min(abs(dy) * .6f, 60f)
            b.vy -= min(abs(dy) * 3f, 130f)
        }
    }

    /** Runs until nothing moves, for a heap that is shown at rest. */
    fun settle(budget: Int = MOST): Boolean {
        stir()
        var n = 0
        while (!resting && n < budget) {
            step()
            n++
        }
        return resting
    }

    /** How many steps a fresh settle takes, capped by [budget]; null when the heap still moves at the cap. */
    fun stepsToSettle(budget: Int = MOST): Int? {
        stir()
        var n = 0
        while (!resting) {
            if (n >= budget) return null
            step()
            n++
        }
        return n
    }

    fun step() {
        if (resting) return
        sinceStir++
        // What still trembles after two seconds grips harder, and so comes to rest.
        val late = ((sinceStir - 110) / 80f).coerceIn(0f, 1f)
        val air = 1f - .012f - .07f * late
        val turn = .985f - .25f * late
        grip = 1f + 2f * late
        for (b in bodies) {
            b.vx = (b.vx + lean * G * DT) * air
            b.vy = (b.vy + G * DT) * air
            // Covers like to lie the right way up.
            b.spin = (b.spin - sin(b.angle) * UPRIGHT / b.size * DT) * turn
        }
        val touches = touches()
        for (t in touches) ready(t)
        repeat(ROUNDS) {
            pull()
            for (t in touches) solve(t)
        }
        kept = HashMap(touches.size * 2)
        for (t in touches) kept[key(t)] = t
        for (b in bodies) {
            b.x += b.vx * DT
            b.y += b.vy * DT
            b.angle += b.spin * DT
            b.turn()
            keepIn(b)
            // Cannot happen; if it ever does, it falls in again.
            if (b.y > height + 40 || b.x < -40 || b.x > width + 40 || b.x.isNaN() || b.y.isNaN() || b.angle.isNaN()) {
                b.x = width / 2
                b.y = -b.size
                b.vx = 0f
                b.vy = 0f
                b.spin = 0f
                b.angle = 0f
                b.turn()
            }
        }
        // Judged by where they get to, not by speed: one that is wedged trembles without going anywhere.
        if (held != null || sinceStir % LOOK != 0) return
        var moved = 0f
        for (b in bodies) {
            moved = max(moved, max(hypot(b.x - b.seenX, b.y - b.seenY), abs(b.angle - b.seenA) * b.half))
            b.seenX = b.x
            b.seenY = b.y
            b.seenA = b.angle
        }
        if (moved < (if (sinceStir < 180) STILL else if (sinceStir < 240) STILL * 3 else STILL * 6) || sinceStir >= MOST) {
            resting = true
            for (b in bodies) {
                b.vx = 0f
                b.vy = 0f
                b.spin = 0f
            }
        }
    }

    /** What a hard landing pressed into the floor or a wall is put back at once. */
    private fun keepIn(b: HeapBody) {
        val e = if (b.ball) b.half else b.half * (abs(b.c) + abs(b.s))
        if (b.y + e > height + SLOP) {
            b.y = height + SLOP - e
            b.vy = min(b.vy, 0f)
        }
        if (b.x - e < -SLOP) {
            b.x = e - SLOP
            b.vx = max(b.vx, 0f)
        } else if (b.x + e > width + SLOP) {
            b.x = width + SLOP - e
            b.vx = min(b.vx, 0f)
        }
    }

    private fun key(t: Touch): Long {
        val a = bodies.indexOf(t.a).toLong()
        val b = (if (t.b == null) 63 else bodies.indexOf(t.b)).toLong()
        return (a shl 24) or (b shl 16) or t.id.toLong()
    }

    private fun touches(): List<Touch> {
        val out = ArrayList<Touch>()
        for (i in bodies.indices) {
            val a = bodies[i]
            walls(a, out)
            for (j in i + 1 until bodies.size) {
                val b = bodies[j]
                val reach = (a.half + b.half) * if (a.ball) 1f else ROOT2
                if (abs(a.x - b.x) > reach || abs(a.y - b.y) > reach) continue
                if (a.ball || b.ball) balls(a, b, out) else squares(a, b, out)
            }
        }
        return out
    }

    private fun walls(a: HeapBody, out: MutableList<Touch>) {
        fun wall(id: Int, nx: Float, ny: Float, far: Float, rub: Float) {
            // How far a point is beyond the wall: n·p - far.
            if (a.ball) {
                val gap = far - (a.x * nx + a.y * ny) - a.half
                if (gap < 0f) out += Touch(a, null, id, nx, ny, a.x + nx * a.half, a.y + ny * a.half, gap, rub)
                return
            }
            for (i in 0..3) {
                val px = a.x + a.cornerX(i)
                val py = a.y + a.cornerY(i)
                val gap = far - (px * nx + py * ny)
                if (gap < 0f) out += Touch(a, null, id + i, nx, ny, px, py, gap, rub)
            }
        }
        wall(200, 0f, 1f, height, .6f)
        wall(210, -1f, 0f, 0f, .1f)
        wall(220, 1f, 0f, width, .1f)
    }

    private fun balls(a: HeapBody, b: HeapBody, out: MutableList<Touch>) {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val d = hypot(dx, dy)
        val gap = d - a.half - b.half
        if (gap >= 0f) return
        val nx = if (d > .001f) dx / d else 0f
        val ny = if (d > .001f) dy / d else 1f
        out += Touch(a, b, 0, nx, ny, a.x + nx * a.half, a.y + ny * a.half, gap, RUB)
    }

    /** Two squares: the side they overlap least along, and the part of the other's edge that lies behind it. */
    private fun squares(a: HeapBody, b: HeapBody, out: MutableList<Touch>) {
        val dx = b.x - a.x
        val dy = b.y - a.y
        var best = -Float.MAX_VALUE
        var side = 0
        for (i in 0..3) {
            val r = if (i < 2) a else b
            val o = if (i < 2) b else a
            val ux = if (i % 2 == 0) r.c else -r.s
            val uy = if (i % 2 == 0) r.s else r.c
            val spread = o.half * (abs(ux * o.c + uy * o.s) + abs(-ux * o.s + uy * o.c))
            val gap = abs(dx * ux + dy * uy) - r.half - spread
            if (gap > 0f) return
            // Keeps the side it had unless another is clearly better: less trembling.
            if (gap > best + (if (i == 0) 0f else .05f * r.half * .1f + .1f)) {
                best = gap
                side = i
            }
        }
        val first = side < 2
        val r = if (first) a else b
        val o = if (first) b else a
        var ux = if (side % 2 == 0) r.c else -r.s
        var uy = if (side % 2 == 0) r.s else r.c
        if ((o.x - r.x) * ux + (o.y - r.y) * uy < 0) {
            ux = -ux
            uy = -uy
        }
        // The other's edge that faces this side most.
        var edge = 0
        var least = Float.MAX_VALUE
        for (i in 0..3) {
            val j = (i + 1) % 4
            val mx = (o.cornerX(i) + o.cornerX(j)) / 2
            val my = (o.cornerY(i) + o.cornerY(j)) / 2
            val d = mx * ux + my * uy
            if (d < least) {
                least = d
                edge = i
            }
        }
        val next = (edge + 1) % 4
        var x1 = o.x + o.cornerX(edge)
        var y1 = o.y + o.cornerY(edge)
        var x2 = o.x + o.cornerX(next)
        var y2 = o.y + o.cornerY(next)
        // Cut to the width of this side.
        val tx = -uy
        val ty = ux
        var d1 = (x1 - r.x) * tx + (y1 - r.y) * ty
        var d2 = (x2 - r.x) * tx + (y2 - r.y) * ty
        if (abs(d2 - d1) < .0001f) return
        fun cut(limit: Float, low: Boolean) {
            val out1 = if (low) d1 < limit else d1 > limit
            val out2 = if (low) d2 < limit else d2 > limit
            if (out1 == out2) return
            val k = (limit - d1) / (d2 - d1)
            val x = x1 + (x2 - x1) * k
            val y = y1 + (y2 - y1) * k
            if (out1) {
                x1 = x
                y1 = y
                d1 = limit
            } else {
                x2 = x
                y2 = y
                d2 = limit
            }
        }
        cut(-r.half, true)
        cut(r.half, false)
        val nx = if (first) ux else -ux
        val ny = if (first) uy else -uy
        fun point(x: Float, y: Float, d: Float, n: Int) {
            if (abs(d) > r.half + .01f) return
            val gap = (x - r.x) * ux + (y - r.y) * uy - r.half
            if (gap <= 0f) out += Touch(a, b, side * 8 + edge * 2 + n, nx, ny, x, y, gap, RUB)
        }
        point(x1, y1, d1, 0)
        point(x2, y2, d2, 1)
    }

    private fun ready(t: Touch) {
        val a = t.a
        val b = t.b
        val an = t.ax * t.ny - t.ay * t.nx
        val bn = t.bx * t.ny - t.by * t.nx
        val at = t.ax * t.nx + t.ay * t.ny
        val bt = t.bx * t.nx + t.by * t.ny
        t.mn = 1f / (a.im + a.ii * an * an + if (b == null) 0f else b.im + b.ii * bn * bn)
        t.mt = 1f / (a.im + a.ii * at * at + if (b == null) 0f else b.im + b.ii * bt * bt)
        t.bias = -PUSH / DT * min(0f, t.gap + SLOP)
        val into = -along(t, t.nx, t.ny)
        if (into > 90f) t.bias = max(t.bias, into * BOUNCE)
        kept[key(t)]?.let { old ->
            t.pn = old.pn
            t.pt = old.pt
            push(t, t.pn * t.nx - t.pt * t.ny, t.pn * t.ny + t.pt * t.nx)
        }
    }

    /** How fast the two part along (x, y). */
    private fun along(t: Touch, x: Float, y: Float): Float {
        val a = t.a
        val b = t.b
        val vx = (if (b == null) 0f else b.vx - b.spin * t.by) - a.vx + a.spin * t.ay
        val vy = (if (b == null) 0f else b.vy + b.spin * t.bx) - a.vy - a.spin * t.ax
        return vx * x + vy * y
    }

    private fun push(t: Touch, x: Float, y: Float) {
        val a = t.a
        val b = t.b
        a.vx -= x * a.im
        a.vy -= y * a.im
        a.spin -= a.ii * (t.ax * y - t.ay * x)
        if (b != null) {
            b.vx += x * b.im
            b.vy += y * b.im
            b.spin += b.ii * (t.bx * y - t.by * x)
        }
    }

    private fun solve(t: Touch) {
        val n = max(0f, t.pn + t.mn * (-along(t, t.nx, t.ny) + t.bias))
        val dn = n - t.pn
        t.pn = n
        push(t, dn * t.nx, dn * t.ny)
        val most = t.rub * grip * t.pn
        val f = (t.pt - t.mt * along(t, -t.ny, t.nx)).coerceIn(-most, most)
        val df = f - t.pt
        t.pt = f
        push(t, -df * t.ny, df * t.nx)
    }

    /** The pointer: a soft thread to the point that was picked up. */
    private fun pull() {
        val b = held ?: return
        val rx = b.c * heldX - b.s * heldY
        val ry = b.s * heldX + b.c * heldY
        val wantX = ((toX - b.x - rx) * THREAD / DT).coerceIn(-MOST_PULL, MOST_PULL)
        val wantY = ((toY - b.y - ry) * THREAD / DT).coerceIn(-MOST_PULL, MOST_PULL)
        val ex = wantX - (b.vx - b.spin * ry)
        val ey = wantY - (b.vy + b.spin * rx)
        val m = b.mass * .35f
        val px = ex * m
        val py = ey * m
        b.vx += px * b.im
        b.vy += py * b.im
        b.spin += b.ii * (rx * py - ry * px)
    }

    companion object {
        const val DT = 1f / 60
        /** Ten seconds after the last stir the heap lies still whatever happens. */
        const val MOST = 600
        /** The fixed step budget a page may spend settling a fresh heap. */
        const val SETTLE_STEPS = MOST
        const val THROW = 1560f
        private const val G = 1150f
        private const val ROUNDS = 14
        private const val RUB = .5f
        private const val PUSH = .2f
        private const val SLOP = .4f
        private const val BOUNCE = .16f
        private const val UPRIGHT = 3100f
        private const val THREAD = .16f
        private const val MOST_PULL = 2600f
        private const val STILL = 1f
        private const val LOOK = 10
        private const val LEAN_LEAST = .12f
        private const val LEAN_STEP = .05f
        private val ROOT2 = sqrt(2f)
    }
}

internal const val HEAP_LEAST = 46f
internal const val HEAP_COVERS = 14
internal const val HEAP_ARTISTS = 13

/** As many covers as lie on this floor without towering over the page. */
internal fun heapCount(width: Float, height: Float, balls: Boolean) =
    minOf(if (balls) HEAP_ARTISTS else HEAP_COVERS, (width * height / 10_500f).toInt()).coerceAtLeast(0)

/** How large each is: its area follows [time] (the longest first), within the least that can be tapped and a most. */
internal fun heapSizes(time: List<Long>, width: Float, height: Float, balls: Boolean): List<Float> {
    if (time.isEmpty()) return emptyList()
    val first = time.first().coerceAtLeast(1)
    val most = (width * .45f).coerceIn(120f, 190f)
    val share = if (balls) .8f else 1f
    val want = width * height * (if (balls) .6f else .56f) * (height / 375f).coerceIn(.8f, 1f)
    fun size(k: Float, ms: Long) = (k * sqrt(ms.coerceAtLeast(1).toFloat() / first)).coerceIn(HEAP_LEAST, most)
    var low = 1f
    var high = 400f
    repeat(26) {
        val k = (low + high) / 2
        if (time.sumOf { (size(k, it) * size(k, it) * share).toDouble() } < want) low = k else high = k
    }
    return time.map { size(low, it) }
}

/** The covers above the page, ready to fall, the two largest first and well apart. */
internal fun heapFalling(sizes: List<Float>, width: Float, height: Float, balls: Boolean): HeapWorld = HeapWorld(width, height).apply {
    var y = -40f
    sizes.forEachIndexed { i, z ->
        val x = when (i) {
            0 -> width * .36f
            1 -> width * .74f
            else -> z / 2 + 8 + (i * 137.5f + 40) % max(1f, width - z - 16)
        }
        y -= if (i == 0) 0f else if (i == 1) 10f else z * .62f
        bodies += HeapBody(z, balls, x.coerceIn(z / 2, max(z / 2, width - z / 2)), y - z / 2, ((i * 71) % 9 - 4) * .045f)
    }
}

/** One heap on the page: the same covers and the same heap for as long as the period and kind are looked at. */
@Stable
internal class HeapRun(val id: String, val items: List<EncoreItem>, val world: HeapWorld)

/** The heap of one visit; it keeps its place while the page scrolls away and back. */
@Stable
internal class HeapKeeper {
    var heap by mutableStateOf<HeapRun?>(null)
    /** Moves the drawing on by one picture. */
    var picture by mutableIntStateOf(0)
    /** True while frames are still owed; false means the page asks for none (0% CPU at rest). */
    var awake by mutableStateOf(false)

    fun stir() {
        awake = true
    }
}

/**
 * The interactive heap hero (0.50.0 Phase 8, T7.4). Covers fall in, stack and rest. The mouse picks one up sideways,
 * drags it and throws it; a click on a cover opens it. There is no tilt sensor: a still heap asks for
 * no frame at all.
 */
@Composable
internal fun EncoreHeap(keeper: HeapKeeper, id: String, items: List<EncoreItem>, kind: String, height: Dp,
    modifier: Modifier = Modifier, onOpen: (EncoreItem) -> Unit = {}) {
    val density = LocalDensity.current.density
    val balls = kind == "artist"
    BoxWithConstraints(modifier.fillMaxWidth().height(height).testTag("encore_heap")) {
        val wide = maxWidth.value
        val high = height.value
        LaunchedEffect(id, wide, high, balls) {
            val now = keeper.heap
            if (now != null && now.id == id && now.world.width == wide && now.world.height == high) return@LaunchedEffect
            val shown = items.take(heapCount(wide, high, balls))
            if (shown.isEmpty()) {
                keeper.heap = null
                keeper.awake = false
                return@LaunchedEffect
            }
            val sizes = heapSizes(shown.map { it.listenedMs.coerceAtLeast(60_000L) }, wide, high, balls)
            val world = heapFalling(sizes, wide, high, balls)
            // Settle off the UI thread; once it is done the heap lies still and the frame loop stays asleep.
            withContext(Dispatchers.Default) { world.settle() }
            keeper.heap = HeapRun(id, shown, world)
            keeper.picture++
            keeper.awake = false
        }
        val heap = keeper.heap
        LaunchedEffect(heap, keeper.awake) {
            val run = heap ?: return@LaunchedEffect
            if (!keeper.awake) return@LaunchedEffect
            var before = withFrameNanos { it }
            var owed = 0f
            while (!run.world.settled) {
                val now = withFrameNanos { it }
                owed = min(owed + (now - before) / 1e9f, 3f * HeapWorld.DT)
                before = now
                var steps = 0
                while (owed >= HeapWorld.DT) {
                    owed -= HeapWorld.DT
                    run.world.step()
                    steps++
                }
                if (steps > 0) keeper.picture++
            }
            keeper.awake = false
        }
        Box(Modifier.fillMaxSize().clipToBounds().pointerInput(heap) {
            val run = heap ?: return@pointerInput
            val world = run.world
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val start = down.position / density
                var grabbed: HeapBody? = null
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    val at = change.position / density
                    if (grabbed == null && change.positionChanged() &&
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        world.at(start.x, start.y)?.let { body ->
                            world.grab(body, start.x, start.y)
                            grabbed = body
                            keeper.stir()
                        }
                    }
                    grabbed?.let {
                        world.drag(at.x, at.y)
                        keeper.stir()
                        change.consume()
                    }
                    if (!change.pressed) {
                        if (grabbed != null) {
                            // A throw keeps the speed it was let go with, to the world's own limit.
                            world.release()
                            keeper.stir()
                        } else {
                            val body = world.at(start.x, start.y)
                            val place = if (body == null) -1 else world.bodies.indexOf(body)
                            run.items.getOrNull(place)?.let(onOpen)
                        }
                        change.consume()
                        break
                    }
                }
            }
        }) {
            heap?.let { run ->
                run.items.forEachIndexed { index, item ->
                    val latest = items.firstOrNull { it.key == item.key } ?: item
                    key(run.id, item.key) {
                        HeapCover(keeper, run.world.bodies[index], latest, index) { onOpen(latest) }
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(Riff050.Heap.floorLine)
            .drawBehind { drawRect(Brush.horizontalGradient(listOf(Color.Transparent, RiffColors.white.copy(alpha = Riff050.Heap.floorLineVeil), Color.Transparent))) })
    }
}

private const val DEGREES = 57.29578f

/** How far a faint shadow reaches beyond the cover, as a share of it, and how dark it is. */
private val SHADOWS = listOf(.07f to .10f, .035f to .14f, 0f to .2f)

@Composable
private fun HeapCover(keeper: HeapKeeper, body: HeapBody, item: EncoreItem, place: Int, onOpen: () -> Unit) {
    val size = body.size.dp
    val shape = if (body.ball) CircleShape else RoundedCornerShape(RiffRadius.artwork)
    val description = "${item.title}, ${encoreNumberText(item.listenedMs)}, ${place + 1}"
    Box(Modifier.size(size).graphicsLayer {
        keeper.picture
        translationX = body.x * density - this.size.width / 2
        translationY = body.y * density - this.size.height / 2
        rotationZ = body.angle * DEGREES
        alpha = if (body.y < -body.size) 0f else 1f
    }.drawBehind {
        keeper.picture
        val a = body.angle
        val thick = body.size * .035f + 2f
        val down = Offset(sin(a), cos(a)) * (thick * density)
        val corner = if (body.ball) this.size.width / 2 else RiffRadius.artwork.toPx()
        for ((share, alpha) in SHADOWS) {
            val out = share * body.size * density
            drawRoundRect(Color.Black.copy(alpha = alpha), down * 2.4f - Offset(out, out),
                Size(this.size.width + out * 2, this.size.height + out * 2), CornerRadius(corner + out))
        }
        drawRoundRect(RiffColors.ink, down, this.size, CornerRadius(corner))
    }.clip(shape).semantics {
        contentDescription = description
        onClick(label = "Open") { onOpen(); true }
    }.testTag("encore_heap_$place")) {
        Box(Modifier.matchParentSize().background(RiffColors.white.copy(alpha = RiffHome.placeholder)))
        item.artwork?.let { url ->
            Box(Modifier.matchParentSize().trackArtwork(encoreArtworkSong(item, url), requestPixels = 160))
        }
        if (item.kind == ENCORE_GENRE_KIND) {
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = Riff050.Heap.genreVeil)))))
            RiffText(item.title, style = RiffText.subtitle, color = RiffColors.white, maxLines = 2,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter).padding(RiffSpace.chipGap))
        }
    }
}
