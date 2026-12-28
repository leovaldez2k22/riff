package com.musicglass.personal.watch

import android.os.SystemClock
import android.view.MotionEvent
import android.view.Surface
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.video.spherical.SphericalGLSurfaceView
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.RoundPictures

/** Passes a finger that belongs to the player on to the picture, which turns under it. */
@Stable internal class RoundLook { internal var view: android.view.View? = null; private var down = 0L
    private fun tell(what: Int, at: Offset) { val view = view ?: return; val now = SystemClock.uptimeMillis(); if (what == MotionEvent.ACTION_DOWN) down = now; MotionEvent.obtain(down, now, what, at.x, at.y, 0).let { view.dispatchTouchEvent(it); it.recycle() } }
    fun moves(from: Offset, by: Offset) { if (down == 0L) tell(MotionEvent.ACTION_DOWN, from); tell(MotionEvent.ACTION_MOVE, from + by); last = from + by }
    private var last = Offset.Zero
    fun ends() { if (down != 0L) tell(MotionEvent.ACTION_UP, last); down = 0L } }

/** A video that was filmed all around, seen from its middle: it turns with the phone and under a finger. */
@OptIn(UnstableApi::class)
@Composable internal fun RoundPicture(playback: PlaybackGateway, look: RoundLook, modifier: Modifier) { val context = LocalContext.current
    val view = remember(context) { SphericalGLSurfaceView(context).apply { setUseSensorRotation(true) } }
    DisposableEffect(view, playback) {
        val told = object : SphericalGLSurfaceView.VideoSurfaceListener { override fun onVideoSurfaceCreated(surface: Surface) = playback.attachVideo(surface); override fun onVideoSurfaceDestroyed(surface: Surface) = playback.attachVideo(null as Surface?) }
        RoundPictures.seen = view.videoFrameMetadataListener; view.addVideoSurfaceListener(told); view.onResume(); look.view = view
        onDispose { look.view = null; view.removeVideoSurfaceListener(told); view.onPause(); if (RoundPictures.seen === view.videoFrameMetadataListener) RoundPictures.seen = null; playback.attachVideo(null as Surface?) } }
    AndroidView({ view }, modifier.testTag("watch_round_picture")) }
