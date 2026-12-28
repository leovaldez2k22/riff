package com.musicglass.personal.watch

import com.musicglass.personal.PictureStill
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.debounce
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import com.musicglass.personal.R
import androidx.core.content.ContextCompat
import android.graphics.drawable.Icon
import android.content.IntentFilter
import android.content.Intent
import android.content.Context
import android.content.BroadcastReceiver
import android.app.RemoteAction
import android.app.PendingIntent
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
/** How long the picture has to rest before Android is told where it is. */
private const val RESTS_MS = 90L
/**
 * The part of the screen the floating window grows out of: the [picture], in the window's own shape. Android takes it only
 * when it has just that shape and is larger than the window. Without one it lays a plain colour over the way there, which
 * was the white the owner saw for two seconds; around the shrunk video it therefore takes in some of the page.
 */
internal fun floatFrom(picture: Rect, screen: Size, ratio: Float): IntRect? {
    if (picture.width <= 0f || screen.width <= 0f || screen.height <= 0f) return null
    val shape = floatShape(ratio).toFloat(); val fits = minOf(picture.width, picture.height * shape)
    val wide = maxOf(fits, minOf(screen.width, screen.height) * FLOATS_WIDE).coerceAtMost(minOf(screen.width, screen.height * shape))
    // Whole pixels bend the shape a little; a few pixels less may fit it better.
    val width = (0..SHAPES_TRIED).map { wide.toInt() - it }.filter { it > 0 }.minByOrNull { kotlin.math.abs(it / (it / shape).roundToInt().coerceAtLeast(1).toFloat() - shape) } ?: return null
    val height = (width / shape).roundToInt().coerceAtLeast(1)
    val left = (picture.center.x - width / 2f).roundToInt().coerceIn(0, (screen.width.toInt() - width).coerceAtLeast(0)); val top = (picture.center.y - height / 2f).roundToInt().coerceIn(0, (screen.height.toInt() - height).coerceAtLeast(0))
    return IntRect(left, top, left + width, top + height)
}
private const val FLOATS_WIDE = .64f; private const val SHAPES_TRIED = 6
/** A video floats when Riff is left while its picture plays. */
internal fun mayFloat(wanted: Boolean, picture: Boolean, playing: Boolean, mine: Boolean) = wanted && picture && playing && mine

/** The buttons on the floating window, in this order. Android names no more than what is to be sent when one is tapped. */
internal enum class FloatButton { Listen, Toggle, Next }
private const val FLOAT_ACTION = "com.musicglass.personal.watch.FLOAT"
private fun buttons(context: Context, plays: Boolean, next: Boolean): List<RemoteAction> = FloatButton.entries.map { one ->
    val (icon, words) = when (one) { FloatButton.Listen -> R.drawable.watch_float_listen to R.string.watch_float_listen; FloatButton.Toggle -> if (plays) R.drawable.watch_float_pause to R.string.pause else R.drawable.watch_float_play to R.string.play; FloatButton.Next -> R.drawable.watch_float_next to R.string.watch_next }
    val name = context.getString(words)
    RemoteAction(Icon.createWithResource(context, icon), name, name, PendingIntent.getBroadcast(context, one.ordinal, Intent(FLOAT_ACTION).setPackage(context.packageName).putExtra(FLOAT_ACTION, one.ordinal), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).apply { isEnabled = one != FloatButton.Next || next } }

/** Lets the video float over other apps once Riff is left. Returns whether it does now. */
@OptIn(kotlinx.coroutines.FlowPreview::class) @Composable internal fun floats(model: WatchModel, stage: WatchStage): Boolean {
    val activity = LocalActivity.current as? ComponentActivity ?: return false; val playback = model.playback
    val can = remember(activity) { activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }; if (!can) return false
    var now by remember(activity) { mutableStateOf(activity.isInPictureInPictureMode) }
    val may by remember(model) { derivedStateOf { mayFloat(model.choices.on(WatchSwitch.Floats), PlaybackModes.watch, playback.state.watch && playback.state.wantsPlayback, model.video?.let { mediaIdOf(it.id) } == playback.state.mediaId) } }
    val ratio = playback.state.videoAspectRatio; val plays by remember(playback) { derivedStateOf { playback.state.wantsPlayback } }; val next by remember(model) { derivedStateOf { model.following != null } }
    // Only once the picture rests somewhere: Android is not told of every step on the way.
    var from by remember(stage) { mutableStateOf<IntRect?>(null) }; LaunchedEffect(stage, ratio) { snapshotFlow { stage.stands()?.let { (picture, screen) -> floatFrom(picture, screen, ratio) } }.debounce(RESTS_MS).collect { from = it } }
    /** Only its sound goes on: then closing the window is not the end of it. */
    val listens = remember { booleanArrayOf(false) }
    fun params(float: Boolean) = PictureInPictureParams.Builder().setAspectRatio(floatShape(ratio)).setActions(buttons(activity, plays, next)).setSourceRectHint(from?.let { android.graphics.Rect(it.left, it.top, it.right, it.bottom) }).apply { if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(float).setSeamlessResizeEnabled(true) }.build()
    val leave by rememberUpdatedState { if (Build.VERSION.SDK_INT < 31 && may) try { activity.enterPictureInPictureMode(params(true)) } catch (_: RuntimeException) { /* The phone's owner turned it off for Riff. */ } }
    LaunchedEffect(activity, may, ratio, plays, next, from) { try { activity.setPictureInPictureParams(params(may)) } catch (_: RuntimeException) { } }
    DisposableEffect(activity, model) {
        val told = object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) { when (FloatButton.entries.getOrNull(intent.getIntExtra(FLOAT_ACTION, -1))) {
            FloatButton.Listen -> { listens[0] = true; playback.resume(); activity.moveTaskToBack(true) }
            FloatButton.Toggle -> playback.toggle(); FloatButton.Next -> if (model.following != null) model.next(); null -> Unit } } }
        ContextCompat.registerReceiver(activity, told, IntentFilter(FLOAT_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED); onDispose { activity.unregisterReceiver(told) }
    }
    DisposableEffect(activity) {
        val left = Runnable { leave() }
        val changed = Consumer<PictureInPictureModeChangedInfo> { PictureStill.keep(playback.state.mediaId) { now = activity.isInPictureInPictureMode }
            // Closed rather than made large again: then it is over, as with any window that is closed.
            if (!it.isInPictureInPictureMode && !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && !listens[0]) playback.pause(); listens[0] = false }
        activity.addOnUserLeaveHintListener(left); activity.addOnPictureInPictureModeChangedListener(changed)
        onDispose { activity.removeOnUserLeaveHintListener(left); activity.removeOnPictureInPictureModeChangedListener(changed); if (Build.VERSION.SDK_INT >= 31) try { activity.setPictureInPictureParams(PictureInPictureParams.Builder().setAutoEnterEnabled(false).build()) } catch (_: RuntimeException) { } }
    }
    return now
}
/** All there is in the floating window; its buttons are Android's. */
@Composable internal fun FloatingPicture(model: WatchModel) = Box(Modifier.fillMaxSize().background(Color.Black).testTag("watch_floats")) { NativeSongVideo(model.playback, Modifier.fillMaxSize(), words = model.choices.on(WatchSwitch.WordsFloat)) }
