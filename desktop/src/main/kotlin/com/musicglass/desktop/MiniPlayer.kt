@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

private fun Color.darker(factor: Float) = Color(red * factor, green * factor, blue * factor)

/**
 * Recovery R4.10 (vision 1.5): the mini player. Its own colour backdrop (the artwork's readable tone, M9), the artwork
 * fading into it, the compact row of Pill-glass controls with the seek bar and times, and the expanded lyrics view. The
 * two contents cross-fade (M29); the title rolls on a song change (M16). The window itself is the main window resized -
 * the G1 note records that.
 */
/**
 * Audit F2 (owner, 20 November): the mini-player is dragged from its empty space. The window supplies the drag surface
 * (it needs the window's scope); renders and tests leave it null. It sits under every control, so clicks on the
 * transport, seek line and corner buttons still reach them.
 */
internal val LocalWindowDragArea = staticCompositionLocalOf<(@Composable (Modifier) -> Unit)?> { null }

/**
 * 0.50.0 Phase 9.2 (T11.2): the narrow, read-only slice the mini player mirrors from the host. Nothing here ticks with
 * playback: a position update maps to the same value, so UI-11's mini player never recomposes while it plays. The tray
 * reads the same helpers straight from the snapshot it is handed.
 */
internal data class MiniPlayerPeek(
    val outputKind: OutputDeviceKind = OutputDeviceKind.Speaker,
    val upNext: List<QueueEntry> = emptyList(),
    val speedDial: List<ProviderHomeCard> = emptyList(),
    val owner: String = com.musicglass.data.Scopes.GUEST,
    val revision: Long = 0L,
)

/** The active Windows output's shape, or the speaker when Windows has not enumerated one yet (or uses the default). */
internal fun activeOutputKind(state: HostSnapshot): OutputDeviceKind {
    val endpoints = state.outputDevices.endpoints
    val endpoint = endpoints.firstOrNull { it.id == state.outputDeviceId }
        ?: endpoints.firstOrNull { it.id == state.outputRouteState?.endpointId }
        ?: endpoints.firstOrNull { state.outputDeviceId == null && it.isDefault }
    return if (endpoint == null) OutputDeviceKind.Speaker else classifyOutputDevice(endpoint.formFactor, endpoint.name)
}

/** The queue entries after the one playing: by entry id first, then by the track, so a restored queue still peeks. */
internal fun upNextEntries(state: HostSnapshot, limit: Int = 3): List<QueueEntry> {
    if (limit <= 0) return emptyList()
    val byEntry = state.queueEntries.indexOfFirst { it.queueId == state.currentEntryId }.takeIf { it >= 0 }
    val index = byEntry ?: state.queueEntries.indexOfFirst { it.song.id == state.currentTrack.id }.takeIf { it >= 0 }
    val after = if (index == null) state.queueEntries else state.queueEntries.drop(index + 1)
    return after.take(limit)
}

internal fun miniPlayerPeek(state: HostSnapshot, limit: Int = 3): MiniPlayerPeek = MiniPlayerPeek(
    outputKind = activeOutputKind(state),
    upNext = upNextEntries(state, limit),
    speedDial = state.speedDialPins.take(limit).map { it.asSong(state.songVersions) },
    owner = state.accountToken?.scope ?: com.musicglass.data.Scopes.GUEST,
    revision = state.queueRevision,
)

/** T11.2: a Speed Dial pin plays its song, or opens its collection, exactly as ProviderTile splits the two. */
internal fun playSpeedDialCard(card: ProviderHomeCard, owner: String, dispatch: HostCommandSink) {
    if (card.videoId != null) dispatch(DesktopCommand.PlayTrack(card.heard().song(owner)))
    else card.browseId?.let { dispatch(DesktopCommand.BrowseProvider(it, accountScope = owner.takeIf { scope -> scope.startsWith("account_") })) }
}

