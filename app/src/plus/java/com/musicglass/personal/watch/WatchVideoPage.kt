package com.musicglass.personal.watch

import com.musicglass.personal.watchedMost
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import com.musicglass.personal.uiHaptic
import com.musicglass.personal.HapticCue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.unit.Dp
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
import androidx.compose.ui.input.pointer.changedToUp
import com.musicglass.personal.quantity
import androidx.compose.runtime.key
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.width

/** Which sheet lies over the page of a video. */
internal enum class Laid { About, Talk, Chat, Line, Transcript, Ask }

/**
 * Everything about the video that plays, under its picture, which stands over the first [below] of it. [moves] is what the
 * page does while it grows out of the bar or goes back into it. [side]: on a wide screen, the part of it beside the
 * picture, where what comes next, the comments and the chat have their place; 0 where there is none. [pulls] and [sinks]: the way
 * to full screen, under a finger that pulls the page down and for all of the page.
 */
@Composable internal fun WatchVideoPage(model: WatchModel, nav: WatchNav, below: Dp, side: Dp, pulls: NestedScrollConnection?, sinks: Modifier, moves: Modifier, onOptions: () -> Unit, onMenu: (WatchVideo) -> Unit) {
    val video = model.video ?: return; val playback = model.playback; val motion = LocalMotionPolicy.current
    var laid by remember(video.id) { mutableStateOf<Laid?>(null) }; var talkPart by remember(video.id) { mutableStateOf(TalkPart.Comments) }
    // The page is put together anew each time the video grows out of the bar; what it knew is still true.
    var details by remember(video.id) { mutableStateOf(model.known?.takeIf { it.video.id == video.id }) }; var failed by remember(video.id) { mutableStateOf<Throwable?>(null) }; var tries by remember(video.id) { mutableIntStateOf(0) }
    val own = ownServer(video.id); var film by remember(video.id) { mutableStateOf<com.musicglass.personal.jellyfin.JellyfinFilm?>(null) }; val videos = serverVideos()
    if (own) LaunchedEffect(video.id, videos) { if (video.live) return@LaunchedEffect; film = videos?.let { about(it, video.id) }; film?.seriesId?.let { series -> if (model.line.isEmpty()) model.follow(videos!!.after(series)) } }
    else LaunchedEffect(video.id, tries, video.title, video.views.isBlank()) { val had = details; if (had != null) { if (video.title != had.video.title || video.views.isBlank() && had.video.views.isNotBlank()) model.learned(had); return@LaunchedEffect }; failed = null; model.catalog.details(video.id).onSuccess { details = it; model.known = it; model.learned(it) }.onFailure { failed = it } }
    val chat = details?.chat?.takeIf { video.live }?.let { rememberChat(it, model, details?.channel?.id ?: video.channelId, video.id) }
        ?: details?.replay?.takeIf { !video.live && !own }?.let { rememberReplay(it, model, video.id, laid == Laid.Chat) }
    LaunchedEffect(chat, video.id) { model.tools.chatAlong = chat?.takeIf { !it.replay }?.let { ChatAlong(it, video) } }
    val ask = details?.takeIf { !video.live && !video.upcoming && !own }?.let(model::ask)
    var lyrics by remember(video.id) { mutableStateOf(false) }; val songWords = rememberSongWords(model, video, !own && !video.live && model.choices.on(WatchSwitch.Lyrics) && musicKind(model, video).music); if (lyrics && songWords != null) LyricSheet(model, songWords) { lyrics = false }
    LaunchedEffect(model.asksParts) { if (model.asksParts) { model.asksParts = false; if (details != null) laid = Laid.About } }
    LaunchedEffect(video.id, chat != null) { if (chat != null && !chat.replay && model.choices.on(WatchSwitch.ChatAuto)) laid = Laid.Chat }
    // An answer to one's comment was tapped in the inbox: the comments come up with the page, once.
    LaunchedEffect(details, model.asksTalk) { val known = details; if (model.asksTalk && known != null) { model.asksTalk = false; if (known.comments != null) { talkPart = TalkPart.Comments; laid = Laid.Talk } } }
    // The topics YouTube offers over what comes next, to who is signed in; one of them brings a list of its own.
    val topics = details?.related?.topics.orEmpty().filter { it.token != null || it.selected }; var topic by remember(video.id) { mutableStateOf<WatchTopic?>(null) }
    val feed = remember(video.id, details, topic) { topic?.token?.let { first -> model.feed("next:${video.id}:${topic?.title}") { token -> model.catalog.moreRelated(token ?: first) } } ?: details?.related?.let { first -> model.feed("next:${video.id}") { token -> if (token == null) Result.success(first) else model.catalog.moreRelated(token) } } }
    LaunchedEffect(feed) { feed?.start() }
    val hidden = model.kept(emptySet()) { hidden(model.owner) }
    val sieve = model.choices.sieve(WatchIn.Next); val quiet = model.choices.focusing; val next = remember(feed?.page, hidden, sieve, quiet) { feed?.page?.takeIf { !quiet }?.without(hidden)?.sifted(sieve)?.items.orEmpty() }
    LaunchedEffect(next) { model.suggests(next.filterIsInstance<WatchVideo>()) }
    // Another video on the same page comes in as a page does.
    val fresh = remember(video.id) { Animatable(0f) }; LaunchedEffect(fresh) { fresh.animateTo(1f, GlassMotion.timed(GlassMotion.screenMs, motion)) }
    val glow = rememberGlow(model, model.open && !model.full && PlaybackModes.picture)
    CompositionLocalProvider(LocalGlow provides glow) { Box(Modifier.fillMaxSize().then(sinks)) {
        Box(Modifier.fillMaxSize().background(WatchLook.ground).padding(top = below).glows(glow).calmsGlow(glow))
        Box(Modifier.fillMaxSize().calmsGlow(glow)) {
            // Rows that scroll away and come back look as they were left.
            val list = rememberLazyListState(); val place = remember(video.id) { ScrollState(0) }; LaunchedEffect(video.id) { list.scrollToItem(0) }
            // The bar of a tool and a second video come in above everything else: the page goes up to them, or nobody would see them.
            val above = model.tools.strip != null || model.twin.of != null; LaunchedEffect(above) { if (above) { if (motion.reduced) list.scrollToItem(0) else list.animateScrollToItem(0) } }
            val two = side > below * 0; val beside = rememberLazyListState(); feed?.let { LoadsMore(if (two) beside else list, it) }
            // The topics stand over what comes next. Once they reach the picture they stay there, and the list ends below them.
            val moved by remember(list) { derivedStateOf { list.layoutInfo.visibleItemsInfo.let { seen -> seen.firstOrNull { it.key == TOPICS_ROW }?.let { it.offset <= 0 } ?: (seen.firstOrNull()?.key.let { it != null && it !in OVER_TOPICS }) } } }; val named = topics.size > 1 && details != null && moved; val standing = animateFloatAsState(if (named) 1f else 0f, GlassMotion.timed(GlassMotion.selectionMs, motion), label = "topics"); val stood by remember(standing) { derivedStateOf { standing.value > 0f } }
            /** What comes next, under the video or beside it. */
            val rows = next.filter { it !is WatchShort }
            fun ahead(into: LazyListScope) = with(into) {
                if (topics.size > 1 && details != null) item(TOPICS_ROW) { Box(Modifier.padding(vertical = WatchLook.headingTop).graphicsLayer { alpha = 1f - standing.value }) { (topic ?: topics.firstOrNull { it.selected } ?: topics.first()).let { chosen -> WatchChips(topics, chosen, "watch_topics_row", { it.title }) { topic = it.takeIf { one -> !one.selected } } } } }
                items(rows, { it.key }) { Box(arrives()) { WatchAny(it, model, nav, onMenu) } }
                if (!quiet) feed?.let { watchTail(it) }
            }
            if (two) LazyColumn(Modifier.align(Alignment.TopEnd).width(side).fillMaxHeight().padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()).then(moves).testTag("watch_beside"), beside, contentPadding = PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.under)) { ahead(this) }
            LazyColumn(Modifier.fillMaxSize().padding(top = below, end = side).then(if (pulls != null) Modifier.nestedScroll(pulls) else Modifier).then(moves).drawWithContent { clipRect(top = WatchLook.touch.toPx() * standing.value) { this@drawWithContent.drawContent() } }.graphicsLayer { alpha = fresh.value; translationY = (1f - fresh.value) * WatchLook.under.toPx() }.testTag("watch_details"), list, contentPadding = PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.under)) {
                if (own) { serverBelow(film, model.line, video, model) { model.playLine(model.line, it) }; return@LazyColumn }
                if (model.tools.strip != null) item("tools") { ToolBar(model, Modifier.fillMaxWidth()) }
                if (model.twin.of != null) item("twin") { TwinPicture(model, Modifier.fillMaxWidth().aspectRatio(WIDE)) }
                details?.under?.help?.forEachIndexed { at, panel -> item("help:$at") { HelpCard(panel, model) } }
                item("about") { About(video, details, model) { laid = Laid.About } }
                if (model.clip?.videoId == video.id) item("clip") { ClipLine(model::wholeVideo) }
                item("actions") { Actions(video, details, model, nav, place, ask, { laid = Laid.Ask }, onOptions) }
                val sung = songWords; if (sung != null) item("lyrics") { Box(arrives()) { LyricStrip(model, sung) { lyrics = true } } }
                val at = model.line.indexOfFirst { it.id == video.id }; if (at >= 0 && model.line.size > 1) item("line") { LineCard(model, at) { laid = Laid.Line } }
                details?.products?.takeIf { it.isNotEmpty() }?.let { all -> item("products") { Box(arrives()) { ProductShelf(all, model) { nav.open(WatchRoute.More(WatchPageKind.Shop, video.id)) } } } }
                details?.tickets?.let { all -> item("tickets") { Box(arrives()) { TicketShelf(all, model) } } }
                if (chat != null) item("chat") { Box(arrives()) { ChatPreview(chat) { laid = Laid.Chat } } }
                details?.comments?.takeIf { model.choices.on(WatchSwitch.Comments) }?.let { token -> item("comments") { Box(arrives()) { details?.let { known -> TalkPreview(token, known, model, model.choices.on(WatchSwitch.CommentsBrief)) { talkPart = it; laid = Laid.Talk } } } } }
                if (failed != null && details == null) item("failed") { ContentProblem(failed?.message, { tries++ }, Modifier.padding(horizontal = WatchLook.edge)) }
                else if (details == null) item("waiting") { WatchWaiting(2) }
                if (!two) ahead(this)
            }
            if (stood) Box(Modifier.padding(top = below).graphicsLayer { alpha = standing.value }) { val chosen = topic ?: topics.firstOrNull { it.selected } ?: topics.firstOrNull(); if (chosen != null) WatchChips(topics, chosen, "watch_topics", { it.title }) { topic = it.takeIf { one -> !one.selected } } }
        }
        // The sheets come up as far as the picture, which plays on over them.
        Box((if (side > below * 0) Modifier.align(Alignment.TopEnd).width(side).fillMaxHeight().padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()) else Modifier.fillMaxSize().padding(top = below)).clipToBounds()) {
            WatchRise(laid == Laid.About, "watch_description", { laid = null }, Modifier.fillMaxSize()) { pulls -> details?.let { AboutSheet(video, it, model, nav, pulls, ask, { laid = Laid.Transcript }, { laid = null }, onMenu) { seconds -> playback.seekTo(seconds * 1000L) } } }
            details?.comments?.let { token -> WatchRise(laid == Laid.Talk, "watch_talk", { laid = null }, Modifier.fillMaxSize()) { pulls -> WatchTalk(token, model, nav, pulls, details, talkPart) { laid = null } } }
            WatchRise(laid == Laid.Transcript, "watch_transcript", { laid = null }, Modifier.fillMaxSize()) { pulls -> TranscriptSheet(video, model, pulls) { laid = null } }
            if (ask != null) WatchRise(laid == Laid.Ask, "watch_ask", { laid = null }, Modifier.fillMaxSize()) { pulls -> AskSheet(ask, model, pulls, { laid = null }) { seconds -> playback.seekTo(seconds * 1000L) } }
            WatchRise(laid == Laid.Line, "watch_line", { laid = null }, Modifier.fillMaxSize()) { pulls -> LineSheet(model, video, pulls, onMenu) { laid = null } }
            WatchRise(model.listening, "watch_listening_sheet", { model.listening = false }, Modifier.fillMaxSize()) { pulls -> ListeningControls(video, details, model, pulls) { model.listening = false } }
            if (chat != null) WatchRise(laid == Laid.Chat, "watch_chat", { laid = null }, Modifier.fillMaxSize()) { pulls -> WatchChat(chat, model, nav, pulls, video.views, details?.replay?.let { video to it }) { laid = null } }
        }
    } }
}
/** The row of topics, and what stands over it on the page. */
private const val TOPICS_ROW = "topics"; private val OVER_TOPICS = setOf("tools", "twin", "about", "clip", "actions", "lyrics", "line", "products", "tickets", "chat", "comments", "help:0", "help:1", "failed", "waiting")

