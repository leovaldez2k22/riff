@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The player bar, laid out as the owner's Home picture (19 November 2026): a full-width frosted strip along the window's
 * bottom with the seek bar on its top edge. Left: previous, the white play circle (Retry on failure, M17), next and
 * "position / length". Middle: artwork, title and "artist · album" rolling on a song change (M16), the heart and the song's
 * menu. Right: lyrics, queue, volume (the wheel opens the volume pill, G8/M21/M22), repeat, shuffle and the arrow that opens
 * the full player. Owner, 21 November 2026: no Sing here, bigger icons, and the phone's plain play and fast-forward.
 */
@Composable
internal fun PlayerBar(
    currentTrack: SongItem, isPlaying: Boolean, isBuffering: Boolean, position: State<Long>, volume: Float,
    isShuffle: Boolean, repeatMode: RepeatMode, isSing: Boolean = false,
    onTogglePlay: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onSeek: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit, onToggleShuffle: () -> Unit, onToggleRepeat: () -> Unit,
    onOpenFocusedPlayer: () -> Unit, onLyrics: () -> Unit, onSing: () -> Unit,
    modifier: Modifier = Modifier, replay: ReplayPeakState? = null, onReplayJump: (() -> Unit)? = null,
    seekLyric: ((Long) -> String?)? = null, loadedMs: State<Long?>? = null, playbackFailure: String? = null,
    remoteName: String? = null, linkedPlayback: Boolean = false, deviceDispatch: HostCommandSink? = null,
    onOpenDeviceSheet: (() -> Unit)? = null, onPlayHereInstead: (() -> Unit)? = null, onQueue: (() -> Unit)? = null,
) {
    recompositionProbe("dock")
    if (remoteName != null) {
        RedesignRemotePlayerBar(
            currentTrack = currentTrack,
            isPlaying = isPlaying,
            position = position,
            volume = volume,
            remoteName = remoteName,
            onTogglePlay = onTogglePlay,
            onNext = onNext,
            onPrevious = onPrevious,
            onSeek = onSeek,
            onVolumeChange = onVolumeChange,
            onOpenFocusedPlayer = onOpenFocusedPlayer,
            onPlayHereInstead = onPlayHereInstead ?: {
                if (deviceDispatch != null) deviceDispatch(DesktopCommand.SetRemoteTarget(null))
            },
            modifier = modifier,
        )
        return
    }
    val motion = LocalMotionPolicy.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val status = dockStatus(playbackFailure, isBuffering, isPlaying)
    var barBounds by remember { mutableStateOf(Rect.Zero) }
    var volumeIcon by remember { mutableStateOf(Rect.Zero) }
    var volumeOpen by remember { mutableStateOf(false) }
    var volumeActivity by remember { mutableIntStateOf(0) }
    // Audit F11 (owner, 20 November): only a wheel-opened pill closes itself, and never while it is hovered or dragged.
    var volumeByWheel by remember { mutableStateOf(false) }
    var volumeHeld by remember { mutableStateOf(false) }
    var seekDrag by remember { mutableStateOf<SeekDrag?>(null) }
    var barOrigin by remember { mutableStateOf(Offset.Zero) }
    var barWidth by remember { mutableFloatStateOf(0f) }
    var bubbleWidth by remember { mutableFloatStateOf(0f) }
    val iconSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    // Owner: the pill is not a hover panel. It appears when the wheel moves the volume and hides itself shortly after.
    LaunchedEffect(volumeActivity, volumeHeld, volumeByWheel) {
        if (volumeActivity > 0 && volumeByWheel && !volumeHeld) {
            kotlinx.coroutines.delay(RiffPlayerBar.volumePillHoldMs.toLong())
            volumeOpen = false
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth().height(RiffPlayerBar.height).blockInputBehind()
        .onGloballyPositioned { barOrigin = it.boundsInWindow().topLeft; barWidth = it.size.width.toFloat() }) {
    val host = LocalDesktopHost.current
    // Lag audit Fix 6 (27 November 2026): observe only the two menu fields PlayerBar needs so unrelated HostSnapshot
    // updates do not recompose the frosted dock.
    val menuSlice by remember(host) {
        host?.state?.map { it.sleep to it.showStatsForNerds }?.distinctUntilChanged()
    }?.collectAsState(host?.snapshot?.let { it.sleep to it.showStatsForNerds }) ?: remember { mutableStateOf(null) }
    val menuDispatch: HostCommandSink = deviceDispatch ?: { cmd -> host?.dispatch(cmd) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf<Rect?>(null) }
    var middleBounds by remember { mutableStateOf<Rect?>(null) }
    var moreButton by remember { mutableStateOf<Rect?>(null) }
    // Owner, 19 November 2026 (Home picture): one full-width strip along the window's bottom, frosted over the page.
    // The sidebar card's glass: its lens, extra blur and dark film keep the page behind as colour, not words.
    val barShape = RoundedCornerShape(RiffPlayerBar.corner)
    RiffGlassSurface(RiffGlassRole.Dock, Modifier.fillMaxSize()
        .border(RiffDesktop.hairline, RiffGlassRoles.of(RiffGlassRole.Dock).rim, barShape), barShape) {
        // Owner, 21 November 2026 (Home markup, change 5, keeping the glass): a film of its own over the Dock glass, so
        // a page heading passing behind reads as colour, not as ghost words; the rim still bends the page.
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = RiffPlayerBar.FILM)))
        Row(Modifier.fillMaxSize()
            .onGloballyPositioned { barBounds = it.boundsInWindow() }
            .padding(horizontal = RiffDesktop.rowInset), verticalAlignment = Alignment.CenterVertically) {
            // Left: previous, the play circle, next, then "position / length".
            Row(Modifier.width(RiffPlayerBar.leftWidth), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffDesktop.microInset)) {
                BarIcon(RiffIcons.Previous, "Previous", onPrevious, RiffPlayerBar.skipGlyph)
                val retry = status?.retry == true
                RiffTooltip(if (retry) "Retry" else if (isPlaying) "Pause" else "Play", "Space") {
                    Box(Modifier.size(RiffPlayerBar.play)
                        .riffClickable(focusShape=CircleShape,role = Role.Button,
                            onClickLabel = if (retry) "Retry" else if (isPlaying) "Pause" else "Play", hover = HoverKind.None,
                            onClick = onTogglePlay)
                        .semantics { contentDescription = if (retry) "Retry" else if (isPlaying) "Pause" else "Play" },
                        contentAlignment = Alignment.Center) {
                        AnimatedContent(targetState = if (retry) "retry" else if (isPlaying) "pause" else "play",
                            transitionSpec = {
                                (fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) + androidx.compose.animation.scaleIn(
                                    GlassMotion.timed(GlassMotion.selectionMs, motion), initialScale = .85f)) togetherWith
                                    fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))
                            }, label = "play icon") { kind ->
                            RiffIcon(if (kind == "retry") RiffIcons.Refresh else if (kind == "pause") RiffIcons.Pause else RiffIcons.Play,
                                tint = RiffColors.white, modifier = Modifier.size(RiffPlayerBar.playGlyph))
                        }
                    }
                }
                BarIcon(RiffIcons.Next, "Next", onNext, RiffPlayerBar.skipGlyph)
                Spacer(Modifier.width(RiffDesktop.compactGap))
                BarTime(position, currentTrack.durationMs, currentTrack.isLive, currentTrack.id,
                    onGoLive = deviceDispatch?.let { sink -> { goLive(currentTrack, sink) } })
            }
            // Middle: artwork, title, "artist · album", like and the song's menu, centred in the space left.
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Row(Modifier.widthIn(max = RiffPlayerBar.middleMax), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f, fill = false)
                        .onGloballyPositioned { middleBounds = it.boundsInWindow() }
                        .onPointerEvent(PointerEventType.Press) { event ->
                            if (event.buttons.isSecondaryPressed && currentTrack.id.isNotBlank()) {
                                val pos = event.changes.firstOrNull()?.position
                                val origin = middleBounds
                                menuAnchor = if (pos != null && origin != null) {
                                    Rect(origin.left + pos.x, origin.top + pos.y, origin.left + pos.x, origin.top + pos.y)
                                } else {
                                    moreButton ?: origin
                                }
                                menuOpen = true
                                event.changes.forEach { it.consume() }
                            }
                        }) {
                        Row(Modifier.riffClickable(role = Role.Button, label = "Open the player", hover = HoverKind.None, onClick = onOpenFocusedPlayer),
                            verticalAlignment = Alignment.CenterVertically) {
                            val cover = LocalPlayerCover.current
                            val barArtwork = LocalPlayerBarArtwork.current
                            // Each slot draws its own track: the outgoing cover fades out as the new one fades in.
                            Crossfade(targetState = currentTrack.artworkKey ?: currentTrack.id,
                                animationSpec = GlassMotion.timed(GlassMotion.artworkMs, motion), label = "bar artwork") { slot ->
                                val track = remember(slot) { currentTrack }
                                Box(Modifier.size(RiffPlayerBar.artwork).graphicsLayer { alpha = (RiffOpacity.opaque - cover.value).coerceIn(0f, 1f) }
                                    .onGloballyPositioned { barArtwork.value = it.boundsInWindow() }
                                    .clip(RoundedCornerShape(RiffPlayerBar.artworkCorner))
                                    .semantics { contentDescription = "Bar artwork" }
                                    .trackArtwork(track))
                            }
                            Spacer(Modifier.width(RiffDesktop.cardInset))
                            Column(Modifier.weight(1f, fill = false).widthIn(max = RiffPlayerBar.textMax)) {
                                AnimatedContent(targetState = currentTrack, contentKey = { it.id },
                                    transitionSpec = {
                                        (fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) +
                                            slideInVertically(GlassMotion.timed(GlassMotion.selectionMs, motion)) { it / 6 }) togetherWith
                                            (fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)) +
                                                slideOutVertically(GlassMotion.exit(GlassMotion.selectionMs, motion)) { -it / 6 })
                                    }, label = "bar title") { track ->
                                    RiffLinkText(track.title, RiffText.rowTitle, RiffColors.white, opens = "Open the album ${track.album}",
                                        onClick = deviceDispatch?.takeIf { track.album.isNotBlank() && !track.isEpisode && !track.isLive }?.let { sink -> { sink(DesktopCommand.OpenSongAlbum(track)) } })
                                }
                                AnimatedContent(targetState = BarLine(remoteName?.let { "Playing on $it" } ?: status?.text, currentTrack), contentKey = { it.status ?: barSubtitle(it.song) },
                                    transitionSpec = {
                                        fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith
                                            fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))
                                    }, label = "bar status") { line ->
                                    if (line.status == null) BarSubtitle(line.song, deviceDispatch)
                                    else RiffText(line.status, style = RiffText.subtitle,
                                        color = if (status?.failed == true || remoteName != null) LocalAccent.current else RiffColors.muted, maxLines = 1,
                                        modifier = Modifier.semantics { contentDescription = "Playback status" })
                                }
                            }
                        }
                    }
                    Spacer(Modifier.width(RiffDesktop.compactGap))
                    BarLikeButton(currentTrack)
                    Box(Modifier.onGloballyPositioned { moreButton = it.boundsInWindow() }) {
                        BarIcon(RiffIcons.More, "More for this song", {
                            if (currentTrack.id.isNotBlank()) {
                                menuAnchor = moreButton
                                menuOpen = true
                            }
                        })
                    }
                }
            }
            // Right: lyrics, volume, repeat, shuffle and the arrow that opens the full player. Sing lives in the player.
            Row(Modifier.widthIn(min = RiffPlayerBar.rightMin), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                BarIcon(RiffIcons.Lyrics, "Lyrics", onLyrics)
                if (onQueue != null) BarIcon(RiffIcons.Queue, "Queue", onQueue)
                if (deviceDispatch != null) {
                    var devicesOpen by remember { mutableStateOf(false) }
                    var deviceAnchor by remember { mutableStateOf(Rect.Zero) }
                    Box(Modifier.onGloballyPositioned { deviceAnchor = it.boundsInWindow() }) {
                        BarIcon(if (remoteName == null) RiffIcons.Computer else RiffIcons.Phone, "Devices and output", {
                            deviceDispatch(DesktopCommand.RefreshOutputDevices)
                            if (onOpenDeviceSheet != null) onOpenDeviceSheet() else devicesOpen = !devicesOpen
                        })
                        if (linkedPlayback) Box(Modifier.align(Alignment.TopEnd).padding(RiffSpace.tight)
                            .size(RiffImmersive.activeDot).clip(CircleShape).background(LocalAccent.current))
                    }
                    if (devicesOpen) OutputChooser(deviceAnchor, deviceDispatch) { devicesOpen = false }
                }
                if (volume >= 0f) Box(Modifier.onGloballyPositioned { volumeIcon = it.boundsInWindow() }
                    .hoverable(iconSource)
                    .onPointerEvent(PointerEventType.Scroll) { event ->
                        val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                        if (delta != 0f) {
                            if (!volumeOpen) volumeByWheel = true
                            volumeOpen = true
                            volumeActivity++
                            onVolumeChange((volume - delta.sign() * RiffPlayerBar.WHEEL_STEP).coerceIn(0f, 1f))
                            event.changes.forEach { it.consume() }
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) false else when (event.key) {
                            Key.Enter, Key.NumPadEnter, Key.Spacebar -> { volumeByWheel = false; volumeOpen = true; true }
                            else -> false
                        }
                    }
                    .focusable()) {
                    BarIcon(RiffIcons.Volume, "Volume", { volumeByWheel = false; volumeOpen = !volumeOpen })
                }
                ToggleBarIcon(RiffIcons.RepeatOne, "Repeat: $repeatMode", repeatMode != RepeatMode.Off, onToggleRepeat,
                    if (repeatMode == RepeatMode.One) RiffIcons.RepeatOne else RiffIcons.Repeat)
                ToggleBarIcon(RiffIcons.Shuffle, "Shuffle", isShuffle, onToggleShuffle, RiffIcons.Shuffle)
                BarIcon(RiffIcons.ExpandUp, "Expand the player", onOpenFocusedPlayer)
            }
        }
    }
    // The seek bar along the bar's top edge, full width, as in the picture; its lyric still floats above while dragging.
    Box(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = RiffPlayerBar.corner)
        .offset(y = -RiffPlayerBar.seekOverhang)) {
        PlayerTimeline(position, currentTrack.durationMs, onSeek, null, null,
            seekLyric = seekLyric, loadedMs = loadedMs, onSeekDrag = { seekDrag = it }, showTimes = false,
            hitHeight = RiffPlayerBar.seekHitHeight)
    }
    // Owner, 20 November (bug 15): no Most replayed pill above the bottom bar; the player and Ctrl+Alt+R still jump there.
    // The drag lyric: above the bar so it clears the play circle, following the cursor and clamped to the ends.
    seekDrag?.let { drag ->
        val line = seekWords(drag.positionMs, drag.part, seekLyric?.invoke(drag.positionMs))
        run {
            val heightPx = with(density) { RiffPlayerBar.lyricBubbleHeight.toPx() }
            val liftPx = with(density) { RiffPlayerBar.lyricBubbleLift.toPx() }
            // Audit A5: the bubble's own left edge is clamped with its measured width, so it never leaves the bar.
            val left = lyricBubbleLeft(drag.centreX - barOrigin.x, bubbleWidth, barWidth)
            Box(Modifier.offset { IntOffset(left.roundToInt(), (-heightPx - liftPx).roundToInt()) }
                .graphicsLayer { alpha = if (bubbleWidth > 0f) RiffOpacity.opaque else 0f }
                .height(RiffPlayerBar.lyricBubbleHeight).widthIn(max = RiffPlayerBar.lyricBubbleMaxWidth)
                .onGloballyPositioned { bubbleWidth = it.size.width.toFloat() }
                .clip(RoundedCornerShape(50)).riffGlass(RiffGlassRole.Chrome, RoundedCornerShape(50))
                .padding(horizontal = RiffDesktop.rowInset), contentAlignment = Alignment.Center) {
                RiffText(line, style = RiffText.subtitle, color = RiffColors.white, maxLines = 1)
            }
        }
    }

    PlayerSongMenuOverlay(
        song = currentTrack,
        menuOpen = menuOpen,
        menuAnchor = menuAnchor,
        onDismissMenu = { menuOpen = false },
        dispatch = menuDispatch,
        remoteName = remoteName,
        sleepText = menuSlice?.let { sleepRemainingLabel(it.first) },
        showStatsForNerds = menuSlice?.second ?: true,
        placement = PopupPlacement.Above,
        clearPlayerBar = true,
    )

    // The volume pill, entirely above the bar with the gap.
    if (volumeOpen && volume >= 0f) {
        val gap = gapPx(density)
        // Owner fix 7: the pill is 52 dp wide but the speaker's target is 36, so the anchor is widened around the
        // icon's centre. A left-aligned anchor put the pill 8 px right of its own contents and the icon.
        val half = with(density) { RiffPlayerBar.volumeWidth.toPx() / 2f }
        val centreX = (volumeIcon.left + volumeIcon.right) / 2f
        val anchor = if (barBounds != Rect.Zero && volumeIcon != Rect.Zero)
            Rect(centreX - half, barOrigin.y - gap, centreX + half, barOrigin.y - gap) else null
        if (anchor != null) RiffVolumePill(true, volume, onVolumeChange, anchor, { volumeOpen = false; volumeHeld = false },
            { volumeHeld = it }, takeFocus = !volumeByWheel)
    }
}
}

