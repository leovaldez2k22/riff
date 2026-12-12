package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private const val DESKTOP_WAVE_ARRIVAL_MS = 740
private const val DESKTOP_DISSOLVE_MS = 253
private const val WAVE_ARRIVAL_REVEAL = 740f / 1150f
/**
 * The most one frame may move the wave or the fade, so a stalled frame never jumps it to the end. Owner, 12 December
 * 2026: 100 ms, up from 25. The real-window trace (perf-profile-2026-12-11.md) had Home ready at 5.6 s while the ~1 s
 * animation took 7.4 s, its frames ~180 ms apart on a busy machine; at 25 ms a frame the overlay lasted 41 frames at least.
 */
internal const val STARTUP_MAX_FRAME_STEP_NANOS = 100_000_000L
private const val STARTUP_SMOOTH_GAP_NANOS = 25_000_000L
private const val STARTUP_SMOOTH_FRAMES = 4
private const val STARTUP_SETTLE_LIMIT_NANOS = 1_000_000_000L
/** How long the finished logo waits for the shell beneath it to be laid out before it dissolves anyway. */
private const val STARTUP_READY_LIMIT_NANOS = 4_000_000_000L
/**
 * Owner, 11 December 2026 ("as fast as possible"): how much longer it waits for Home's content once the shell is laid
 * out. Home's feed comes after the saved account is checked over the network, often seconds later; a Home still loading
 * is revealed with its loading page and fills in when the feed arrives.
 */
private const val STARTUP_CONTENT_LIMIT_NANOS = 1_000_000_000L
/** Frames the finished logo holds over the newly drawn workspace before it fades: the draw's frame, and the next. */
internal const val STARTUP_SHELL_DRAW_FRAMES = 2

/** Keep the wave visible across delayed paints while preserving its timing at ordinary refresh rates. */
internal suspend fun animateDesktopStartupPhase(durationMs: Int, onProgress: (Float) -> Unit) {
    val durationNanos = durationMs * 1_000_000L
    var previous = withFrameNanos { it }
    var elapsed = 0L
    while (elapsed < durationNanos) {
        val frame = withFrameNanos { it }
        elapsed += (frame - previous).coerceIn(0L, STARTUP_MAX_FRAME_STEP_NANOS)
        previous = frame
        onProgress((elapsed.toFloat() / durationNanos).coerceAtMost(1f))
    }
}

/** Returns on the first frame where [ready] holds, or after [limitNanos] of frames at most. */
internal suspend fun awaitStartupReady(limitNanos: Long = STARTUP_READY_LIMIT_NANOS, ready: () -> Boolean) {
    val began = withFrameNanos { it }
    var frame = began
    while (!ready() && frame - began < limitNanos) frame = withFrameNanos { it }
}

/**
 * ST1: returns once [ready] holds and [STARTUP_SMOOTH_FRAMES] frames in a row have come within
 * [STARTUP_SMOOTH_GAP_NANOS], or after [STARTUP_SETTLE_LIMIT_NANOS] at most, so a slow machine still sees the wave.
 */
internal suspend fun awaitSmoothStartupFrames(ready: () -> Boolean) {
    val began = withFrameNanos { it }
    var previous = began
    var smooth = 0
    while (smooth < STARTUP_SMOOTH_FRAMES && previous - began < STARTUP_SETTLE_LIMIT_NANOS) {
        val frame = withFrameNanos { it }
        smooth = if (ready() && frame - previous <= STARTUP_SMOOTH_GAP_NANOS) smooth + 1 else 0
        previous = frame
    }
}

/** Optional callback provided by the shell so Settings can replay the startup animation on demand. */
internal val LocalStartupPreview = staticCompositionLocalOf<(() -> Unit)?> { null }

internal data class DesktopStartupLook(
    val design: IconDesign = IconDesign.A,
    val ribbons: Long = AccentPreset.Rose.icon,
    val partner: Long? = null,
    val tile: Long? = null,
    val accent: Long = ribbons,
    val glowSecondary: Long = partner ?: AccentPreset.Rose.partner,
)

