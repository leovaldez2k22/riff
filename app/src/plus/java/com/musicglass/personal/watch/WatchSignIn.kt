package com.musicglass.personal.watch

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.runtime.State
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.SignInLook
import com.musicglass.personal.SignInMoment
import com.musicglass.personal.SignInWords
import com.musicglass.personal.motionRamp
import com.musicglass.personal.tintFromBlue
import com.musicglass.personal.tinted
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/*
 * How signing in looks on Watch: a glass screen in the place of Listen's record. Lights run round its edge while something is loading,
 * it fills as the account is checked, turns over to the face of who came in, and goes out like an old television when they leave.
 * Behind it stand pools of colour, which the panels' glass reads, and lights cross the page over them. With reduced motion all of it stands still.
 */

internal val WatchSignInWords = SignInWords(R.string.watch_signin_bring, R.string.watch_signin_account, R.string.watch_signin_connected, R.string.watch_signin_expired, R.string.watch_signin_found,
    R.string.watch_signin_loading, R.string.watch_signin_channels, R.string.watch_signin_lists, R.string.watch_signin_start, null)
/** In Watch's own colour, which can be another one than blue; everything else in it turns along. */
@Composable internal fun watchSignIn(): SignInLook { val accent = WatchLook.accent
    return remember(accent) { val inks = ScreenInks(accent); SignInLook(accent, WatchSignInWords, GlassMotion.screenOffMs, { brightness, modifier -> Pools(inks, brightness, modifier); Trails(inks, brightness) }, { now, modifier -> GlassScreen(now, inks, modifier) }, WatchLook.onAccent) } }

/** The colours of the sign-in, drawn for blue and turned along with [accent]. */
internal class ScreenInks(val accent: Color) { private val by = tintFromBlue(accent); private fun ink(color: Long) = tinted(Color(color), by)
    val sea = ink(0xFF1746D1); val ice = ink(0xFF58E6FF); val dusk = ink(0xFF7B4BFF); val rose = ink(0xFFFF5FB8); val deep = ink(0xFF081233); val night = ink(0xFF02040C) }

@Composable private fun Pools(inks: ScreenInks, brightness: Float, modifier: Modifier) { val light = rememberUpdatedState(brightness)
    Box(modifier.fillMaxSize().drawWithCache {
        fun pool(color: Color, x: Float, y: Float, wide: Float) = Brush.radialGradient(listOf(color, color.copy(alpha = .28f), Color.Transparent), Offset(size.width * x, size.height * y), size.width * wide)
        val all = listOf(pool(inks.sea, .1f, .06f, 1f) to .62f, pool(inks.dusk, 1.02f, .36f, .85f) to .46f, pool(inks.rose, -.05f, .74f, .6f) to .26f, pool(inks.ice, .82f, 1.02f, .8f) to .3f)
        onDrawBehind { drawRect(inks.night); all.forEach { (brush, much) -> drawRect(brush, alpha = (much * light.value).coerceIn(0f, 1f)) } } }) }

/** A light on its way along a part of a circle. The middle and the radius count in widths of the page, [turns] is how often it passes in one round of all. */
private class Trail(val x: Float, val y: Float, val radius: Float, val from: Float, val span: Float, val turns: Int, val phase: Float, val tail: Float, val thick: Boolean, val ink: (ScreenInks) -> Color)
private val trails = listOf(Trail(-.35f, 1.5f, 1.25f, -80f, 95f, 1, .0f, 34f, true) { it.ice }, Trail(1.4f, .2f, 1.05f, 95f, 95f, 1, .42f, 40f, true) { it.rose },
    Trail(.5f, -.75f, 1.2f, 30f, 120f, 1, .7f, 26f, false) { it.accent }, Trail(-.2f, .4f, .95f, -60f, 120f, 2, .2f, 22f, false) { it.dusk }, Trail(1.25f, 1.75f, 1.1f, 175f, 100f, 2, .85f, 24f, false) { it.ice })
/** Where they stand with reduced motion. */
private const val STILL = .37f

