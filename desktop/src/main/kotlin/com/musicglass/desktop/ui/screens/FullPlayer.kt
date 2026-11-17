@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import kotlin.math.max
import kotlin.math.roundToInt

internal fun playerStacks(width: Float, height: Float): Boolean =
    width / height.coerceAtLeast(1f) < RiffImmersive.stackBelowAspect

/** The player bar's artwork rect in window coordinates, written by the bar and read by the overlay's morph. */
internal val LocalPlayerBarArtwork = androidx.compose.runtime.compositionLocalOf { mutableStateOf<Rect?>(null) }

/** The morph's progress (0 = the bar, 1 = the full player); the bar fades its own artwork out as it rises. */
internal val LocalPlayerCover = androidx.compose.runtime.compositionLocalOf { 0f }

/** The player's own state, read once by the overlay so its column stays simple. */
internal data class FullPlayerState(
    val track: SongItem, val playing: Boolean, val buffering: Boolean, val volume: Float, val shuffle: Boolean,
    val repeatMode: RepeatMode, val sing: Boolean, val saved: Boolean, val accountLike: Boolean,
    val visualizerShown: Boolean, val sleepText: String?, val outputName: String, val lyricLine: String?,
    /** A gallery-only stand-in for the artwork (a photo-like gradient), so the glass has something to bend. */
    val artwork: androidx.compose.ui.graphics.ImageBitmap? = null,
)

internal fun fullPlayerState(snapshot: HostSnapshot, lyricLine: String?): FullPlayerState = FullPlayerState(
    track = snapshot.currentTrack, playing = snapshot.playWhenReady, buffering = snapshot.isBuffering,
    volume = snapshot.volume, shuffle = snapshot.isShuffle, repeatMode = snapshot.repeatMode,
    sing = snapshot.singEnabled, saved = snapshot.isCurrentTrackSaved,
    accountLike = canLikeOnAccount(snapshot.currentTrack, snapshot), visualizerShown = snapshot.visualizerShown,
    sleepText = sleepRemainingLabel(snapshot.sleep), outputName = outputDeviceName(snapshot), lyricLine = lyricLine,
)

internal fun sleepRemainingLabel(sleep: SleepPlan, now: Long = System.currentTimeMillis()): String? = when (sleep.mode) {
    SleepMode.Off -> null
    SleepMode.Deadline -> "${((sleep.deadlineMs - now).coerceAtLeast(0) / 60000L)} min"
    SleepMode.Tracks -> "${sleep.songsLeft} songs"
    SleepMode.Queue -> "end of queue"
}

internal fun outputDeviceName(snapshot: HostSnapshot): String =
    snapshot.outputDevices.endpoints.firstOrNull { it.id == snapshot.outputDeviceId }?.name ?: "This PC"

/**
 * Recovery R4.8: the full player as an overlay, not a route. It is a 9 : 7 split in the artwork's readable colour; the
 * artwork flies from the bar's artwork (M23) while the colour fades in and the right column's groups rise in order. Esc,
 * the ⌄ button and Back close it; nothing below it moves or gains a history entry.
 */