/** T11.2 (T4.2): the two-tone icon for the active output, tinted like the mini player's other glyphs. */
@Composable
internal fun OutputDeviceGlyph(kind: OutputDeviceKind, modifier: Modifier = Modifier,
    tint: Color = RiffColors.white.copy(alpha = RiffOpacity.nearOpaque)) {
    RiffIcon(kind.outputIcon(), label = "Output device: ${kind.name}", tint = tint, modifier = modifier)
}

private val MiniOutputBadge = Riff050.Mini.outputBadge
private val MiniOutputGlyphSize = Riff050.Mini.outputGlyph
private val MiniOutputVeil = Riff050.Mini.outputVeil
private val MiniPeekLine = Riff050.Mini.peekLine
private val MiniPeekRowHeight = Riff050.Mini.peekRow

@Composable
internal fun MiniPlayerContent(
    currentTrack: SongItem, isPlaying: Boolean, isBuffering: Boolean = false, position: State<Long>,
    volume: Float, isExpanded: Boolean, isAlwaysOnTop: Boolean = false, isSaved: Boolean = false,
    onTogglePlay: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onSeek: (Long) -> Unit = {},
    onVolumeChange: (Float) -> Unit = {}, onToggleAlwaysOnTop: () -> Unit = {}, onToggleExpand: () -> Unit,
    onRestoreMain: () -> Unit, onToggleLike: () -> Unit = {}, modifier: Modifier = Modifier,
    /** T11.2: tests and the gallery pass a fixed peek; null reads the host's narrow slice (production). */
    peek: MiniPlayerPeek? = null,
    onPlayPeekEntry: ((QueueEntry) -> Unit)? = null,
    onPlaySpeedDial: ((ProviderHomeCard) -> Unit)? = null,
) {
    val motion = LocalMotionPolicy.current
    // UI-11: keep the tone a State and read it only in draw, so its colour animation never recomposes the window.
    val tone = rememberArtworkTone(currentTrack)
    val miniBackdrop = rememberRiffBackdrop()
    val host = LocalDesktopHost.current
    val menuDispatch: HostCommandSink = { cmd -> host?.dispatch(cmd) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf<Rect?>(null) }
    // Lag audit pattern (Fix 6): a narrow distinct slice, so unrelated HostSnapshot updates skip the mini player.
    val livePeek = collectHostSlice<MiniPlayerPeek>(MiniPlayerPeek()) { miniPlayerPeek(it) }
    val shownPeek = peek ?: livePeek
    val playEntry: (QueueEntry) -> Unit = onPlayPeekEntry ?: { entry ->
        host?.dispatch(DesktopCommand.PlayQueueEntry(entry.queueId, shownPeek.revision))
    }
    val playSpeedDial: (ProviderHomeCard) -> Unit = onPlaySpeedDial ?: { card ->
        host?.let { h -> playSpeedDialCard(card, shownPeek.owner) { command -> h.dispatch(command) } }
    }
    CompositionLocalProvider(
        LocalRiffBackdrop provides miniBackdrop,
        LocalPageBackdrop provides miniBackdrop,
    ) {
    Box(modifier.fillMaxSize().miniSurfaceInput(onRestoreMain)) {
        Box(Modifier.matchParentSize().kyantBackdropSource(miniBackdrop)
            .drawBehind {
                val at = tone.value
                drawRect(Brush.verticalGradient(listOf(at, at.darker(RiffMini.shelf), RiffMini.ink)))
            })
        LocalWindowDragArea.current?.invoke(Modifier.matchParentSize())
        Box(Modifier.matchParentSize().kyantPageSource(miniBackdrop)) {
            AnimatedContent(targetState = isExpanded,
                transitionSpec = {
                    if (motion.reduced) {
                        fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) togetherWith
                            fadeOut(GlassMotion.exit(GlassMotion.screenMs, motion))
                    } else {
                        (fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) +
                            scaleIn(GlassMotion.timed(GlassMotion.screenMs, motion), initialScale = 0.94f)) togetherWith
                            (fadeOut(GlassMotion.exit(GlassMotion.screenMs, motion)) +
                                scaleOut(GlassMotion.exit(GlassMotion.screenMs, motion), targetScale = 0.97f))
                    }
                }, label = "mini layout") { expanded ->
                if (expanded) MiniExpanded(currentTrack, isPlaying, position, isAlwaysOnTop,
                    isSaved, onTogglePlay, onNext, onPrevious, onSeek, onToggleAlwaysOnTop, onToggleExpand,
                    onRestoreMain, onToggleLike, shownPeek, playEntry, playSpeedDial,
                    onOpenMenu = { anchor -> menuAnchor = anchor; menuOpen = true })
                else MiniCompact(currentTrack, isPlaying, tone, isAlwaysOnTop, isSaved, shownPeek.outputKind,
                    onTogglePlay, onNext, onPrevious, onSeek, onToggleAlwaysOnTop, onToggleExpand, onRestoreMain,
                    onToggleLike, onOpenMenu = { anchor -> menuAnchor = anchor; menuOpen = true })
            }
            MiniTopSeek(position, currentTrack.durationMs, onSeek, Modifier.align(Alignment.TopCenter))
        }
        // H6: a pop-up cannot be larger than its window, and this one is 160 px tall, so the menu gets a window of its own.
        val miniWindow = LocalDesktopWindow.current
        if (miniWindow != null && host != null) {
            if (menuOpen) MiniMenuWindow(host, miniWindow, menuAnchor, currentTrack, onDismiss = { menuOpen = false }, onRestoreMain = onRestoreMain)
        } else PlayerSongMenuOverlay(
            song = currentTrack,
            menuOpen = menuOpen,
            menuAnchor = menuAnchor,
            onDismissMenu = { menuOpen = false },
            dispatch = menuDispatch,
            placement = PopupPlacement.Below,
            clearPlayerBar = false,
            onNavigateAway = onRestoreMain,
        )
    }
    }
}

