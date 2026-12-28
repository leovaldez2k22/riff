package com.musicglass.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.min
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

/**
 * Owner, 9 December 2026 ("podcasts should function exactly like how the phone version behaves"): an episode's
 * player, in the song player's place, ported from the phone's `EpisodePlayer.kt`. The show's cover or the moving
 * picture, the episode's film as its seek bar, back 15 and forward 30, its chapters and the words under it. Lyrics,
 * Sing and Automix have no place here.
 */
internal object EpisodeWatch {
    /** Listen or Watch, as the phone's `PlaybackModes.watch`: chosen in the player, or by an episode's Watch button. */
    var watch by mutableStateOf(false)
    /**
     * Owner (#5): remembers the track ID when the video player is minimized into the miniplayer so expanding the
     * miniplayer reopens the video player instead of the audio player.
     */
    @Volatile var minimizedVideoTrackId: String? = null
}

@Composable
internal fun EpisodePlayerRedesign(
    snapshot: HostSnapshot,
    position: State<Long>,
    progress: () -> Float,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
    watchFirst: Boolean = false,
    onClose: () -> Unit = { dispatch(DesktopCommand.CloseFocusedPlayer) },
) {
    val track = snapshot.currentTrack
    val id = track.id.removePrefix("youtube:").removePrefix("yt:")
    // Owner's bug round, 10 December 2026 (FP2): music videos and an episode's Watch open this player, in Watch.
    LaunchedEffect(id, watchFirst) {
        if (watchFirst) {
            EpisodeWatch.watch = true
            if (track.id.isNotBlank()) EpisodeWatch.minimizedVideoTrackId = track.id
        }
    }
    val length = track.durationMs.coerceAtLeast(0L)
    val showName = track.album.ifBlank { track.artist }
    val showId = track.albumId?.takeIf(::showId)
    val film by produceState(EpisodeFilmStore.known(id), id, length) { value = EpisodeFilmStore.film(id, length) }
    val about by produceState(EpisodeFilmStore.knownAbout(id).orEmpty(), id, length) { value = EpisodeFilmStore.about(id, length) }
    val parts = remember(about, length) { chapters(about, length) }
    val still = film?.still == true
    val watch = EpisodeWatch.watch && !still
    LaunchedEffect(still) { if (still && EpisodeWatch.watch) EpisodeWatch.watch = false }

    // A hand on the film decides where it stands until it lets go.
    var held by remember(id) { mutableStateOf(false) }
    var moment by remember(id) { mutableLongStateOf(0L) }
    val at: () -> Long = { if (held) moment else position.value }
    fun seek(to: Long) = dispatch(DesktopCommand.SeekTo(to.coerceIn(0L, (length - 1000L).coerceAtLeast(0L))))

    val tone by rememberArtworkTone(track)
    val scroll = rememberScrollState()
    var queueOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf<Rect?>(null) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var full by remember(id) { mutableStateOf(false) }
    val soundClock = rememberSoundClock(position)
    // Owner, 12 December 2026: the sound waits for the picture, and a ring turns while it comes.
    val hold = remember(id) { VideoSoundHold() }
    val picture = rememberVideoPicture(id, enabled = watch, playing = snapshot.isPlaying || hold.held,
        maxHeight = VideoQuality.of(snapshot.videoQuality).maxHeight, positionMs = soundClock, fromAnywhere = true)
    val pictureWaiting by rememberPictureWaiting(picture, watch, snapshot.isPlaying || hold.held)
    DriveVideoSoundHold(hold, id, picture, watch, stalled = pictureWaiting && picture.status.value == VideoPictureStatus.Showing,
        playWhenReady = snapshot.playWhenReady, dispatch = dispatch)

    Box(
        modifier.fillMaxSize()
            .graphicsLayer { alpha = progress().coerceIn(0f, 1f) }
            .background(RiffEpisodePlayer.ground)
            .drawBehind {
                drawRect(Brush.verticalGradient(0f to tone, RiffEpisodePlayer.toneMid to lerp(RiffEpisodePlayer.ground, tone, RiffEpisodePlayer.toneMix), 1f to RiffEpisodePlayer.ground))
            }
            .testTag("episode_player"),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val high = maxHeight
            val wide = min(maxWidth, RiffEpisodePlayer.pageWidest)
            val cover = minOf(RiffEpisodePlayer.cover, wide - RiffEpisodePlayer.edge * 2, minOf(high * RiffEpisodePlayer.coverShare, high - RiffEpisodePlayer.playerTop - RiffEpisodePlayer.watchBelow).coerceAtLeast(RiffEpisodePlayer.coverLeast))
            // Owner, 10 December 2026: chapters stayed below the fold; on a wide window they stand beside the player.
            val notes = aboutWithout(about, parts)
            val besides = maxWidth >= RiffEpisodePlayer.besideFrom && (parts.isNotEmpty() || notes.isNotBlank())
            val sideScroll = rememberScrollState()
            val chaptersAndNotes: @Composable () -> Unit = {
                if (parts.isNotEmpty()) EpisodeChapters(parts, length, at) { seek(it); if (!snapshot.isPlaying) dispatch(DesktopCommand.TogglePlayPause) }
                notes.takeIf { it.isNotBlank() }?.let {
                    RiffText(it, style = RiffEpisodePlayer.about, color = RiffColors.white.copy(alpha = RiffEpisodePlayer.aboutAlpha),
                        modifier = Modifier.padding(RiffEpisodePlayer.edge).testTag("episode_about"), maxLines = Int.MAX_VALUE)
                }
                Spacer(Modifier.height(RiffEpisodePlayer.between))
            }
            Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight().riffVerticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(RiffEpisodePlayer.playerTop))
                EpisodeFront(
                    track = track, film = film, length = length, watch = watch, held = held, at = at, picture = picture, loading = pictureWaiting,
                    // Owner's bug round, 10 December 2026 (FP5): an episode's picture is a 16:9 frame, so Listen shows it
                    // 16:9 too, in the room the square cover had; Watch keeps its larger picture.
                    size = if (watch) Modifier.width(min(wide, minOf(high * RiffEpisodePlayer.watchShare, maxOf(high - RiffEpisodePlayer.playerTop - RiffEpisodePlayer.watchBelow, RiffEpisodePlayer.watchLeast)) * RiffEpisodePlayer.wide)).aspectRatio(RiffEpisodePlayer.wide)
                        else Modifier.width(min(wide, cover * RiffEpisodePlayer.wide)).aspectRatio(RiffEpisodePlayer.wide),
                    onFull = { full = true },
                )
                Column(Modifier.widthIn(max = wide).fillMaxWidth().padding(horizontal = RiffEpisodePlayer.edge).padding(top = RiffEpisodePlayer.findPad)) {
                    RiffText(track.title, style = RiffEpisodePlayer.episode, color = RiffColors.white, maxLines = 3,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("episode_title"))
                    Row(
                        Modifier.heightIn(min = RiffEpisodePlayer.touch)
                            .riffClickable(enabled = showId != null, role = Role.Button, label = showName, hover = HoverKind.None) {
                                showId?.let { dispatch(DesktopCommand.CloseFocusedPlayer); dispatch(DesktopCommand.BrowseProvider(it)) }
                            }
                            .testTag("episode_show"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RiffText(showName, style = RiffEpisodePlayer.show, color = RiffColors.white.copy(alpha = RiffEpisodePlayer.dim),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (showId != null) RiffIcon(RiffIcons.ChevronRight, tint = RiffColors.white.copy(alpha = RiffEpisodePlayer.dim),
                            modifier = Modifier.size(RiffEpisodePlayer.iconSize))
                    }
                }
                // As wide as what is around it: across the whole window it ran into the edges and the notes.
                EpisodeFilmStrip(film, length, parts, at, Modifier.widthIn(max = wide).padding(horizontal = RiffEpisodePlayer.edge).padding(top = RiffEpisodePlayer.filmTop),
                    onStart = { moment = position.value; held = true },
                    onEnd = { seek(moment); held = false },
                    onMove = { moment = it })
                EpisodeClocks(length, parts, at, Modifier.widthIn(max = wide))
                EpisodeControls(
                    // One that is still starting counts as playing, as in the bar: its button pauses (28 December 2026).
                    playing = snapshot.isPlaying || snapshot.playWhenReady || hold.held, speed = snapshot.episodePlaybackRate, length = length, modifier = Modifier.widthIn(max = wide),
                    onSpeed = { sheet = "speed" },
                    onSkip = { seek(position.value + it * 1000L) },
                    onPlay = { hold.toggle(dispatch) },
                    onQueue = { queueOpen = !queueOpen },
                )
                PlayerOutputRow(dispatch, Modifier.widthIn(max = wide).padding(horizontal = RiffEpisodePlayer.edge).padding(top = RiffEpisodePlayer.outputTop)
                    .testTag("episode_output"))
                EpisodeSleepCountdown(Modifier.widthIn(max = wide).padding(top = RiffEpisodePlayer.outputTop)) { sheet = "sleep" }
                if (!besides) Column(Modifier.widthIn(max = wide).fillMaxWidth()) { chaptersAndNotes() }
                else Spacer(Modifier.height(RiffEpisodePlayer.between))
            }
            if (besides) {
                Column(
                    Modifier.width(RiffEpisodePlayer.beside).fillMaxHeight().padding(end = RiffEpisodePlayer.besideGap)
                        .riffVerticalScroll(sideScroll).testTag("episode_beside"),
                ) {
                    Spacer(Modifier.height(RiffEpisodePlayer.playerTop))
                    chaptersAndNotes()
                }
            }
            }
            EpisodeTopBar(
                still = still, watch = watch, scrolled = { scroll.value > 0 }, tone = tone,
                onMode = { next ->
                    EpisodeWatch.watch = next
                    if (!next && EpisodeWatch.minimizedVideoTrackId == track.id) EpisodeWatch.minimizedVideoTrackId = null
                    else if (next && track.id.isNotBlank()) EpisodeWatch.minimizedVideoTrackId = track.id
                },
                onClose = {
                    if (watch && track.id.isNotBlank()) EpisodeWatch.minimizedVideoTrackId = track.id
                    onClose()
                },
                onMiniPlayer = {
                    if (watch && track.id.isNotBlank()) EpisodeWatch.minimizedVideoTrackId = track.id
                    dispatch(DesktopCommand.SetWindowMode(WindowMode.MiniCompact))
                },
                onMore = { anchor -> menuAnchor = anchor; menuOpen = true },
            )
        }
        // Owner's bug round, 10 December 2026 (PC1): the queue was a bare black slab against the window's edge. It is
        // now a rounded floating card below the window controls, and a click beside it closes it.
        EscapeLayer(queueOpen) { queueOpen = false }
        if (queueOpen) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { queueOpen = false } })
        AnimatedVisibility(queueOpen, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current)),
            exit = fadeOut(GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current)), modifier = Modifier.align(Alignment.CenterEnd)) {
            val queueShape = RoundedCornerShape(RiffEpisodePlayer.queueCorner)
            Box(Modifier.padding(top = RiffDesktop.captionRowHeight, end = RiffEpisodePlayer.queueInset, bottom = RiffEpisodePlayer.queueInset)
                .width(RiffEpisodePlayer.queueWidth).fillMaxHeight()
                .riffGlass(RiffGlassRole.Popup, queueShape).testTag("episode_queue_panel")) {
                FullPlayerRedesignQueuePanel(fullPlayerState(snapshot, null), position, dispatch, compact = true, modifier = Modifier.fillMaxSize())
            }
        }
        EpisodeMenu(
            open = menuOpen, anchor = menuAnchor, showId = showId, track = track,
            onDismiss = { menuOpen = false },
            onSheet = { menuOpen = false; sheet = it },
            dispatch = dispatch,
        )
        // Owner's bug round, 10 December 2026 (FP4): the enlarged picture had only play and close. It now opens the
        // Theater, the YouTube-style full player: seek bar with chapters, back 15 and on 30, speed, volume, keys.
        if (full && watch) {
            val setFull = LocalWindowFullScreen.current
            DisposableEffect(Unit) { setFull(true); onDispose { setFull(false) } }
            FullScreenPlayer(
                title = track.title, subtitle = showName, isLive = false,
                positionMs = position.value, durationMs = length, playing = snapshot.isPlaying || snapshot.playWhenReady || hold.held, chapters = parts,
                loading = pictureWaiting,
                speed = snapshot.episodePlaybackRate, volume = snapshot.volume, quality = snapshot.videoQuality,
                onPlayPause = { hold.toggle(dispatch) },
                onSeek = { seek(it) },
                onVolume = { dispatch(DesktopCommand.SetVolume(it)) },
                onSpeed = { dispatch(DesktopCommand.SetPlaybackSpeed(it, snapshot.currentEntryId)) },
                onQuality = { dispatch(DesktopCommand.SetVideoQuality(it)) },
                onSleep = { minutes -> dispatch(DesktopCommand.SetSleepTimer(sleepIn(minutes))) },
                onSoundOnly = { full = false; EpisodeWatch.watch = false },
                onClose = { full = false },
                cover = {
                    val f = film
                    if (rememberHasVideoFrame(picture.frame)) VideoFrameImage(picture.frame, track.title, Modifier.fillMaxSize())
                    else if (f != null && !f.still) EpisodeFilmPicture(f, length, at)
                    else Box(Modifier.fillMaxSize().trackArtwork(track))
                },
            )
        }
        val which = sheet
        RiffGlassPopup(
            expanded = which != null, onDismissRequest = { sheet = null }, anchor = null, veil = true,
            width = RiffToolDialog.compactWidth, paneTitle = if (which == "sleep") "Sleep timer" else "Playback speed",
        ) {
            Box(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.item)) {
                if (which == "sleep") SleepTimerTools() else PlaybackSpeedControls()
            }
        }
    }
}