internal fun blendDesktopStartupArgb(a: Long, b: Long, t: Float): Long {
    val u = t.coerceIn(0f, 1f)
    fun ch(shift: Int): Long {
        val ca = (a shr shift) and 0xFFL
        val cb = (b shr shift) and 0xFFL
        return (ca + ((cb - ca) * u)).toLong().coerceIn(0L, 255L)
    }
    return 0xFF000000L or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}

/**
 * Resolves the exact Desktop startup animation recipe for any of the 16 [IconDesign]s,
 * 16 [AccentPreset]s, or [AccentMode.Custom] colour — matching Riff mobile 1-to-1.
 */
internal fun desktopStartupLook(
    iconStyle: String,
    accent: String,
    accentMode: String = AccentMode.Preset.key,
    customAccentColor: Long = AccentPreset.Rose.ui,
): DesktopStartupLook {
    val design = IconDesign.of(iconStyle)
    val preset = resolvedDesktopIconPreset(accent, accentMode, customAccentColor)
    val base = if (AccentMode.of(accentMode) == AccentMode.Custom) {
        checkedCustomAccentColor(customAccentColor)
    } else {
        preset.icon
    }
    val partner = preset.partner
    val dark = 0xFF09090BL
    val light = 0xFFF5F4F8L
    val white = 0xFFFFFFFFL
    return when (design) {
        IconDesign.A -> DesktopStartupLook(design, ribbons = base, accent = base, glowSecondary = partner)
        IconDesign.C -> DesktopStartupLook(design, ribbons = dark, tile = base, accent = base, glowSecondary = partner)
        IconDesign.D -> DesktopStartupLook(design, ribbons = base, partner = partner, accent = base, glowSecondary = partner)
        IconDesign.E -> DesktopStartupLook(design, ribbons = base, accent = base, glowSecondary = partner)
        IconDesign.F -> DesktopStartupLook(design, ribbons = base, tile = light, accent = base, glowSecondary = partner)
        IconDesign.H -> DesktopStartupLook(design, ribbons = base, partner = partner, accent = base, glowSecondary = partner)
        IconDesign.I -> DesktopStartupLook(
            design = design,
            ribbons = blendDesktopStartupArgb(base, white, 0.42f),
            tile = blendDesktopStartupArgb(dark, base, 0.18f),
            accent = base,
            glowSecondary = partner,
        )
        IconDesign.Split -> DesktopStartupLook(
            design = design,
            ribbons = dark,
            partner = blendDesktopStartupArgb(base, dark, 0.32f),
            tile = base,
            accent = base,
            glowSecondary = partner,
        )
        IconDesign.Horizon -> DesktopStartupLook(
            design = design,
            ribbons = light,
            partner = blendDesktopStartupArgb(dark, base, 0.14f),
            tile = base,
            accent = base,
            glowSecondary = partner,
        )
        IconDesign.Deep -> DesktopStartupLook(
            design = design,
            ribbons = blendDesktopStartupArgb(base, white, 0.28f),
            tile = blendDesktopStartupArgb(dark, base, 0.36f),
            accent = base,
            glowSecondary = partner,
        )
        IconDesign.Pastel -> DesktopStartupLook(
            design = design,
            ribbons = dark,
            tile = blendDesktopStartupArgb(white, base, 0.30f),
            accent = base,
            glowSecondary = partner,
        )
        IconDesign.Stripes -> DesktopStartupLook(design, ribbons = base, tile = dark, accent = base, glowSecondary = partner)
        IconDesign.Dots -> DesktopStartupLook(design, ribbons = base, tile = dark, accent = base, glowSecondary = partner)
        IconDesign.Duotone -> DesktopStartupLook(design, ribbons = dark, partner = partner, tile = base, accent = base, glowSecondary = partner)
        IconDesign.Corner -> DesktopStartupLook(design, ribbons = light, partner = base, tile = dark, accent = base, glowSecondary = partner)
        IconDesign.Ring -> DesktopStartupLook(design, ribbons = base, partner = base, tile = dark, accent = base, glowSecondary = partner)
    }
}

