package com.musicglass.personal

import androidx.compose.ui.graphics.graphicsLayer
import android.view.SurfaceView
import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.flow.first

/**
 * [zoom]: the full-screen pinch zoom. The surface keeps its fit size and takes the zoom (or song play/pause [scale]) as
 * its own view scale and translation (a SurfaceView does not follow a Compose graphicsLayer), so scaling never resizes
 * the video's buffers.
 *
 * [blends]: the picture is drawn into the window like everything else, so glass can bend it and it fades with its page.
 * A surface of its own costs less power and shows more colours, so this is only for where glass lies over the picture.
 */
@Composable internal fun NativeSongVideo(
    playback: PlaybackGateway,
    modifier: Modifier,
    fill: Boolean = false,
    zoom: VideoZoom? = null,
    scale: Float = 1f,
    words: Boolean = true,
    blends: Boolean = false,
    /** Behind a picture that leaves room; without one what lies there shows. */
    ground: Color = Color.Black,
) {
    val context = LocalContext.current
    val frosted = LocalFrostedBackdrop.current
    val texture = remember(context, blends) { if (blends) android.view.TextureView(context).apply { isOpaque = false; tag = SONG_PICTURE } else null }
    val surface = remember(context) {
        SurfaceView(context).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
    }
    DisposableEffect(frosted, blends) {
        val hides = frosted?.takeIf { !blends }
        hides?.let { it.surfaceViews++ }
        onDispose { hides?.let { it.surfaceViews-- } }
    }
    DisposableEffect(playback, surface, texture) {
        if (texture != null) playback.attachVideo(texture) else playback.attachVideo(surface)
        val view = texture ?: surface; PictureStill.shows(view)
        onDispose { PictureStill.gone(view); if (texture != null) playback.detachVideo(texture) else playback.detachVideo(surface) }
    }
    if (zoom != null) LaunchedEffect(zoom, surface) {
        snapshotFlow { zoom.scale to zoom.shownOffset }.collect { (zoomScale, offset) ->
            surface.scaleX = zoomScale; surface.scaleY = zoomScale
            surface.translationX = offset.x; surface.translationY = offset.y
        }
    }
    // A zoomed picture overflows its box on purpose; the screen's edge is what cuts it.
    BoxWithConstraints(modifier.background(ground).then(if (zoom == null) Modifier.clipToBounds() else Modifier), contentAlignment = Alignment.Center) {
        val ratio = playback.state.videoAspectRatio.coerceIn(.3f, 4f)
        val width = if (fill) maxOf(maxWidth, maxHeight * ratio) else minOf(maxWidth, maxHeight * ratio)
        if (zoom != null) {
            val density = LocalDensity.current
            SideEffect { with(density) { zoom.picture = Size(width.toPx(), (width / ratio).toPx()) } }
        }
        AndroidView(
            factory = { texture ?: surface },
            modifier = Modifier.requiredSize(width, width / ratio),
            update = { view: android.view.View ->
                if (zoom == null) {
                    view.scaleX = scale
                    view.scaleY = scale
                }
            },
        )
        StillOver(playback, Modifier.requiredSize(width, width / ratio).graphicsLayer { if (zoom != null) { scaleX = zoom.scale; scaleY = zoom.scale; translationX = zoom.shownOffset.x; translationY = zoom.shownOffset.y } })
        if (words) WordsLine()
    }
}

/** Marks the view that shows the playing picture, among others of its kind. */
internal const val SONG_PICTURE = "song_picture"

/**
 * Whether the moving picture of [id] is there to be seen. Until then its still lies over the black of an empty surface. The
 * first picture mostly comes a moment before the sound begins; it is shown then.
 */
@Composable internal fun pictureCame(playback: PlaybackGateway, id: String, moves: Boolean): Boolean {
    var came by remember(id, moves) { mutableStateOf(false) }
    if (moves && !came) LaunchedEffect(id) { val before = PictureStill.came; snapshotFlow { playback.state.playing || PictureStill.came != before }.first { it }; came = true }
    return moves && came
}
