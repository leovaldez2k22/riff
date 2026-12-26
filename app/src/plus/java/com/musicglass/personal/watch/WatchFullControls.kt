package com.musicglass.personal.watch

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.heading
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.RiffShell
import com.musicglass.personal.VideoWords
import androidx.compose.foundation.layout.height
import com.musicglass.personal.VideoQuality
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.runtime.LaunchedEffect
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.GlassMotion
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import com.musicglass.personal.blockTouchesBelow
import com.musicglass.personal.PlaybackStatus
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

/** A button over a playing picture: a flat smoked pane without an edge, as YouTube draws them (owner, 24 December). */
internal fun Modifier.overPicture(): Modifier = clip(CircleShape).background(WatchLook.shade)

@Composable internal fun PaneButton(icon: ImageVector, label: String, tag: String, modifier: Modifier = Modifier, size: Dp = WatchLook.touch, iconSize: Dp = WatchLook.menuIcon, enabled: Boolean = true, plain: Boolean = false, onClick: () -> Unit) =
    Box(modifier.size(size).alpha(if (enabled) 1f else .4f).then(if (plain) Modifier.clip(CircleShape) else Modifier.overPicture()).clickable(enabled = enabled, role = Role.Button, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(iconSize)) }

/** The one before, back, play or pause, ahead, and the one after. [onJump] is null where nothing can be moved through. */
@Composable internal fun PlayRow(model: WatchModel, modifier: Modifier, big: Dp, between: Dp?, onTouch: () -> Unit, onJump: ((Int) -> Unit)?, middle: @Composable (Modifier) -> Unit) =
    PlayRow(if (model.hasPrevious || model.following != null) PlayWays(if (model.hasPrevious) model::previous else null, if (model.following != null) model::next else null) else null, model.choices.pick(WatchPick.DoubleTap), modifier, big, between, onTouch, onJump, middle)
/** The way to the one before and to the one after; null where there is none. */
internal class PlayWays(val previous: (() -> Unit)?, val next: (() -> Unit)?)
@Composable internal fun PlayRow(ways: PlayWays?, step: Int, modifier: Modifier, big: Dp, between: Dp?, onTouch: () -> Unit, onJump: ((Int) -> Unit)?, middle: @Composable (Modifier) -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (between == null) Arrangement.SpaceEvenly else Arrangement.spacedBy(between)) {
        if (ways != null) PaneButton(WatchSigns.Previous, string(R.string.watch_previous), "watch_previous", size = WatchLook.sidePlay, iconSize = WatchLook.jumpIcon, enabled = ways.previous != null) { uiHaptic(HapticCue.SkipBack); onTouch(); ways.previous?.invoke() }
        if (onJump != null) JumpButton(-step, "watch_jump_back", WatchLook.sidePlay) { onTouch(); onJump(-step) }
        middle(Modifier.size(big))
        if (onJump != null) JumpButton(step, "watch_jump_on", WatchLook.sidePlay) { onTouch(); onJump(step) }
        if (ways != null) PaneButton(WatchSigns.Next, string(R.string.watch_next), "watch_next", size = WatchLook.sidePlay, iconSize = WatchLook.jumpIcon, enabled = ways.next != null) { uiHaptic(HapticCue.Skip); onTouch(); ways.next?.invoke() }
    }
}

/**
 * The controls over a video that fills the screen, where YouTube has them: its name above, the way back and forth in the
 * middle, and below the time with its chapter, the line, and what can be done with the video.
 */
