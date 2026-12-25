package com.musicglass.personal.watch

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.TapCount
import com.musicglass.personal.string
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Hears two taps in a row and three, beside whatever a single one does: it takes nothing from that and holds nothing up. It
 * stands behind the clickable of its place, so that a link or a button in there keeps its taps to itself. [onTwo] is told of
 * the second tap at once, for what is seen and felt; [onOnlyTwo] when no third one came, for what goes out and cannot
 * be taken back; [onThree] of the third.
 */
@Composable internal fun Modifier.countsTaps(key: Any?, onTwo: () -> Unit, onOnlyTwo: () -> Unit, onThree: () -> Unit): Modifier {
    val two by rememberUpdatedState(onTwo); val onlyTwo by rememberUpdatedState(onOnlyTwo); val three by rememberUpdatedState(onThree)
    return pointerInput(key) { coroutineScope {
        val within = viewConfiguration.doubleTapTimeoutMillis; val taps = TapCount(within, most = 3); var owed = false; var waits: Job? = null
        fun settle() { waits?.cancel(); if (owed) { owed = false; onlyTwo() } }
        try { awaitEachGesture {
            val down = awaitFirstDown(); val goesOn = taps.goesOn(down.position, down.uptimeMillis, size.width / 3f)
            // What may become the third tap holds back what the first two ask for; one that comes too late does not.
            if (goesOn) waits?.cancel() else settle()
            val up = waitForUpOrCancellation()
            if (up == null || up.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) { taps.forget(); settle(); return@awaitEachGesture }
            when (taps.tap(up.position, up.uptimeMillis, goesOn)) { 2 -> { owed = true; two(); waits = launch { delay(within); settle() } }; 3 -> { owed = false; three() } }
        } } finally { settle() }
    } }
}

/** Who wrote something and when, with YouTube's tick behind the name of a channel it has verified. */
@Composable internal fun TalkName(comment: WatchComment, ink: Color, modifier: Modifier = Modifier) {
    if (!comment.verified) Text(listOf(comment.author, comment.age).filter { it.isNotBlank() }.joinToString(" · "), color = ink, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
    else Row(modifier, Arrangement.spacedBy(WatchLook.line), Alignment.CenterVertically) {
        Text(comment.author, color = ink, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Icon(WatchSigns.Verified, string(R.string.watch_verified), tint = ink, modifier = Modifier.size(WatchLook.badgeEdge))
        if (comment.age.isNotBlank()) Text("· ${comment.age}", color = ink, style = WatchLook.small, maxLines = 1) }
}

/** The maker of the video liked it: their face with a heart at its lower corner. Where the [face] is not known, the heart alone. */
@Composable internal fun HeartedBy(face: String?, modifier: Modifier = Modifier) { val said = string(R.string.watch_hearted)
    if (face == null) Icon(WatchSigns.Hearted, said, tint = WatchLook.accent, modifier = modifier.size(WatchLook.chipEdge).testTag("watch_hearted"))
    else Box(modifier.size(WatchLook.heartFace).semantics { contentDescription = said }.testTag("watch_hearted")) { WatchFace(face, "", WatchLook.heartFace)
        // A dark edge parts the heart from any face.
        Box(Modifier.align(Alignment.BottomEnd).offset(WatchLook.line, WatchLook.line), contentAlignment = Alignment.Center) {
            Icon(WatchSigns.Hearted, null, tint = WatchLook.ground, modifier = Modifier.size(WatchLook.heartMark + WatchLook.badgePadV)); Icon(WatchSigns.Hearted, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.heartMark)) } }
}

/** How bright what is still to come stands, now more and now less. */
@Composable internal fun rememberTalkPulse(): State<Float> = if (LocalMotionPolicy.current.reduced) remember { mutableFloatStateOf(.8f) } else
    rememberInfiniteTransition(label = "comments waiting").animateFloat(.5f, 1f, infiniteRepeatable(tween(PULSE_MS, easing = LinearEasing), RepeatMode.Reverse), label = "comments waiting")
private const val PULSE_MS = 900
/** Words that are still to come: a flat bar over [share] of the width. */
@Composable internal fun TalkBar(pulse: State<Float>, share: Float, high: Dp = WatchLook.barLow) = Box(Modifier.fillMaxWidth(share).height(high).graphicsLayer { alpha = pulse.value }.background(WatchLook.soft, RoundedCornerShape(WatchLook.barCorner)))