private const val RIBBON_CURVE_STEPS = 16

private class DesktopStartupRibbon(
    start: Offset,
    curves: List<FloatArray>,
    val direction: Float,
    val phase: Float,
) {
    val points: List<Offset> = buildList {
        var last = start
        add(last)
        for (curve in curves) {
            // Lag audit (11 December 2026): 16 points a curve, not 40; the paths are rebuilt every frame of the wave.
            for (step in 1..RIBBON_CURVE_STEPS) {
                val u = step / RIBBON_CURVE_STEPS.toFloat()
                val v = 1f - u
                add(Offset(
                    v * v * v * last.x + 3f * v * v * u * curve[0] + 3f * v * u * u * curve[2] + u * u * u * curve[4],
                    v * v * v * last.y + 3f * v * v * u * curve[1] + 3f * v * u * u * curve[3] + u * u * u * curve[5],
                ))
            }
            last = Offset(curve[4], curve[5])
        }
    }
    private val angles = points.map { (it.x - 27f) / 54f * PI.toFloat() * 2.4f + phase }
    val sine = FloatArray(points.size) { sin(angles[it]) }
    val cosine = FloatArray(points.size) { cos(angles[it]) }
}

private val desktopStartupRibbons = listOf(
    DesktopStartupRibbon(Offset(27f, 49f), listOf(
        floatArrayOf(37f, 57f, 43f, 41f, 51f, 34f),
        floatArrayOf(61f, 25f, 71f, 30f, 78f, 41f),
        floatArrayOf(66f, 34f, 61f, 43f, 53f, 51f),
        floatArrayOf(43f, 61f, 34f, 60f, 27f, 49f),
    ), direction = -1f, phase = 0f),
    DesktopStartupRibbon(Offset(29f, 64f), listOf(
        floatArrayOf(41f, 73f, 47f, 59f, 55f, 52f),
        floatArrayOf(66f, 41f, 76f, 46f, 81f, 56f),
        floatArrayOf(68f, 49f, 64f, 63f, 56f, 70f),
        floatArrayOf(46f, 80f, 36f, 76f, 29f, 64f),
    ), direction = 1f, phase = PI.toFloat()),
)

private fun desktopStartupSmoothStep(from: Float, to: Float, value: Float): Float {
    val u = ((value - from) / (to - from)).coerceIn(0f, 1f)
    return u * u * (3f - 2f * u)
}

private fun desktopStartupEaseInOutCubic(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    val r = 1f - p
    return if (p < 0.5f) 4f * p * p * p else 1f - 4f * r * r * r
}

private fun desktopStartupEaseOutCubic(progress: Float): Float {
    val r = 1f - progress.coerceIn(0f, 1f)
    return 1f - r * r * r
}

/**
 * Riff's signature traveling-wave startup overlay for Desktop, adapting its ambient glows, tile choreography,
 * and wave ribbons to the user's chosen icon design and accent colour.
 *
 * Owner, 11 December 2026 (start-up wave and time): the wave used to play while the workspace was still being built
 * beneath it, and stopped and started; then it played first, but the finished logo held for seconds afterwards while
 * the workspace was built ("held for way too long after the animation ended"). On a cold launch ([waitForShell]) the
 * window's first frame is the plain backdrop; then the wave starts ([onWaveStart]) and [onPrepareShell] lets the
 * workspace compose and load beneath it while it plays (owner, later on 11 December). The dissolve follows once the
 * shell is laid out ([shellLaidOut]) and has its Home content or a second has passed ([shellSettled]).
 */