@Composable private fun Trails(inks: ScreenInks, brightness: Float) { val light = rememberUpdatedState(brightness); val still = LocalMotionPolicy.current.reduced
    val at: State<Float> = if (still) remember { mutableStateOf(STILL) } else rememberInfiniteTransition(label = "watch trails").animateFloat(0f, 1f, infiniteRepeatable(tween(GlassMotion.trailsMs, easing = LinearEasing), RepeatMode.Restart), label = "watch trails")
    Box(Modifier.fillMaxSize().drawWithCache {
        // One brush for each, turned with the page's own paint: nothing is made anew while they move.
        val drawn = trails.map { one -> val color = one.ink(inks); val middle = Offset(size.width * one.x, size.width * one.y); val end = one.tail / 360f
            Triple(one, middle, Brush.sweepGradient(0f to Color.Transparent, end * .6f to color.copy(alpha = .25f), end to color, (end + .0005f) to Color.Transparent, 1f to Color.Transparent, center = middle)) }
        val thick = Stroke(WatchLook.trail.toPx()); val thin = Stroke(WatchLook.trailThin.toPx()); val halo = Stroke(WatchLook.trail.toPx() * 4f)
        onDrawBehind { drawn.forEach { (one, middle, brush) -> val way = (at.value * one.turns + one.phase) % 1f; val shows = sin(way * PI).toFloat() * light.value.coerceIn(0f, 1f); val radius = size.width * one.radius; val corner = Offset(middle.x - radius, middle.y - radius); val box = Size(radius * 2, radius * 2)
            rotate(one.from + one.span * way - one.tail, middle) { if (one.thick) drawArc(brush, 0f, one.tail, false, corner, box, shows * .16f, halo); drawArc(brush, 0f, one.tail, false, corner, box, shows * .85f, if (one.thick) thick else thin) } } } }) }

/** Two corners very round, two sharp. */
private val screenShape = RoundedCornerShape(topStartPercent = 46, topEndPercent = 15, bottomEndPercent = 46, bottomStartPercent = 15)
private const val SCREEN_WIDE = .92f; private const val SCREEN_RATIO = 1.52f

