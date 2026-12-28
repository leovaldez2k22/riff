package com.musicglass.personal.watch

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import com.musicglass.personal.screenMute
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.GlassMotion
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.core.animateFloatAsState
import com.musicglass.personal.PlaybackGateway
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.rememberUpdatedState
import com.musicglass.personal.PlaybackStatus
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.HapticCue
import com.musicglass.personal.KeepScreenOn
import com.musicglass.personal.NativeSongVideo
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.pictureCame
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.delay

/** Shorts one under another, each filling the screen and playing round. Swipe up for the next; a tap pauses. In the tab, pulling the first one down brings others. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun WatchShortsScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit, first: WatchShort? = null) {
    val feed = remember(model) { model.shorts() }; LaunchedEffect(feed) { feed.start() }
    val hidden = model.kept(emptySet()) { hidden(model.owner) }; val shorts = remember(feed.page, hidden, first) { val all = feed.page?.without(hidden)?.items.orEmpty().filterIsInstance<WatchShort>(); val at = all.indexOfFirst { it.id == first?.id }; if (at >= 0) all.drop(at) else listOfNotNull(first) + all }
    val pager = rememberPagerState { shorts.size }; val playback = model.playback; var away by remember { mutableStateOf(false) }
    LaunchedEffect(pager.currentPage, shorts.size) { if (shorts.isNotEmpty() && pager.currentPage >= shorts.size - 4) { if (feed.failure == null) feed.more() else feed.retry() } }
    // Others in place of these: the new first one plays, wherever the old one stands among them now.
    val tab = first == null; var turns by remember { mutableStateOf(false) }; fun anew() { turns = true; feed.start(again = true) }
    LaunchedEffect(feed, pager) { snapshotFlow { turns && !feed.loading }.collect { done -> if (done) { turns = false; val why = feed.failure; if (why == null) launch { pager.scrollToPage(0) } else model.notice(why.message ?: string(R.string.youtube_music_could_not_load_this_content)) } } }
    if (tab) LaunchedEffect(nav, pager) { snapshotFlow { nav.again }.drop(1).collect { if (pager.currentPage > 0) launch { pager.animateScrollToPage(0) } else anew() } }
    // Where the finger let go, not where the page comes to rest: that is a third of a second later. What only flies past is never asked for.
    val dragged by pager.interactionSource.collectIsDraggedAsState(); var landed by remember { mutableIntStateOf(0) }
    LaunchedEffect(pager) { snapshotFlow { if (dragged) null else pager.targetPage }.collect { if (it != null) landed = it } }
    val at = shorts.getOrNull(landed)
    LaunchedEffect(at?.id) { if (at != null) { model.readyShorts(at, shorts.drop(landed + 1).take(READY_AHEAD)); delay(SETTLE_MS); model.playShort(at) } }
    // Scrolled on: what was fast was the Short before.
    LaunchedEffect(landed) { model.shortTalk = null; model.shortInfo = null; model.fast.end() }
    // The silence is that of Shorts alone: it ends with them, and with whatever takes the player from them.
    LaunchedEffect(model) { snapshotFlow { model.shortMuted && model.shortPlays }.collect { screenMute.value = it } }
    BackHandler(model.shortClear && !model.open) { model.shortClear = false }
    DisposableEffect(model) { onDispose { model.shortTalk = null; model.shortInfo = null; model.shortClear = false; model.fast.end(); screenMute.value = false; model.leaveShorts() } }
    LaunchedEffect(at?.id, shorts.size) { snapshotFlow { at != null && playback.state.mediaId == "yt:${at.id}" && playback.state.playback.status == PlaybackStatus.Ended }.collect { ended ->
        if (ended && PlaybackModes.seen && model.choices.on(WatchSwitch.ShortsGoOn) && landed < shorts.lastIndex) pager.animateScrollToPage(landed + 1) } }
    // With the screen off pages do not move; the next one plays all the same, and the page follows when it is looked at again.
    val now by rememberUpdatedState(shorts)
    LaunchedEffect(model) { snapshotFlow { Triple(PlaybackModes.seen, playback.state.mediaId, playback.state.playback.status == PlaybackStatus.Ended) }.collect { (seen, id, ended) -> val place = now.indexOfFirst { "yt:${it.id}" == id }; if (place < 0) return@collect
        if (!seen) { if (ended && model.choices.on(WatchSwitch.ShortsDark)) now.getOrNull(place + 1)?.let(model::playShort); if (place >= now.size - 4) feed.more() } else if (place != landed && !pager.isScrollInProgress && away) pager.scrollToPage(place); away = !seen } }
    val playing by remember(playback) { derivedStateOf { playback.state.watch && playback.state.playing } }; KeepScreenOn(playing)
    Box(Modifier.fillMaxSize().background(Color.Black).testTag("watch_shorts")) {
        if (shorts.isEmpty()) Box(Modifier.fillMaxSize().padding(padding).padding(horizontal = WatchLook.edge), contentAlignment = Alignment.Center) { if (feed.failure != null) ContentProblem(feed.failure?.message, feed::retry) else CircularProgressIndicator(color = Color.White, modifier = Modifier.size(WatchLook.bigPlayIcon)) }
        else { val pages: @Composable () -> Unit = { VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, flingBehavior = PagerDefaults.flingBehavior(pager, snapPositionalThreshold = GIVES_WAY), key = { shorts[it].id }) { page -> Short(shorts[page], page == landed, model, nav, padding, !tab, onMenu) { model.shortTalk = it } } }
            if (!tab) pages() else { val pulled = rememberPullToRefreshState(); val fresh = turns && feed.loading
                PullToRefreshBox(fresh, ::anew, Modifier.fillMaxSize(), pulled, indicator = { PullToRefreshDefaults.Indicator(pulled, fresh, Modifier.align(Alignment.TopCenter).padding(top = padding.calculateTopPadding()), containerColor = WatchLook.raised, color = WatchLook.accent) }) { pages() } } }
        // Both stay where they are while the pages move below them; the way back stands in one row with what each page has at its top.
        if (model.shortClear) WatchRound(WatchSigns.Narrow, string(R.string.watch_clear_screen_off), "watch_short_uncover", Modifier.align(Alignment.TopEnd).padding(top = padding.calculateTopPadding(), end = WatchLook.badgePadV).overPicture()) { model.shortClear = false }
        else if (!tab && model.shortInfo == null) WatchRound(WatchSigns.Back, string(R.string.back), "watch_back", Modifier.padding(top = padding.calculateTopPadding(), start = WatchLook.headingTop), onClick = nav::back)
    }
}
private const val SETTLE_MS = 40L
/** The part of a Short's width, at either side, from which a finger holds it fast; the middle opens its options. */
private const val FAST_EDGE = .18f
/** A Short makes way once it is pulled this part of its height; the usual half made a short flick fall back. */
private const val GIVES_WAY = .12f
/** So many Shorts after the one that plays are looked up before they are reached. */
private const val READY_AHEAD = 3
/** The picture of a Short is this much higher than wide. */
private const val UPRIGHT_HIGH = 16f / 9f

