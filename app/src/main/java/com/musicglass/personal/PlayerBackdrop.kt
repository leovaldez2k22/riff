package com.musicglass.personal

import androidx.compose.runtime.SideEffect
import kotlin.math.pow
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toIntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Feature 34.2: the player's lower half is built from the cover itself, so it always matches the sleeve. A 6 × 6
 * mesh of the cover's colours (the row at the seam kept, the rest flipped and turned sideways so it never reads as a
 * mirror image), a blurred 128 px copy over it, and a dark gradient for white text. Both are made once per cover on a
 * worker thread and cached; nothing is blurred live.
 */
internal const val BACKDROP_GRID = 6
internal const val BACKDROP_SAMPLE_PX = 128
internal const val BACKDROP_VIBRANCE = 1.12f
internal const val BACKDROP_FLOOR = .045f
/** Where the sharp art ends, as a share of the panel's height. */
internal const val BACKDROP_SEAM = .5f
private const val BACKDROP_BLUR_RADIUS = 6
private const val BACKDROP_BLUR_PASSES = 3
/** The blurred copy's opacity over the mesh. */
private const val BACKDROP_BLUR_ALPHA = .6f
/** How far down the panel below the seam the blurred copy takes to come in fully. */
private const val BACKDROP_BLUR_FADE = .35f
/** A backdrop this light or darker gets no scrim, and from [BACKDROP_SCRIM_FULL] on all the scrim it needs. */
internal const val BACKDROP_SCRIM_FROM = .35f
internal const val BACKDROP_SCRIM_FULL = .6f
internal const val BACKDROP_INK_LIGHT = .10f
/** The player's own darkening on a white cover is this share of what the queue's needs (lightened 16 Dec: the seam scrim no longer stacks on it). */
internal const val BACKDROP_DECK_SCRIM_SHARE = .68f
/** The fixed seam gradient's full strength below the cover; suppressed under a white cover's deck scrim so it is not darkened twice. */
private const val BACKDROP_SEAM_SCRIM_ALPHA = .36f
internal const val BACKDROP_WHITE_LIGHT = .70f
internal const val BACKDROP_WHITE_COLOUR = .16f
/** Where the player's scrim starts and where it is whole, as shares of the panel: a long, soft way down to the title. */
private const val BACKDROP_SCRIM_TOP = .26f
private const val BACKDROP_SCRIM_BOTTOM = .54f