/** "Sleep in 12:34" while a sleep timer runs, as the phone's SleepTimerCountdown; a click opens the timer. */
@Composable
private fun EpisodeSleepCountdown(modifier: Modifier, onClick: () -> Unit) {
    val host = LocalDesktopHost.current ?: return
    val sleep by host.collectSlice { it.sleep }
    if (sleep.mode != SleepMode.Deadline) return
    val left by produceState(sleep.deadlineMs - System.currentTimeMillis(), sleep.deadlineMs) {
        while (true) { value = sleep.deadlineMs - System.currentTimeMillis(); kotlinx.coroutines.delay(SLEEP_TICK_MS) }
    }
    val seconds = (left.coerceAtLeast(0L) + 999L) / 1000L
    val words = "Sleep in ${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    Row(
        modifier.fillMaxWidth().riffClickable(role = Role.Button, label = words, hover = HoverKind.None, onClick = onClick)
            .testTag("episode_sleep_countdown"),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RiffIcon(RiffIcons.Timer, tint = RiffColors.white.copy(alpha = RiffEpisodePlayer.dim), modifier = Modifier.size(RiffEpisodePlayer.sleepIcon))
        Spacer(Modifier.width(RiffEpisodePlayer.sleepGap))
        RiffText(words, style = RiffEpisodePlayer.sleep, color = RiffColors.white.copy(alpha = RiffEpisodePlayer.dim), tracked = false, maxLines = 1)
    }
}

