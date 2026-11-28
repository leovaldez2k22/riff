package com.musicglass.desktop

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.geometry.Rect
import java.util.concurrent.ConcurrentHashMap

/**
 * Owner, 20 November (bug 13): Liked Music wears the phone's cover (app/src/main/res/drawable/liked_music_art.xml), a
 * pink thumbs-up on black, wherever the desktop shows the playlist. Cards and pages name it by this source.
 */
internal const val LIKED_MUSIC_ART = "riff:liked-music"
internal val LIKED_MUSIC_IDS = setOf("VLLM", "LM")
private const val LIKED_MUSIC_VIEWPORT = 320f
private val LIKED_MUSIC_PINK = Color(0xFFFF6DB2)
private const val LIKED_MUSIC_THUMB =
    "M111,139L145,96Q157,79 164,95L166,127L200,127Q214,127 211,141L195,197Q192,207 180,207L128,207Q115,207 115,195" +
    "L115,145Q115,139 111,139ZM80,141Q80,135 87,135L101,135Q108,135 108,142L108,201Q108,207 101,207L87,207Q80,207 80,201Z"
private val likedMusicBitmaps = ConcurrentHashMap<Int, ImageBitmap>()

internal fun likedMusicArt(pixels: Int): ImageBitmap = likedMusicBitmaps.getOrPut(pixels.coerceIn(16, 1024)) {
    val size = pixels.coerceIn(16, 1024)
    ImageBitmap(size, size).also { image ->
        val canvas = Canvas(image)
        canvas.drawRect(Rect(0f, 0f, size.toFloat(), size.toFloat()), Paint().apply { color = Color.Black })
        val scale = size / LIKED_MUSIC_VIEWPORT
        canvas.scale(scale, scale)
        canvas.drawPath(PathParser().parsePathString(LIKED_MUSIC_THUMB).toPath(), Paint().apply { color = LIKED_MUSIC_PINK; isAntiAlias = true })
    }
}

internal fun ProviderHomeCard.withLikedMusicArt() = if (browseId in LIKED_MUSIC_IDS) copy(artworkUrl = LIKED_MUSIC_ART) else this