@Composable private fun Short(short: WatchShort, here: Boolean, model: WatchModel, nav: WatchNav, padding: PaddingValues, back: Boolean, onMenu: (WatchVideo) -> Unit, onTalk: (String) -> Unit) {
    val playback = model.playback; val context = LocalContext.current
    val mine by remember(playback, short.id) { derivedStateOf { playback.state.mediaId == "yt:${short.id}" } }; val wants by remember(playback) { derivedStateOf { playback.state.wantsPlayback } }
    var details by remember(short.id) { mutableStateOf<WatchDetails?>(null) }; LaunchedEffect(short.id, here) { if (here && details == null) details = model.shortPage(short.id)?.also(model::named) }
    var votes by remember(short.id) { mutableStateOf<VideoVotes?>(null) }; LaunchedEffect(short.id, here) { if (here && votes == null && model.choices.on(WatchSwitch.Dislikes)) votes = model.extras.votes(short.id) }
    val came = pictureCame(playback, "yt:${short.id}", here && mine && PlaybackModes.picture); val hold = model.fast; val choices = model.choices; val numbers = choices.on(WatchSwitch.ShortsNumbers)
    var moving by remember(short.id) { mutableStateOf(false) }; val motion = LocalMotionPolicy.current; val clear by animateFloatAsState(if (moving) 0f else 1f, GlassMotion.timed(GlassMotion.selectionMs, motion), label = "short clear")
    LaunchedEffect(here, details) { if (here) model.shortNow = details }
    var burst by remember(short.id) { mutableStateOf<Offset?>(null) }; val cheer = rememberCheer(short.id, address = details?.cheer); val rating = model.mine.rating(details); val counts = ratedCounts(details, votes, rating); val doubles = watchActs && choices.on(WatchSwitch.ShortsDouble)
    fun rate(to: Rating, quiet: Boolean = false) { val known = details; if (!model.signedIn) model.notice(string(R.string.watch_sign_in_like)) else if (known != null) { if (!quiet && to == Rating.Up && model.mine.rating(known) != to) cheer.go(); model.mine.rate(known, to) } }
    var pageWidth by remember(short.id) { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().onSizeChanged { pageWidth = it.width }.locksFast(hold).pointerInput(short.id, doubles, details != null) { detectTapGestures(onDoubleTap = if (!doubles) null else { at -> uiHaptic(HapticCue.Confirm); if (model.signedIn && details != null) burst = at; if (model.mine.rating(details) != Rating.Up) rate(Rating.Up, quiet = true) }, onLongPress = { at ->
            // Twice the speed is held from the edges of the screen only; a finger that rests in the middle asks for the Short's own options.
            val edge = pageWidth > 0 && (at.x < pageWidth * FAST_EDGE || at.x > pageWidth * (1 - FAST_EDGE))
            if (!edge) { uiHaptic(); model.tuned = (details?.video ?: short.asVideo()).copy(short = true) } else if (playback.state.playing && choices.on(WatchSwitch.HoldsFast)) { hold.press(); uiHaptic(HapticCue.Threshold) } }, onTap = { uiHaptic(if (playback.state.wantsPlayback) HapticCue.Pause else HapticCue.Play); playback.toggle() }) }.testTag("watch_short_page:${short.id}")) {
        // All of the picture, down to its line; behind the tabs it stays black (owner, 24 December). Comments that come up push it into what they leave free.
        val line = padding.calculateBottomPadding() - WatchLook.gap - WatchLook.badgePadH; val top = padding.calculateTopPadding()
        BoxWithConstraints(Modifier.fillMaxSize()) { val high = minOf(maxHeight - line - WatchLook.seekDot, maxWidth * UPRIGHT_HIGH); val whole = maxHeight; val from = whole - line - WatchLook.seekDot - high
            Box(Modifier.align(Alignment.TopCenter).offset(y = from).size(maxWidth, high).graphicsLayer { val info = if (here) model.shortInfoHigh else 0f; val at = shortPlace(whole.toPx(), from.toPx(), high.toPx(), if (info > 0f) 0f else top.toPx(), if (here) maxOf(info, model.shortTalkHigh) else 0f); transformOrigin = TransformOrigin(.5f, 0f); scaleX = at.scale; scaleY = at.scale; translationY = at.top - from.toPx() }) {
                // The tabs' glass lies over it, so it is drawn into the window with everything else.
                if (here && mine) NativeSongVideo(playback, Modifier.fillMaxSize(), blends = true)
                if (!came) ShortPicture(short, Modifier.fillMaxSize()) } }
        val stands = here && mine && !wants
        // While its page is open nothing lies over the Short. All of it is back as the page goes, and what stands low comes down on the picture's foot.
        val opened = here && model.shortInfo != null; val rides: GraphicsLayerScope.() -> Float = { if (here) minOf(0f, (line + WatchLook.seekDot).toPx() - model.shortInfoHigh) else 0f }
        // "Clear screen" leaves only the picture, and what a finger on it does.
        AnimatedVisibility(!model.shortClear, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion))) { Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (opened) 0f else 1f }.then(if (opened) Modifier.clearAndSetSemantics {} else Modifier)) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = .35f), .18f to Color.Transparent, .6f to Color.Transparent, 1f to Color.Black.copy(alpha = .8f))))
            Row(Modifier.align(Alignment.TopCenter).graphicsLayer { alpha = clear }.fillMaxWidth().padding(top = padding.calculateTopPadding()).padding(start = if (back) WatchLook.headingTop + WatchLook.touch + WatchLook.gap else WatchLook.edge, end = WatchLook.badgePadV), verticalAlignment = Alignment.CenterVertically) {
                Text(if (stands) string(R.string.watch_shorts) else "", color = Color.White, style = WatchLook.heading, modifier = Modifier.weight(1f))
                // As in YouTube, only while it stands; it holds for every Short until the sound is wanted again.
                if (stands) WatchRound(if (model.shortMuted) WatchSigns.Quiet else WatchSigns.Loud, string(if (model.shortMuted) R.string.watch_unmute else R.string.watch_mute), "watch_short_mute") { model.shortMuted = !model.shortMuted }
                WatchRound(WatchSigns.Seek, string(R.string.search), "watch_short_search") { nav.choose(WatchRoot.Search) }
                WatchRound(WatchSigns.Dots, string(R.string.watch_options), "watch_short_more") { onMenu((details?.video ?: short.asVideo()).copy(short = true)) } }
            Row(Modifier.align(Alignment.BottomStart).graphicsLayer { alpha = clear; translationY = rides() }.fillMaxWidth().padding(start = WatchLook.edge, end = WatchLook.gap, bottom = padding.calculateBottomPadding()), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).padding(bottom = WatchLook.gap), verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
                    details?.channel?.let { channel -> Row(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); nav.open(WatchRoute.Channel(channel.id, channel.name)) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
                        WatchFace(channel.avatar, channel.name, WatchLook.chip); Text(channel.handle.ifBlank { channel.name }, color = Color.White, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)); if (!choices.on(WatchSwitch.ShortsNoSubscribe)) FollowButton(channel, model) } }
                    // A tap on the words (not on a hashtag or a handle in them) opens what YouTube says of the Short.
                    Text(taggedTitle(shownTitle(short.id, details?.video?.title ?: short.title), Color.White), color = Color.White, style = WatchLook.body, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(enabled = details != null, onClickLabel = string(R.string.watch_description), role = Role.Button) { uiHaptic(); model.shortInfo = details }.testTag("watch_short_title"))
                    rememberSound(short.id, here, model)?.let { sound -> SoundLine(sound) { nav.open(WatchRoute.More(WatchPageKind.Sound, short.id, sound.name)) } }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Side(WatchSigns.Clear, string(R.string.watch_clear_short), string(R.string.watch_clear_screen), "watch_short_clears") { model.shortClear = true }
                    details?.let { val likes = counts.likes; if (likes.isNotBlank() || watchActs) Side(WatchSigns.Heart, if (numbers) likes else "", if (likes.isBlank()) string(R.string.watch_like) else string(R.string.watch_likes_x, likes), "watch_short_likes", rating == Rating.Up, cheer, if (watchActs) ({ rate(if (rating == Rating.Up) Rating.None else Rating.Up) }) else null) }
                    val many = counts.dislikes?.takeIf { choices.on(WatchSwitch.Dislikes) }; val down = rating == Rating.Down
                    details?.let { if (watchActs || many != null) Side(if (down) WatchSigns.Disliked else WatchSigns.Dislike, shortDislikes(many, counts.likes, choices.on(WatchSwitch.DislikesPart)).takeIf { numbers } ?: string(R.string.watch_dislike), if (many == null) string(R.string.watch_dislike) else string(R.string.watch_dislikes_x, shortNumber(many)), "watch_short_down", onClick = if (watchActs) ({ rate(if (down) Rating.None else Rating.Down) }) else null) }
                    details?.comments?.takeIf { choices.on(WatchSwitch.Comments) }?.let { token -> Side(WatchSigns.Talk, if (numbers) details?.talk.orEmpty().ifBlank { string(R.string.watch_comments) } else string(R.string.watch_comments), string(R.string.watch_comments), "watch_short_comments") { model.shortAbout = details; onTalk(token) } }
                    if (watchActs || !model.signedIn) Side(WatchSigns.Save, string(R.string.watch_save), string(R.string.watch_save), "watch_short_save") { model.saving = (details?.video ?: short.asVideo()).copy(short = true) }
                    Side(WatchSigns.Share, string(R.string.share), string(R.string.share), "watch_short_share") { shareVideo(context, short.id, details?.video?.title ?: short.title, short = true) }
                }
            }
            if (here && mine) ShortLine(playback, { moving = it }, Modifier.align(Alignment.BottomStart).padding(bottom = padding.calculateBottomPadding() - WatchLook.gap - WatchLook.badgePadH))
        } }
        if (stands && !opened) Box(Modifier.align(Alignment.Center).size(WatchLook.standsDisc).overPicture(), contentAlignment = Alignment.Center) { Icon(WatchSigns.Pause, null, tint = Color.White, modifier = Modifier.size(WatchLook.bigPlayIcon)) }
        if (here) FastPill(hold, choices.pick(WatchPick.Fast), "watch_short_fast", Modifier.align(Alignment.TopCenter))
        burst?.let { at -> HeartBurst(at, cheer.show) { if (burst == at) burst = null } }
    }
}
/** Where a Short's picture stands and how large. */
internal data class ShortPlace(val top: Float, val scale: Float)
/**
 * A picture that stands [from] pixels down and is [high], on a screen of [whole]: alone it stays, and comments [talk] pixels
 * high push it up into what is left between them and [under], the phone's own line.
 */