@Composable internal fun GlassScreen(now: SignInMoment, inks: ScreenInks, modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current; val moment = rememberUpdatedState(now); val signal = rememberVectorPainter(Icons.Rounded.WifiOff)
    val runs: State<Float>? = if (!now.spinning || motion.reduced) null else rememberInfiniteTransition(label = "watch edge").animateFloat(0f, 1f, infiniteRepeatable(tween(GlassMotion.edgeRunMs, easing = LinearEasing), RepeatMode.Restart), label = "watch edge")
    // The face stays on its back while it turns away from it again. Before it goes out, it turns to its front: a television shows no back.
    val turn = remember { Animatable(0f) }; var face by remember { mutableStateOf(now.face) }; val shows = now.face != null && now.leaving == 0f
    LaunchedEffect(now.face) { if (now.face != null) face = now.face }
    LaunchedEffect(shows, motion.reduced) { val to = if (shows) 180f else 0f; if (motion.reduced) turn.snapTo(to) else turn.animateTo(to, GlassMotion.timed(if (shows) GlassMotion.screenTurnMs else GlassMotion.screenTurnMs / 3, motion)) }
    Box(modifier.graphicsLayer { rotationY = turn.value; cameraDistance = CAMERA * density }, contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().drawWithCache {
            val wide = size.width * SCREEN_WIDE; val high = wide / SCREEN_RATIO; val box = Rect(Offset((size.width - wide) / 2f, (size.height - high) / 2f), Size(wide, high)); val round = CornerRadius(high * .46f); val sharp = CornerRadius(high * .15f)
            val edge = Path().apply { addRoundRect(RoundRect(box, topLeft = round, topRight = sharp, bottomRight = round, bottomLeft = sharp)) }; val measure = PathMeasure().apply { setPath(edge, true) }; val long = measure.length; val piece = Path(); val wave = Path()
            val body = Brush.linearGradient(listOf(inks.deep, inks.night), box.topLeft, box.bottomRight); val sheen = Brush.linearGradient(listOf(Color.White.copy(alpha = .34f), Color.White.copy(alpha = .05f), Color.Transparent), box.topLeft, Offset(box.left + wide * .62f, box.bottom))
            val sea = Brush.radialGradient(listOf(inks.accent.copy(alpha = .95f), Color.Transparent), Offset(box.left + wide * .14f, box.top + high * .1f), wide * .72f); val dusk = Brush.radialGradient(listOf(inks.dusk.copy(alpha = .85f), Color.Transparent), Offset(box.right - wide * .06f, box.bottom), wide * .62f)
            val rim = Brush.linearGradient(listOf(Color.White.copy(alpha = .9f), inks.ice.copy(alpha = .4f), Color.White.copy(alpha = .12f), inks.rose.copy(alpha = .7f)), box.topLeft, box.bottomRight); val full = Brush.verticalGradient(listOf(inks.ice, inks.accent, inks.dusk), box.top, box.bottom)
            val shine = Brush.radialGradient(listOf(inks.accent.copy(alpha = .75f), Color.Transparent), box.center, wide * .85f); val line = Stroke(max(high * .022f, 1f)); val soft = Stroke(high * .11f, cap = StrokeCap.Round); val hard = Stroke(high * .035f, cap = StrokeCap.Round)
            // The sign in its middle: three rounded corners, a little to the right, where the eye puts the middle of a triangle.
            val sign = high * .2f; val at = Offset(box.center.x + sign * .14f, box.center.y); val play = Path().apply { moveTo(at.x - sign * .72f, at.y - sign * .86f); lineTo(at.x + sign * .82f, at.y); lineTo(at.x - sign * .72f, at.y + sign * .86f); close() }; val bend = Stroke(sign * .5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun part(from: Float, to: Float) { piece.rewind(); if (from < 0f) { measure.getSegment(long + from, long, piece, true); measure.getSegment(0f, to.coerceAtLeast(0f), piece, true) } else measure.getSegment(from, to, piece, true) }
            onDrawBehind { val here = moment.value; val off = here.leaving; val flat = motionRamp(off, 0f, .4f); val narrow = motionRamp(off, .4f, .66f); val gone = motionRamp(off, .66f, 1f)
                if (here.glow > 0f) drawCircle(shine, wide * .85f, box.center, alpha = here.glow.coerceIn(0f, 1f))
                if (here.aura > 0f && here.aura < 1f) for (ring in 0..1) scale(1f + here.aura * (.45f + ring * .3f), box.center) { drawPath(edge, if (ring == 0) inks.ice else inks.rose, alpha = .6f * (1f - here.aura), style = line) }
                withTransform({ scale(1f - .985f * narrow, 1f - .985f * flat, box.center) }) {
                    drawPath(edge, body); drawPath(edge, sea); drawPath(edge, dusk)
                    here.ring?.let { filled -> val level = box.bottom - high * filled.coerceIn(0f, 1f); val swell = high * .03f * (1f - filled.coerceIn(0f, 1f)); val shift = (runs?.value ?: 0f) * 2f * PI.toFloat()
                        wave.rewind(); wave.moveTo(box.left, box.bottom); for (step in 0..WAVES) wave.lineTo(box.left + wide * step / WAVES, level + swell * sin(shift * 2f + step * 2.6f * PI.toFloat() / WAVES)); wave.lineTo(box.right, box.bottom); wave.close()
                        clipPath(edge) { drawPath(wave, full, alpha = .8f) } }
                    if (here.noSignal) { clipPath(edge) { for (bar in 0 until BARS) drawRect(Color.White, Offset(box.left, box.top + high * bar / BARS), Size(wide, high / BARS * .5f), alpha = if (bar % 3 == 0) .16f else .07f) } }
                    else { drawPath(play, Color.White, style = bend); drawPath(play, Color.White) }
                    drawPath(edge, sheen)
                    if (here.grey > 0f) { drawPath(edge, Color.Gray, alpha = here.grey.coerceIn(0f, 1f), blendMode = BlendMode.Saturation); drawPath(edge, Color.Black, alpha = .3f * here.grey) }
                    if (here.noSignal) { val s = high * .42f; translate(box.center.x - s / 2, box.center.y - s / 2) { with(signal) { draw(Size(s, s), colorFilter = ColorFilter.tint(Color.White)) } } }
                    drawPath(edge, rim, alpha = 1f - .6f * here.grey, style = line)
                    if (off > 0f) drawPath(edge, Color.White, alpha = flat * (1f - gone)) }
                if (narrow > 0f) drawCircle(Color.White, high * .035f * (1f - gone * .6f), box.center, alpha = narrow * (1f - gone))
                // Two lights chase each other round the edge, each bright at its head.
                if (here.spinning && off == 0f) { val start = runs?.value ?: STILL; for (light in 0..1) { val head = (start + light * .5f) % 1f * long; for (step in TAIL - 1 downTo 0) { part(head - long * TAIL_LONG * (step + 1) / TAIL, head - long * TAIL_LONG * step / TAIL); val much = 1f - step.toFloat() / TAIL
                    if (step < 4) drawPath(piece, if (light == 0) inks.ice else inks.rose, alpha = .1f * much, style = soft); drawPath(piece, if (step == 0) Color.White else if (light == 0) inks.ice else inks.rose, alpha = much * much, style = hard) } } } } })
        face?.let { picture -> Box(Modifier.fillMaxWidth(SCREEN_WIDE).aspectRatio(SCREEN_RATIO).graphicsLayer { scaleX = -1f; alpha = if (turn.value > 90f) 1f else 0f }.clip(screenShape).background(inks.deep).border(WatchLook.badgePadV, inks.accent, screenShape)) { AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
    }
}
private const val CAMERA = 14f; private const val WAVES = 14; private const val BARS = 9; private const val TAIL = 9; private const val TAIL_LONG = .24f
