package com.musicglass.personal.watch

import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.GlassMotion
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import com.musicglass.personal.blockTouchesBelow
import com.musicglass.personal.PlaybackStatus
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.musicglass.personal.FullScreenAudioControls
import com.musicglass.personal.FullScreenControls
import com.musicglass.personal.GoLiveButton
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.formatBehindLive
import com.musicglass.personal.hapticClick
import com.musicglass.personal.ownServer
import com.musicglass.personal.playbackSpeedLabel
import com.musicglass.personal.shouldShowGoLive
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic

/** Glass over a playing picture, which nothing can read: a smoked pane with light along its upper edge. */
internal fun Modifier.overPicture(): Modifier = clip(CircleShape).background(WatchLook.shade)
    .border(WatchLook.thinLine, Brush.verticalGradient(listOf(Color.White.copy(alpha = .34f), Color.White.copy(alpha = .08f))), CircleShape)

@Composable internal fun PaneButton(icon: ImageVector, label: String, tag: String, modifier: Modifier = Modifier, size: Dp = WatchLook.touch, iconSize: Dp = WatchLook.menuIcon, enabled: Boolean = true, onClick: () -> Unit) =
    Box(modifier.size(size).alpha(if (enabled) 1f else .4f).overPicture().clickable(enabled = enabled, role = Role.Button, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(iconSize)) }

/** The one before, play or pause, and the one after. */
@Composable internal fun PlayRow(playing: Boolean, model: WatchModel, modifier: Modifier, big: Dp, bigIcon: Dp, onTouch: () -> Unit, middle: @Composable (Modifier) -> Unit) {
    val ways = model.hasPrevious || model.following != null
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.under)) {
        if (ways) PaneButton(Icons.Rounded.SkipPrevious, string(R.string.watch_previous), "watch_previous", size = WatchLook.sidePlay, enabled = model.hasPrevious) { uiHaptic(HapticCue.SkipBack); onTouch(); model.previous() }
        middle(Modifier.size(big))
        if (ways) PaneButton(Icons.Rounded.SkipNext, string(R.string.watch_next), "watch_next", size = WatchLook.sidePlay, enabled = model.following != null) { uiHaptic(HapticCue.Skip); onTouch(); model.next() }
    }
}

/**
 * The controls over a video that fills the screen, where YouTube has them: its name above, the way back and forth in the
 * middle, and below the time with its chapter, the line, and what can be done with the video.
 */
@Composable internal fun BoxScope.WatchFullControls(on: FullScreenControls, video: WatchVideo, details: WatchDetails?, model: WatchModel, talks: Boolean, more: Boolean, onMore: () -> Unit, onTalk: () -> Unit) {
    val context = LocalContext.current; val clear by animateFloatAsState(if (on.scrubbing) 0f else 1f, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "watch full clear"); val away = Modifier.graphicsLayer { alpha = clear }
    Row(Modifier.align(Alignment.TopCenter).then(away).fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.gap), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        PaneButton(Icons.Rounded.KeyboardArrowDown, string(R.string.leave_full_screen), "fs_back", onClick = on.leave)
        Column(Modifier.weight(1f).padding(start = WatchLook.headingTop)) { Text(shownTitle(video.id, video.title), color = Color.White, style = WatchLook.page, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (video.channel.isNotBlank()) Text(video.channel, color = Color.White.copy(alpha = .8f), style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        FullScreenAudioControls(model.notice, { model.playback.state.playing }, onInteraction = on.touched, onPickerOpenChange = on.busy, brief = true, ground = Modifier.overPicture())
        PaneButton(if (PlaybackModes.captions) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled, string(R.string.fs_captions), "watch_full_captions") { uiHaptic(HapticCue.Selection); on.touched(); PlaybackModes.captions = !PlaybackModes.captions }
        PaneButton(Icons.Rounded.Settings, string(R.string.fs_settings), "fs_settings", onClick = on.settings)
    }
    PlayRow(on.playing, model, Modifier.align(Alignment.Center).then(away), WatchLook.bigPlay, WatchLook.bigPlayIcon, on.touched) { size ->
        Box(size.overPicture().clickable(role = Role.Button, onClick = on.toggle).testTag("fs_play"), contentAlignment = Alignment.Center) { Icon(if (on.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (on.playing) R.string.pause else R.string.play), tint = Color.White, modifier = Modifier.size(WatchLook.bigPlayIcon)) } }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.headingTop)) {
        Row(Modifier.fillMaxWidth().then(away), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            if (on.isLive) { if (shouldShowGoLive(on.behindMs)) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { Text(formatBehindLive(on.behindMs), color = Color.White, style = WatchLook.button); GoLiveButton(on.goLive) }
                else Text(string(R.string.watch_live), color = Color.White, style = WatchLook.button, modifier = Modifier.clip(CircleShape).background(WatchLook.live).padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.badgePadH)) }
            else TimePane(on.at, on.durationMs, details?.chapters.orEmpty(), Modifier.weight(1f, fill = false), on.chapters)
            PaneButton(Icons.Rounded.FullscreenExit, string(R.string.leave_full_screen), "room_full_close", onClick = on.leave)
        }
        on.timeline()
        Row(Modifier.fillMaxWidth().then(away).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
            val rating = model.mine.rating(details); fun rate(to: Rating) { on.touched(); if (!model.signedIn) model.notice(string(R.string.watch_sign_in_like)) else if (details != null) model.mine.rate(details, if (rating == to) Rating.None else to) }
            if (details != null && watchActs) { Pane(Icons.Rounded.ThumbUp, details.likes, string(R.string.watch_like), "watch_full_like", rating == Rating.Up) { rate(Rating.Up) }; Pane(Icons.Rounded.ThumbDown, "", string(R.string.watch_dislike), "watch_full_dislike", rating == Rating.Down) { rate(Rating.Down) } }
            if (details?.comments != null && model.choices.on(WatchSwitch.Comments)) Pane(Icons.AutoMirrored.Rounded.Comment, details.talk.ifBlank { string(R.string.watch_comments) }, string(R.string.watch_comments), "watch_full_comments", talks) { on.touched(); onTalk() }
            if (!ownServer(video.id) && (watchActs || !model.signedIn)) Pane(Icons.Rounded.Add, string(R.string.watch_save), string(R.string.watch_save), "watch_full_save") { on.touched(); model.saving = details?.video?.copy(seconds = maxOf(video.seconds, details.video.seconds)) ?: video }
            if (!ownServer(video.id)) Pane(Icons.Rounded.Share, string(R.string.share), string(R.string.share), "watch_full_share") { on.touched(); shareVideo(context, video.id, video.title) }
            if (!on.isLive) Pane(Icons.Rounded.Speed, playbackSpeedLabel(on.speed), string(R.string.playback_speed), "fs_speed", onClick = on.settings)
            Pane(Icons.Rounded.Lock, string(R.string.fs_lock), string(R.string.fs_lock), "fs_lock", onClick = on.lock)
            if (more) Pane(Icons.Rounded.VideoLibrary, string(R.string.watch_more_videos), string(R.string.watch_more_videos), "watch_full_more", onClick = { on.touched(); onMore() })
        }
    }
}

