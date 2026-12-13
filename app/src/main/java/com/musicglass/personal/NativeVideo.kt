package com.musicglass.personal

import android.graphics.Outline
import android.view.SurfaceView
import android.view.View
import android.view.ViewOutlineProvider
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
import kotlin.math.abs

/**
 * [zoom]: the full-screen pinch zoom. The surface keeps its fit size and takes the zoom (or song pause [scale]) as its
 * own view scale and translation (a SurfaceView does not follow a Compose graphicsLayer), so scaling never resizes the
 * video's buffers.
 */
@Composable internal fun NativeSongVideo(
    playback: PlaybackGateway,
    modifier: Modifier,
    fill: Boolean = false,
    zoom: VideoZoom? = null,
    scale: Float = 1f,
    cornerRadiusPx: Float = 0f,
) {
    val context = LocalContext.current
    val frosted = LocalFrostedBackdrop.current
    val corner = remember { floatArrayOf(0f) }
    val surface = remember(context) {
        SurfaceView(context).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            )
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, corner[0])
                }
            }
        }
    }
    DisposableEffect(frosted) {
        frosted?.let { it.surfaceViews++ }
        onDispose { frosted?.let { it.surfaceViews-- } }
    }
    DisposableEffect(playback, surface) {
        playback.attachVideo(surface)
        onDispose { playback.detachVideo(surface) }
    }
    if (zoom != null) LaunchedEffect(zoom, surface) {
        snapshotFlow { zoom.scale to zoom.shownOffset }.collect { (zoomScale, offset) ->
            surface.scaleX = zoomScale; surface.scaleY = zoomScale
            surface.translationX = offset.x; surface.translationY = offset.y
        }
    }
    // A zoomed picture overflows its box on purpose; the screen's edge is what cuts it.
    BoxWithConstraints(modifier.background(Color.Black).then(if (zoom == null) Modifier.clipToBounds() else Modifier), contentAlignment = Alignment.Center) {
        val ratio = playback.state.videoAspectRatio.coerceIn(.3f, 4f)
        val width = if (fill) maxOf(maxWidth, maxHeight * ratio) else minOf(maxWidth, maxHeight * ratio)
        if (zoom != null) {
            val density = LocalDensity.current
            SideEffect { with(density) { zoom.picture = Size(width.toPx(), (width / ratio).toPx()) } }
        }
        AndroidView(
            factory = { surface },
            modifier = Modifier.requiredSize(width, width / ratio),
            update = { view ->
                if (zoom == null) {
                    view.scaleX = scale
                    view.scaleY = scale
                    val radius = cornerRadiusPx.coerceAtLeast(0f)
                    val shouldClip = radius > .5f
                    if (abs(corner[0] - radius) > .5f || view.clipToOutline != shouldClip) {
                        corner[0] = if (shouldClip) radius else 0f
                        view.clipToOutline = shouldClip
                        view.invalidateOutline()
                    }
                }
            },
        )
    }
}

/** Whether the moving picture of [id] is there to be seen. Until then its still lies over the black of an empty surface. */
@Composable internal fun pictureCame(playback: PlaybackGateway, id: String, moves: Boolean): Boolean {
    var came by remember(id, moves) { mutableStateOf(false) }
    if (moves && !came) LaunchedEffect(id) { snapshotFlow { playback.state.playing }.first { it }; came = true }
    return moves && came
}