@Composable
internal fun RiffFullPlayer(
    state: FullPlayerState, position: State<Long>, progress: Float, onClose: () -> Unit,
    dispatch: HostCommandSink, onSeek: (Long) -> Unit, onTogglePlay: () -> Unit, onNext: () -> Unit,
    onPrevious: () -> Unit, onToggleShuffle: () -> Unit, onToggleRepeat: () -> Unit, onVolume: (Float) -> Unit,
    onLike: () -> Unit, onLyrics: () -> Unit, onQueue: () -> Unit, onMiniPlayer: () -> Unit,
    modifier: Modifier = Modifier, panel: PlayerPanel = PlayerPanel.Controls, onPanel: (PlayerPanel) -> Unit = {},
) {
    if (state.track.id.isBlank()) return
    val motion = LocalMotionPolicy.current
    val tone by rememberArtworkTone(state.track)
    val barArtwork = LocalPlayerBarArtwork.current.value
    val density = LocalDensity.current
    val focus = remember { FocusRequester() }
    // M23/M24: reduced motion is a plain cross-fade; otherwise the artwork carries the bar's bounds into the square.
    val carry = if (motion.reduced) 1f else progress.coerceIn(0f, 1f)
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var square by remember { mutableStateOf(Rect.Zero) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf(Rect.Zero) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var addingTo by remember { mutableStateOf(false) }
    val copyLink = rememberSongLinkCopy(dispatch)
    // Owner fix 4: the player is its own backdrop source, so its Pill glass bends the player's colour and artwork.
    val overlayBackdrop = rememberRiffBackdrop()
    LaunchedEffect(Unit) { focus.requestFocus() }

    CompositionLocalProvider(LocalPageTint provides tone) {
        Box(modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) { onClose(); true } else false
        }.focusRequester(focus).focusable()) {
            CompositionLocalProvider(LocalRiffBackdrop provides overlayBackdrop) {
            BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { rootOrigin = it.boundsInWindow().topLeft }) {
                val maxHeightDp = maxHeight
                val stacked = playerStacks(maxWidth.value, maxHeight.value)
                val squareSize = if (stacked) minOf(maxWidth - RiffImmersive.sidePad * 2, RiffImmersive.stackArtwork)
                    else maxHeight
                val from = barArtwork ?: square
                val squarePx = with(density) { squareSize.toPx() }
                val targetTopLeft = if (stacked) Offset((with(density) { maxWidth.toPx() } - squarePx) / 2f,
                    with(density) { RiffImmersive.sidePad.toPx() }) else Offset.Zero
                val shown = playerArtworkRect(from,
                    Rect(targetTopLeft, Size(with(density) { squareSize.toPx() }, with(density) { squareSize.toPx() })),
                    carry)
                // Owner fix 4: the colour and the artwork are the player's own recorded backdrop, so the Pill glass above
                // bends the player rather than the dark page underneath it.
                Box(Modifier.matchParentSize().kyantBackdropSource(overlayBackdrop)) {
                // The colour: transparent at the bar, the artwork's tone when open.
                Box(Modifier.fillMaxSize().background(tone.copy(alpha = if (motion.reduced) 1f else progress.coerceIn(0f, 1f))))
                // The square's final place, reported by an invisible spacer, for the morph's target and the fade.
                Box(Modifier.offset { IntOffset(targetTopLeft.x.roundToInt(), targetTopLeft.y.roundToInt()) }
                    .size(squareSize).onGloballyPositioned { square = it.boundsInWindow() })
                Box(Modifier.offset { IntOffset((shown.left - rootOrigin.x).roundToInt(),
                        (shown.top - rootOrigin.y).roundToInt()) }
                    .size(with(density) { shown.width.toDp() }, with(density) { shown.height.toDp() })
                    .semantics { contentDescription = "Player artwork" }
                    .then(if (state.artwork != null) Modifier.drawImageArtwork(state.artwork)
                        else Modifier.trackArtwork(state.track, 2048)))
                // The sideways fade from the artwork into the colour, no hard edge (smoothstep stops).
                Box(Modifier.offset { IntOffset((max(shown.left, targetTopLeft.x) + shown.width * (1 - RiffImmersive.sideFade) - rootOrigin.x).roundToInt(), 0) }
                    .size(with(density) { (shown.width * RiffImmersive.sideFade).toDp() }, maxHeightDp)
                    .background(Brush.horizontalGradient(*sideFadeStops(tone))))
                }
                // The ⌄ close button, under the title-bar gradient. The glass is a child behind the glyph, so the face is
                // never inside the layer the lens bends.
                Box(Modifier.offset { IntOffset(with(density) { RiffSpace.screenEdge.toPx() }.roundToInt(),
                        with(density) { (RiffDesktop.titleBarHeight + RiffSpace.item).toPx() }.roundToInt()) }
                    .size(RiffImmersive.closeSize)
                    .riffClickable(role = Role.Button, label = "Close the player", onClick = onClose)
                    .semantics { contentDescription = "Close the player" }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.ArrowDown, tint = RiffColors.white,
                        modifier = Modifier.size(RiffDesktop.largeArtworkRadius))
                }
                if (stacked) {
                    Column(Modifier.fillMaxSize().padding(top = squareSize + RiffImmersive.sidePad * 2, start = RiffImmersive.sidePad,
                        end = RiffImmersive.sidePad, bottom = RiffImmersive.sidePad),
                        verticalArrangement = Arrangement.Center) {
                        PlayerColumn(state, position, progress, carry, motion, dispatch, onSeek, onTogglePlay, onNext,
                            onPrevious, onToggleShuffle, onToggleRepeat, onVolume, onLike, onLyrics, onQueue, onMiniPlayer,
                            { anchor -> menuAnchor = anchor; menuOpen = true }, onAddToPlaylist = { addingTo = true },
                            panel = panel, onPanel = onPanel)
                    }
                } else {
                    Row(Modifier.fillMaxSize()) {
                        Spacer(Modifier.weight(RiffImmersive.leftParts))
                        Box(Modifier.weight(RiffImmersive.rightParts).fillMaxHeight().padding(horizontal = RiffImmersive.sidePad).padding(top = RiffDesktop.titleBarHeight),
                            contentAlignment = Alignment.CenterStart) {
                            PlayerColumn(state, position, progress, carry, motion, dispatch, onSeek, onTogglePlay, onNext,
                                onPrevious, onToggleShuffle, onToggleRepeat, onVolume, onLike, onLyrics, onQueue, onMiniPlayer,
                                { anchor -> menuAnchor = anchor; menuOpen = true }, onAddToPlaylist = { addingTo = true },
                            panel = panel, onPanel = onPanel)
                        }
                    }
                }
            }
            }
            if (menuOpen) {
                val song = state.track
                RiffGlassPopup(expanded = true, onDismissRequest = { menuOpen = false }, anchor = menuAnchor,
                    placement = PopupPlacement.End, paneTitle = "Song options") {
                    RiffMenuGroupLabel("Playback tools")
                    RiffGlassMenuRow(if (state.sleepText != null) "Sleep timer · ${state.sleepText}" else "Sleep timer",
                        RiffIcons.Timer) { menuOpen = false; sheet = "sleep" }
                    RiffGlassMenuRow("Playback speed", RiffIcons.Play) { menuOpen = false; sheet = "speed" }
                    RiffGlassMenuRow("Equalizer", null) { menuOpen = false; sheet = "eq" }
                    RiffMenuGroupLabel("This song")
                    RiffGlassMenuRow("Add to playlist", RiffIcons.Add) { menuOpen = false; addingTo = true }
                    RiffGlassMenuRow("View artist", RiffIcons.Podcasts, enabled = song.artist.isNotBlank()) {
                        menuOpen = false; onClose()
                        dispatch(DesktopCommand.OpenArtistDetail(song.artistId ?: "artist:${song.artist}"))
                    }
                    RiffGlassMenuRow("View album", RiffIcons.Library, enabled = song.album.isNotBlank()) {
                        menuOpen = false; onClose()
                        dispatch(DesktopCommand.OpenAlbumDetail(song.albumId ?: "album:${song.album}:${song.artist}"))
                    }
                    RiffGlassMenuRow("About this song", RiffIcons.Open) {
                        menuOpen = false; onClose(); dispatch(DesktopCommand.OpenSongBackground(song))
                    }
                    RiffGlassMenuRow("Share YouTube Music link", RiffIcons.Share,
                        enabled = publicSongId(song) != null) {
                        menuOpen = false
                        publicSongId(song)?.let { id ->
                            songShareText(song.title, song.artist, id, false)?.let(copyLink)
                        }
                    }
                    RiffGlassMenuRow("Stats for nerds", null) {
                        menuOpen = false; onClose(); dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Diagnostics))
                    }
                }
            }
            if (addingTo) PlaylistChooser(state.track, onDismiss = { addingTo = false }, dispatch = dispatch)
            sheet?.let { which ->
                val title = when (which) { "sleep" -> "Sleep timer"; "speed" -> "Playback speed"; "eq" -> "Equalizer"; else -> "Player" }
                RiffGlassPopup(expanded = true, onDismissRequest = { sheet = null }, anchor = null, veil = true,
                    paneTitle = title) {
                    when (which) {
                        "sleep" -> SleepTimerTools()
                        "speed" -> PlaybackSpeedControls()
                        "eq" -> CanonicalEqualizerPanel()
                    }
                }
            }
        }
    }
}