/** The average colour of each cell of a [grid] × [grid] split of [pixels] ([width] × [height]), row by row. */
internal fun meshColors(pixels: IntArray, width: Int, height: Int, grid: Int = BACKDROP_GRID): IntArray {
    val out = IntArray(grid * grid)
    for (row in 0 until grid) for (column in 0 until grid) {
        val x0 = column * width / grid; val x1 = ((column + 1) * width / grid).coerceAtLeast(x0 + 1)
        val y0 = row * height / grid; val y1 = ((row + 1) * height / grid).coerceAtLeast(y0 + 1)
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        for (y in y0 until y1.coerceAtMost(height)) for (x in x0 until x1.coerceAtMost(width)) {
            val p = pixels[y * width + x]; r += p shr 16 and 0xFF; g += p shr 8 and 0xFF; b += p and 0xFF; n++
        }
        n = n.coerceAtLeast(1)
        out[row * grid + column] = (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
    }
    return out
}

/**
 * The deck's layout of the mesh: its first row is the cover's last (against the seam); the rows above that, flipped
 * so the ones nearest the seam come first, are then turned sideways (rows become columns). The cover's own colours,
 * in its own proportions, without a mirrored face or horizon.
 */
internal fun deckMesh(mesh: IntArray, grid: Int = BACKDROP_GRID): IntArray {
    val out = IntArray(grid * grid)
    for (column in 0 until grid) out[column] = mesh[(grid - 1) * grid + column]
    // The cover's rows grid-2 downTo 0, flipped; then turned: deck cell (row, column) takes flipped cell (column, row).
    val rest = grid - 1
    for (row in 1 until grid) for (column in 0 until grid) {
        val flippedRow = column * rest / grid
        val sourceRow = grid - 2 - flippedRow
        val sourceColumn = (row - 1) * grid / rest
        out[row * grid + column] = mesh[sourceRow.coerceIn(0, grid - 1) * grid + sourceColumn.coerceIn(0, grid - 1)]
    }
    return out
}

/** Slightly more saturated, and never quite black, so a near-black cover still has depth. */
internal fun deckTone(argb: Int): Int {
    val r = (argb shr 16 and 0xFF) / 255f; val g = (argb shr 8 and 0xFF) / 255f; val b = (argb and 0xFF) / 255f
    val mean = (r + g + b) / 3f
    fun channel(c: Float) = (mean + (c - mean) * BACKDROP_VIBRANCE).coerceIn(BACKDROP_FLOOR, 1f)
    return (0xFF shl 24) or ((channel(r) * 255).toInt() shl 16) or ((channel(g) * 255).toInt() shl 8) or (channel(b) * 255).toInt()
}

/** Three box-blur passes over a small copy, horizontally then vertically each time (O(W*H) running sum). */
internal fun boxBlur(pixels: IntArray, width: Int, height: Int, radius: Int = BACKDROP_BLUR_RADIUS, passes: Int = BACKDROP_BLUR_PASSES): IntArray {
    if (width <= 0 || height <= 0 || radius <= 0 || passes <= 0) return pixels.copyOf()
    var source = pixels.copyOf(); var target = IntArray(pixels.size)
    fun pass(horizontal: Boolean) {
        val lines = if (horizontal) height else width; val length = if (horizontal) width else height
        val rLim = radius.coerceAtMost(length - 1)
        for (line in 0 until lines) {
            var r = 0; var g = 0; var b = 0; var n = 0
            for (k in 0..rLim) {
                val p = source[if (horizontal) line * width + k else k * width + line]
                r += p shr 16 and 0xFF; g += p shr 8 and 0xFF; b += p and 0xFF; n++
            }
            for (i in 0 until length) {
                val half = n / 2
                target[if (horizontal) line * width + i else i * width + line] =
                    (0xFF shl 24) or (((r + half) / n) shl 16) or (((g + half) / n) shl 8) or ((b + half) / n)
                val add = i + radius + 1
                if (add < length) {
                    val p = source[if (horizontal) line * width + add else add * width + line]
                    r += p shr 16 and 0xFF; g += p shr 8 and 0xFF; b += p and 0xFF; n++
                }
                val rem = i - radius
                if (rem >= 0) {
                    val p = source[if (horizontal) line * width + rem else rem * width + line]
                    r -= p shr 16 and 0xFF; g -= p shr 8 and 0xFF; b -= p and 0xFF; n--
                }
            }
        }
        val swap = source; source = target; target = swap
    }
    repeat(passes) { pass(true); pass(false) }
    return source
}

/** [deckScrim] darkens from the title down, [panelScrim] the whole panel behind the open queue. */
internal class PlayerBackdropImages(val mesh: ImageBitmap, val blurred: ImageBitmap, val deckScrim: Float = 0f, val panelScrim: Float = 0f,
    /** M2: the page wash's darkening over this mesh ([washScrim]). */
    val wash: Float = WASH_MIN_SCRIM,
    /** Hybrid animated artwork: 4 quadrant anchor ARGB colours derived from [deckMesh] for [drawLivingBackdrop]. */
    val anchors: IntArray = IntArray(4))

/** How much light a colour sends, 0 to 1 (WCAG's relative luminance). */
internal fun backdropLight(argb: Int): Float {
    fun linear(c: Int) = (c / 255f).let { if (it <= .04045f) it / 12.92f else ((it + .055f) / 1.055f).pow(2.4f) }
    return .2126f * linear(argb shr 16 and 0xFF) + .7152f * linear(argb shr 8 and 0xFF) + .0722f * linear(argb and 0xFF)
}

/**
 * How dark a layer white words need over a backdrop this light: nothing on an ordinary cover, and on a white one enough
 * to bring it down to [BACKDROP_INK_LIGHT], where the faint artist name and buttons read too (5 Nov, the owner's choice
 * over a shadow). The ramp keeps a cover just past the start from jumping to dark.
 */
internal fun backdropScrimAlpha(light: Float): Float {
    if (light <= BACKDROP_SCRIM_FROM) return 0f
    val needed = 1f - (BACKDROP_INK_LIGHT / light).coerceAtMost(1f).pow(1f / 2.2f)
    val t = ((light - BACKDROP_SCRIM_FROM) / (BACKDROP_SCRIM_FULL - BACKDROP_SCRIM_FROM)).coerceIn(0f, 1f)
    return needed * t * t * (3f - 2f * t)
}

/**
 * The colour behind the title counts as white or off-white when it is both very light and nearly without colour. BRAT's
 * green and ordinary light covers are not, and keep the player as it was (owner, 5 Nov: off-white is included to be safe).
 */
internal fun backdropIsWhite(cells: List<Int>): Boolean {
    if (cells.isEmpty()) return false
    val r = cells.sumOf { it shr 16 and 0xFF } / cells.size; val g = cells.sumOf { it shr 8 and 0xFF } / cells.size; val b = cells.sumOf { it and 0xFF } / cells.size
    val top = maxOf(r, g, b); val bottom = minOf(r, g, b)
    return backdropLight((r shl 16) or (g shl 8) or b) >= BACKDROP_WHITE_LIGHT && top > 0 && (top - bottom).toFloat() / top <= BACKDROP_WHITE_COLOUR
}

/** The scrims for a [grid] × [grid] mesh: the player's only on a white lower half, the queue's from its lightest cell. */
internal fun backdropScrims(deck: IntArray, grid: Int = BACKDROP_GRID): Pair<Float, Float> {
    val lower = deck.drop(grid * (grid / 2))
    return (if (backdropIsWhite(lower)) backdropScrimAlpha(lower.maxOf(::backdropLight)) * BACKDROP_DECK_SCRIM_SHARE else 0f) to backdropScrimAlpha(deck.maxOf(::backdropLight))
}

// Ten recent covers: enough for instant prev/next skips without holding 24 backdrop bitmaps in memory.
private val backdropCache = android.util.LruCache<String, PlayerBackdropImages>(10)

internal fun cachedPlayerBackdrop(key: String): PlayerBackdropImages? = backdropCache.get(key)
internal fun cachePlayerBackdrop(key: String, images: PlayerBackdropImages) { backdropCache.put(key, images) }
/** Memory pressure ([trimProcessMemory]): the cached backdrops are made again from the cover when next shown. */
internal fun trimPlayerBackdrops() = backdropCache.evictAll()

/** Average relative luminance of [bitmap], used to skip blank/black fade-in frames from animated covers. */
internal fun bitmapMeanLuminance(bitmap: Bitmap): Float {
    val w = bitmap.width; val h = bitmap.height
    if (w <= 0 || h <= 0) return 0f
    val stepX = (w / 16).coerceAtLeast(1)
    val stepY = (h / 16).coerceAtLeast(1)
    var sum = 0.0; var count = 0
    var y = stepY / 2
    while (y < h) {
        var x = stepX / 2
        while (x < w) {
            sum += backdropLight(bitmap.getPixel(x, y))
            count++
            x += stepX
        }
        y += stepY
    }
    return if (count == 0) 0f else (sum / count).toFloat()
}

internal fun backdropImagesFromBitmap(bitmap: Bitmap): PlayerBackdropImages = backdropImages(bitmap)

/** Average colour of the bottom strip of [bitmap] so an album page's lower background melts into animated art. */
internal fun bitmapBottomSeamTone(bitmap: Bitmap): Color {
    val w = bitmap.width; val h = bitmap.height
    if (w <= 0 || h <= 0) return Color.Black
    val y0 = (h * 0.72f).toInt().coerceIn(0, h - 1)
    val stepX = (w / 16).coerceAtLeast(1)
    val stepY = ((h - y0) / 8).coerceAtLeast(1)
    var r = 0L; var g = 0L; var b = 0L; var n = 0
    var y = y0
    while (y < h) {
        var x = 0
        while (x < w) {
            val p = bitmap.getPixel(x, y)
            r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF; n++
            x += stepX
        }
        y += stepY
    }
    if (n == 0) return Color.Black
    return Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt()).readableArtworkTone()
}