/** The list the video was opened from: what it is called, how far along it is, and what comes next. */
@Composable private fun LineCard(model: WatchModel, at: Int, onOpen: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap).clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).clickable(role = Role.Button) { uiHaptic(); onOpen() }.padding(WatchLook.badgeEdge).testTag("watch_line_card"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
    Icon(WatchSigns.List, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon)); val after = model.line.getOrNull(at + 1)
    Column(Modifier.weight(1f)) { Text(if (after == null) string(R.string.watch_line_last) else string(R.string.watch_line_next_x, shownTitle(after.id, after.title)), color = White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(listOf(model.lineName.ifBlank { if (model.queued.isEmpty()) "" else string(R.string.watch_queue) }, "${at + 1}/${model.line.size}").filter { it.isNotBlank() }.joinToString(" · "), color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
/** Every episode of [series], or nothing when the server does not answer. */
private suspend fun com.musicglass.personal.jellyfin.JellyfinVideos.after(series: String) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { episodes(series) }.getOrDefault(emptyList()) }.map { it.asVideo() }
/** What the server says of [id]; null when it does not answer. */
private suspend fun about(videos: com.musicglass.personal.jellyfin.JellyfinVideos, id: String) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { videos.one(com.musicglass.personal.jellyfin.JellyfinId.of(id)!!.item) }.getOrNull() }

@Composable internal fun Over(icon: ImageVector, label: String, tag: String, modifier: Modifier, onClick: () -> Unit) = Box(modifier.size(WatchLook.touch).clip(CircleShape).clickable(role = Role.Button, onClick = hapticClick(onClick)).testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(WatchLook.menuIcon)) }
/** The line along the lower edge; a finger on it moves the video, also while the controls are away, and with them up it has a dot. */
@Composable internal fun BoxScope.SeekLine(playback: PlaybackGateway, length: Long, marks: List<BarMark>, chapters: List<WatchChapter>, heat: List<Float>, grown: Boolean, scrub: () -> Long?, onScrub: (Long) -> Unit, onDone: (moved: Boolean) -> Unit) {
    var home by remember { mutableStateOf<Long?>(null) }
    val shown by rememberUpdatedState(grown); val parts by rememberUpdatedState(chapters); val name = string(R.string.position); val second by remember(playback) { derivedStateOf { playback.positionMs / 1000 } }
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(if (grown) WatchLook.seekTouch else WatchLook.seekReach).then(Modifier.pointerInput(length) { awaitEachGesture {
        val down = awaitFirstDown(); fun at(x: Float) = (length * (x / size.width).coerceIn(0f, 1f)).toLong()
        // With the controls away a finger drawn along it moves it too, and so does a tap on the line itself. A pull is meant for the picture, as is a tap above the line.
        var tapped = false
        if (shown) down.consume() else if (awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } == null) {
            val up = currentEvent.changes.firstOrNull { it.id == down.id }?.takeIf { it.changedToUp() } ?: return@awaitEachGesture
            if (down.position.y < size.height - WatchLook.seekTouch.toPx() || up.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) return@awaitEachGesture
            up.consume(); tapped = true }
        // Each chapter the finger passes is felt.
        // Near where the video was when the finger came down, and near the start of a chapter, it is held at just that place.
        val snap = SeekSnap(playback.positionMs, (length * SNAP_PART).toLong(), parts.map { it.startSeconds * 1000L }); home = snap.homeMs
        var part = -1; fun move(x: Float) { var held = false; val to = snap.place(at(x)) { held = true; uiHaptic(HapticCue.Threshold) }; val now = parts.indexOfLast { it.startSeconds * 1000L <= to }; if (part >= 0 && now != part && !held) uiHaptic(HapticCue.Mark); part = now; onScrub(to) }
        move(down.position.x); if (!tapped) horizontalDrag(down.id) { move(it.position.x); it.consume() }; home = null; onDone(!snap.held) } })
        .semantics { contentDescription = name; progressBarRangeInfo = ProgressBarRangeInfo((second * 1000f).coerceAtMost(length.toFloat()), 0f..length.toFloat()); setProgress { playback.seekTo(it.toLong()); true } }.testTag("watch_seek").drawBehind {
            val high = if (scrub() != null) WatchLook.line.toPx() * 2 else if (grown) WatchLook.line.toPx() else WatchLook.badgePadV.toPx(); val top = size.height - high
            if (scrub() != null) watchedMost(heat, top, WatchLook.pairHigh.toPx())
            fun line(part: Float, color: Color) = drawRect(color, Offset(0f, top), Size(size.width * part.coerceIn(0f, 1f), high))
            line(1f, Color.White.copy(alpha = .28f)); line(playback.bufferedMs.toFloat() / length, Color.White.copy(alpha = .3f))
            val at = (scrub() ?: playback.positionMs).toFloat() / length; line(at, if (grown) WatchLook.accent else Color.White.copy(alpha = .85f))
            chapters.drop(1).forEach { drawRect(Color.Black, Offset(size.width * (it.startSeconds * 1000f / length).coerceIn(0f, 1f), top), Size(WatchLook.badgePadV.toPx(), high)) }
            marks.forEach { mark -> val from = size.width * (mark.startMs.toFloat() / length).coerceIn(0f, 1f); drawRect(mark.color, Offset(from, top), Size((size.width * ((mark.endMs - mark.startMs).toFloat() / length)).coerceIn(high, size.width), high)) }
            home?.takeIf { scrub() != null }?.let { val wide = WatchLook.badgePadV.toPx(); drawRect(Color.White, Offset(size.width * (it.toFloat() / length).coerceIn(0f, 1f) - wide / 2, top - high), Size(wide, high * 2)) }
            if (grown) drawCircle(WatchLook.accent, WatchLook.seekDot.toPx(), Offset(size.width * at.coerceIn(0f, 1f), size.height - high / 2))
        })
}

