package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.flow.first

/** A video that plays faster while a finger holds it. Drawn down by [lockPx] from there it stays so, until it is tapped away. */
@Stable internal class FastHold(private val lockPx: Float) {
    var on by mutableStateOf(false); private set
    var locked by mutableStateOf(false); private set
    fun press() { on = true }
    /** The finger is [down] pixels lower than where it began to hold. */
    fun moved(down: Float) { if (on && !locked && down > lockPx) { locked = true; uiHaptic(HapticCue.ToggleOn) } }
    fun lift() { if (!locked) on = false }
    fun end() { on = false; locked = false }
}

/** Tells [hold] how far the finger that holds has come down. It only looks: whoever holds the picture handles the touch. */
internal fun Modifier.locksFast(hold: FastHold): Modifier = pointerInput(hold) { awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); var from: Float? = null
    while (true) {
        val finger = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }?.takeIf { it.pressed } ?: break
        if (hold.on) hold.moved(finger.position.y - (from ?: finger.position.y.also { from = it }))
    } } }

/** Plays at [speed] for as long as [hold] says, then as before. A speed picked meanwhile ends it. */
@Composable internal fun FastWhile(hold: FastHold, playback: PlaybackGateway, speed: Float) {
    var before by remember(hold) { mutableStateOf<Float?>(null) }
    LaunchedEffect(hold, hold.on) {
        if (!hold.on) { before?.let { playback.setPlaybackSpeed(it) }; before = null; return@LaunchedEffect }
        before = playback.state.speed; playback.setPlaybackSpeed(speed)
        snapshotFlow { playback.state.speed }.first { it == speed }; snapshotFlow { playback.state.speed }.first { it != speed }
        before = null; hold.end()
    }
}

/** What is said while it lasts, clear of the camera: how fast, and how to keep it. Kept, a tap on it ends it. */
@Composable internal fun FastPill(hold: FastHold, hundredths: Int, tag: String, modifier: Modifier = Modifier) {
    if (!hold.on) return
    Column(modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = WatchLook.gap), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(WatchLook.badgePadV)) {
        Row((if (!hold.locked) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = string(R.string.watch_fast_kept), role = Role.Button) { uiHaptic(HapticCue.ToggleOff); hold.end() }).padding(vertical = if (hold.locked) WatchLook.badgePadH else WatchLook.badgePadV)
            .clip(CircleShape).background(WatchLook.badge).padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.badgePadH).testTag(tag), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
            Text(string(R.string.watch_fast_x, speedWords(hundredths)), color = Color.White, style = WatchLook.button)
            Icon(if (hold.locked) Icons.Rounded.Close else Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.size(WatchLook.card))
        }
        if (!hold.locked) Text(string(R.string.watch_fast_lock), color = Color.White, style = WatchLook.small, modifier = Modifier.clip(CircleShape).background(WatchLook.badge).padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.badgePadV).testTag("${tag}_hint"))
    }
}
