package com.musicglass.personal.watch

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.*
import com.musicglass.personal.R
import kotlinx.coroutines.delay

/** The page of the video that plays: the picture on top from edge to edge, and everything about it under it. */
@Composable internal fun WatchVideoPage(model: WatchModel, nav: WatchNav, onMenu: (WatchVideo) -> Unit) {
    val video = model.video ?: return; val playback = model.playback
    var options by remember { mutableStateOf(false) }; var talk by remember(video.id) { mutableStateOf<String?>(null) }
    var details by remember(video.id) { mutableStateOf<WatchDetails?>(null) }; var failed by remember(video.id) { mutableStateOf<Throwable?>(null) }; var tries by remember(video.id) { mutableIntStateOf(0) }
    val own = ownServer(video.id); var film by remember(video.id) { mutableStateOf<com.musicglass.personal.jellyfin.JellyfinFilm?>(null) }; val videos = serverVideos()
    if (own) LaunchedEffect(video.id, videos) { if (video.live) return@LaunchedEffect; film = videos?.let { about(it, video.id) }; film?.seriesId?.let { series -> if (model.line.isEmpty()) model.follow(videos!!.after(series)) } }
    else LaunchedEffect(video.id, tries) { failed = null; model.catalog.details(video.id).onSuccess { details = it; model.learned(it) }.onFailure { failed = it } }
    val chat = details?.chat?.takeIf { video.live }?.let { rememberChat(it, model) }; var chatting by remember(video.id) { mutableStateOf(false) }
    var told by remember(video.id) { mutableStateOf(false) }
    // Back closes what lies over the page first, then the description, and only then puts the video away.
    BackHandler(model.open && !model.full && (talk != null || chatting || told)) { when { talk != null -> talk = null; chatting -> chatting = false; else -> told = false } }
    LaunchedEffect(video.id, chat != null) { if (chat != null && model.choices.on(WatchSwitch.ChatAuto)) chatting = true }
    val playing by remember(playback) { derivedStateOf { playback.state.watch && playback.state.playing } }
    KeepScreenOn(playing && PlaybackModes.watch)
    val feed = remember(video.id, details) { details?.related?.let { first -> model.feed("next:${video.id}") { token -> if (token == null) Result.success(first) else model.catalog.moreRelated(token) } } }
    LaunchedEffect(feed) { feed?.start() }
    val hidden = model.kept(emptySet()) { hidden(model.owner) }
    val sieve = model.choices.sieve(WatchIn.Next); LaunchedEffect(feed?.page, hidden, sieve) { model.suggested = feed?.page?.without(hidden)?.sifted(sieve)?.items.orEmpty().filterIsInstance<WatchVideo>() }
    val after = model.line.drop(model.line.indexOfFirst { it.id == video.id } + 1)
    if (model.full) { WatchFull(video, details, model, if (own) after else feed?.page?.without(hidden)?.sifted(sieve)?.items.orEmpty().filterIsInstance<WatchVideo>()); return }
    Column(Modifier.fillMaxSize().background(WatchLook.ground).blockTouchesBelow().statusBarsPadding().testTag("watch_video").semantics { paneTitle = video.title }) {
        Picture(video, model, onOptions = { options = true })
        val list = rememberLazyListState(); LaunchedEffect(video.id) { list.scrollToItem(0) }
        feed?.let { LoadsMore(list, it) }
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize().testTag("watch_details"), list, contentPadding = PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.under)) {
                if (own) { serverBelow(film, model.line, video, model) { model.playLine(model.line, it) }; return@LazyColumn }
                item("about") { About(video, details, model, told, { told = it }) { playback.seekTo(it * 1000L) } }
                item("channel") { ChannelLine(video, details, model, nav) }
                item("actions") { Actions(video, details, model) { options = true } }
                if (chat != null) item("chat") { ChatPreview(chat) { chatting = true } }
                details?.comments?.takeIf { model.choices.on(WatchSwitch.Comments) }?.let { token -> item("comments") { TalkPreview(token, model, model.choices.on(WatchSwitch.CommentsBrief)) { talk = token } } }
                val next = feed?.page?.without(hidden)?.sifted(sieve)?.items.orEmpty().filter { it !is WatchShort }
                if (failed != null && details == null) item("failed") { ContentProblem(failed?.message, { tries++ }, Modifier.padding(horizontal = WatchLook.edge)) }
                else if (details == null) item("waiting") { WatchRowsWaiting() }
                else if (next.isNotEmpty()) { item("next") { WatchHeading(string(R.string.watch_up_next), "watch_up_next") }; items(next, { it.key }) { WatchAny(it, model, nav, onMenu, small = true) } }
                feed?.let { watchTail(it) }
            }
            val motion = LocalMotionPolicy.current
            androidx.compose.animation.AnimatedVisibility(talk != null, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) {
                var kept by remember { mutableStateOf("") }; talk?.let { kept = it }; if (kept.isNotEmpty()) WatchTalk(kept, model, nav) { talk = null } }
            androidx.compose.animation.AnimatedVisibility(chatting && chat != null, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) { chat?.let { WatchChat(it, model, nav) { chatting = false } } }
        }
    }
    if (options) OptionsSheet(model, video) { options = false }
}

