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
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Recovery R4.7 (vision 1.3): the player bar as a floating `Chrome` pill, 76 dp tall, 12 dp above the window and clear of
 * the sidebar. Left: artwork, title and artist rolling on a song change (M16), and the heart. Middle: previous, the white
 * play circle (Retry on failure, M17) and next, over the seek bar (its lyric while dragging, R3.17). Right, in order:
 * volume (opens the volume pill, G8/M21/M22), lyrics, repeat, shuffle and Sing, plus a temporary "more" button holding
 * the controls the full player inherits (R4.8 removes it).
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
) {
    recompositionProbe("dock")
    val motion = LocalMotionPolicy.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val status = dockStatus(playbackFailure, isBuffering, isPlaying)
    val target = replay?.takeIf {
        onReplayJump != null && it.scope == currentTrack.scope && it.trackId == currentTrack.id &&
            !currentTrack.isLive && it.positionMs in 0 until currentTrack.durationMs
    }
    var barBounds by remember { mutableStateOf(Rect.Zero) }
    var volumeIcon by remember { mutableStateOf(Rect.Zero) }
    var volumeOpen by remember { mutableStateOf(false) }
    var iconHovered by remember { mutableStateOf(false) }
    var pillHovered by remember { mutableStateOf(false) }
    // The speaker's hover comes from the kit's interaction source, not raw Enter/Exit alone: opening a focusable pop-up
    // delivers an Exit while the pointer is still on the icon (the pop-up takes every pointer event while it is open), so
    // the icon's exit is the pop-up's opening, not the user leaving. Once the pointer has been on the pill, its own exit
    // is the leave and closes the pill 250 ms later; a click anywhere else or Escape closes it sooner.
    var pillWasHovered by remember { mutableStateOf(false) }
    // Owner fix 5: a drag reports its position so the line floats above the bar, clear of the play circle.
    var seekDrag by remember { mutableStateOf<SeekDrag?>(null) }
    var barOrigin by remember { mutableStateOf(Offset.Zero) }
    var barWidth by remember { mutableFloatStateOf(0f) }
    var bubbleWidth by remember { mutableFloatStateOf(0f) }
    val closeTimer = remember { androidx.compose.animation.core.Animatable(0f) }
    val hoverNow by androidx.compose.runtime.rememberUpdatedState(pillHovered)
    val iconSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val iconHover by iconSource.collectIsHoveredAsState()
    LaunchedEffect(iconHover) { iconHovered = iconHover }
    LaunchedEffect(pillHovered, volumeOpen) {
        if (pillHovered) {
            pillWasHovered = true
            closeTimer.snapTo(0f)
            return@LaunchedEffect
        }
        if (pillWasHovered && volumeOpen) {
            // The delay is an animation, so it follows the frame clock on every machine (a suspended coroutine's
            // delay does not resume inside the offscreen tests, and the same code runs in the app).
            closeTimer.snapTo(0f)
            closeTimer.animateTo(1f, androidx.compose.animation.core.tween(RiffPlayerBar.volumeCloseDelayMs))
            if (!hoverNow) volumeOpen = false
        }
    }
    Box(modifier.fillMaxWidth().height(RiffPlayerBar.height)
        .onGloballyPositioned { barOrigin = it.boundsInWindow().topLeft; barWidth = it.size.width.toFloat() }) {
    RiffGlassSurface(RiffGlassRole.Chrome, Modifier.fillMaxSize(), androidx.compose.foundation.shape.RoundedCornerShape(0)) {
        Row(Modifier.fillMaxSize().onGloballyPositioned { barBounds = it.boundsInWindow() }
            .padding(horizontal = RiffDesktop.rowInset), verticalAlignment = Alignment.CenterVertically) {
            // Left: artwork, the rolling title and artist, and the heart.
            Row(Modifier.width(RiffPlayerBar.leftWidth).height(RiffPlayerBar.height)
                .riffClickable(role = Role.Button, label = "Open the player", hover = HoverKind.None, onClick = onOpenFocusedPlayer),
                verticalAlignment = Alignment.CenterVertically) {
                RiffSongContextMenu(currentTrack) {
                    val cover = LocalPlayerCover.current
                    val barArtwork = LocalPlayerBarArtwork.current
                    Crossfade(targetState = currentTrack.artworkKey ?: currentTrack.id,
                        animationSpec = GlassMotion.timed(GlassMotion.artworkMs, motion), label = "bar artwork") {
                        Box(Modifier.size(RiffPlayerBar.artwork).graphicsLayer { alpha = RiffOpacity.opaque - cover }
                            .onGloballyPositioned { barArtwork.value = it.boundsInWindow() }
                            .clip(RoundedCornerShape(RiffPlayerBar.artworkCorner))
                            .semantics { contentDescription = "Bar artwork" }
                            .trackArtwork(currentTrack))
                    }
                }
                Spacer(Modifier.width(RiffDesktop.cardInset))
                Column(Modifier.weight(1f)) {
                    AnimatedContent(targetState = currentTrack,
                        transitionSpec = {
                            (fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) +
                                slideInVertically(GlassMotion.timed(GlassMotion.selectionMs, motion)) { it / 6 }) togetherWith
                                (fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)) +
                                    slideOutVertically(GlassMotion.exit(GlassMotion.selectionMs, motion)) { -it / 6 })
                        }, label = "bar title") { song ->
                        RiffText(song.title, style = RiffText.rowTitle, color = RiffColors.white)
                    }
                    AnimatedContent(targetState = status?.text ?: currentTrack.artist,
                        transitionSpec = {
                            fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith
                                fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))
                        }, label = "bar status") { line ->
                        RiffText(line, style = RiffText.subtitle,
                            color = if (status?.failed == true) RiffColors.pink else RiffColors.muted,
                            modifier = Modifier.semantics { contentDescription = "Playback status" })
                    }
                }
                BarLikeButton(currentTrack)
            }
            // Middle: transport and the seek bar.
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffDesktop.rowInset)) {
                    BarIcon(RiffIcons.Previous, "Previous", onPrevious)
                    val retry = status?.retry == true
                    RiffTooltip(if (retry) "Retry" else if (isPlaying) "Pause" else "Play", "Space") {
                        Box(Modifier.size(RiffPlayerBar.play).clip(CircleShape).background(RiffColors.white)
                            .riffClickable(role = Role.Button,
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
                                    tint = RiffColors.ink, modifier = Modifier.size(RiffDesktop.largeArtworkRadius))
                            }
                        }
                    }
                    BarIcon(RiffIcons.Next, "Next", onNext)
                }
                Spacer(Modifier.height(RiffDesktop.microInset))
                Box(Modifier.widthIn(max = RiffPlayerBar.seekMax).fillMaxWidth()) {
                    PlayerTimeline(position, currentTrack.durationMs, onSeek, target?.positionMs, onReplayJump,
                        seekLyric = seekLyric, loadedMs = loadedMs, onSeekDrag = { seekDrag = it })
                }
            }
            // Right, in the vision's order.
            Row(Modifier.widthIn(min = RiffPlayerBar.rightMin), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.onGloballyPositioned { volumeIcon = it.boundsInWindow() }
                    .hoverable(iconSource)
                    .onPointerEvent(PointerEventType.Enter) { iconHovered = true; volumeOpen = true }
                    .onPointerEvent(PointerEventType.Scroll) { event ->
                        val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                        if (delta != 0f) {
                            onVolumeChange((volume - delta.sign() * RiffPlayerBar.WHEEL_STEP).coerceIn(0f, 1f))
                            event.changes.forEach { it.consume() }
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) false else when (event.key) {
                            Key.Enter, Key.NumPadEnter, Key.Spacebar -> { volumeOpen = true; true }
                            else -> false
                        }
                    }
                    .focusable()) {
                    BarIcon(RiffIcons.Volume, "Volume", { volumeOpen = !volumeOpen })
                }
                BarIcon(RiffIcons.Lyrics, "Lyrics", onLyrics)
                ToggleBarIcon(RiffIcons.RepeatOne, "Repeat: $repeatMode", repeatMode != RepeatMode.Off, onToggleRepeat,
                    if (repeatMode == RepeatMode.One) RiffIcons.RepeatOne else RiffIcons.Repeat)
                ToggleBarIcon(RiffIcons.Shuffle, "Shuffle", isShuffle, onToggleShuffle, RiffIcons.Shuffle)
                ToggleBarIcon(RiffIcons.Sing, "Sing", isSing, onSing, RiffIcons.Sing)
            }
        }
    }
    // The drag lyric: above the bar so it clears the play circle, following the cursor and clamped to the ends.
    seekDrag?.let { drag ->
        val line = seekLyric?.invoke(drag.positionMs)
        if (line != null) {
            val heightPx = with(density) { RiffPlayerBar.lyricBubbleHeight.toPx() }
            val liftPx = with(density) { RiffPlayerBar.lyricBubbleLift.toPx() }
            val x = ((drag.centreX - barOrigin.x).coerceIn(120f, (barWidth - 120f).coerceAtLeast(120f)))
            Box(Modifier.offset { IntOffset((x - bubbleWidth / 2f).roundToInt(), (-heightPx - liftPx).roundToInt()) }
                .height(RiffPlayerBar.lyricBubbleHeight).widthIn(max = RiffPlayerBar.lyricBubbleMaxWidth)
                .onGloballyPositioned { bubbleWidth = it.size.width.toFloat() }
                .clip(RoundedCornerShape(50)).riffGlass(RiffGlassRole.Chrome, RoundedCornerShape(50))
                .padding(horizontal = RiffDesktop.rowInset), contentAlignment = Alignment.Center) {
                RiffText(line, style = RiffText.subtitle, color = RiffColors.white, maxLines = 1)
            }
        }
    }

    // The volume pill, entirely above the bar with the gap.
    if (volumeOpen) {
        val gap = gapPx(density)
        // Owner fix 7: the pill is 52 dp wide but the speaker's target is 36, so the anchor is widened around the
        // icon's centre. A left-aligned anchor put the pill 8 px right of its own contents and the icon.
        val half = with(density) { RiffPlayerBar.volumeWidth.toPx() / 2f }
        val centreX = (volumeIcon.left + volumeIcon.right) / 2f
        val anchor = if (barBounds != Rect.Zero && volumeIcon != Rect.Zero)
            Rect(centreX - half, barBounds.top - gap, centreX + half, barBounds.top - gap) else null
        if (anchor != null) RiffVolumePill(true, volume, onVolumeChange, anchor, { volumeOpen = false },
            { pillHovered = it })
    }
}
}