/** The little pictures of [video], fetched once they are [wanted]; null until then and where there are none. */
@Composable internal fun rememberFrames(model: WatchModel, video: WatchVideo, lengthMs: Long, wanted: Boolean): EpisodeFilm? { val store = model.provider.films
    var film by remember(video.id) { mutableStateOf(store.known(video.id)) }
    LaunchedEffect(video.id, wanted, lengthMs > 0) { if (wanted && film == null && lengthMs > 0 && !video.live && !ownServer(video.id)) film = store.film(video.id, lengthMs) }
    return film?.takeIf { !it.still } }

/** Where the finger is: the picture of that moment, its time, and the chapter it lies in. It goes along with the finger. */
@Composable internal fun BoxScope.ScrubLook(film: EpisodeFilm?, at: Long, length: Long, chapters: List<WatchChapter>) = Column(Modifier.align(Alignment.BottomStart).layout { part, limits -> val placed = part.measure(limits.copy(minWidth = 0, minHeight = 0)); val room = limits.maxWidth - placed.width
        layout(limits.maxWidth, placed.height) { placed.placeRelative((limits.maxWidth * (at.toFloat() / length) - placed.width / 2f).toInt().coerceIn(0, room.coerceAtLeast(0)), 0) } }.padding(horizontal = WatchLook.gap).padding(bottom = WatchLook.seekTouch + WatchLook.gap).testTag("watch_scrub_look"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(WatchLook.badgePadV)) {
    if (film != null) Box(Modifier.size(RiffFullPlayer.previewWidth, RiffFullPlayer.previewHeight).clip(RoundedCornerShape(WatchLook.miniPictureCorner)).background(Color.Black)) { FilmPicture(film, length, "watch_scrub_picture") { at } }
    val chapter = chapters.lastOrNull { it.startSeconds * 1000L <= at }?.title.orEmpty()
    Column(Modifier.clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.badge).padding(horizontal = WatchLook.badgeRise, vertical = WatchLook.badgePadV), horizontalAlignment = Alignment.CenterHorizontally) { Text(clock((at / 1000).toInt()), color = Color.White, style = WatchLook.length)
        if (chapter.isNotBlank()) Text(chapter, color = Color.White, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = RiffFullPlayer.previewWidth)) }
}