/** Every episode of [series], or nothing when the server does not answer. */
private suspend fun com.musicglass.personal.jellyfin.JellyfinVideos.after(series: String) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { episodes(series) }.getOrDefault(emptyList()) }.map { it.asVideo() }
/** What the server says of [id]; null when it does not answer. */
private suspend fun about(videos: com.musicglass.personal.jellyfin.JellyfinVideos, id: String) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { videos.one(com.musicglass.personal.jellyfin.JellyfinId.of(id)!!.item) }.getOrNull() }

private const val CONTROLS_MS = 3_000L

/**
 * The picture with its controls. One tap shows or hides them, a double tap at the sides skips ten seconds, and holding
 * plays at twice the speed. Swiping up opens it in full screen, swiping down shrinks it to the bar.
 */
@Composable private fun Picture(video: WatchVideo, model: WatchModel, onOptions: () -> Unit) {
    val playback = model.playback; val motion = LocalMotionPolicy.current
    val mine by remember(playback, video.id) { derivedStateOf { playback.state.mediaId == mediaIdOf(video.id) } }
    val wants by remember(playback, video.id) { derivedStateOf { mine && playback.state.wantsPlayback } }
    val status by remember(playback) { derivedStateOf { playback.state.playback.status } }
    // Until the video itself plays, the player still holds what played before it.
    val length by remember(playback, video.id) { derivedStateOf { if (playback.state.mediaId == mediaIdOf(video.id)) playback.state.durationMs else 0L } }
    val waiting = model.starting || (mine && wants && status in setOf(PlaybackStatus.Resolving, PlaybackStatus.Buffering, PlaybackStatus.Recovering))
    val ended = mine && status == PlaybackStatus.Ended
    var controls by remember(video.id) { mutableStateOf(false) }; var touched by remember { mutableIntStateOf(0) }
    var scrub by remember(video.id) { mutableStateOf<Long?>(null) }
    LaunchedEffect(controls, touched, wants, scrub) { if (controls && wants && scrub == null) { delay(CONTROLS_MS); controls = false } }
    val step = model.choices.pick(WatchPick.DoubleTap) * 1000L; fun skip(by: Long) { uiHaptic(if (by > 0) HapticCue.Skip else HapticCue.SkipBack); playback.seekTo((playback.positionMs + by).coerceIn(0, (length - 500).coerceAtLeast(0))) }
    var fast by remember { mutableStateOf(false) }
    val came = pictureCame(playback, mediaIdOf(video.id), mine && PlaybackModes.picture)
    Box(Modifier.fillMaxWidth().aspectRatio(WIDE).background(Color.Black).testTag("watch_picture")
        .pointerInput(video.id) { var moved = 0f; detectVerticalDragGestures(onDragStart = { moved = 0f }, onDragEnd = { if (moved < -WatchLook.flick.toPx()) { if (model.choices.on(WatchSwitch.UpOpens)) model.full = true } else if (moved > WatchLook.flick.toPx()) model.open = false }) { change, by -> moved += by; change.consume() } }
        .pointerInput(video.id, length, step) { detectTapGestures(onTap = { controls = !controls; touched++ }, onDoubleTap = { at -> if (video.live) Unit else if (at.x < size.width / 3f) skip(-step) else if (at.x > size.width * 2 / 3f) skip(step) else { playback.toggle() } },
            onLongPress = { if (!video.live && playback.state.playing) { fast = true; uiHaptic(HapticCue.Threshold) } }, onPress = { tryAwaitRelease(); fast = false }) }) {
        if (mine && PlaybackModes.watch && !LocalFloats.current) NativeSongVideo(playback, Modifier.fillMaxSize())
        if (!came) WatchStill(video.id, Modifier.fillMaxSize())
        FastWhile(fast, playback, model.choices.pick(WatchPick.Fast) / 100f)
        AnimatedVisibility(controls || ended || !wants && !waiting, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .38f))) {
                Over(Icons.Rounded.KeyboardArrowDown, string(R.string.watch_shrink), "watch_shrink", Modifier.align(Alignment.TopStart)) { model.open = false }
                Over(Icons.Rounded.Tune, string(R.string.watch_options), "watch_options", Modifier.align(Alignment.TopEnd), onOptions)
                if (!waiting) Box(Modifier.align(Alignment.Center).size(WatchLook.bigPlay).clip(CircleShape).background(Color.Black.copy(alpha = .45f)).clickable(role = Role.Button) {
                    touched++; uiHaptic(if (wants) HapticCue.Pause else HapticCue.Play); if (ended) { playback.seekTo(0); playback.resume() } else if (!mine) model.play(video) else playback.toggle() }.testTag("watch_play"), contentAlignment = Alignment.Center) {
                    Icon(if (ended) Icons.Rounded.Replay else if (wants) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (ended) R.string.watch_replay else if (wants) R.string.pause else R.string.play), tint = Color.White, modifier = Modifier.size(WatchLook.bigPlayIcon)) }
                if (!video.live && length > 0) Clock(playback, length, model.skipper?.takeIf { model.choices.on(WatchSwitch.PartsLength) }?.lengthWithout(length), { scrub }, Modifier.align(Alignment.BottomStart))
                Over(Icons.Rounded.Fullscreen, string(R.string.watch_full_screen), "watch_full", Modifier.align(Alignment.BottomEnd).padding(bottom = WatchLook.gap)) { model.full = true }
            }
        }
        if (model.failed) Text(string(R.string.watch_could_not_play), color = Color.White, style = WatchLook.small, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = WatchLook.touch).padding(top = WatchLook.bigPlay * 2).testTag("watch_failed"))
        if (waiting) CircularProgressIndicator(Modifier.align(Alignment.Center).size(WatchLook.bigPlayIcon), color = Color.White, strokeWidth = WatchLook.line)
        if (fast) Box(Modifier.align(Alignment.TopCenter).padding(WatchLook.gap).clip(CircleShape).background(WatchLook.badge).padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.badgePadH)) { Text(string(R.string.watch_fast_x, speedWords(model.choices.pick(WatchPick.Fast))), color = Color.White, style = WatchLook.length) }
        if (mine && model.choices.on(WatchSwitch.Facts)) WatchFacts(playback, video.id, Modifier.align(Alignment.TopStart).padding(top = WatchLook.touch, start = WatchLook.badgeEdge))
        SkipButton(model.skipper, playback, Modifier.align(Alignment.BottomEnd).padding(end = WatchLook.badgeEdge, bottom = WatchLook.touch))
        if (!video.live && length > 0) SeekLine(playback, length, model.skipper?.marks.orEmpty(), controls, { scrub }, { scrub = it; touched++ }, { scrub?.let(playback::seekTo); scrub = null })
    }
}
/** Twice the speed for as long as the finger is down, then what it was. */
@Composable internal fun FastWhile(fast: Boolean, playback: PlaybackGateway, speed: Float) { var before by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(fast) { if (fast) { before = playback.state.speed; playback.setPlaybackSpeed(speed) } else before?.let { playback.setPlaybackSpeed(it); before = null } } }
@Composable private fun Over(icon: ImageVector, label: String, tag: String, modifier: Modifier, onClick: () -> Unit) = Box(modifier.size(WatchLook.touch).clip(CircleShape).clickable(role = Role.Button, onClick = hapticClick(onClick)).testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(WatchLook.menuIcon)) }
/** The clock ticks alone: only its own words are drawn again. */
@Composable private fun Clock(playback: PlaybackGateway, length: Long, without: Long?, scrub: () -> Long?, modifier: Modifier) {
    val at by remember(playback) { derivedStateOf { ((scrub() ?: playback.positionMs) / 1000).toInt() } }
    Text("${clock(at)} / ${clock((length / 1000).toInt())}" + if (without != null && without < length) " (${clock((without / 1000).toInt())})" else "", color = Color.White, style = WatchLook.length, modifier = modifier.padding(start = WatchLook.badgeEdge, bottom = WatchLook.under).testTag("watch_clock"))
}

