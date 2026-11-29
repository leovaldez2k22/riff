@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import com.musicglass.desktop.sync.WifiSyncAction
import com.musicglass.desktop.sync.desktopRepeatFromSync
import com.musicglass.desktop.sync.toSyncSong
import com.musicglass.sync.RemoteCommand
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

internal fun playerStacks(width: Float, height: Float): Boolean = playerCoverWidth(width, height) == null

/**
 * Audit A3 (owner, 20 November): the split's cover width, in dp, or null when the player stacks. The cover is as tall
 * as the player and at most as wide, and always leaves [RiffImmersive.minPlayerWidth] for the controls.
 */
/**
 * Stacked, the square and the gap around it: on a short window the gaps tighten and the square gives way, so the
 * controls ([RiffImmersive.stackControlsMin]) always fit under it.
 */
internal fun stackedSquare(height: androidx.compose.ui.unit.Dp, controlsWidth: androidx.compose.ui.unit.Dp): Pair<androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp> {
    val gap = if (height - RiffImmersive.sidePad * 3 - RiffImmersive.stackArtwork >= RiffImmersive.stackControlsMin)
        RiffImmersive.sidePad else RiffSpace.screenEdge
    val square = minOf(controlsWidth, RiffImmersive.stackArtwork, height - RiffImmersive.sidePad - gap * 2 - RiffImmersive.stackControlsMin)
        .coerceAtLeast(RiffImmersive.stackArtworkMin)
    return square to gap
}

internal fun playerCoverWidth(width: Float, height: Float): Float? {
    if (width / height.coerceAtLeast(1f) < RiffImmersive.stackBelowAspect) return null
    val cover = minOf(height, width - RiffImmersive.minPlayerWidth.value)
    return cover.takeIf { it >= RiffImmersive.minSplitCover.value }
}

/** The player bar's artwork rect in window coordinates, written by the bar and read by the overlay's morph. */
internal val LocalPlayerBarArtwork = androidx.compose.runtime.compositionLocalOf { mutableStateOf<Rect?>(null) }

/** The morph's progress (0 = the bar, 1 = the full player); read inside graphicsLayer so animating never recomposes the shell. */
internal val LocalPlayerCover = androidx.compose.runtime.staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }

/** The player's own state, read once by the overlay so its column stays simple. */
internal data class FullPlayerState(
    val track: SongItem, val playing: Boolean, val buffering: Boolean, val volume: Float, val shuffle: Boolean,
    val repeatMode: RepeatMode, val sing: Boolean, val saved: Boolean, val accountLike: Boolean,
    val visualizerShown: Boolean, val sleepText: String?, val outputName: String, val lyricLine: String?,
    /** A gallery-only stand-in for the artwork (a photo-like gradient), so the glass has something to bend. */
    val artwork: androidx.compose.ui.graphics.ImageBitmap? = null,
    val replay: ReplayPeakState? = null,
    /** The song's measured shape (section rings, loudness grooves, tempo), once the worker has measured it. */
    val shape: com.musicglass.desktop.automix.SongShape? = null,
    /** The other song heard while Automix blends, shown as a second record. */
    val partner: BlendPartner? = null,
    /** The playing queue entry and its format line ("Opus · 48.0 kHz · 160 kbps · Stereo") once the engine knows it. */
    val entryId: String? = null,
    val formatLine: String? = null,
    val remoteName: String? = null,
    val projectedLyrics: Boolean = false,
    val showStatsForNerds: Boolean = true,
    val playerLyricLine: Boolean = true,
    val playerStats: Boolean = false,
)

internal fun fullPlayerState(snapshot: HostSnapshot, lyricLine: String?, includeProjected: Boolean = false): FullPlayerState = FullPlayerState(
    track = snapshot.currentTrack, playing = snapshot.playWhenReady, buffering = snapshot.isBuffering,
    volume = snapshot.volume, shuffle = snapshot.isShuffle, repeatMode = snapshot.repeatMode,
    sing = snapshot.singEnabled, saved = snapshot.isCurrentTrackSaved,
    accountLike = canLikeOnAccount(snapshot.currentTrack, snapshot), visualizerShown = snapshot.visualizerShown,
    sleepText = sleepRemainingLabel(snapshot.sleep), outputName = outputDeviceName(snapshot), lyricLine = lyricLine,
    replay = snapshot.replayTarget(), entryId = snapshot.currentEntryId,
    formatLine = snapshot.audioFormat?.takeIf { it.entryId == snapshot.currentEntryId }?.text,
    showStatsForNerds = snapshot.showStatsForNerds,
    playerLyricLine = snapshot.playerLyricLine,
    playerStats = snapshot.playerStats,
).let { local ->
    val projected = if (includeProjected) snapshot.projectedPhoneOutput()?.takeIf { snapshot.playerPanel == PlayerPanel.Lyrics } else null
    val output = projected ?: snapshot.remotePhoneOutput() ?: return@let local
    local.copy(track = output.track, playing = output.now.playing, buffering = false, volume = output.now.volume,
        shuffle = output.now.shuffle, repeatMode = desktopRepeatFromSync(output.now.repeat), sing = false,
        saved = false, accountLike = false, visualizerShown = false, outputName = output.name, remoteName = output.name,
        projectedLyrics = projected != null, lyricLine = null, replay = null, entryId = null, formatLine = null)
}

