package com.musicglass.personal.watch

import android.view.Surface
import android.graphics.SurfaceTexture
import com.musicglass.personal.SONG_PICTURE
import android.view.TextureView
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.musicglass.personal.LocalMotionPolicy
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/*
 * The light the playing picture throws on its page, and in full screen into the black beside it. A very small copy of the
 * picture is taken a few times a second, mirrored at its edge and blurred so far that only its colours are left.
 */

/** The size of the copy, and of the two drawings that are made of it. */
internal const val COPY_WIDE = 32; internal const val COPY_HIGH = 18
private const val PAGE_WIDE = 36; private const val PAGE_HIGH = 56
private const val SIDE_WIDE = 64; private const val SIDE_HIGH = 36

/** How bright a page may shine: grey words stand on it. Beside the picture nothing is read, so there it may shine more. */
internal const val EDGE_MOST = .11f; internal const val PAGE_MOST = .05f; private const val SIDE_MOST = .2f

/** Three numbers a cell, 0 to 1: red, green and blue. */
internal fun lightOf(pixels: IntArray): FloatArray { val out = FloatArray(pixels.size * 3); pixels.forEachIndexed { i, p -> out[i * 3] = (p shr 16 and 255) / 255f; out[i * 3 + 1] = (p shr 8 and 255) / 255f; out[i * 3 + 2] = (p and 255) / 255f }; return out }
private fun even(part: Float) = part.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
/** How bright a colour is to the eye, 0 to 1. */
internal fun luminance(r: Float, g: Float, b: Float) = .2126f * r.pow(2.2f) + .7152f * g.pow(2.2f) + .0722f * b.pow(2.2f)

/** How much each of [many] cells counts for what lies at [at], [far] parts of the picture wide; together 1. */
private fun weights(many: Int, at: Float, far: Float): FloatArray { val all = FloatArray(many) { val d = ((it + .5f) / many - at) / far; exp(-d * d / 2) }; val sum = all.sum(); if (sum > 0f) for (i in all.indices) all[i] /= sum; return all }
/** A blur of the copy into [wide] by [high] cells. Down first and then across, with weights that are worked out once: it runs ten times a second. */
private class Blur(val wide: Int, val high: Int, down: (Int) -> FloatArray, across: (Int, Int) -> FloatArray) {
    private val down = Array(high, down); private val across = Array(high) { y -> Array(wide) { x -> across(x, y) } }; private val row = FloatArray(COPY_WIDE * 3); private val rgb = FloatArray(3)
    fun run(light: FloatArray, into: IntArray, colour: (Int, FloatArray) -> Int) { for (y in 0 until high) { row.fill(0f); val much = down[y]
        for (from in 0 until COPY_HIGH) { val by = much[from]; if (by < LEAST) continue; val start = from * COPY_WIDE * 3; for (i in row.indices) row[i] += light[start + i] * by }
        for (x in 0 until wide) { val beside = across[y][x]; var r = 0f; var g = 0f; var b = 0f; for (i in 0 until COPY_WIDE) { val by = beside[i]; r += row[i * 3] * by; g += row[i * 3 + 1] * by; b += row[i * 3 + 2] * by }
            rgb[0] = r; rgb[1] = g; rgb[2] = b; into[y * wide + x] = colour(y, rgb) } } }
    private companion object { const val LEAST = .0005f }
}
private fun colour(rgb: FloatArray, bright: Float, most: Float): Int { val r = rgb[0] * bright; val g = rgb[1] * bright; val b = rgb[2] * bright; val shines = luminance(r, g, b); val less = if (shines > most) (most / shines).pow(1 / 2.2f) else 1f
    fun part(value: Float) = (value * less * 255).roundToInt().coerceIn(0, 255)
    return -0x1000000 or (part(r) shl 16) or (part(g) shl 8) or part(b) }

/** The page under the picture: right below it the colours of its lower edge, further down those of its middle, and at last nearly one colour. */
internal fun pageLight(light: FloatArray, into: IntArray = IntArray(PAGE_WIDE * PAGE_HIGH)): IntArray { synchronized(PAGE) { PAGE.run(light, into) { y, rgb -> val down = downAt(y); colour(rgb, .9f - .1f * even(down / .6f), EDGE_MOST + (PAGE_MOST - EDGE_MOST) * even(down / .08f)) } }; return into }
private fun downAt(y: Int) = (y + .5f) / PAGE_HIGH
private val PAGE by lazy { Blur(PAGE_WIDE, PAGE_HIGH, { y -> val down = downAt(y); weights(COPY_HIGH, 1f - minOf(down / .55f, 1f) * .5f, .06f + .22f * even(down)) }, { x, y -> weights(COPY_WIDE, (x + .5f) / PAGE_WIDE, .07f + .4f * even(downAt(y))) }) }
/** A whole screen around a picture that leaves [side] of its width free at each side and [over] of its height above and below: what is beside it mirrors it. */
internal fun sideLight(light: FloatArray, side: Float, over: Float, into: IntArray = IntArray(SIDE_WIDE * SIDE_HIGH)): IntArray { val free = side to over
    fun mirrored(at: Float, free: Float): Float { val p = (at - free) / (1f - 2 * free).coerceAtLeast(.1f); return if (p < 0f) -p else if (p > 1f) 2f - p else p }
    val blur = sides?.takeIf { it.first == free }?.second ?: run { val across = Array(SIDE_WIDE) { x -> weights(COPY_WIDE, mirrored((x + .5f) / SIDE_WIDE, side), .07f) }; Blur(SIDE_WIDE, SIDE_HIGH, { y -> weights(COPY_HIGH, mirrored((y + .5f) / SIDE_HIGH, over), .1f) }, { x, _ -> across[x] }) }.also { sides = free to it }
    synchronized(blur) { blur.run(light, into) { _, rgb -> colour(rgb, .8f, SIDE_MOST) } }; return into }