/** The line along the lower edge; a finger on it moves the video, and with the controls up it has a dot. */
@Composable private fun BoxScope.SeekLine(playback: PlaybackGateway, length: Long, marks: List<BarMark>, grown: Boolean, scrub: () -> Long?, onScrub: (Long) -> Unit, onDone: () -> Unit) {
    val name = string(R.string.position); val second by remember(playback) { derivedStateOf { playback.positionMs / 1000 } }
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(if (grown) WatchLook.seekTouch else WatchLook.line).then(if (!grown) Modifier else Modifier.pointerInput(length) { awaitEachGesture {
        val down = awaitFirstDown(); fun at(x: Float) = (length * (x / size.width).coerceIn(0f, 1f)).toLong()
        down.consume(); onScrub(at(down.position.x)); horizontalDrag(down.id) { onScrub(at(it.position.x)); it.consume() }; onDone() } })
        .semantics { contentDescription = name; progressBarRangeInfo = ProgressBarRangeInfo((second * 1000f).coerceAtMost(length.toFloat()), 0f..length.toFloat()); setProgress { playback.seekTo(it.toLong()); true } }.testTag("watch_seek").drawBehind {
            val high = WatchLook.line.toPx() * if (scrub() != null) 2f else 1f; val top = size.height - high
            fun line(part: Float, color: Color) = drawRect(color, Offset(0f, top), Size(size.width * part.coerceIn(0f, 1f), high))
            line(1f, Color.White.copy(alpha = .28f)); line(playback.bufferedMs.toFloat() / length, Color.White.copy(alpha = .3f))
            val at = (scrub() ?: playback.positionMs).toFloat() / length; line(at, WatchLook.accent)
            marks.forEach { mark -> val from = size.width * (mark.startMs.toFloat() / length).coerceIn(0f, 1f); drawRect(mark.color, Offset(from, top), Size((size.width * ((mark.endMs - mark.startMs).toFloat() / length)).coerceIn(high, size.width), high)) }
            if (grown) drawCircle(WatchLook.accent, WatchLook.seekDot.toPx(), Offset((size.width * at).coerceIn(WatchLook.seekDot.toPx(), size.width - WatchLook.seekDot.toPx()), size.height - WatchLook.seekDot.toPx()))
        })
}