internal fun sleepRemainingLabel(sleep: SleepPlan, now: Long = System.currentTimeMillis()): String? = when (sleep.mode) {
    SleepMode.Off -> null
    SleepMode.Deadline -> "${((sleep.deadlineMs - now).coerceAtLeast(0) / 60000L)} min"
    SleepMode.Tracks -> "${counted(sleep.songsLeft, "song")}"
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
    partnerPosition: State<Long> = remember { mutableStateOf(0L) },
    overlayBackdrop: RiffBackdrop = rememberRiffBackdrop(),
    progressState: State<Float>? = null,
    warmup: Boolean = false,
) {
    if (state.track.id.isBlank()) return
    // Owner, 22 November 2026: the format line says what is playing, as on the phone. The engine knows it a moment
    // after a song opens, so the player asks until it has this entry's line.
    val known = state.formatLine != null
    LaunchedEffect(state.entryId, known, warmup) {
        if (warmup || known || state.entryId == null) return@LaunchedEffect
        repeat(AUDIO_FORMAT_TRIES) { dispatch(DesktopCommand.ReadAudioFormat); kotlinx.coroutines.delay(AUDIO_FORMAT_POLL_MS) }
    }
    val motion = LocalMotionPolicy.current
    val artwork = state.artwork ?: rememberTrackArtworkBitmap(state.track)
    val preparedBackdrop = rememberPreparedPlayerBackdrop(artwork)
    val blurredArtwork = preparedBackdrop?.blurred
    val edgeLight = preparedBackdrop?.edgeLightness ?: 0f
    val coverOpacity = rememberTrackArtworkOpacity(artwork)
    val targetTone = state.track.dominantColor.readableTone()
    val toneState = animateColorAsState(
        targetTone,
        GlassMotion.timed(GlassMotion.artworkMs, motion), label = "player tone",
    )
    val barArtwork = LocalPlayerBarArtwork.current.value
    val density = LocalDensity.current
    val focus = remember { FocusRequester() }
    val fallbackProgress = rememberUpdatedState(progress)
    val activeProgress = progressState ?: fallbackProgress
    // M23/M24: reduced motion is a plain cross-fade; otherwise read progress only in draw/graphicsLayer for 120fps.
    val carry: () -> Float = { if (motion.reduced) 1f else activeProgress.value.coerceIn(0f, 1f) }
    // Flips once when the open/close flight lands so heavy per-frame offscreen FBOs (Kyant backdrop recording,
    // turntable spin/bitmaps) stay bypassed while the artwork is flying. During invisible warmup, keep settled=true
    // so Skia compiles every settled shader and pools the full-size backdrop textures before Open #1.
    val settled by remember(warmup, motion.reduced, activeProgress) {
        derivedStateOf { warmup || motion.reduced || activeProgress.value >= 0.995f }
    }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var square by remember { mutableStateOf(Rect.Zero) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf(Rect.Zero) }
    var addingTo by remember { mutableStateOf(false) }
    LaunchedEffect(warmup) { if (!warmup) focus.requestFocus() }

    // Owner fix 4 + 24 Nov 2026: the player provides its own backdrop for the ENTIRE overlay — including popups,
    // menus, tool dialogs, and glass controls inside them — so nothing over Full Player ever bends the Home screen.
    CompositionLocalProvider(
        LocalPageTint provides targetTone,
        LocalRiffBackdrop provides overlayBackdrop,
        LocalPageBackdrop provides overlayBackdrop,
    ) {
        val rootModifier = if (warmup) {
            modifier.fillMaxSize()
        } else {
            modifier.fillMaxSize().blockInputBehind().onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) { onClose(); true } else false
            }.focusRequester(focus).focusable()
        }
        Box(rootModifier) {
            BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { rootOrigin = it.boundsInWindow().topLeft }) {
                val coverWidth = playerCoverWidth(maxWidth.value, maxHeight.value)?.let { androidx.compose.ui.unit.Dp(it) }
                val stacked = coverWidth == null
                val playerWidth = if (coverWidth == null) maxWidth else maxWidth - coverWidth
                val sidePad = (playerWidth * RiffImmersive.sidePadShare).coerceAtMost(RiffImmersive.sidePad)
                val controlsWidth = playerWidth - sidePad * 2
                val (stackSquare, stackGap) = stackedSquare(maxHeight, controlsWidth)
                val squareSize = if (coverWidth == null) stackSquare else coverWidth
                // Split, the cover fills its side top to bottom (cropped to fit); stacked, it is a square.
                val coverHeight = if (stacked) squareSize else maxHeight
                // Audit A11: the bar's rectangle is in window coordinates; it moves into the overlay's own before the
                // flight, so the start and the local destination share one space.
                val from = (barArtwork ?: square).translate(-rootOrigin)
                val squarePx = with(density) { squareSize.toPx() }
                val coverHeightPx = with(density) { coverHeight.toPx() }
                val targetTopLeft = if (stacked) Offset((with(density) { maxWidth.toPx() } - squarePx) / 2f,
                    with(density) { RiffImmersive.sidePad.toPx() }) else Offset.Zero
                val targetRect = Rect(targetTopLeft, Size(squarePx, coverHeightPx))
                val arcLiftPx = with(density) { 20.dp.toPx() }
                val flightCornerShape = remember { RoundedCornerShape(RiffPlayerBar.artworkCorner) }
                // Owner fix 4: the colour and the artwork are the player's own recorded backdrop, so the Pill glass above
                // bends the player rather than the dark page underneath it. Bypass Kyant layer recording during the
                // open/close flight so Skia never re-records a full-window offscreen texture on every animation frame.
                Box(if (settled) Modifier.matchParentSize().kyantBackdropSource(overlayBackdrop) else Modifier.matchParentSize()) {
                    val splitPx = squarePx.takeUnless { stacked }
                    Box(Modifier.matchParentSize().playerUnifiedBackdrop(toneState, blurredArtwork, coverOpacity, splitPx, edgeLight, carry))
                    // The square's final place, reported by an invisible spacer, for the morph's target and the fade.
                    Box(Modifier.offset { IntOffset(targetTopLeft.x.roundToInt(), targetTopLeft.y.roundToInt()) }
                        .size(squareSize, coverHeight).onGloballyPositioned { square = it.boundsInWindow() })
                    Box(Modifier.offset { IntOffset(targetTopLeft.x.roundToInt(), targetTopLeft.y.roundToInt()) }
                        .size(squareSize, coverHeight)
                        .graphicsLayer {
                            val t = carry()
                            if (!motion.reduced && from.width > 1f && from.height > 1f && targetRect.width > 1f && targetRect.height > 1f) {
                                val shown = playerArtworkRect(from, targetRect, t)
                                val arc = kotlin.math.sin(t * kotlin.math.PI).toFloat()
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                                translationX = shown.left - targetTopLeft.x
                                translationY = shown.top - targetTopLeft.y - arc * arcLiftPx
                                scaleX = (shown.width / targetRect.width).coerceAtLeast(0.01f)
                                scaleY = (shown.height / targetRect.height).coerceAtLeast(0.01f)
                                if (t < 0.995f) {
                                    shape = flightCornerShape
                                    clip = true
                                }
                            }
                        }
                        .semantics { contentDescription = "Player artwork" }
                        .then(if (stacked) Modifier else Modifier.playerArtworkEdgeFade {
                            if (warmup || motion.reduced) 1f else motionRamp(carry(), 0.60f, 1f)
                        })
                        .paintTrackArtwork(artwork, coverOpacity, targetTone))
                }
                // Record the player's foreground (turntable, controls, lyrics, queue) into overlayBackdrop.page
                // only when settled so glass popups opened over the full player refract both artwork and live UI.
                Box(if (settled) Modifier.matchParentSize().kyantPageSource(overlayBackdrop) else Modifier.matchParentSize()) {
                // The ⌄ close button, under the title-bar gradient. The glass is a child behind the glyph, so the face is
                // never inside the layer the lens bends.
                Box(Modifier.offset { IntOffset(with(density) { RiffSpace.screenEdge.toPx() }.roundToInt(),
                        with(density) { (RiffDesktop.captionRowHeight + RiffSpace.item).toPx() }.roundToInt()) }
                    .graphicsLayer {
                        if (!motion.reduced) alpha = motionRamp(carry(), 0.4f, 1f)
                    }
                    .size(RiffImmersive.closeSize).playerCornerButton()
                    .riffClickable(focusShape=CircleShape,role = Role.Button, label = "Close the player", onClick = onClose)
                    .semantics { contentDescription = "Close the player" }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.ArrowDown, tint = RiffColors.white,
                        modifier = Modifier.size(RiffDesktop.largeArtworkRadius))
                }
                // Owner, 21 November 2026: the bottom row is the phone's three cells, so the mini-player button sits in
                // the top-right corner, across from the close button.
                Box(Modifier.align(Alignment.TopEnd)
                    .padding(top = RiffDesktop.captionRowHeight + RiffSpace.item, end = RiffSpace.screenEdge)
                    .graphicsLayer {
                        if (!motion.reduced) alpha = motionRamp(carry(), 0.4f, 1f)
                    }
                    .size(RiffImmersive.closeSize).playerCornerButton()
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Mini-player", onClick = onMiniPlayer)
                    .semantics { contentDescription = "Mini-player" }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.Mini, tint = RiffColors.white, modifier = Modifier.size(RiffDesktop.largeArtworkRadius))
                }
                if (stacked) {
                    Column(Modifier.fillMaxSize().padding(top = squareSize + RiffImmersive.sidePad + stackGap, start = sidePad,
                        end = sidePad, bottom = stackGap),
                        verticalArrangement = Arrangement.Center) {
                        PlayerColumn(state, position, carry, motion, dispatch, onSeek, onTogglePlay, onNext,
                            onPrevious, onToggleShuffle, onToggleRepeat, onVolume, onLike, onLyrics, onQueue, onMiniPlayer,
                            { anchor -> menuAnchor = anchor; menuOpen = true }, onAddToPlaylist = { addingTo = true },
                            panel = panel, onPanel = onPanel, controlsWidth = controlsWidth, artwork = artwork, partnerPosition = partnerPosition, onClose = onClose, settled = settled)
                    }
                } else {
                    Row(Modifier.fillMaxSize()) {
                        Spacer(Modifier.width(squareSize))
                        Box(Modifier.weight(1f).fillMaxHeight().padding(horizontal = sidePad).padding(top = RiffDesktop.captionRowHeight),
                            contentAlignment = Alignment.CenterStart) {
                            CompositionLocalProvider(LocalPlayerCornerInset provides RiffImmersive.cornerClearance(sidePad)) {
                            PlayerColumn(state, position, carry, motion, dispatch, onSeek, onTogglePlay, onNext,
                                onPrevious, onToggleShuffle, onToggleRepeat, onVolume, onLike, onLyrics, onQueue, onMiniPlayer,
                                { anchor -> menuAnchor = anchor; menuOpen = true }, onAddToPlaylist = { addingTo = true },
                                panel = panel, onPanel = onPanel, controlsWidth = controlsWidth, artwork = artwork, partnerPosition = partnerPosition, onClose = onClose,
                                heightShare = RiffImmersive.controlsHeightShare, settled = settled)
                            }
                        }
                    }
                }
                }
            }
            if (!warmup) {
                PlayerSongMenuOverlay(
                    song = state.track,
                    menuOpen = menuOpen,
                    menuAnchor = menuAnchor,
                    onDismissMenu = { menuOpen = false },
                    dispatch = dispatch,
                    remoteName = state.remoteName,
                    sleepText = state.sleepText,
                    showStatsForNerds = state.showStatsForNerds,
                    placement = PopupPlacement.End,
                    clearPlayerBar = false,
                    onNavigateAway = onClose,
                    externalAddingTo = addingTo,
                    onDismissExternalAddingTo = { addingTo = false },
                )
            }
        }
    }
}

/**
 * Shared song-options popup and playback tool dialogs used identically by the Full Player, bottom PlayerBar,
 * and floating MiniPlayer (owner, 24 November 2026). Compact rows keep all actions visible without scrolling.
 */