/** What a live station shows in place of its clock, in the dock and the full player. */
internal const val LIVE_TIME_LABEL = "LIVE"

/** "position / length", the only part of the left block that reads the clock. */
@Composable
private fun BarTime(position: State<Long>, durationMs: Long, live: Boolean = false, trackId: String = "", onGoLive: (() -> Unit)? = null) {
    recompositionProbe("dock-clock")
    // Night 27 November 2026: a live station has no length, so the dock says LIVE instead of "0:23 / 0:00".
    if (live) {
        // Owner's bug round, 10 December 2026 (RA3): once a pause has put the station behind the broadcast, LIVE
        // becomes a Go live button that starts it again at the live point.
        val offset by rememberLiveOffset(trackId)
        if (onGoLive != null && shouldGoLive(offset)) {
            RiffText("Go live", style = RiffText.subtitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                color = LocalAccent.current, maxLines = 1,
                modifier = Modifier.riffClickable(role = Role.Button, label = "Go live", hover = HoverKind.None, onClick = onGoLive)
                    .testTag("dock_go_live"))
        } else RiffText(LIVE_TIME_LABEL, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
        return
    }
    // Lag audit, 27 November 2026: the words change once a second, so this recomposes once a second, not ten times.
    val ms by remember(position) { derivedStateOf { position.value / 1000L * 1000L } }
    RiffText("${formatDuration(ms)} / ${formatDuration(durationMs)}", style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
}

/** The picture's second line: artist, then album when there is one. */
internal fun barSubtitle(song: SongItem): String =
    listOf(song.artist, song.album).filter { it.isNotBlank() }.distinct().joinToString(" \u00b7 ")

private data class BarLine(val status: String?, val song: SongItem)

/** "artist · album", each one a link to its page (24 December 2026, problem 23); the words between them open the player. */
@Composable
private fun BarSubtitle(song: SongItem, dispatch: HostCommandSink?) {
    val links = dispatch.takeIf { !song.isEpisode && !song.isLive }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (song.artist.isNotBlank()) RiffLinkText(song.artist, RiffText.subtitle, RiffColors.muted, Modifier.weight(1f, fill = false), "Open the artist ${song.artist}",
            onClick = links?.let { sink -> { sink(DesktopCommand.OpenSongArtist(song)) } })
        if (song.album.isNotBlank() && song.album != song.artist) {
            if (song.artist.isNotBlank()) RiffText(" \u00b7 ", style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
            RiffLinkText(song.album, RiffText.subtitle, RiffColors.muted, Modifier.weight(1f, fill = false), "Open the album ${song.album}",
                onClick = links?.let { sink -> { sink(DesktopCommand.OpenSongAlbum(song)) } })
        }
    }
}

private fun Float.sign(): Float = if (this < 0f) -1f else 1f

private fun gapPx(density: androidx.compose.ui.unit.Density): Float =
    with(density) { RiffPlayerBar.volumeGap.toPx() }

private data class BarLikeSlice(val saved: Boolean, val accountLike: Boolean, val token: AccountToken?)

@Composable
private fun BarLikeButton(track: SongItem) {
    val host = LocalDesktopHost.current
    // Lag audit Fix 6 (27 November 2026): narrow slice so unrelated HostSnapshot updates skip BarLikeButton.
    val slice by remember(host, track) {
        host?.state?.map { BarLikeSlice(it.isCurrentTrackSaved, canLikeOnAccount(track, it), it.accountToken) }?.distinctUntilChanged()
    }?.collectAsState(host?.snapshot?.let { BarLikeSlice(it.isCurrentTrackSaved, canLikeOnAccount(track, it), it.accountToken) })
        ?: remember { mutableStateOf(null) }
    val saved = slice?.saved == true
    val accountLike = slice?.accountLike == true
    val reconnect = track.scope.startsWith("account_") && !accountLike
    val motion = LocalMotionPolicy.current
    val colour by animateColorAsState(if (saved) LocalAccent.current else RiffColors.white.copy(alpha = RiffMotionTokens.iconRestAlpha),
        GlassMotion.timed(GlassMotion.selectionMs, motion), label = "like colour")
    val pop = remember { Animatable(1f) }
    // G19: only a change to the same song is a like; the next song may simply be liked already.
    val before = remember { arrayOf<Any>(track.id, saved) }
    LaunchedEffect(track.id, saved) {
        val justLiked = saved && before[0] == track.id && before[1] == false
        before[0] = track.id; before[1] = saved
        if (!justLiked) { pop.snapTo(1f); return@LaunchedEffect }
        if (!motion.reduced) {
            pop.snapTo(1f)
            pop.animateTo(1.15f, GlassMotion.pop(motion))
            pop.animateTo(1f, GlassMotion.settle(motion))
        }
    }
    Box(Modifier.size(RiffPlayerBar.icon).graphicsLayer { scaleX = pop.value; scaleY = pop.value }
        .riffClickable(role = Role.Button,
            label = if (reconnect) "Reconnect to like on YouTube Music" else if (accountLike) if (saved) "Unlike on YouTube Music" else "Like on YouTube Music" else if (saved) "Remove local save" else "Save locally",
            hover = HoverKind.None,
            onClick = {
                if (track.id.isNotBlank()) {
                    val token = slice?.token
                    host?.dispatch(if (reconnect) DesktopCommand.SetRoute(WorkspaceRoute.Account)
                    else if (accountLike && token != null) DesktopCommand.AccountWrite(AccountWriteAction.Like(track, !saved, token))
                    else DesktopCommand.ToggleSavedTrack(track))
                }
            }),
        contentAlignment = Alignment.Center) {
        RiffLikeIcon(saved, colour, Modifier.size(RiffPlayerBar.iconSize))
    }
}

@Composable
private fun BarIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit,
    glyph: androidx.compose.ui.unit.Dp = RiffPlayerBar.iconSize) {
    RiffTooltip(label) {
        Box(Modifier.size(width = RiffPlayerBar.icon, height = RiffPlayerBar.iconHitHeight)
            .riffClickable(role = Role.Button, label = label, hover = HoverKind.Icon, onClick = onClick),
            contentAlignment = Alignment.Center) {
            RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(glyph))
        }
    }
}