@Composable internal fun BoxScope.WatchFullControls(on: FullScreenControls, video: WatchVideo, details: WatchDetails?, model: WatchModel, talks: Boolean, more: WatchVideo?, onMore: () -> Unit, offer: AheadOffer? = null, onTalk: () -> Unit) {
    val sheet = model.options != null || model.sharing != null; LaunchedEffect(sheet) { on.busy(sheet) }; WordsRise(WatchLook.wordsOverFull)
    val context = LocalContext.current; val clear by animateFloatAsState(if (on.scrubbing) 0f else 1f, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "watch full clear"); val away = Modifier.graphicsLayer { alpha = clear }
    Row(Modifier.align(Alignment.TopCenter).then(away).fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.gap), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        PaneButton(WatchSigns.Down, string(R.string.leave_full_screen), "fs_back", plain = true, onClick = on.leave)
        Column(Modifier.weight(1f).padding(start = WatchLook.headingTop)) { FadingLine(shownTitle(video.id, video.title), WatchLook.page)
            val maker = details?.channel?.handle?.ifBlank { null } ?: video.channel; if (maker.isNotBlank()) Text(maker, color = Color.White.copy(alpha = .8f), style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        FullScreenAudioControls(model.notice, { model.playback.state.playing }, onInteraction = on.touched, onPickerOpenChange = on.busy, brief = true, sign = WatchSigns.Cast, ground = Modifier)
        PaneButton(if (PlaybackModes.captions) WatchSigns.WordsOn else WatchSigns.Words, string(R.string.fs_captions), "watch_full_captions", plain = true) { uiHaptic(HapticCue.Selection); on.touched(); PlaybackModes.captions = !PlaybackModes.captions }
        if (!on.isLive && !ownServer(video.id)) AutoplaySwitch(model.choices.on(WatchSwitch.Autoplay), "watch_full_autoplay") { on.touched(); model.choices.set(WatchSwitch.Autoplay, it); model.notice(string(if (it) R.string.watch_autoplay_on else R.string.watch_autoplay_off)) }
        PaneButton(WatchSigns.Gear, string(R.string.fs_settings), "fs_settings", plain = true) { uiHaptic(); model.options = WatchOption.All }
        PaneButton(WatchSigns.Close, string(R.string.watch_hide_controls), "watch_full_hide", plain = true, onClick = on.hide)
    }
    PlayRow(model, Modifier.align(Alignment.Center).then(away), WatchLook.bigPlay, if (LocalConfiguration.current.screenWidthDp < WatchLook.wideFrom) WatchLook.playGapNarrow else WatchLook.playGapWide, on.touched, if (on.isLive) null else on.skip) { size ->
        val ended = model.playback.state.playback.status == PlaybackStatus.Ended
        Box(size.overPicture().clickable(role = Role.Button) { if (ended) { on.touched(); model.playback.again() } else on.toggle() }.testTag("fs_play"), contentAlignment = Alignment.Center) { Icon(if (ended) WatchSigns.Again else if (on.playing) WatchSigns.Pause else WatchSigns.Play, string(if (ended) R.string.watch_replay else if (on.playing) R.string.pause else R.string.play), tint = Color.White, modifier = Modifier.size(WatchLook.bigPlayIcon)) } }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.headingTop)) {
        Row(Modifier.fillMaxWidth().then(away), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            if (on.isLive) { if (shouldShowGoLive(on.behindMs)) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { Text(formatBehindLive(on.behindMs), color = Color.White, style = WatchLook.button); GoLiveButton(on.goLive) }
                else LivePane() }
            else TimePane(on.at, on.durationMs, details?.chapters.orEmpty(), Modifier.weight(1f, fill = false).padding(end = WatchLook.gap), onChapters = on.chapters)
            if (!ownServer(video.id)) LaunchedEffect(video.id) { model.learnSizes(video) }
            LinePanes(offer, model.playback, {
                if (!on.isLive) WordPane(playbackSpeedLabel(on.speed), string(R.string.playback_speed), "fs_speed") { uiHaptic(); model.options = WatchOption.Speed }
                if (!ownServer(video.id)) { val now = model.qualityNow(video, PlaybackModes.quality); if (model.qualities(video)?.isEmpty() != true) WordPane(if (now == VideoQuality.Auto) string(now.labelRes) else "${now.maxHeight}", string(R.string.fs_quality), "watch_full_quality") { uiHaptic(); model.options = WatchOption.Quality } }
            }) { // Upright because the page was pulled down: this turns it for a phone that does not turn by itself.
                if (model.stands && LocalConfiguration.current.let { it.screenHeightDp > it.screenWidthDp } && turnsWide(model, false)) PaneButton(WatchSigns.Wide, string(R.string.watch_full_lie), "watch_full_lie", Modifier.padding(start = WatchLook.gap)) { uiHaptic(); on.touched(); model.stands = false }
                PaneButton(WatchSigns.Narrow, string(R.string.leave_full_screen), "room_full_close", Modifier.padding(start = WatchLook.gap), onClick = on.leave) }
        }
        on.timeline()
        Row(Modifier.fillMaxWidth().then(away), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
            val cheer = rememberCheer(video.id, address = details?.cheer); val rating = model.mine.rating(details); fun rate(to: Rating) { on.touched(); if (to == Rating.Up && rating != to && model.signedIn) cheer.go(); if (!model.signedIn) model.notice(string(R.string.watch_sign_in_like)) else if (details != null) model.mine.rate(details, if (rating == to) Rating.None else to) }
            if (details != null && watchActs) { Mark(WatchSigns.Like, ratedCounts(details, null, rating).likes, string(R.string.watch_like), "watch_full_like", rating == Rating.Up, cheer) { rate(Rating.Up) }; Mark(if (rating == Rating.Down) WatchSigns.Disliked else WatchSigns.Dislike, ratedCounts(details, model.votes, rating).dislikes?.let { shortNumber(it) }.orEmpty(), string(R.string.watch_dislike), "watch_full_dislike", rating == Rating.Down) { rate(Rating.Down) } }
            if (video.live && details?.chat != null) Mark(WatchSigns.Talk, string(R.string.watch_live_chat), string(R.string.watch_live_chat), "watch_full_chat", talks) { on.touched(); onTalk() }
            else if (details?.comments != null && model.choices.on(WatchSwitch.Comments)) Mark(WatchSigns.Talk, details.talk.ifBlank { string(R.string.watch_comments) }, string(R.string.watch_comments), "watch_full_comments", talks) { on.touched(); onTalk() }
            if (!ownServer(video.id) && (watchActs || !model.signedIn)) Mark(WatchSigns.Save, string(R.string.watch_save), string(R.string.watch_save), "watch_full_save") { on.touched(); model.saving = details?.video?.copy(seconds = maxOf(video.seconds, details.video.seconds)) ?: video }
            if (!ownServer(video.id)) Mark(WatchSigns.Share, string(R.string.share), string(R.string.share), "watch_full_share") { on.touched(); model.share(context, video) }
            if (!on.isLive) WatchKeepAction(video, model) { icon, words, tag, onClick -> Mark(icon, words, words, "watch_full_$tag") { on.touched(); onClick() } }
            Mark(WatchSigns.Lock, string(R.string.fs_lock), string(R.string.fs_lock), "fs_lock", onClick = on.lock)
        }
            if (more != null) Row(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); on.touched(); onMore() }.padding(start = WatchLook.gap).testTag("watch_full_more"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
                Text(string(R.string.watch_more_videos), color = Color.White, style = WatchLook.button, maxLines = 1); WatchStill(more.id, Modifier.width(WatchLook.besidePicture).aspectRatio(WIDE).clip(RoundedCornerShape(WatchLook.badgePadH)), large = false) }
        }
    }
}