@Composable
internal fun DesktopStartupOverlay(
    visible: Boolean,
    look: DesktopStartupLook,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    waitForShell: Boolean = false,
    shellLaidOut: Boolean = true,
    onPrepareShell: () -> Unit = {},
    shellSettled: Boolean = true,
    onWaveStart: () -> Unit = {},
    /**
     * Called once the wave has played and the shell is ready, while the logo is still opaque: the workspace beneath may
     * be drawn from here. The logo holds for [STARTUP_SHELL_DRAW_FRAMES] frames, so the workspace's first, slowest draw
     * happens under it, and then fades.
     */
    onRevealShell: () -> Unit = {},
    /** Called as the logo starts to fade, the first moment the window beneath it can be seen. */
    onDissolveStart: () -> Unit = {},
) {
    if (!visible) return
    val reveal = remember { mutableFloatStateOf(0f) }
    val latestOnFinished by rememberUpdatedState(onFinished)
    val latestOnPrepareShell by rememberUpdatedState(onPrepareShell)
    val latestOnWaveStart by rememberUpdatedState(onWaveStart)
    val latestOnRevealShell by rememberUpdatedState(onRevealShell)
    val latestOnDissolveStart by rememberUpdatedState(onDissolveStart)
    val latestWaitForShell by rememberUpdatedState(waitForShell)
    val latestShellLaidOut = rememberUpdatedState(shellLaidOut)
    val latestShellSettled = rememberUpdatedState(shellSettled)
    LaunchedEffect(Unit) {
        val needsShell = latestWaitForShell
        if (needsShell) {
            // Owner, 11 December 2026 ("the app loads in the background DURING the time when the animation plays"): the
            // first frame stays the plain backdrop (c00f2f8b: the window shows sooner); then the wave starts at once and
            // the workspace composes and loads beneath it while it plays, instead of before it.
            withFrameNanos { }
            latestOnWaveStart()
            latestOnPrepareShell()
        }
        animateDesktopStartupPhase(DESKTOP_WAVE_ARRIVAL_MS) { progress ->
            reveal.floatValue = progress * WAVE_ARRIVAL_REVEAL
        }
        if (needsShell) {
            // What the wave did not cover: the logo holds only until the shell is laid out and has its Home content
            // (or a second has passed).
            awaitStartupReady { latestShellLaidOut.value }
            awaitStartupReady(STARTUP_CONTENT_LIMIT_NANOS) { latestShellSettled.value }
            // Owner, 12 December 2026 ("yes, try it"): the workspace used to be drawn for the first time in the fade's
            // first frame, so a 253 ms fade took 1.8 s at ~600 ms a frame (perf-profile-2026-12-11.md, run 5). It is
            // drawn beneath the opaque logo first; the frame after next starts only once that draw is done.
            latestOnRevealShell()
            repeat(STARTUP_SHELL_DRAW_FRAMES) { withFrameNanos { } }
        }
        // This is the original visible fade. Start it immediately after the handoff.
        latestOnDissolveStart()
        animateDesktopStartupPhase(DESKTOP_DISSOLVE_MS) { progress ->
            reveal.floatValue = WAVE_ARRIVAL_REVEAL + progress * (1f - WAVE_ARRIVAL_REVEAL)
        }
        latestOnFinished()
    }
    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .blockInputBehind()
            .semantics { contentDescription = "Riff" }
            .graphicsLayer {
                alpha = ((1f - reveal.floatValue) / (1f - WAVE_ARRIVAL_REVEAL)).coerceIn(0f, 1f)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .drawWithCache {
                val origin = Offset(size.width / 2f, size.height / 2f)
                val shortSide = size.minDimension
                if (shortSide <= 0f) return@drawWithCache onDrawBehind {}
                val spreadX = (size.width / shortSide).coerceAtLeast(1f)
                val primaryRadius = shortSide * .5f
                val secondaryRadius = shortSide * .325f
                val primaryGlow = Brush.radialGradient(listOf(Color(look.accent).copy(alpha = RiffStartup.primaryGlowAlpha), Color.Transparent),
                    origin, primaryRadius)
                val secondaryGlow = Brush.radialGradient(listOf(Color(look.glowSecondary).copy(alpha = RiffStartup.secondaryGlowAlpha), Color.Transparent),
                    origin, secondaryRadius)
                val markSizePx = minOf(RiffStartup.maxMarkSize.toPx(), shortSide * .46f)
                val clipTilePath = Path()
                val tempShapePath = Path()
                val ribbonPaths = List(desktopStartupRibbons.size) { Path() }
                fun DrawScope.drawWave(t: Float) {
                    val glowAlpha = sin(t * PI).toFloat().coerceAtLeast(0f)
                    if (glowAlpha > 0f) {
                        val bloom = .36f + 1.6f * t
                        val orbit = t * PI * 1.6
                        val drift = shortSide * (.18f + .8f * t)
                        // Keep the phone's radial profile and orbit, stretching the light across landscape windows.
                        scale(bloom * spreadX, bloom, pivot = origin) {
                            drawCircle(primaryGlow, primaryRadius, origin, alpha = glowAlpha)
                        }
                        translate(cos(orbit).toFloat() * drift * .4f * spreadX, sin(orbit).toFloat() * drift * .25f) {
                            scale(bloom * spreadX, bloom, pivot = origin) {
                                drawCircle(secondaryGlow, secondaryRadius, origin, alpha = glowAlpha)
                            }
                        }
                    }
                    drawDesktopStartupMark(look,
                        (t / WAVE_ARRIVAL_REVEAL).coerceIn(0f, 1f),
                        markSizePx, clipTilePath, tempShapePath, ribbonPaths)
                }
                onDrawBehind {
                    drawRect(RiffStartup.backdrop)
                    drawWave(reveal.floatValue)
                }
            }
    )
}