private const val SLEEP_TICK_MS = 1_000L

/** The show's cover, or the moving picture with its full-screen button; the film's own picture until it moves. */
@Composable
private fun EpisodeFront(
    track: SongItem, film: EpisodeFilm?, length: Long, watch: Boolean, held: Boolean, at: () -> Long,
    picture: VideoPictureState, size: Modifier, onFull: () -> Unit, loading: Boolean = false,
) {
    val shape = RoundedCornerShape(if (watch) RiffEpisodePlayer.pictureCorner else RiffEpisodePlayer.coverCorner)
    Box(size.clip(shape).background(Color.Black).testTag("episode_picture")) {
        if (!watch) {
            Box(Modifier.fillMaxSize().trackArtwork(track))
            return@Box
        }
        val moving = rememberHasVideoFrame(picture.frame)
        if (moving) VideoFrameImage(picture.frame, track.title, Modifier.fillMaxSize())
        else Box(Modifier.fillMaxSize().trackArtwork(track))
        // While a hand looks for a place, or until the picture comes, the film's own picture of that moment.
        val seen by animateFloatAsState(if (held || !moving) 1f else 0f, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "film over the picture")
        if (seen > 0f && film != null && !film.still) Box(Modifier.fillMaxSize().graphicsLayer { alpha = seen }) { EpisodeFilmPicture(film, length, at) }
        if (loading && !held) VideoLoadingSpinner(Modifier.align(Alignment.Center))
        Box(
            Modifier.align(Alignment.BottomEnd).padding(RiffEpisodePlayer.fullButtonInset).size(RiffEpisodePlayer.touch).clip(CircleShape)
                .background(Color.Black.copy(alpha = RiffEpisodePlayer.fullButtonGround))
                .riffClickable(role = Role.Button, label = "Full screen", hover = HoverKind.None, onClick = onFull)
                .testTag("episode_full_open"),
            contentAlignment = Alignment.Center,
        ) { RiffIcon(RiffIcons.Fullscreen, tint = RiffColors.white, modifier = Modifier.size(RiffEpisodePlayer.iconSize)) }
    }
}

