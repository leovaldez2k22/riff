package com.musicglass.desktop

import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** Blur the cover crop and its continuation together so both sides inherit the same edge colors. */
internal fun Modifier.playerArtworkBackdrop(image: ImageBitmap?, opacity: State<Float>, splitPx: Float?): Modifier {
    if (image == null) return this
    return blur(RiffImmersive.backgroundBlur).drawWithCache {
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
                dstSize = IntSize(coverWidth, height), alpha = alpha)
            if (split != null) {
                val rightWidth = width - split
                // Reflect the edge so the same pixels meet at the split before the blur is applied.
                scale(scaleX = -1f, scaleY = 1f, pivot = Offset(split + rightWidth / 2f, 0f)) {
                    drawImage(image, srcOffset = IntOffset(crop.right - stripWidth, crop.top),
                        srcSize = IntSize(stripWidth, crop.height), dstOffset = IntOffset(split, 0),
                        dstSize = IntSize(rightWidth, height), alpha = alpha)
                }
            }
        }
    }
}

/** Darken the cover under the controls without introducing a tinted strip at the split. */
internal fun Modifier.playerArtworkScrim(splitPx: Float?, opacity: State<Float>, light: Float = 0f): Modifier = drawWithCache {
    val dark = Color.Black.copy(alpha = scrimDarkening(light))
    val span = scrimSpan(light)
    val scrim = if (splitPx != null && splitPx < size.width) {
        Brush.horizontalGradient(listOf(Color.Transparent, dark), startX = splitPx,
            endX = splitPx + (size.width - splitPx) * span)
    } else {
        Brush.verticalGradient(listOf(Color.Transparent, dark), endY = size.height * span)
    }
    onDrawBehind { drawRect(scrim, alpha = opacity.value) }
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
