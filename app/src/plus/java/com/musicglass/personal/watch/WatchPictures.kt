package com.musicglass.personal.watch

import android.graphics.ImageDecoder
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import coil3.asImage
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.request.ImageRequest
import coil3.request.Options
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.RiffBackHandler
import com.musicglass.personal.blockTouchesBelow
import com.musicglass.personal.clampVideoOffset
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import com.musicglass.personal.zoomVideoAbout
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import okio.BufferedSource
import okio.ByteString.Companion.encodeUtf8

/** The pictures of a post. The one at [first] was tapped, and grows out of [place]; [onTurn] hears which one shows, so that the post is at the same one when it goes back. */
internal class Album(val pictures: List<String>, val first: Int, val place: StillPlace, val onTurn: (Int) -> Unit = {})
@Stable internal class WatchAlbum { var shown by mutableStateOf<Album?>(null) }

/** The address of the whole picture, as large as a screen can use: a post shows only the square its channel cut out of it. One that moves goes on moving. */
internal fun wholePicture(url: String): String { val cut = url.indexOf('='); val host = url.substringAfter("://").substringBefore('/')
    return if (cut < 0 || !(host.endsWith("ggpht.com") || host.endsWith("googleusercontent.com")) || !SIZED.matches(url.substring(cut))) url else url.take(cut) + "=s2160-" + if ("rwa" in url.substring(cut).split('-')) "nd-v1-rwa" else "rw-nd-v1" }
private val SIZED = Regex("=[swh]\\d+(-.*)?")

/** Whether a file holds a picture that moves: any GIF, or a WebP that says so. */
internal fun moves(file: BufferedSource): Boolean = file.rangeEquals(0, GIF) || file.request(WEBP_FLAGS + 1) && file.rangeEquals(8, WEBP) && file.buffer[WEBP_FLAGS].toInt() and 2 != 0
private val GIF = "GIF8".encodeUtf8(); private val WEBP = "WEBPVP8X".encodeUtf8(); private const val WEBP_FLAGS = 20L
/** Android's own reader for pictures that move. The app's loader has none and shows their first moment. */
private object MovingPictures : Decoder.Factory {
    override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? = if (!moves(result.source.source())) null else Decoder { runInterruptible(Dispatchers.IO) { val bytes = result.source.use { it.source().readByteArray() }
        DecodeResult(ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { reader, about, _ -> val most = maxOf(about.size.width, about.size.height); if (most > MOVING_MOST) reader.setTargetSampleSize((most + MOVING_MOST - 1) / MOVING_MOST) }.asImage(shareable = false), isSampled = false) } }
}
private const val MOVING_MOST = 1080

/** A picture of a post. One that moves does so, unless less motion was asked for and nobody asked for just this one. */
@Composable internal fun PostPicture(url: String, modifier: Modifier, said: String?, scale: ContentScale, large: Boolean = false, onSize: (Size) -> Unit = {}, onFailed: () -> Unit = {}) { val context = LocalContext.current; val still = LocalMotionPolicy.current.reduced && !large
    val request = remember(url, still, large) { ImageRequest.Builder(context).data(url).apply { if (!still) decoderFactory(MovingPictures); if (large) size(coil3.size.Size.ORIGINAL) }.build() }
    AsyncImage(request, said, modifier, contentScale = scale, onSuccess = { onSize(it.painter.intrinsicSize) }, onError = { onFailed() }) }
/** Two fingers that part on a picture ask for it large as well. */
@Composable internal fun Modifier.spreads(key: Any?, onSpread: () -> Unit): Modifier { val go by rememberUpdatedState(onSpread)
    return pointerInput(key) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); var wide = 1f; var went = false
        do { val event = awaitPointerEvent(); if (event.changes.count { it.pressed } > 1) { wide *= event.calculateZoom(); event.changes.forEach { it.consume() }; if (!went && wide > SPREAD) { went = true; go() } } } while (event.changes.any { it.pressed }) } } }
private const val SPREAD = 1.08f

/** How large one picture is, and where: 1 is all of it on the screen. Offsets are from the middle of the screen. */
@Stable internal class PictureZoom { var scale by mutableFloatStateOf(1f); private set; var offset by mutableStateOf(Offset.Zero); private set
    var screen by mutableStateOf(Size.Zero); var own by mutableStateOf(Size.Zero)
    /** As large as it stands on the screen by itself. */
    val fit: Size get() = if (own.width <= 0f || own.height <= 0f || screen.width <= 0f) Size(screen.width, screen.width) else minOf(screen.width / own.width, screen.height / own.height).let { Size(own.width * it, own.height * it) }
    val large: Boolean get() = scale > 1.01f
    /** What two taps make of it: at least twice as large, and as large as fills the screen where that is not much more. */
    val tapped: Float get() { val fills = fit.let { if (it.width <= 0f) 1f else maxOf(screen.width / it.width, screen.height / it.height) }; return if (fills in 1.6f..4f) fills else 2.5f }
    fun by(factor: Float, about: Offset, pan: Offset = Offset.Zero) { val (to, at) = zoomVideoAbout(scale, offset, factor, about, MOST); scale = to; offset = clampVideoOffset(at + pan, to, screen, fit) }
    /** Moves it, and says how much of [step] it had room for. */
    fun pan(step: Offset): Offset { val was = offset; offset = clampVideoOffset(offset + step, scale, screen, fit); return offset - was }
    suspend fun to(target: Float, about: Offset, spec: androidx.compose.animation.core.AnimationSpec<Float>) = animate(scale, target, animationSpec = spec) { value, _ -> by(value / scale, about) }
    fun reset() { scale = 1f; offset = Offset.Zero }
    private companion object { const val MOST = 6f }
}
/** Let go: far enough down, or thrown down, puts the pictures away. */
internal fun picturesLeave(down: Float, high: Float, velocity: Float): Boolean = down > 0f && (down > high * .16f && velocity > -THROWN || velocity > THROWN)
private const val THROWN = 1100f

