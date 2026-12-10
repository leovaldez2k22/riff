package com.musicglass.desktop
import androidx.compose.ui.graphics.*
import java.util.concurrent.atomic.AtomicReference

/**
 * Upload opaque artwork pixels in one operation; independent of preview content.
 *
 * UI-15 (0.50.0): Skia still wants bytes, but it copies them into native memory during [org.jetbrains.skia.Bitmap.installPixels].
 * One scratch array is therefore lent, filled and returned instead of a fresh width * height * 4 array per decode (5.76 MB at
 * 1200 px, several times a second on a page of new covers). Opacity is checked once while the pixels are converted - a
 * non-opaque pixel still throws [IllegalArgumentException] - instead of one `require` per pixel.
 */
internal fun opaqueArtworkBitmap(values: IntArray, width: Int, height: Int): ImageBitmap {
    require(width > 0 && height > 0 && values.size == width * height)
    val rgba = artworkPixelScratch(values.size * 4)
    try {
        var i = 0
        while (i < values.size) {
            val color = values[i]
            if (color ushr 24 != 255) throw IllegalArgumentException("Artwork pixel $i is not opaque")
            val at = 4 * i
            rgba[at] = (color ushr 16).toByte()
            rgba[at + 1] = (color ushr 8).toByte()
            rgba[at + 2] = color.toByte()
            rgba[at + 3] = 255.toByte()
            i++
        }
        val info = org.jetbrains.skia.ImageInfo(width, height, org.jetbrains.skia.ColorType.RGBA_8888,
            org.jetbrains.skia.ColorAlphaType.OPAQUE)
        val bitmap = org.jetbrains.skia.Bitmap()
        check(bitmap.installPixels(info, rgba, width * 4))
        // Lag (10 December 2026): Compose turns the bitmap into a Skia image on every draw. A mutable bitmap is copied
        // each time, and the copy is a new texture for the GPU; an immutable one shares its pixels and its texture.
        // installPixels copied the scratch array, and nothing writes to a cover's pixels afterwards.
        bitmap.setImmutable()
        return bitmap.asComposeImageBitmap()
    } finally {
        returnArtworkPixelScratch(rgba)
    }
}

/**
 * The largest scratch array kept between decodes: 8 MB covers every square cover up to 1448 px (a YouTube cover is
 * 1200 px, 5.76 MB). Full-size (2048 px) decodes are rare and one-shot, so they borrow an array of their own instead of
 * making the pool hold 16 MB idle.
 */
private const val ARTWORK_PIXEL_SCRATCH_LIMIT = 8 * 1024 * 1024
private val EMPTY_SCRATCH = ByteArray(0)
private val artworkPixelScratch = AtomicReference(EMPTY_SCRATCH)

private fun artworkPixelScratch(bytes: Int): ByteArray {
    val pooled = artworkPixelScratch.getAndSet(EMPTY_SCRATCH)
    // Exactly this size: Skia's installPixels copies the array's whole length, so an oversized one would be copied too.
    return if (pooled.size == bytes) pooled else ByteArray(bytes)
}

private fun returnArtworkPixelScratch(bytes: ByteArray) {
    // Keep the size last used: a page decodes many covers at the same size, so the next one usually matches exactly.
    if (bytes.size <= ARTWORK_PIXEL_SCRATCH_LIMIT) artworkPixelScratch.set(bytes)
}

/**
 * Lag (10 December 2026): a decoded picture as an immutable [ImageBitmap], so Compose's per-draw Skia image shares its
 * pixels and GPU texture instead of copying them on every draw (see [opaqueArtworkBitmap]).
 */
internal fun org.jetbrains.skia.Image.toImmutableImageBitmap(): ImageBitmap =
    org.jetbrains.skia.Bitmap.makeFromImage(this).apply { setImmutable() }.asComposeImageBitmap()