@Composable
private fun ToggleBarIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean,
    onClick: () -> Unit, shown: androidx.compose.ui.graphics.vector.ImageVector = icon) {
    // Owner, 21 November 2026: the phone's toggles, white at 50 % when off and full white with a dot under them when on.
    val motion = LocalMotionPolicy.current
    val strength by animateFloatAsState(if (on) 1f else 0f, GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "$label state")
    RiffTooltip(label) {
        Box(Modifier.size(width = RiffPlayerBar.icon, height = RiffPlayerBar.iconHitHeight)
            .riffClickable(role = Role.Button, label = label, hover = HoverKind.Icon, onClick = onClick)
            .semantics { toggleableState = androidx.compose.ui.state.ToggleableState(on) },
            contentAlignment = Alignment.Center) {
            RiffIcon(shown, tint = RiffColors.white, modifier = Modifier.size(RiffPlayerBar.iconSize).graphicsLayer {
                alpha = RiffImmersive.toggleOffAlpha + (1f - RiffImmersive.toggleOffAlpha) * strength })
            ActiveDot(strength, Modifier.align(Alignment.BottomCenter).padding(bottom = RiffDesktop.microInset))
        }
    }
}

/** Audit A5: the drag lyric's left edge, centred on the pointer and kept inside the bar. */
internal fun lyricBubbleLeft(pointerX: Float, bubbleWidth: Float, barWidth: Float): Float =
    (pointerX - bubbleWidth / 2f).coerceIn(0f, (barWidth - bubbleWidth).coerceAtLeast(0f))