private fun backdropImages(bitmap: Bitmap): PlayerBackdropImages {
    val small = if (bitmap.width == BACKDROP_SAMPLE_PX && bitmap.height == BACKDROP_SAMPLE_PX) bitmap
        else Bitmap.createScaledBitmap(bitmap, BACKDROP_SAMPLE_PX, BACKDROP_SAMPLE_PX, true)
    val pixels = IntArray(BACKDROP_SAMPLE_PX * BACKDROP_SAMPLE_PX)
    small.getPixels(pixels, 0, BACKDROP_SAMPLE_PX, 0, 0, BACKDROP_SAMPLE_PX, BACKDROP_SAMPLE_PX)
    val deck = deckMesh(meshColors(pixels, BACKDROP_SAMPLE_PX, BACKDROP_SAMPLE_PX)).map(::deckTone).toIntArray()
    val mesh = smoothMeshBitmap(deck)
    val blurredPixels = boxBlur(pixels, BACKDROP_SAMPLE_PX, BACKDROP_SAMPLE_PX)
    // Bake the top-edge fade directly into the blurred bitmap's alpha so draw time needs zero saveLayer/DstIn FBO.
    val fadeRows = (BACKDROP_SAMPLE_PX * BACKDROP_BLUR_FADE).toInt().coerceAtLeast(1)
    for (y in 0 until fadeRows) {
        val t = ((y + 0.5f) / fadeRows).coerceIn(0f, 1f)
        val eased = t * t * (3f - 2f * t)
        val alpha = (eased * 255f + 0.5f).toInt().coerceIn(0, 255) shl 24
        val row = y * BACKDROP_SAMPLE_PX
        for (x in 0 until BACKDROP_SAMPLE_PX) {
            blurredPixels[row + x] = (blurredPixels[row + x] and 0x00FFFFFF) or alpha
        }
    }
    val blurred = Bitmap.createBitmap(blurredPixels, BACKDROP_SAMPLE_PX, BACKDROP_SAMPLE_PX, Bitmap.Config.ARGB_8888)
    val (deckScrim, panelScrim) = backdropScrims(deck)
    return PlayerBackdropImages(mesh.asImageBitmap(), blurred.asImageBitmap(), deckScrim, panelScrim, washScrim(deck), quadrantAnchors(deck))
}

