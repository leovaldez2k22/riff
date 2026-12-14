package com.musicglass.desktop

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.geometry.Rect

/**
 * Owner, 20 November (bug 13): Liked Music wears the phone's cover (app/src/main/res/drawable/liked_music_art.xml), a
 * pink thumbs-up on black, wherever the desktop shows the playlist. Cards and pages name it by this source.
 *
 * UI-19 (0.50.0): the cover is a vector, so one bitmap at the cap size serves every large surface; keeping one clamp-
 * sized bitmap per requested pixel count retained them all for the life of the process. Small requests (rows, cards)
 * are drawn at their own size and not retained at all. Callers on the UI thread use [likedMusicArtCached] first and
 * build the bitmap off the event thread (see TrackArtwork.kt).
 */
internal const val LIKED_MUSIC_ART = "riff:liked-music"
internal val LIKED_MUSIC_IDS = setOf("VLLM", "LM")
private const val LIKED_MUSIC_VIEWPORT = 320f
private const val LIKED_MUSIC_CAP = 512
private val LIKED_MUSIC_PINK = Color(0xFFFF6DB2)
private const val LIKED_MUSIC_THUMB =
    "M111,139L145,96Q157,79 164,95L166,127L200,127Q214,127 211,141L195,197Q192,207 180,207L128,207Q115,207 115,195" +
    "L115,145Q115,139 111,139ZM80,141Q80,135 87,135L101,135Q108,135 108,142L108,201Q108,207 101,207L87,207Q80,207 80,201Z"

private val likedMusicLock = Any()
private var likedMusicMaster: ImageBitmap? = null

/** Test seam: whether the last rasterization ran on the AWT event thread (it must not). */
internal var likedMusicRasterizedOnEdt: Boolean? = null
    private set

/** The phone's cover at [pixels], shared at the cap size; small sizes are drawn as asked and not retained. */
internal fun likedMusicArt(pixels: Int): ImageBitmap {
    val size = pixels.coerceIn(16, 1024)
    return if (size >= LIKED_MUSIC_CAP) likedMusicMasterBitmap() else renderLikedMusic(size)
}

/**
 * The already-built cover when it can answer [pixels] (a cap-sized bitmap scales up), or null when a surface's first
 * frame should show the placeholder while [likedMusicArt] runs off the event thread.
 */
internal fun likedMusicArtCached(pixels: Int): ImageBitmap? {
    if (pixels.coerceIn(16, 1024) < LIKED_MUSIC_CAP) return null
    return synchronized(likedMusicLock) { likedMusicMaster }
}

private fun likedMusicMasterBitmap(): ImageBitmap = synchronized(likedMusicLock) {
    likedMusicMaster ?: renderLikedMusic(LIKED_MUSIC_CAP).also { likedMusicMaster = it }
}

private fun renderLikedMusic(size: Int): ImageBitmap {
    likedMusicRasterizedOnEdt = javax.swing.SwingUtilities.isEventDispatchThread()
    return ImageBitmap(size, size).also { image ->
        val canvas = Canvas(image)
        canvas.drawRect(Rect(0f, 0f, size.toFloat(), size.toFloat()), Paint().apply { color = Color.Black })
        val scale = size / LIKED_MUSIC_VIEWPORT
        canvas.scale(scale, scale)
        canvas.drawPath(PathParser().parsePathString(LIKED_MUSIC_THUMB).toPath(), Paint().apply { color = LIKED_MUSIC_PINK; isAntiAlias = true })
        image.asSkiaBitmap().setImmutable()
    }
}

internal fun ProviderHomeCard.withLikedMusicArt() = if (browseId in LIKED_MUSIC_IDS) copy(artworkUrl = LIKED_MUSIC_ART) else this