internal fun shortPlace(whole: Float, from: Float, high: Float, under: Float, talk: Float): ShortPlace {
    val foot = from + high; val free = whole - talk; if (talk <= 0f || free >= foot || high <= 0f) return ShortPlace(from, 1f)
    val part = ((foot - free) / (foot * .55f)).coerceIn(0f, 1f); val top = from + (minOf(under, free) - from) * part
    val scale = ((free - top) / high).coerceIn(.1f, 1f); return ShortPlace(top, scale)
}

private const val DOT_STAYS_MS = 2_000L
/** How far the Short is; a finger drawn along it moves through it. */
@Composable private fun ShortLine(playback: PlaybackGateway, onMoving: (Boolean) -> Unit, modifier: Modifier) {
    var to by remember { mutableStateOf<Float?>(null) }; var left by remember { mutableIntStateOf(0) }; var dot by remember { mutableStateOf(false) }; LaunchedEffect(left) { if (left > 0) { delay(DOT_STAYS_MS); dot = false } }; val name = string(R.string.position); val second by remember(playback) { derivedStateOf { playback.positionMs / 1000 } }
    Box(modifier.fillMaxWidth()) {
        to?.let { part -> val length = playback.state.durationMs; Text("${clock((length * part / 1000).toInt())} / ${clock((length / 1000).toInt())}", color = Color.White, style = WatchLook.name, modifier = Modifier.align(Alignment.TopCenter).padding(bottom = WatchLook.seekTouch).clip(CircleShape).background(WatchLook.badge).padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.badgePadH).testTag("watch_short_time")) }
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(WatchLook.seekDot * 2).semantics { contentDescription = name; val length = playback.state.durationMs.coerceAtLeast(1).toFloat(); progressBarRangeInfo = ProgressBarRangeInfo((second * 1000f).coerceAtMost(length), 0f..length); setProgress { playback.seekTo(it.toLong()); true } }.testTag("watch_short_line")
            .pointerInput(playback) { detectHorizontalDragGestures(onDragStart = { dot = true; to = (it.x / size.width).coerceIn(0f, 1f); onMoving(true); uiHaptic(HapticCue.Selection) }, onDragCancel = { to = null; left++; onMoving(false) }, onDragEnd = { to?.let { part -> playback.seekTo((playback.state.durationMs * part).toLong()) }; to = null; left++; onMoving(false) }) { change, by -> change.consume(); to = ((to ?: 0f) + by / size.width).coerceIn(0f, 1f) } }
            .drawBehind { val length = playback.state.durationMs; val high = WatchLook.badgePadV.toPx() * if (to != null) 3f else 1f; val top = (size.height - high) / 2; drawRect(Color.White.copy(alpha = .25f), Offset(0f, top), Size(size.width, high))
                val part = to ?: if (length > 0) (playback.positionMs.toFloat() / length).coerceIn(0f, 1f) else 0f; drawRect(WatchLook.accent, Offset(0f, top), Size(size.width * part, high)); if (to != null || dot) drawCircle(WatchLook.accent, WatchLook.seekDot.toPx(), Offset(size.width * part, size.height / 2)) })
    }
}