/** The right column's six groups, rising in order while the player opens (M23). */
@Composable
private fun PlayerColumn(
    state: FullPlayerState, position: State<Long>, progress: Float, carry: Float, motion: MotionPolicy,
    dispatch: HostCommandSink, onSeek: (Long) -> Unit, onTogglePlay: () -> Unit, onNext: () -> Unit,
    onPrevious: () -> Unit, onToggleShuffle: () -> Unit, onToggleRepeat: () -> Unit, onVolume: (Float) -> Unit,
    onLike: () -> Unit, onLyrics: () -> Unit, onQueue: () -> Unit, onMiniPlayer: () -> Unit,
    onMore: (Rect) -> Unit, onAddToPlaylist: () -> Unit, panel: PlayerPanel, onPanel: (PlayerPanel) -> Unit,
) {
    val rise = with(LocalDensity.current) { RiffImmersive.riseDistance.toPx() }
    @Composable fun group(index: Int, content: @Composable () -> Unit) {
        val start = .12f + index * .1f
        val shown = motionRamp(carry, start, (start + .45f).coerceAtMost(1f))
        Box(Modifier.graphicsLayer { alpha = if (motion.reduced) 1f else shown
            translationY = if (motion.reduced) 0f else (1f - shown) * rise }) { content() }
    }
    @Composable fun controlsGroups() { Column(Modifier.fillMaxWidth().padding(vertical = RiffSpace.block),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(RiffImmersive.groupGap)) {
        group(0) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(RiffDesktop.compactGap)) {
                RiffText(state.track.title, style = RiffText.headline.copy(fontSize = RiffImmersive.titleSize),
                    color = RiffColors.white, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.semantics { contentDescription = "Player title" })
                RiffText(state.track.artist, style = RiffText.body.copy(fontSize = RiffImmersive.artistSize),
                    color = RiffColors.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.riffClickable(role = Role.Button, label = "View artist", hover = HoverKind.None) {
                        dispatch(DesktopCommand.OpenArtistDetail(state.track.artistId ?: "artist:${state.track.artist}"))
                    }.semantics { contentDescription = "Player artist" })
                Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.block), verticalAlignment = Alignment.CenterVertically) {
                    PlayerFlatIcon("Like", if (state.saved || state.accountLike) RiffColors.pink else RiffColors.white,
                        onClick = onLike) { tint ->
                        RiffLikeIcon(state.saved || state.accountLike, tint, Modifier.size(RiffDesktop.largeArtworkRadius))
                    }
                    var anchor by remember { mutableStateOf(Rect.Zero) }
                    PlayerFlatIcon("More song options", RiffColors.white, onClick = { onMore(anchor) },
                        modifier = Modifier.onGloballyPositioned { anchor = it.boundsInWindow() }) { tint ->
                        RiffIcon(RiffIcons.More, tint = tint, modifier = Modifier.size(RiffDesktop.largeArtworkRadius))
                    }
                }
            }
        }
        val lyric = currentLyricLine(state.track.id, position) ?: state.lyricLine
        if (lyric != null) group(1) {
            RiffText(lyric, style = RiffText.body.copy(fontSize = RiffImmersive.lyricSize),
                color = RiffColors.white.copy(alpha = RiffImmersive.lyricAlpha), maxLines = 1,
                modifier = Modifier.semantics { contentDescription = "Current lyric" })
        }
        if (state.visualizerShown) group(2) {
            CompositionLocalProvider(LocalLyricsVisible provides true) {
                Box(Modifier.height(RiffImmersive.visualizerHeight)) { VisualizerStrip(true) }
            }
        }
        val lyricHost = LocalDesktopHost.current
        group(3) {
            PlayerTimeline(position, state.track.durationMs, onSeek, probeName = "player-time",
                seekLyric = { ms -> val s = lyricHost?.state?.value
                    seekLyricLine((s?.lyricsState as? LyricsLoadState.Loaded)?.takeIf { s.lyricsTrackId == state.track.id }, ms) })
        }
        group(4) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically) {
                PlayerIconToggle(RiffIcons.Shuffle, if (state.shuffle) "Shuffle on" else "Shuffle", state.shuffle, onToggleShuffle)
                PlayerIconToggle(RiffIcons.Previous, "Previous", false, onPrevious)
                Box(Modifier.size(RiffImmersive.playCircle).clip(CircleShape).background(RiffColors.white)
                    .riffClickable(role = Role.Button, label = if (state.playing) "Pause" else "Play",
                        hover = HoverKind.None, onClick = onTogglePlay)
                    .semantics { contentDescription = if (state.playing) "Pause" else "Play" },
                    contentAlignment = Alignment.Center) {
                    RiffIcon(if (state.playing) RiffIcons.Pause else RiffIcons.Play, tint = RiffColors.ink,
                        modifier = Modifier.size(RiffImmersive.transportGlyph))
                }
                PlayerIconToggle(RiffIcons.Next, "Next", false, onNext)
                PlayerIconToggle(if (state.repeatMode == RepeatMode.One) RiffIcons.RepeatOne else RiffIcons.Repeat,
                    if (state.repeatMode == RepeatMode.Off) "Repeat" else "Repeat on", state.repeatMode != RepeatMode.Off,
                    onToggleRepeat)
            }
        }
        group(5) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(Modifier.fillMaxWidth(.72f), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffDesktop.compactGap)) {
                    RiffIcon(RiffIcons.Volume, tint = RiffColors.muted, modifier = Modifier.size(RiffDesktop.largeArtworkRadius))
                    Box(Modifier.weight(1f)) {
                        RiffSlider("Volume", state.volume, 0f..1f, onVolume, valueText = { "${(it * 100).toInt()} %" })
                    }
                }
            }
        }
        group(6) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center) {
                PlayerFlatLabel("This PC", RiffIcons.Volume, onClick = { dispatch(DesktopCommand.RefreshOutputDevices) })
                PlayerFlatLabel("Cast", RiffIcons.Cast, onClick = { dispatch(DesktopCommand.OsCapabilityNotice("Cast is not available on this PC")) })
                Spacer(Modifier.width(RiffSpace.block))
                PlayerFlatIcon("Lyrics", RiffColors.white, onClick = { onPanel(PlayerPanel.Lyrics) }) { tint ->
                    RiffIcon(RiffIcons.Lyrics, tint = tint, modifier = Modifier.size(RiffDesktop.largeArtworkRadius))
                }
                PlayerFlatIcon("Queue", RiffColors.white, onClick = { onPanel(PlayerPanel.Queue) }) { tint ->
                    RiffIcon(RiffIcons.Queue, tint = tint, modifier = Modifier.size(RiffDesktop.largeArtworkRadius))
                }
                PlayerFlatIcon("Mini-player", RiffColors.white, onClick = onMiniPlayer) { tint ->
                    RiffIcon(RiffIcons.Mini, tint = tint, modifier = Modifier.size(RiffDesktop.largeArtworkRadius))
                }
            }
        }
    }
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            androidx.compose.animation.AnimatedContent(panel,
                transitionSpec = {
                    when {
                        motion.reduced -> androidx.compose.animation.fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith
                            androidx.compose.animation.fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))
                        initialState == PlayerPanel.Controls -> (androidx.compose.animation.fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) +
                            androidx.compose.animation.slideInVertically(GlassMotion.timed(GlassMotion.screenMs, motion)) { it / 3 }) togetherWith
                            (androidx.compose.animation.fadeOut(GlassMotion.exit(GlassMotion.screenMs, motion)) +
                                androidx.compose.animation.slideOutVertically(GlassMotion.exit(GlassMotion.screenMs, motion)) { it / 6 })
                        targetState == PlayerPanel.Controls -> (androidx.compose.animation.fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) +
                            androidx.compose.animation.slideInVertically(GlassMotion.timed(GlassMotion.screenMs, motion)) { -it / 6 }) togetherWith
                            (androidx.compose.animation.fadeOut(GlassMotion.exit(GlassMotion.screenMs, motion)) +
                                androidx.compose.animation.slideOutVertically(GlassMotion.exit(GlassMotion.screenMs, motion)) { it / 3 })
                        else -> androidx.compose.animation.fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) togetherWith
                            androidx.compose.animation.fadeOut(GlassMotion.exit(GlassMotion.screenMs, motion))
                    }
                }, label = "player panel") { shown ->
                when (shown) {
                    PlayerPanel.Controls -> controlsGroups()
                    PlayerPanel.Queue -> PlayerQueuePanel(state, position, dispatch, onPanel, Modifier.fillMaxSize())
                    PlayerPanel.Lyrics -> LyricsView(state.track, position, onSeek, surface = LyricsSurface.Player)
                    PlayerPanel.DjOrder -> PlayerDjPanel(dispatch, onPanel, Modifier.fillMaxSize())
                    else -> controlsGroups()
                }
            }
        }
        PlayerSlimStrip(state, position, panel, onPanel, onSeek, onTogglePlay, onNext, onPrevious)
    }
}