private val HASH = Regex("(?<!\\S)#[\\p{L}\\p{N}_]+")
/** The title, who made it and what is known of it; a tap brings up the description and the chapters. */
@Composable private fun About(video: WatchVideo, details: WatchDetails?, model: WatchModel, onOpen: () -> Unit) =
    Column(Modifier.fillMaxWidth().clickable(enabled = details != null, onClickLabel = string(R.string.watch_description), role = Role.Button) { uiHaptic(); onOpen() }.padding(horizontal = WatchLook.edge).padding(top = WatchLook.badgeEdge, bottom = WatchLook.badgePadV).testTag("watch_about")) {
        val context = LocalContext.current; FadingLine(taggedTitle(shownTitle(video.id, video.title)), WatchLook.page, Modifier.fillMaxWidth().semantics { heading() }.testTag("watch_title"))
        val maker = details?.channel?.handle?.ifBlank { null } ?: video.channel.ifBlank { details?.channel?.name.orEmpty() }; val hash = remember(details) { details?.description?.let { HASH.find(it)?.value }.orEmpty() }
        Row(Modifier.padding(top = WatchLook.badgePadH), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
            if (maker.isNotBlank()) Text(maker, color = White, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).then(makers(video, details).singleOrNull()?.let { Modifier.nameToChannel(it.id, it.name) } ?: Modifier).testTag("watch_maker")); if (details?.channel?.verified == true) WatchKnown()
            Text(listOf(viewsNow(video, model), if (video.startsAt > 0) whenOf(video) else shortAge(video.age)).filter { it.isNotBlank() }.joinToString("  "), color = WatchLook.dim, style = WatchLook.small, maxLines = 1)
            if (hash.isNotEmpty()) Text(hash, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(.4f, fill = false).clickable(role = Role.Button) { uiHaptic(); openWritten(context, hashtagUrl(hash.drop(1)), false) }.testTag("watch_hashtag")); if (details != null) Text(string(R.string.watch_more_dots), color = White, style = WatchLook.small, maxLines = 1) }
    }