/** The large picture of the moment [at], from the film's largest level. */
@Composable
private fun EpisodeFilmPicture(film: EpisodeFilm, length: Long, at: () -> Long) {
    val now by rememberUpdatedState(at)
    val k by remember(film) { derivedStateOf { frameAt(now(), length) } }
    val level = film.levels.last()
    val spot = remember(film, k) { level.at(frameMs(k, length), length) }
    val sheet by produceState<ImageBitmap?>(null, spot.sheet) { value = EpisodeFilmStore.sheet(spot.sheet) }
    val image = sheet ?: return
    Box(Modifier.fillMaxSize().drawBehind {
        drawImage(image, srcOffset = IntOffset(spot.x, spot.y), srcSize = IntSize(level.width, level.height),
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Low)
    })
}

/**
 * The episode's film as its seek bar, as on the phone: its pictures from start to end run under a fixed needle, the
 * holes run with it, and the chapters are marks. Dragging looks inside; letting go goes there.
 */
@Composable
private fun EpisodeFilmStrip(
    film: EpisodeFilm?, lengthMs: Long, chapters: List<Chapter>, at: () -> Long, modifier: Modifier,
    onStart: () -> Unit, onEnd: () -> Unit, onMove: (Long) -> Unit,
) {
    val density = LocalDensity.current
    val frame = with(density) { RiffEpisodePlayer.frame.toPx() }
    val whole = frame * FILM_FRAMES
    val pictures = remember(film) { mutableStateMapOf<Int, ImageBitmap>() }
    val now by rememberUpdatedState(at)
    val move by rememberUpdatedState(onMove)
    val accent = LocalAccent.current
    if (film != null) LaunchedEffect(film) {
        snapshotFlow { frameAt(now(), lengthMs) }.collectLatest { middle ->
            // From the middle out: what is on screen first.
            (0..FILM_AROUND).flatMap { listOf(middle + it, middle - it) }.distinct()
                .filter { it in 0 until FILM_FRAMES && it !in pictures }
                .forEach { k ->
                    val spot = film.small.at(frameMs(k, lengthMs), lengthMs)
                    EpisodeFilmStore.sheet(spot.sheet)?.let { pictures[k] = cropFrame(it, spot, film.small) }
                }
        }
    }
    val held = remember { longArrayOf(0L) }
    val rest = remember { floatArrayOf(0f) }
    Box(
        modifier.fillMaxWidth().height(RiffEpisodePlayer.film).clip(RoundedCornerShape(RiffEpisodePlayer.pictureCorner))
            .draggable(
                rememberDraggableState { dx -> rest[0] -= dx / whole * lengthMs; move((held[0] + rest[0].toLong()).coerceIn(0, (lengthMs - 1000).coerceAtLeast(0))) },
                Orientation.Horizontal, enabled = lengthMs > 0,
                onDragStarted = { onStart(); held[0] = now(); rest[0] = 0f }, onDragStopped = { onEnd() },
            )
            .drawBehind { drawFilm(pictures, if (lengthMs > 0) now().toFloat() / lengthMs else 0f, frame, film?.still == true, chapters, lengthMs, accent) }
            .testTag("episode_film"),
    )
}