@Composable
private fun MiniCompact(
    currentTrack: SongItem, isPlaying: Boolean, tone: State<Color>, pinned: Boolean, saved: Boolean,
    outputKind: OutputDeviceKind,
    onTogglePlay: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onSeek: (Long) -> Unit,
    onTogglePin: () -> Unit, onToggleExpand: () -> Unit, onRestore: () -> Unit, onToggleLike: () -> Unit,
    onOpenMenu: (Rect?) -> Unit,
) {
    val motion = LocalMotionPolicy.current
    var artBounds by remember { mutableStateOf<Rect?>(null) }
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize().padding(RiffMini.pad), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(RiffMini.artwork).clip(RoundedCornerShape(RiffMini.artworkCorner))
                .onGloballyPositioned { artBounds = it.boundsInWindow() }
                .onPointerEvent(PointerEventType.Press) { event ->
                    if (event.buttons.isSecondaryPressed && currentTrack.id.isNotBlank()) {
                        onOpenMenu(artBounds)
                        event.changes.forEach { it.consume() }
                    }
                }) {
                Crossfade(targetState = currentTrack.artworkKey ?: currentTrack.id,
                    animationSpec = GlassMotion.timed(GlassMotion.artworkMs, motion), label = "mini artwork") { slot ->
                    val track = remember(slot) { currentTrack }
                    Box(Modifier.fillMaxSize().trackArtwork(track, 512))
                }
                Box(Modifier.matchParentSize().drawBehind {
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent, tone.value), startX = 0f))
                })
                // T11.2: the active output's two-tone shape, inside the cover so the compact 360x132 footprint never moves.
                Box(Modifier.align(Alignment.BottomStart).padding(RiffMini.gap).size(MiniOutputBadge)
                    .clip(CircleShape).background(RiffMini.ink.copy(alpha = MiniOutputVeil)),
                    contentAlignment = Alignment.Center) {
                    OutputDeviceGlyph(outputKind, Modifier.size(MiniOutputGlyphSize))
                }
            }
            Spacer(Modifier.width(RiffMini.pad))
            Column(Modifier.weight(1f)) {
                AnimatedContent(targetState = currentTrack, contentKey = { it.id },
                    transitionSpec = {
                        fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith
                            fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))
                    }, label = "mini title") { track ->
                    RiffText(track.title, style = RiffText.rowTitle.copy(fontSize = RiffMini.titleSize),
                        color = RiffColors.white, maxLines = 1, modifier = Modifier.padding(end = RiffMini.cornerReserve))
                }
                RiffText(if (isPlaying) currentTrack.artist else "Paused",
                    style = RiffText.subtitle.copy(fontSize = RiffMini.artistSize),
                    color = RiffColors.muted, maxLines = 1, modifier = Modifier.padding(end = RiffMini.cornerReserve))
                Spacer(Modifier.height(RiffMini.gap))
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    MiniCircle("Previous", RiffIcons.Previous, onPrevious)
                    MiniPlay(isPlaying, onTogglePlay)
                    MiniCircle("Next", RiffIcons.Next, onNext)
                    MiniLike(saved, onToggleLike)
                }
            }
        }
        Row(Modifier.align(Alignment.TopEnd).padding(top = RiffMini.topPad + RiffMini.resizeEdge + RiffMini.topSeekTouch, end = RiffMini.pad), horizontalArrangement = Arrangement.spacedBy(RiffMini.cornerGap)) {
            // Owner, 20 November 2026: no Lyrics (Sing) button on the mini player.
            MiniIconButton("Back to the full window", RiffIcons.Restore, onRestore)
            MiniIconButton(if (pinned) "Unpin" else "Always on top", RiffIcons.Pin, onTogglePin, on = pinned)
        }
    }
}

