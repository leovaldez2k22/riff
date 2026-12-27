package com.musicglass.desktop

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay

/**
 * Owner, 12 December 2026 ("the video player keeps playing audio even if a video isnt loaded"): while a watched picture
 * is still on its way, the sound waits for it, as YouTube Music does. Riff pauses the sound when the picture starts
 * loading with playback wanted, and plays it again when the first frame shows, the picture fails, the page stops
 * wanting it, or [VIDEO_SOUND_HOLD_LIMIT_MS] pass (then the sound plays on its own and the picture joins when it can).
 * [held] is true while Riff, not the listener, keeps the sound paused: the play button shows it as playing, and a press
 * on it while held lets go of the hold and leaves the sound paused ([toggle]).
 */
internal class VideoSoundHold {
    var held by mutableStateOf(false)
        internal set

    /** The play button: while held it lets go and stays paused; otherwise the ordinary toggle. */
    fun toggle(dispatch: (DesktopCommand) -> Unit) {
        if (held) held = false else dispatch(DesktopCommand.TogglePlayPause)
    }
}

/**
 * Drives [hold] (see [VideoSoundHold]) for the picture of [key]. [wanted] is whether the page shows the moving picture
 * now. The hold is made before the picture ([remember] it per video) so the picture's decoder can run while the sound
 * waits: pass `playing || hold.held` to [rememberVideoPicture].
 *
 * Owner, 12 December 2026 ("the song start and the video is playing but if the video then lags, the song continues to
 * play"): a picture that stalls while playing ([stalled], from [rememberPictureWaiting]) holds the sound too, until
 * the picture's next new frame, the picture fails, or [VIDEO_SOUND_HOLD_LIMIT_MS] pass.
 */
@Composable
internal fun DriveVideoSoundHold(
    hold: VideoSoundHold,
    key: String?,
    picture: VideoPictureState,
    wanted: Boolean,
    stalled: Boolean,
    playWhenReady: Boolean,
    dispatch: (DesktopCommand) -> Unit,
) {
    val send by rememberUpdatedState(dispatch)
    val status = picture.status.value
    // Once the limit has let the sound go, it is not held again until the picture shows, fails or moves again.
    var gaveUp by remember(key) { mutableStateOf(false) }
    // Set while the hold is for a stall: the frame on screen when the picture stopped.
    var stallFrame by remember(key) { mutableStateOf<Any?>(null) }
    var stallHold by remember(key) { mutableStateOf(false) }
    val loading = wanted && status == VideoPictureStatus.Loading
    LaunchedEffect(loading) { if (!loading && !stallHold) gaveUp = false }
    LaunchedEffect(loading, playWhenReady, gaveUp) {
        if (!hold.held && loading && playWhenReady && !gaveUp) {
            hold.held = true
            send(DesktopCommand.SetPlaying(false))
        } else if (hold.held && !stallHold && !loading) {
            hold.held = false
            send(DesktopCommand.SetPlaying(true))
        }
    }
    // A stall while playing: hold the sound until a new frame comes.
    LaunchedEffect(stalled, wanted) {
        if (!stalled || !wanted || hold.held || !playWhenReady || gaveUp || status != VideoPictureStatus.Showing) return@LaunchedEffect
        stallFrame = picture.frame.value
        stallHold = true
        hold.held = true
        send(DesktopCommand.SetPlaying(false))
    }
    LaunchedEffect(stallHold) {
        if (!stallHold) return@LaunchedEffect
        while (hold.held && picture.frame.value === stallFrame && picture.status.value == VideoPictureStatus.Showing && wanted) {
            delay(VIDEO_STALL_POLL_MS)
        }
        stallHold = false
        stallFrame = null
        // A press on play while held already let go, and the sound stays as the listener left it.
        if (hold.held) { hold.held = false; gaveUp = false; send(DesktopCommand.SetPlaying(true)) }
    }
    LaunchedEffect(hold.held) {
        if (!hold.held) return@LaunchedEffect
        delay(VIDEO_SOUND_HOLD_LIMIT_MS)
        if (hold.held) { gaveUp = true; stallHold = false; hold.held = false; send(DesktopCommand.SetPlaying(true)) }
    }
    DisposableEffect(hold) { onDispose { if (hold.held) { hold.held = false; send(DesktopCommand.SetPlaying(true)) } } }
}