/** The next video before it begins by itself: what it is, how soon, and the two answers to it. */
@Composable internal fun BoxScope.Coming(model: WatchModel) { val (next, left) = model.coming ?: return
    // Played again, or moved back into: then nothing else should begin.
    DisposableEffect(model) { onDispose { if (model.playback.state.playback.status != PlaybackStatus.Ended) model.callOff() } }
    Column(Modifier.matchParentSize().background(Color.Black.copy(alpha = .82f)).blockTouchesBelow().padding(WatchLook.edge).testTag("watch_coming"), verticalArrangement = Arrangement.spacedBy(WatchLook.badgeRise, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(string(R.string.watch_coming_x, left), color = Color.White.copy(alpha = .8f), style = WatchLook.button)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) { WatchStill(next.id, Modifier.width(WatchLook.sheetPicture).aspectRatio(WIDE).clip(RoundedCornerShape(WatchLook.miniPictureCorner)), large = false)
            Column(Modifier.weight(1f, fill = false)) { Text(shownTitle(next.id, next.title), color = Color.White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(next.channel, color = Color.White.copy(alpha = .8f), style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { Pane(Icons.Rounded.Close, string(R.string.cancel), string(R.string.cancel), "watch_coming_off") { model.callOff() }; Pane(Icons.Rounded.PlayArrow, string(R.string.watch_play_now), string(R.string.watch_play_now), "watch_coming_now", chosen = true) { model.beginNow() } }
    }
}

@Composable private fun Pane(icon: ImageVector, words: String, spoken: String, tag: String, chosen: Boolean = false, onClick: () -> Unit) =
    Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button, onClick = hapticClick(onClick)).semantics(mergeDescendants = true) { contentDescription = listOf(spoken, words.takeIf { it != spoken }.orEmpty()).filter { it.isNotBlank() }.joinToString(", ") }.testTag(tag), contentAlignment = Alignment.Center) {
        Row(Modifier.heightIn(min = WatchLook.chip).then(if (chosen) Modifier.clip(CircleShape).background(WatchLook.chosen) else Modifier.overPicture()).padding(horizontal = WatchLook.chipEdge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) {
            val ink = if (chosen) WatchLook.onChosen else Color.White; Icon(icon, null, tint = ink, modifier = Modifier.size(WatchLook.card)); if (words.isNotBlank()) Text(words, color = ink, style = WatchLook.button, maxLines = 1) } }

/** How far, how long, and the chapter that plays; a tap brings the chapters. The seconds are drawn again alone. */
@Composable internal fun TimePane(at: () -> Long, length: Long, chapters: List<WatchChapter>, modifier: Modifier, onChapters: () -> Unit) {
    val now by rememberUpdatedState(at); val second by remember { derivedStateOf { (now() / 1000).toInt() } }
    val chapter by remember(chapters) { derivedStateOf { chapters.lastOrNull { it.startSeconds <= (now() / 1000).toInt() }?.title.orEmpty() } }
    Row(modifier.heightIn(min = WatchLook.chip).overPicture().then(if (chapters.isEmpty()) Modifier else Modifier.clickable(onClickLabel = string(R.string.fs_chapters), role = Role.Button, onClick = onChapters)).padding(horizontal = WatchLook.badgeEdge).testTag("fs_clock"), verticalAlignment = Alignment.CenterVertically) {
        Text("${clock(second)} / ${clock((length / 1000).toInt())}", color = Color.White, style = WatchLook.button, maxLines = 1)
        if (chapter.isNotBlank()) { Text("  ·  $chapter", color = Color.White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)); Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color.White, modifier = Modifier.size(WatchLook.card)) } }
}