/** Plays what is over from its beginning. */
internal fun PlaybackGateway.again() { seekTo(0); resume() }

/** Once a video is over: the next one, and the two answers to it. Where it begins by itself its heading counts down, else it waits. */
@Composable internal fun BoxScope.Coming(model: WatchModel) { val (next, left) = model.coming ?: return
    // Played again, or moved back into: then nothing else should begin.
    DisposableEffect(model) { onDispose { if (model.playback.state.playback.status != PlaybackStatus.Ended) model.callOff() } }
    Box(Modifier.matchParentSize().background(Color.Black).blockTouchesBelow().testTag("watch_coming"), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = WatchLook.comingWide).fillMaxWidth().padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeRise)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text(if (left > 0) string(R.string.watch_coming_x, left) else string(R.string.watch_suggested_video), color = WatchLook.dim, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
                Box(Modifier.offset(x = WatchLook.badgeEdge).size(WatchLook.touch).clickableRound(string(R.string.close), "watch_coming_away") { model.callOff() }, contentAlignment = Alignment.Center) { Icon(WatchSigns.Close, null, tint = Color.White) } }
            // As large as the picture leaves room for: a flat one has less.
            Row(Modifier.weight(1f, fill = false).clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { uiHaptic(); model.beginNow() }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { val shape = RoundedCornerShape(WatchLook.miniPictureCorner)
                    Box(Modifier.aspectRatio(WIDE).clip(shape).border(WatchLook.thinLine, Color.White.copy(alpha = .3f), shape)) { WatchStill(next.id, Modifier.matchParentSize(), large = false); StillMarks(next) } }
                Column(Modifier.weight(1f)) { Text(shownTitle(next.id, next.title), color = Color.White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(next.channel, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = WatchLook.badgePadV)) } }
            Row(Modifier.padding(top = WatchLook.badgeEdge), Arrangement.spacedBy(WatchLook.gap)) { ComingPill(R.string.close, "watch_coming_off", false) { model.callOff() }; ComingPill(R.string.watch_play_now, "watch_coming_now", true) { model.beginNow() } }
        }
    }
}
@Composable private fun RowScope.ComingPill(words: Int, tag: String, light: Boolean, onClick: () -> Unit) = Box(Modifier.weight(1f).heightIn(min = WatchLook.touch).clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = hapticClick(onClick)).testTag(tag), contentAlignment = Alignment.Center) {
    Box(Modifier.fillMaxWidth().heightIn(min = WatchLook.comingPill).background(if (light) Color.White else WatchLook.raised, CircleShape), contentAlignment = Alignment.Center) { Text(string(words), color = if (light) Color.Black else Color.White, style = WatchLook.button, maxLines = 1) } }