@Composable
internal fun PlayerSongMenuOverlay(
    song: SongItem,
    menuOpen: Boolean,
    menuAnchor: Rect?,
    onDismissMenu: () -> Unit,
    dispatch: HostCommandSink,
    remoteName: String? = null,
    sleepText: String? = null,
    showStatsForNerds: Boolean = true,
    placement: PopupPlacement = PopupPlacement.End,
    clearPlayerBar: Boolean = true,
    onNavigateAway: () -> Unit = {},
    externalAddingTo: Boolean = false,
    onDismissExternalAddingTo: () -> Unit = {},
) {
    var sheet by remember { mutableStateOf<String?>(null) }
    var menuAddingTo by remember { mutableStateOf(false) }
    val copyLink = rememberSongLinkCopy(dispatch)
    val host = LocalDesktopHost.current
    val effectiveSleepText = sleepText ?: collectHostSlice<String?>(null) { sleepRemainingLabel(it.sleep) }
    val effectiveShowStats = collectHostSlice(showStatsForNerds) { it.showStatsForNerds }
    if (menuOpen) {
        val hostSnapshot = host?.snapshot
        val videoId = publicSongId(song)
        val downloadKey = com.musicglass.data.Scopes.GUEST to song.id
        val isDownloaded = hostSnapshot?.downloads?.any {
            it.job.state == com.musicglass.data.DownloadState.Complete &&
                it.job.scope == downloadKey.first && it.job.trackId == downloadKey.second
        } == true && hostSnapshot.pendingDownloadRemoval != downloadKey
        val connectedPhones = if (remoteName == null && song.toSyncSong() != null) {
            hostSnapshot?.wifiSync?.pairedPhones.orEmpty().filter { it.id in hostSnapshot?.wifiSync?.connectedPhoneIds.orEmpty() }
        } else emptyList()
        val pinCard = videoId?.let { id ->
            ProviderHomeCard(song.title, song.artist, song.artworkUrl, videoId = id, kind = CatalogKind.Song,
                artistId = song.artistId, albumId = song.albumId, album = song.album,
                durationMs = song.durationMs.takeIf { it > 0 })
        }
        val isPinned = pinCard != null && hostSnapshot?.speedDialPins.orEmpty().any { it.key() == pinCard.key() }
        val neverPlays = neverPlayActions(song, hostSnapshot?.neverPlayEntries.orEmpty(),
            hostSnapshot?.accountToken ?: host?.accounts?.token?.value, dispatch)
        RiffGlassPopup(expanded = true, onDismissRequest = onDismissMenu, anchor = menuAnchor,
            placement = placement, clearPlayerBar = clearPlayerBar, paneTitle = "Song options") {
            if (canDownloadSong(song)) {
                if (isDownloaded) {
                    RiffGlassMenuRow("Remove download", RiffIcons.Download, compact = true) {
                        onDismissMenu(); dispatch(DesktopCommand.RemoveDownload(downloadKey.first, downloadKey.second))
                    }
                    if (!song.isEpisode && !song.isLive && song.scope in setOf(com.musicglass.data.Scopes.LOCAL, com.musicglass.data.Scopes.GUEST)) {
                        RiffGlassMenuRow("Export as M4A", RiffIcons.Download, compact = true) {
                            onDismissMenu(); dispatch(DesktopCommand.M4aExport(M4aAction.Begin(song)))
                        }
                    }
                } else {
                    RiffGlassMenuRow("Download song", RiffIcons.Download, compact = true) {
                        onDismissMenu(); dispatch(DesktopCommand.DownloadTrack(song))
                    }
                }
            }
            connectedPhones.forEach { phone ->
                RiffGlassMenuRow("Continue on ${phone.name}", RiffIcons.Phone, compact = true) {
                    onDismissMenu(); dispatch(DesktopCommand.WifiSync(WifiSyncAction.HandOffToPhone(phone.id)))
                }
            }
            RiffMenuGroupLabel("Playback tools", compact = true)
            RiffGlassMenuRow(if (effectiveSleepText != null) "Sleep timer · $effectiveSleepText" else "Sleep timer",
                RiffIcons.Timer, compact = true) { onDismissMenu(); sheet = "sleep" }
            if (remoteName == null) {
                RiffGlassMenuRow("Playback speed", RiffIcons.Play, compact = true) { onDismissMenu(); sheet = "speed" }
                RiffGlassMenuRow("Sing", RiffIcons.Sing, compact = true) { onDismissMenu(); dispatch(DesktopCommand.OpenSing) }
                RiffGlassMenuRow("Equalizer", RiffIcons.GraphicEq, compact = true) { onDismissMenu(); sheet = "eq" }
            }
            RiffMenuGroupLabel("This song", compact = true)
            RiffGlassMenuRow("Add to playlist", RiffIcons.Add, compact = true) { onDismissMenu(); menuAddingTo = true }
            RiffGlassMenuRow("View artist", RiffIcons.Podcasts, enabled = song.artist.isNotBlank(), compact = true) {
                onDismissMenu(); onNavigateAway()
                dispatch(DesktopCommand.OpenArtistDetail(song.artistId ?: "artist:${song.artist}"))
            }
            RiffGlassMenuRow("View album", RiffIcons.Library, enabled = song.album.isNotBlank(), compact = true) {
                onDismissMenu(); onNavigateAway()
                dispatch(DesktopCommand.OpenAlbumDetail(song.albumId ?: "album:${song.album}:${song.artist}"))
            }
            RiffGlassMenuRow("About this song", RiffIcons.Open, compact = true) {
                onDismissMenu(); sheet = "about"
            }
            RiffGlassMenuRow("Share YouTube Music link", RiffIcons.Share,
                enabled = videoId != null, compact = true) {
                onDismissMenu()
                videoId?.let { id ->
                    songShareText(song.title, song.artist, id, false)?.let(copyLink)
                }
            }
            if (remoteName == null && effectiveShowStats) RiffGlassMenuRow("Stats for nerds", RiffIcons.Info, compact = true) {
                onDismissMenu(); sheet = "stats"; dispatch(DesktopCommand.RefreshDiagnostics)
            }
            if (pinCard != null) {
                RiffGlassMenuRow(if (isPinned) "Unpin from speed dial" else "Pin to speed dial",
                    if (isPinned) RiffIcons.StarFilled else RiffIcons.Star, compact = true) {
                    onDismissMenu(); dispatch(DesktopCommand.PinHomeCard(pinCard, !isPinned))
                }
            }
            neverPlays.forEach { action ->
                RiffGlassMenuRow(action.label, RiffIcons.RemoveCircle, compact = true) {
                    onDismissMenu(); action.run()
                }
            }
        }
    }
    if (menuAddingTo || externalAddingTo) {
        PlaylistChooser(song, onDismiss = { menuAddingTo = false; onDismissExternalAddingTo() }, dispatch = dispatch)
    }
    sheet?.let { which ->
        val title = when (which) {
            "sleep" -> "Sleep timer"
            "speed" -> "Playback speed"
            "eq" -> "Equalizer"
            "about" -> "About this song"
            "stats" -> "Stats for nerds"
            else -> "Player"
        }
        val dialogWidth = when (which) {
            "sleep", "speed" -> RiffToolDialog.compactWidth
            "eq" -> RiffToolDialog.equalizerWidth
            else -> RiffToolDialog.wideWidth
        }
        RiffGlassPopup(expanded = true, onDismissRequest = { sheet = null }, anchor = null, veil = true,
            width = dialogWidth, paneTitle = title) {
            when (which) {
                "sleep" -> Box(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.item)) {
                    SleepTimerTools(remote = remoteName != null)
                }
                "speed" -> Box(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.item)) {
                    PlaybackSpeedControls()
                }
                "eq" -> Box(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.item)) {
                    CanonicalEqualizerPanel()
                }
                "about" -> Box(Modifier.fillMaxWidth().height(RiffDesktop.dialogMaximumHeight).padding(RiffSpace.block)) {
                    SongBackgroundPanel(song)
                }
                "stats" -> {
                    val current = collectHostSlice<Pair<kotlinx.serialization.json.JsonObject, String?>?>(null) { it.diagnostics to it.diagnosticsStatus }
                    if (current != null) Box(Modifier.fillMaxWidth().height(RiffDesktop.dialogMaximumHeight)) {
                        DiagnosticsStage(current.first, current.second, dispatch)
                    }
                }
            }
        }
    }
}