/** What its maker wrote, with the numbers in front and the chapters after it. */
@Composable private fun ColumnScope.AboutSheet(video: WatchVideo, details: WatchDetails, model: WatchModel, nav: WatchNav, pulls: Modifier, ask: VideoAsk?, onTranscript: () -> Unit, onClose: () -> Unit, onMenu: (WatchVideo) -> Unit, onSeek: (Int) -> Unit) {
    val context = LocalContext.current
    SheetHeading(shownTitle(video.id, video.title), "watch_description_close", pulls, onClose)
    LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("watch_description_text"), contentPadding = PaddingValues(start = WatchLook.edge, end = WatchLook.edge, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.under)) {
        item("facts") { Row(Modifier.fillMaxWidth().padding(vertical = WatchLook.edge), horizontalArrangement = Arrangement.SpaceEvenly) {
            fun words(line: String) = line.trim().split(' ', limit = 2)
            ratedCounts(details, null, model.mine.rating(details)).likes.takeIf { it.isNotBlank() }?.let { Fact(it, string(R.string.watch_likes)) }
            video.views.takeIf { it.isNotBlank() }?.let { val said = words(it); Fact(said[0], said.getOrElse(1) { "" }) }
            details.date.ifBlank { video.age }.takeIf { it.isNotBlank() }?.let { day -> val cut = day.lastIndexOf(", "); if (cut > 0) Fact(day.take(cut), day.drop(cut + 2)) else Fact(day, "") } } }
        if (ask != null && ask.summary.isNotBlank()) item("summary") { SummaryCard(ask.summary, Modifier.padding(bottom = WatchLook.gap)) }
        if (details.description.isNotBlank()) item("text") { Written(details, onSeek) { openWritten(context, it, model.choices.on(WatchSwitch.Straight)) } }
        items(details.notes) { note -> NoteCard(note) { openWritten(context, it, model.choices.on(WatchSwitch.Straight)) } }
        if (details.chapters.isNotEmpty()) { item("chapters") { SheetPart(string(R.string.watch_chapters)); if (details.under.chapters.isNotEmpty()) Text(details.under.chapters, color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(bottom = WatchLook.gap)); ChapterCards(video, details.chapters, model, onSeek) } }
        if (!video.live) item("transcript") { SheetPart(string(R.string.watch_transcript)); WideOutlined(string(R.string.watch_transcript_show), "watch_transcript_open", onTranscript) }
        details.under.parts.forEachIndexed { at, part -> item("under:$at") { UnderCards(part, model, nav, onMenu) } }
        details.named.forEach { part -> item("named:${part.title}") { Column(Modifier.padding(top = WatchLook.edge)) { if (part.title.isNotBlank()) Text(part.title, color = White, style = WatchLook.heading, modifier = Modifier.semantics { heading() }); part.all.forEach { one -> NamedRow(one, if (LocalWatchChoices.current?.onlySide == AppSide.Watch || part.all.none { it.about.isNotBlank() }) null else ({ model.findSong(one) })) } } } }
        items(details.under.rights.size) { at -> details.under.rights[at].let { (name, said) -> RightsRow(name, said) } }
        // The channel comes last, with how many follow it.
        items(makers(video, details), { "maker:${it.id}" }) { one -> Box(Modifier.padding(top = WatchLook.gap)) { WatchChannelRow(one, { nav.open(WatchRoute.Channel(it.id, it.name)) }) { FollowButton(one, model) } } }
    }
}
@Composable private fun Fact(much: String, what: String) = Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(much, color = White, style = WatchLook.page); if (what.isNotEmpty()) Text(what, color = WatchLook.dim, style = WatchLook.small) }
/** What a sheet is, and the cross that closes it; a finger on it pulls the sheet. */
@Composable internal fun SheetHeading(title: String, tag: String, pulls: Modifier, onClose: () -> Unit) = Row(Modifier.fillMaxWidth().then(pulls).padding(start = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) {
    Text(taggedTitle(title), color = White, style = WatchLook.heading, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(vertical = WatchLook.headingTop).semantics { heading() }); Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.close), tag, onClose), contentAlignment = Alignment.Center) { Icon(WatchSigns.Close, null, tint = White) } }

