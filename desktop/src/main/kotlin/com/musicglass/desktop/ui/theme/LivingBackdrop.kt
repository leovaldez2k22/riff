package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder

/**
 * T5.1: the living player backdrop. The phone's `LivingBackdrop.kt` and `PlayerBackdrop.kt` are the design; this ports
 * their palette math, crossfade and SkSL mesh to desktop's Skia canvas.
 *
 * The backdrop ticks at 30 fps only while it can be seen. Paused playback, a minimised window, reduced motion, and an
 * animated cover that fills the hero slot (`videoCoverAlpha >= 0.99`) each stop the frame clock completely: no phase
 * updates, no composition, no draw. The shader reads Riff's own post-EQ audio pulse, never a microphone.
 */
internal const val LIVING_BACKDROP_FRAME_MS = 33L
/** Short of a frame, so the one after it is caught at 60 as well as at 144 refreshes a second. */
private const val LIVING_BACKDROP_SLEEP_MS = 22L
internal const val LIVING_BACKDROP_ALPHA = .92f
/** How long the wash takes to travel from the last cover's palette to the new one (the artwork palette's fade). */
internal val LIVING_ANCHOR_FADE_MS = GlassMotion.artworkMs.toLong()
/** How often the covered-by-video gate is re-checked while animation is paused; the gate itself schedules 0 fps. */
private const val LIVING_BACKDROP_GATE_MS = 250L
private const val LIVING_BACKDROP_VIDEO_COVERED = .99f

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
 * Extracts 4 distinct ARGB anchor colours from the [grid] × [grid] [deck] mesh (already `deckTone`-adjusted).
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

/** Pure frame-clock gate: 0 fps unless enabled, not reduced, visible, playing, and not covered by a video frame. */
internal fun livingBackdropShouldRun(
    enabled: Boolean,
    reducedMotion: Boolean,
    minimized: Boolean,
    playing: Boolean,
    videoAlpha: Float = 0f,
): Boolean = enabled && !reducedMotion && !minimized && playing && videoAlpha < LIVING_BACKDROP_VIDEO_COVERED

