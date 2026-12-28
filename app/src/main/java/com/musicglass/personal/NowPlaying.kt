package com.musicglass.personal

import androidx.compose.ui.graphics.CompositingStrategy
import android.content.Intent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.unit.round
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Velocity
import coil3.compose.AsyncImage
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

/** 2:13, or 1:43:39 from an hour up. */
internal fun playerClock(ms: Long): String {
    // Integer arithmetic: no format string and no locale lookup, since the clocks change every second.
    val seconds = (ms.coerceAtLeast(0) / 1000).toInt()
    val hours = seconds / 3600
    fun two(n: Int) = n.toString().padStart(2, '0')
    return if (hours > 0) "$hours:${two(seconds % 3600 / 60)}:${two(seconds % 60)}" else "${seconds / 60}:${two(seconds % 60)}"
}

// Feature 34: times at 55 % in figures of one width, the quality streams ask for between them. Built once.
/** What the player's controls need under the cover, in dp, and the least window in which they stand there without scrolling. */
private const val PLAYER_CONTROLS_LEAST = 345f
private const val PLAYER_STANDS_FROM = 760f
private val ClockStyle = TextStyle(fontFamily = InterFamily, fontSize = RiffPlayer.time, fontFeatureSettings = RiffText.TABULAR)

@Composable
private fun TransportButton(icon: ImageVector, label: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, active: Boolean = false,
    enabled: Boolean = true, diameter: androidx.compose.ui.unit.Dp = 50.dp,
    iconSize: androidx.compose.ui.unit.Dp = 28.dp,
    /** Feature 34: shuffle and repeat are white at 50 % when off, full white with a dot under when on. */
    toggle: Boolean = false, cue: HapticCue = HapticCue.Click) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = LocalMotionPolicy.current
    val scale = animateFloatAsState(if (pressed) .9f else 1f, GlassMotion.press(motion), label = "transport press")
    Box(modifier.size(diameter)
        .clickable(interactionSource = interaction, indication = null,
            enabled = enabled, onClick = { uiHaptic(cue); onClick() }), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = White,
            modifier = Modifier.popsWith(if (toggle) icon to active else icon).size(iconSize).graphicsLayer {
                scaleX = scale.value; scaleY = scale.value
                alpha = if (!enabled) .35f else if (toggle && !active) .5f else 1f
            })
        if (toggle) ActiveDot(active && enabled, Modifier.align(Alignment.BottomCenter))
    }
}

/** Why the position bar does not move for a live stream: there is nothing behind or ahead to move to. */
internal val LIVE_SEEK_EXPLANATION: String get() = string(R.string.live_radio_can_t_be_rewound)

/** Position ticks only recompose this small subtree; the thumb follows a drag exactly. */
@Composable
internal fun SeekControl(playback: PlaybackGateway, mediaId: String, durationMs: Long, lyrics: PlayerLyrics? = null) {
    var dragging by remember(mediaId) { mutableStateOf(false) }
    var preview by remember(mediaId) { mutableFloatStateOf(0f) }
    val live by remember { derivedStateOf { playback.state.live } }
    val duration = if(live) 1L else durationMs.coerceAtLeast(1L)
    // The clocks change once a second (3.4.3), so this control recomposes once a second; the slider below reads the
    // position itself and is the only part redrawn on every tick.
    // Each clock is kept in whole seconds of its own, so both read exactly as before and change once a second.
    val second by remember(playback) { derivedStateOf { playback.positionMs / 1000 } }
    val left by remember(playback, duration) { derivedStateOf { (duration - playback.positionMs.coerceIn(0L, duration)) / 1000 } }
    val shownSecond = (if(live) 0L else if (dragging) preview.toLong() / 1000 else second).coerceIn(0L, duration / 1000)
    val shownLeft = if(dragging) (duration - preview.toLong().coerceIn(0L, duration)) / 1000 else left
    val elapsed = remember(shownSecond) { playerClock(shownSecond * 1000) }
    val remaining = remember(shownLeft) { playerClock(shownLeft * 1000) }
    val total = remember(duration) { playerClock(duration) }
    // Owner, 13 Nov: while the thumb is held, the quality label gives way to the lyric line at the thumb's time. Only
    // lyrics the player already has are read (the same load as the line above the bar); a drag asks for nothing.
    val lyricAtThumb by remember(lyrics) { derivedStateOf { if (dragging) lyrics?.let { seekLyricLine(it, preview.toLong()) } else null } }
    Column {
        Edition.Visualizer(playback)
        ReplayPeakBar(playback, mediaId, durationMs) {
            SeekSlider(playback, live, dragging, preview, duration, enabled = durationMs > 0 && !live,
                description = if(live) LIVE_SEEK_EXPLANATION else string(R.string.position_x_of_x, elapsed, total),
                onDrag = { dragging = true; preview = it }, onRelease = { if(dragging) playback.seekTo(preview.toLong()); dragging = false },
                loaded = { if(live) 0f else playback.bufferedMs.toFloat() / duration })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if(live) string(R.string.live) else elapsed, color = if(live) Pink else White.copy(alpha = .55f), style = ClockStyle)
            if(!live) Box(Modifier.weight(1f).padding(horizontal = RiffSpace.item), contentAlignment = Alignment.Center) {
                lyricAtThumb?.let { Text(it, color = White, style = ClockStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("seek_lyric").semantics { liveRegion = LiveRegionMode.Polite; contentDescription = string(R.string.seek_lyric_at, it) }) }
                    ?: PlayerQualityLabel(mediaId)
            }
            Text(if(live) LIVE_SEEK_EXPLANATION else "−$remaining", color = White.copy(alpha = .55f), style = ClockStyle)
        }
    }
}