/** One frame of a storyboard sheet, cut out once so the strip draws it like any picture. */
private fun cropFrame(sheet: ImageBitmap, spot: FrameSpot, level: FrameLevel): ImageBitmap {
    val out = ImageBitmap(level.width, level.height)
    androidx.compose.ui.graphics.Canvas(out).drawImageRect(sheet, IntOffset(spot.x, spot.y), IntSize(level.width, level.height),
        IntOffset.Zero, IntSize(level.width, level.height), androidx.compose.ui.graphics.Paint())
    out.asSkiaBitmap().setImmutable()
    return out
}

private fun DrawScope.drawFilm(pictures: Map<Int, ImageBitmap>, part: Float, frame: Float, still: Boolean, chapters: List<Chapter>, lengthMs: Long, accent: Color) {
    drawRect(RiffEpisodePlayer.celluloid)
    val start = size.width / 2 - part * frame * FILM_FRAMES
    val top = RiffEpisodePlayer.holes.toPx()
    val high = size.height - 2 * top
    val gap = RiffEpisodePlayer.frameGap.toPx()
    for (k in 0 until FILM_FRAMES) {
        val x = start + k * frame
        if (x > size.width || x + frame < 0) continue
        val place = IntOffset((x + gap).roundToInt(), top.roundToInt())
        val room = IntSize((frame - 2 * gap).roundToInt(), high.roundToInt())
        val picture = pictures[k]
        if (picture != null) drawImage(picture, dstOffset = place, dstSize = room, alpha = if (still) RiffEpisodePlayer.stillLight else 1f, filterQuality = FilterQuality.Low)
        else drawRect(RiffPageColour.slot, Offset(place.x.toFloat(), place.y.toFloat()), Size(room.width.toFloat(), room.height.toFloat()))
    }
    // The holes run with the film.
    val step = RiffEpisodePlayer.holeStep.toPx()
    val hole = Size(RiffEpisodePlayer.hole.toPx(), RiffEpisodePlayer.holeHigh.toPx())
    val edge = RiffEpisodePlayer.holeEdge.toPx()
    val holeColour = Color.White.copy(alpha = RiffEpisodePlayer.holeAlpha)
    var x = (start % step + step) % step - step
    while (x < size.width) {
        if (x + hole.width > start && x < start + frame * FILM_FRAMES) {
            drawRect(holeColour, Offset(x, edge), hole)
            drawRect(holeColour, Offset(x, size.height - edge - hole.height), hole)
        }
        x += step
    }
    if (lengthMs > 0) chapters.forEach { c ->
        if (c.startMs > 0) {
            val mark = start + c.startMs.toFloat() / lengthMs * frame * FILM_FRAMES
            val wide = RiffEpisodePlayer.mark.toPx()
            drawRect(Color.Black.copy(alpha = RiffEpisodePlayer.chapterShade), Offset(mark - wide, 0f), Size(wide * 2, size.height))
            drawRect(Color.White.copy(alpha = RiffEpisodePlayer.chapterLine), Offset(mark - wide / 2, 0f), Size(wide, size.height))
        }
    }
    val needle = RiffEpisodePlayer.needle.toPx()
    val middle = size.width / 2
    drawRect(accent.copy(alpha = RiffEpisodePlayer.needleGlow), Offset(middle - needle * 1.5f, 0f), Size(needle * 3, size.height))
    drawRoundRect(accent, Offset(middle - needle / 2, 0f), Size(needle, size.height), CornerRadius(needle / 2))
}

