package com.musicglass.personal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal const val LIVING_BACKDROP_FRAME_MS = 49L
/**
 * After each step the clock sleeps this long before it asks for a frame again. Waiting frame by frame woke the main
 * thread on every vsync (120 times a second on a 120 Hz panel) to draw 20; sleeping first, the next frame that comes
 * is the one to draw on at 60, 90, and 120 Hz. Slow 6–13 s orbits stay fluid at 20 fps while preventing 67 fps double-
 * rendering beats against 30 fps animated covers.
 */
internal const val LIVING_BACKDROP_SLEEP_MS = LIVING_BACKDROP_FRAME_MS - 4
internal const val LIVING_BACKDROP_ALPHA = .92f
/** How long the wash takes to travel from the last cover's palette to the new one (the artwork palette's fade). */
internal val LIVING_ANCHOR_FADE_MS = GlassMotion.artworkMs.toLong()

/**
 * Eases [from] toward [to] into [out], per channel. Used while the wash changes cover so the palette never jumps;
 * allocation-free, so it can run on every frame of the transition.
 */
internal fun mixLivingAnchors(from: IntArray, to: IntArray, t: Float, out: IntArray) {
    val p = t.coerceIn(0f, 1f)
    val eased = p * p * (3f - 2f * p)
    for (i in 0 until 4) {
        fun channel(shift: Int): Int {
            val a = (from[i] shr shift) and 0xFF
            val b = (to[i] shr shift) and 0xFF
            return (a + (b - a) * eased + .5f).toInt().coerceIn(0, 255)
        }
        out[i] = (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}

/**
 * Extracts 4 distinct ARGB anchor colours from the [grid] × [grid] [deck] mesh (already [deckTone]-adjusted).
 * Uses quadrant representatives when the quadrants already contrast well, and falls back to greedy farthest-colour
 * selection across all cells when quadrants average out, while keeping monochrome covers monochrome.
 */
internal fun quadrantAnchors(deck: IntArray, grid: Int = BACKDROP_GRID): IntArray {
    val out = IntArray(4)
    if (deck.size < grid * grid || grid < 2) {
        val fallback = deck.firstOrNull() ?: 0xFF141820.toInt()
        out.fill(fallback)
        return out
    }
    val half = grid / 2
    fun representative(r0: Int, r1: Int, c0: Int, c1: Int): Int {
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        var vivid = deck[r0 * grid + c0]; var bestChroma = -1
        for (row in r0 until r1) for (col in c0 until c1) {
            val p = deck[row * grid + col]
            val pr = (p shr 16) and 0xFF; val pg = (p shr 8) and 0xFF; val pb = p and 0xFF
            r += pr; g += pg; b += pb; n++
            val chroma = maxOf(pr, pg, pb) - minOf(pr, pg, pb)
            if (chroma > bestChroma) { bestChroma = chroma; vivid = p }
        }
        val d = n.coerceAtLeast(1)
        val mr = (r / d).toInt(); val mg = (g / d).toInt(); val mb = (b / d).toInt()
        val vr = (vivid shr 16) and 0xFF; val vg = (vivid shr 8) and 0xFF; val vb = vivid and 0xFF
        val fr = (mr + vr) / 2; val fg = (mg + vg) / 2; val fb = (mb + vb) / 2
        return (0xFF shl 24) or (fr shl 16) or (fg shl 8) or fb
    }
    out[0] = representative(0, half, 0, half)
    out[1] = representative(0, half, half, grid)
    out[2] = representative(half, grid, 0, half)
    out[3] = representative(half, grid, half, grid)

    fun colorDistSq(a: Int, b: Int): Int {
        val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
        val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
        val db = (a and 0xFF) - (b and 0xFF)
        return dr * dr + dg * dg + db * db
    }
    var maxSpread = 0
    var totalSpread = 0L
    for (i in 0 until 4) for (j in i + 1 until 4) {
        val d = colorDistSq(out[i], out[j])
        if (d > maxSpread) maxSpread = d
        totalSpread += d
    }
    if (maxSpread >= 6_400 && totalSpread / 6L >= 3_600L) return out // Already 4 well-separated colours.

    // Greedy farthest-colour selection across all cells so washed-out covers retain vivid distinct pools.
    val picked = IntArray(4)
    var seed = deck[0]; var bestChroma = -1
    for (p in deck) {
        val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
        val c = maxOf(r, g, b) - minOf(r, g, b)
        if (c > bestChroma) { bestChroma = c; seed = p }
    }
    picked[0] = seed
    for (k in 1 until 4) {
        var best = seed; var bestMinDist = -1
        for (p in deck) {
            var minDist = Int.MAX_VALUE
            for (prev in 0 until k) {
                val d = colorDistSq(p, picked[prev])
                if (d < minDist) minDist = d
            }
            if (minDist > bestMinDist) { bestMinDist = minDist; best = p }
        }
        picked[k] = best
    }
    return harmonizeLivingAnchors(picked)
}

/**
 * Ensures the 4 living-backdrop anchors have enough hue/tonal separation to drift visibly even on
 * single-colour or monochrome covers, while preserving multi-colour palettes untouched.
 */
internal fun harmonizeLivingAnchors(anchors: IntArray): IntArray {
    if (anchors.size < 4) return anchors
    fun colorDistSq(a: Int, b: Int): Int {
        val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
        val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
        val db = (a and 0xFF) - (b and 0xFF)
        return dr * dr + dg * dg + db * db
    }
    var maxSpread = 0
    var totalSpread = 0L
    for (i in 0 until 4) for (j in i + 1 until 4) {
        val d = colorDistSq(anchors[i], anchors[j])
        if (d > maxSpread) maxSpread = d
        totalSpread += d
    }
    if (maxSpread >= 6_400 && totalSpread / 6L >= 3_600L) return anchors

    val base = anchors[0]
    val hsl = argbToHsl(base)
    val h = hsl[0]; val s = hsl[1]; val l = hsl[2]
    val out = IntArray(4)

    if (s < 0.12f) {
        // Monochrome / near-achromatic cover: spread across 4 cohesive luminance tones (no invented rainbow hues).
        val tintS = s.coerceAtMost(0.08f)
        val levels = when {
            l < 0.30f -> floatArrayOf(0.11f, 0.30f, 0.05f, 0.21f)
            l > 0.70f -> floatArrayOf(0.84f, 0.58f, 0.92f, 0.70f)
            else -> floatArrayOf(l, (l + 0.20f).coerceAtMost(0.84f), (l - 0.20f).coerceAtLeast(0.09f), (l + 0.09f).coerceAtMost(0.76f))
        }
        for (i in 0 until 4) out[i] = hslToArgb(h, tintS, levels[i])
        return out
    }

    // Chromatic single-colour cover: keep the authentic hue and derive analogous + tonal companions.
    val baseL = l.coerceIn(0.18f, 0.76f)
    val highL = if (l > 0.68f) (l + 0.08f).coerceAtMost(0.86f) else (baseL + 0.17f).coerceAtMost(0.78f)
    val deepL = if (l > 0.68f) (l - 0.26f).coerceAtLeast(0.24f) else (baseL * 0.54f).coerceIn(0.08f, 0.44f)
    val midL = if (l > 0.68f) (l - 0.14f).coerceAtLeast(0.36f) else (baseL * 0.84f + 0.05f).coerceIn(0.15f, 0.64f)

    out[0] = hslToArgb(h, s.coerceIn(0.22f, 0.95f), baseL)
    out[1] = hslToArgb((h + 28f) % 360f, (s * 1.14f).coerceIn(0.28f, 0.96f), highL)
    out[2] = hslToArgb((h + 332f) % 360f, (s * 1.18f).coerceIn(0.26f, 0.96f), deepL)
    // Preserve a genuinely distinct secondary cover colour if present; otherwise add a rich analogous ribbon.
    val distinctSecondary = anchors.drop(1).maxByOrNull { colorDistSq(it, base) }?.takeIf { colorDistSq(it, base) >= 3_600 }
    out[3] = distinctSecondary ?: hslToArgb((h + 46f) % 360f, (s * 1.08f).coerceIn(0.24f, 0.92f), midL)
    return out
}

private fun argbToHsl(argb: Int): FloatArray {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b); val min = minOf(r, g, b)
    val d = max - min
    val l = (max + min) * 0.5f
    val s = if (d < 1e-5f) 0f else d / (1f - kotlin.math.abs(2f * l - 1f)).coerceAtLeast(1e-5f)
    val h = when {
        d < 1e-5f -> 0f
        max == r -> 60f * (((g - b) / d) % 6f)
        max == g -> 60f * (((b - r) / d) + 2f)
        else -> 60f * (((r - g) / d) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return floatArrayOf(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
}

private fun hslToArgb(hDeg: Float, s: Float, l: Float): Int {
    val h = ((hDeg % 360f) + 360f) % 360f
    val sat = s.coerceIn(0f, 1f); val lum = l.coerceIn(0f, 1f)
    val c = (1f - kotlin.math.abs(2f * lum - 1f)) * sat
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = lum - c * 0.5f
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val ri = ((r1 + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    val gi = ((g1 + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    val bi = ((b1 + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
}

/** Pure frame-clock gate: 0 fps when disabled, reduced motion, power saver, paused, dragging, or queue open. */
internal fun livingBackdropShouldRun(
    enabled: Boolean,
    reducedMotion: Boolean,
    powerSave: Boolean,
    playing: Boolean,
    dragging: Boolean,
    queueOpen: Boolean,
    videoAlpha: Float = 0f,
): Boolean = enabled && !reducedMotion && !powerSave && playing && !dragging && !queueOpen

/** Where the colours were when the player was last seen, so one opened again goes on from there. */
private var lastLivingPhase = 0f

/** Holds draw-phase animation state and reusable native painters for [drawLivingBackdrop]. */
internal class LivingBackdropState(
    private val enabledProvider: () -> Boolean,
    private val reducedProvider: () -> Boolean,
    private val powerSaveProvider: () -> Boolean,
    private val videoAlphaProvider: () -> Float,
    private val pulseProvider: () -> Float,
    startPhase: Float = 0f,
) {
    val phase = mutableFloatStateOf(startPhase)
    internal var shaderRenderer: Any? = null
    internal val lissajous = LissajousBackdropPainter()

    // The wash's palette travels between covers instead of switching on the frame the new backdrop arrives.
    private val anchorsFrom = IntArray(4)
    private val anchorsTo = IntArray(4)
    private val anchorsNow = IntArray(4)
    private var anchorsStartMs = 0L
    // Read while drawing: the first palette must draw the backdrop again, whenever it comes.
    private var anchorsReady by mutableStateOf(false)

    fun visibility(): Float {
        if (!enabledProvider() || reducedProvider() || powerSaveProvider()) return 0f
        // Stay gently alive in the lower deck even when an animated cover plays in the top half.
        val v = videoAlphaProvider().coerceIn(0f, 1f)
        return 1f - 0.15f * v
    }

    fun pulse(): Float = pulseProvider().coerceIn(0f, 1f)

    fun hasAnchors(): Boolean = anchorsReady

    /** The four colours the wash is drawn with now: the last cover's palette, easing into the new one. */
    fun anchors(nowMs: Long = SystemClock.uptimeMillis()): IntArray {
        if (!anchorsReady) return anchorsNow
        val elapsed = nowMs - anchorsStartMs
        if (elapsed >= LIVING_ANCHOR_FADE_MS) return anchorsTo
        mixLivingAnchors(anchorsFrom, anchorsTo, elapsed / LIVING_ANCHOR_FADE_MS.toFloat(), anchorsNow)
        return anchorsNow
    }

    /**
     * Points the wash at the cover that has just arrived. The first palette is taken at once; later ones ease from
     * wherever the current transition is, so a quick skip past several covers never jumps back through old colours.
     */
    fun setTargetAnchors(target: IntArray?) {
        if (target == null || target.size < 4) return
        val now = SystemClock.uptimeMillis()
        if (!anchorsReady) {
            target.copyInto(anchorsFrom)
            target.copyInto(anchorsTo)
            anchorsStartMs = now
            anchorsReady = true
            return
        }
        if (target.contentEquals(anchorsTo)) return
        anchors(now).copyInto(anchorsFrom)
        target.copyInto(anchorsTo)
        anchorsStartMs = now
    }
}

@Composable
internal fun rememberPowerSaveMode(): Boolean {
    val context = LocalContext.current
    val pm = remember(context) { context.getSystemService(PowerManager::class.java) }
    var powerSave by remember(pm) { mutableStateOf(pm?.isPowerSaveMode == true) }
    DisposableEffect(context, pm) {
        if (pm == null) return@DisposableEffect onDispose {}
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                powerSave = pm.isPowerSaveMode
            }
        }
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else @Suppress("DEPRECATION") context.registerReceiver(receiver, filter)
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return powerSave
}

/**
 * Owns the 30 fps frame clock and optional Riff+ bass pulse for [PlayerBackdrop].
 * Schedules 0 frames/sec whenever paused, reduced motion, power saver, dragging, queue open, or covered by video.
 */
@Composable
internal fun rememberLivingBackdropState(
    playing: Boolean,
    remote: Boolean,
    dragging: Boolean,
    queueOpen: Boolean,
    videoAlpha: () -> Float = { 0f },
): LivingBackdropState {
    val preferences = LocalAccessibilitySettings.current
    val motion = LocalMotionPolicy.current
    val powerSave = rememberPowerSaveMode()
    val active = livingBackdropShouldRun(
        enabled = preferences.livingBackdrop && !preferences.lightEffects,
        reducedMotion = motion.reduced,
        powerSave = powerSave,
        playing = playing,
        dragging = dragging,
        queueOpen = queueOpen,
    )
    // No audio-reactive bass pulse: steady fluid colour shifting with zero throbbing.
    val latestPreferences by rememberUpdatedState(preferences)
    val latestMotion by rememberUpdatedState(motion)
    val latestPowerSave by rememberUpdatedState(powerSave)
    val latestVideoAlpha by rememberUpdatedState(videoAlpha)
    // Keep one stable state instance across recompositions so phase never resets or decouples from the frame loop.
    val state = remember {
        LivingBackdropState(
            enabledProvider = { latestPreferences.livingBackdrop && !latestPreferences.lightEffects },
            reducedProvider = { latestMotion.reduced },
            powerSaveProvider = { latestPowerSave },
            videoAlphaProvider = { latestVideoAlpha() },
            pulseProvider = { 0f },
            startPhase = lastLivingPhase,
        )
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, active, state) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) {
                val now = withFrameMillis { it }
                val dt = if (last == 0L) 0L else now - last
                if (last != 0L && dt < LIVING_BACKDROP_FRAME_MS) continue
                last = now
                if (dt > 0L) { state.phase.floatValue = (state.phase.floatValue + dt.coerceAtMost(100L) / 1000f) % 3600f; lastLivingPhase = state.phase.floatValue }
                delay(LIVING_BACKDROP_SLEEP_MS)
            }
        }
    }
    return state
}

/**
 * Draws the living colour mesh over [PlayerBackdropImages.mesh] and underneath the blurred cover's scrims. Called
 * once per frame: the palette in [LivingBackdropState] is the one animated transition shared by both covers, so the
 * outgoing and incoming backdrops can never paint two differently-timed washes over each other.
 */
internal fun DrawScope.drawLivingBackdrop(state: LivingBackdropState, alpha: Float, startY: Float = 0f) {
    if (!state.hasAnchors() || alpha <= 0.001f) return
    val vis = state.visibility() * alpha * LIVING_BACKDROP_ALPHA
    if (vis <= 0.001f) return
    val anchors = state.anchors()
    val phase = state.phase.floatValue
    val pulse = state.pulse()
    val canvas = drawContext.canvas.nativeCanvas
    if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated) {
        val renderer = (state.shaderRenderer as? LivingMeshShader) ?: LivingMeshShader().also { state.shaderRenderer = it }
        renderer.draw(canvas, size.width, size.height, phase, pulse, anchors, vis, startY)
    } else {
        state.lissajous.draw(canvas, size.width, size.height, phase, pulse, anchors, vis, startY)
    }
}

/** Zero-allocation API 30–32 (and software-canvas) radial Lissajous fallback using pre-allocated shaders & matrices. */
internal class LissajousBackdropPainter {
    private val cachedColors = IntArray(4)
    private var initialized = false
    private val shaders = arrayOfNulls<RadialGradient>(4)
    private val paints = Array(4) { Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG) }
    private val matrices = Array(4) { Matrix() }

    private fun ensureShaders(anchors: IntArray) {
        if (initialized && cachedColors[0] == anchors[0] && cachedColors[1] == anchors[1] &&
            cachedColors[2] == anchors[2] && cachedColors[3] == anchors[3]) return
        initialized = true
        for (i in 0 until 4) {
            val argb = anchors[i]
            cachedColors[i] = argb
            val edge = argb and 0x00FFFFFF
            val mid = (argb and 0x00FFFFFF) or (0x88 shl 24)
            val grad = RadialGradient(0f, 0f, 1f, intArrayOf(argb, mid, edge), floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP)
            shaders[i] = grad
            paints[i].shader = grad
        }
    }

    fun draw(canvas: android.graphics.Canvas, width: Float, height: Float, phaseSec: Float, pulse: Float, anchors: IntArray, alpha: Float, startY: Float = 0f) {
        if (width <= 0f || height <= 0f) return
        val top = startY.coerceIn(0f, height)
        if (top >= height) return
        ensureShaders(anchors)
        val paintAlpha = (alpha * 255f).toInt().coerceIn(0, 255)
        // Steady radius with wider, faster orbits: noticeable colour shifting with zero throbbing.
        val baseRadius = maxOf(width, height) * 0.62f
        val twoPi = (2.0 * PI).toFloat()
        for (i in 0 until 4) {
            val period = PERIODS[i]
            val angle = (phaseSec / period) * twoPi + PHASE_OFFSETS[i]
            val cx = width * (BASE_X[i] + 0.30f * cos(angle))
            val cy = height * (BASE_Y[i] + 0.26f * sin(angle * FREQ_Y[i]))
            val m = matrices[i]
            m.reset()
            m.setScale(baseRadius, baseRadius)
            m.postTranslate(cx, cy)
            val grad = shaders[i] ?: continue
            grad.setLocalMatrix(m)
            paints[i].shader = grad
            paints[i].alpha = paintAlpha
            canvas.drawRect(0f, top, width, height, paints[i])
        }
    }

    private companion object {
        val PERIODS = floatArrayOf(6.0f, 8.2f, 10.5f, 13.0f)
        val PHASE_OFFSETS = floatArrayOf(0f, 1.57f, 3.14f, 4.71f)
        val BASE_X = floatArrayOf(0.48f, 0.52f, 0.46f, 0.54f)
        val BASE_Y = floatArrayOf(0.60f, 0.58f, 0.80f, 0.82f)
        val FREQ_Y = floatArrayOf(1.13f, 0.89f, 1.27f, 0.79f)
    }
}

/** API 33+ AGSL Gaussian-lobe liquid colour mesh, loaded only on Android 13+. */
@RequiresApi(33)
internal class LivingMeshShader {
    private val shader = RuntimeShader(LIVING_MESH_AGSL)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    fun draw(canvas: android.graphics.Canvas, width: Float, height: Float, phaseSec: Float, pulse: Float, anchors: IntArray, alpha: Float, startY: Float = 0f) {
        if (width <= 0f || height <= 0f) return
        val top = startY.coerceIn(0f, height)
        if (top >= height) return
        shader.setFloatUniform("uSize", width, height)
        shader.setFloatUniform("uPhase", phaseSec)
        setColorUniform("uColor0", anchors[0])
        setColorUniform("uColor1", anchors[1])
        setColorUniform("uColor2", anchors[2])
        setColorUniform("uColor3", anchors[3])
        // Re-bind shader after uniform updates so HWUI/Skia always snapshots the fresh phase uniform.
        paint.shader = shader
        paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, top, width, height, paint)
    }

    private fun setColorUniform(name: String, argb: Int) {
        shader.setFloatUniform(
            name,
            ((argb shr 16) and 0xFF) / 255f,
            ((argb shr 8) and 0xFF) / 255f,
            (argb and 0xFF) / 255f,
        )
    }
}

internal const val LIVING_MESH_AGSL = """
    uniform float2 uSize;
    uniform float uPhase;
    uniform float3 uColor0;
    uniform float3 uColor1;
    uniform float3 uColor2;
    uniform float3 uColor3;

    float lobe(float2 uv, float2 center, float invRadiusSq) {
        float2 d = uv - center;
        return exp(-dot(d, d) * invRadiusSq);
    }

    float3 lift(float3 c) {
        float lum = dot(c, float3(0.299, 0.587, 0.114));
        float3 sat = mix(float3(lum), c, 1.48);
        return clamp(sat * 1.16, 0.0, 0.92);
    }

    float ditherNoise(float2 coord) {
        float n = fract(52.9829189 * fract(dot(coord, float2(0.06711056, 0.00583715))));
        return (n - 0.5) / 255.0;
    }

    half4 main(float2 coord) {
        float2 uv = coord / max(uSize, float2(1.0));
        // Noticeable fluid domain-warped colour drift without any brightness pulsing or throbbing.
        float warpX = 0.15 * cos(uv.y * 3.9 + uPhase * 0.88) + 0.06 * sin(uv.x * 4.6 - uPhase * 0.61);
        float warpY = 0.15 * sin(uv.x * 3.6 - uPhase * 0.76) + 0.06 * cos(uv.y * 4.3 + uPhase * 0.54);
        float2 p = uv + float2(warpX, warpY);

        float invR = 5.4;

        // Wide colour pools sweeping smoothly across the lower deck and upper seam.
        float2 c0 = float2(0.50 + 0.44 * cos(uPhase * 0.92), 0.64 + 0.28 * sin(uPhase * 1.07));
        float2 c1 = float2(0.50 + 0.44 * cos(uPhase * 0.74 + 1.57), 0.62 + 0.28 * sin(uPhase * 0.68 + 1.57));
        float2 c2 = float2(0.50 + 0.44 * cos(uPhase * 0.64 + 3.14), 0.80 + 0.24 * sin(uPhase * 0.82 + 3.14));
        float2 c3 = float2(0.50 + 0.44 * cos(uPhase * 0.54 + 4.71), 0.78 + 0.24 * sin(uPhase * 0.51 + 4.71));

        float w0 = lobe(p, c0, invR);
        float w1 = lobe(p, c1, invR);
        float w2 = lobe(p, c2, invR);
        float w3 = lobe(p, c3, invR);

        float3 l0 = lift(uColor0);
        float3 l1 = lift(uColor1);
        float3 l2 = lift(uColor2);
        float3 l3 = lift(uColor3);
        float3 avgCol = (l0 + l1 + l2 + l3) * 0.25;

        // Constant-energy normalized blend: hues shift vividly while overall luminance stays completely steady.
        float baseW = 0.12;
        float wSum = baseW + w0 + w1 + w2 + w3;
        float3 col = (avgCol * baseW + l0 * w0 + l1 * w1 + l2 * w2 + l3 * w3) / wSum;
        col = clamp(col + ditherNoise(coord), 0.0, 0.90);
        return half4(half3(col), 1.0);
    }
"""
