package com.musicglass.personal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private const val StartupDurationMs = 1150
private const val WaveArrivalMs = 740

internal fun startupWaveTravel(widthPx: Float, heightPx: Float, marginPx: Float, crossed: Boolean): Float =
    (if (crossed) heightPx else widthPx) / 2f + marginPx

private class StartupRibbon(
    start: Offset,
    curves: List<FloatArray>,
    val direction: Float,
    val phase: Float,
) {
    val points: List<Offset> = buildList {
        var last = start
        add(last)
        for (curve in curves) {
            for (step in 1..40) {
                val u = step / 40f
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

private val startupRibbons = listOf(
    StartupRibbon(Offset(27f, 49f), listOf(
        floatArrayOf(37f, 57f, 43f, 41f, 51f, 34f),
        floatArrayOf(61f, 25f, 71f, 30f, 78f, 41f),
        floatArrayOf(66f, 34f, 61f, 43f, 53f, 51f),
        floatArrayOf(43f, 61f, 34f, 60f, 27f, 49f),
    ), direction = -1f, phase = 0f),
    StartupRibbon(Offset(29f, 64f), listOf(
        floatArrayOf(41f, 73f, 47f, 59f, 55f, 52f),
        floatArrayOf(66f, 41f, 76f, 46f, 81f, 56f),
        floatArrayOf(68f, 49f, 64f, 63f, 56f, 70f),
        floatArrayOf(46f, 80f, 36f, 76f, 29f, 64f),
    ), direction = 1f, phase = PI.toFloat()),
)

private fun startupSmoothStep(from: Float, to: Float, value: Float): Float {
    val u = ((value - from) / (to - from)).coerceIn(0f, 1f)
    return u * u * (3f - 2f * u)
}

private fun startupEaseInOutCubic(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    val r = 1f - p
    return if (p < 0.5f) 4f * p * p * p else 1f - 4f * r * r * r
}

private fun startupEaseOutCubic(progress: Float): Float {
    val r = 1f - progress.coerceIn(0f, 1f)
    return 1f - r * r * r
}

/** Whether the opening logo has left the screen; what plays by itself waits for it. */
internal val LocalLogoGone = staticCompositionLocalOf<() -> Boolean> { { true } }

@Composable internal fun StartupLogo(show: Boolean, look: StartupLook = StartupLook(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    // Only a cold start shows the logo; on recreation (rotation, dark mode, font) skip the disk read.
    var visible by remember {
        mutableStateOf(show && !(context.getSharedPreferences("accessibility_display", 0).getBoolean("reduce_motion", false) ||
            android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f))
    }
    val reveal = remember { Animatable(0f) }
    var appReady by remember { mutableStateOf(!visible) }
    val gone = remember { { !visible } }
    var contentLaidOut by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (visible) {
            withFrameNanos { }
            reveal.animateTo(WaveArrivalMs.toFloat() / StartupDurationMs, tween(WaveArrivalMs, easing = LinearEasing))
            // Build the app between phases: its first composition cannot stall the traveling logo.
            appReady = true
            snapshotFlow { contentLaidOut }.first { it }
            withFrameNanos { }
            reveal.animateTo(1f, tween(StartupDurationMs - WaveArrivalMs, easing = LinearEasing))
            visible = false
        }
    }
    // Q14: the shell is not usable while the logo covers it, so the start is not complete until it has gone.
    androidx.activity.compose.ReportDrawnWhen { !visible }
    Box(Modifier.fillMaxSize().preferredFrameRate(LocalUiRefreshRate.current)) {
        if (appReady) Box(Modifier.fillMaxSize().onGloballyPositioned { contentLaidOut = true }) { CompositionLocalProvider(LocalLogoGone provides gone, content = content) }
        if (visible) {
            val appName = string(R.string.app_name)
            Box(
                Modifier.fillMaxSize()
                    .clipToBounds()
                    .semantics { contentDescription = appName }
                    .graphicsLayer {
                        alpha = ((1f - reveal.value) / .22f).coerceIn(0f, 1f)
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    .drawWithCache {
                        val origin = Offset(size.width / 2f, size.height / 2f)
                        val shortSide = size.minDimension
                        if (shortSide <= 0f) return@drawWithCache onDrawBehind {}
                        val spreadX = (size.width / shortSide).coerceAtLeast(1f)
                        val primaryRadius = shortSide * .5f
                        val secondaryRadius = shortSide * .325f
                        val primaryGlow = Brush.radialGradient(listOf(Color(look.accent).copy(alpha = .36f), Color.Transparent),
                            origin, primaryRadius)
                        val secondaryGlow = Brush.radialGradient(listOf(Color(look.glowSecondary).copy(alpha = .30f), Color.Transparent),
                            origin, secondaryRadius)
                        val markSizePx = 156.dp.toPx()
                        val clipTilePath = Path()
                        val tempShapePath = Path()
                        val ribbonPaths = List(startupRibbons.size) { Path() }
                        onDrawBehind {
                            val t = reveal.value
                            drawRect(Color(0xFF080A12))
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
                            drawStartupMark(look,
                                (t * StartupDurationMs / WaveArrivalMs).coerceIn(0f, 1f),
                                markSizePx, clipTilePath, tempShapePath, ribbonPaths)
                        }
                    }
            )
        }
    }
}

private fun DrawScope.drawStartupMark(
    look: StartupLook,
    progress: Float,
    markSizePx: Float,
    clipTilePath: Path,
    tempShapePath: Path,
    ribbonPaths: List<Path>,
) {
    val iconScale = markSizePx / 108f
    val tileAlpha = startupSmoothStep(0f, 0.72f, progress)
    val tileBloom = 0.86f + 0.14f * startupEaseOutCubic(progress)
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

    when (look.style) {
        StartupStyle.Classic, StartupStyle.Crossed, StartupStyle.Outline, StartupStyle.Duo -> Unit
        StartupStyle.Filled, StartupStyle.Light, StartupStyle.Ink, StartupStyle.Deep, StartupStyle.Pastel -> {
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
        StartupStyle.Split, StartupStyle.Duotone -> {
            val topLeftColor = Color(look.tile ?: look.accent)
            val bottomRightColor = Color(look.partner ?: look.accent)
            val slide = side * 0.22f * (1f - startupEaseOutCubic(progress))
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
        StartupStyle.Horizon -> {
            val skyColor = Color(look.partner ?: 0xFF09090B)
            val groundColor = Color(look.tile ?: look.accent)
            val splitY = tileTop + side * (56f / 108f)
            val shift = side * 0.16f * (1f - startupEaseOutCubic(progress))
            withTileClip {
                drawRect(skyColor, Offset(tileLeft, tileTop - shift), Size(side, splitY - tileTop + shift + 1f), alpha = tileAlpha)
                drawRect(groundColor, Offset(tileLeft, splitY + shift), Size(side, tileTop + side - splitY + shift), alpha = tileAlpha)
            }
        }
        StartupStyle.Stripes -> {
            val dark = Color(look.tile ?: 0xFF09090B)
            val stripeColor = Color(look.accent).copy(alpha = 0.22f * tileAlpha)
            val u = side / 108f
            val travel = (1f - startupEaseOutCubic(progress)) * 28f * u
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
        StartupStyle.Dots -> {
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
                        val pop = startupSmoothStep(distNorm * 0.35f, distNorm * 0.35f + 0.45f, progress)
                        if (pop > 0.01f) {
                            drawCircle(
                                color = dotColor.copy(alpha = 0.28f * pop),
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
        StartupStyle.Corner -> {
            val dark = Color(look.tile ?: 0xFF09090B)
            val arcColor = Color(look.partner ?: look.accent)
            val sweep = startupEaseOutCubic(progress)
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
        StartupStyle.Ring -> {
            val dark = Color(look.tile ?: 0xFF09090B)
            val ringColor = Color(look.partner ?: look.accent)
            val u = side / 108f
            val sweepAngle = 360f * startupEaseOutCubic(progress)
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

    val arrival = startupEaseInOutCubic(progress)
    val baseAmplitude = if (look.style == StartupStyle.Outline) 6.0f else 5.2f
    val amplitude = baseAmplitude * startupSmoothStep(0f, .12f, progress) *
        (1f - startupSmoothStep(.72f, 1f, progress))
    val ribbonScale = if (look.tile != null) iconScale * .72f else iconScale * 1.22f

    val wavePhase = progress * PI.toFloat() * 4f
    val sinPhase = sin(wavePhase)
    val cosPhase = cos(wavePhase)
    startupRibbons.forEachIndexed { ribbonIndex, ribbon ->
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
        val travel = startupWaveTravel(size.width, size.height, 48.dp.toPx(), crossed = angleDeg != 0f)
        val distance = travel * (1f - arrival)
        rotate(angleDeg, center) {
            ribbonPaths.forEachIndexed { ribbonIndex, path ->
                val colour = if (ribbonIndex == 0) topColor else bottomColor
                translate(left = startupRibbons[ribbonIndex].direction * distance) {
                    if (outline) {
                        drawPath(path, colour.copy(alpha = 0.26f), style = Stroke(width = 6.4f * ribbonScale, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        drawPath(path, colour, style = Stroke(width = 3.2f * ribbonScale, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    } else {
                        drawPath(path, colour)
                    }
                }
            }
        }
    }

    val front = Color(look.ribbons)
    when (look.style) {
        StartupStyle.Crossed -> {
            val partnerColor = Color(look.partner ?: look.glowSecondary)
            drawRibbonPair(90f, partnerColor, partnerColor)
            drawRibbonPair(0f, front, front)
        }
        StartupStyle.Duo -> {
            val partnerColor = Color(look.partner ?: look.glowSecondary)
            drawRibbonPair(0f, front, partnerColor)
        }
        StartupStyle.Outline -> {
            drawRibbonPair(0f, front, front, outline = true)
        }
        else -> {
            drawRibbonPair(0f, front, front)
        }
    }
}