/** The channels of [video], as far as they are known: several when it was made together. */
private fun makers(video: WatchVideo, details: WatchDetails?): List<WatchChannel> = details?.makers?.ifEmpty { null } ?: listOfNotNull(details?.channel ?: video.channelId?.let { WatchChannel(it, video.channel, video.avatar) })
/** Everyone who made it, to open or to follow each. */
@Composable private fun MakersSheet(all: List<WatchChannel>, model: WatchModel, onOpen: (WatchChannel) -> Unit, onClose: () -> Unit) = WatchPanel(onClose) { Column(Modifier.fillMaxWidth().testTag("watch_makers")) {
    Text(string(R.string.watch_collaborators), color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.edge).semantics { heading() }); all.forEach { one -> WatchChannelRow(one, onOpen) { FollowButton(one, model) } } } }
/** Signed out, following is kept on the phone. Signed in it is the account's. Either way a channel that is followed opens the sheet with its bell, from which it is left. */
@Composable internal fun FollowButton(channel: WatchChannel, model: WatchModel, wide: Boolean = false) {
    var sheet by remember(channel.id) { mutableStateOf(false) }; val bell = bellTone(model, channel)
    if (model.signedIn) { val on = model.mine.follows[channel.id] ?: channel.subscribed ?: return
        if (!watchActs) { if (on) BellSign(bell, Modifier.size(WatchLook.card)); return }
        FollowPill(on, wide, bell) { if (on) sheet = true else model.mine.follow(channel, true) }
        if (sheet) BellSheet(channel, model, { sheet = false }) { model.mine.follow(channel, false) }
        return }
    val read = model.kept(null as Set<String>?) { followed(model.owner).mapTo(HashSet()) { it.id } }; SideEffect { if (read != null) model.followedLast = model.owner to read }
    val followed = read ?: model.followedLast?.takeIf { it.first == model.owner }?.second ?: return
    FollowPill(channel.id in followed, wide, bell) { if (channel.id in followed) sheet = true else model.change { follow(model.owner, channel, System.currentTimeMillis()) } }
    if (sheet) BellSheet(channel, model, { sheet = false }) { model.change { unfollow(model.owner, channel.id) } }
}
/** Who made it, whether it is followed, and what can be done with the video, in one row that a finger moves. */
@Composable private fun Actions(video: WatchVideo, details: WatchDetails?, model: WatchModel, nav: WatchNav, place: ScrollState, ask: VideoAsk?, onAsk: () -> Unit, onOptions: () -> Unit) {
    val context = LocalContext.current; var timer by remember { mutableStateOf(false) }; var together by remember { mutableStateOf(false) }; var thanks by remember { mutableStateOf(false) }
    if (thanks) WatchThanksSheet(video, model) { thanks = false }
    if (timer) SleepTimerDialog(model.playback) { timer = false }
    val makers = makers(video, details); fun open(one: WatchChannel) { nav.open(WatchRoute.Channel(one.id, one.name)) }
    if (together) MakersSheet(makers, model, { together = false; open(it) }) { together = false }
    // A plain row, for a lazy one would leave the likes, which come later, out of sight to the left.
    Row(Modifier.fillMaxWidth().horizontalScroll(place).padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.badgeEdge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        makers.firstOrNull()?.let { one -> Box(Modifier.size(WatchLook.makerWide, WatchLook.touch).clip(CircleShape).clickable(onClickLabel = one.name, role = Role.Button) { uiHaptic(); if (makers.size > 1) together = true else open(one) }.semantics { contentDescription = makers.joinToString { it.name } }.testTag("watch_channel:${one.id}"), contentAlignment = Alignment.CenterStart) {
                if (makers.size > 1) WatchFace(makers[1].avatar, makers[1].name, WatchLook.menuIcon, Modifier.align(Alignment.BottomEnd)); WatchFace(one.avatar, one.name, if (makers.size > 1) WatchLook.menuIcon + WatchLook.headingTop else WatchLook.chip) }
            FollowButton(one, model); if (details?.joins != null) Action(WatchSigns.Person, string(R.string.watch_join), "watch_join") { nav.open(WatchRoute.More(WatchPageKind.Join, one.id, one.name)) } }
        details?.waits?.let { waits -> WatchRemindAction(waits, model) { icon, words, tag, onClick -> Action(icon, words, tag, onClick = onClick) } }
        val votes = model.votes; val rates = watchActs; val rating = model.mine.rating(details); val cheer = rememberCheer(video.id, address = details?.cheer)
        fun rate(to: Rating) { if (!model.signedIn) model.notice(string(R.string.watch_sign_in_like)) else if (details != null) { if (to == Rating.Up && rating != to) cheer.go(); model.mine.rate(details, if (rating == to) Rating.None else to) } }
        val counts = ratedCounts(details, votes, rating); val likes = counts.likes.ifBlank { null } ?: counts.guessed?.takeIf { details != null && details.likes.isBlank() && it > 0 && model.choices.on(WatchSwitch.LikesGuessed) }?.let { "~" + shortNumber(it) }; val up = likes != null || rates && details != null
        val count = counts.dislikes; val about = if (count == null) "" else counts.likes.takeIf { model.choices.on(WatchSwitch.DislikesPart) }?.let { dislikedPart(it, count) } ?: shortNumber(count); val down = count != null || rates && details != null
        if (up || down) Row(Modifier.height(WatchLook.chip).background(WatchLook.pill, CircleShape), verticalAlignment = Alignment.CenterVertically) {
            if (up) Half(likes.orEmpty(), if (likes == null) string(R.string.watch_like) else string(R.string.watch_likes_x, likes), "watch_likes", if (rates) ({ rate(Rating.Up) }) else null) { Box(Modifier.likeBurst(cheer)) { LikeThumb(rating == Rating.Up, cheer, WatchLook.pillThumb, White) } }
            if (up && down) Box(Modifier.size(WatchLook.thinLine, WatchLook.card).background(Color.White.copy(alpha = .22f)))
            if (down) Half(about, if (count == null) string(R.string.watch_dislike) else string(R.string.watch_dislikes_x, shortNumber(count)), "watch_dislikes", if (rates) ({ rate(Rating.Down) }) else null) { Icon(if (rating == Rating.Down) WatchSigns.Disliked else WatchSigns.Dislike, null, tint = White, modifier = Modifier.size(WatchLook.pillThumb)) } }
        if (ask != null) LaunchedEffect(ask) { ask.look() }
        val live = video.live; model.choices.buttonsNow.forEach { (one, shown) -> if (shown) key(one) { when (one) {
            PlayerButton.Listen -> if (musicKind(model, video) != MusicKind.None) Action(WatchSigns.Note, string(R.string.watch_play_in_listen), "watch_play_in_listen") { model.music.play(video.id, if (model.playback.state.mediaId == mediaIdOf(video.id)) model.playback.currentPositionMs() else 0) }
            PlayerButton.Share -> Action(WatchSigns.Share, "", "watch_share", spoken = string(R.string.share)) { model.share(context, video) }
            PlayerButton.Thanks -> if (details?.thanks == true) Action(WatchSigns.Heart, string(R.string.watch_thanks_short), "watch_thanks") { thanks = true }
            PlayerButton.Ask -> if (ask != null && (ask.canAsk || ask.summary.isNotBlank())) { val wanted = string(R.string.watch_ask_overview); Action(WatchSigns.Star, "", "watch_overview_open", spoken = string(R.string.watch_summary)) { onAsk(); if (ask.canAsk && ask.summary.isBlank() && ask.overview?.answer == null) ask.sumUp(wanted) } }
            PlayerButton.Keep -> if (!live) WatchKeepAction(video, model) { icon, words, tag, onClick -> Action(if (icon == WatchSigns.Load) WatchSigns.Arrow else icon, words, tag, onClick = onClick) }
            PlayerButton.Save -> if (watchActs || !model.signedIn) { val held = heldCount(model, video); Action(if (held > 0) WatchSigns.Saved else WatchSigns.Save, string(if (held > 0) R.string.watch_saved_already else R.string.watch_save), "watch_save", spoken = if (held > 0) quantity(R.plurals.watch_saved_in_n, held) else string(R.string.watch_save)) { model.saving = details?.video?.copy(seconds = maxOf(video.seconds, details.video.seconds)) ?: video } }
            PlayerButton.Way -> Action(WatchSigns.Ears, string(R.string.watch_listening), "watch_listening_open") { model.listening = true }
            PlayerButton.Sound -> Action(WatchSigns.Sound, string(R.string.watch_sound_only), "watch_sound", chosen = !PlaybackModes.watch) { PlaybackModes.watch = !PlaybackModes.watch }
            PlayerButton.Timer -> Action(WatchSigns.Moon, string(R.string.sleep_timer), "watch_timer") { timer = true }
            PlayerButton.Mark -> if (!live) Action(WatchSigns.Saved, string(R.string.watch_tool_mark), "watch_mark_now") { model.tools.sheet = ToolSheet.Mark }
            PlayerButton.Loop -> if (!live) Action(WatchSigns.Loop, string(R.string.watch_tool_loop), "watch_loop_now", chosen = model.tools.loops) { model.tools.strip = ToolStrip.Loop }
            PlayerButton.Picture -> if (PlaybackModes.watch) Action(WatchSigns.Copy, string(R.string.watch_tool_picture), "watch_picture_now") { model.tools.picture() }
            // The way to everything else can be moved, not lost.
            PlayerButton.Options -> Action(WatchSigns.Gear, string(R.string.watch_options), "watch_more_options", onClick = onOptions) } } }
        if (model.choices.buttonsNow.none { it.first == PlayerButton.Options && it.second }) Action(WatchSigns.Gear, "", "watch_more_options", spoken = string(R.string.watch_options), onClick = onOptions)
    }
}
/** One half of the pill of likes and dislikes. What it draws may reach past its edges, so only the touch is cut to shape. */
@Composable private fun Half(label: String, spoken: String, tag: String, onClick: (() -> Unit)?, icon: @Composable () -> Unit) = Box(contentAlignment = Alignment.Center) {
    Box(Modifier.matchParentSize().clip(CircleShape).then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = hapticClick(onClick))).semantics { contentDescription = spoken }.testTag(tag))
    Row(Modifier.height(WatchLook.chip).padding(horizontal = WatchLook.chipEdge).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) { icon(); if (label.isNotEmpty()) Text(label, color = White, style = WatchLook.button, maxLines = 1) } }