@Composable
private fun MiniExpanded(
    currentTrack: SongItem, isPlaying: Boolean, position: State<Long>,
    pinned: Boolean, saved: Boolean, onTogglePlay: () -> Unit, onNext: () -> Unit,
    onPrevious: () -> Unit, onSeek: (Long) -> Unit, onTogglePin: () -> Unit, onToggleExpand: () -> Unit,
    onRestore: () -> Unit, onToggleLike: () -> Unit, peek: MiniPlayerPeek,
    onPlayPeekEntry: (QueueEntry) -> Unit, onPlaySpeedDial: (ProviderHomeCard) -> Unit,
    onOpenMenu: (Rect?) -> Unit,
) {
    // Overnight wireframe, 22 November 2026: the window's top edge cut the cover off, and the window buttons sat on it.
    // The cover now sits whole beside the song and artist, with the window buttons in that row; the times sit over the
    // controls (the window's top edge stays the seek strip).
    val motion = LocalMotionPolicy.current
    var artBounds by remember { mutableStateOf<Rect?>(null) }
    Column(Modifier.fillMaxSize().padding(start = RiffMini.pad, end = RiffMini.pad, bottom = RiffMini.pad,
        top = RiffMini.topPad + RiffMini.resizeEdge + RiffMini.topSeekTouch)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(RiffMini.artwork).clip(RoundedCornerShape(RiffMini.artworkCorner))
                .onGloballyPositioned { artBounds = it.boundsInWindow() }
                .onPointerEvent(PointerEventType.Press) { event ->
                    if (event.buttons.isSecondaryPressed && currentTrack.id.isNotBlank()) {
                        onOpenMenu(artBounds)
                        event.changes.forEach { it.consume() }
                    }
                }) {
                Crossfade(targetState = currentTrack.artworkKey ?: currentTrack.id,
                    animationSpec = GlassMotion.timed(GlassMotion.artworkMs, motion), label = "mini expanded artwork") { slot ->
                    val track = remember(slot) { currentTrack }
                    Box(Modifier.fillMaxSize().trackArtwork(track, 512))
                }
            }
            Spacer(Modifier.width(RiffMini.pad))
            Column(Modifier.weight(1f)) {
                AnimatedContent(targetState = currentTrack, contentKey = { it.id },
                    transitionSpec = {
                        fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith
                            fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))
                    }, label = "mini expanded title") { track ->
                    RiffText(track.title, style = RiffText.rowTitle.copy(fontSize = RiffMini.titleSize),
                        color = RiffColors.white, maxLines = 2)
                }
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffMini.gap)) {
                    // T11.2: the same two-tone output shape as compact, beside the artist so it never covers a control.
                    OutputDeviceGlyph(peek.outputKind, Modifier.size(RiffMini.smallGlyph), tint = RiffColors.muted)
                    RiffText(if (isPlaying) currentTrack.artist else "Paused",
                        style = RiffText.subtitle.copy(fontSize = RiffMini.artistSize), color = RiffColors.muted, maxLines = 1)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(RiffMini.cornerGap)) {
                MiniIconButton("Back to the full window", RiffIcons.Restore, onRestore)
                MiniIconButton(if (pinned) "Unpin" else "Always on top", RiffIcons.Pin, onTogglePin, on = pinned)
            }
        }
        // T11.2: an optional Up Next / Speed Dial peek, collapsed to one line and absent when there is nothing to show.
        MiniPeek(peek, onPlayPeekEntry, onPlaySpeedDial)
        Box(Modifier.fillMaxWidth().weight(1f).padding(top = RiffMini.gap)) {
            LyricsView(currentTrack, position, onSeek, surface = LyricsSurface.MiniExpanded)
        }
        MiniExpandedTime(position, currentTrack.durationMs, Modifier.align(Alignment.End))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(RiffMini.iconButton))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                MiniCircle("Previous", RiffIcons.Previous, onPrevious)
                Spacer(Modifier.width(RiffSpace.block))
                MiniPlay(isPlaying, onTogglePlay)
                Spacer(Modifier.width(RiffSpace.block))
                MiniCircle("Next", RiffIcons.Next, onNext)
                Spacer(Modifier.width(RiffSpace.item))
                MiniLike(saved, onToggleLike)
            }
            MiniIconButton("Compact", RiffIcons.ArrowDown, onToggleExpand)
        }
    }
}

