package com.musicglass.personal.watch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * A video that plays faster while a finger holds it (owner, 25 December 2026). Drawn down until the ring is full and let go
 * there, it stays so; the same once more ends it. A finger that goes back up before it lets go changes nothing.
 */
@Stable internal class FastHold {
    var on by mutableStateOf(false); private set
    var locked by mutableStateOf(false); private set
    /** A finger holds the picture now, and how much of the ring it has filled. */
    var held by mutableStateOf(false); private set
    var ring by mutableFloatStateOf(0f); private set
    var full by mutableStateOf(false); private set
    fun press() { if (held) return; ring = 0f; full = false; held = true; on = true }
    /** The finger is this [part] of the way down that fills the ring. */
    fun moved(part: Float) { if (!held) return; ring = part.coerceIn(0f, 1f)
        // A little back is still full, so that a finger that trembles there does not flicker.
        val now = part >= if (full) STILL_FULL else 1f; if (now == full) return; full = now
        uiHaptic(if (!now) HapticCue.Selection else if (locked) HapticCue.ToggleOff else HapticCue.ToggleOn) }
    fun lift() { if (!held) return; if (full) locked = !locked; drop() }
    /** The finger was taken away by something else: what was, stays. */
    fun drop() { held = false; on = locked; full = false; ring = 0f }
    fun end() { locked = false; drop() }
}
private const val STILL_FULL = .85f
/** The way down that fills the ring, in flicks. */
internal const val RING_WAY = 1.4f

/** Tells [hold] how far the finger that holds has come down, and when it is lifted. While it holds, nothing below moves with it. */
internal fun Modifier.locksFast(hold: FastHold): Modifier = pointerInput(hold) { val way = WatchLook.flick.toPx() * RING_WAY; awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); var from: Float? = null; var lifted = false
    try { while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial); val finger = event.changes.firstOrNull { it.id == down.id }?.takeIf { it.pressed }
        if (finger == null) { lifted = true; break }
        if (hold.held) { hold.moved((finger.position.y - (from ?: finger.position.y.also { from = it })) / way); event.changes.forEach { it.consume() } }
    } } finally { if (lifted) hold.lift() else hold.drop() }
} }

/** Plays at [speed] for as long as [hold] says, then as before. A speed picked meanwhile ends it; the next video goes on with it. */
@Composable internal fun FastWhile(hold: FastHold, playback: PlaybackGateway, speed: Float) {
    var before by remember(hold) { mutableStateOf<Float?>(null) }
    LaunchedEffect(hold, hold.on) {
        if (!hold.on) { before?.let { if (playback.state.speed == speed) playback.setPlaybackSpeed(it) }; before = null; return@LaunchedEffect }
        while (true) {
            val of = playback.state.mediaId; before = playback.state.speed; if (before != speed) playback.setPlaybackSpeed(speed)
            snapshotFlow { playback.state.speed }.first { it == speed }; snapshotFlow { playback.state.speed to playback.state.watch }.first { (now, watch) -> now != speed || !watch }
            if (!playback.state.watch || !hold.locked || playback.state.mediaId == of) { before = null; hold.end(); break }
        }
    }
}

/**
 * What is said while it lasts, clear of the camera: how fast, in a ring that fills as the finger goes down. Kept, it opens
 * into a pill with a lock, which a tap ends and which leaves the picture alone after a while.
 */
@Composable internal fun FastPill(hold: FastHold, hundredths: Int, tag: String, modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current; val pill = hold.locked && !hold.held
    var quiet by remember { mutableStateOf(false) }; LaunchedEffect(pill) { quiet = false; if (pill) { delay(PILL_STAYS_MS); quiet = true } }
    val grown by animateFloatAsState(if (hold.full) 1f else 0f, GlassMotion.settle(motion), label = "fast full")
    AnimatedVisibility(hold.on && !quiet, modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = WatchLook.gap), enter = fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion)) + if (motion.reduced) fadeIn() else scaleIn(GlassMotion.settle(motion), .7f),
        exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)) + if (motion.reduced) fadeOut() else scaleOut(GlassMotion.exit(GlassMotion.selectionMs, motion), .7f)) {
        Row((if (!pill) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = string(R.string.watch_fast_kept), role = Role.Button) { uiHaptic(HapticCue.ToggleOff); hold.end() })
            .graphicsLayer { val by = 1f + grown * RING_GROWS; scaleX = by; scaleY = by }.drawBehind {
                if (hold.ring <= 0f) return@drawBehind
                val wide = WatchLook.line.toPx() * (.7f + .4f * grown); drawArc(Color.White, -90f, 360f * hold.ring, false, Offset(wide / 2, wide / 2), Size(size.width - wide, size.height - wide), style = Stroke(wide, cap = StrokeCap.Round)) }
            .padding(WatchLook.line / 2).background(WatchLook.fast, CircleShape).height(WatchLook.round).widthIn(min = WatchLook.round).padding(horizontal = WatchLook.badgePadH).testTag(tag), Arrangement.Center, Alignment.CenterVertically) {
            AnimatedVisibility(pill, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) + expandHorizontally(GlassMotion.settle(motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion)) + shrinkHorizontally(GlassMotion.settle(motion))) {
                Icon(WatchSigns.Lock, null, tint = Color.White, modifier = Modifier.padding(start = WatchLook.badgePadH, end = WatchLook.badgePadH).size(WatchLook.card)) }
            Text(speedWords(hundredths), color = Color.White, style = WatchLook.button, maxLines = 1, softWrap = false, modifier = if (pill) Modifier.padding(end = WatchLook.badgePadH) else Modifier)
        }
    }
}
private const val PILL_STAYS_MS = 2_600L
private const val RING_GROWS = .08f