/** The right column's six groups, rising in order while the player opens (M23), driven purely in graphicsLayer for 120fps. */
@Composable
private fun PlayerColumn(
    state: FullPlayerState, position: State<Long>, carry: () -> Float, motion: MotionPolicy,
    dispatch: HostCommandSink, onSeek: (Long) -> Unit, onTogglePlay: () -> Unit, onNext: () -> Unit,
    onPrevious: () -> Unit, onToggleShuffle: () -> Unit, onToggleRepeat: () -> Unit, onVolume: (Float) -> Unit,
    onLike: () -> Unit, onLyrics: () -> Unit, onQueue: () -> Unit, onMiniPlayer: () -> Unit,
    onMore: (Rect) -> Unit, onAddToPlaylist: () -> Unit, panel: PlayerPanel, onPanel: (PlayerPanel) -> Unit,
    controlsWidth: Dp, artwork: androidx.compose.ui.graphics.ImageBitmap? = null,
    partnerPosition: State<Long> = remember { mutableStateOf(0L) }, onClose: () -> Unit = {}, heightShare: Float = 1f,
    settled: Boolean = true,
) {
    val rise = with(LocalDensity.current) { RiffImmersive.riseDistance.toPx() * 1.15f }
    // Owner, 21 November 2026: the controls are the phone's column, laid out at its 328 dp and scaled as one block
    // (phoneScaled), so text, gaps and icons keep the phone's proportions and the block fits the bottom of the column.
    val scale = (RiffImmersive.phoneColumn / RiffImmersive.controlReferenceWidth)
        .coerceIn(RiffImmersive.minControlScale, RiffImmersive.maxControlScale)
    val target = RiffImmersive.circle * scale
    val accessory = RiffImmersive.accessoryGlyph * scale
    // Owner, 21 November 2026: the seek bar, times, transport, volume and bottom row are the phone's, scaled together by
    // how much wider this column is than the phone's 328 dp one, so they keep the phone's proportions at every size.
    val transportZoom = 1f
    // Collapse all 6 control groups into a single rising graphicsLayer on their parent Column (instead of 6 separate
    // per-frame offscreen FBOs) so the Full Player open morph stays silky smooth at 60-120fps.
    @Composable fun group(@Suppress("UNUSED_PARAMETER") index: Int, content: @Composable () -> Unit) { content() }
    // Owner, 19 November: the record spins in the empty space above the controls, and goes away with them when the
    // queue or lyrics take the column.
    @Composable fun controlsGroups() { Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().graphicsLayer {
            if (motion.reduced) {
                alpha = 1f; translationY = 0f
            } else {
                val shown = motionRamp(carry(), RiffTurntable.riseStart, 1f)
                alpha = shown
                translationY = (1f - shown) * rise * 0.6f
            }
        }) {
            val partner = state.partner?.let { it.copy(artwork = it.artwork ?: rememberTrackArtworkBitmap(it.song)) }
            TurntableStage(state.track, artwork, state.shape, state.playing, state.saved || state.accountLike, position,
                partner, partnerPosition, onSeek, onTogglePlay, onNext, onPrevious, onLike, Modifier.fillMaxSize(),
                animating = !settled)
        }
        Column(Modifier.phoneScaled(heightShare).fillMaxWidth().padding(vertical = RiffSpace.block).graphicsLayer {
            if (motion.reduced) {
                alpha = 1f; translationY = 0f
            } else {
                val shown = motionRamp(carry(), 0.22f, 0.92f)
                alpha = shown
                translationY = (1f - shown) * rise
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(RiffImmersive.groupGap * scale)) {
        group(0) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffDesktop.compactGap)) {
                val remoteName = state.remoteName
                val header = when {
                    remoteName != null -> "Playing on $remoteName"
                    state.playerStats -> state.formatLine ?: if (state.track.sourcePath != null) "Local file" else "YouTube Music"
                    else -> null
                }
                if (header != null) {
                    RiffText(header, style = RiffText.subtitle, maxLines = 1,
                        color = if (remoteName != null) LocalAccent.current else RiffColors.white.copy(alpha = RiffImmersive.secondaryAlpha),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = if (remoteName == null) "Audio format" else header })
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        // Owner, 27 November 2026: a two-line title pushed the controls down, so the play button moved
                        // from song to song. One line, scrolling when it does not fit, as the phone's player title.
                        val still = LocalMotionPolicy.current.reduced || !settled
                        RiffText(state.track.title, style = RiffText.headline.copy(fontSize = RiffImmersive.titleSize),
                            color = RiffColors.white, maxLines = 1,
                            overflow = if (still) androidx.compose.ui.text.style.TextOverflow.Ellipsis else androidx.compose.ui.text.style.TextOverflow.Clip,
                            modifier = Modifier.then(if (still) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE,
                                initialDelayMillis = 1200, repeatDelayMillis = 1200))
                                .semantics { contentDescription = "Player title" })
                        RiffText(state.track.artist, style = RiffText.body.copy(fontSize = RiffImmersive.artistSize),
                            color = RiffColors.white.copy(alpha = RiffImmersive.artistAlpha), maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.riffClickable(role = Role.Button, label = "View artist", hover = HoverKind.None) {
                                // Owner, 21 November 2026: the player gets out of the way, so the artist's page is in front.
                                onClose()
                                dispatch(DesktopCommand.OpenArtistDetail(state.track.artistId ?: "artist:${state.track.artist}"))
                            }.semantics { contentDescription = "Player artist" })
                    }
                     PlayerFlatIcon("Like", if (state.saved || state.accountLike) LocalAccent.current else RiffColors.white, target,
                        onClick = onLike) { tint ->
                        // Owner, 16 November: like is a heart everywhere on the desktop.
                        RiffLikeIcon(state.saved || state.accountLike, tint, Modifier.size(accessory))
                    }
                    var anchor by remember { mutableStateOf(Rect.Zero) }
                     PlayerFlatIcon("More song options", RiffColors.white, target, onClick = { onMore(anchor) },
                        modifier = Modifier.onGloballyPositioned { anchor = it.boundsInWindow() }) { tint ->
                         RiffIcon(RiffIcons.More, tint = tint, modifier = Modifier.size(accessory))
                    }
                }
                if (state.playerLyricLine) {
                    Row(Modifier.fillMaxWidth().riffClickable(role = Role.Button, label = "Lyrics", hover = HoverKind.None,
                        onClick = onLyrics), verticalAlignment = Alignment.CenterVertically) {
                        // Owner, 20 November (bug 8): the phone's rules; with no lyrics the row keeps its height and stays empty.
                        val (row, lyricOffset) = currentLyricRow(state.track.id, position)
                        val swept = (row as? PlayerLyricRow.Line)?.takeIf { !it.past && it.parts.isNotEmpty() }
                        val entryId = collectHostSlice<String?>(null) { it.currentEntryId }
                        val sweepClock = rememberPlayerLyricClock(entryId, state.playing, swept != null, position, state.track.durationMs, lyricOffset)
                        Box(Modifier.weight(1f).heightIn(min = RiffImmersive.lyricRowHeight), contentAlignment = Alignment.CenterStart) {
                            when {
                                swept != null -> SweptPlayerLyric(swept.text, swept.parts, RiffText.body.copy(fontSize = RiffImmersive.lyricSize),
                                    sweepClock, Modifier.semantics { contentDescription = "Current lyric" })
                                row is PlayerLyricRow.Line -> RiffText(row.text,
                                    style = RiffText.body.copy(fontSize = RiffImmersive.lyricSize),
                                    color = RiffColors.white.copy(alpha = if (row.past) RiffImmersive.lyricPastAlpha else RiffImmersive.lyricAlpha),
                                    maxLines = 1, modifier = Modifier.semantics { contentDescription = "Current lyric" })
                                row is PlayerLyricRow.Gap -> androidx.compose.foundation.Canvas(Modifier
                                    .width(RiffImmersive.lyricDot * (LYRIC_GAP_DOTS * 2 - 1)).height(RiffImmersive.lyricDot)
                                    .semantics { contentDescription = "Instrumental" }) {
                                    val radius = size.height / 2f
                                    repeat(LYRIC_GAP_DOTS) { dot ->
                                        drawCircle(Color.White.copy(alpha = RiffImmersive.lyricDotDim + RiffImmersive.lyricDotLit * lyricGapDotFill(row.progress, dot)), radius,
                                            Offset(radius + dot * radius * 4, size.height / 2f))
                                    }
                                }
                                else -> Unit
                            }
                        }
                        if (row != null) RiffText("›", style = RiffText.body, color = RiffColors.white.copy(alpha = RiffImmersive.artistAlpha))
                    }
                }
            }
        }
        if (state.visualizerShown) group(2) {
            CompositionLocalProvider(LocalLyricsVisible provides true) {
                Box(Modifier.height(RiffImmersive.visualizerHeight)) { VisualizerStrip(true) }
            }
        }
        val lyricHost = LocalDesktopHost.current
        group(3) {
            Column(Modifier.fillMaxWidth()) {
                // Owner, 21 November 2026: the phone's seek bar (thin, no thumb at rest, white on 26 %), scaled with the row.
                PlayerTimeline(position, state.track.durationMs, onSeek, probeName = "player-time", showTimes = false,
                    peakMs = state.replay?.positionMs,
                    onReplayJump = state.replay?.let { peak -> { dispatch(DesktopCommand.JumpToReplayPeak(peak)) } },
                    seekLyric = { ms -> val s = lyricHost?.state?.value
                        seekLyricLine((s?.lyricsState as? LyricsLoadState.Loaded)?.takeIf { s.lyricsTrackId == state.track.id }, ms) },
                    barIdle = RiffImmersive.seekIdle * transportZoom, barHeld = RiffImmersive.seekHeld * transportZoom,
                    playedAlpha = RiffImmersive.playedAlpha, restAlpha = RiffImmersive.restAlpha, zoom = transportZoom)
                PlayerTimes(position, state.track.durationMs, transportZoom, state.track.isLive)
            }
        }
        group(4) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically) {
                val toggle = Modifier.size(RiffImmersive.toggleSlot * transportZoom)
                val toggleGlyph = RiffImmersive.toggleGlyph * transportZoom
                val skip = Modifier.size(RiffImmersive.skipSlot * transportZoom)
                val skipGlyph = RiffImmersive.skipGlyph * transportZoom
                val playGlyph = RiffImmersive.phonePlayGlyph * transportZoom
                PlayerIconToggle(RiffIcons.Shuffle, if (state.shuffle) "Shuffle on" else "Shuffle", state.shuffle,
                    toggle, toggleGlyph, onToggleShuffle, dot = RiffImmersive.activeDot * transportZoom)
                PlayerIconToggle(RiffIcons.Previous, "Previous", false, skip, skipGlyph, onPrevious)
                Box(Modifier.size(RiffImmersive.playSlot * transportZoom)
                    .riffClickable(role = Role.Button, label = if (state.playing) "Pause" else "Play",
                        hover = HoverKind.None, onClick = onTogglePlay)
                    .semantics { contentDescription = if (state.playing) "Pause" else "Play" },
                    contentAlignment = Alignment.Center) {
                    RiffIcon(if (state.playing) RiffIcons.Pause else RiffIcons.Play, tint = RiffColors.white,
                        modifier = Modifier.size(playGlyph))
                }
                PlayerIconToggle(RiffIcons.Next, "Next", false, skip, skipGlyph, onNext)
                PlayerIconToggle(if (state.repeatMode == RepeatMode.One) RiffIcons.RepeatOne else RiffIcons.Repeat,
                    if (state.repeatMode == RepeatMode.Off) "Repeat" else "Repeat on", state.repeatMode != RepeatMode.Off,
                    toggle, toggleGlyph, onToggleRepeat, dot = RiffImmersive.activeDot * transportZoom)
            }
        }
        if (state.volume >= 0f) group(5) { PlayerVolumeRow(state.volume, transportZoom, onVolume) }
        group(6) {
            // The phone's "This phone" is the PC here: the sound output on the left; lyrics, queue and the mini-player on
            // the right. The desktop has no Cast.
            // Owner, 21 November 2026: the phone's row of three equal cells. The mini-player moved to the top corner.
            val cell = RiffImmersive.bottomRow * transportZoom
            val icon = RiffImmersive.bottomIcon * transportZoom
            Row(Modifier.fillMaxWidth().height(cell), verticalAlignment = Alignment.CenterVertically) {
                var outputs by remember { mutableStateOf(false) }
                var outputAnchor by remember { mutableStateOf(Rect.Zero) }
                Box(Modifier.weight(1f).fillMaxHeight().riffClickable(role = Role.Button, label = "Lyrics", hover = HoverKind.Icon,
                    onClick = onLyrics).semantics { contentDescription = "Lyrics" }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.SpeakerNotes, tint = RiffColors.white, modifier = Modifier.size(icon))
                }
                Column(Modifier.weight(1f).fillMaxHeight()
                    .onGloballyPositioned { outputAnchor = it.boundsInWindow() }
                    .riffClickable(role = Role.Button, label = state.outputName, hover = HoverKind.Icon,
                        onClick = { dispatch(DesktopCommand.RefreshOutputDevices); outputs = true })
                    .semantics { contentDescription = state.outputName },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    val remote = state.remoteName != null
                    RiffIcon(if (remote) RiffIcons.Phone else RiffIcons.Computer, tint = if (remote) LocalAccent.current else RiffColors.white,
                        modifier = Modifier.size(icon))
                    RiffText(state.outputName, style = RiffText.subtitle.copy(fontSize = RiffImmersive.deviceName * transportZoom),
                        color = if (remote) LocalAccent.current else RiffColors.white.copy(alpha = RiffImmersive.timeAlpha),
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = RiffDesktop.microInset))
                }
                if (outputs) OutputChooser(outputAnchor, dispatch) { outputs = false }
                val remotePair = if (state.remoteName != null) {
                    collectHostSlice<Pair<String?, com.musicglass.sync.QueueSnapshot?>>(null to null) { s ->
                        val peerId = s.remoteTargetPeerId
                        peerId to peerId?.let { s.wifiSync.queueForPhone(it) }
                    }
                } else null to null
                val remotePeerId = remotePair.first
                val remoteQueue = remotePair.second
                LaunchedEffect(remotePeerId) {
                    if (remotePeerId != null) {
                        dispatch(DesktopCommand.WifiSync(WifiSyncAction.WatchPhoneQueue(remotePeerId, true)))
                    }
                }
                val queueEnabled = state.remoteName == null || remoteQueue != null
                val queueLabel = if (queueEnabled) "Queue" else "Queue control is off"
                Box(Modifier.weight(1f).fillMaxHeight().riffClickable(role = Role.Button, label = queueLabel, hover = HoverKind.Icon,
                    enabled = queueEnabled, onClick = onQueue).semantics { contentDescription = queueLabel }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.ListBulleted, tint = if (queueEnabled) RiffColors.white else RiffColors.muted, modifier = Modifier.size(icon))
                }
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
                    PlayerPanel.Lyrics -> Column(Modifier.fillMaxSize()) {
                        // Owner, 20 November (bug 10): no bar under the lyrics; the way back sits at the top, as the queue's.
                        Row(Modifier.fillMaxWidth().heightIn(min = RiffImmersive.panelHeader).padding(end = LocalPlayerCornerInset.current),
                            verticalAlignment = Alignment.CenterVertically) {
                            // Lyrics markup (owner, 21 November 2026): the song and its artist head the lyrics.
                            Column(Modifier.weight(1f)) {
                                RiffText(state.track.title, style = RiffText.headline.copy(fontSize = RiffImmersive.titleSize),
                                    color = RiffColors.white, maxLines = 1)
                                RiffText(state.track.artist, style = RiffText.subtitle, color = RiffColors.white.copy(alpha = RiffImmersive.artistAlpha), maxLines = 1)
                            }
                            RiffIconButton(RiffIcons.Close, "Back to the controls") { onPanel(PlayerPanel.Controls) }
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            LyricsView(state.track, position, onSeek, surface = LyricsSurface.Player, remote = state.remoteName != null)
                        }
                        if (state.remoteName != null && !state.projectedLyrics) {
                            PlayerTimeline(position, state.track.durationMs, onSeek, showTimes = true)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                RiffIconButton(RiffIcons.Previous, "Previous", onClick = onPrevious)
                                RiffIconButton(if (state.playing) RiffIcons.Pause else RiffIcons.Play,
                                    if (state.playing) "Pause" else "Play", onClick = onTogglePlay)
                                RiffIconButton(RiffIcons.Next, "Next", onClick = onNext)
                            }
                        }
                    }
                    PlayerPanel.DjOrder -> PlayerDjPanel(dispatch, onPanel, Modifier.fillMaxSize())
                    else -> controlsGroups()
                }
            }
        }
        // Owner, 20 November (bug 10): the queue and lyrics pages have no bar at the bottom.
    }
}