/** Holds draw-phase animation state and the reusable shader/fallback painters for [drawLivingBackdrop]. */
internal class LivingBackdropState(
    private val enabledProvider: () -> Boolean = { true },
    private val reducedProvider: () -> Boolean = { false },
    private val videoAlphaProvider: () -> Float = { 0f },
    private val pulseProvider: () -> Float = { 0f },
) {
    val phase = mutableFloatStateOf(0f)
    internal var renderer: LivingMeshRenderer? = null
    internal val fallback = LivingFallbackPainter()

    // The wash's palette travels between covers instead of switching on the frame the new backdrop arrives.
    private val anchorsFrom = IntArray(4)
    private val anchorsTo = IntArray(4)
    private val anchorsNow = IntArray(4)
    private var anchorsStartMs = 0L
    private var anchorsReady = false

    fun visibility(): Float {
        if (!enabledProvider() || reducedProvider()) return 0f
        val v = videoAlphaProvider().coerceIn(0f, 1f)
        // T5.1: a full-bleed video frame covers the wash; drawing it would only cost pixels and frames.
        if (v >= 0.99f) return 0f
        // Stay gently alive in the lower deck even when an animated cover plays in the top half.
        return 1f - 0.15f * v
    }

    fun pulse(): Float = pulseProvider().coerceIn(0f, 1f)

    fun hasAnchors(): Boolean = anchorsReady

    /** The four colours the wash is drawn with now: the last cover's palette, easing into the new one. */
    fun anchors(nowMs: Long = System.nanoTime() / 1_000_000L): IntArray {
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
        val now = System.nanoTime() / 1_000_000L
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

/**
 * Owns the 30 fps frame clock and the pulse hook for [drawLivingBackdrop]. It schedules 0 frames a second whenever
 * paused, reduced, minimised, or covered by an animated cover.
 */
@Composable
internal fun rememberLivingBackdropState(
    enabled: Boolean,
    playing: Boolean,
    minimized: Boolean = !LocalLyricsVisible.current,
    videoAlpha: () -> Float = { 0f },
    pulse: () -> Float = { 0f },
): LivingBackdropState {
    val motion = LocalMotionPolicy.current
    val active = enabled && !motion.reduced && !minimized && playing
    val latestEnabled by rememberUpdatedState(enabled)
    val latestReduced by rememberUpdatedState(motion.reduced)
    val latestVideoAlpha by rememberUpdatedState(videoAlpha)
    val latestPulse by rememberUpdatedState(pulse)
    val state = remember {
        LivingBackdropState(
            enabledProvider = { latestEnabled },
            reducedProvider = { latestReduced },
            videoAlphaProvider = { latestVideoAlpha() },
            pulseProvider = { latestPulse() },
        )
    }
    LaunchedEffect(active, state) {
        if (!active) return@LaunchedEffect
        var last = 0L
        while (true) {
            // 0 fps when an animated cover fills the hero slot: the clock is not asked for a frame at all, only a
            // cheap gate check every 250 ms.
            if (!livingBackdropShouldRun(latestEnabled, latestReduced, false, true, latestVideoAlpha())) {
                delay(LIVING_BACKDROP_GATE_MS) // motion: loop
                last = 0L
                continue
            }
            // Problem 8: asking for a frame draws the whole window, whether or not anything moved. The wait is spent asleep,
            // so the window is drawn as often as the colours move and not at every refresh of the screen.
            if (last != 0L) delay(LIVING_BACKDROP_SLEEP_MS) // motion: loop
            val now = withFrameMillis { it }
            if (last == 0L) {
                last = now
                continue
            }
            val dt = now - last
            if (dt < LIVING_BACKDROP_FRAME_MS) continue
            last = now
            // Owner #6: steady, un-throbbing swirl pace (no bass-pulse speed surges).
            val stepSec = (dt.coerceAtMost(100L) / 1000f) * 1.35f
            state.phase.floatValue = (state.phase.floatValue + stepSec) % 3600f
        }
    }
    return state
}

/**
 * Draws the living colour mesh over the static cover and underneath the legibility scrims. Called once per frame: the
 * palette in [LivingBackdropState] is the one animated transition shared by every drawing surface.
 */
internal fun DrawScope.drawLivingBackdrop(state: LivingBackdropState, alpha: Float) {
    if (!state.hasAnchors() || alpha <= 0.001f) return
    val vis = state.visibility() * alpha * LIVING_BACKDROP_ALPHA
    if (vis <= 0.001f) return
    val anchors = state.anchors()
    val phase = state.phase.floatValue
    val pulse = state.pulse()
    val native = state.renderer ?: LivingMeshRenderer.create()?.also { state.renderer = it }
    if (native != null) {
        var drawn = false
        drawIntoCanvas { canvas ->
            drawn = native.draw(canvas.nativeCanvas, size.width, size.height, phase, pulse, anchors, vis)
        }
        if (drawn) return
    }
    state.fallback.draw(this, size.width, size.height, phase, pulse, anchors, vis)
}

/** API 33+ AGSL Gaussian-lobe liquid colour mesh, ported to Skia's SkSL runtime effect. */
internal object LivingMeshShaderFactory {
    @Volatile private var attempted = false
    @Volatile private var compiled: RuntimeEffect? = null

    /** The compiled effect, or null when Skia rejects the shader and the radial fallback must draw. */
    fun effect(): RuntimeEffect? {
        if (attempted) return compiled
        synchronized(this) {
            if (!attempted) {
                compiled = runCatching { RuntimeEffect.makeForShader(LIVING_MESH_SKSL) }.getOrNull()
                attempted = true
            }
            return compiled
        }
    }

    internal fun resetForTests() {
        synchronized(this) { attempted = false; compiled = null }
    }
}

/** The SkSL Gaussian-lobe mesh; one draw pass per frame through [LivingMeshRenderer]. */
internal class LivingMeshRenderer private constructor(effect: RuntimeEffect) {
    private val builder = RuntimeShaderBuilder(effect)
    private val paint = org.jetbrains.skia.Paint().apply { isAntiAlias = true }

    fun draw(canvas: org.jetbrains.skia.Canvas, width: Float, height: Float, phase: Float, pulse: Float,
             anchors: IntArray, alpha: Float): Boolean = try {
        builder.uniform("uSize", width, height)
        builder.uniform("uPhase", phase)
        builder.uniform("uPulse", pulse)
        for (i in 0 until 4) {
            val argb = anchors[i]
            builder.uniform("uColor$i", ((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f)
        }
        val shader = builder.makeShader()
        try {
            paint.shader = shader
            paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
            canvas.drawRect(org.jetbrains.skia.Rect.makeXYWH(0f, 0f, width, height), paint)
            true
        } finally {
            paint.shader = null
            shader.close()
        }
    } catch (_: Throwable) {
        false
    }

    companion object {
        fun create(effect: RuntimeEffect? = LivingMeshShaderFactory.effect()): LivingMeshRenderer? =
            effect?.let { runCatching { LivingMeshRenderer(it) }.getOrNull() }
    }
}

/**
 * Zero-FBO radial Lissajous fallback for a Skia build that cannot compile the runtime shader. Four fixed radial
 * gradients are drawn in one pass; the colours are cached until the anchors change.
 */
internal class LivingFallbackPainter {
    private val cachedColors = IntArray(4) { Int.MIN_VALUE }

    fun draw(scope: DrawScope, width: Float, height: Float, phase: Float, pulse: Float, anchors: IntArray, alpha: Float) {
        if (width <= 0f || height <= 0f) return
        if (!cachedColors.contentEquals(anchors)) anchors.copyInto(cachedColors)
        val baseRadius = max(width, height) * 0.62f
        val twoPi = (2.0 * PI).toFloat()
        for (i in 0 until 4) {
            val angle = (phase / PERIODS[i]) * twoPi + PHASE_OFFSETS[i]
            val cx = width * (BASE_X[i] + 0.28f * cos(angle))
            val cy = height * (BASE_Y[i] + 0.26f * sin(angle * FREQ_Y[i]))
            val colour = Color(anchors[i])
            val brush = Brush.radialGradient(
                listOf(colour, colour.copy(alpha = 0.60f), colour.copy(alpha = 0f)),
                center = Offset(cx, cy),
                radius = baseRadius,
            )
            scope.drawRect(brush, alpha = alpha)
        }
    }

    private companion object {
        val PERIODS = floatArrayOf(7f, 9.5f, 12f, 14.5f)
        val PHASE_OFFSETS = floatArrayOf(0f, 1.57f, 3.14f, 4.71f)
        val BASE_X = floatArrayOf(0.28f, 0.78f, 0.34f, 0.76f)
        val BASE_Y = floatArrayOf(0.24f, 0.30f, 0.76f, 0.78f)
        val FREQ_Y = floatArrayOf(1.13f, 0.89f, 1.27f, 0.79f)
    }
}

internal const val LIVING_MESH_SKSL = """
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
        float3 sat = mix(float3(lum), c, 1.62);
        return clamp(sat * boost, 0.0, 0.96);
    }

    half4 main(float2 coord) {
        float2 uv = coord / max(uSize, float2(1.0));
        // Gentle rotational swirl + two-octave liquid domain warp (no bass-pulse throbbing).
        float2 centered = uv - float2(0.68, 0.50);
        float dist = length(centered);
        float swirlAngle = (0.72 * exp(-dist * 1.15)) * sin(uPhase * 0.42 + dist * 2.6) + 0.24 * cos(uPhase * 0.31);
        float cs = cos(swirlAngle);
        float sn = sin(swirlAngle);
        float2 swirled = float2(centered.x * cs - centered.y * sn, centered.x * sn + centered.y * cs) + float2(0.68, 0.50);

        float warpX = 0.17 * cos(swirled.y * 4.4 + uPhase * 0.78) + 0.07 * sin(swirled.x * 5.6 - uPhase * 0.54);
        float warpY = 0.17 * sin(swirled.x * 4.0 - uPhase * 0.66) + 0.07 * cos(swirled.y * 5.0 + uPhase * 0.48);
        float2 p = swirled + float2(warpX, warpY);

        float invR = 5.4;

        // Wide orbits across the full player height and right-hand controls canvas so distinct colour ribbons flow visibly.
        float2 c0 = float2(0.32 + 0.38 * cos(uPhase * 0.72), 0.28 + 0.30 * sin(uPhase * 0.84));
        float2 c1 = float2(0.76 + 0.34 * cos(uPhase * 0.58 + 1.57), 0.30 + 0.32 * sin(uPhase * 0.52 + 1.57));
        float2 c2 = float2(0.36 + 0.38 * cos(uPhase * 0.50 + 3.14), 0.76 + 0.28 * sin(uPhase * 0.64 + 3.14));
        float2 c3 = float2(0.74 + 0.34 * cos(uPhase * 0.44 + 4.71), 0.74 + 0.30 * sin(uPhase * 0.40 + 4.71));

        float w0 = lobe(p, c0, invR);
        float w1 = lobe(p, c1, invR);
        float w2 = lobe(p, c2, invR);
        float w3 = lobe(p, c3, invR);

        float3 avgCol = (uColor0 + uColor1 + uColor2 + uColor3) * 0.25;
        float3 baseCol = avgCol * 0.22;
        float boost = 1.42;
        float3 accum = baseCol
            + lift(uColor0, boost) * (w0 * 1.32)
            + lift(uColor1, boost) * (w1 * 1.32)
            + lift(uColor2, boost) * (w2 * 1.32)
            + lift(uColor3, boost) * (w3 * 1.32);
        float norm = 1.0 + 0.56 * (w0 + w1 + w2 + w3);
        float3 col = clamp(accum / norm, 0.0, 0.94);
        return half4(half3(col), 1.0);
    }
"""