/**
 * Whether a watched picture is still coming: loading, or showing but with no new frame for [VIDEO_STALL_MS] while it
 * plays (the decoder waiting for the download). The loading ring is drawn while this holds.
 */
@Composable
internal fun rememberPictureWaiting(picture: VideoPictureState, wanted: Boolean, playing: Boolean): State<Boolean> {
    val waiting = remember { mutableStateOf(false) }
    val status = picture.status.value
    LaunchedEffect(wanted, status, playing) {
        if (!wanted || status == VideoPictureStatus.Off || status == VideoPictureStatus.Failed) { waiting.value = false; return@LaunchedEffect }
        if (status == VideoPictureStatus.Loading) { waiting.value = playing; return@LaunchedEffect } // paused, nothing is being fetched
        if (!playing) { waiting.value = false; return@LaunchedEffect }
        var lastFrame = picture.frame.value
        var lastAt = System.nanoTime()
        while (true) {
            val frame = picture.frame.value
            val now = System.nanoTime()
            if (frame !== lastFrame) { lastFrame = frame; lastAt = now }
            waiting.value = (now - lastAt) / 1_000_000 >= VIDEO_STALL_MS
            delay(VIDEO_STALL_POLL_MS)
        }
    }
    return waiting
}

/**
 * YouTube Music's loading line: a white arc that grows and shrinks as it turns. With reduced motion it is a still
 * three-quarter ring.
 */
@Composable
internal fun VideoLoadingSpinner(modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current
    val stroke = Riff050.Theater.spinnerStroke
    val base = modifier.size(Riff050.Theater.spinner).semantics { contentDescription = "Loading video" }.testTag("video_loading")
    if (motion.reduced) {
        Canvas(base) {
            val w = stroke.toPx()
            drawArc(RiffColors.white, -90f, 270f, false, style = Stroke(w, cap = StrokeCap.Round),
                topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
                size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w))
        }
        return
    }
    val turning = rememberInfiniteTransition(label = "video loading")
    val turn = turning.animateFloat(0f, 360f, infiniteRepeatable(tween(VIDEO_SPINNER_TURN_MS, easing = LinearEasing)), label = "turn")
    val sweep = turning.animateFloat(VIDEO_SPINNER_MIN_SWEEP, VIDEO_SPINNER_MAX_SWEEP,
        infiniteRepeatable(tween(VIDEO_SPINNER_SWEEP_MS), RepeatMode.Reverse), label = "sweep")
    Canvas(base) {
        val w = stroke.toPx()
        val arc = sweep.value
        drawArc(RiffColors.white, turn.value - 90f + (VIDEO_SPINNER_MAX_SWEEP - arc) / 2f, arc, false, style = Stroke(w, cap = StrokeCap.Round),
            topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
            size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w))
    }
}

/** The longest the sound waits for a picture before it plays on its own. */
internal const val VIDEO_SOUND_HOLD_LIMIT_MS = 10_000L
/** A playing picture with no new frame for this long is waiting for its download. */
internal const val VIDEO_STALL_MS = 500L
private const val VIDEO_STALL_POLL_MS = 200L
// motion: the loading ring's turn and its arc's breath, as Material's indeterminate ring.
private const val VIDEO_SPINNER_TURN_MS = 1_100
private const val VIDEO_SPINNER_SWEEP_MS = 700
private const val VIDEO_SPINNER_MIN_SWEEP = 24f
private const val VIDEO_SPINNER_MAX_SWEEP = 270f