@Composable
private fun currentLyricLine(trackId: String, position: State<Long>): String? {
    val host = LocalDesktopHost.current ?: return null
    val state by host.state.collectAsState()
    val loaded = (state.lyricsState as? LyricsLoadState.Loaded)?.takeIf { state.lyricsTrackId == trackId } ?: return null
    return seekLyricLine(loaded, position.value)
}

@Composable
private fun PlayerFlatIcon(label: String, tint: Color, modifier: Modifier = Modifier, onClick: () -> Unit,
    content: @Composable (Color) -> Unit) {
    Box(modifier.size(RiffImmersive.circle).riffClickable(role = Role.Button, label = label, hover = HoverKind.Icon, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) { content(tint) }
}

@Composable
private fun PlayerFlatLabel(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    RiffTooltip(label) {
        Row(Modifier.height(RiffImmersive.pillHeight)
            .riffClickable(role = Role.Button, label = label, hover = HoverKind.Icon, onClick = onClick)
            .semantics { contentDescription = label }.padding(horizontal = RiffSpace.item),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffDesktop.compactGap)) {
            RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffDesktop.rowInset))
            RiffText(label, style = RiffText.subtitle, color = RiffColors.white, maxLines = 1)
        }
    }
}

@Composable
private fun PlayerIconToggle(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean,
    onClick: () -> Unit) {
    val motion = LocalMotionPolicy.current
    val tint by androidx.compose.animation.animateColorAsState(if (on) RiffColors.pink else RiffColors.white,
        GlassMotion.timed(GlassMotion.selectionMs, motion), label = "$label colour")
    Box(Modifier.size(RiffImmersive.transportIcon).riffClickable(role = Role.Button, label = label,
        hover = HoverKind.Icon, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = tint, modifier = Modifier.size(RiffImmersive.transportGlyph))
    }
}