/** The cover's backdrop, made once and cached by address; null until it is ready or when the cover can't load. */
@Composable
internal fun rememberPlayerBackdrop(url: String?): PlayerBackdropImages? {
    val context = LocalContext.current
    val images by produceState(url?.let(backdropCache::get), url) {
        // A new song keeps the producer's old value (the last song's images) until its own are ready, so the old cover
        // cross-fades into the new one. Checking that old value instead of the cache left the bottom of the player on
        // the first cover (phone checks 29 Oct, bug 2).
        url?.let(backdropCache::get)?.let { value = it; return@produceState }
        if (url.isNullOrBlank()) { value = null; return@produceState }
        // 5.5.1: the cover's shared sample, already BACKDROP_SAMPLE_PX (it was a 256 px request scaled down to 128).
        val bitmap = artworkSample(context, url) ?: return@produceState
        value = withContext(Dispatchers.Default) { runCatching { backdropImages(bitmap) }.getOrNull() }?.also { backdropCache.put(url, it) }
    }
    return images
}

/**
 * The player's background: [fallback] (the cover's tone) until the backdrop is ready, then the mesh, the blurred
 * cover and the legibility gradient, cross-faded when the song changes. It also paints itself into [glass] for the
 * player's glass to read. Not through [riffBackdropSource], and recorded with the standalone [GraphicsLayer.record]:
 * recorded from inside its own drawing, the canvas stopped redrawing, stayed on its first frame (the flat tone), and the
 * art faded into nothing.
 */
@Composable
internal fun PlayerBackdrop(url: String?, fallback: Color, modifier: Modifier = Modifier, glass: RiffBackdrop? = null, queueShown: () -> Float = { 0f }, living: LivingBackdropState? = null, overrideImages: PlayerBackdropImages? = null) =
    PlayerBackdrop(url, { fallback }, modifier, glass, queueShown, living, overrideImages) { false }