/**
 * Option A "Device Bridge" sheet + Windows sound outputs (owner, 24 November 2026):
 * 1) Sliding device switcher (This PC <-> paired phone) for remote control
 * 2) Tactile "Slide to move / pull music" transfer slider for explicit handoff
 * 3) Project lyrics shortcut + local Windows audio output endpoints
 */
private data class OutputChooserSlice(
    val wifiSync: com.musicglass.desktop.sync.WifiSyncUiState,
    val remoteTargetPeerId: String?,
    val currentTrack: SongItem,
    val isPlaying: Boolean,
    val playWhenReady: Boolean,
    val outputDevices: OutputDeviceState,
    val outputDeviceId: String?,
)

@Composable
internal fun OutputChooser(anchor: Rect, dispatch: HostCommandSink, onDismiss: () -> Unit) {
    val snapshot = collectHostSlice<OutputChooserSlice?>(null) {
        OutputChooserSlice(it.wifiSync, it.remoteTargetPeerId, it.currentTrack, it.isPlaying, it.playWhenReady, it.outputDevices, it.outputDeviceId)
    }
    // Live audit (21 November 2026): at the 290 dp menu width "This PC (Windows default)" and device names such as
    // "Headphones (Google …)" were cut mid-word.
    RiffGlassPopup(expanded = true, onDismissRequest = onDismiss, anchor = anchor, placement = PopupPlacement.End,
        width = RiffDesktop.outputMenuWidth, paneTitle = "Devices and sound output") {
        val wifi = snapshot?.wifiSync
        val phones = wifi?.pairedPhones.orEmpty().filter { it.id in wifi?.connectedPhoneIds.orEmpty() }
        if (phones.isNotEmpty()) {
            val remoteIndex = snapshot?.remoteTargetPeerId?.let { id -> phones.indexOfFirst { it.id == id } } ?: -1
            var selectedTab by remember(phones.map { it.id }, remoteIndex) {
                mutableIntStateOf(if (remoteIndex >= 0) remoteIndex + 1 else 0)
            }
            val focusedPhone = if (selectedTab > 0) phones.getOrNull(selectedTab - 1) ?: phones.first() else phones.first()
            val focusedNow = wifi?.nowPlayingFor(focusedPhone.id)
            val pcSong = snapshot?.currentTrack?.takeIf { it.id.isNotBlank() }
            val pcCanMove = pcSong?.toSyncSong() != null
            val labels = remember(phones) { listOf("This PC") + phones.map { it.name } }
            RiffMenuGroupLabel("Device bridge", compact = true)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = RiffCompactMenu.edge, vertical = RiffSpace.tight),
                verticalArrangement = Arrangement.spacedBy(RiffSpace.tight),
            ) {
                RiffSegmented(
                    labels = labels,
                    selected = selectedTab.coerceIn(labels.indices),
                    onSelect = { idx ->
                        selectedTab = idx
                        if (idx == 0) {
                            dispatch(DesktopCommand.SetRemoteTarget(null))
                        } else {
                            val chosen = phones.getOrNull(idx - 1) ?: return@RiffSegmented
                            if (wifi?.nowPlayingFor(chosen.id)?.phoneTrack() != null) {
                                dispatch(DesktopCommand.SetRemoteTarget(chosen.id))
                            }
                        }
                    },
                    tag = "device-bridge-switcher",
                )
                val statusLine = if (selectedTab == 0) {
                    when {
                        pcSong == null -> "This PC \u00b7 Idle"
                        snapshot?.isPlaying == true || snapshot?.playWhenReady == true ->
                            "Playing \u00b7 ${pcSong.title}" + if (pcSong.artist.isNotBlank()) " \u2014 ${pcSong.artist}" else ""
                        else -> "Paused \u00b7 ${pcSong.title}"
                    }
                } else {
                    when {
                        focusedNow == null -> "${focusedPhone.name} \u00b7 Linked"
                        focusedNow.playing ->
                            "Playing \u00b7 ${focusedNow.title}" + if (focusedNow.artist.isNotBlank()) " \u2014 ${focusedNow.artist}" else ""
                        else -> "Paused \u00b7 ${focusedNow.title}"
                    }
                }
                RiffText(statusLine, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
                if (selectedTab == 0 && pcCanMove) {
                    SlideToMoveBar(
                        label = "Slide to move to ${focusedPhone.name}",
                        pull = false,
                        onTrigger = {
                            onDismiss()
                            dispatch(DesktopCommand.WifiSync(WifiSyncAction.HandOffToPhone(focusedPhone.id)))
                        },
                    )
                } else if (selectedTab > 0 && focusedNow != null) {
                    SlideToMoveBar(
                        label = "Slide to pull to This PC",
                        pull = true,
                        onTrigger = {
                            onDismiss()
                            dispatch(DesktopCommand.WifiSync(WifiSyncAction.SendRemote(focusedPhone.id, RemoteCommand.RequestHandoff)))
                        },
                    )
                } else if (pcCanMove) {
                    SlideToMoveBar(
                        label = "Slide to move to ${focusedPhone.name}",
                        pull = false,
                        onTrigger = {
                            onDismiss()
                            dispatch(DesktopCommand.WifiSync(WifiSyncAction.HandOffToPhone(focusedPhone.id)))
                        },
                    )
                }
            }
            if (pcCanMove && snapshot?.remoteTargetPeerId == null) {
                RiffGlassMenuRow("Project lyrics", RiffIcons.Lyrics, detail = focusedPhone.name, compact = true) {
                    onDismiss()
                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.ProjectLyricsToPhone(focusedPhone.id)))
                }
            }
            RiffGlassMenuDivider()
        }
        RiffMenuGroupLabel("Windows sound output", compact = true)
        RiffGlassMenuRow("This PC (Windows default)", RiffIcons.Computer,
            compact = true) {
            onDismiss()
            dispatch(DesktopCommand.SetRemoteTarget(null))
            dispatch(DesktopCommand.SetOutputDevice(null))
        }
        snapshot?.outputDevices?.endpoints.orEmpty().forEach { endpoint ->
            RiffGlassMenuRow(endpoint.name, if (endpoint.id == snapshot?.outputDeviceId && snapshot.remoteTargetPeerId == null) RiffIcons.Check else null,
                reserveIcon = true, compact = true) {
                onDismiss()
                dispatch(DesktopCommand.SetRemoteTarget(null))
                dispatch(DesktopCommand.SetOutputDevice(endpoint.id))
            }
        }
    }
}