/**
 * T11.2: the single-line Up Next preview and the toggle that opens the queue rows and the Speed Dial jumps. Everything
 * is plain text and a tinted fill (no extra Kyant readers, no idle animation), and it is composed only when there is
 * something to show, so the default geometry of both sizes is unchanged.
 */
@Composable
private fun MiniPeek(peek: MiniPlayerPeek, onPlayEntry: (QueueEntry) -> Unit, onPlaySpeedDial: (ProviderHomeCard) -> Unit) {
    val next = peek.upNext.firstOrNull()
    if (next == null && peek.speedDial.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffMini.cornerGap)) {
        Row(Modifier.fillMaxWidth().height(MiniPeekLine), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffMini.gap)) {
            RiffText("Up next", style = RiffText.subtitle.copy(fontSize = RiffMini.artistSize),
                color = RiffColors.muted, maxLines = 1)
            RiffText(next?.song?.title ?: "Nothing queued", style = RiffText.subtitle.copy(fontSize = RiffMini.artistSize),
                color = RiffColors.white.copy(alpha = RiffOpacity.nearOpaque), maxLines = 1, modifier = Modifier.weight(1f))
            MiniIconButton(if (open) "Hide up next" else "Up next",
                if (open) RiffIcons.ArrowUp else RiffIcons.ArrowDown, { open = !open })
        }
        if (open) {
            peek.upNext.forEach { entry ->
                MiniPeekRow(entry.song.title, entry.song.artist, label = "Play ${entry.song.title} from Up next",
                    onClick = { onPlayEntry(entry) })
            }
            if (peek.speedDial.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().height(MiniPeekRowHeight), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffMini.gap)) {
                    RiffText("Speed dial", style = RiffText.subtitle.copy(fontSize = RiffMini.artistSize),
                        color = RiffColors.muted, maxLines = 1)
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(RiffMini.gap)) {
                        peek.speedDial.take(2).forEach { card -> MiniSpeedDialChip(card) { onPlaySpeedDial(card) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniPeekRow(title: String, subtitle: String, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(MiniPeekRowHeight).clip(RoundedCornerShape(RiffMini.artworkCorner))
        .riffClickable(role = Role.Button, label = label, hover = HoverKind.Row, onClick = onClick)
        .padding(horizontal = RiffMini.gap), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffMini.gap)) {
        Column(Modifier.weight(1f)) {
            RiffText(title, style = RiffText.subtitle.copy(fontSize = RiffMini.artistSize),
                color = RiffColors.white, maxLines = 1)
            if (subtitle.isNotBlank()) RiffText(subtitle, style = RiffText.subtitle.copy(fontSize = RiffMini.artistSize),
                color = RiffColors.muted, maxLines = 1)
        }
    }
}

@Composable
private fun MiniSpeedDialChip(card: ProviderHomeCard, onClick: () -> Unit) {
    Box(Modifier.height(MiniPeekRowHeight).clip(RoundedCornerShape(RiffRadius.pill))
        .background(RiffColors.white.copy(alpha = RiffOpacity.selected))
        .riffClickable(role = Role.Button, label = "Play ${card.title} from Speed dial", hover = HoverKind.Row, onClick = onClick)
        .padding(horizontal = RiffMini.gap), contentAlignment = Alignment.Center) {
        RiffText(card.title, style = RiffText.subtitle.copy(fontSize = RiffMini.artistSize),
            color = RiffColors.white, maxLines = 1)
    }
}

@Composable
private fun MiniCircle(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Box(Modifier.size(RiffMini.circle)
        .riffClickable(role = Role.Button, label = label, hover = HoverKind.Icon, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffMini.skipGlyph))
    }
}