@Composable
internal fun PlayerBackdrop(url: String?, fallback: () -> Color, modifier: Modifier = Modifier, glass: RiffBackdrop? = null, queueShown: () -> Float = { 0f }, living: LivingBackdropState? = null, overrideImages: PlayerBackdropImages? = null,
    /** Whether a whole cover stands over the top now, so what is behind it need not be drawn. */
    covered: () -> Boolean) {
    val staticImages = rememberPlayerBackdrop(url)
    val images = overrideImages ?: staticImages
    // Give the wash the new cover's palette once the backdrop exists; LivingBackdropState eases it in from the last.
    // Before the first drawing, not in an effect after it: the wash came late, so a player drawn up from the bar kept a
    // grey background until something else drew it again, and then jumped to its colours (owner, 25 December 2026).
    SideEffect { living?.setTargetAnchors(images?.anchors) }
    val motion = LocalMotionPolicy.current
    var shown by remember { mutableStateOf(images) }
    var leaving by remember { mutableStateOf<PlayerBackdropImages?>(null) }
    val arrival = remember { Animatable(1f) }
    LaunchedEffect(images) {
        if (images === shown) return@LaunchedEffect
        leaving = shown; shown = images
        arrival.snapTo(0f)
        arrival.animateTo(1f, GlassMotion.timed(GlassMotion.ambientMs, motion))
        leaving = null
    }
    val outgoingMeshRenderer = rememberSmoothMeshRenderer()
    val incomingMeshRenderer = rememberSmoothMeshRenderer()
    // 7.2.3: Kyant records this canvas from outside, as a modifier, while the queue's Kyant pills read it.
    Canvas(modifier.then(if (glass == null) Modifier else Modifier.onGloballyPositioned { glass.origin = it.positionInRoot() }.kyantBackdropSource(glass))) {
        val progress = arrival.value
        val incoming = shown
        val outgoing = leaving
        val queue = queueShown()
        val tone = fallback().readableArtworkTone()
        val wash = living?.takeIf { it.hasAnchors() }
        val washVisible = wash?.visibility() ?: 0f
        // One alpha for the decorative layer under the covers: one cover on its own fades in or out with it.
        val layerAlpha = if (incoming == null) 1f - progress else if (outgoing == null) progress else 1f
        val paint: DrawScope.() -> Unit = {
            drawRect(tone)
            // Only the covers cross-fade: the old one stays whole under the new one, and fades out alone when the
            // next cover has not arrived. The wash and scrims are drawn once below, never once per cover.
            outgoing?.let { drawBackdropCover(it, if (incoming == null) 1f - progress else 1f, washVisible, outgoingMeshRenderer) }
            incoming?.let { drawBackdropCover(it, progress, washVisible, incomingMeshRenderer) }
            if (layerAlpha > .001f) {
                // The living colour drift sits over the static blur and under every legibility scrim, so its pools
                // stay visible while white text keeps its contrast. In portrait without an open queue, the top 20%
                // of the resting panel is covered by the opaque hero artwork, so skip rasterizing shader pixels there.
                // Never while the player moves or the song changes: the cover is smaller then, and the edge would show.
                val hiddenTop = if (covered() && progress >= 1f && queue < 0.001f && size.height > size.width) size.height * 0.19f else 0f
                wash?.let { drawLivingBackdrop(it, layerAlpha, startY = hiddenTop) }
                drawBackdropScrims(outgoing, incoming, progress, queue, layerAlpha)
            }
        }
        if (glass != null && glass.readers > 0) {
            glass.layer.record(this, layoutDirection, size.toIntSize()) { paint() }
            drawLayer(glass.layer)
        } else {
            paint()
        }
    }
}

/** The cover's own mesh and blurred copy. The wash and the scrims are drawn once for the whole panel, not per cover. */
private fun DrawScope.drawBackdropCover(images: PlayerBackdropImages, alpha: Float, washVisible: Float, meshRenderer: Any?) {
    if (alpha <= 0f) return
    val seam = size.height * BACKDROP_SEAM
    val deck = IntSize(size.width.toInt(), (size.height - seam).toInt().coerceAtLeast(1))
    // The mesh fills the whole panel, so the art's faded lower edge melts into it.
    drawSmoothMesh(images.mesh, scrim = 0f, alpha = alpha, shaderRenderer = meshRenderer)
    // The wash replaces most of the blur while it runs, so the still cover under it stays quiet.
    val blurAlpha = (BACKDROP_BLUR_ALPHA * (1f - 0.80f * washVisible)) * alpha
    // Top-edge fade is pre-baked into images.blurred's alpha channel in backdropImages(), avoiding saveLayer/DstIn per frame.
    if (blurAlpha > 0.001f) {
        drawImage(images.blurred, dstOffset = IntOffset(0, seam.toInt()), dstSize = deck, alpha = blurAlpha,
            filterQuality = FilterQuality.Medium)
    }
}

