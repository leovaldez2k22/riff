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
import coil3.request.transformations
import coil3.size.Precision

/** Whether something may move by itself: not with animations off, not behind another window, not while the battery is saved. */
@Composable internal fun rememberMayMove(): Boolean {
    val context = LocalContext.current
    val shown = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val saving = remember(shown) { context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true }
    return shown && !saving && !LocalMotionPolicy.current.reduced
}

/**
 * The cover as a soft ground of its colours, without a blur effect, so Android 11 has it too. Null has no picture and
 * draws nothing. Until 12 December it was the cover at 12 pixels, stretched: over a whole panel (an album turned over
 * on an artist page) its pixels showed as blocks (owner). It is now decoded small, enlarged and blurred once in software
 * ([SoftCover]), so what is stretched has no edges left to show.
 */
@Composable internal fun TinyCover(url: String?, modifier: Modifier = Modifier, alpha: Float = 1f) {
    if (url.isNullOrBlank()) return
    val context = LocalContext.current
    // A key of its own: without it the sharp picture already in memory is handed back.
    val request = remember(url, context) { ImageRequest.Builder(context).data(url).size(TINY_COVER_PX).precision(Precision.EXACT)
        .transformations(SoftCover).memoryCacheKey("soft:$url").crossfade(false).build() }
    Image(rememberAsyncImagePainter(request, filterQuality = FilterQuality.High), null, modifier, contentScale = ContentScale.Crop, alpha = alpha)
}
private const val TINY_COVER_PX = 32
internal const val SOFT_COVER_PX = 64
internal const val SOFT_COVER_RADIUS = 6
internal const val SOFT_COVER_PASSES = 3

/** The small cover enlarged to [SOFT_COVER_PX] and box-blurred three times (close to a Gaussian): smooth when stretched. */
internal object SoftCover : coil3.transform.Transformation() {
    override val cacheKey = "soft-cover-$SOFT_COVER_PX-$SOFT_COVER_RADIUS-$SOFT_COVER_PASSES"
    override suspend fun transform(input: android.graphics.Bitmap, size: coil3.size.Size): android.graphics.Bitmap {
        val side = SOFT_COVER_PX
        val scaled = android.graphics.Bitmap.createScaledBitmap(input, side, side, true)
        val pixels = IntArray(side * side).also { scaled.getPixels(it, 0, side, 0, 0, side, side) }
        val soft = softenPixels(pixels, side, side, SOFT_COVER_RADIUS, SOFT_COVER_PASSES)
        return android.graphics.Bitmap.createBitmap(soft, side, side, android.graphics.Bitmap.Config.ARGB_8888)
    }
}

/** [passes] separable box blurs of [radius] over ARGB [pixels], edges clamped. Pure, so it is tested on the JVM. */
internal fun softenPixels(pixels: IntArray, width: Int, height: Int, radius: Int, passes: Int): IntArray {
    var from = pixels.copyOf(); var to = IntArray(pixels.size)
    fun pass(horizontal: Boolean) {
        val lines = if (horizontal) height else width; val length = if (horizontal) width else height
        for (line in 0 until lines) for (i in 0 until length) {
            var a = 0; var r = 0; var g = 0; var b = 0
            for (k in -radius..radius) {
                val j = (i + k).coerceIn(0, length - 1)
                val c = from[if (horizontal) line * width + j else j * width + line]
                a += c ushr 24; r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF
            }
            val n = 2 * radius + 1
            to[if (horizontal) line * width + i else i * width + line] = (a / n shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
        }
        val t = from; from = to; to = t
    }
    repeat(passes) { pass(true); pass(false) }
    return from
}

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
