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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal const val LIVING_BACKDROP_FRAME_MS = 33L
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
    for (i in 0 until 4) for (j in i + 1 until 4) {
        val d = colorDistSq(out[i], out[j])
        if (d > maxSpread) maxSpread = d
    }
    if (maxSpread >= 6_400) return out // Already well-separated (>= 80 RGB Euclidean).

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
    return picked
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

/** Holds draw-phase animation state and reusable native painters for [drawLivingBackdrop]. */
internal class LivingBackdropState(
    private val enabledProvider: () -> Boolean,
    private val reducedProvider: () -> Boolean,
    private val powerSaveProvider: () -> Boolean,
    private val videoAlphaProvider: () -> Float,
    private val pulseProvider: () -> Float,
) {
    val phase = mutableFloatStateOf(0f)
    internal var shaderRenderer: Any? = null
    internal val lissajous = LissajousBackdropPainter()

    // The wash's palette travels between covers instead of switching on the frame the new backdrop arrives.
    private val anchorsFrom = IntArray(4)
    private val anchorsTo = IntArray(4)
    private val anchorsNow = IntArray(4)
    private var anchorsStartMs = 0L
    private var anchorsReady = false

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
        enabled = preferences.livingBackdrop,
        reducedMotion = motion.reduced,
        powerSave = powerSave,
        playing = playing,
        dragging = dragging,
        queueOpen = queueOpen,
    )
    val pulse = Edition.rememberArtworkPulse(active = active, remote = remote)
    val latestPreferences by rememberUpdatedState(preferences)
    val latestMotion by rememberUpdatedState(motion)
    val latestPowerSave by rememberUpdatedState(powerSave)
    val latestVideoAlpha by rememberUpdatedState(videoAlpha)
    val latestPulse by rememberUpdatedState(pulse)
    // Keep one stable state instance across recompositions so phase never resets or decouples from the frame loop.
    val state = remember {
        LivingBackdropState(
            enabledProvider = { latestPreferences.livingBackdrop },
            reducedProvider = { latestMotion.reduced },
            powerSaveProvider = { latestPowerSave },
            videoAlphaProvider = { latestVideoAlpha() },
            pulseProvider = { latestPulse() },
        )
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, active, state) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) {
                val now = withFrameMillis { it }
                if (last == 0L) {
                    last = now
                    continue
                }
                val dt = now - last
                if (dt < LIVING_BACKDROP_FRAME_MS) continue
                last = now
                val stepSec = (dt.coerceAtMost(100L) / 1000f) * (1f + 0.85f * state.pulse())
                state.phase.floatValue = (state.phase.floatValue + stepSec) % 3600f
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
internal fun DrawScope.drawLivingBackdrop(state: LivingBackdropState, alpha: Float) {
    if (!state.hasAnchors() || alpha <= 0.001f) return
    val vis = state.visibility() * alpha * LIVING_BACKDROP_ALPHA
    if (vis <= 0.001f) return
    val anchors = state.anchors()
    val phase = state.phase.floatValue
    val pulse = state.pulse()
    val canvas = drawContext.canvas.nativeCanvas
    if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated) {
        val renderer = (state.shaderRenderer as? LivingMeshShader) ?: LivingMeshShader().also { state.shaderRenderer = it }
        renderer.draw(canvas, size.width, size.height, phase, pulse, anchors, vis)
    } else {
        state.lissajous.draw(canvas, size.width, size.height, phase, pulse, anchors, vis)
    }
}

/** Zero-allocation API 30–32 (and software-canvas) radial Lissajous fallback using pre-allocated shaders & matrices. */
internal class LissajousBackdropPainter {
    private val cachedColors = IntArray(4)
    private var initialized = false
    private val shaders = arrayOfNulls<RadialGradient>(4)
    private val paints = Array(4) { Paint(Paint.ANTI_ALIAS_FLAG) }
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

    fun draw(canvas: android.graphics.Canvas, width: Float, height: Float, phaseSec: Float, pulse: Float, anchors: IntArray, alpha: Float) {
        if (width <= 0f || height <= 0f) return
        ensureShaders(anchors)
        val paintAlpha = (alpha * 255f).toInt().coerceIn(0, 255)
        val baseRadius = maxOf(width, height) * (0.58f + 0.14f * pulse)
        val twoPi = (2.0 * PI).toFloat()
        for (i in 0 until 4) {
            val period = PERIODS[i]
            val angle = (phaseSec / period) * twoPi + PHASE_OFFSETS[i]
            val cx = width * (BASE_X[i] + 0.22f * cos(angle))
            val cy = height * (BASE_Y[i] + 0.20f * sin(angle * FREQ_Y[i]))
            val m = matrices[i]
            m.reset()
            m.setScale(baseRadius, baseRadius)
            m.postTranslate(cx, cy)
            val grad = shaders[i] ?: continue
            grad.setLocalMatrix(m)
            paints[i].shader = grad
            paints[i].alpha = paintAlpha
            canvas.drawRect(0f, 0f, width, height, paints[i])
        }
    }