// Fixed brushes: their alpha is applied once per frame, so drawing the panel no longer builds two gradient shaders
// (and their colours) on every frame of the living backdrop.
// Compose sizes a ShaderBrush to DrawScope.size (the whole panel), not to the sub-rect passed to drawRect, so every
// stop below is expressed in full-panel coordinates with explicit 0f/1f endpoints. The rects themselves only clip the
// visible part of each gradient.
private val SeamScrimBrush = Brush.verticalGradient(
    0f to Color.Transparent,
    BACKDROP_SEAM to Color.Transparent,
    (BACKDROP_SEAM + .28f * (1f - BACKDROP_SEAM)) to Color.Black.copy(alpha = BACKDROP_SEAM_SCRIM_ALPHA),
    1f to Color.Black.copy(alpha = BACKDROP_SEAM_SCRIM_ALPHA),
)
private fun deckScrimStop(fraction: Float) = BACKDROP_SCRIM_TOP + fraction * (BACKDROP_SCRIM_BOTTOM - BACKDROP_SCRIM_TOP)
private val DeckScrimBrush = Brush.verticalGradient(
    0f to Color.Transparent,
    deckScrimStop(0f) to Color.Transparent,
    deckScrimStop(.2f) to Color.Black.copy(alpha = .07f),
    deckScrimStop(.4f) to Color.Black.copy(alpha = .28f),
    deckScrimStop(.6f) to Color.Black.copy(alpha = .58f),
    deckScrimStop(.8f) to Color.Black.copy(alpha = .86f),
    deckScrimStop(1f) to Color.Black,
    1f to Color.Black,
)

/** The legibility scrims over both covers, darkened by the deck [queue] share and faded by [alpha]. */
internal fun DrawScope.drawBackdropScrims(outgoing: PlayerBackdropImages?, incoming: PlayerBackdropImages?,
    progress: Float, queue: Float, alpha: Float) {
    val seam = size.height * BACKDROP_SEAM
    // Scale the seam scrim down as the white cover's deck scrim takes over, so the lower deck is not darkened twice.
    val deckShare = mixScrim(outgoing, incoming, progress) { it.deckScrim } * (1f - queue)
    val seamAlpha = (1f - (deckShare / BACKDROP_SEAM_SCRIM_ALPHA).coerceIn(0f, 1f)) * alpha
    if (seamAlpha > 0f) {
        drawRect(SeamScrimBrush, topLeft = Offset(0f, seam), size = Size(size.width, size.height - seam), alpha = seamAlpha)
    }
    // Under the art, which stays as it is: only what it fades into gets darker.
    val deckScrim = deckShare * alpha
    if (deckScrim > 0f) {
        val top = size.height * BACKDROP_SCRIM_TOP
        drawRect(DeckScrimBrush, topLeft = Offset(0f, top), size = Size(size.width, size.height - top), alpha = deckScrim)
    }
    val panelScrim = mixScrim(outgoing, incoming, progress) { it.panelScrim } * queue * alpha
    if (panelScrim > 0f) drawRect(Color.Black.copy(alpha = panelScrim))
}

/** [outgoing]'s value easing into [incoming]'s; one alone is used whole, so a first cover is never darkened twice. */
private inline fun mixScrim(outgoing: PlayerBackdropImages?, incoming: PlayerBackdropImages?, progress: Float,
    pick: (PlayerBackdropImages) -> Float): Float = when {
    outgoing == null -> incoming?.let(pick) ?: 0f
    incoming == null -> pick(outgoing)
    else -> pick(outgoing) + (pick(incoming) - pick(outgoing)) * progress
}
