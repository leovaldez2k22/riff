package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode
import kotlin.math.roundToInt

internal data class PreparedPlayerBackdrop(
    val blurred: ImageBitmap,
    val edgeLightness: Float,
    val dominantColor: Color = RiffColors.raised,
    val deckMesh: IntArray = IntArray(0),
)

private const val OPAQUE_ARGB_MASK = 0xFF shl 24

/** Tiny deterministic fallback backdrop so [RiffPlayerGhost] warms blur, mirror, and living SkSL shaders even before a cover downloads. */
internal fun ghostWarmPlayerArtwork(): FullPlayerArtwork {
    val side = 16
    val pixels = IntArray(side * side) { idx ->
        val x = idx % side
        val y = idx / side
        val r = (96 + x * 6).coerceAtMost(220)
        val g = (52 + y * 5).coerceAtMost(180)
        val b = (68 + (side - x) * 4).coerceAtMost(190)
        OPAQUE_ARGB_MASK or (r shl 16) or (g shl 8) or b
    }
    val image = opaqueArtworkBitmap(pixels, side, side)
    val backdrop = preparePlayerBackdrop(image, side = side, radius = 3)
    return FullPlayerArtwork(image, backdrop)
}

/** Weak cache keyed by artwork identity so reopening Full Player is 0ms while never pinning evicted 1200 px covers. */
private object PlayerBackdropCache {
    private val map = java.util.WeakHashMap<ImageBitmap, PreparedPlayerBackdrop>()
    fun get(image: ImageBitmap): PreparedPlayerBackdrop? = synchronized(map) { map[image] }
    fun put(image: ImageBitmap, value: PreparedPlayerBackdrop) = synchronized(map) { map[image] = value }
}

/**
 * Compute BOTH the pre-blurred backdrop bitmap and its right-edge lightness off the UI thread on [Dispatchers.Default],
 * caching by [image] identity so opening or reopening the Full Player never stalls frame 0 with GPU readPixels().
 */
@Composable
internal fun rememberPreparedPlayerBackdrop(image: ImageBitmap?): PreparedPlayerBackdrop? {
    if (image == null) return null
    // Start each image with its own cache entry. A produceState key restarts the job but retains its old value.
    return androidx.compose.runtime.key(image) {
        val cached = remember { PlayerBackdropCache.get(image) }
        val prepared by produceState(cached) {
            value = cached ?: withContext(Dispatchers.Default) {
                preparePlayerBackdrop(image).also { PlayerBackdropCache.put(image, it) }
            }
        }
        prepared
    }
}

