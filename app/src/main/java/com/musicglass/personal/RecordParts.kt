package com.musicglass.personal

import android.os.PowerManager
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision

/** Whether something may move by itself: not with animations off, not behind another window, not while the battery is saved. */
@Composable internal fun rememberMayMove(): Boolean {
    val context = LocalContext.current
    val shown = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val saving = remember(shown) { context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true }
    return shown && !saving && !LocalMotionPolicy.current.reduced
}

/**
 * The cover as a few pixels, stretched: a soft ground of its colours without a blur effect, so Android 11 has it too. Null
 * has no picture and draws nothing.
 */
@Composable internal fun TinyCover(url: String?, modifier: Modifier = Modifier, alpha: Float = 1f) {
    if (url.isNullOrBlank()) return
    val context = LocalContext.current
    // A key of its own: without it the sharp picture already in memory is handed back.
    val request = remember(url, context) { ImageRequest.Builder(context).data(url).size(TINY_COVER_PX).precision(Precision.EXACT)
        .memoryCacheKey("tiny:$url").crossfade(false).build() }
    Image(rememberAsyncImagePainter(request, filterQuality = FilterQuality.High), null, modifier, contentScale = ContentScale.Crop, alpha = alpha)
}
private const val TINY_COVER_PX = 12

/** Three bars that dance while the song plays and stand while it is paused. */
@Composable internal fun EqualizerMark(playing: Boolean, modifier: Modifier = Modifier) {
    val moving = playing && rememberMayMove()
    val heights = if (moving) {
        val swing = rememberInfiniteTransition(label = "equaliser") // motion: music-timed
        listOf(700, 560, 820).map { ms -> swing.animateFloat(.3f, 1f, infiniteRepeatable(tween(ms, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bar") }
    } else remember { listOf(.45f, .8f, .6f).map { mutableFloatStateOf(it) } }
    Box(modifier.size(RiffRecord.equalizer).drawBehind {
        val w = size.width / 5
        heights.forEachIndexed { i, h -> val tall = size.height * h.value
            drawRoundRect(Color.White, Offset(i * w * 2, (size.height - tall) / 2), geometry(w, tall), androidx.compose.ui.geometry.CornerRadius(w / 2)) }
    })
}
private fun geometry(w: Float, h: Float) = androidx.compose.ui.geometry.Size(w, h)

/** A record out of its sleeve. A single's vinyl is tinted by its cover ([tinted]); the label turns while [turning]. */
@Composable internal fun RecordDisc(url: String?, key: String, tinted: Boolean, turning: Boolean, modifier: Modifier = Modifier) {
    val angle = remember { Animatable(0f) }
    val moves = turning && rememberMayMove()
    LaunchedEffect(moves) { while (moves) { angle.animateTo(angle.value + 360f, tween(GlassMotion.discMs, easing = LinearEasing)); angle.snapTo(angle.value % 360f) } }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (tinted) TinyCover(url, Modifier.fillMaxSize().clip(CircleShape))
        Box(Modifier.fillMaxSize().drawWithCache {
            val r = size.minDimension / 2; val step = RiffRecord.grooves.toPx(); val line = Stroke(RiffRecord.line.toPx())
            val shine = Brush.sweepGradient(0f to Color.Transparent, .08f to Color.Transparent, .14f to Color.White.copy(alpha = .26f), .2f to Color.Transparent,
                .48f to Color.Transparent, .58f to Color.White.copy(alpha = .2f), .66f to Color.Transparent, 1f to Color.Transparent)
            onDrawBehind {
                if (!tinted) drawCircle(RiffRecord.vinyl)
                var at = r - step
                while (at > r * .36f) { drawCircle(if (tinted) Color.Black.copy(alpha = .3f) else RiffRecord.groove, at, style = line); at -= step }
                drawCircle(shine); drawCircle(Color.White.copy(alpha = .18f), r - line.width / 2, style = line)
            }
        })
        Box(Modifier.fillMaxSize(.34f).graphicsLayer { rotationZ = angle.value }.clip(CircleShape)) { CatalogArtwork(url, key, Modifier.fillMaxSize()) }
        Box(Modifier.fillMaxSize(if (tinted) .14f else .04f).background(RiffRecord.hole, CircleShape))
    }
}
