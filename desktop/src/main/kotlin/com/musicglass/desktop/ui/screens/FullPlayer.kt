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
import androidx.compose.ui.graphics.ImageBitmap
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
    val desired = width * RiffRedesignPlayer.coverWidthShare
    val cover = minOf(desired, width - RiffImmersive.minPlayerWidth.value)
    return cover.takeIf { it >= RiffImmersive.minSplitCover.value }
}

/** The player bar's artwork rect in window coordinates, written by the bar and read by the overlay's morph. */
internal val LocalPlayerBarArtwork = androidx.compose.runtime.compositionLocalOf { mutableStateOf<Rect?>(null) }

/** The morph's progress (0 = the bar, 1 = the full player); read inside graphicsLayer so animating never recomposes the shell. */
internal val LocalPlayerCover = androidx.compose.runtime.staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }

/** The player's own state, read once by the overlay so its column stays simple. */
internal data class FullPlayerState(
    val track: SongItem, val playing: Boolean, val buffering: Boolean, val volume: Float, val shuffle: Boolean,
    val repeatMode: RepeatMode, val sing: Boolean, val saved: Boolean,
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
    /** T5.1/T5.2: the living backdrop and animated covers, from Settings → Look & feel / Downloads & data. */
    val livingBackdrop: Boolean = true,
    val animatedCovers: Boolean = true,
    val animatedCoversWifiOnly: Boolean = false,
)

internal fun fullPlayerState(snapshot: HostSnapshot, lyricLine: String?, includeProjected: Boolean = false): FullPlayerState = FullPlayerState(
    track = snapshot.currentTrack, playing = snapshot.playWhenReady, buffering = snapshot.isBuffering,
    volume = snapshot.volume, shuffle = snapshot.isShuffle, repeatMode = snapshot.repeatMode,
    sing = snapshot.singEnabled, saved = snapshot.isCurrentTrackSaved,
    visualizerShown = snapshot.visualizerShown,
    sleepText = sleepRemainingLabel(snapshot.sleep), outputName = outputDeviceName(snapshot), lyricLine = lyricLine,
    replay = snapshot.replayTarget(), entryId = snapshot.currentEntryId,
    formatLine = snapshot.audioFormat?.takeIf { it.entryId == snapshot.currentEntryId }?.text,
    showStatsForNerds = snapshot.showStatsForNerds,
    playerLyricLine = snapshot.playerLyricLine,
    playerStats = snapshot.playerStats,
    livingBackdrop = snapshot.livingBackdrop,
    animatedCovers = snapshot.animatedCovers,
    animatedCoversWifiOnly = snapshot.animatedCoversWifiOnly,
).let { local ->
    val projected = if (includeProjected) snapshot.projectedPhoneOutput()?.takeIf { snapshot.playerPanel == PlayerPanel.Lyrics } else null
    val output = projected ?: snapshot.remotePhoneOutput() ?: return@let local
    local.copy(track = output.track, playing = output.now.playing, buffering = false, volume = output.now.volume,
        shuffle = output.now.shuffle, repeatMode = desktopRepeatFromSync(output.now.repeat), sing = false,
        saved = false, visualizerShown = false, outputName = output.name, remoteName = output.name,
        projectedLyrics = projected != null, lyricLine = null, replay = null, entryId = null, formatLine = null)
}

internal fun sleepRemainingLabel(sleep: SleepPlan, now: Long = System.currentTimeMillis()): String? = when (sleep.mode) {
    SleepMode.Off -> null
    SleepMode.Deadline -> "${((sleep.deadlineMs - now).coerceAtLeast(0) / 60000L)} min"
    SleepMode.Tracks -> "${counted(sleep.songsLeft, "song")}"
    SleepMode.Queue -> "end of queue"
}

internal fun outputDeviceName(snapshot: HostSnapshot): String =
    heardOutputId(snapshot.outputDeviceId, snapshot.outputRouteState?.endpointId, snapshot.outputDevices.endpoints)
        ?.let { id -> snapshot.outputDevices.endpoints.firstOrNull { it.id == id }?.name } ?: "This PC"

