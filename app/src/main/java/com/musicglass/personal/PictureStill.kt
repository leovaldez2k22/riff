package com.musicglass.personal

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * What a video showed as it went from one surface to another, as between its page and full screen: it stands there until the
 * new surface has a picture of its own, where there was black before (owner, 25 December 2026).
 */
internal object PictureStill {
    /** [scale] is how far the picture was pulled larger. */
    class Kept(val of: String, val picture: ImageBitmap, val scale: Float)
    var now by mutableStateOf<Kept?>(null); private set
    /** Rises whenever a surface was given its first picture. */
    var came by mutableIntStateOf(0); private set
    /** The surface that shows the picture is new and has had none yet: what lies behind it would be seen, which is black. */
    var bare by mutableStateOf(false); private set
    private var shown: View? = null; private var turn = 0
    /** Whether a picture moves on a view that stays drawn while another surface is made ready, so that nothing has to stand still for it. */
    val moves: Boolean get() = !bare && shown.let { it is TextureView && it.isAvailable }
    private val main by lazy { Handler(Looper.getMainLooper()) }

    fun shows(view: View) { shown = view; bare = true }
    fun gone(view: View) { if (shown === view) { shown = null; bare = false } }
    fun forget() { turn++; now = null; bare = false }
    /** The new surface was given its first picture; the screen shows it a moment later. */
    fun renewed() { came++; if (now == null && !bare) return; val at = turn; val on = shown; main.postDelayed({ if (shown === on) bare = false; if (turn == at) now = null }, REACHES_SCREEN_MS) }

    /** Keeps what the video [of] shows now, then does [go]: at once, or after the few milliseconds a surface of its own takes to be read. */
    fun keep(of: String, go: () -> Unit) {
        val view = shown; val mine = ++turn; var went = false
        fun on(picture: Bitmap?) { if (went) return; went = true; if (picture != null && turn == mine) now = Kept(of, picture.asImageBitmap(), view?.scaleX ?: 1f)
            // A surface of its own is gone from the screen the moment it is let go, before anything is drawn in its place: the still has to lie over it by then.
            if (picture != null && view is SurfaceView) Choreographer.getInstance().run { postFrameCallback { postFrameCallback { go() } } } else go() }
        when {
            // A surface that has had no picture gives a black one, which would then stand over everything.
            bare -> on(null)
            view is TextureView && view.isAvailable && view.width > 0 -> on(try { view.bitmap } catch (_: RuntimeException) { null })
            view is SurfaceView && view.width > 0 && view.height > 0 && view.holder.surface?.isValid == true -> try {
                val into = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); main.postDelayed({ on(null) }, WAITS_MS)
                PixelCopy.request(view, into, { result -> on(into.takeIf { result == PixelCopy.SUCCESS }) }, main)
            } catch (_: RuntimeException) { on(null) }
            else -> on(null)
        }
    }

    /** The picture that is shown now, in the video's own [width] and [height] where they are known; null where there is none. */
    fun take(width: Int?, height: Int?, done: (Bitmap?) -> Unit) { val view = shown; if (bare || view == null || view.width <= 0 || view.height <= 0) return done(null)
        try { val into = Bitmap.createBitmap(width ?: view.width, height ?: view.height, Bitmap.Config.ARGB_8888)
            when { view is TextureView && view.isAvailable -> done(view.getBitmap(into))
                view is SurfaceView && view.holder.surface?.isValid == true -> PixelCopy.request(view, into, { result -> done(into.takeIf { result == PixelCopy.SUCCESS }) }, main)
                else -> done(null) }
        } catch (_: RuntimeException) { done(null) } catch (_: OutOfMemoryError) { done(null) } }
}
private const val REACHES_SCREEN_MS = 48L
/** Nothing waits longer than this for the picture. */
private const val WAITS_MS = 120L
/** So long a video plays on under its still at the most, should nobody say that it is there again. */
private const val STAYS_MS = 1_200L

/**
 * Whether there is nothing to be seen of the picture yet, neither its own nor a still of the moment, so that something else has
 * to stand there. Never for longer than a moment once it plays, should nobody say that the picture came.
 */
@Composable internal fun pictureBare(playback: PlaybackGateway): Boolean {
    val bare = PictureStill.bare && PictureStill.now == null
    LaunchedEffect(playback, bare) { if (bare) { snapshotFlow { playback.state.playing }.first { it }; delay(STAYS_MS); PictureStill.forget() } }
    return bare
}

/** The still of what [playback] holds, over the surface that takes its place. */
@Composable internal fun StillOver(playback: PlaybackGateway, modifier: Modifier) {
    val still = PictureStill.now?.takeIf { it.of == playback.state.mediaId } ?: return; val playing = playback.state.playing
    LaunchedEffect(still, playing) { if (playing) { delay(STAYS_MS); PictureStill.forget() } }
    Image(still.picture, null, modifier.testTag("picture_still"), contentScale = ContentScale.FillBounds)
}