/** Where it is, the chapter that is in, and what is left. */
@Composable
private fun EpisodeClocks(length: Long, chapters: List<Chapter>, at: () -> Long, modifier: Modifier) {
    val now by rememberUpdatedState(at)
    val second by remember { derivedStateOf { now() / 1000 } }
    Row(
        modifier.fillMaxWidth().padding(horizontal = RiffEpisodePlayer.edge).padding(top = RiffSpace.item),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap),
    ) {
        RiffText(episodeClock(second * 1000), style = RiffEpisodePlayer.line, color = RiffColors.white, maxLines = 1, modifier = Modifier.testTag("episode_at"))
        RiffText(chapters.getOrNull(chapterAt(chapters, second * 1000))?.title.orEmpty(), style = RiffEpisodePlayer.moment, color = RiffColors.white,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).testTag("episode_chapter"))
        RiffText(if (length > 0) "-" + episodeClock(length - second * 1000) else "", style = RiffEpisodePlayer.line, color = RiffColors.white,
            maxLines = 1, modifier = Modifier.testTag("episode_left"))
    }
}

@Composable
private fun EpisodeControls(
    playing: Boolean, speed: Float, length: Long, modifier: Modifier,
    onSpeed: () -> Unit, onSkip: (Int) -> Unit, onPlay: () -> Unit, onQueue: () -> Unit,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = RiffEpisodePlayer.edge, vertical = RiffEpisodePlayer.gap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(Modifier.size(RiffEpisodePlayer.control).clip(CircleShape)
            .riffClickable(role = Role.Button, label = "Playback speed", hover = HoverKind.None, onClick = onSpeed).testTag("episode_speed"),
            contentAlignment = Alignment.Center) {
            RiffText(speedLabel(speed), style = RiffEpisodePlayer.button, color = RiffColors.white, maxLines = 1)
        }
        EpisodeSkip(-RiffEpisodePlayer.backSeconds, length > 0, onSkip)
        Box(Modifier.size(RiffEpisodePlayer.play).clip(CircleShape).background(RiffColors.white)
            .riffClickable(role = Role.Button, label = if (playing) "Pause" else "Play", hover = HoverKind.None, onClick = onPlay).testTag("episode_play"),
            contentAlignment = Alignment.Center) {
            RiffIcon(if (playing) RiffIcons.Pause else RiffIcons.Play, tint = Color.Black, modifier = Modifier.size(RiffEpisodePlayer.playIcon))
        }
        EpisodeSkip(RiffEpisodePlayer.forwardSeconds, length > 0, onSkip)
        Box(Modifier.size(RiffEpisodePlayer.control).clip(CircleShape)
            .riffClickable(role = Role.Button, label = "Queue", hover = HoverKind.None, onClick = onQueue).testTag("episode_queue"),
            contentAlignment = Alignment.Center) {
            RiffIcon(RiffIcons.TwoToneQueue, tint = RiffColors.white, modifier = Modifier.size(RiffEpisodePlayer.iconSize))
        }
    }
}