/** The title and what is known of it; a tap opens the description and the chapters. */
@Composable private fun About(video: WatchVideo, details: WatchDetails?, model: WatchModel, shown: Boolean, onShown: (Boolean) -> Unit, onSeek: (Int) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().animateContentSize().clickable(enabled = details != null, onClickLabel = string(R.string.watch_description), role = Role.Button) { uiHaptic(); onShown(!shown) }.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeEdge).testTag("watch_about")) {
        Text(shownTitle(video.id, video.title), color = White, style = WatchLook.page, maxLines = if (shown) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }.testTag("watch_title"))
        val line = listOf(video.views, details?.date?.takeIf { shown && it.isNotBlank() } ?: video.age).filter { it.isNotBlank() }.joinToString(" · ")
        Row(Modifier.padding(top = WatchLook.badgePadV)) { Text(line, color = WatchLook.dim, style = WatchLook.small); if (details != null && !shown) Text("  " + string(R.string.watch_more), color = White, style = WatchLook.small) }
        if (shown && details != null) {
            if (details.description.isNotBlank()) SelectionContainer { Text(remember(details) { written(details.description, details.links, onSeek) { openWritten(context, it, model.choices.on(WatchSwitch.Straight)) } }, color = White.copy(alpha = .86f), style = WatchLook.body, modifier = Modifier.padding(top = WatchLook.badgeEdge)) }
            if (details.chapters.isNotEmpty()) { Text(string(R.string.watch_chapters), color = White, style = WatchLook.heading, modifier = Modifier.padding(top = WatchLook.edge, bottom = WatchLook.headingTop))
                details.chapters.forEach { chapter -> Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button) { uiHaptic(); onSeek(chapter.startSeconds) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
                    Text(clock(chapter.startSeconds), color = WatchLook.accent, style = WatchLook.button); Text(chapter.title, color = White, style = WatchLook.body) } } }
        }
    }
}

