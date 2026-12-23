package com.musicglass.personal.watch

import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.lifecycle.Lifecycle
import com.musicglass.personal.NativeSongVideo
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.mediaIdOf

/** Whether the video floats over other apps now: its picture is there then, and nowhere else in Watch. */
internal val LocalFloats = staticCompositionLocalOf { false }

/** The shape of the floating window. Android refuses anything narrower or wider than this. */
internal fun floatShape(ratio: Float): Rational = Rational((ratio.coerceIn(.42f, 2.38f) * 1000).toInt(), 1000)
/** A video floats when Riff is left while its picture plays. */
internal fun mayFloat(wanted: Boolean, picture: Boolean, playing: Boolean, mine: Boolean) = wanted && picture && playing && mine

/** Lets the video float over other apps once Riff is left. Returns whether it does now. */
@Composable internal fun floats(model: WatchModel): Boolean {
    val activity = LocalActivity.current as? ComponentActivity ?: return false; val playback = model.playback
    val can = remember(activity) { activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }; if (!can) return false
    var now by remember(activity) { mutableStateOf(activity.isInPictureInPictureMode) }
    val may by remember(model) { derivedStateOf { mayFloat(model.choices.on(WatchSwitch.Floats), PlaybackModes.watch, playback.state.watch && playback.state.wantsPlayback, model.video?.let { mediaIdOf(it.id) } == playback.state.mediaId) } }
    val ratio = playback.state.videoAspectRatio
    fun params(float: Boolean) = PictureInPictureParams.Builder().setAspectRatio(floatShape(ratio)).apply { if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(float).setSeamlessResizeEnabled(true) }.build()
    val leave by rememberUpdatedState { if (Build.VERSION.SDK_INT < 31 && may) try { activity.enterPictureInPictureMode(params(true)) } catch (_: RuntimeException) { /* The phone's owner turned it off for Riff. */ } }
    LaunchedEffect(activity, may, ratio) { try { activity.setPictureInPictureParams(params(may)) } catch (_: RuntimeException) { } }
    DisposableEffect(activity) {
        val left = Runnable { leave() }
        val changed = Consumer<PictureInPictureModeChangedInfo> { now = it.isInPictureInPictureMode
            // Closed rather than made large again: then it is over, as with any window that is closed.
            if (!it.isInPictureInPictureMode && !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) playback.pause() }
        activity.addOnUserLeaveHintListener(left); activity.addOnPictureInPictureModeChangedListener(changed)
        onDispose { activity.removeOnUserLeaveHintListener(left); activity.removeOnPictureInPictureModeChangedListener(changed); if (Build.VERSION.SDK_INT >= 31) try { activity.setPictureInPictureParams(PictureInPictureParams.Builder().setAutoEnterEnabled(false).build()) } catch (_: RuntimeException) { } }
    }
    return now
}
/** All there is in the floating window; its buttons are Android's. */
@Composable internal fun FloatingPicture(model: WatchModel) = Box(Modifier.fillMaxSize().background(Color.Black).testTag("watch_floats")) { NativeSongVideo(model.playback, Modifier.fillMaxSize(), words = model.choices.on(WatchSwitch.WordsFloat)) }
