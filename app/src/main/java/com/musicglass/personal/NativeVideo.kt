package com.musicglass.personal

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
import kotlinx.coroutines.flow.first

@Composable internal fun NativeSongVideo(playback:PlaybackGateway,modifier:Modifier,fill:Boolean=false) {
    val context=LocalContext.current
    val frosted=LocalFrostedBackdrop.current
    val surface=remember(context) {SurfaceView(context).apply {
        layoutParams=android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT,android.view.ViewGroup.LayoutParams.MATCH_PARENT)
    }}
    DisposableEffect(frosted) {
        frosted?.let {it.surfaceViews++}
        onDispose {frosted?.let {it.surfaceViews--}}
    }
    DisposableEffect(playback,surface) {
        playback.attachVideo(surface)
        onDispose {playback.detachVideo(surface)}
    }
    BoxWithConstraints(modifier.background(Color.Black).clipToBounds(),contentAlignment=Alignment.Center) {
        val ratio=playback.state.videoAspectRatio.coerceIn(.3f,4f)
        val width=if (fill) maxOf(maxWidth,maxHeight*ratio) else minOf(maxWidth,maxHeight*ratio)
        AndroidView(factory={surface},modifier=Modifier.requiredSize(width,width/ratio))
    }
}

/** Whether the moving picture of [id] is there to be seen. Until then its still lies over the black of an empty surface. */
@Composable internal fun pictureCame(playback: PlaybackGateway, id: String, moves: Boolean): Boolean {
    var came by remember(id, moves) { mutableStateOf(false) }
    if (moves && !came) LaunchedEffect(id) { snapshotFlow { playback.state.playing }.first { it }; came = true }
    return moves && came
}