/** The last room's weights: it changes only when the phone is turned or the picture has another shape. */
@Volatile private var sides: Pair<Pair<Float, Float>, Blur>? = null

/** How much of a room a picture of [shape] leaves free: at each side of it, and above and below it, in parts of the room. */
internal fun freeBeside(wide: Float, high: Float, shape: Float): Pair<Float, Float> { if (wide <= 0f || high <= 0f || shape <= 0f) return 0f to 0f; val room = wide / high
    return if (shape < room) (1f - shape / room) / 2 to 0f else 0f to (1f - room / shape) / 2 }

/** The light now, and how far it is turned down. */
@Stable internal class Glow {
    /** Rises with every new drawing. */
    private var turn by mutableIntStateOf(0)
    private var page: Pair<Bitmap, Bitmap>? = null; private var sides: Pair<Bitmap, Bitmap>? = null; private var shown = FloatArray(0); var lit by mutableStateOf(false); private set
    /** 1 when nothing touches the page. */
    val calm = Animatable(1f)
    /** The free part at each side and above in full screen; null on the page. */
    var beside: Pair<Float, Float>? = null; private var drawnFor: Pair<Float, Float>? = null
    /** Goes a step towards [light]; false when it is there already. */
    suspend fun towards(light: FloatArray, step: Float): Boolean { val from = shown.takeIf { it.size == light.size } ?: FloatArray(light.size); var far = 0f; val next = FloatArray(light.size) { val by = light[it] - from[it]; if (abs(by) > far) far = abs(by); from[it] + by * step }
        val free = beside; if (far < STILL && lit && free == drawnFor) return false; shown = next; drawnFor = free
        withContext(Dispatchers.Default) { if (free == null) { val two = page ?: (blank(PAGE_WIDE, PAGE_HIGH) to blank(PAGE_WIDE, PAGE_HIGH)).also { page = it }; other(two).setPixels(pageLight(next), 0, PAGE_WIDE, 0, 0, PAGE_WIDE, PAGE_HIGH) }
            else { val two = sides ?: (blank(SIDE_WIDE, SIDE_HIGH) to blank(SIDE_WIDE, SIDE_HIGH)).also { sides = it }; other(two).setPixels(sideLight(next, free.first, free.second), 0, SIDE_WIDE, 0, 0, SIDE_WIDE, SIDE_HIGH) } }
        turn++; lit = true; return true }
    private fun blank(wide: Int, high: Int) = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888)
    // One is on the screen while the other is drawn.
    private fun other(two: Pair<Bitmap, Bitmap>) = if (turn % 2 == 0) two.second else two.first
    private fun now(two: Pair<Bitmap, Bitmap>) = if (turn % 2 == 0) two.first else two.second
    fun out() { lit = false; shown = FloatArray(0) }
    fun DrawScope.draw(much: Float, aside: Boolean) { if (!lit) return; val two = (if (aside) sides else page) ?: return; turn
        drawImage(now(two).asImageBitmap(), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = (much * calm.value).coerceIn(0f, 1f), filterQuality = FilterQuality.Low) }
    private companion object { const val STILL = .012f }
}
/** The light of the page that is shown; null where there is none. */
internal val LocalGlow = staticCompositionLocalOf<Glow?> { null }

/** Black with the light on it. [much]: behind a sheet it is turned down. */
internal fun Modifier.glows(glow: Glow?, much: Float = 1f, aside: Boolean = false): Modifier = drawBehind { drawRect(Color.Black); glow?.run { draw(much, aside) } }
/** A finger on the page turns the light down; it rises again slowly once the page has been left alone. */
@Composable internal fun Modifier.calmsGlow(glow: Glow?): Modifier { if (glow == null) return this; val scope = rememberCoroutineScope()
    return pointerInput(glow) { awaitPointerEventScope { var job: Job? = null; var down = false; while (true) { val held = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
        if (held && !down) { job?.cancel(); job = scope.launch { glow.calm.animateTo(TOUCHED, tween(DIMS_MS)) } } else if (!held && down) { job?.cancel(); job = scope.launch { glow.calm.animateTo(TOUCHED, tween(DIMS_MS)); delay(RESTS_MS); glow.calm.animateTo(1f, tween(RISES_MS, easing = LinearEasing)) } }
        down = held } } } }
