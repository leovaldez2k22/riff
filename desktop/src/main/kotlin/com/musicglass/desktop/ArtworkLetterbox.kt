package com.musicglass.desktop

import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt

/** Left, top, right (exclusive) and bottom (exclusive) of the picture inside its black bars. */
internal data class PictureBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

/**
 * Owner, 20 November: a YouTube video's thumbnail (hqdefault, 4:3) carries black bars above and below the 16:9 frame,
 * and the player showed them as part of the cover. Rows and columns that are almost entirely near-black are trimmed
 * from the edges. Only pictures that are not square are touched: album covers are square, and a dark border on one is
 * part of its design. Null when there is nothing to trim or what would be left is too small to be the picture.
 */
internal fun letterboxBounds(pixels: IntArray, width: Int, height: Int): PictureBounds? {
    if (width < 16 || height < 16 || pixels.size < width * height) return null
    if (kotlin.math.abs(width.toFloat() / height - 1f) <= SQUARE_TOLERANCE) return null
    fun dark(argb: Int): Boolean = maxOf((argb shr 16) and 0xff, (argb shr 8) and 0xff, argb and 0xff) <= BAR_LEVEL
    fun rowDark(y: Int, from: Int, to: Int): Boolean {
        var count = 0; var total = 0
        for (x in from until to) { total++; if (dark(pixels[y * width + x])) count++ }
        return total > 0 && count >= total * BAR_SHARE
    }
    fun columnDark(x: Int, from: Int, to: Int): Boolean {
        var count = 0; var total = 0
        for (y in from until to) { total++; if (dark(pixels[y * width + x])) count++ }
        return total > 0 && count >= total * BAR_SHARE
    }
    var top = 0; var bottom = height
    while (top < bottom && rowDark(top, 0, width)) top++
    while (bottom > top && rowDark(bottom - 1, 0, width)) bottom--
    var left = 0; var right = width
    while (left < right && columnDark(left, top, bottom)) left++
    while (right > left && columnDark(right - 1, top, bottom)) right--
    // Real letterbox (top/bottom) and pillarbox (left/right) bars are symmetric; clamping to the matching opposite edge
    // prevents a 16:9 thumbnail with one dark side from shifting off-center when cropped to a square.
    val verticalBar = minOf(top, height - bottom).let { if (it < height * MIN_BAR) 0 else it }
    val horizontalBar = minOf(left, width - right).let { if (it < width * MIN_BAR) 0 else it }
    val bounds = PictureBounds(horizontalBar, verticalBar, width - horizontalBar, height - verticalBar)
    if (bounds == PictureBounds(0, 0, width, height)) return null
    if (bounds.width < width * MIN_KEPT || bounds.height < height * MIN_KEPT) return null
    return bounds
}

internal fun BufferedImage.withoutLetterbox(): BufferedImage {
    val bounds = letterboxBounds(opaquePixels(), width, height) ?: return this
    return getSubimage(bounds.left, bounds.top, bounds.width, bounds.height)
}

/** Opaque ARGB pixels of a cover with its black bars trimmed, as one row-major array. */
internal class ArtworkPixels(val pixels: IntArray, val width: Int, val height: Int)

internal fun BufferedImage.withoutLetterboxPixels(): ArtworkPixels {
    val all = opaquePixels()
    val bounds = letterboxBounds(all, width, height) ?: return ArtworkPixels(all, width, height)
    val trimmed = IntArray(bounds.width * bounds.height)
    for (y in 0 until bounds.height) System.arraycopy(all, (bounds.top + y) * width + bounds.left, trimmed, y * bounds.width, bounds.width)
    return ArtworkPixels(trimmed, bounds.width, bounds.height)
}

/**
 * Profile (11 December 2026): `getRGB` on a decoded JPEG (3-byte BGR) converts every pixel through the colour model and
 * allocates for each one; letterbox checks and cover decodes spent about 31 % of the CPU after start-up there, and drove
 * most of its garbage collections. The picture is instead copied once into an INT_RGB image (Java2D's native blit) and
 * that image's own array is read. With [owned], an image that is already a whole INT_RGB raster which the caller made
 * and will not use again is read in place instead of copied.
 */
internal fun BufferedImage.opaquePixels(owned: Boolean = false): IntArray {
    val direct = type == BufferedImage.TYPE_INT_RGB && raster.parent == null &&
        (raster.dataBuffer as? DataBufferInt)?.let { it.numBanks == 1 && it.offset == 0 && it.data.size == width * height } == true
    val values = if (direct) (raster.dataBuffer as DataBufferInt).data.let { if (owned) it else it.copyOf() }
    else {
        val copy = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val graphics = copy.createGraphics()
        try { graphics.drawImage(this, 0, 0, null) } finally { graphics.dispose() }
        (copy.raster.dataBuffer as DataBufferInt).data
    }
    for (i in values.indices) values[i] = values[i] or OPAQUE
    return values
}

private const val OPAQUE = 0xff000000.toInt()

private const val SQUARE_TOLERANCE = .05f
private const val BAR_LEVEL = 24
private const val BAR_SHARE = .97f
private const val MIN_BAR = .02f
private const val MIN_KEPT = .4f