/** Tactile horizontal glass transfer slider: drag past the threshold to hand off music to/from the paired device. */
@Composable
private fun SlideToMoveBar(
    label: String,
    pull: Boolean,
    onTrigger: () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val motion = LocalMotionPolicy.current
    val fraction = remember { Animatable(0f) }
    var dragging by remember { mutableStateOf(false) }
    val latestTrigger by rememberUpdatedState(onTrigger)
    val trackShape = RoundedCornerShape(RiffRadius.pill)
    val thumbShape = RoundedCornerShape(RiffRadius.pill)
    val accent = LocalAccent.current
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(RiffBridgeTokens.trackHeight)
            .clip(trackShape)
            .riffGlass(RiffGlassRole.Field, trackShape)
            .semantics {
                this.contentDescription = label
                this.role = Role.Button
                this.onClick(label = label) { latestTrigger(); true }
            }
            .pointerInput(label) {
                val thumbPx = with(density) { (RiffBridgeTokens.thumbWidth + RiffBridgeTokens.thumbInset * 2).toPx() }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val travel = (size.width - thumbPx).coerceAtLeast(1f)
                    down.consume()
                    dragging = true
                    var f = ((down.position.x - thumbPx / 2f) / travel).coerceIn(0f, 1f)
                    scope.launch { fraction.snapTo(f) }
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        f = ((change.position.x - thumbPx / 2f) / travel).coerceIn(0f, 1f)
                        scope.launch { fraction.snapTo(f) }
                        change.consume()
                    }
                    dragging = false
                    if (f >= RiffBridgeTokens.TRIGGER_FRACTION) {
                        latestTrigger()
                    } else {
                        scope.launch {
                            if (motion.reduced) fraction.snapTo(0f)
                            else fraction.animateTo(0f, GlassMotion.settle(motion))
                        }
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val progress = fraction.value.coerceIn(0f, 1f)
        val travelDp = (maxWidth - RiffBridgeTokens.thumbWidth - RiffBridgeTokens.thumbInset * 2).coerceAtLeast(RiffDesktop.zero)
        val ready = progress >= RiffBridgeTokens.TRIGGER_FRACTION
        // Growing accent wash behind the sliding thumb
        Box(
            Modifier.fillMaxHeight()
                .width(RiffBridgeTokens.thumbWidth + RiffBridgeTokens.thumbInset * 2 + travelDp * progress)
                .clip(trackShape)
                .background(accent.copy(alpha = if (ready) RiffBridgeTokens.READY_ALPHA else RiffBridgeTokens.FILL_ALPHA)),
        )
        // Centered instruction label, fading softly as the thumb approaches it
        Box(Modifier.fillMaxSize().padding(start = RiffBridgeTokens.thumbWidth + RiffBridgeTokens.thumbInset * 2, end = RiffSpace.item),
            contentAlignment = Alignment.Center) {
            RiffText(
                label,
                style = RiffText.subtitle,
                color = RiffColors.white.copy(alpha = (RiffOpacity.opaque - progress).coerceIn(RiffOpacity.disabledIcon, RiffOpacity.opaque)),
                maxLines = 1,
            )
        }
        // Sliding liquid-glass thumb
        Box(
            Modifier.offset(x = RiffBridgeTokens.thumbInset + travelDp * progress)
                .size(RiffBridgeTokens.thumbWidth, RiffBridgeTokens.thumbHeight)
                .clip(thumbShape)
                .riffGlass(RiffGlassRole.Control, thumbShape, tint = if (ready || dragging) accent else null),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(
                if (pull) RiffIcons.Computer else RiffIcons.ChevronRight,
                tint = if (ready || dragging) RiffColors.ink else RiffColors.white,
                modifier = Modifier.size(RiffBridgeTokens.thumbIcon),
            )
        }
    }
}

@Composable
private fun currentLyricRow(trackId: String, position: State<Long>): Pair<PlayerLyricRow?, Long> {
    val host = LocalDesktopHost.current ?: return null to 0L
    val loaded by host.collectSlice(trackId) { state ->
        (state.lyricsState as? LyricsLoadState.Loaded)?.takeIf { state.lyricsTrackId == trackId }
    }
    val prepared = remember(loaded?.document) { PlayerLyrics.of(loaded?.document) } ?: return null to 0L
    // Only a change of row recomposes what shows it.
    val row by remember(prepared, loaded?.offsetMs) { derivedStateOf { prepared.rowAt(position.value + (loaded?.offsetMs ?: 0L)) } }
    return row to (loaded?.offsetMs ?: 0L)
}

/**
 * Owner, 21 November 2026: lays the controls out at the phone's column width and scales the whole block, as a picture
 * would scale, to fit: no wider than the column, about [heightShare] of its height and its full width, between the phone zoom limits (the
 * width always wins). The block is centred across the column.
 */
internal fun Modifier.phoneScaled(heightShare: Float): Modifier = layout { measurable, constraints ->
    val base = RiffImmersive.phoneColumn.roundToPx()
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else base
    val rawZoom = phoneZoom(width.toFloat(), if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() else Float.POSITIVE_INFINITY,
        base.toFloat(), measurable.maxIntrinsicHeight(base).toFloat(), heightShare)
    // Snap near-1.0 zoom to exact 1.0 so Full Player text isn't blurred by fractional graphicsLayer bitmap resampling.
    val zoom = if (kotlin.math.abs(rawZoom - 1f) < 0.05f) 1f else rawZoom
    // Owner, 21 November 2026: the block is stretched across the whole column; it is laid out that much wider than the
    // phone's column so, once scaled, it spans the column edge to edge.
    val wide = (width / zoom).roundToInt().coerceAtLeast(base)
    val natural = measurable.measure(androidx.compose.ui.unit.Constraints(minWidth = wide, maxWidth = wide))
    val height = (natural.height * zoom).roundToInt().coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(width, height) {
        if (zoom == 1f) {
            natural.place(((width - natural.width) / 2f).roundToInt(), 0)
        } else {
            natural.placeWithLayer(((width - natural.width * zoom) / 2f).roundToInt(), 0) {
                scaleX = zoom; scaleY = zoom; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
            }
        }
    }
}

/** The block's scale for a column [width] by [height] when it is [base] wide and [natural] tall at the phone's size. */
internal fun phoneZoom(width: Float, height: Float, base: Float, natural: Float, heightShare: Float): Float {
    val byHeight = height * heightShare / natural.coerceAtLeast(1f)
    return byHeight.coerceIn(RiffImmersive.minPhoneZoom, RiffImmersive.maxPhoneZoom).coerceAtMost(width / base.coerceAtLeast(1f))
}