@Composable private fun ChannelLine(video: WatchVideo, details: WatchDetails?, model: WatchModel, nav: WatchNav) {
    val channel = details?.channel ?: video.channelId?.let { WatchChannel(it, video.channel, video.avatar) } ?: return
    WatchChannelRow(channel, { model.open = false; nav.open(WatchRoute.Channel(it.id, it.name)) }) { FollowButton(channel, model) }
}
/** Signed out, following is kept on the phone. Signed in it is the account's; leaving a channel is asked about once more. */
@Composable internal fun FollowButton(channel: WatchChannel, model: WatchModel) {
    var sure by remember(channel.id) { mutableStateOf(false) }
    if (model.signedIn) { val on = model.mine.follows[channel.id] ?: channel.subscribed ?: return
        if (!watchActs) { if (on) Text(string(R.string.watch_subscribed), color = WatchLook.dim, style = WatchLook.button); return }
        FollowPill(on) { if (on) sure = true else model.mine.follow(channel, true) }
        if (sure) GlassSheet({ sure = false }) { Text(string(R.string.watch_unsubscribe_x, channel.name), color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap)); WatchMenuRow(null, string(R.string.watch_unsubscribe), "watch_unfollow") { sure = false; model.mine.follow(channel, false) }; Box(Modifier.size(WatchLook.gap)) }
        return }
    val followed = model.kept(null as Set<String>?) { followed(model.owner).mapTo(HashSet()) { it.id } } ?: return
    val on = channel.id in followed
    FollowPill(on) { model.change { if (on) unfollow(model.owner, channel.id) else follow(model.owner, channel, System.currentTimeMillis()) } }
}
@Composable private fun FollowPill(on: Boolean, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(if (on) HapticCue.ToggleOff else HapticCue.ToggleOn); onClick() }.testTag("watch_follow"), contentAlignment = Alignment.Center) {
        Box(Modifier.height(WatchLook.chip).clip(CircleShape).background(if (on) WatchLook.soft else WatchLook.chosen).padding(horizontal = WatchLook.edge), contentAlignment = Alignment.Center) { Text(string(if (on) R.string.watch_subscribed else R.string.watch_subscribe), color = if (on) White else WatchLook.onChosen, style = WatchLook.button) } }
}

@Composable private fun Actions(video: WatchVideo, details: WatchDetails?, model: WatchModel, onOptions: () -> Unit) {
    val context = LocalContext.current; var timer by remember { mutableStateOf(false) }
    if (timer) SleepTimerDialog(model.playback) { timer = false }
    // A plain row, for a lazy one would leave the likes, which come later, out of sight to the left.
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.badgeEdge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        val votes = model.votes; val rates = watchActs; val rating = model.mine.rating(details)
        fun rate(to: Rating) { if (!model.signedIn) model.notice(string(R.string.watch_sign_in_like)) else if (details != null) model.mine.rate(details, if (rating == to) Rating.None else to) }
        (details?.likes?.ifBlank { null } ?: votes?.likes?.takeIf { details != null && it > 0 && model.choices.on(WatchSwitch.LikesGuessed) }?.let { "~" + shortNumber(it) }).let { likes -> if (likes != null || rates && details != null) Action(Icons.Rounded.ThumbUp, likes ?: string(R.string.watch_like), "watch_likes", chosen = rating == Rating.Up, spoken = if (likes == null) string(R.string.watch_like) else string(R.string.watch_likes_x, likes), onClick = if (rates) ({ rate(Rating.Up) }) else null) }
        votes?.dislikes.let { count -> val about = if (count == null) string(R.string.watch_dislike) else details?.likes?.takeIf { model.choices.on(WatchSwitch.DislikesPart) }?.let { dislikedPart(it, count) } ?: ("~" + shortNumber(count))
            if (count != null || rates && details != null) Action(Icons.Rounded.ThumbDown, about, "watch_dislikes", chosen = rating == Rating.Down, spoken = if (count == null) about else string(R.string.watch_dislikes_x, shortNumber(count)), onClick = if (rates) ({ rate(Rating.Down) }) else null) }
        Action(Icons.Rounded.Share, string(R.string.share), "watch_share") { shareVideo(context, video.id, video.title) }
        if (watchActs || !model.signedIn) Action(Icons.Rounded.Add, string(R.string.watch_save), "watch_save") { model.saving = details?.video?.copy(seconds = maxOf(video.seconds, details.video.seconds)) ?: video }
        if (!video.live) WatchKeepAction(video, model) { icon, words, tag, onClick -> Action(icon, words, tag, onClick = onClick) }
        Action(Icons.Rounded.Headphones, string(R.string.watch_sound_only), "watch_sound", chosen = !PlaybackModes.watch) { PlaybackModes.watch = !PlaybackModes.watch }
        Action(Icons.Rounded.Bedtime, string(R.string.sleep_timer), "watch_timer") { timer = true }
        Action(Icons.Rounded.Tune, string(R.string.watch_options), "watch_more_options", onClick = onOptions)
    }
}
@Composable private fun Action(icon: ImageVector, label: String, tag: String, chosen: Boolean = false, spoken: String = label, onClick: (() -> Unit)?) {
    Row(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = hapticClick(onClick))).semantics(mergeDescendants = true) { contentDescription = spoken }.testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.height(WatchLook.chip).clip(CircleShape).background(if (chosen) WatchLook.chosen else WatchLook.soft).padding(horizontal = WatchLook.chipEdge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) {
            val ink = if (chosen) WatchLook.onChosen else White; Icon(icon, null, tint = ink, modifier = Modifier.size(WatchLook.card)); Text(label, color = ink, style = WatchLook.button) } }
}