@Composable
private fun MiniIconButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit,
    onArtwork: Boolean = false, on: Boolean = false) {
    Box(Modifier.size(RiffMini.iconButton).then(if (onArtwork) Modifier.playerCornerButton() else Modifier.clip(CircleShape))
        .riffClickable(focusShape=CircleShape,role = Role.Button, label = label, hover = HoverKind.None, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = if (on) LocalAccent.current else RiffColors.white.copy(alpha = RiffOpacity.nearOpaque),
            modifier = Modifier.size(RiffMini.smallGlyph))
    }
}

@Composable
private fun MiniPlay(isPlaying: Boolean, onClick: () -> Unit) {
    // As the full player: a plain white Play or Pause, no disc behind it.
    Box(Modifier.size(RiffMini.playCircle).clip(CircleShape)
        .riffClickable(focusShape=CircleShape,role = Role.Button, label = if (isPlaying) "Pause" else "Play", hover = HoverKind.None, onClick = onClick)
        .semantics { contentDescription = if (isPlaying) "Pause" else "Play" }, contentAlignment = Alignment.Center) {
        RiffIcon(if (isPlaying) RiffIcons.Pause else RiffIcons.Play, tint = RiffColors.white,
            modifier = Modifier.size(RiffMini.playGlyph))
    }
}

@Composable
private fun MiniLike(saved: Boolean, onClick: () -> Unit) {
    val motion = LocalMotionPolicy.current
    val tint by animateColorAsState(if (saved) LocalAccent.current else RiffColors.white,
        GlassMotion.timed(GlassMotion.selectionMs, motion), label = "mini like")
    Box(Modifier.size(RiffMini.circle)
        .riffClickable(role = Role.Button, label = if (saved) "Unlike" else "Like", hover = HoverKind.Icon, onClick = onClick)
        .semantics { contentDescription = if (saved) "Unlike" else "Like" }, contentAlignment = Alignment.Center) {
        RiffLikeIcon(saved, tint, Modifier.size(RiffMini.glyph))
    }
}

/**
 * Owner, 20 November 2026: the mini player takes every click on it, so nothing under it reacts; a click on its empty
 * space (not on a control, and not the end of a window drag) opens the full player in the main window.
 */