@Composable
private fun PlaylistChooser(song: SongItem, onDismiss: () -> Unit, dispatch: HostCommandSink) {
    val host = LocalDesktopHost.current ?: return
    val snapshot by host.state.collectAsState()
    val eligible = snapshot.libraryPlaylists.filter { !song.scope.startsWith("account_") || it.scope == song.scope }
    RiffGlassPopup(expanded = true, onDismissRequest = onDismiss, anchor = null, veil = true, paneTitle = "Add to playlist") {
        if (eligible.isEmpty()) RiffGlassMenuRow("No playlists yet", null, enabled = false) {}
        eligible.forEach { playlist ->
            RiffGlassMenuRow(playlist.name, RiffIcons.Library) {
                dispatch(DesktopCommand.AddToPlaylist(playlist.id, song)); onDismiss()
            }
        }
    }
}

@Composable
private fun RiffMenuGroupLabel(text: String) {
    RiffText(text, style = RiffText.subtitle, color = RiffColors.muted,
        modifier = Modifier.padding(start = RiffDesktop.rowInset, top = RiffDesktop.compactGap, bottom = RiffDesktop.microInset))
}

/** Draws a gallery-provided bitmap across the artwork's box, cropped like the real cover. */
private fun Modifier.drawImageArtwork(bitmap: androidx.compose.ui.graphics.ImageBitmap): Modifier =
    this.drawBehind { drawImage(bitmap, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())) }