internal data class FullPlayerArtwork(val image: ImageBitmap?, val backdrop: PreparedPlayerBackdrop?)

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
    preparedArtwork: FullPlayerArtwork? = null,
) {
    if (state.track.id.isBlank()) return
    // Owner, 22 November 2026: the format line says what is playing, as on the phone. The engine knows it a moment
    // after a song opens, so the player asks until it has this entry's line.
    val known = state.formatLine != null
    LaunchedEffect(state.entryId, known) {
        if (known || state.entryId == null) return@LaunchedEffect
        repeat(AUDIO_FORMAT_TRIES) { dispatch(DesktopCommand.ReadAudioFormat); kotlinx.coroutines.delay(AUDIO_FORMAT_POLL_MS) }
    }
    val motion = LocalMotionPolicy.current
    val artwork = if (preparedArtwork == null) state.artwork ?: rememberTrackArtworkBitmap(state.track)
        else preparedArtwork.image
    val preparedBackdrop = if (preparedArtwork == null) rememberPreparedPlayerBackdrop(artwork)
        else preparedArtwork.backdrop
    val blurredArtwork = preparedBackdrop?.blurred
    val edgeLight = preparedBackdrop?.edgeLightness ?: 0f
    val coverOpacity = rememberTrackArtworkOpacity(artwork)
    // T5.1/T5.2: the animated cover is silent, 30 fps, and read in draw phase; the living wash follows its alpha so a
    // full-bleed video frame stops the backdrop clock completely.
    val animatedCover = rememberAnimatedCoverView(
        state.track,
        enabled = state.animatedCovers && state.remoteName == null && state.track.id.isNotBlank(),
        wifiOnly = state.animatedCoversWifiOnly,
        playing = state.playing,
    )
    val desktopHost = LocalDesktopHost.current
    val livingPulse = rememberDesktopArtworkPulse(
        active = state.livingBackdrop && state.playing,
        bridge = desktopHost?.audioBridge,
    )
    val living = rememberLivingBackdropState(
        enabled = state.livingBackdrop,
        playing = state.playing,
        videoAlpha = { animatedCover.alpha.value },
        pulse = livingPulse,
    )
    val livingDeck = remember(state.track) { state.track.deckMesh }
    LaunchedEffect(livingDeck) { living.setTargetAnchors(quadrantAnchors(livingDeck)) }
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
    // Only record the glass backdrop once the open transition has landed.
    val settled by remember(motion.reduced, activeProgress) {
        derivedStateOf { motion.reduced || activeProgress.value >= 0.995f }
    }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var square by remember { mutableStateOf(Rect.Zero) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf(Rect.Zero) }
    var devicesOpen by remember { mutableStateOf(false) }
    var outputAnchor by remember { mutableStateOf(Rect.Zero) }
    var addingTo by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }

    // Owner fix 4 + 24 Nov 2026: the player provides its own backdrop for the ENTIRE overlay — including popups,
    // menus, tool dialogs, and glass controls inside them — so nothing over Full Player ever bends the Home screen.
    CompositionLocalProvider(
        LocalPageTint provides targetTone,
        LocalRiffBackdrop provides overlayBackdrop,
        LocalPageBackdrop provides overlayBackdrop,
    ) {
        val rootModifier = modifier.fillMaxSize().blockInputBehind().onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) { onClose(); true } else false
        }.focusRequester(focus).focusable()
        Box(rootModifier) {
            BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { rootOrigin = it.boundsInWindow().topLeft }) {
                val coverWidth = playerCoverWidth(maxWidth.value, maxHeight.value)?.let { androidx.compose.ui.unit.Dp(it) }
                val stacked = coverWidth == null
                val playerWidth = if (coverWidth == null) maxWidth else maxWidth - coverWidth
                val sidePad = (playerWidth * RiffImmersive.sidePadShare).coerceAtMost(RiffImmersive.sidePad)
                val controlsWidth = playerWidth - sidePad * 2
                val (stackSquare, stackGap) = stackedSquare(maxHeight, controlsWidth)
                val compactStacked = stacked && maxHeight < RiffRedesignPlayer.tallBreakpoint
                val squareSize = if (coverWidth == null) stackSquare else coverWidth
                // Split, the cover fills its side top to bottom (cropped to fit); stacked, it is a square (or full-bleed backdrop when short).
                val coverHeight = if (stacked) squareSize else maxHeight
                // Audit A11: the bar's rectangle is in window coordinates; it moves into the overlay's own before the
                // flight, so the start and the local destination share one space.
                val from = (barArtwork ?: square).translate(-rootOrigin)
                val squarePx = with(density) { squareSize.toPx() }
                val coverHeightPx = with(density) { coverHeight.toPx() }
                val targetTopLeft = if (stacked) Offset((with(density) { maxWidth.toPx() } - squarePx) / 2f,
                    with(density) { RiffImmersive.sidePad.toPx() }) else Offset.Zero
                val targetRect = Rect(targetTopLeft, Size(squarePx, coverHeightPx))
                val arcLiftPx = with(density) { RiffImmersive.handoffArcLift.toPx() }
                val flightCornerShape = remember { RoundedCornerShape(RiffPlayerBar.artworkCorner) }
                // Owner fix 4: the colour and the artwork are the player's own recorded backdrop, so the Pill glass above
                // bends the player rather than the dark page underneath it. Bypass Kyant layer recording during the
                // open/close flight so Skia never re-records a full-window offscreen texture on every animation frame.
                Box(if (settled) Modifier.matchParentSize().kyantBackdropSource(overlayBackdrop) else Modifier.matchParentSize()) {
                    val splitPx = squarePx.takeUnless { stacked }
                    Box(Modifier.matchParentSize().playerUnifiedBackdrop(toneState, blurredArtwork, coverOpacity, splitPx, edgeLight, carry, living))
                    if (!compactStacked) {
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
                            if (motion.reduced) 1f else motionRamp(carry(), 0.60f, 1f)
                        })
                        .paintTrackArtwork(artwork, coverOpacity, targetTone)
                        .animatedCoverFrame(animatedCover.frame, animatedCover.alpha))
                    }
                }
                // Record the player's foreground (turntable, controls, lyrics, queue) into overlayBackdrop.page
                // only when settled so glass popups opened over the full player refract both artwork and live UI.
                Box(if (settled) Modifier.matchParentSize().kyantPageSource(overlayBackdrop) else Modifier.matchParentSize()) {
                // The ⌄ close button at (38, 34), 48 dp circle (`10-player.html .close`).
                Box(Modifier.offset { IntOffset(with(density) { RiffRedesignPlayer.closeLeft.toPx() }.roundToInt(),
                        with(density) { RiffRedesignPlayer.cornerTop.toPx() }.roundToInt()) }
                    .graphicsLayer {
                        if (!motion.reduced) alpha = motionRamp(carry(), 0.4f, 1f)
                    }
                    .size(RiffRedesignPlayer.cornerSize).playerCornerButton()
                    .riffClickable(focusShape=CircleShape,role = Role.Button, label = "Close the player", onClick = onClose)
                    .semantics { contentDescription = "Close the player" }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.ArrowDown, tint = RiffColors.white,
                        modifier = Modifier.size(RiffRedesignPlayer.cornerIcon))
                }
                // T8.3 remote control pill at (104, 34) while this PC controls a phone (`10-player.html .where`).
                val activeRemoteName = state.remoteName?.takeUnless { state.projectedLyrics }
                if (activeRemoteName != null) {
                    FullPlayerRemoteControlPill(
                        phoneName = activeRemoteName,
                        onPlayHereInstead = { dispatch(DesktopCommand.SetRemoteTarget(null)) },
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    with(density) { RiffRedesignPlayer.whereLeft.toPx() }.roundToInt(),
                                    with(density) { RiffRedesignPlayer.cornerTop.toPx() }.roundToInt(),
                                )
                            }
                            .graphicsLayer {
                                if (!motion.reduced) alpha = motionRamp(carry(), 0.4f, 1f)
                            },
                    )
                }
                // Mini-player button at top-right (end = 40, top = 34), 48 dp circle (`10-player.html .minip`).
                Box(Modifier.align(Alignment.TopEnd)
                    .padding(top = RiffRedesignPlayer.cornerTop, end = RiffRedesignPlayer.miniRight)
                    .graphicsLayer {
                        if (!motion.reduced) alpha = motionRamp(carry(), 0.4f, 1f)
                    }
                    .size(RiffRedesignPlayer.cornerSize).playerCornerButton()
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Mini-player", onClick = onMiniPlayer)
                    .semantics { contentDescription = "Mini-player" }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.Mini, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignPlayer.cornerIcon))
                }
                if (stacked) {
                    Column(Modifier.fillMaxSize().padding(top = RiffRedesignPlayer.cornerTop + RiffRedesignPlayer.cornerSize, start = RiffRedesignShell.narrowContentLeft,
                        end = RiffRedesignShell.edge, bottom = RiffRedesignPlayer.ctlCompactBottom),
                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        PlayerColumn(state, position, carry, motion, dispatch, onSeek, onTogglePlay, onNext,
                            onPrevious, onToggleShuffle, onToggleRepeat, onVolume, onLike, onLyrics, onQueue, onMiniPlayer,
                            { anchor -> menuAnchor = anchor; menuOpen = true }, onMoreAnchor = { menuAnchor = it },
                            onOpenDevices = { anchor -> outputAnchor = anchor; devicesOpen = true }, onOutputAnchor = { outputAnchor = it },
                            onAddToPlaylist = { addingTo = true },
                            panel = panel, onPanel = onPanel, controlsWidth = controlsWidth, artwork = artwork, partnerPosition = partnerPosition, onClose = onClose, settled = settled, stacked = true)
                    }
                } else {
                    Row(Modifier.fillMaxSize()) {
                        Spacer(Modifier.width(squareSize))
                        Box(Modifier.weight(1f).fillMaxHeight().padding(end = RiffRedesignPlayer.rightEndPad),
                            contentAlignment = Alignment.TopCenter) {
                            CompositionLocalProvider(LocalPlayerCornerInset provides RiffRedesignPlayer.panelHeadEndPad) {
                            PlayerColumn(state, position, carry, motion, dispatch, onSeek, onTogglePlay, onNext,
                                onPrevious, onToggleShuffle, onToggleRepeat, onVolume, onLike, onLyrics, onQueue, onMiniPlayer,
                                { anchor -> menuAnchor = anchor; menuOpen = true }, onMoreAnchor = { menuAnchor = it },
                                onOpenDevices = { anchor -> outputAnchor = anchor; devicesOpen = true }, onOutputAnchor = { outputAnchor = it },
                                onAddToPlaylist = { addingTo = true },
                                panel = panel, onPanel = onPanel, controlsWidth = controlsWidth, artwork = artwork, partnerPosition = partnerPosition, onClose = onClose,
                                heightShare = RiffImmersive.controlsHeightShare, settled = settled, stacked = false)
                            }
                        }
                    }
                }
                }
            }
            FullPlayerRedesignMoreOverlay(
                song = state.track,
                menuOpen = menuOpen,
                menuAnchor = menuAnchor,
                onDismissMenu = { menuOpen = false },
                dispatch = dispatch,
                remoteName = state.remoteName,
                sleepText = state.sleepText,
                showStatsForNerds = state.showStatsForNerds,
                onNavigateAway = onClose,
                externalAddingTo = addingTo,
                onDismissExternalAddingTo = { addingTo = false },
            )
            FullPlayerRedesignDeviceSheetOverlay(
                open = devicesOpen,
                anchor = outputAnchor,
                onDismiss = { devicesOpen = false },
                dispatch = dispatch,
            )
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
    // Kept composed with expanded = menuOpen, so closing folds the glass back (its exit runs); what it lists is
    // worked out inside the popup, only while it is shown.
    RiffGlassPopup(expanded = menuOpen, onDismissRequest = onDismissMenu, anchor = menuAnchor,
        placement = placement, clearPlayerBar = clearPlayerBar, paneTitle = "Song options") {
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
    onMore: (Rect) -> Unit, onMoreAnchor: (Rect) -> Unit = {},
    onOpenDevices: (Rect) -> Unit = {}, onOutputAnchor: (Rect) -> Unit = {},
    onAddToPlaylist: () -> Unit, panel: PlayerPanel, onPanel: (PlayerPanel) -> Unit,
    controlsWidth: Dp, artwork: androidx.compose.ui.graphics.ImageBitmap? = null,
    partnerPosition: State<Long> = remember { mutableStateOf(0L) }, onClose: () -> Unit = {}, heightShare: Float = 1f,
    settled: Boolean = true,
    stacked: Boolean = false,
) {
    val rise = with(LocalDensity.current) { RiffImmersive.riseDistance.toPx() * 1.15f }
    val gallery = LocalFullPlayerGalleryOverride.current
    val effectiveShape = remember(state.shape, gallery?.sections, state.track.durationMs) {
        state.shape ?: gallery?.sections?.let { secs ->
            com.musicglass.desktop.automix.SongShape(
                durationMs = state.track.durationMs.coerceAtLeast(1L),
                bpm = 120.0,
                loudnessDb = FloatArray(100) { -18f },
                sections = secs,
            )
        }
    }
    @Composable fun controlsGroups() {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val tallSplit = !stacked && maxHeight >= RiffRedesignPlayer.tallBreakpoint && maxWidth >= RiffRedesignPlayer.ctlWidth
            val partner = state.partner?.let { it.copy(artwork = it.artwork ?: rememberTrackArtworkBitmap(it.song)) }
            if (tallSplit) {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = RiffRedesignPlayer.deckTurntableBoxTop)
                            .height(RiffRedesignPlayer.deckTurntableBoxHeight)
                            .offset(x = RiffRedesignPlayer.deckTurntableBoxOffsetX)
                            .graphicsLayer {
                                if (motion.reduced) {
                                    alpha = RiffOpacity.opaque; translationY = 0f
                                } else {
                                    val shown = motionRamp(carry(), RiffTurntable.riseStart, 1f)
                                    alpha = shown
                                    translationY = (1f - shown) * rise * 0.6f
                                }
                            },
                    ) {
                        TurntableStage(
                            state.track, artwork, effectiveShape, state.playing, state.saved, position,
                            partner, partnerPosition, onSeek, onTogglePlay, onNext, onPrevious, onLike,
                            Modifier.fillMaxSize(), animating = !settled,
                        )
                    }
                    FullPlayerRedesignControlsColumn(
                        state = state,
                        position = position,
                        dispatch = dispatch,
                        onSeek = onSeek,
                        onTogglePlay = onTogglePlay,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        onToggleShuffle = onToggleShuffle,
                        onToggleRepeat = onToggleRepeat,
                        onVolume = onVolume,
                        onLike = onLike,
                        onLyrics = onLyrics,
                        onQueue = onQueue,
                        onMore = onMore,
                        onMoreAnchor = onMoreAnchor,
                        onOpenDevices = onOpenDevices,
                        onOutputAnchor = onOutputAnchor,
                        onClose = onClose,
                        settled = settled,
                        compact = false,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = RiffRedesignPlayer.ctlTop)
                            .width(RiffRedesignPlayer.ctlWidth)
                            .graphicsLayer {
                                if (motion.reduced) {
                                    alpha = RiffOpacity.opaque; translationY = 0f
                                } else {
                                    val shown = motionRamp(carry(), 0.22f, 0.92f)
                                    alpha = shown
                                    translationY = (1f - shown) * rise
                                }
                            },
                    )
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = if (stacked) RiffDesktop.zero else RiffRedesignPlayer.ctlCompactPadX,
                            vertical = if (stacked) RiffDesktop.zero else RiffRedesignPlayer.ctlCompactBottom,
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (!stacked) {
                        Box(
                            Modifier
                                .weight(RiffRedesignShell.fullFraction)
                                .fillMaxWidth()
                                .graphicsLayer {
                                    if (motion.reduced) {
                                        alpha = RiffOpacity.opaque; translationY = 0f
                                    } else {
                                        val shown = motionRamp(carry(), RiffTurntable.riseStart, 1f)
                                        alpha = shown
                                        translationY = (1f - shown) * rise * 0.6f
                                    }
                                },
                        ) {
                            TurntableStage(
                                state.track, artwork, effectiveShape, state.playing, state.saved, position,
                                partner, partnerPosition, onSeek, onTogglePlay, onNext, onPrevious, onLike,
                                Modifier.fillMaxSize(), animating = !settled,
                            )
                        }
                    }
                    FullPlayerRedesignControlsColumn(
                        state = state,
                        position = position,
                        dispatch = dispatch,
                        onSeek = onSeek,
                        onTogglePlay = onTogglePlay,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        onToggleShuffle = onToggleShuffle,
                        onToggleRepeat = onToggleRepeat,
                        onVolume = onVolume,
                        onLike = onLike,
                        onLyrics = onLyrics,
                        onQueue = onQueue,
                        onMore = onMore,
                        onMoreAnchor = onMoreAnchor,
                        onOpenDevices = onOpenDevices,
                        onOutputAnchor = onOutputAnchor,
                        onClose = onClose,
                        settled = settled,
                        compact = true,
                        modifier = Modifier
                            .widthIn(max = RiffRedesignPlayer.ctlWidth)
                            .fillMaxWidth()
                            .graphicsLayer {
                                if (motion.reduced) {
                                    alpha = RiffOpacity.opaque; translationY = 0f
                                } else {
                                    val shown = motionRamp(carry(), 0.22f, 0.92f)
                                    alpha = shown
                                    translationY = (1f - shown) * rise
                                }
                            },
                    )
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
                            androidx.compose.animation.scaleIn(GlassMotion.timed(GlassMotion.screenMs, motion), initialScale = RiffMotionTokens.deeperEnterScale) +
                            androidx.compose.animation.slideInVertically(GlassMotion.timed(GlassMotion.screenMs, motion)) { it / 4 }) togetherWith
                            (androidx.compose.animation.fadeOut(GlassMotion.exit(GlassMotion.screenMs, motion)) +
                                androidx.compose.animation.scaleOut(GlassMotion.exit(GlassMotion.screenMs, motion), targetScale = RiffMotionTokens.deeperEnterScale) +
                                androidx.compose.animation.slideOutVertically(GlassMotion.exit(GlassMotion.screenMs, motion)) { -it / 8 })
                        targetState == PlayerPanel.Controls -> (androidx.compose.animation.fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) +
                            androidx.compose.animation.scaleIn(GlassMotion.timed(GlassMotion.screenMs, motion), initialScale = RiffMotionTokens.deeperEnterScale) +
                            androidx.compose.animation.slideInVertically(GlassMotion.timed(GlassMotion.screenMs, motion)) { -it / 8 }) togetherWith
                            (androidx.compose.animation.fadeOut(GlassMotion.exit(GlassMotion.screenMs, motion)) +
                                androidx.compose.animation.scaleOut(GlassMotion.exit(GlassMotion.screenMs, motion), targetScale = RiffMotionTokens.deeperEnterScale) +
                                androidx.compose.animation.slideOutVertically(GlassMotion.exit(GlassMotion.screenMs, motion)) { it / 4 })
                        else -> {
                            val dir = if (targetState == PlayerPanel.Queue) 1 else -1
                            (androidx.compose.animation.fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) +
                                androidx.compose.animation.scaleIn(GlassMotion.timed(GlassMotion.screenMs, motion), initialScale = RiffMotionTokens.routeEnterScale) +
                                androidx.compose.animation.slideInHorizontally(GlassMotion.timed(GlassMotion.screenMs, motion)) { dir * it / 8 }) togetherWith
                                (androidx.compose.animation.fadeOut(GlassMotion.exit(GlassMotion.screenMs, motion)) +
                                    androidx.compose.animation.scaleOut(GlassMotion.exit(GlassMotion.screenMs, motion), targetScale = RiffMotionTokens.tabExitScale) +
                                    androidx.compose.animation.slideOutHorizontally(GlassMotion.exit(GlassMotion.screenMs, motion)) { -dir * it / 8 })
                        }
                    }
                }, label = "player panel") { shown ->
                when (shown) {
                    PlayerPanel.Controls -> controlsGroups()
                    PlayerPanel.Queue -> BoxWithConstraints(Modifier.fillMaxSize()) {
                        val compactPanel = stacked || maxWidth < RiffRedesignPlayer.ctlWidth
                        FullPlayerRedesignQueuePanel(
                            state = state,
                            position = position,
                            dispatch = dispatch,
                            compact = compactPanel,
                            modifier = Modifier.fillMaxSize(),
                        )
                        FullPlayerRedesignSlimStrip(
                            state = state,
                            position = position,
                            panel = PlayerPanel.Queue,
                            onPanel = onPanel,
                            onSeek = onSeek,
                            onTogglePlay = onTogglePlay,
                            onNext = onNext,
                            onPrevious = onPrevious,
                            compact = compactPanel,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                    PlayerPanel.Lyrics -> BoxWithConstraints(Modifier.fillMaxSize()) {
                        val compactPanel = stacked || maxWidth < RiffRedesignPlayer.ctlWidth
                        FullPlayerRedesignLyricsPanel(
                            state = state,
                            position = position,
                            dispatch = dispatch,
                            onSeek = onSeek,
                            onReturnToLocal = if (state.remoteName != null && state.projectedLyrics) {
                                { dispatch(DesktopCommand.SetRemoteTarget(null)) }
                            } else null,
                            compact = compactPanel,
                            modifier = Modifier.fillMaxSize(),
                        )
                        FullPlayerRedesignSlimStrip(
                            state = state,
                            position = position,
                            panel = PlayerPanel.Lyrics,
                            onPanel = onPanel,
                            onSeek = onSeek,
                            onTogglePlay = onTogglePlay,
                            onNext = onNext,
                            onPrevious = onPrevious,
                            compact = compactPanel,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                    PlayerPanel.DjOrder -> PlayerDjPanel(dispatch, onPanel, Modifier.fillMaxSize())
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
    val routeEndpointId: String? = null,
)

@Composable
internal fun OutputChooser(anchor: Rect, dispatch: HostCommandSink, onDismiss: () -> Unit) {
    val snapshot = collectHostSlice<OutputChooserSlice?>(null) {
        OutputChooserSlice(it.wifiSync, it.remoteTargetPeerId, it.currentTrack, it.isPlaying, it.playWhenReady, it.outputDevices, it.outputDeviceId, it.outputRouteState?.endpointId)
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
                        snapshot.isPlaying || snapshot.playWhenReady ->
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
            if (pcCanMove && snapshot.remoteTargetPeerId == null) {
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
            RiffGlassMenuRow(endpoint.name, if (snapshot != null && endpoint.id == heardOutputId(snapshot.outputDeviceId, snapshot.routeEndpointId, snapshot.outputDevices.endpoints) && snapshot.remoteTargetPeerId == null) RiffIcons.Check else null,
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
    graphicsLayer {
        // The flying cover can draw directly until its edge actually starts fading.
        compositingStrategy = if (strength() > 0.001f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }.drawWithCache {
        val fadeStart = size.width * (1f - RiffImmersive.sideFade)
        val fadeWidth = (size.width - fadeStart).coerceAtLeast(1f)
        val stops = Array(EDGE_FADE_STOPS) { index ->
            val x = index / (EDGE_FADE_STOPS - 1f)
            x to Color.Black.copy(alpha = RiffOpacity.opaque - smoothFade(x))
        }
        val mask = Brush.horizontalGradient(*stops, startX = fadeStart, endX = size.width)
        onDrawWithContent {
            drawContent()
            val amount = strength().coerceIn(0f, 1f)
            if (amount > 0.001f) {
                drawRect(mask, topLeft = Offset(fadeStart, 0f), size = Size(fadeWidth, size.height),
                    alpha = amount, blendMode = BlendMode.DstOut)
            }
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
    // Share the actual cover and its preparation across opens, including when an open races the decode.
    val playerTrack = (output?.track ?: snapshot.currentTrack).takeIf { inMain && it.id.isNotBlank() }
    val artwork = playerTrack?.let { rememberTrackArtworkBitmap(it) }
    val backdrop = rememberPreparedPlayerBackdrop(artwork)
    val preparedArtwork = remember(artwork, backdrop) { FullPlayerArtwork(artwork, backdrop) }
    LaunchedEffect(inMain) {
        if (!inMain) return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            prewarmTurntableRuntime()
            listOf(
                RiffIcons.ArrowDown, RiffIcons.Mini, RiffIcons.SpeakerNotes, RiffIcons.ListBulleted,
                RiffIcons.Computer, RiffIcons.Phone, RiffIcons.Shuffle, RiffIcons.Repeat, RiffIcons.RepeatOne, RiffIcons.More,
            )
        }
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
        Box(Modifier.fillMaxSize()) { content() }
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
            // Owner, 9 December 2026: as on the phone (RiffApp's inRoom / inEpisode), a live station plays in its
            // room and an episode in the episode player; a phone's output keeps the song player.
            val ownTrack = snapshot.currentTrack.takeIf { output == null && projected == null }
            if (ownTrack?.isLive == true) LiveRadioPlayer(snapshot, dispatch, modifier.graphicsLayer { alpha = progress.value })
            else if (ownTrack?.isEpisode == true) EpisodePlayerRedesign(snapshot, playerPosition, { progress.value }, dispatch, modifier)
            else RiffFullPlayer(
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
                overlayBackdrop = overlayBackdrop, preparedArtwork = preparedArtwork)
            // Track 13: the floating rail and Search button stay hidden while Full Player is open.
        }
        if (inMain) {
            val activeBackdrop = if (present) overlayBackdrop else LocalRiffBackdrop.current
            CompositionLocalProvider(
                LocalRiffBackdrop provides activeBackdrop,
                LocalPageBackdrop provides activeBackdrop,
            ) {
                AboutSongOverlay(snapshot.backgroundTrack ?: snapshot.asPresented().currentTrack, dispatch,
                    expanded = snapshot.backgroundPanelOpen)
                SingOverlay(snapshot.sing) { dispatch(DesktopCommand.Sing(it, snapshot.accountToken, snapshot.sing.key)) }
                M4aExportOverlay(snapshot.m4aExport, dispatch)
                AccountWriteOverlay(snapshot.accountWrite, dispatch)
                if (snapshot.currentRoute != WorkspaceRoute.WifiSync || snapshot.playerOpen) {
                    snapshot.wifiSync.pendingOneTapPair?.let { request ->
                        RiffGlassDialog(
                            title = "Connect ${request.phoneName}?",
                            body = "Verify code ${request.code} matches your phone to pair and sync.",
                            confirm = "Allow",
                            dismiss = "Decline",
                            onConfirm = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.RespondOneTapPair(request.requestId, true))) },
                            onDismiss = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.RespondOneTapPair(request.requestId, false))) },
                        )
                    }
                }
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

private const val AUDIO_FORMAT_TRIES = 20
private const val AUDIO_FORMAT_POLL_MS = 1_500L