@Composable internal fun WatchPictures(album: WatchAlbum) { val shown = album.shown ?: return; key(shown) { Pictures(shown) { if (album.shown === shown) album.shown = null } } }

/** The pictures of a post over everything: two fingers or two taps make one larger, one finger moves it, a swipe leads to the next, and a pull down or Back puts it back into its post. */
@Composable private fun Pictures(album: Album, onGone: () -> Unit) { val motion = LocalMotionPolicy.current; val scope = rememberCoroutineScope()
    val out = remember { Animatable(0f) }; var leaves by remember { mutableStateOf(false) }; var pull by remember { mutableStateOf(Offset.Zero) }; var names by remember { mutableStateOf(true) }
    val pager = rememberPagerState(album.first.coerceIn(album.pictures.indices)) { album.pictures.size }; val zooms = remember { album.pictures.map { PictureZoom() } }; var screen by remember { mutableStateOf(Size.Zero) }
    val from = remember { mutableStateOf(album.place.bounds()) }
    LaunchedEffect(leaves) { if (leaves) { from.value = album.place.bounds()?.takeIf { it.bottom > 0f && it.top < screen.height }; val zoom = zooms[pager.currentPage]; if (zoom.large) launch { zoom.to(1f, Offset.Zero, GlassMotion.exit(GlassMotion.screenMs, motion)) }; out.animateTo(0f, GlassMotion.exit(GlassMotion.screenMs, motion)); onGone() } else out.animateTo(1f, GlassMotion.timed(GlassMotion.screenMs, motion)) }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { at -> if (at != album.first || out.value == 1f) album.onTurn(at); zooms.forEachIndexed { n, zoom -> if (n != at) zoom.reset() } } }
    val back = RiffBackHandler(!leaves, motion.reduced) { leaves = true }
    fun low() = (pull.y / screen.height.coerceAtLeast(1f)).coerceIn(0f, 1f) + back.progress.value * .3f
    Box(Modifier.fillMaxSize().blockTouchesBelow().onSizeChanged { screen = it.toSize() }.drawBehind { drawRect(Color.Black, alpha = (out.value * (1f - low() * 1.4f)).coerceIn(0f, 1f)) }.testTag("watch_pictures")) {
        // It grows out of its place in the post, cut as it is there, and shrinks back into it.
        Box(Modifier.fillMaxSize().drawWithContent { val place = from.value; if (place == null || out.value == 1f) drawContent() else { val at = lerp(place, Rect(Offset.Zero, size), out.value); clipRect(at.left, at.top, at.right, at.bottom) { this@drawWithContent.drawContent() } } }
            .graphicsLayer { val place = from.value; val much = out.value; val down = 1f - low() * .5f; val fit = zooms[pager.currentPage].fit; if (place == null || fit.width <= 0f || fit.height <= 0f) { alpha = much; scaleX = down; scaleY = down; translationX = pull.x; translationY = pull.y; return@graphicsLayer }
                val small = maxOf(place.width / fit.width, place.height / fit.height); val scale = lerp(small, down, much); scaleX = scale; scaleY = scale; val at = lerp(place.center - size.center, pull, much); translationX = at.x; translationY = at.y }) {
            HorizontalPager(pager, Modifier.fillMaxSize(), pageSpacing = WatchLook.edge, beyondViewportPageCount = 1, userScrollEnabled = !leaves) { at -> val zoom = zooms[at]; val url = album.pictures[at]; var whole by remember(url) { mutableStateOf(true) }; val said = string(R.string.watch_picture_x, at + 1, album.pictures.size)
                Box(Modifier.fillMaxSize().onSizeChanged { zoom.screen = it.toSize() }.pointerInput(zoom) { looks(zoom, scope, motion, { pull = it }, { velocity -> if (picturesLeave(pull.y, size.height.toFloat(), velocity)) { uiHaptic(HapticCue.Dismiss); leaves = true } else scope.launch { val was = pull; animate(1f, 0f, animationSpec = GlassMotion.settle(motion)) { value, _ -> pull = was * value } } }) { names = !names } }
                    .graphicsLayer { scaleX = zoom.scale; scaleY = zoom.scale; translationX = zoom.offset.x; translationY = zoom.offset.y }.testTag("watch_picture:$at")) {
                    // What the post showed stands there until the whole picture has come.
                    var came by remember(url) { mutableStateOf(false) }; if (!came) PostPicture(url, Modifier.fillMaxSize(), null, ContentScale.Fit, onSize = { if (!came) zoom.own = it })
                    PostPicture(if (whole) wholePicture(url) else url, Modifier.fillMaxSize(), said, ContentScale.Fit, large = true, onSize = { came = true; zoom.own = it }) { whole = false } } }
        }
        AnimatedVisibility(names && !leaves && pull == Offset.Zero, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion))) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = WatchLook.badgePadV), verticalAlignment = Alignment.CenterVertically) { WatchRound(WatchSigns.Close, string(R.string.close), "watch_pictures_close") { leaves = true }; Box(Modifier.weight(1f))
                if (album.pictures.size > 1) Text("${pager.currentPage + 1}/${album.pictures.size}", color = White, style = WatchLook.length, modifier = Modifier.padding(end = WatchLook.badgeRise).clip(CircleShape).background(WatchLook.badge).padding(horizontal = WatchLook.badgeRise, vertical = WatchLook.badgePadV).testTag("watch_pictures_count")) } }
    }
}