private const val TOUCHED = .28f; private const val DIMS_MS = 220; private const val RESTS_MS = 2_000L; private const val RISES_MS = 2_000
/** How much of the light stays behind a sheet. */
internal const val BEHIND_SHEET = .5f

/** What the video is drawn on, wherever it stands in the window: a surface of its own in full screen, a part of the page elsewhere. */
private fun shownSurface(view: View): View? = when { !view.isShown -> null; view is TextureView -> view.takeIf { it.tag == SONG_PICTURE && it.isAvailable && it.width > 0 }; view is SurfaceView -> view.takeIf { it !is MeteorView && it.holder.surface?.isValid == true && it.width > 0 }; view is ViewGroup -> (view.childCount - 1 downTo 0).firstNotNullOfOrNull { shownSurface(view.getChildAt(it)) }; else -> null }
/** The picture on [surface] in a few pixels; null when the phone does not give it. */
private suspend fun copied(surface: View, into: Bitmap, on: Handler, page: PagePicture): IntArray? = if (surface is TextureView) page.copied(surface, into, on) else copied(into) { said -> PixelCopy.request(surface as SurfaceView, into, said, on) }
private suspend fun copied(into: Bitmap, ask: (PixelCopy.OnPixelCopyFinishedListener) -> Unit): IntArray? = suspendCancellableCoroutine { goes ->
    try { ask { said -> goes.resume(if (said == PixelCopy.SUCCESS) pixelsOf(into) else null) } } catch (gone: IllegalArgumentException) { goes.resume(null) } }
private fun pixelsOf(copy: Bitmap) = IntArray(COPY_WIDE * COPY_HIGH).also { copy.getPixels(it, 0, COPY_WIDE, 0, 0, COPY_WIDE, COPY_HIGH) }
/**
 * Copies a picture that is a part of the page. The view's own way makes the main thread wait for the graphics chip, five times a
 * second; what was drawn into it last can be copied beside it instead. A phone that does not give that is asked the view's way, less often.
 */
private class PagePicture { private var of: SurfaceTexture? = null; private var surface: Surface? = null; private var refused = 0; private var turn = 0; private var again = false
    suspend fun copied(view: TextureView, into: Bitmap, on: Handler): IntArray? { val now = view.surfaceTexture ?: return null
        if (now !== of) { close(); of = now; surface = Surface(now); refused = 0; again = false }
        if (refused < REFUSED_MOST) {
            val from = surface?.takeIf { it.isValid }; val got = if (from == null) null else copied(into) { said -> PixelCopy.request(from, into, said, on) }
            if (got != null && got.any { it ushr 24 != 0 }) { refused = 0; return got }; refused++; return null }
        if (turn++ % SELDOM != 0) return null
        view.getBitmap(into); val got = pixelsOf(into).takeIf { all -> all.any { it ushr 24 != 0 } }
        // Before a video's first picture there is nothing to copy, which looks like a refusal: asked once more when there is one.
        if (got != null && !again) { again = true; refused = 0 }; return got }
    fun close() { surface?.release(); surface = null; of = null }
    private companion object { const val REFUSED_MOST = 5; const val SELDOM = 3 } }

/**
 * Follows the playing picture for as long as [on]. Nothing is copied while Riff is not to be seen or the battery is being
 * saved, and a picture that stands still is only looked at now and then.
 */
@Composable internal fun rememberGlow(model: WatchModel, on: Boolean, beside: Pair<Float, Float>? = null): Glow? {
    val wanted = on && !Sparing.on && model.choices.on(WatchSwitch.Glow) && !LocalMotionPolicy.current.reduced; if (!wanted) return null
    val glow = remember { Glow() }; glow.beside = beside; val view = LocalView.current; val owner = LocalLifecycleOwner.current; val context = LocalContext.current
    LaunchedEffect(glow, view, owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager; val worker = HandlerThread("RiffGlow").apply { start() }; val hand = Handler(worker.looper); val small = Bitmap.createBitmap(COPY_WIDE, COPY_HIGH, Bitmap.Config.ARGB_8888); var light: FloatArray? = null; var ticks = 0; val page = PagePicture()
        try { while (true) {
            if (power?.isPowerSaveMode == true) { glow.out(); delay(SAVES_MS); continue }
            val moves = model.playback.state.playing
            if (ticks++ % (if (moves) EVERY else EVERY * 4) == 0) shownSurface(view.rootView)?.let { surface -> copied(surface, small, hand, page)?.let { light = lightOf(it) } }
            light?.let { glow.towards(it, STEP) }; delay(TICK_MS)
        } } finally { page.close(); worker.quitSafely() } } }
    return glow
}
/** Ten steps a second; a new copy at every second one. */
private const val TICK_MS = 100L; private const val EVERY = 2; private const val STEP = .3f; private const val SAVES_MS = 5_000L