/** Shorts beside each other, as many as fit: a channel's tab of them, or what a search for them found. */
internal fun LazyListScope.shortsWall(key: String, shorts: List<WatchShort>, onMenu: ((WatchVideo) -> Unit)? = null, onOpen: (WatchShort) -> Unit) = items(shorts.chunked(SHORTS_BESIDE), { "$key:${it.first().key}" }, { "shorts" }) { row ->
    Row(Modifier.fillMaxWidth().padding(bottom = WatchLook.thinLine * 2), horizontalArrangement = Arrangement.spacedBy(WatchLook.thinLine * 2)) {
        row.forEach { WatchShortCard(it, Modifier.weight(1f).aspectRatio(UPRIGHT_CARD), onMenu, bare = true, onOpen = onOpen) }; repeat(SHORTS_BESIDE - row.size) { Box(Modifier.weight(1f)) } } }
private const val SHORTS_BESIDE = 3; private const val UPRIGHT_CARD = 9f / 16f

/** A button beside a Short: its sign straight on the picture, words or a number below. */
@Composable private fun Side(icon: ImageVector, label: String, spoken: String, tag: String, on: Boolean = false, cheer: Cheer? = null, onClick: (() -> Unit)?) = Box(Modifier.size(WatchLook.sideHigh)) {
    // Only the touch is cut to a circle: what flies from a like goes past it.
    Box(Modifier.matchParentSize().clip(CircleShape).then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button) { uiHaptic(); onClick() }).semantics { contentDescription = spoken }.testTag(tag))
    Column(Modifier.fillMaxSize().clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(WatchLook.badgePadV, Alignment.CenterVertically)) {
        if (cheer != null) Box(Modifier.likeBurst(cheer)) { LikeThumb(on, cheer, WatchLook.sideIcon, Color.White, heart = true) } else Icon(icon, null, tint = Color.White, modifier = Modifier.size(WatchLook.sideIcon)); if (label.isNotEmpty()) Text(label, color = Color.White, style = WatchLook.beside, maxLines = 1) } }