private enum class Way { Unsure, Moves, Pulls, Larger, Theirs }
/** What the fingers do on one picture. What is meant for the next picture is left to the pager. */
private suspend fun PointerInputScope.looks(zoom: PictureZoom, scope: CoroutineScope, motion: com.musicglass.personal.MotionPolicy, onPull: (Offset) -> Unit, onLet: (velocity: Float) -> Unit, onTap: () -> Unit) {
    var last = 0L; var lastAt = Offset.Zero; var alone: Job? = null; var runs: Job? = null; val slop = viewConfiguration.touchSlop
    fun about(at: Offset) = at - Offset(size.width / 2f, size.height / 2f)
    awaitEachGesture { val down = awaitFirstDown(requireUnconsumed = false); runs?.cancel(); var way = Way.Unsure; var gone = Offset.Zero; val speed = VelocityTracker().apply { addPointerInputChange(down) }; var time = down.uptimeMillis
        while (true) { val event = awaitPointerEvent(); val touching = event.changes.filter { it.pressed }; time = event.changes.first().uptimeMillis; if (touching.isEmpty()) { event.changes.forEach { speed.addPointerInputChange(it) }; break }
            if (touching.size > 1 && way != Way.Pulls && way != Way.Theirs) { way = Way.Larger; if (event.calculateCentroidSize() > 0f) zoom.by(event.calculateZoom(), about(event.calculateCentroid(useCurrent = false)), event.calculatePan()); event.changes.forEach { it.consume() }; speed.resetTracking(); continue }
            val one = touching.first(); speed.addPointerInputChange(one); if (way == Way.Unsure && one.isConsumed) { way = Way.Theirs }
            val step = one.positionChange(); gone += step
            if (way == Way.Larger) way = Way.Moves
            if (way == Way.Unsure && gone.getDistance() > slop) way = if (zoom.large) { val room = zoom.pan(gone); if (abs(gone.x) > abs(gone.y) && abs(room.x) < 1f) Way.Theirs else Way.Moves } else if (gone.y > abs(gone.x)) { gone = Offset.Zero; Way.Pulls } else Way.Theirs
            when (way) { Way.Moves -> { zoom.pan(step); one.consume() }; Way.Pulls -> { onPull(Offset(gone.x, gone.y.coerceAtLeast(0f))); one.consume() }; else -> Unit } }
        val threw = speed.calculateVelocity(); val flung = Offset(threw.x, threw.y)
        when (way) { Way.Pulls -> onLet(threw.y)
            Way.Larger, Way.Moves -> if (!zoom.large) runs = scope.launch { zoom.to(1f, Offset.Zero, GlassMotion.settle(motion)) } else if (!motion.reduced && flung.getDistance() > slop) runs = scope.launch { var was = Offset.Zero; AnimationState(Offset.VectorConverter, Offset.Zero, flung).animateDecay(exponentialDecay(frictionMultiplier = 2f)) { zoom.pan(value - was); was = value } }
            Way.Unsure -> if (time - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) { if (down.uptimeMillis - last < viewConfiguration.doubleTapTimeoutMillis && (down.position - lastAt).getDistance() < slop * 6) { alone?.cancel(); last = 0L; uiHaptic(); val to = if (zoom.large) 1f else zoom.tapped; runs = scope.launch { zoom.to(to, about(down.position), GlassMotion.settle(motion)) } }
                else { last = time; lastAt = down.position; alone = scope.launch { delay(viewConfiguration.doubleTapTimeoutMillis); onTap() } } }
            Way.Theirs -> Unit } }
}