private fun Float.sign(): Float = if (this < 0f) -1f else 1f

private fun gapPx(density: androidx.compose.ui.unit.Density): Float =
    with(density) { RiffPlayerBar.volumeGap.toPx() }

@Composable
private fun BarLikeButton(track: SongItem) {
    val host = LocalDesktopHost.current
    val state = host?.state?.collectAsState()?.value
    val saved = state?.isCurrentTrackSaved == true
    val accountLike = state?.let { canLikeOnAccount(track, it) } == true
    val reconnect = track.scope.startsWith("account_") && !accountLike
    val motion = LocalMotionPolicy.current
    val colour by animateColorAsState(if (saved) RiffColors.pink else RiffColors.white.copy(alpha = RiffMotionTokens.iconRestAlpha),
        GlassMotion.timed(GlassMotion.selectionMs, motion), label = "like colour")
    val pop = remember { Animatable(1f) }
    LaunchedEffect(saved) {
        if (saved && !motion.reduced) {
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
                    val token = state?.accountToken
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
private fun BarIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    RiffTooltip(label) {
        Box(Modifier.size(RiffPlayerBar.icon).riffClickable(role = Role.Button, label = label, hover = HoverKind.Icon, onClick = onClick),
            contentAlignment = Alignment.Center) {
            RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffPlayerBar.iconSize))
        }
    }
}

@Composable
private fun ToggleBarIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean,
    onClick: () -> Unit, shown: androidx.compose.ui.graphics.vector.ImageVector = icon) {
    val motion = LocalMotionPolicy.current
    val tint by animateColorAsState(if (on) RiffColors.pink else RiffColors.white, GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "$label colour")
    RiffTooltip(label) {
        Box(Modifier.size(RiffPlayerBar.icon).riffClickable(role = Role.Button, label = label, hover = HoverKind.Icon, onClick = onClick),
            contentAlignment = Alignment.Center) {
            RiffIcon(shown, tint = tint, modifier = Modifier.size(RiffPlayerBar.iconSize))
        }
    }
}
