package com.musicglass.personal.watch

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Back or ahead by a few seconds, with their number inside the arrow. */
@Composable internal fun JumpButton(seconds: Int, tag: String, size: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    val ahead = seconds > 0; val many = kotlin.math.abs(seconds); val said = string(if (ahead) R.string.watch_ahead_x else R.string.watch_back_x, many)
    Box(Modifier.size(size).graphicsLayer { alpha = if (enabled) 1f else .4f }.overPicture().clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = said }.testTag(tag), contentAlignment = Alignment.Center) { val grown = size / WatchLook.sidePlay; Box(Modifier.graphicsLayer { scaleX = grown; scaleY = grown }, contentAlignment = Alignment.Center) {
        Icon(WatchSigns.Jump, null, tint = Color.White, modifier = Modifier.size(WatchLook.jumpIcon).graphicsLayer { if (ahead) scaleX = -1f })
        Text("$many", color = Color.White, style = WatchLook.jump, modifier = Modifier.padding(top = WatchLook.badgePadV * 2)) } }
}

/**
 * A few words in a round pane over the picture: the speed, the quality. What takes the touch reaches a gap further on either
 * side than what is seen, however long the words are, so two of them beside each other always stand equally far apart.
 */
@Composable internal fun WordPane(words: String, said: String, tag: String, onClick: () -> Unit) =
    Box(Modifier.heightIn(min = WatchLook.touch).clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = "$said, $words" }.testTag(tag).padding(horizontal = WatchLook.gap), contentAlignment = Alignment.Center) {
        Box(Modifier.sizeIn(minWidth = WatchLook.chip, minHeight = WatchLook.chip).overPicture().testTag("$tag:seen").padding(horizontal = WatchLook.gap), contentAlignment = Alignment.Center) { Text(words, color = Color.White, style = WatchLook.length, maxLines = 1) } }

/** Whether another video follows by itself: a play sign that slides over when it does, a pause sign when it does not. */
@Composable internal fun AutoplaySwitch(on: Boolean, tag: String, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val at by animateFloatAsState(if (on) 1f else 0f, GlassMotion.settle(LocalMotionPolicy.current), label = "autoplay"); val said = string(R.string.watch_set_autoplay)
    Box(modifier.size(WatchLook.touch).clip(CircleShape).toggleable(on, role = Role.Switch) { uiHaptic(if (it) HapticCue.ToggleOn else HapticCue.ToggleOff); onChange(it) }.semantics { contentDescription = said }.testTag(tag), contentAlignment = Alignment.Center) {
        Box(Modifier.size(WatchLook.switchWide, WatchLook.switchHigh).clip(CircleShape).background(Color.White.copy(alpha = .42f)))
        Box(Modifier.offset { IntOffset(((at - .5f) * (WatchLook.switchWide - WatchLook.switchDot).toPx() * 1.15f).roundToInt(), 0) }.size(WatchLook.switchDot).clip(CircleShape).background(if (on) Color.White else WatchLook.dim), contentAlignment = Alignment.Center) {
            Icon(if (on) WatchSigns.Play else WatchSigns.Pause, null, tint = if (on) WatchLook.onChosen else Color.White, modifier = Modifier.size(WatchLook.chipEdge)) } }
}

