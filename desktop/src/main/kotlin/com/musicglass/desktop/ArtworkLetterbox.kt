package com.musicglass.desktop

import java.awt.image.BufferedImage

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
    val pixels = getRGB(0, 0, width, height, null, 0, width)
    val bounds = letterboxBounds(pixels, width, height) ?: return this
    return getSubimage(bounds.left, bounds.top, bounds.width, bounds.height)
}

private const val SQUARE_TOLERANCE = .05f
private const val BAR_LEVEL = 24
private const val BAR_SHARE = .97f
private const val MIN_BAR = .02f
private const val MIN_KEPT = .4f