private fun sideFadeStops(tone: Color): Array<Pair<Float, Color>> =
    Array(EDGE_FADE_STOPS) { index -> val x = index / (EDGE_FADE_STOPS - 1f)
        x to tone.copy(alpha = x * x * (3f - 2f * x)) }

/** The artwork rect at [progress]: the bar's on 0, the player's square on 1, interpolated between (M23). */
internal fun playerArtworkRect(from: Rect, to: Rect, progress: Float): Rect {
    val t = progress.coerceIn(0f, 1f)
    return Rect(from.left + (to.left - from.left) * t, from.top + (to.top - from.top) * t,
        from.right + (to.right - from.right) * t, from.bottom + (to.bottom - from.bottom) * t)
}

/**
 * Recovery R4.8: hosts the overlay for the shell. It keeps the overlay composed through its closing motion, provides the
 * bar's artwork rect and the morph progress, and lets the shell draw everything else above it (the gradient and the
 * caption buttons stay usable).
 */
@Composable
internal fun RiffPlayerHost(
    snapshot: HostSnapshot, position: State<Long>, dispatch: HostCommandSink, modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val motion = LocalMotionPolicy.current
    var present by remember { mutableStateOf(snapshot.playerOpen) }
    val progress = remember { Animatable(if (snapshot.playerOpen) 1f else 0f) }
    val barArtwork = remember { mutableStateOf<Rect?>(null) }
    LaunchedEffect(snapshot.playerOpen, motion.reduced) {
        if (snapshot.playerOpen) {
            present = true
            if (motion.reduced) progress.snapTo(1f) else progress.animateTo(1f, GlassMotion.player(open = true, motion))
        } else if (present) {
            if (motion.reduced) progress.snapTo(0f) else progress.animateTo(0f, GlassMotion.player(open = false, motion))
            present = false
        }
    }
    CompositionLocalProvider(LocalPlayerBarArtwork provides barArtwork,
        LocalPlayerCover provides if (present) progress.value else 0f) {
        content()
        if (present) {
            RiffFullPlayer(
                state = fullPlayerState(snapshot, null), position = position, progress = progress.value,
                onClose = { dispatch(DesktopCommand.CloseFocusedPlayer) }, dispatch = dispatch,
                onSeek = { dispatch(DesktopCommand.SeekTo(it)) },
                onTogglePlay = { dispatch(DesktopCommand.TogglePlayPause) },
                onNext = { dispatch(DesktopCommand.NextTrack) },
                onPrevious = { dispatch(DesktopCommand.PreviousTrack) },
                onToggleShuffle = { dispatch(DesktopCommand.ToggleShuffle) },
                onToggleRepeat = { dispatch(DesktopCommand.ToggleRepeat) },
                onVolume = { dispatch(DesktopCommand.SetVolume(it)) },
                onLike = {
                    val track = snapshot.currentTrack
                    val token = snapshot.accountToken
                    if (track.id.isNotBlank()) dispatch(
                        if (canLikeOnAccount(track, snapshot) && token != null)
                            DesktopCommand.AccountWrite(AccountWriteAction.Like(track, !snapshot.isCurrentTrackSaved, token))
                        else DesktopCommand.ToggleSavedTrack(track))
                },
                onLyrics = { dispatch(DesktopCommand.SetPlayerPanel(PlayerPanel.Lyrics)) },
                onQueue = { dispatch(DesktopCommand.SetPlayerPanel(PlayerPanel.Queue)) },
                onMiniPlayer = { dispatch(DesktopCommand.SetWindowMode(WindowMode.MiniCompact)) },
                modifier = modifier, panel = snapshot.playerPanel,
                onPanel = { dispatch(DesktopCommand.SetPlayerPanel(it)) })
        }
    }
}