/** What double taps skipped: a light over that side of the picture with a round edge, arrows that run, and the seconds. 0 shows nothing. */
@Composable internal fun BoxScope.JumpShade(seconds: Int) {
    val motion = LocalMotionPolicy.current; val last = remember { intArrayOf(1) }; if (seconds != 0) last[0] = seconds; val ahead = last[0] > 0
    AnimatedVisibility(seconds != 0, Modifier.align(if (ahead) Alignment.CenterEnd else Alignment.CenterStart).fillMaxHeight().fillMaxWidth(.4f), enter = fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) {
        Column(Modifier.fillMaxSize().clipToBounds().drawBehind { val round = size.height * .95f; drawCircle(Color.White.copy(alpha = .2f), round, Offset(if (ahead) round else size.width - round, size.height / 2)) }.testTag("watch_skipped"), Arrangement.spacedBy(WatchLook.gap, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            // Every further tap is seen in the number.
            val beat = remember { Animatable(1f) }; LaunchedEffect(seconds) { if (seconds != 0 && !motion.reduced) { beat.snapTo(BEATS); beat.animateTo(1f, GlassMotion.settle(motion)) } }
            Arrows(ahead); Text(string(R.string.watch_seconds_x, kotlin.math.abs(last[0])), color = Color.White, style = WatchLook.button, modifier = Modifier.graphicsLayer { scaleX = beat.value; scaleY = beat.value }) }
    }
}
@Composable private fun Arrows(ahead: Boolean) {
    val run = if (LocalMotionPolicy.current.reduced) null else rememberInfiniteTransition(label = "skipped").animateFloat(0f, 1f, infiniteRepeatable(tween(GlassMotion.linkBreatheMs, easing = LinearEasing)), label = "skipped")
    Box(Modifier.size(WatchLook.bigPlayIcon, WatchLook.chipEdge).graphicsLayer { if (!ahead) scaleX = -1f }.drawBehind {
        val wide = size.width / 3; repeat(3) { i -> val at = run?.value ?: 1f; val lit = if (run == null) 1f else .35f + .65f * (1f - kotlin.math.abs(((at * 3 - i + 3) % 3f) - .5f).coerceIn(0f, 1f))
            drawPath(Path().apply { moveTo(wide * i + wide * .12f, 0f); lineTo(wide * (i + 1) - wide * .04f, size.height / 2); lineTo(wide * i + wide * .12f, size.height); close() }, Color.White, alpha = lit) } })
}

/** Where "Jump ahead" goes for as long as it is offered. */
@Stable internal class AheadOffer { var to by mutableStateOf<Long?>(null) }
/** After a jump by double tap: the way to the next moment most viewers look at. [jumps] rises with every one. */
@Composable internal fun rememberAhead(model: WatchModel, jumps: Int, playback: PlaybackGateway): AheadOffer {
    val offer = remember(model.video?.id) { AheadOffer() }
    LaunchedEffect(jumps) { if (jumps > 0 && model.choices.on(WatchSwitch.JumpsAhead)) { offer.to = model.known?.takeIf { it.video.id == model.video?.id }?.heat?.ahead(playback.currentPositionMs()); delay(AHEAD_STAYS_MS); offer.to = null } }
    return offer
}
/**
 * What stands at the right just above the line: the speed and the quality, which are [panes], and the way into full screen or out
 * of it, which is [last]. While "Jump ahead" is [offer]ed it has the place of the two, so that it lies under nothing and over
 * nothing (owner, 25 December 2026).
 */
@Composable internal fun LinePanes(offer: AheadOffer?, playback: PlaybackGateway, panes: @Composable () -> Unit, last: @Composable () -> Unit) = Row(Modifier.testTag("watch_line_panes"), verticalAlignment = Alignment.CenterVertically) {
    if (offer?.to != null) JumpAhead(offer, playback, Modifier.padding(horizontal = WatchLook.gap)) else panes(); last() }
@Composable internal fun JumpAhead(offer: AheadOffer, playback: PlaybackGateway, modifier: Modifier) {
    val motion = LocalMotionPolicy.current; val to = offer.to
    AnimatedVisibility(to != null, modifier, enter = fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) {
        Box(Modifier.heightIn(min = WatchLook.touch).clickable(role = Role.Button) { to?.let { uiHaptic(HapticCue.Skip); playback.seekTo(it) }; offer.to = null }.testTag("watch_jump_ahead"), contentAlignment = Alignment.Center) { Row(Modifier.heightIn(min = WatchLook.chip).clip(CircleShape).background(WatchLook.chosen).padding(horizontal = WatchLook.chipEdge), Arrangement.spacedBy(WatchLook.headingTop), Alignment.CenterVertically) {
            Text(string(R.string.watch_jump_ahead), color = WatchLook.onChosen, style = WatchLook.button); Icon(WatchSigns.Faster, null, tint = WatchLook.onChosen, modifier = Modifier.size(WatchLook.card)) } } }
}
private const val BEATS = 1.22f
private const val AHEAD_STAYS_MS = 4_000L
