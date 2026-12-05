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
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
internal const val LIVING_BACKDROP_ALPHA = .50f
private const val LIVING_VIDEO_MUTE_THRESHOLD = .99f

/**
 * Averages the 4 quadrants of the [grid] × [grid] [deck] mesh (already [deckTone]-adjusted) into 4 ARGB anchor
 * colours for the Living Backdrop. Zero extra bitmap reads.
 */
internal fun quadrantAnchors(deck: IntArray, grid: Int = BACKDROP_GRID): IntArray {
    val out = IntArray(4)
    if (deck.size < grid * grid || grid < 2) {
        val fallback = deck.firstOrNull() ?: 0xFF141820.toInt()
        out.fill(fallback)
        return out
    }
    val half = grid / 2
    fun average(r0: Int, r1: Int, c0: Int, c1: Int): Int {
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        for (row in r0 until r1) for (col in c0 until c1) {
            val p = deck[row * grid + col]
            r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF; n++
        }
        val d = n.coerceAtLeast(1)
        return (0xFF shl 24) or ((r / d).toInt() shl 16) or ((g / d).toInt() shl 8) or (b / d).toInt()
    }
    out[0] = average(0, half, 0, half)
    out[1] = average(0, half, half, grid)
    out[2] = average(half, grid, 0, half)
    out[3] = average(half, grid, half, grid)
    return out
}

/** Pure frame-clock gate: 0 fps when disabled, reduced motion, power saver, paused, dragging, queue open, or video active. */
internal fun livingBackdropShouldRun(
    enabled: Boolean,
    reducedMotion: Boolean,
    powerSave: Boolean,
    playing: Boolean,
    dragging: Boolean,
    queueOpen: Boolean,
    videoAlpha: Float,
): Boolean = enabled && !reducedMotion && !powerSave && playing && !dragging && !queueOpen && videoAlpha < LIVING_VIDEO_MUTE_THRESHOLD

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

    fun visibility(): Float {
        if (!enabledProvider() || reducedProvider() || powerSaveProvider()) return 0f
        return (1f - videoAlphaProvider().coerceIn(0f, 1f)).coerceIn(0f, 1f)
    }

    fun pulse(): Float = pulseProvider().coerceIn(0f, 1f)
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
    val coveredByVideo by remember(videoAlpha) { derivedStateOf { videoAlpha() >= LIVING_VIDEO_MUTE_THRESHOLD } }
    val active = livingBackdropShouldRun(
        enabled = preferences.livingBackdrop,
        reducedMotion = motion.reduced,
        powerSave = powerSave,
        playing = playing,
        dragging = dragging,
        queueOpen = queueOpen,
        videoAlpha = if (coveredByVideo) 1f else 0f,
    )
    val pulse = Edition.rememberArtworkPulse(active = active, remote = remote)
    val state = remember(preferences, motion, videoAlpha, pulse) {
        LivingBackdropState(
            enabledProvider = { preferences.livingBackdrop },
            reducedProvider = { motion.reduced },
            powerSaveProvider = { powerSave },
            videoAlphaProvider = videoAlpha,
            pulseProvider = pulse,
        )
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, active) {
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

/** Draws the living colour mesh over [PlayerBackdropImages.mesh] and underneath [PlayerBackdropImages.blurred] & scrims. */
internal fun DrawScope.drawLivingBackdrop(anchors: IntArray, state: LivingBackdropState, alpha: Float) {
    if (anchors.size < 4 || alpha <= 0.001f) return
    val vis = state.visibility() * alpha * LIVING_BACKDROP_ALPHA
    if (vis <= 0.001f) return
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
        val PERIODS = floatArrayOf(17f, 23f, 29f, 37f)
        val PHASE_OFFSETS = floatArrayOf(0f, 1.57f, 3.14f, 4.71f)
        val BASE_X = floatArrayOf(0.28f, 0.72f, 0.30f, 0.70f)
        val BASE_Y = floatArrayOf(0.32f, 0.36f, 0.74f, 0.78f)
        val FREQ_Y = floatArrayOf(1.13f, 0.89f, 1.27f, 0.79f)
    }
}

/** API 33+ AGSL Gaussian-lobe liquid colour mesh, loaded only on Android 13+. */
@RequiresApi(33)
internal class LivingMeshShader {
    private val shader = RuntimeShader(LIVING_MESH_AGSL)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = this@LivingMeshShader.shader }

    fun draw(canvas: android.graphics.Canvas, width: Float, height: Float, phaseSec: Float, pulse: Float, anchors: IntArray, alpha: Float) {
        if (width <= 0f || height <= 0f) return
        shader.setFloatUniform("uSize", width, height)
        shader.setFloatUniform("uPhase", phaseSec)
        shader.setFloatUniform("uPulse", pulse)
        setColorUniform("uColor0", anchors[0])
        setColorUniform("uColor1", anchors[1])
        setColorUniform("uColor2", anchors[2])
        setColorUniform("uColor3", anchors[3])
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

    half4 main(float2 coord) {
        float2 uv = coord / max(uSize, float2(1.0));
        float warpX = 0.04 * cos(uv.y * 4.5 + uPhase * 0.25);
        float warpY = 0.04 * sin(uv.x * 4.0 - uPhase * 0.21);
        float2 p = uv + float2(warpX, warpY);

        float spread = 1.0 + 0.14 * uPulse;
        float invR = 3.2 / (spread * spread);

        float2 c0 = float2(0.28 + 0.22 * cos(uPhase * 0.37), 0.32 + 0.20 * sin(uPhase * 0.42));
        float2 c1 = float2(0.72 + 0.22 * cos(uPhase * 0.27 + 1.57), 0.36 + 0.20 * sin(uPhase * 0.24 + 1.57));
        float2 c2 = float2(0.30 + 0.22 * cos(uPhase * 0.22 + 3.14), 0.74 + 0.20 * sin(uPhase * 0.28 + 3.14));
        float2 c3 = float2(0.70 + 0.22 * cos(uPhase * 0.17 + 4.71), 0.78 + 0.20 * sin(uPhase * 0.13 + 4.71));

        float w0 = lobe(p, c0, invR);
        float w1 = lobe(p, c1, invR);
        float w2 = lobe(p, c2, invR);
        float w3 = lobe(p, c3, invR);
        float sum = max(w0 + w1 + w2 + w3, 0.001);
        float3 col = (uColor0 * w0 + uColor1 * w1 + uColor2 * w2 + uColor3 * w3) / sum;
        return half4(half3(col), 1.0);
    }
"""