/** The seek bar alone: the one part of the player that reads the position on every tick. */
@Composable
private fun SeekSlider(playback: PlaybackGateway, live: Boolean, dragging: Boolean, preview: Float, duration: Long, enabled: Boolean,
    description: String, onDrag: (Float) -> Unit, onRelease: () -> Unit, loaded: () -> Float) {
    val position = if(live) 0f else if (dragging) preview else playback.positionMs
        .coerceIn(0L, duration).toFloat()
    ThinSlider(value=position.coerceIn(0f,duration.toFloat()), onValueChange=onDrag, onValueChangeFinished=onRelease,
        valueRange=0f..duration.toFloat(), enabled=enabled, loaded=loaded,
        // Said as a time, not as a percentage; a live stream says why it cannot be moved.
        modifier=Modifier.fillMaxWidth().testTag("playback_seek").semantics {
            contentDescription=string(R.string.position)
            stateDescription=description
        })
}

@Composable
internal fun NowPlayingPanel(playback: PlaybackGateway, collections: LocalCollections, provider: YouTubeMusicProvider,
    transportAlpha: () -> Float = {1f}, interactive: Boolean = true, queueOpen:Boolean=false, onQueueClose:()->Unit={},
    artworkAlpha: () -> Float = {1f},
    sharedContentAlpha: () -> Float = {1f}, surfaceAlpha: () -> Float = {1f}, controlsAlpha: () -> Float = {1f}, dragging: Boolean = false,
    onMorphElementBounds: (String, androidx.compose.ui.layout.LayoutCoordinates) -> Unit = { _, _ -> },
    onClose: () -> Unit,
    onSwipeDrag: (Float, Long) -> Unit, onSwipeRelease: (Float) -> Unit,
    onQueue: () -> Unit, onLibrary: () -> Unit, onEqualizer: () -> Unit = {},
    onLyrics: () -> Unit, onArtist: () -> Unit, onAlbum: () -> Unit, onFailureAction: (FailureAction) -> Unit,
    onNotice: (String) -> Unit) {
    val state by remember(playback) { derivedStateOf { playback.state.forPanel() } }
    val songTransition=rememberSongPresentationTransition(state)
    val targetArtworkColor=rememberArtworkTargetColorState(state.artworkUrl)
    val artworkColor=androidx.compose.animation.animateColorAsState(targetArtworkColor.value,GlassMotion.timed(GlassMotion.artworkMs,LocalMotionPolicy.current),label="artwork palette")
    val context = LocalContext.current
    LaunchedEffect(targetArtworkColor.value) { Edition.onArtworkColor(context, targetArtworkColor.value) }
    val motion = LocalMotionPolicy.current
    val remotePlayer = playback is LaptopPlayer
    val hasQueue by remember(playback) { derivedStateOf { remotePlayer || playback.state.queue.size > 1 } }
    val scope=rememberCoroutineScope()
    val videoId=state.mediaId.removePrefix("yt:")
    val favorite=provider.songLikes[videoId] == true
    var likeBusy by remember(state.mediaId,provider.authRevision) { mutableStateOf(false) }
    LaunchedEffect(state.mediaId,provider.authRevision) {
        if(state.source=="YouTube Music" && provider.signedIn) {
            likeBusy=true;provider.loadLike(videoId);likeBusy=false
        }
    }
    var playlistTrack by remember {mutableStateOf<ProviderTrack?>(null)}
    playlistTrack?.let {PlaylistPicker(it,{playlistTrack=null},onNotice)}
    var sleepTimerVisible by remember {mutableStateOf(false)}
    if(sleepTimerVisible) SleepTimerDialog(playback) {sleepTimerVisible=false}
    var speedVisible by remember {mutableStateOf(false)}
    if(speedVisible) PlaybackSpeedDialog(playback) {speedVisible=false}
    var nerdStatsVisible by remember {mutableStateOf(false)}
    if(nerdStatsVisible) Edition.statsUi?.Panel(playback,onNotice) {nerdStatsVisible=false}
    var moreExpanded by remember(state.mediaId) { mutableStateOf(false) }
    var moreAnchor by remember { mutableStateOf<androidx.compose.ui.unit.IntRect?>(null) }
    var creditsVisible by remember(state.mediaId) { mutableStateOf(false) }
    var backgroundVisible by remember(state.mediaId) { mutableStateOf(false) }
    var singVisible by remember { mutableStateOf(false) }
    var soundSheetVisible by remember { mutableStateOf(false) }
    var toolsExpanded by remember(state.mediaId) { mutableStateOf(false) }
    var shareVisible by remember(state.mediaId) { mutableStateOf(false) }
    fun providerTrack() = ProviderTrack(state.mediaId.removePrefix("yt:"),
        state.title,state.artist,state.artworkUrl,state.artistId,state.albumId,state.album,state.live,state.music)
    val pins = remember(context) { SpeedDialPins.get(context) }
    fun share(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, string(R.string.share)))
    }
    var dragX by remember { mutableFloatStateOf(0f) }
    val seekNudge = remember { SeekNudge() }
    val density = LocalDensity.current.density
    val viewportHeight = LocalWindowInfo.current.containerSize.height / density
    val statusInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The queue is a page of its own and goes down to the edge; its bar keeps clear of the gesture area itself.
    val bottomSpace = if (queueOpen) RiffShell.none else navigationInset + 10.dp
    val heroHeight = (viewportHeight / 2f).dp
    val fontScale = LocalDensity.current.fontScale
    val controlHeight = (viewportHeight.dp - navigationInset -
        heroHeight - 10.dp).coerceAtLeast((PLAYER_CONTROLS_LEAST * fontScale.coerceIn(1f, 2f)).dp)
    // Turned sideways the player is laid out like the desktop's: the cover on the left, the controls on the right,
    // with no page to scroll (owner, 10 December 2026).
    val wide = LocalWindowInfo.current.containerSize.let { it.width > it.height }
    val allowScroll = !wide && (viewportHeight < PLAYER_STANDS_FROM || fontScale >= 1.3f)
    val scrollState = rememberScrollState()
    // Q18-079: the open queue locks the player's scrolling, so it opens at the top, wherever Open queue was pressed.
    LaunchedEffect(queueOpen) { if (queueOpen) scrollState.scrollTo(0) }
    // Feature 33: how light the cover is under the status bar sets the status icons' colour and the close and
    // heading ink. The video, live radio and the open queue are on dark, so they ask for nothing.
    val pictureLuminance = rememberTopLuminance(state.artworkUrl.takeUnless { state.video || state.live || queueOpen || wide },
        LocalWindowInfo.current.containerSize.width.toFloat(), heroHeight.value * density, (statusInset + RiffSpace.touch).value * density)
    val lightPicture = rememberLightPicture(pictureLuminance) == true
    ReportStatusBar("player", if (interactive) lightPicture else null, STATUS_PRIORITY_PLAYER)
    val swipeDrag by rememberUpdatedState(onSwipeDrag)
    val swipeRelease by rememberUpdatedState(onSwipeRelease)
    val swipeConnection = remember(scrollState) {
        object : NestedScrollConnection {
            private var pullDown = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput &&
                    (scrollState.value == 0 && available.y > 0f || pullDown > 0f)) {
                    val next = (pullDown + available.y).coerceAtLeast(0f)
                    val consumed = next - pullDown
                    pullDown = next
                    swipeDrag(consumed, android.os.SystemClock.uptimeMillis())
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pullDown > 0f) swipeRelease(-available.y)
                pullDown = 0f
                return Velocity.Zero
            }
        }
    }
    val preferences = LocalAccessibilitySettings.current
    // Feature 2: the player's glass bends its own backdrop, the blurred cover.
    val playerGlass = rememberRiffBackdrop()
    val playerGlassActive = playerGlass.takeUnless { state.video || state.live }
    // Feature 34.2: the cover's own colours, blurred, under the whole panel; the video and live radio stay on black.
    val interactiveNow by rememberUpdatedState(interactive)
    val panelPlaying by remember(playback) { derivedStateOf { interactiveNow && playback.state.playing } }
    var videoCoverAlpha by remember(state.mediaId) { mutableFloatStateOf(0f) }
    var animatedBackdrop by remember { mutableStateOf<Pair<String, PlayerBackdropImages>?>(null) }
    val living = rememberLivingBackdropState(panelPlaying && interactive, remotePlayer, dragging, queueOpen) { videoCoverAlpha }
    Box(Modifier.fillMaxWidth().fillMaxHeight()) {
        val queueShown = androidx.compose.animation.core.animateFloatAsState(if(queueOpen) 1f else 0f, GlassMotion.timed(GlassMotion.playerMs,motion), label="queue scrim")
        // The background is a surface of its own under the rows: while the player moves it is drawn once into a layer and
        // only fades, at its own size and place; nothing in it is drawn again per frame.
        val surface = Modifier.matchParentSize().graphicsLayer { alpha = surfaceAlpha(); compositingStrategy = if (interactive) CompositingStrategy.Auto else CompositingStrategy.Offscreen }
        val moved = remember(state.mediaId, preferences.animatedCovers, motion.reduced) { if (preferences.animatedCovers && !motion.reduced) movingBackdrop(state.mediaId) else null }
        val covered by rememberUpdatedState(interactive && songTransition.blend == null)
        if(state.video || state.live) Box(surface.background(Color.Black))
        else PlayerBackdrop(state.artworkUrl, { artworkColor.value }, surface, glass = playerGlass, queueShown = { queueShown.value }, living = living, overrideImages = animatedBackdrop?.takeIf { it.first == state.mediaId }?.second ?: moved) { covered && coverShown(coverOf(state.mediaId, state.artworkUrl)) }
        CompositionLocalProvider(LocalRiffBackdrop provides playerGlassActive, LocalPageBackdrop provides playerGlassActive) {
        val hero: @Composable (Modifier) -> Unit = { heroModifier -> Box(heroModifier
            .then(if ((interactive || dragging) && !allowScroll && !queueOpen) Modifier.pointerInput(state.mediaId,queueOpen) {
            var pull = 0f
            var lastTime = 0L
            var velocity = 0f
            detectVerticalDragGestures(onVerticalDrag = { change, amount ->
                val next = (pull + amount).coerceAtLeast(0f)
                val consumed = next - pull
                pull = next
                if (consumed != 0f) {
                    if (lastTime > 0L) velocity = -consumed * 1000f /
                        (change.uptimeMillis - lastTime).coerceAtLeast(1L)
                    lastTime = change.uptimeMillis
                    swipeDrag(consumed, change.uptimeMillis)
                    change.consume()
                }
            }, onDragEnd = {
                if (pull > 0f) swipeRelease(velocity)
                pull = 0f
                lastTime = 0L
                velocity = 0f
            }, onDragCancel = {
                if (pull > 0f) swipeRelease(0f)
                pull = 0f
                lastTime = 0L
                velocity = 0f
            })
        } else Modifier)) {
            SharedTransitionLayout {
            AnimatedContent(queueOpen,transitionSpec={fadeIn(GlassMotion.timed(GlassMotion.playerMs,motion)) togetherWith fadeOut(GlassMotion.exit(GlassMotion.playerMs,motion))},label="queue artwork morph",modifier=Modifier.fillMaxSize()) {open->
            val queueVisibility=this
            if(open) {
                InlineQueue(playback,provider,onQueueClose,onLike={
                    if(!provider.capabilities.like.available) onNotice(provider.capabilities.like.reason?:CHECKING_ACCOUNT_NOTICE) else scope.launch {
                        provider.setSongLike(videoId,!favorite).fold(onSuccess={uiHaptic(if(favorite) HapticCue.Confirm else HapticCue.Favorite);unlikedOffPhone(collections,providerTrack(),!favorite)},onFailure={uiHaptic(HapticCue.Reject);onNotice(it.message?:string(R.string.could_not_save_like))})
                    }
                },onMore={moreExpanded=true},onMoreBounds={moreAnchor=it},artworkModifier=Modifier.sharedBounds(rememberSharedContentState("queue-art"),this))
            } else Box(Modifier.fillMaxSize()) {
            songTransition.SongContentFade(
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = artworkAlpha() }) { song ->
                val itemId=song.mediaId;val itemArtwork=song.artworkUrl;val renderer=song.renderer
                Box(Modifier.fillMaxSize().pointerInput(itemId, hasQueue) {
                    detectHorizontalDragGestures(onHorizontalDrag = { change, amount ->
                        dragX += amount
                        change.consume()
                    }, onDragEnd = {
                        if (hasQueue && dragX < -65.dp.toPx()) {playback.next();uiHaptic(HapticCue.Skip)}
                        if (hasQueue && dragX > 65.dp.toPx()) {playback.previousSong();uiHaptic(HapticCue.SkipBack)}
                        dragX = 0f
                    }, onDragCancel = { dragX = 0f })
                }.doubleTapSeek(!state.live && renderer != 2 && itemId == state.mediaId, seekNudge, playback, state.durationMs)) {
                    HeroPauseZoom(playback, itemId.isNotBlank() && itemId == state.mediaId, interactive, queueOpen, renderer == 1, Modifier.fillMaxSize()) { videoScale ->
                        if(renderer==2) InlineYouTubeVideo(playback,itemId.removePrefix("yt:"),Modifier.fillMaxSize())
                        else if(renderer==1) NativeSongVideo(playback,Modifier.fillMaxSize(),scale=videoScale)
                        else if(itemId==state.mediaId) HeroArtwork(
                            mediaId = itemId, title = song.title, artist = song.artist, album = state.album,
                            artworkUrl = coverOf(itemId, itemArtwork),
                            playing = panelPlaying, interactive = interactive, dragging = dragging, queueOpen = queueOpen,
                            modifier = Modifier.fillMaxSize().sharedBounds(rememberSharedContentState("queue-art"),queueVisibility),
                            onVideoAlphaChanged = { videoCoverAlpha = it },
                            onAnimatedBackdropChanged = { imgs ->
                                if (imgs != null) animatedBackdrop = itemId to imgs
                                else if (animatedBackdrop?.first == itemId) animatedBackdrop = null
                            })
                        else PlayerArtwork(coverOf(itemId, itemArtwork),
                            Modifier.fillMaxSize().sharedBounds(rememberSharedContentState("queue-art"),queueVisibility))
                    }
                    SeekNudgeOverlay(seekNudge)
                }
            }
            Edition.statsUi?.Line(playback, preferences.playerStats && !queueOpen,
                Modifier.align(Alignment.BottomCenter).padding(bottom = RiffSpace.item).graphicsLayer { alpha = artworkAlpha() })
            // No fade over the artwork (Q18-002, the owner's choice): the close button and the heading carry their own shadows.
            CompositionLocalProvider(LocalLightPicture provides lightPicture) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .then(if (wide) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier)
                .padding(top = statusInset + 2.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = hapticClick(onClose),enabled=!queueOpen, modifier = Modifier.testTag("player_close")) {
                    OverPictureIcon(Icons.Rounded.Close, string(R.string.close_player))
                }
                // No "NOW PLAYING" heading beside the close button (owner, 13 Nov).
                Spacer(Modifier.weight(1f))
            }
            }
        }
            }
            }
            }
        }
        val controls: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().graphicsLayer {alpha=if(queueOpen) 0f else 1f}.then(if(queueOpen) Modifier.clearAndSetSemantics {} else Modifier), verticalAlignment = Alignment.CenterVertically) {
            songTransition.SongContentFade(Modifier.weight(1f)) {song->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val titleStyle = TextStyle(fontFamily = InterDisplayFamily, fontSize = RiffPlayer.title, fontWeight = FontWeight.Bold, letterSpacing = RiffPlayer.titleTracking)
                val scrollTitle = playerTitleScrolls(motion.reduced, fontScale, interactive, queueOpen, dragging)
                var titleRowWidth by remember { mutableIntStateOf(0) }
                val titleMeasurer = rememberTextMeasurer()
                val titleOverflows = scrollTitle && titleRowWidth > 0 && remember(song.title, titleMeasurer) {
                    titleMeasurer.measure(song.title, titleStyle, maxLines = 1, softWrap = false).size.width }.let { it > titleRowWidth }
                Text(song.title, color = White, style = titleStyle,
                    maxLines = if (scrollTitle) 1 else if (fontScale >= 1.5f) 2 else 1,
                    overflow = if (scrollTitle) TextOverflow.Clip else TextOverflow.Ellipsis, softWrap = !scrollTitle,
                    modifier = Modifier.lyricsSharedBounds("song-title:${song.mediaId}").graphicsLayer { alpha = sharedContentAlpha() }
                        .onGloballyPositioned {
                            if(song.mediaId==state.mediaId) onMorphElementBounds("title", it) }
                        .onSizeChanged { titleRowWidth = it.width }
                        .playerTitleMarquee(scrollTitle, titleOverflows)
                        .then(if (scrollTitle) Modifier.testTag("player_title_marquee") else Modifier))
                if (remotePlayer) wifiSyncLink?.connected?.let { laptop ->
                    Text(string(R.string.wifi_sync_continued_on, laptop.name), color = Pink, style = RiffText.subtitle,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(playerArtistLabel(song.artist), color = White.copy(alpha = .55f), fontSize = RiffPlayer.artist,
                    maxLines = if (fontScale >= 1.5f) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.lyricsSharedBounds("song-artist:${song.mediaId}")
                        .then(if(state.source=="YouTube Music" && !queueOpen && song.mediaId==state.mediaId) Modifier.clickable(onClick = hapticClick(onArtist)).testTag("player_artist") else Modifier)
                        .graphicsLayer { alpha = sharedContentAlpha() }
                        .onGloballyPositioned {
                            if(song.mediaId==state.mediaId) onMorphElementBounds("artist", it) })
            }
            }
            // A server's song has no place among YouTube Music's likes.
            if (state.source != "Jellyfin") IconButton(onClick = {
                if(!provider.capabilities.like.available) onNotice(provider.capabilities.like.reason?:CHECKING_ACCOUNT_NOTICE)
                else { likeBusy=true;scope.launch {
                    provider.setSongLike(videoId,!favorite).fold(onSuccess={
                        uiHaptic(HapticCue.Confirm)
                        unlikedOffPhone(collections,providerTrack(),!favorite)
                        onNotice(if(!favorite) string(R.string.liked_on_youtube_music) else string(R.string.removed_from_youtube_music_liked_songs))
                    },onFailure={uiHaptic(HapticCue.Reject);onNotice(it.message?:string(R.string.could_not_save_like))});likeBusy=false
                } }
            }, enabled = state.source == "YouTube Music" && !likeBusy && !queueOpen, modifier = Modifier.size(RiffPlayer.circle)
                // The owner's design (phone checks 29 Oct, item 4): the star and the three dots stand on their own.
                .testTag("playback_favorite").semantics {
                    contentDescription = string(R.string.like_on_youtube_music); stateDescription = if(favorite) string(R.string.liked) else string(R.string.not_liked)
                }) {
                Icon(if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, contentDescription = null,
                    tint = White, modifier = Modifier.popsWith(favorite to state.mediaId).size(RiffPlayer.circleIcon))
            }
            Spacer(Modifier.width(RiffSpace.item))
            Box {
                IconButton(onClick = { uiHaptic();  moreExpanded = true },
                    enabled=!queueOpen,modifier = Modifier.size(RiffPlayer.circle)
                        .testTag("player_more").onGloballyPositioned {if(!queueOpen) {val r=it.boundsInWindow();moreAnchor=androidx.compose.ui.unit.IntRect(r.topLeft.round(),r.bottomRight.round())}}) {
                    Icon(Icons.Rounded.MoreHoriz, contentDescription = string(R.string.more_song_options),
                        tint = White, modifier = Modifier.size(RiffPlayer.circleIcon))
                }
                PlayerActionMenu(expanded = moreExpanded, onDismissRequest = { moreExpanded = false }, anchorBounds=moreAnchor) {
                    if(state.source=="YouTube Music") DownloadSongAction(providerTrack(),onNotice,onDismiss={moreExpanded=false},scope=scope)
                    ContinueOnLaptopAction(onNotice) {moreExpanded=false}
                    // Encore keys a play by its media id, so a file on the phone has a history too; live radio has none.
                    if(!state.live) EncoreHistoryAction(EncoreKind.SONG,state.mediaId,state.title) {moreExpanded=false}
                    if (state.source == "YouTube Music" && !state.live) Edition.WatchActions(providerTrack(), providerTrack().artistId, { playback.currentPositionMs() }) { moreExpanded = false }
                    // Owner, 9 November 2026: the star, the queue and the library have their own buttons; one Share asks
                    // which link; Never play also tells YouTube Music; the sound tools sit together under Playback tools.
                    val options = if (state.source == "YouTube Music")
                        listOf("About this song", "Add to playlist", if (Edition.plus && !state.live) "Sounds like this" else "",
                            "Share song", "View album", "View artist", "Playback tools", "Stats for nerds",
                            if(providerTrack().videoId in pins) "Unpin from speed dial" else "Pin to speed dial") + nowPlayingNeverPlay(context,state).map { neverPlayLabel(context,it) }
                        else listOf("About this song", "Playback tools", "Stats for nerds")
                    editionPlayerOptions(options).filter { it != "Share song" || songShareText("", "", providerTrack().videoId) != null }.forEach { option ->
                        SongActionItem(option, onClick = {
                            moreExpanded = false
                            when (option) {
                                "Never play this song", "Play this song again", "Never play this artist", "Play this artist again" ->
                                    nowPlayingNeverPlay(context,state).firstOrNull { neverPlayLabel(context,it) == option }?.let { entry -> scope.launch {
                                        neverPlayEverywhere(context, provider, playback, entry, NotInterestedEntry(videoId,state.title,state.artist,state.artworkUrl), null, onNotice) } }
                                "Sounds like this" -> Edition.playSimilarSongs(context, providerTrack(), playback, onNotice)
                                "View artist" -> onArtist()
                                "View album" -> onAlbum()
                                "Add to playlist" -> playlistTrack=providerTrack()
                                "Playback tools" -> toolsExpanded = true
                                "Stats for nerds" -> nerdStatsVisible=true
                                "Share song" -> shareVisible = true
                                "About this song" -> if (Edition.songBackground) backgroundVisible = true else creditsVisible = true
                                "Pin to speed dial", "Unpin from speed dial" -> toggleSpeedDialPin(context, providerTrack().homeCard(), onNotice)
                            }
                        })
                    }
                }
                PlayerActionMenu(expanded = toolsExpanded, onDismissRequest = { toolsExpanded = false }, anchorBounds = moreAnchor,
                    paneTitle = string(R.string.playback_tools)) {
                    val tools = if (remotePlayer) listOf("Sleep timer")
                        else listOf("Sleep timer", "Playback speed", singOption(state), if (Edition.plus) "Sound effects" else "", "Equalizer")
                    editionPlayerOptions(tools).forEach { option ->
                        SongActionItem(if(option=="Sleep timer" && playback.state.sleepDeadlineMs>0) string(R.string.sleep_timer_x_min, sleepMinutesRemaining(playback.state.sleepDeadlineMs,android.os.SystemClock.elapsedRealtime())) else option, onClick = {
                            toolsExpanded = false
                            when (option) {
                                "Sleep timer" -> sleepTimerVisible=true
                                "Playback speed" -> speedVisible=true
                                "Sing" -> singVisible = true
                                "Sound effects" -> soundSheetVisible = true
                                "Equalizer" -> onEqualizer()
                            }
                        })
                    }
                }
            }
        }
        if(preferences.playerLyricLine && !state.live && !state.video && fontScale < 1.5f)
            PlayerLyricLine(playback, provider, visible = !queueOpen, resting = interactive, onLyrics = onLyrics)
        SeekControl(playback, state.mediaId, state.durationMs, rememberSeekLyrics(state, provider))
        PlayerTransport(playback, hasQueue, transportAlpha, sharedContentAlpha, onMorphElementBounds)
        AudioOutputControls(onLyrics = onLyrics, onQueue = onQueue, onNotice = onNotice,
            localPlaying = { !remotePlayer && playback.state.playing })
        PlayerStatus(playback, { uiHaptic(); sleepTimerVisible = true }, onFailureAction)
        }
        if (wide) {
            // Sideways, as on the desktop: the cover fills the left side from edge to edge and dissolves into the
            // controls on the right, which always fit without scrolling (owner, 10 December 2026).
            Box(Modifier.fillMaxSize().preferredFrameRate(LocalUiRefreshRate.current).graphicsLayer { alpha = controlsAlpha() }) {
                if (queueOpen) hero(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing))
                else {
                    CompositionLocalProvider(LocalCoverFadeSideways provides true) {
                        hero(Modifier.fillMaxHeight().fillMaxWidth(WIDE_COVER_SHARE).testTag("player_wide_artwork"))
                    }
                    WideControls(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(.5f)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))
                        .padding(start = WidePlayer.controlsGap, end = WidePlayer.controlsEnd, top = WidePlayer.controlsGap,
                            bottom = WidePlayer.controlsGap).testTag("player_wide_controls"), controls)
                }
            }
        } else {
        Column(Modifier.fillMaxWidth().fillMaxHeight().preferredFrameRate(LocalUiRefreshRate.current).graphicsLayer { alpha = controlsAlpha() }
            .then(if(queueOpen) Modifier else Modifier.nestedScroll(swipeConnection))
            .verticalScroll(scrollState, enabled = (interactive || dragging) && allowScroll && !queueOpen)
            .padding(bottom = bottomSpace),
            verticalArrangement = Arrangement.Top) {
            hero(Modifier.fillMaxWidth().height(playerHeroHeight(viewportHeight, bottomSpace, queueOpen)))
            // Where the page scrolls, the controls take the room they need: at a fixed height on a short screen the
            // last rows were squeezed under the ones above them (Q13).
            Column(Modifier.fillMaxWidth().then(if(allowScroll) Modifier.heightIn(min = controlHeight) else Modifier.height(controlHeight))
                .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween) {
                controls()
            }
        }
        }
        }
    }
    if (backgroundVisible) Edition.SongBackgroundPanel(state.title, state.artist) { backgroundVisible = false }
    if (singVisible) Edition.SingPanel(playback) { singVisible = false }
    if (soundSheetVisible) Edition.PlayerSoundSheet { soundSheetVisible = false }
    if (shareVisible) ShareSongChoice(state.title, state.artist, videoId, { share(it) }) { shareVisible = false }
    if (creditsVisible) FrostedAlertDialog(onDismissRequest = { creditsVisible = false },
        title = { Text(string(R.string.about_this_song), color = White) },
        text = {
            Text(string(R.string.x_x_full_contributor_credits_are_unavailable, state.title, state.artist),
                color = White)
        },
        confirmButton = { TextButton(onClick = { uiHaptic();  creditsVisible = false }) {
            Text(string(R.string.done), color = Pink)
        } })
}