@Composable private fun Action(icon: ImageVector, label: String, tag: String, chosen: Boolean = false, spoken: String = label, onClick: () -> Unit) {
    Row(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button, onClick = hapticClick(onClick)).semantics(mergeDescendants = true) { contentDescription = spoken }.testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.height(WatchLook.chip).clip(CircleShape).background(if (chosen) WatchLook.chosen else WatchLook.pill).padding(horizontal = if (label.isEmpty()) WatchLook.badgeRise else WatchLook.chipEdge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) {
            val ink = if (chosen) WatchLook.onChosen else White; Icon(icon, null, tint = ink, modifier = Modifier.size(WatchLook.card)); if (label.isNotEmpty()) Text(label, color = ink, style = WatchLook.button) } }
}

/**
 * The first comment, and the way to the rest. Swiped to the left, the card shows what the comments are about and how hyped the
 * video is, where there is that; a tap opens the one that shows. Its height is kept from the start, so that nothing below it moves.
 */
@Composable private fun TalkPreview(token: String, details: WatchDetails, model: WatchModel, brief: Boolean, onOpen: (TalkPart) -> Unit) {
    var first by remember(token) { mutableStateOf(model.firstTalk[token]) }; var asked by remember(token) { mutableStateOf(first != null) }
    LaunchedEffect(token) { if (first == null) { first = model.catalog.comments(token).getOrNull()?.also { model.firstTalk[token] = it }; asked = true }; model.learnTopics(token, details) }; LaunchedEffect(details.video.id) { model.hypes.learn(details) }; val hyped = details.hype.isNotBlank() || model.hypes.of(details.video.id) != null
    val passes = model.choices.on(WatchSwitch.CommentsTimed) && brief && hasMoments(details); val now = if (passes) momentNow(token, details.video.id, model).value else null
    val top = now ?: first?.list?.firstOrNull { !model.mine.removed.containsKey(it.id) }; val topics = model.topicsOf(token)
    val parts = remember(topics.isEmpty(), hyped) { buildList { add(TalkPart.Comments); if (hyped) add(TalkPart.Hype); if (topics.isNotEmpty()) add(TalkPart.Topics) } }; val pager = rememberPagerState { parts.size }
    Box(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.inset).clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.pill)) {
        HorizontalPager(pager, Modifier.fillMaxWidth().testTag("watch_talk_cards"), key = { parts.getOrNull(it) ?: it }, verticalAlignment = Alignment.Top) { at -> val part = parts.getOrElse(at) { TalkPart.Comments }
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { uiHaptic(); onOpen(if (part == TalkPart.Comments && now != null) TalkPart.Timed else part) }.padding(WatchLook.badgeEdge).testTag(when (part) { TalkPart.Comments -> "watch_comments"; TalkPart.Topics -> "watch_topics_card"; TalkPart.Timed -> "watch_timed_card"; TalkPart.Hype -> "watch_hype_card" })) {
                Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.badgePadH), verticalAlignment = Alignment.CenterVertically) { Text(string(when (part) { TalkPart.Comments -> R.string.watch_comments; TalkPart.Topics -> R.string.watch_talk_topics; TalkPart.Timed -> R.string.watch_talk_timed; TalkPart.Hype -> R.string.watch_hype_this }), color = White, style = WatchLook.button)
                    val many = when (part) { TalkPart.Comments -> first?.count.orEmpty().ifBlank { details.talk }; TalkPart.Topics -> topics.size.toString(); TalkPart.Hype, TalkPart.Timed -> "" }; if (many.isNotBlank()) Text(many, color = WatchLook.dim, style = WatchLook.small)
                    if (part == TalkPart.Comments && now?.moment != null) Text(clock(now.moment), color = WatchLook.accent, style = WatchLook.small, modifier = Modifier.testTag("watch_moment_now")) }
                if (brief && (top != null || !asked || part != TalkPart.Comments)) Row(Modifier.padding(top = WatchLook.gap).heightIn(min = WatchLook.chip), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { when {
                    part == TalkPart.Topics -> { Icon(WatchSigns.Star, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.menuIcon)); Text(topics.joinToString(" · ") { it.title }, color = White.copy(alpha = .86f), style = WatchLook.small, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    part == TalkPart.Hype -> { HypeStar(Modifier.size(WatchLook.menuIcon)); Text(hypeSaid(details, model.hypes.of(details.video.id)), color = White, style = WatchLook.name, minLines = 1, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    top != null -> { WatchFace(top.avatar, top.author, WatchLook.menuIcon, Modifier.toChannel(top.authorId, top.author)); Text(model.mine.reworded[top.id] ?: top.text, color = White.copy(alpha = .86f), style = WatchLook.small, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    else -> { Box(Modifier.size(WatchLook.menuIcon).background(WatchLook.soft, CircleShape)); Column(Modifier.weight(1f).padding(top = WatchLook.badgePadH), verticalArrangement = Arrangement.spacedBy(WatchLook.headingTop)) { listOf(.92f, .6f).forEach { Box(Modifier.fillMaxWidth(it).height(WatchLook.barLow).background(WatchLook.soft)) } } } } }
            } }
        if (parts.size > 1) Box(Modifier.align(Alignment.TopEnd).padding(WatchLook.badgeEdge)) { PageDots(parts.size, pager.currentPage) }
    }
}
