package com.musicglass.personal.watch

import com.musicglass.personal.PlaybackStatus
import com.musicglass.personal.*
import kotlinx.coroutines.Job
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.input.pointer.util.VelocityTracker
import android.os.SystemClock
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch

/** The corners of the screen the shrunk video can stay in. */
internal enum class MiniCorner(val top: Boolean, val end: Boolean) { TopStart(true, false), TopEnd(true, true), BottomStart(false, false), BottomEnd(false, true) }

/** The place of the shrunk video in [corner] of a screen of [wide] by [high]: [edge] from its side, [under] below its upper end or [above] over its lower one. */
internal fun cornerPlace(corner: MiniCorner, wide: Float, high: Float, card: Size, edge: Float, under: Float, above: Float, rightToLeft: Boolean) =
    Rect(Offset(if (corner.end != rightToLeft) wide - edge - card.width else edge, if (corner.top) under else high - above - card.height), card)

/** The corner a card at [now] that flies with [speed] pixels a second comes to: the nearest to where it would come to rest. */
internal fun nearestCorner(now: Rect, speed: Offset, places: (MiniCorner) -> Rect): MiniCorner { val rest = now.center + speed * FLIES_ON; return MiniCorner.entries.minBy { (places(it).center - rest).getDistanceSquared() } }
/** So much of a second a card that is let go flies on. */
private const val FLIES_ON = .16f
/** Faster than this down, in screens a second, the video is thrown away. */
private const val THROWN = 1.1f

/** A finger that kept still for this long before it let go does not throw. */
private const val RESTED_MS = 60L
/**
 * The shrunk video goes wherever the finger does and, let go, springs into the nearest corner with the finger's speed.
 * Pushed down past the lower corners it is closed.
 */
@Composable internal fun Modifier.carriesVideo(stage: WatchStage, model: WatchModel, corner: (MiniCorner) -> Rect): Modifier {
    val motion = LocalMotionPolicy.current; val scope = rememberCoroutineScope(); val places by rememberUpdatedState(corner); val moving = remember { arrayOfNulls<Job>(1) }
    val high = LocalWindowInfo.current.containerSize.height.toFloat()
    return pointerInput(stage, model, motion, high) {
        val speed = VelocityTracker(); var way = Offset.Zero; var last = 0L
        fun leaves() { moving[0] = scope.launch { uiHaptic(HapticCue.Dismiss); val from = stage.shift
            animate(0f, 1f, animationSpec = GlassMotion.exit(GlassMotion.selectionMs, motion)) { value, _ -> stage.shift = from + Offset(0f, WatchLook.nav.toPx() * 4 * value) }; model.close(); stage.shift = Offset.Zero } }
        fun end(flying: Offset) {
            val seat = places(stage.corner); val now = seat.translate(stage.shift); val lowest = places(MiniCorner.BottomEnd).top
            if (now.top > lowest + WatchLook.flick.toPx() || now.top > lowest && flying.y > high * THROWN) return leaves()
            val to = nearestCorner(now, flying, places); if (to != stage.corner) uiHaptic(HapticCue.Selection)
            stage.stays(to, now.topLeft - places(to).topLeft)
            moving[0] = scope.launch { animate(Offset.VectorConverter, stage.shift, Offset.Zero, if (motion.reduced) Offset.Zero else flying, GlassMotion.tossed(motion)) { value, _ -> stage.shift = value } } }
        detectDragGestures(onDragStart = { moving[0]?.cancel(); speed.resetTracking(); way = Offset.Zero; uiHaptic(HapticCue.Selection) }, onDragEnd = { val flying = speed.calculateVelocity(); end(if (SystemClock.uptimeMillis() - last > RESTED_MS) Offset.Zero else Offset(flying.x, flying.y)) }, onDragCancel = { end(Offset.Zero) }) { change, by ->
            change.consume(); way += by; last = change.uptimeMillis; speed.addPosition(change.uptimeMillis, way); stage.shift += by }
    }
}

/** What stands on the shrunk video: play and close at its upper corners, and how far it is along its lower edge. A tap opens it, and a finger carries it to another corner. */
@Composable internal fun MiniParts(video: WatchVideo, model: WatchModel, stage: WatchStage, corner: (MiniCorner) -> Rect, modifier: Modifier) {
    val small by remember(stage, model) { derivedStateOf { !model.open && stage.at < HERE } }; if (!small) return
    val playback = model.playback; val touch = LocalWatchTouch.current
    // After Shorts, or before it begins, the player holds something else than this video.
    val mine by remember(playback, video.id) { derivedStateOf { playback.state.mediaId == mediaIdOf(video.id) } }; val playing by remember(playback, video.id) { derivedStateOf { mine && playback.state.watch && playback.state.wantsPlayback } }; val ended by remember(playback, video.id) { derivedStateOf { mine && playback.state.playback.status == PlaybackStatus.Ended } }
    Box(modifier.clip(RoundedCornerShape(WatchLook.miniPictureCorner)).drawBehind {
        val length = playback.state.durationMs; val at = if (mine && length > 0) playback.positionMs.toFloat() / length else if (!mine) model.heldPart else return@drawBehind; val high = WatchLook.line.toPx(); val part = at.coerceIn(0f, 1f); val top = size.height - high
        drawRect(Color.White.copy(alpha = .28f), Offset(0f, top), Size(size.width, high)); drawRect(WatchLook.accent, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width * (1 - part) else 0f, top), Size(size.width * part, high))
    }.carriesVideo(stage, model, corner).clickable(remember { MutableInteractionSource() }, null, onClickLabel = string(R.string.watch_open_video)) { uiHaptic(HapticCue.PlayerOpen); touch.from = null; model.open = true }.semantics { contentDescription = video.title }.testTag("watch_mini")) {
        CardButton(if (ended) WatchSigns.Again else if (playing) WatchSigns.Pause else WatchSigns.Play, string(if (ended) R.string.watch_replay else if (playing) R.string.pause else R.string.play), "watch_mini_play", Modifier.align(Alignment.TopStart)) { uiHaptic(if (playing && !ended) HapticCue.Pause else HapticCue.Play); if (ended) playback.again() else if (mine) playback.toggle() else model.wake() }
        CardButton(WatchSigns.Close, string(R.string.close), "watch_mini_close", Modifier.align(Alignment.TopEnd)) { uiHaptic(HapticCue.Dismiss); model.close() }
    }
}
@Composable private fun CardButton(icon: ImageVector, label: String, tag: String, modifier: Modifier, onClick: () -> Unit) = Box(modifier.size(WatchLook.touch).clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) { Box(Modifier.size(WatchLook.chip).overPicture(), contentAlignment = Alignment.Center) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(WatchLook.roundIcon)) } }