private fun Modifier.miniSurfaceInput(onOpenPlayer: () -> Unit): Modifier = pointerInput(onOpenPlayer) {
    fun screen(): java.awt.Point? = runCatching { java.awt.MouseInfo.getPointerInfo()?.location }.getOrNull()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val start = screen()
        val startedOnControl = down.isConsumed
        var up: androidx.compose.ui.input.pointer.PointerInputChange? = null
        while (up == null) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) up = change
        }
        val end = screen()
        val moved = if (start != null && end != null) start.distance(end) > RiffMini.TAP_SLOP_PX
            else up != null && (up.position - down.position).getDistance() > RiffMini.TAP_SLOP_PX
        if (up != null && !startedOnControl && !up.isConsumed && !moved) onOpenPlayer()
        up?.consume()
    }
}

/** Lag audit Fix 6: quantised to 1 Hz so expanded mini-player time never recomposes at 10 Hz. */
@Composable
private fun MiniExpandedTime(position: State<Long>, durationMs: Long, modifier: Modifier = Modifier) {
    val ms by remember(position) { derivedStateOf { position.value / 1000L * 1000L } }
    RiffText("${formatDuration(ms)} / ${formatDuration(durationMs)}",
        style = RiffText.subtitle.copy(fontSize = RiffMini.artistSize), color = RiffColors.muted,
        modifier = modifier.semantics { contentDescription = "Position" })
}

/** The whole top edge is the seek target: tap or drag anywhere on it; commits on release (DESK-ROOT-4-02). */
@Composable
private fun MiniTopSeek(position: State<Long>, durationMs: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    var dragFraction by remember(durationMs) { mutableStateOf<Float?>(null) }
    val latestOnSeek by rememberUpdatedState(onSeek)
    Box(modifier.padding(top = RiffMini.resizeEdge).fillMaxWidth().height(RiffMini.topSeekTouch)
        .pointerInput(durationMs) {
            fun fractionAt(x: Float): Float = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                var lastFraction = fractionAt(down.position.x)
                dragFraction = lastFraction
                var released = false
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        lastFraction = fractionAt(change.position.x)
                        dragFraction = lastFraction
                        change.consume()
                        if (!change.pressed) {
                            released = true
                            break
                        }
                    }
                } finally {
                    dragFraction = null
                }
                if (released) latestOnSeek((lastFraction * durationMs).toLong())
            }
        }
        .semantics { contentDescription = "Seek" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().height(RiffMini.seekHeight)) {
            val fraction = dragFraction ?: (position.value.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            val corner = CornerRadius(size.height / 2)
            drawRoundRect(RiffColors.white.copy(alpha = RiffOpacity.selected), cornerRadius = corner)
            drawRoundRect(RiffColors.white, size = Size(size.width * fraction, size.height), cornerRadius = corner)
        }
    }
}

/** Plain documents have no timed current line; respect the shared document offset and romanization. */
internal fun miniLyricText(loaded: LyricsLoadState.Loaded?, presentedMs: Long, lines: List<LyricLine> = loaded?.document?.lines.orEmpty()): String? {
    if (loaded?.document?.timed != true) return null
    val line = lines.getOrNull(activeLyricLine(lines, presentedMs + loaded.offsetMs)) ?: return null
    if (line.gap) return "Instrumental"
    val roman = line.romanized?.let { it + if (line.romanizedAuto) " \u00b7 Auto" else "" }
    return when (loaded.romanMode) {
        LyricsRomanMode.Original -> line.text
        LyricsRomanMode.Romanized -> roman ?: line.text
        LyricsRomanMode.Both -> if (roman == null) line.text else line.text + "\n" + roman
    }
}

/** The tray's tooltip, cut to Windows' 127-character limit with an ellipsis. */
internal fun trayTooltip(title: String, artist: String): String {
    val text = if (title.isBlank()) "Riff" else "Riff \u00b7 $title \u2014 $artist"
    return if (text.length <= 127) text else text.take(126) + "\u2026"
}

/** Audit F9: the expanded mini-player's artwork height in a [height]-tall window, after the controls and lyrics. */
internal fun miniExpandedArtworkHeight(height: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
    minOf(height * RiffMini.expandedArtworkShare, height - RiffMini.expandedControls - RiffMini.lyricsMin)
        .coerceAtLeast(RiffMini.none)