@Composable
private fun EpisodeSkip(seconds: Int, enabled: Boolean, onSkip: (Int) -> Unit) {
    val back = seconds < 0
    val n = kotlin.math.abs(seconds)
    Box(Modifier.size(RiffEpisodePlayer.control).clip(CircleShape)
        .riffClickable(enabled = enabled, role = Role.Button, label = if (back) "Back $n seconds" else "Forward $n seconds", hover = HoverKind.None) { onSkip(seconds) }
        .testTag(if (back) "episode_back" else "episode_forward"),
        contentAlignment = Alignment.Center) {
        RiffIcon(RiffIcons.Replay, tint = RiffColors.white, modifier = Modifier.size(RiffEpisodePlayer.skipIcon).graphicsLayer { if (!back) scaleX = -1f })
        RiffText(n.toString(), style = RiffEpisodePlayer.skip, color = RiffColors.white, modifier = Modifier.padding(top = RiffEpisodePlayer.skipNumberTop))
    }
}

/** Every chapter as long as its bar, the one playing filled as far as it was heard. */
@Composable
private fun EpisodeChapters(chapters: List<Chapter>, length: Long, at: () -> Long, onSeek: (Long) -> Unit) {
    val now by rememberUpdatedState(at)
    val here by remember(chapters) { derivedStateOf { chapterAt(chapters, now()) } }
    fun end(i: Int) = chapterEnd(chapters, i, length)
    val longest = remember(chapters, length) { chapters.indices.maxOf { end(it) - chapters[it].startMs }.coerceAtLeast(1) }
    RiffText("Chapters", style = RiffEpisodePlayer.head, color = RiffColors.white,
        modifier = Modifier.padding(horizontal = RiffEpisodePlayer.edge, vertical = RiffEpisodePlayer.gap))
    chapters.forEachIndexed { i, chapter ->
        val share = ((end(i) - chapter.startMs).toFloat() / longest).coerceIn(RiffEpisodePlayer.leastBar, 1f)
        Row(
            Modifier.fillMaxWidth().heightIn(min = RiffEpisodePlayer.chapterRowMin)
                .drawBehind {
                    val edge = RiffEpisodePlayer.chapterEdge.toPx()
                    val wide = size.width * share
                    val tall = size.height - 2 * edge
                    drawRect(Color.White.copy(alpha = RiffEpisodePlayer.chapterBar), Offset(0f, edge), Size(wide, tall))
                    val heard = if (i < here) 1f else if (i > here) 0f
                        else ((now() - chapter.startMs).toFloat() / (end(i) - chapter.startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
                    if (heard > 0f) drawRect(Color.White.copy(alpha = RiffEpisodePlayer.chapterHeard), Offset(0f, edge), Size(wide * heard, tall))
                }
                .riffClickable(role = Role.Button, label = chapter.title, hover = HoverKind.None) { onSeek(chapter.startMs) }
                .padding(horizontal = RiffEpisodePlayer.edge, vertical = RiffEpisodePlayer.chapterRowPadY)
                .testTag("episode_chapter_row"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RiffText(episodeClock(chapter.startMs), style = RiffEpisodePlayer.line, color = RiffColors.white.copy(alpha = RiffEpisodePlayer.chapterTimeAlpha),
                modifier = Modifier.widthIn(min = RiffEpisodePlayer.chapterTime))
            RiffText(chapter.title, style = if (i == here) RiffEpisodePlayer.title else RiffEpisodePlayer.chapter, color = RiffColors.white,
                modifier = Modifier.weight(1f).padding(start = RiffSpace.item))
        }
    }
}

/** Close, Listen | Watch (or "Sound only" for a cover with sound), Mini-player, and More; shaded once scrolled. */
@Composable
private fun EpisodeTopBar(
    still: Boolean,
    watch: Boolean,
    scrolled: () -> Boolean,
    tone: Color,
    onMode: (Boolean) -> Unit,
    onClose: () -> Unit,
    onMiniPlayer: () -> Unit,
    onMore: (Rect) -> Unit,
) {
    val away by remember { derivedStateOf(scrolled) }
    val shade by animateFloatAsState(if (away) 1f else 0f, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "episode bar")
    var moreAt by remember { mutableStateOf(Rect.Zero) }
    Row(
        Modifier.fillMaxWidth()
            .drawBehind { if (shade > 0f) drawRect(Brush.verticalGradient(0f to tone, RiffEpisodePlayer.barShade to tone, 1f to Color.Transparent), alpha = shade) }
            // Owner's bug round, 10 December 2026 (PC2): the bar starts under the window controls' strip, so More
            // no longer sits on top of Minimise / Maximise / Close.
            .padding(top = RiffDesktop.captionRowHeight)
            .padding(horizontal = RiffEpisodePlayer.barPadX, vertical = RiffEpisodePlayer.barPadY),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        EpisodeRoundButton(RiffIcons.ArrowDown, "Minimize video player", "episode_close", onClose)
        if (still) Box(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = RiffEpisodePlayer.soundOnlyGround))
            .heightIn(min = RiffEpisodePlayer.pillHeight).padding(horizontal = RiffEpisodePlayer.findPad), contentAlignment = Alignment.Center) {
            RiffText("Sound only", style = RiffEpisodePlayer.button, color = RiffColors.white)
        } else EpisodeListenWatch(watch, onMode)
        Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight), verticalAlignment = Alignment.CenterVertically) {
            EpisodeRoundButton(RiffIcons.Mini, "Open mini player", "episode_mini", onMiniPlayer)
            Box(Modifier.onGloballyPositioned { moreAt = it.boundsInRoot() }) {
                EpisodeRoundButton(RiffIcons.More, "More episode options", "episode_more") { onMore(moreAt) }
            }
        }
    }
}