    private companion object {
        val PERIODS = floatArrayOf(8f, 11f, 14f, 17f)
        val PHASE_OFFSETS = floatArrayOf(0f, 1.57f, 3.14f, 4.71f)
        val BASE_X = floatArrayOf(0.24f, 0.76f, 0.28f, 0.74f)
        val BASE_Y = floatArrayOf(0.56f, 0.52f, 0.86f, 0.88f)
        val FREQ_Y = floatArrayOf(1.13f, 0.89f, 1.27f, 0.79f)
    }
}

/** API 33+ AGSL Gaussian-lobe liquid colour mesh, loaded only on Android 13+. */
@RequiresApi(33)
internal class LivingMeshShader {
    private val shader = RuntimeShader(LIVING_MESH_AGSL)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(canvas: android.graphics.Canvas, width: Float, height: Float, phaseSec: Float, pulse: Float, anchors: IntArray, alpha: Float) {
        if (width <= 0f || height <= 0f) return
        shader.setFloatUniform("uSize", width, height)
        shader.setFloatUniform("uPhase", phaseSec)
        shader.setFloatUniform("uPulse", pulse)
        setColorUniform("uColor0", anchors[0])
        setColorUniform("uColor1", anchors[1])
        setColorUniform("uColor2", anchors[2])
        setColorUniform("uColor3", anchors[3])
        // Re-bind shader after uniform updates so HWUI/Skia always snapshots the fresh phase uniform.
        paint.shader = shader
        paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, width, height, paint)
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
    uniform float uPulse;
    uniform float3 uColor0;
    uniform float3 uColor1;
    uniform float3 uColor2;
    uniform float3 uColor3;

    float lobe(float2 uv, float2 center, float invRadiusSq) {
        float2 d = uv - center;
        return exp(-dot(d, d) * invRadiusSq);
    }

    float3 lift(float3 c, float boost) {
        float lum = dot(c, float3(0.299, 0.587, 0.114));
        float3 sat = mix(float3(lum), c, 1.35);
        return clamp(sat * boost, 0.0, 0.92);
    }

    half4 main(float2 coord) {
        float2 uv = coord / max(uSize, float2(1.0));
        float warpX = 0.11 * cos(uv.y * 4.2 + uPhase * 0.62) + 0.04 * sin(uv.x * 5.0 - uPhase * 0.41);
        float warpY = 0.11 * sin(uv.x * 3.8 - uPhase * 0.53) + 0.04 * cos(uv.y * 4.6 + uPhase * 0.37);
        float2 p = uv + float2(warpX, warpY);

        float spread = 1.0 + 0.18 * uPulse;
        float invR = 6.2 / (spread * spread);

        // Orbit localized colour pools across the visible lower deck (0.45..1.0) and upper seam.
        float2 c0 = float2(0.24 + 0.34 * cos(uPhase * 0.68), 0.56 + 0.24 * sin(uPhase * 0.79));
        float2 c1 = float2(0.76 + 0.34 * cos(uPhase * 0.54 + 1.57), 0.54 + 0.24 * sin(uPhase * 0.49 + 1.57));
        float2 c2 = float2(0.28 + 0.34 * cos(uPhase * 0.46 + 3.14), 0.84 + 0.22 * sin(uPhase * 0.58 + 3.14));
        float2 c3 = float2(0.74 + 0.34 * cos(uPhase * 0.38 + 4.71), 0.86 + 0.22 * sin(uPhase * 0.34 + 4.71));

        float w0 = lobe(p, c0, invR);
        float w1 = lobe(p, c1, invR);
        float w2 = lobe(p, c2, invR);
        float w3 = lobe(p, c3, invR);

        float3 avgCol = (uColor0 + uColor1 + uColor2 + uColor3) * 0.25;
        float3 baseCol = avgCol * 0.26;
        float boost = 1.18 + 0.22 * uPulse;
        float3 accum = baseCol
            + lift(uColor0, boost) * (w0 * 1.15)
            + lift(uColor1, boost) * (w1 * 1.15)
            + lift(uColor2, boost) * (w2 * 1.15)
            + lift(uColor3, boost) * (w3 * 1.15);
        float norm = 1.0 + 0.62 * (w0 + w1 + w2 + w3);
        float3 col = clamp(accum / norm, 0.0, 0.90);
        return half4(half3(col), 1.0);
    }
"""