/** The first comment, and the way to the rest. */
@Composable private fun TalkPreview(token: String, model: WatchModel, brief: Boolean, onOpen: () -> Unit) {
    var first by remember(token) { mutableStateOf<WatchComments?>(null) }
    LaunchedEffect(token) { first = model.catalog.comments(token).getOrNull() }
    val comments = first ?: return; val top = comments.list.firstOrNull() ?: return
    Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap).clip(RoundedCornerShape(WatchLook.card)).background(WatchLook.soft).clickable(role = Role.Button) { uiHaptic(); onOpen() }.padding(WatchLook.chipEdge).testTag("watch_comments")) {
        Text(listOf(string(R.string.watch_comments), comments.count).filter { it.isNotBlank() }.joinToString("  "), color = White, style = WatchLook.button)
        if (brief) Row(Modifier.padding(top = WatchLook.gap), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { WatchFace(top.avatar, top.author, WatchLook.menuIcon); Text(top.text, color = White.copy(alpha = .86f), style = WatchLook.small, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

/** Quality, speed, captions, sleep timer, sound only and repeat, in one place. */
@Composable internal fun OptionsSheet(model: WatchModel, video: WatchVideo, onClose: () -> Unit) {
    val playback = model.playback; var speed by remember { mutableStateOf(false) }; var timer by remember { mutableStateOf(false) }; var quality by remember { mutableStateOf(false) }; var words by remember { mutableStateOf(false) }
    if (speed) { PlaybackSpeedDialog(playback) { model.pickedSpeed(playback.state.speed); speed = false; onClose() }; return }
    if (timer) { SleepTimerDialog(playback) { timer = false; onClose() }; return }
    GlassSheet(onClose) {
        if (quality) VideoQuality.entries.forEach { one -> WatchMenuRow(Icons.Rounded.HighQuality, string(one.labelRes), "watch_quality:${one.key}", if (PlaybackModes.quality == one) "✓" else "") { PlaybackModes.quality = one; onClose() } }
        else if (words) WordChoices(video, model, onClose)
        else {
            // The file of the user's own server plays as it is.
            if (!ownServer(video.id)) WatchMenuRow(Icons.Rounded.HighQuality, string(R.string.fs_quality), "watch_option_quality", string(PlaybackModes.quality.labelRes)) { quality = true }
            if (!video.live) WatchMenuRow(Icons.Rounded.Speed, string(R.string.playback_speed), "watch_option_speed", playbackSpeedLabel(playback.state.speed)) { speed = true }
            WatchMenuRow(Icons.Rounded.ClosedCaption, string(R.string.fs_captions), "watch_option_captions", string(if (PlaybackModes.captions) R.string.watch_on else R.string.watch_off)) { words = true }
            WatchMenuRow(Icons.Rounded.Bedtime, string(R.string.sleep_timer), "watch_option_timer") { timer = true }
            WatchMenuRow(Icons.Rounded.Headphones, string(R.string.watch_sound_only), "watch_option_sound", string(if (PlaybackModes.watch) R.string.watch_off else R.string.watch_on)) { PlaybackModes.watch = !PlaybackModes.watch; onClose() }
            val repeats = playback.state.repeat
            WatchMenuRow(Icons.Rounded.Repeat, string(R.string.watch_repeat), "watch_option_repeat", string(if (repeats == androidx.media3.common.Player.REPEAT_MODE_OFF) R.string.watch_off else R.string.watch_on)) {
                // Off, all, one, off: with a single video both of the others repeat it.
                playback.cycleRepeat(); if (repeats == androidx.media3.common.Player.REPEAT_MODE_ALL) playback.cycleRepeat() }
        }
        Box(Modifier.height(WatchLook.gap))
    }
}