/** Owner, 21 November 2026: elapsed on the left, the quality in the middle and the time left on the right, as on the phone. */
@Composable
private fun PlayerTimes(position: State<Long>, durationMs: Long, zoom: Float, live: Boolean = false) {
    recompositionProbe("player-times")
    // Lag audit Fix 6: quantise displayed time to whole seconds (1 Hz instead of 10 Hz).
    val ms by remember(position) { derivedStateOf { position.value / 1000L * 1000L } }
    val tone = RiffColors.white.copy(alpha = RiffImmersive.timeAlpha)
    val style = RiffText.subtitle.copy(fontSize = RiffImmersive.timeSize * zoom,
        fontFeatureSettings = "tnum")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        // Night 27 November 2026: a live station has no length, so LIVE replaces "0:00" and "-0:00".
        RiffText(if (live) LIVE_TIME_LABEL else formatDuration(ms.coerceIn(0L, durationMs.coerceAtLeast(0L))), style = style, color = tone, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically) {
            RiffIcon(RiffIcons.Headphones, tint = tone, modifier = Modifier.size(RiffImmersive.qualityIcon * zoom))
            Spacer(Modifier.width(RiffDesktop.microInset))
            RiffText("High quality", style = style.copy(fontSize = RiffImmersive.qualitySize * zoom), color = tone, maxLines = 1)
        }
        RiffText(if (live) "" else "\u2212" + formatDuration((durationMs - ms).coerceAtLeast(0L)), style = style, color = tone, maxLines = 1)
    }
}

/**
 * Owner, 21 November 2026: the phone's volume row. The quiet and loud speakers at the ends, and between them the same
 * thin bar as the seek bar: no thumb at rest, thicker and a glass thumb while held, following the pointer at once.
 */
@Composable
private fun PlayerVolumeRow(value: Float, zoom: Float, onChange: (Float) -> Unit) {
    val tone = RiffColors.white.copy(alpha = RiffImmersive.volumeIconAlpha)
    Row(Modifier.fillMaxWidth().height(RiffImmersive.volumeRow * zoom), verticalAlignment = Alignment.CenterVertically) {
        RiffIcon(RiffIcons.VolumeDown, tint = tone, modifier = Modifier.size(RiffImmersive.volumeIcon * zoom))
        PlayerThinBar(value, onChange, RiffImmersive.volumeIdle * zoom, RiffImmersive.volumeHeld * zoom, "Volume",
            Modifier.weight(1f).fillMaxHeight().padding(horizontal = RiffImmersive.volumeInset))
        RiffIcon(RiffIcons.Volume, tint = tone, modifier = Modifier.size(RiffImmersive.volumeIcon * zoom))
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun PlayerThinBar(value: Float, onChange: (Float) -> Unit, idle: Dp, held: Dp, label: String, modifier: Modifier) {
    var holding by remember { mutableStateOf(false) }
    val follow = rememberSliderFollow(value, holding)
    val shown = (follow.value ?: value).coerceIn(0f, 1f)
    val motion = LocalMotionPolicy.current
    val thickness by androidx.compose.animation.core.animateDpAsState(if (holding) held else idle,
        GlassMotion.timed(GlassMotion.pressMs, motion), label = "$label bar")
    fun set(next: Float) { val v = next.coerceIn(0f, 1f); follow.value = v; onChange(v) }
    Box(modifier
        .onPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Scroll) { event ->
            val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
            if (delta != 0f) { set(shown - (if (delta < 0f) -1f else 1f) * RiffPlayerBar.WHEEL_STEP); event.changes.forEach { it.consume() } }
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(); down.consume()
                fun at(x: Float) = x / size.width.coerceAtLeast(1)
                holding = true; set(at(down.position.x))
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume(); set(at(change.position.x))
                    }
                } finally { holding = false }
            }
        }
        .semantics { contentDescription = label
            stateDescription = "${(shown * 100).roundToInt()} percent"
            progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(shown, 0f..1f) },
        contentAlignment = Alignment.CenterStart) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(thickness)) {
            val corner = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
            drawRoundRect(RiffColors.white.copy(alpha = RiffImmersive.restAlpha), cornerRadius = corner)
            if (shown > 0f) drawRoundRect(RiffColors.white.copy(alpha = RiffImmersive.playedAlpha),
                size = androidx.compose.ui.geometry.Size(size.width * shown, size.height), cornerRadius = corner)
        }
        SeekThumb(holding, shown)
    }
}