@Composable
private fun EpisodeRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, onClick: () -> Unit) {
    Box(Modifier.size(RiffEpisodePlayer.touch).clip(CircleShape).background(Color.Black.copy(alpha = RiffEpisodePlayer.darkButton))
        .riffClickable(role = Role.Button, label = label, hover = HoverKind.None, onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffEpisodePlayer.iconSize))
    }
}

/** The phone's Listen | Watch switch. */
@Composable
private fun EpisodeListenWatch(watch: Boolean, onMode: (Boolean) -> Unit) {
    Row(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = RiffEpisodePlayer.darkButton)).testTag("episode_mode"),
        verticalAlignment = Alignment.CenterVertically) {
        listOf(false to ("Listen" to RiffIcons.Headphones), true to ("Watch" to RiffIcons.TwoToneTv)).forEach { (mode, words) ->
            val chosen = watch == mode
            Row(
                Modifier.heightIn(min = RiffEpisodePlayer.pillHeight).clip(CircleShape)
                    .background(if (chosen) RiffColors.white else Color.Transparent)
                    .riffClickable(role = Role.Tab, label = words.first, hover = HoverKind.None) { if (!chosen) onMode(mode) }
                    .padding(horizontal = RiffEpisodePlayer.pillPadX)
                    .testTag("episode_mode_${words.first.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffEpisodePlayer.pillGap),
            ) {
                val ink = if (chosen) Color.Black else RiffColors.white
                RiffIcon(words.second, tint = ink, modifier = Modifier.size(RiffEpisodePlayer.pillIcon))
                RiffText(words.first, style = RiffEpisodePlayer.button, color = ink)
            }
        }
    }
}

/** The phone's episode sheet: sleep timer, equalizer, the show, and Play as a song for an episode with no show. */
@Composable
private fun EpisodeMenu(open: Boolean, anchor: Rect?, showId: String?, track: SongItem, onDismiss: () -> Unit, onSheet: (String) -> Unit, dispatch: HostCommandSink) {
    RiffGlassPopup(expanded = open, onDismissRequest = onDismiss, anchor = anchor, width = RiffToolDialog.compactWidth, paneTitle = track.title) {
        EpisodeMenuRow("Sleep timer", RiffIcons.Timer) { onSheet("sleep") }
        EpisodeMenuRow("Equalizer", RiffIcons.GraphicEq) { onDismiss(); dispatch(DesktopCommand.CloseFocusedPlayer); dispatch(DesktopCommand.SetSettingsSection(SettingsSection.Sound)) }
        if (showId != null) EpisodeMenuRow("Go to show", RiffIcons.Podcasts) { onDismiss(); dispatch(DesktopCommand.CloseFocusedPlayer); dispatch(DesktopCommand.BrowseProvider(showId)) }
        else EpisodeMenuRow("Play as a song", RiffIcons.MusicNote) { onDismiss(); dispatch(DesktopCommand.PlayVideoAsSong(track)) }
    }
}

@Composable
private fun EpisodeMenuRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = RiffEpisodePlayer.touch)
        .riffClickable(role = Role.Button, label = label, hover = HoverKind.None, onClick = onClick)
        .padding(horizontal = RiffEpisodePlayer.edge), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffEpisodePlayer.pillGap)) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffEpisodePlayer.pillIcon))
        RiffText(label, style = RiffEpisodePlayer.button, color = RiffColors.white)
    }
}

/** Pictures to each side of the middle that are fetched: what a window shows. */
private const val FILM_AROUND = 6

/** The Theater's sleep presets as a timer: [minutes] from now, or off at 0. */
internal fun sleepIn(minutes: Int, nowMs: Long = System.currentTimeMillis()): SleepPlan =
    if (minutes <= 0) SleepPlan() else SleepPlan(SleepMode.Deadline, nowMs + minutes * 60_000L)