internal fun preparePlayerBackdrop(image: ImageBitmap, side: Int = 96, radius: Int = 9): PreparedPlayerBackdrop {
    val w = side.coerceAtLeast(16)
    val h = side.coerceAtLeast(16)
    val src = image.toPixelMap()
    val sw = src.width.coerceAtLeast(1)
    val sh = src.height.coerceAtLeast(1)
    val buf = IntArray(w * h)
    for (y in 0 until h) {
        val sy = ((y + 0.5f) * sh / h).toInt().coerceIn(0, sh - 1)
        for (x in 0 until w) {
            val sx = ((x + 0.5f) * sw / w).toInt().coerceIn(0, sw - 1)
            buf[y * w + x] = src[sx, sy].toArgb()
        }
    }
    val edgeLeft = (w * (1f - RiffImmersive.backdropEdgeShare)).roundToInt().coerceIn(0, w - 1)
    var lumSum = 0f
    var lumCount = 0
    for (y in 0 until h step 3) {
        val row = y * w
        for (x in edgeLeft until w step 2) {
            val px = buf[row + x]
            val r = ((px shr 16) and 0xFF) / 255f
            val g = ((px shr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f
            lumSum += 0.2126f * r + 0.7152f * g + 0.0722f * b
            lumCount++
        }
    }
    val lightness = if (lumCount > 0) lightnessWeight(lumSum / lumCount) else 0f
    // Compute both dominant color and 6x6 toned deck mesh from the unblurred 96x96 pixel buffer before box-blur mutates it.
    val dominantColor = Color(dominantArtworkRgb(buf) or OPAQUE_ARGB_MASK)
    val rawDeck = deckMesh(meshColors(buf, w, h))
    val tonedDeck = IntArray(rawDeck.size) { index -> deckTone(rawDeck[index]) }
    val blurred = boxBlurOpaqueBuffer(buf, w, h, radius)
    return PreparedPlayerBackdrop(blurred, lightness, dominantColor, tonedDeck)
}

@Composable
internal fun rememberBlurredPlayerArtwork(image: ImageBitmap?): ImageBitmap? =
    rememberPreparedPlayerBackdrop(image)?.blurred

internal fun preblurArtworkBitmap(image: ImageBitmap, side: Int = 128, radius: Int = 11): ImageBitmap {
    val w = side.coerceAtLeast(16)
    val h = side.coerceAtLeast(16)
    val src = image.toPixelMap()
    val sw = src.width.coerceAtLeast(1)
    val sh = src.height.coerceAtLeast(1)
    val buf = IntArray(w * h)
    for (y in 0 until h) {
        val sy = ((y + 0.5f) * sh / h).toInt().coerceIn(0, sh - 1)
        for (x in 0 until w) {
            val sx = ((x + 0.5f) * sw / w).toInt().coerceIn(0, sw - 1)
            buf[y * w + x] = src[sx, sy].toArgb()
        }
    }
    return boxBlurOpaqueBuffer(buf, w, h, radius)
}

private fun boxBlurOpaqueBuffer(buf: IntArray, w: Int, h: Int, radius: Int): ImageBitmap {
    val tmp = IntArray(w * h)
    val r = radius.coerceIn(1, minOf(w, h) / 3)
    val div = r * 2 + 1
    repeat(3) {
        // Horizontal pass
        for (y in 0 until h) {
            val row = y * w
            var sr = 0; var sg = 0; var sb = 0
            for (k in -r..r) {
                val px = buf[row + k.coerceIn(0, w - 1)]
                sr += (px shr 16) and 0xFF; sg += (px shr 8) and 0xFF; sb += px and 0xFF
            }
            for (x in 0 until w) {
                tmp[row + x] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val outPx = buf[row + (x - r).coerceIn(0, w - 1)]
                val inPx = buf[row + (x + r + 1).coerceIn(0, w - 1)]
                sr += ((inPx shr 16) and 0xFF) - ((outPx shr 16) and 0xFF)
                sg += ((inPx shr 8) and 0xFF) - ((outPx shr 8) and 0xFF)
                sb += (inPx and 0xFF) - (outPx and 0xFF)
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            var sr = 0; var sg = 0; var sb = 0
            for (k in -r..r) {
                val px = tmp[k.coerceIn(0, h - 1) * w + x]
                sr += (px shr 16) and 0xFF; sg += (px shr 8) and 0xFF; sb += px and 0xFF
            }
            for (y in 0 until h) {
                buf[y * w + x] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val outPx = tmp[(y - r).coerceIn(0, h - 1) * w + x]
                val inPx = tmp[(y + r + 1).coerceIn(0, h - 1) * w + x]
                sr += ((inPx shr 16) and 0xFF) - ((outPx shr 16) and 0xFF)
                sg += ((inPx shr 8) and 0xFF) - ((outPx shr 8) and 0xFF)
                sb += (inPx and 0xFF) - (outPx and 0xFF)
            }
        }
    }
    return opaqueArtworkBitmap(buf, w, h)
}

/**
 * Single-pass zero-FBO backdrop draw: paints the solid tone, pre-blurred cover + mirrored continuation, and darkening
 * scrim directly onto the main framebuffer using [alphaProvider] without allocating a full-window offscreen layer.
 */
internal fun Modifier.playerUnifiedBackdrop(
    tone: State<Color>,
    image: ImageBitmap?,
    opacity: State<Float>,
    splitPx: Float?,
    light: Float,
    alphaProvider: () -> Float,
    living: LivingBackdropState? = null,
): Modifier = drawWithCache {
    val width = size.width.roundToInt()
    val height = size.height.roundToInt()
    if (width <= 0 || height <= 0) return@drawWithCache onDrawBehind {}
    val split = splitPx?.roundToInt()?.takeIf { it in 1 until width }
    val coverWidth = split ?: width
    val crop = image?.artworkCrop(coverWidth.toFloat() / height)
    val stripWidth = crop?.let { (it.width * RiffImmersive.backdropEdgeShare).roundToInt().coerceIn(1, it.width) } ?: 0
    val darkness = scrimDarkening(light)
    val span = scrimSpan(light)
    val stops = scrimStops(darkness)
    val scrim = if (splitPx != null && splitPx < size.width) {
        Brush.horizontalGradient(*stops, startX = splitPx * (1f - RiffImmersive.sideFade),
            endX = splitPx + (size.width - splitPx) * span)
    } else {
        Brush.verticalGradient(*stops, endY = size.height * span)
    }
    onDrawBehind {
        val c = alphaProvider().coerceIn(0f, 1f)
        if (c <= 0.001f) return@onDrawBehind
        drawRect(tone.value, alpha = c)
        val artAlpha = (c * opacity.value).coerceIn(0f, 1f)
        if (image != null && crop != null && artAlpha > 0.001f) {
            drawImage(image, srcOffset = crop.topLeft, srcSize = crop.size,
                dstSize = IntSize(coverWidth, height), alpha = artAlpha, filterQuality = FilterQuality.Low)
            if (split != null) {
                val rightWidth = width - split
                scale(scaleX = -1f, scaleY = 1f, pivot = Offset(split + rightWidth / 2f, 0f)) {
                    drawImage(image, srcOffset = IntOffset(crop.right - stripWidth, crop.top),
                        srcSize = IntSize(stripWidth, crop.height), dstOffset = IntOffset(split, 0),
                        dstSize = IntSize(rightWidth, height), alpha = artAlpha, filterQuality = FilterQuality.Low)
                }
            }
        }
        if (artAlpha > 0.001f) {
            // T5.1: the living wash sits over the static blur and under the legibility scrim, one draw pass per frame.
            living?.let { drawLivingBackdrop(it, artAlpha) }
            drawRect(scrim, alpha = artAlpha)
        }
    }
}

/**
 * T5.2: the animated cover's decoded frame over the hero artwork, centre-cropped to the slot. The frame state and its
 * alpha are read in draw phase only, so a 30 fps cover never recomposes the player.
 */
internal fun Modifier.animatedCoverFrame(frame: State<ImageBitmap?>, alpha: State<Float>): Modifier = drawWithCache {
    val width = size.width.roundToInt().coerceAtLeast(1)
    val height = size.height.roundToInt().coerceAtLeast(1)
    onDrawBehind {
        val image = frame.value ?: return@onDrawBehind
        val a = alpha.value
        if (a <= 0.001f) return@onDrawBehind
        val srcRatio = image.width.toFloat() / image.height.toFloat().coerceAtLeast(1f)
        val dstRatio = width.toFloat() / height.toFloat()
        val cropWidth: Int
        val cropHeight: Int
        if (srcRatio > dstRatio) {
            cropHeight = image.height
            cropWidth = (image.height * dstRatio).roundToInt().coerceIn(1, image.width)
        } else {
            cropWidth = image.width
            cropHeight = (image.width / dstRatio).roundToInt().coerceIn(1, image.height)
        }
        val srcX = (image.width - cropWidth) / 2
        val srcY = (image.height - cropHeight) / 2
        drawImage(image, srcOffset = IntOffset(srcX, srcY), srcSize = IntSize(cropWidth, cropHeight),
            dstSize = IntSize(width, height), alpha = a, filterQuality = FilterQuality.Low)
    }
}

/**
 * Zero-FBO SkSL right-edge feather shader for the Full Player cover. Draws directly to the main framebuffer without
 * allocating a full-height `CompositingStrategy.Offscreen` render target or switching to `BlendMode.DstOut` mid-flight
 * (which previously triggered 700 ms + 536 ms Direct3D12 pipeline compiles at `progress >= 0.60f` and `0.995f`).
 */
internal object PlayerCoverEdgeFadeShaderFactory {
    @Volatile private var attempted = false
    @Volatile private var compiled: RuntimeEffect? = null

    fun effect(): RuntimeEffect? {
        if (attempted) return compiled
        synchronized(this) {
            if (!attempted) {
                compiled = runCatching { RuntimeEffect.makeForShader(PLAYER_COVER_EDGE_FADE_SKSL) }.getOrNull()
                attempted = true
            }
            return compiled
        }
    }
}

private const val PLAYER_COVER_EDGE_FADE_SKSL = """
    uniform shader uImg;
    uniform float2 uSize;
    uniform float2 uScale;
    uniform float uCornerRadius;
    uniform float uFadeStart;
    uniform float uFadeWidth;
    uniform float uStrength;
    uniform float uAlpha;

    half4 main(float2 coord) {
        half4 c = uImg.eval(coord);
        float t = clamp((coord.x - uFadeStart) / uFadeWidth, 0.0, 1.0);
        float smooth = 1.0 - t * t * (3.0 - 2.0 * t);
        float mask = mix(1.0, smooth, uStrength);
        if (uCornerRadius > 0.05) {
            float dx = min(coord.x, uSize.x - coord.x) * uScale.x;
            float dy = min(coord.y, uSize.y - coord.y) * uScale.y;
            if (dx < uCornerRadius && dy < uCornerRadius) {
                float dist = length(float2(uCornerRadius - dx, uCornerRadius - dy)) - uCornerRadius;
                mask *= clamp(0.5 - dist, 0.0, 1.0);
            }
        }
        return c * half(uAlpha * mask);
    }
"""

private class PlayerCoverEdgeFadeRenderer(effect: RuntimeEffect) {
    private val builder = RuntimeShaderBuilder(effect)
    private val paint = org.jetbrains.skia.Paint().apply { isAntiAlias = false }
    private var cachedStaticImage: ImageBitmap? = null
    private var cachedStaticWidth = -1f
    private var cachedStaticHeight = -1f
    private var cachedStaticShader: org.jetbrains.skia.Shader? = null

    private fun obtainImageShader(image: ImageBitmap, width: Float, height: Float, cacheable: Boolean): org.jetbrains.skia.Shader? {
        val skiaBitmap = image.asSkiaBitmap()
        if (skiaBitmap.isClosed) return null
        if (cacheable) {
            val existing = cachedStaticShader
            if (existing != null && !existing.isClosed && cachedStaticImage === image &&
                cachedStaticWidth == width && cachedStaticHeight == height
            ) {
                return existing
            }
        }
        val iw = skiaBitmap.width.toFloat().coerceAtLeast(1f)
        val ih = skiaBitmap.height.toFloat().coerceAtLeast(1f)
        val scale = maxOf(width / iw, height / ih)
        val tx = (width - iw * scale) * 0.5f
        val ty = (height - ih * scale) * 0.5f
        val localMatrix = Matrix33(scale, 0f, tx, 0f, scale, ty, 0f, 0f, 1f)
        val created = skiaBitmap.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR, localMatrix)
        if (cacheable) {
            cachedStaticShader?.let { runCatching { if (!it.isClosed) it.close() } }
            cachedStaticImage = image
            cachedStaticWidth = width
            cachedStaticHeight = height
            cachedStaticShader = created
        }
        return created
    }

    fun drawImage(
        canvas: org.jetbrains.skia.Canvas,
        image: ImageBitmap,
        width: Float,
        height: Float,
        scaleX: Float,
        scaleY: Float,
        cornerRadiusPx: Float,
        fadeStart: Float,
        fadeWidth: Float,
        strength: Float,
        opacity: Float,
        cacheable: Boolean,
    ): Boolean = try {
        val imgShader = obtainImageShader(image, width, height, cacheable) ?: return false
        try {
            builder.child("uImg", imgShader)
            builder.uniform("uSize", width, height)
            builder.uniform("uScale", scaleX, scaleY)
            builder.uniform("uCornerRadius", cornerRadiusPx)
            builder.uniform("uFadeStart", fadeStart)
            builder.uniform("uFadeWidth", fadeWidth)
            builder.uniform("uStrength", strength)
            builder.uniform("uAlpha", opacity)
            val runtimeShader = builder.makeShader()
            try {
                paint.shader = runtimeShader
                canvas.drawRect(org.jetbrains.skia.Rect.makeXYWH(0f, 0f, width, height), paint)
                true
            } finally {
                paint.shader = null
                runtimeShader.close()
            }
        } finally {
            if (!cacheable) imgShader.close()
        }
    } catch (_: Throwable) {
        false
    }

    fun drawSolid(
        canvas: org.jetbrains.skia.Canvas,
        colorArgb: Int,
        width: Float,
        height: Float,
        scaleX: Float,
        scaleY: Float,
        cornerRadiusPx: Float,
        fadeStart: Float,
        fadeWidth: Float,
        strength: Float,
        opacity: Float,
    ): Boolean = try {
        val colorShader = org.jetbrains.skia.Shader.makeColor(colorArgb)
        try {
            builder.child("uImg", colorShader)
            builder.uniform("uSize", width, height)
            builder.uniform("uScale", scaleX, scaleY)
            builder.uniform("uCornerRadius", cornerRadiusPx)
            builder.uniform("uFadeStart", fadeStart)
            builder.uniform("uFadeWidth", fadeWidth)
            builder.uniform("uStrength", strength)
            builder.uniform("uAlpha", opacity)
            val runtimeShader = builder.makeShader()
            try {
                paint.shader = runtimeShader
                canvas.drawRect(org.jetbrains.skia.Rect.makeXYWH(0f, 0f, width, height), paint)
                true
            } finally {
                paint.shader = null
                runtimeShader.close()
            }
        } finally {
            colorShader.close()
        }
    } catch (_: Throwable) {
        false
    }
}

/**
 * Single-pass zero-FBO hero cover painter for the Full Player: paints the placeholder tone (when needed), static cover,
 * and animated cover directly onto the main framebuffer with exact cubic smoothstep right-edge feathering and circular
 * screen-space rounded corners during flight (eliminating `RenderNode` RRect clip PSO switches at settle/close).
 */
internal fun Modifier.playerCoverWithEdgeFade(
    artwork: ImageBitmap?,
    coverOpacity: State<Float>,
    placeholder: Color,
    animatedFrame: State<ImageBitmap?>,
    animatedAlpha: State<Float>,
    edgeFadeStrength: () -> Float,
    flightScaleX: () -> Float = { RiffOpacity.opaque },
    flightScaleY: () -> Float = { RiffOpacity.opaque },
    flightCornerRadiusPx: () -> Float = { 0f },
): Modifier = drawWithCache {
    val width = size.width
    val height = size.height
    if (width <= 0f || height <= 0f) return@drawWithCache onDrawBehind {}
    val fadeStart = width * (1f - RiffImmersive.sideFade)
    val fadeWidth = (width - fadeStart).coerceAtLeast(1f)
    val renderer = PlayerCoverEdgeFadeShaderFactory.effect()?.let { runCatching { PlayerCoverEdgeFadeRenderer(it) }.getOrNull() }
    val placeholderArgb = placeholder.toArgb()
    val widthInt = width.roundToInt().coerceAtLeast(1)
    val heightInt = height.roundToInt().coerceAtLeast(1)
    onDrawBehind {
        val strength = edgeFadeStrength().coerceIn(0f, 1f)
        val sx = flightScaleX().coerceAtLeast(0.01f)
        val sy = flightScaleY().coerceAtLeast(0.01f)
        val cornerPx = flightCornerRadiusPx().coerceAtLeast(0f)
        val animImg = animatedFrame.value
        val animAlpha = if (animImg != null) animatedAlpha.value.coerceIn(0f, 1f) else 0f
        val artAlpha = if (artwork != null) coverOpacity.value.coerceIn(0f, 1f) else 0f
        val showPlaceholder = (artwork == null || artAlpha < 0.999f) && animAlpha < 0.999f
        val showStatic = artwork != null && artAlpha > 0.001f && animAlpha < 0.999f
        val showAnimated = animImg != null && animAlpha > 0.001f

        if (renderer != null) {
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                if (showPlaceholder) {
                    val phAlpha = (1f - maxOf(artAlpha, animAlpha)).coerceAtLeast(if (artwork == null && !showAnimated) 1f else 0f)
                    if (phAlpha > 0.001f) {
                        renderer.drawSolid(native, placeholderArgb, width, height, sx, sy, cornerPx, fadeStart, fadeWidth, strength, phAlpha)
                    }
                }
                if (showStatic) {
                    val effectiveStaticAlpha = artAlpha * (1f - animAlpha)
                    if (effectiveStaticAlpha > 0.001f) {
                        renderer.drawImage(native, artwork!!, width, height, sx, sy, cornerPx, fadeStart, fadeWidth, strength, effectiveStaticAlpha, cacheable = true)
                    }
                }
                if (showAnimated) {
                    renderer.drawImage(native, animImg!!, width, height, sx, sy, cornerPx, fadeStart, fadeWidth, strength, animAlpha, cacheable = false)
                }
            }
            return@onDrawBehind
        }

        // Software/fallback path when SkSL RuntimeEffect is unavailable.
        if (showPlaceholder) drawRect(placeholder)
        if (showStatic) {
            val img = artwork!!
            val crop = img.artworkCrop(width / height)
            val staticOpacity = artAlpha * (1f - animAlpha)
            drawImage(
                img,
                srcOffset = crop.topLeft,
                srcSize = crop.size,
                dstSize = IntSize(widthInt, heightInt),
                alpha = staticOpacity,
                filterQuality = FilterQuality.Low,
            )
        }
        if (showAnimated) {
            val img = animImg!!
            val crop = img.artworkCrop(width / height)
            drawImage(
                img,
                srcOffset = crop.topLeft,
                srcSize = crop.size,
                dstSize = IntSize(widthInt, heightInt),
                alpha = animAlpha,
                filterQuality = FilterQuality.Low,
            )
        }
    }
}

/** Draw the pre-blurred cover crop and its reflected continuation so both sides inherit the same edge colors at 120fps. */
internal fun Modifier.playerArtworkBackdrop(image: ImageBitmap?, opacity: State<Float>, splitPx: Float?): Modifier {
    if (image == null) return this
    return drawWithCache {
        val width = size.width.roundToInt()
        val height = size.height.roundToInt()
        if (width <= 0 || height <= 0) return@drawWithCache onDrawBehind {}
        val split = splitPx?.roundToInt()?.takeIf { it in 1 until width }
        val coverWidth = split ?: width
        val crop = image.artworkCrop(coverWidth.toFloat() / height)
        val stripWidth = (crop.width * RiffImmersive.backdropEdgeShare).roundToInt().coerceIn(1, crop.width)
        onDrawBehind {
            val alpha = opacity.value
            drawImage(image, srcOffset = crop.topLeft, srcSize = crop.size,
                dstSize = IntSize(coverWidth, height), alpha = alpha, filterQuality = FilterQuality.High)
            if (split != null) {
                val rightWidth = width - split
                // Reflect the edge so the same pixels meet seamlessly at the split.
                scale(scaleX = -1f, scaleY = 1f, pivot = Offset(split + rightWidth / 2f, 0f)) {
                    drawImage(image, srcOffset = IntOffset(crop.right - stripWidth, crop.top),
                        srcSize = IntSize(stripWidth, crop.height), dstOffset = IntOffset(split, 0),
                        dstSize = IntSize(rightWidth, height), alpha = alpha, filterQuality = FilterQuality.High)
                }
            }
        }
    }
}

/**
 * Darken the cover under the controls without introducing a tinted strip at the split. Owner, 22 November 2026: the
 * ramp used to start at the split itself, so over a light cover a dark band rose within a few dozen pixels of the
 * cover's edge. It now starts where the cover's own edge fade starts ([RiffImmersive.sideFade] of the cover's width)
 * and eases in, so the cover dissolves into the darkening backdrop.
 */
internal fun Modifier.playerArtworkScrim(splitPx: Float?, opacity: State<Float>, light: Float = 0f): Modifier = drawWithCache {
    val darkness = scrimDarkening(light)
    val span = scrimSpan(light)
    val stops = scrimStops(darkness)
    val scrim = if (splitPx != null && splitPx < size.width) {
        Brush.horizontalGradient(*stops, startX = splitPx * (1f - RiffImmersive.sideFade),
            endX = splitPx + (size.width - splitPx) * span)
    } else {
        Brush.verticalGradient(*stops, endY = size.height * span)
    }
    onDrawBehind { drawRect(scrim, alpha = opacity.value) }
}

/** Black at [darkness], eased in along the ramp (smoothstep), so the ramp has no visible start or end. */
internal fun scrimStops(darkness: Float, steps: Int = 8): Array<Pair<Float, Color>> = Array(steps + 1) { index ->
    val t = index.toFloat() / steps
    t to Color.Black.copy(alpha = darkness * t * t * (3 - 2 * t))
}

internal fun scrimDarkening(light: Float) =
    RiffImmersive.backdropDarkening + (RiffImmersive.lightBackdropDarkening - RiffImmersive.backdropDarkening) * light.coerceIn(0f, 1f)
internal fun scrimSpan(light: Float) =
    RiffImmersive.backdropDarkenSpan + (RiffImmersive.lightBackdropDarkenSpan - RiffImmersive.backdropDarkenSpan) * light.coerceIn(0f, 1f)

/** 0 for a dark cover edge, 1 for a light one: the right quarter, which the backdrop mirrors under the controls. */
internal fun ImageBitmap.edgeLightness(): Float {
    if (width <= 0 || height <= 0) return 0f
    val left = (width * (1f - RiffImmersive.backdropEdgeShare)).roundToInt().coerceIn(0, width - 1)
    val pixels = toPixelMap(left, 0, width - left, height)
    val steps = 16
    var total = 0f
    var count = 0
    for (i in 0 until steps) for (j in 0 until steps) {
        val c = pixels[(i * pixels.width / steps).coerceAtMost(pixels.width - 1), (j * pixels.height / steps).coerceAtMost(pixels.height - 1)]
        total += 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
        count++
    }
    return lightnessWeight(total / count)
}
internal fun lightnessWeight(luminance: Float): Float =
    ((luminance - RiffImmersive.lightEdgeFrom) / (RiffImmersive.lightEdgeTo - RiffImmersive.lightEdgeFrom)).coerceIn(0f, 1f)