/** One of the things under the line: only its sign, as YouTube has them, and what it is for who has it read out ([words] adds how it stands). */
@Composable private fun Mark(icon: ImageVector, words: String, spoken: String, tag: String, chosen: Boolean = false, cheer: Cheer? = null, onClick: () -> Unit) =
    Box(Modifier.size(WatchLook.touch).then(if (cheer == null) Modifier.clip(CircleShape) else Modifier).clickable(remember { MutableInteractionSource() }, if (cheer == null) LocalIndication.current else null, role = Role.Button, onClick = hapticClick(onClick)).semantics(mergeDescendants = true) { contentDescription = listOf(spoken, words.takeIf { it != spoken }.orEmpty()).filter { it.isNotBlank() }.joinToString(", ") }.testTag(tag), contentAlignment = Alignment.Center) {
        val ink = Color.White
        Box(Modifier.size(WatchLook.round), contentAlignment = Alignment.Center) { if (cheer != null) Box(Modifier.likeBurst(cheer)) { LikeThumb(chosen, cheer, WatchLook.roundIcon, ink) } else Icon(icon, null, tint = ink, modifier = Modifier.size(WatchLook.roundIcon)) } }

@Composable private fun Pane(icon: ImageVector, words: String, spoken: String, tag: String, chosen: Boolean = false, onClick: () -> Unit) =
    Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button, onClick = hapticClick(onClick)).semantics(mergeDescendants = true) { contentDescription = spoken }.testTag(tag), contentAlignment = Alignment.Center) {
        Row(Modifier.heightIn(min = WatchLook.chip).background(if (chosen) WatchLook.chosen else WatchLook.shade, CircleShape).padding(horizontal = WatchLook.chipEdge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) {
            val ink = if (chosen) WatchLook.onChosen else Color.White; Icon(icon, null, tint = ink, modifier = Modifier.size(WatchLook.card)); Text(words, color = ink, style = WatchLook.button, maxLines = 1) } }

/** How far and how long, and in a pane of its own the chapter that plays; a tap on that brings the chapters. The seconds are drawn again alone. */
@Composable internal fun TimePane(at: () -> Long, length: Long, chapters: List<WatchChapter>, modifier: Modifier, tag: String = "fs_clock", without: Long? = null, onChapters: () -> Unit) {
    val now by rememberUpdatedState(at); val second by remember { derivedStateOf { (now() / 1000).toInt() } }
    val chapter by remember(chapters) { derivedStateOf { chapters.lastOrNull { it.startSeconds <= (now() / 1000).toInt() }?.title.orEmpty() } }
    Row(modifier, Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
        Box(Modifier.height(WatchLook.chip).overPicture().padding(horizontal = WatchLook.badgeEdge), contentAlignment = Alignment.Center) { Text("${clock(second)} / ${clock((length / 1000).toInt())}" + if (without != null && without < length) " (${clock((without / 1000).toInt())})" else "", color = Color.White, style = WatchLook.length, maxLines = 1, modifier = Modifier.testTag(tag)) }
        if (chapter.isNotBlank()) Row(Modifier.weight(1f, fill = false).height(WatchLook.chip).overPicture().clickable(onClickLabel = string(R.string.fs_chapters), role = Role.Button, onClick = onChapters).padding(start = WatchLook.badgeEdge, end = WatchLook.badgePadH).testTag("${tag}_part"), verticalAlignment = Alignment.CenterVertically) {
            Text(chapter, color = Color.White, style = WatchLook.length, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)); Icon(WatchSigns.Right, null, tint = Color.White, modifier = Modifier.size(WatchLook.card)) } }
}
/** In the place of the time while something is sent live. */
@Composable internal fun LivePane() = Row(Modifier.height(WatchLook.chip).overPicture().padding(horizontal = WatchLook.badgeEdge).testTag("watch_live_pane"), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) { Box(Modifier.size(WatchLook.gap).background(WatchLook.live, CircleShape)); Text(string(R.string.watch_live), color = Color.White, style = WatchLook.length) }
/** Lifts the captions for as long as this shows. */
@Composable internal fun WordsRise(over: Dp) = DisposableEffect(over) { VideoWords.over = over; onDispose { if (VideoWords.over == over) VideoWords.over = RiffShell.none } }