/**
 * What recovery tells the user (Q07): a notice while it waits for a connection, or a failure with
 * what can be done about it. Waiting is not a failure: Pause ends it, and nothing else needs doing.
 */

/** The transport row (3.4.3): it reads only shuffle, repeat, play state and whether a song is loaded. */
@Composable
private fun PlayerTransport(playback: PlaybackGateway, hasQueue: Boolean, transportAlpha: () -> Float, sharedContentAlpha: () -> Float,
    onMorphElementBounds: (String, androidx.compose.ui.layout.LayoutCoordinates) -> Unit) {
    val t by remember(playback) { derivedStateOf { playback.state.let { TransportView(it.shuffle, it.playing, it.repeat, it.mediaId.isNotEmpty()) } } }
        Row(Modifier.fillMaxWidth().graphicsLayer { alpha = transportAlpha() },
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically) {
            TransportButton(RoundedTransportIcons.Shuffle,
                if (t.shuffle) string(R.string.shuffle_on) else string(R.string.shuffle_off), playback::toggleShuffle,
                modifier = Modifier.testTag("playback_shuffle"), active = t.shuffle,
                enabled = hasQueue, diameter = RiffPlayer.toggle, iconSize = RiffPlayer.toggleIcon, toggle = true, cue = HapticCue.Spin)
            TransportButton(Icons.Rounded.FastRewind, string(R.string.previous_track), playback::previous,
                // Q18-063: Previous starts a song on its own again, so it is never greyed while a song is loaded.
                modifier = Modifier.testTag("playback_previous"), enabled = t.loaded,
                diameter = RiffPlayer.skip, iconSize = RiffPlayer.skipIcon, cue = HapticCue.SkipBack)
            TransportButton(if (t.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (t.playing) string(R.string.pause) else string(R.string.play), playback::toggle,
                modifier = Modifier.testTag("playback_toggle")
                    .graphicsLayer { alpha = sharedContentAlpha() }
                    .onGloballyPositioned {
                        onMorphElementBounds("play", it) },
                diameter = RiffPlayer.play, iconSize = RiffPlayer.playIcon, cue = if (t.playing) HapticCue.Pause else HapticCue.Play)
            TransportButton(Icons.Rounded.FastForward, string(R.string.next_track), playback::next,
                modifier = Modifier.testTag("playback_next")
                    .graphicsLayer { alpha = sharedContentAlpha() }
                    .onGloballyPositioned {
                        onMorphElementBounds("next", it) }, enabled = hasQueue,
                diameter = RiffPlayer.skip, iconSize = RiffPlayer.skipIcon, cue = HapticCue.Skip)
            TransportButton(if (t.repeat == 1) RoundedTransportIcons.RepeatOne else RoundedTransportIcons.Repeat,
                when (t.repeat) { 1 -> string(R.string.repeat_one); 2 -> string(R.string.repeat_all); else -> string(R.string.repeat_off) },
                playback::cycleRepeat, modifier = Modifier.testTag("playback_repeat"),
                active = t.repeat != 0, diameter = RiffPlayer.toggle, iconSize = RiffPlayer.toggleIcon, toggle = true)
        }
}

private data class TransportView(val shuffle: Boolean, val playing: Boolean, val repeat: Int, val loaded: Boolean)

/** The sleep-timer countdown and what went wrong, each read here alone (3.4.3). */
@Composable
private fun PlayerStatus(playback: PlaybackGateway, onSleepTimer: () -> Unit, onFailureAction: (FailureAction) -> Unit) {
    val sleep by remember(playback) { derivedStateOf { playback.state.sleepDeadlineMs } }
    val problem by remember(playback) { derivedStateOf { playback.state.let { Triple(it.notice, it.error, it.playback.failure) } } }
    Unfolding(sleep.takeIf { it > 0 }) { SleepTimerCountdown(it, onSleepTimer) }
    PlaybackProblem(problem.first, problem.second, problem.third, onFailureAction)
}

/**
 * What NowPlayingPanel's own body shows (3.4.3): the fields its children read for themselves (transport, sleep timer,
 * problems, the queue) are left at their defaults, so a change to them does not recompose the panel.
 */
private fun PlaybackUiState.forPanel() = copy(playing = false, wantsPlayback = false, positionMs = 0, shuffle = false,
    repeat = 0, sleepDeadlineMs = 0, error = null, notice = null, queue = emptyList(), index = 0, playback = PlaybackState())

@Composable
internal fun PlaybackProblem(notice: String?, error: String?, failure: PlaybackFailure?, onAction: (FailureAction) -> Unit) {
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Unfolding(notice) { Text(it, color = White.copy(alpha = .78f), modifier = Modifier.testTag("playback_notice")) }
        Unfolding(error) {
            Text(it, color = Pink, modifier = Modifier.testTag("playback_error"))
            Row { failure?.actions().orEmpty().forEach { action ->
                TextButton(onClick = hapticClick { onAction(action) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("playback_${action.name.lowercase()}")) {
                    Text(action.label, color = White) }
            } }
        }
    }
}

/**
 * Q18-083: a like is YouTube's alone and no longer adds the song to Riff's list on this phone; an unlike also takes
 * it off that list, so a song the owner no longer likes is not left under Liked songs.
 */
internal fun unlikedOffPhone(collections: LocalCollections, track: ProviderTrack, liked: Boolean) {
    if (!liked) collections.setOnlineFavorite(track, false)
}

/**
 * The player's top area: half the window for the artwork; the whole window above the navigation bar for the open
 * queue (Q18-079), which at the largest text needed more than half for its heading alone.
 */
internal fun playerHeroHeight(viewportHeightDp: Float, bottomSpace: Dp, queueOpen: Boolean): Dp {
    val half = (viewportHeightDp / 2f).dp
    return if (queueOpen) (viewportHeightDp.dp - bottomSpace).coerceAtLeast(half) else half
}