private fun DrawScope.drawDesktopStartupMark(
    look: DesktopStartupLook,
    progress: Float,
    markSizePx: Float,
    clipTilePath: Path,
    tempShapePath: Path,
    ribbonPaths: List<Path>,
) {
    val iconScale = markSizePx / 108f
    val tileAlpha = desktopStartupSmoothStep(0f, 0.72f, progress)
    val tileBloom = 0.86f + 0.14f * desktopStartupEaseOutCubic(progress)
    val side = markSizePx * 0.80f
    val tileLeft = center.x - side / 2f
    val tileTop = center.y - side / 2f
    val cornerRadius = side * 0.24f

    fun withTileClip(drawInside: DrawScope.() -> Unit) {
        scale(tileBloom, tileBloom, pivot = center) {
            clipTilePath.rewind()
            clipTilePath.addRoundRect(
                RoundRect(
                    rect = Rect(tileLeft, tileTop, tileLeft + side, tileTop + side),
                    cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                ),
            )
            clipPath(clipTilePath) { drawInside() }
        }
    }

    when (look.design) {
        IconDesign.A, IconDesign.D, IconDesign.E, IconDesign.H -> Unit
        IconDesign.C, IconDesign.F, IconDesign.I, IconDesign.Deep, IconDesign.Pastel -> {
            look.tile?.let { tileArgb ->
                scale(tileBloom, tileBloom, pivot = center) {
                    drawRoundRect(
                        color = Color(tileArgb),
                        topLeft = Offset(tileLeft, tileTop),
                        size = Size(side, side),
                        cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                        alpha = tileAlpha,
                    )
                }
            }
        }
        IconDesign.Split, IconDesign.Duotone -> {
            val topLeftColor = Color(look.tile ?: look.accent)
            val bottomRightColor = Color(look.partner ?: look.accent)
            val slide = side * 0.22f * (1f - desktopStartupEaseOutCubic(progress))
            withTileClip {
                tempShapePath.rewind()
                tempShapePath.moveTo(tileLeft - slide, tileTop - slide)
                tempShapePath.lineTo(tileLeft + side - slide, tileTop - slide)
                tempShapePath.lineTo(tileLeft - slide, tileTop + side - slide)
                tempShapePath.close()
                drawPath(tempShapePath, topLeftColor, alpha = tileAlpha)

                tempShapePath.rewind()
                tempShapePath.moveTo(tileLeft + side + slide, tileTop + slide)
                tempShapePath.lineTo(tileLeft + side + slide, tileTop + side + slide)
                tempShapePath.lineTo(tileLeft + slide, tileTop + side + slide)
                tempShapePath.close()
                drawPath(tempShapePath, bottomRightColor, alpha = tileAlpha)
            }
        }
        IconDesign.Horizon -> {
            val skyColor = Color(look.partner ?: 0xFF09090B)
            val groundColor = Color(look.tile ?: look.accent)
            val splitY = tileTop + side * (56f / 108f)
            val shift = side * 0.16f * (1f - desktopStartupEaseOutCubic(progress))
            withTileClip {
                drawRect(skyColor, Offset(tileLeft, tileTop - shift), Size(side, splitY - tileTop + shift + 1f), alpha = tileAlpha)
                drawRect(groundColor, Offset(tileLeft, splitY + shift), Size(side, tileTop + side - splitY + shift), alpha = tileAlpha)
            }
        }
        IconDesign.Stripes -> {
            val dark = Color(look.tile ?: 0xFF09090B)
            val stripeColor = Color(look.accent).copy(alpha = RiffStartup.stripeAlpha * tileAlpha)
            val u = side / 108f
            val travel = (1f - desktopStartupEaseOutCubic(progress)) * 28f * u
            withTileClip {
                drawRect(dark, Offset(tileLeft, tileTop), Size(side, side), alpha = tileAlpha)
                var offset = -96f
                while (offset < 120f) {
                    val ox = offset * u - travel
                    tempShapePath.rewind()
                    tempShapePath.moveTo(tileLeft + ox, tileTop + side)
                    tempShapePath.lineTo(tileLeft + ox + side, tileTop)
                    tempShapePath.lineTo(tileLeft + ox + side + 7f * u, tileTop)
                    tempShapePath.lineTo(tileLeft + ox + 7f * u, tileTop + side)
                    tempShapePath.close()
                    drawPath(tempShapePath, stripeColor)
                    offset += 18f
                }
            }
        }
        IconDesign.Dots -> {
            val dark = Color(look.tile ?: 0xFF09090B)
            val dotColor = Color(look.accent)
            val u = side / 108f
            withTileClip {
                drawRect(dark, Offset(tileLeft, tileTop), Size(side, side), alpha = tileAlpha)
                var gx = 18f
                while (gx < 96f) {
                    var gy = 18f
                    while (gy < 96f) {
                        val distNorm = hypot(gx - 54f, gy - 54f) / 54f
                        val pop = desktopStartupSmoothStep(distNorm * 0.35f, distNorm * 0.35f + 0.45f, progress)
                        if (pop > 0.01f) {
                            drawCircle(
                                color = dotColor.copy(alpha = RiffStartup.sparkAlpha * pop),
                                radius = 2.5f * u * pop,
                                center = Offset(tileLeft + gx * u, tileTop + gy * u),
                            )
                        }
                        gy += 16f
                    }
                    gx += 16f
                }
            }
        }
        IconDesign.Corner -> {
            val dark = Color(look.tile ?: 0xFF09090B)
            val arcColor = Color(look.partner ?: look.accent)
            val sweep = desktopStartupEaseOutCubic(progress)
            val u = side / 108f
            withTileClip {
                drawRect(dark, Offset(tileLeft, tileTop), Size(side, side), alpha = tileAlpha)
                val arcScale = 0.35f + 0.65f * sweep
                val span = 56f * u * arcScale
                tempShapePath.rewind()
                tempShapePath.moveTo(tileLeft + side - span, tileTop)
                tempShapePath.lineTo(tileLeft + side, tileTop)
                tempShapePath.lineTo(tileLeft + side, tileTop + span)
                tempShapePath.cubicTo(
                    tileLeft + side - span * (32f / 56f), tileTop + span,
                    tileLeft + side - span, tileTop + span * (32f / 56f),
                    tileLeft + side - span, tileTop,
                )
                tempShapePath.close()
                drawPath(tempShapePath, arcColor, alpha = tileAlpha)
            }
        }
        IconDesign.Ring -> {
            val dark = Color(look.tile ?: 0xFF09090B)
            val ringColor = Color(look.partner ?: look.accent)
            val u = side / 108f
            val sweepAngle = 360f * desktopStartupEaseOutCubic(progress)
            scale(tileBloom, tileBloom, pivot = center) {
                drawRoundRect(
                    color = dark,
                    topLeft = Offset(tileLeft, tileTop),
                    size = Size(side, side),
                    cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                    alpha = tileAlpha,
                )
                val ringInset = 19f * u
                val ringDiameter = 70f * u
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    topLeft = Offset(tileLeft + ringInset, tileTop + ringInset),
                    size = Size(ringDiameter, ringDiameter),
                    alpha = tileAlpha,
                    style = Stroke(width = 4.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }

    val arrival = desktopStartupEaseInOutCubic(progress)
    val travelMargin = maxOf(RiffStartup.minTravelMargin.toPx(), markSizePx * .43f)
    val baseAmplitude = if (look.design == IconDesign.E) 6.0f else 5.2f
    val amplitude = baseAmplitude * desktopStartupSmoothStep(0f, .12f, progress) *
        (1f - desktopStartupSmoothStep(.72f, 1f, progress))
    val ribbonScale = if (look.tile != null) side / 108f * AppIcon.ribbonScale(look.design)
        else iconScale * 1.22f

    val wavePhase = progress * PI.toFloat() * 4f
    val sinPhase = sin(wavePhase)
    val cosPhase = cos(wavePhase)
    desktopStartupRibbons.forEachIndexed { ribbonIndex, ribbon ->
        val path = ribbonPaths[ribbonIndex].apply { rewind() }
        ribbon.points.forEachIndexed { index, point ->
            val bend = amplitude * (ribbon.sine[index] * cosPhase - ribbon.cosine[index] * sinPhase)
            val x = center.x + (point.x - 54f) * ribbonScale
            val y = center.y + (point.y - 54f + bend) * ribbonScale
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }
    fun drawRibbonPair(angleDeg: Float, topColor: Color, bottomColor: Color, outline: Boolean = false) {
        val travelAxis = if (angleDeg == 0f) size.width else size.height
        val distance = (travelAxis / 2f + travelMargin) * (1f - arrival)
        rotate(angleDeg, center) {
            ribbonPaths.forEachIndexed { ribbonIndex, path ->
                val colour = if (ribbonIndex == 0) topColor else bottomColor
                translate(left = desktopStartupRibbons[ribbonIndex].direction * distance) {
                    if (outline) {
                        drawPath(path, colour.copy(alpha = RiffStartup.ribbonAlpha), style = Stroke(width = 6.4f * ribbonScale, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        drawPath(path, colour, style = Stroke(width = 3.2f * ribbonScale, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    } else {
                        drawPath(path, colour)
                    }
                }
            }
        }
    }

    val front = Color(look.ribbons)
    when (look.design) {
        IconDesign.D -> {
            val partnerColor = Color(look.partner ?: look.glowSecondary)
            drawRibbonPair(90f, partnerColor, partnerColor)
            drawRibbonPair(0f, front, front)
        }
        IconDesign.H -> {
            val partnerColor = Color(look.partner ?: look.glowSecondary)
            drawRibbonPair(0f, front, partnerColor)
        }
        IconDesign.E -> {
            drawRibbonPair(0f, front, front, outline = true)
        }
        else -> {
            drawRibbonPair(0f, front, front)
        }
    }
}