@Composable
private fun PlayerFlatIcon(label: String, tint: Color, target: Dp, modifier: Modifier = Modifier, onClick: () -> Unit,
    content: @Composable (Color) -> Unit) {
    Box(modifier.size(target).riffClickable(role = Role.Button, label = label, hover = HoverKind.Icon, onClick = onClick)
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
     modifier: Modifier, glyph: Dp, onClick: () -> Unit, dot: Dp? = null) {
    // Owner, 21 November 2026: the phone's toggles. Shuffle and repeat ([dot] given) are white at 50 % when off and full
    // white with a dot under them when on; previous and next are plain white.
    val motion = LocalMotionPolicy.current
    val strength by androidx.compose.animation.core.animateFloatAsState(if (on || dot == null) 1f else 0f,
        GlassMotion.timed(GlassMotion.selectionMs, motion), label = "$label state")
    Box(modifier.riffClickable(role = Role.Button, label = label,
        hover = HoverKind.Icon, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(glyph).graphicsLayer {
            alpha = RiffImmersive.toggleOffAlpha + (1f - RiffImmersive.toggleOffAlpha) * strength })
        if (dot != null) ActiveDot(strength, Modifier.align(Alignment.BottomCenter), dot)
    }
}

private data class PlaylistChooserSlice(
    val libraryPlaylists: List<PlaylistItem>,
    val accountToken: AccountToken?,
    val canLike: Boolean,
)

@Composable
internal fun PlaylistChooser(song: SongItem, onDismiss: () -> Unit, dispatch: HostCommandSink) {
    val host=LocalDesktopHost.current?:return
    val slice by host.collectSlice(song.id, song.scope) {
        PlaylistChooserSlice(it.libraryPlaylists, it.accountToken, canLikeOnAccount(song, it))
    }
    val eligible=slice.libraryPlaylists.filter{!song.scope.startsWith("account_")||it.scope==song.scope}
    val alreadyIn by produceState(initialValue = emptySet<String>(), song.id, song.scope, eligible) {
        value = host.playlistsContainingTrack(song)
    }
    var creating by remember{mutableStateOf(false)}
    if(creating) {
        NameDialog("New playlist","",{creating=false;onDismiss()}) { title->
            dispatch(DesktopCommand.CreatePlaylistFromTracks(title,listOf(song),slice.accountToken));creating=false;onDismiss()
        }
    }else RiffGlassPopup(true,onDismiss,anchor=null,veil=true,paneTitle="Add to playlist") {
        RiffGlassMenuTitle("Add to playlist")
        if(slice.canLike)RiffGlassMenuRow("Add to playlist (account)",RiffIcons.Account){
            slice.accountToken?.let{dispatch(DesktopCommand.AccountWrite(AccountWriteAction.Playlists(listOf(song),it)))};onDismiss()
        }
        if(canDownloadSong(song))RiffGlassMenuRow("Save offline",RiffIcons.Download){
            dispatch(DesktopCommand.DownloadTrack(song));onDismiss()
        }
        RiffGlassMenuRow("New playlist",RiffIcons.Add){creating=true}
        if(eligible.isNotEmpty())RiffGlassMenuDivider()
        eligible.forEach { playlist->
            val present = playlist.id in alreadyIn
            val detail = if (present) "Already in playlist · ${counted(playlist.trackCount, "song")}" else counted(playlist.trackCount, "song")
            RiffGlassMenuRow(playlist.name,RiffIcons.Library,detail=detail,enabled=!present) {
                dispatch(DesktopCommand.AddToPlaylist(playlist.id,song));onDismiss()
            }
        }
    }
}

@Composable
private fun RiffMenuGroupLabel(text: String, compact: Boolean = false) {
    RiffText(text, style = RiffText.subtitle, color = RiffColors.muted,
        modifier = Modifier.padding(
            start = if (compact) RiffCompactMenu.edge else RiffDesktop.rowInset,
            top = if (compact) RiffCompactMenu.groupTop else RiffDesktop.compactGap,
            bottom = if (compact) RiffCompactMenu.groupBottom else RiffDesktop.microInset,
        ))
}

/** Feather only the sharp cover; the blurred artwork stays continuous underneath it. [strength] eases 0 -> 1 cleanly. */
internal fun Modifier.playerArtworkEdgeFade(strength: () -> Float = { 1f }): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val fadeStart = size.width * (1f - RiffImmersive.sideFade)
            val fadeWidth = (size.width - fadeStart).coerceAtLeast(1f)
            val fullStops = Array(EDGE_FADE_STOPS) { index ->
                val x = index / (EDGE_FADE_STOPS - 1f)
                x to Color.Black.copy(alpha = smoothFade(x))
            }
            val fullMask = Brush.horizontalGradient(*fullStops, startX = fadeStart, endX = size.width)
            onDrawWithContent {
                drawContent()
                val s = strength().coerceIn(0f, 1f)
                if (s <= 0.001f) return@onDrawWithContent
                val mask = if (s >= 0.999f) {
                    fullMask
                } else {
                    val easedStops = Array(EDGE_FADE_STOPS) { index ->
                        val x = index / (EDGE_FADE_STOPS - 1f)
                        val a = 1f - s * (1f - smoothFade(x))
                        x to Color.Black.copy(alpha = a)
                    }
                    Brush.horizontalGradient(*easedStops, startX = fadeStart, endX = size.width)
                }
                drawRect(mask, topLeft = Offset(fadeStart, 0f), size = Size(fadeWidth, size.height), blendMode = BlendMode.DstIn)
            }
        }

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
    overlayBackdrop: RiffBackdrop = rememberRiffBackdrop(),
    coverOut: MutableFloatState? = null,
    content: @Composable () -> Unit,
) {
    val motion = LocalMotionPolicy.current
    // Audit F1 (owner, 20 November): the full player belongs to the main window. Switching to the mini-player keeps
    // playerOpen (Restore reopens it), but the overlay leaves at once, with no exit animation over the resized window.
    val inMain = snapshot.windowMode == WindowMode.Main
    val open = snapshot.playerOpen && inMain
    var present by remember { mutableStateOf(open) }
    val progress = remember { Animatable(if (open) 1f else 0f) }
    val barArtwork = remember { mutableStateOf<Rect?>(null) }
    val projected = snapshot.projectedPhoneOutput()?.takeIf { snapshot.playerPanel == PlayerPanel.Lyrics }
    val output = projected ?: snapshot.remotePhoneOutput()
    val playerPosition = rememberRemotePhonePosition(output, snapshot.remoteSeek, position)
    // Pre-warm the current song's blurred backdrop off-thread while closed so opening the player has 0ms frame-0 stall.
    val prewarmTrack = (output?.track ?: snapshot.currentTrack).takeIf { inMain && it.id.isNotBlank() }
    val prewarmArtwork = prewarmTrack?.let { rememberTrackArtworkBitmap(it) }
    val prewarmBackdrop = rememberPreparedPlayerBackdrop(prewarmArtwork)
    // One-shot idle warm-up after startup settles: preloads Full Player / Turntable / Icon classes off-thread and
    // mounts the real RiffFullPlayer invisibly (alpha = 0f, non-focusable, non-interactive) for 3 frames so the JVM
    // JIT, Compose slot tables, large Display font atlases, and Skia GPU shaders + FBO pools are 100% warm BEFORE Open #1.
    var shaderWarmupActive by remember { mutableStateOf(false) }
    LaunchedEffect(inMain) {
        if (!inMain || FullPlayerWarmupState.warmed) return@LaunchedEffect
        kotlinx.coroutines.delay(650)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            prewarmTurntableRuntime()
            // Touch lazy icon vectors used only inside Full Player so first open never builds SVG paths on UI thread.
            listOf(
                RiffIcons.ArrowDown, RiffIcons.Mini, RiffIcons.SpeakerNotes, RiffIcons.ListBulleted,
                RiffIcons.Computer, RiffIcons.Phone, RiffIcons.Shuffle, RiffIcons.Repeat, RiffIcons.RepeatOne, RiffIcons.More,
            )
        }
        if (!present) {
            shaderWarmupActive = true
            repeat(3) { withFrameNanos {} }
            shaderWarmupActive = false
        }
        FullPlayerWarmupState.warmed = true
    }
    LaunchedEffect(open, inMain, motion.reduced) {
        if (open) {
            val wasHidden = !present
            present = true
            if (motion.reduced) {
                progress.snapTo(1f)
            } else {
                // Let the newly mounted overlay complete its initial layout + first GPU draw/shader warm-up before
                // starting the animation clock so first-open cold composition never stalls or jumps the flight.
                if (wasHidden) {
                    progress.snapTo(0f)
                    withFrameNanos {}
                    withFrameNanos {}
                }
                progress.animateTo(1f, GlassMotion.player(open = true, motion))
            }
        } else if (!inMain) {
            progress.snapTo(0f)
            present = false
        } else if (present) {
            if (motion.reduced) progress.snapTo(0f) else progress.animateTo(0f, GlassMotion.player(open = false, motion))
            present = false
        }
    }
    val presentState = rememberUpdatedState(present && inMain)
    val coverState = remember(progress) { derivedStateOf { if (presentState.value) progress.value else 0f } }
    if (coverOut != null) {
        LaunchedEffect(coverOut, coverState) {
            snapshotFlow { coverState.value }.collect { coverOut.floatValue = it }
        }
    }
    // Keep the underlying workspace completely static during the player open/close flight (never wrap the entire
    // shell in an alpha<1f graphicsLayer, which forces a full-window offscreen FBO re-rasterization on every frame).
    CompositionLocalProvider(LocalPlayerBarArtwork provides barArtwork, LocalPlayerCover provides coverState) {
        Box(Modifier.fillMaxSize()) {
            content()
            if (shaderWarmupActive && !present && inMain) {
                // Invisible 3-frame full warm-up pass exercises the real RiffFullPlayer tree (PlayerColumn, Turntable,
                // PlayerTimeline, Display font glyphs, playerUnifiedBackdrop, playerArtworkEdgeFade, and overlayBackdrop
                // Kyant shaders) while idle so Open #1 matches Open #2 in smoothness.
                val warmupState = remember(snapshot.currentTrack, prewarmArtwork) {
                    val base = fullPlayerState(snapshot, null, includeProjected = true)
                    val track = base.track.takeIf { it.id.isNotBlank() } ?: FullPlayerWarmupState.dummyTrack
                    base.copy(track = track, artwork = prewarmArtwork, playing = false)
                }
                val warmupPos = remember { mutableLongStateOf(0L) }
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0f }) {
                    RiffFullPlayer(
                        state = warmupState,
                        position = warmupPos,
                        progress = 1f,
                        onClose = {},
                        dispatch = {},
                        onSeek = {},
                        onTogglePlay = {},
                        onNext = {},
                        onPrevious = {},
                        onToggleShuffle = {},
                        onToggleRepeat = {},
                        onVolume = {},
                        onLike = {},
                        onLyrics = {},
                        onQueue = {},
                        onMiniPlayer = {},
                        panel = PlayerPanel.Controls,
                        onPanel = {},
                        overlayBackdrop = overlayBackdrop,
                        warmup = true,
                    )
                }
            }
        }
        if (present && inMain) {
            // Part 2 (owner, 19 November): the song's shape, and the other song while Automix blends the two.
            val shape = rememberSongShape(snapshot.currentTrack.takeIf { output == null }, active = snapshot.isPlaying)
            val entries = snapshot.queueEntries
            val partnerEntry = snapshot.secondaryEntryId?.takeIf { it != snapshot.currentEntryId }
                ?.let { id -> entries.firstOrNull { it.queueId == id } }
            val partnerShape = rememberSongShape(partnerEntry?.song, active = snapshot.isPlaying)
            val partner = partnerEntry?.takeIf { output == null }?.let { entry ->
                BlendPartner(entry.song, entries.indexOf(entry) > entries.indexOfFirst { it.queueId == snapshot.currentEntryId },
                    partnerShape, blendLengthMs = snapshot.blendLengthMs.toLong())
            }
            val clock = LocalDesktopHost.current?.clock?.collectAsState()
            val partnerPosition = remember(clock) { derivedStateOf { clock?.value?.secondaryPositionMs ?: 0L } }
            RiffFullPlayer(
                state = fullPlayerState(snapshot, null, includeProjected = true).copy(shape = shape, partner = partner), position = playerPosition,
                partnerPosition = partnerPosition, progress = 1f, progressState = progress.asState(),
                onClose = { dispatch(DesktopCommand.CloseFocusedPlayer) }, dispatch = dispatch,
                onSeek = { if (projected == null) dispatch(DesktopCommand.SeekTo(it)) },
                onTogglePlay = { dispatch(DesktopCommand.TogglePlayPause) },
                onNext = { dispatch(DesktopCommand.NextTrack) },
                onPrevious = { dispatch(DesktopCommand.PreviousTrack) },
                onToggleShuffle = { dispatch(DesktopCommand.ToggleShuffle) },
                onToggleRepeat = { dispatch(DesktopCommand.ToggleRepeat) },
                onVolume = { dispatch(DesktopCommand.SetVolume(it)) },
                onLike = {
                    val track = output?.track ?: snapshot.currentTrack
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
                onPanel = { dispatch(DesktopCommand.SetPlayerPanel(it)) },
                overlayBackdrop = overlayBackdrop)
            CompositionLocalProvider(
                LocalRiffBackdrop provides overlayBackdrop,
                LocalPageBackdrop provides overlayBackdrop,
            ) {
                if (snapshot.backgroundPanelOpen) {
                    AboutSongOverlay(snapshot.backgroundTrack ?: snapshot.asPresented().currentTrack, dispatch)
                }
                SingOverlay(snapshot.sing) { dispatch(DesktopCommand.Sing(it, snapshot.accountToken, snapshot.sing.key)) }
            }
        }
    }
}

/** Smoothstep from opaque at 0 to clear at 1. */
private fun smoothFade(x: Float): Float = 1f - x * x * (3f - 2f * x)

/**
 * Owner, 20 November: the corner buttons stay visible on a white cover, with a shadow and a dark halo. Since the same
 * day they are Kyant liquid glass bending the player's own cover and colour, with the halo as the glass's tint.
 */
@androidx.compose.runtime.Composable
internal fun Modifier.playerCornerButton(): Modifier =
    shadow(RiffImmersive.buttonShadow, CircleShape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
        .clip(CircleShape)
        .riffGlass(RiffGlassRole.Pill, CircleShape, tint = Color.Black.copy(alpha = RiffImmersive.buttonHalo))

private object FullPlayerWarmupState {
    @Volatile var warmed: Boolean = false
    val dummyTrack: SongItem = EmptyDesktopTrack.copy(id = "__riff_warmup__", title = "Riff", artist = "Warmup", durationMs = 180_000L)
}

private const val AUDIO_FORMAT_TRIES = 20
private const val AUDIO_FORMAT_POLL_MS = 1_500L
