@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.layout.Layout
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
import kotlinx.coroutines.flow.first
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
/**
 * State split (11 December 2026): the page beneath the player, in a function of its own so that it is skipped when only
 * the player's state changed. Called directly, the content lambda ran again on every rerun of [RiffPlayerHost], which
 * takes the whole snapshot: the workspace and every kept page were rebuilt about 30 times a second while the library
 * synced after start.
 */
@Composable private fun PlayerHostContent(content: @Composable () -> Unit) { content() }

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
    // L7: rounded up, so a new 15-minute timer says 15 and the last minute says 1; a timer that has run out says nothing.
    SleepMode.Deadline -> (sleep.deadlineMs - now).takeIf { it > 0 }?.let { "${(it + 59_999L) / 60_000L} min" }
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
    /** Hidden start-up warm-up pass ([RiffPlayerGhost]): never steals focus, handles keys, polls format or fetches animated covers. */
    ghost: Boolean = false,
    /** False once the player begins closing so animated covers and the living shader clock pause immediately during exit. */
    open: Boolean = true,
    /** False while the kept player is parked off-window between sessions: suppresses semantics, focus, timers and decoders. */
    active: Boolean = true,
    /** Stable window origin from [RiffPlayerHost] so frame 0 of an open from off-window parking has exact bar coordinates. */
    hostOrigin: Offset? = null,
) {
    if (state.track.id.isBlank()) return
    // Owner, 22 November 2026: the format line says what is playing, as on the phone. The engine knows it a moment
    // after a song opens, so the player asks until it has this entry's line.
    val known = state.formatLine != null
    LaunchedEffect(ghost, active, state.entryId, known) {
        if (ghost || !active || known || state.entryId == null) return@LaunchedEffect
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
    val fallbackProgress = rememberUpdatedState(progress)
    val activeProgress = progressState ?: fallbackProgress
    // M23/M24: reduced motion is a plain cross-fade; otherwise read progress only in draw/graphicsLayer for 120fps.
    val carry: () -> Float = { if (motion.reduced) 1f else activeProgress.value.coerceIn(0f, 1f) }
    // Passed down as a State so crossing 0.995f never recomposes RiffFullPlayer or its controls column.
    val settledState = remember(motion.reduced, activeProgress) {
        derivedStateOf { motion.reduced || activeProgress.value >= 0.995f }
    }
    // T5.1/T5.2: the animated cover is silent, 30 fps, and read in draw phase. On desktop's split player the animated
    // cover fills only the left pane while the living colour swirl remains visible behind the right controls, so the
    // living backdrop stays consistently visible across both play and pause (no throbbing pulse; owner #1/#6/#8).
    // Pause both frame clocks the instant the player begins closing (open == false) without reading settledState
    // in RiffFullPlayer's scope, so crossing 0.995f never recomposes RiffFullPlayer or its controls column.
    val windowActive = LocalWindowVisible.current
    val animatedCover = rememberAnimatedCoverView(
        state.track,
        enabled = !ghost && active && state.animatedCovers && state.remoteName == null && state.track.id.isNotBlank(),
        wifiOnly = state.animatedCoversWifiOnly,
        playing = !ghost && active && windowActive && state.playing && open,
        ready = settledState,
    )
    val living = rememberLivingBackdropState(
        enabled = state.livingBackdrop,
        playing = active && windowActive && state.playing && open,
        videoAlpha = { 0f },
        pulse = { 0f },
    )
    val repoArtworkColor by rememberArtworkColour(state.track)
    val resolvedDominant = preparedBackdrop?.dominantColor ?: repoArtworkColor
    val livingDeck = remember(preparedBackdrop, state.track) {
        preparedBackdrop?.deckMesh?.takeIf { it.size >= BACKDROP_GRID * BACKDROP_GRID }
            ?: state.track.deckMesh
    }
    LaunchedEffect(livingDeck) { living.setTargetAnchors(quadrantAnchors(livingDeck)) }
    val targetTone = resolvedDominant.readableTone()
    val toneState = animateColorAsState(
        targetTone,
        GlassMotion.timed(GlassMotion.artworkMs, motion), label = "player tone",
    )
    val barArtwork = LocalPlayerBarArtwork.current.value
    val density = LocalDensity.current
    val focus = remember { FocusRequester() }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var square by remember { mutableStateOf(Rect.Zero) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf(Rect.Zero) }
    var devicesOpen by remember { mutableStateOf(false) }
    var outputAnchor by remember { mutableStateOf(Rect.Zero) }
    var addingTo by remember { mutableStateOf(false) }
    if (!ghost) {
        LaunchedEffect(open, active) {
            if (open && active) focus.requestFocus()
        }
        LaunchedEffect(active) {
            if (!active) {
                menuOpen = false
                devicesOpen = false
                addingTo = false
            }
        }
    }

    // Owner fix 4 + 24 Nov 2026: the player provides its own backdrop for the ENTIRE overlay — including popups,
    // menus, tool dialogs, and glass controls inside them — so nothing over Full Player ever bends the Home screen.
    CompositionLocalProvider(
        LocalPageTint provides targetTone,
        LocalRiffBackdrop provides overlayBackdrop,
        LocalPageBackdrop provides overlayBackdrop,
    ) {
        val rootModifier = if (ghost || !active) {
            modifier.fillMaxSize().clearAndSetSemantics {}
                .focusProperties { canFocus = false; onEnter = { cancelFocusChange() } }
                .focusGroup()
        } else {
            modifier.fillMaxSize().blockInputBehind().onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) { onClose(); true } else false
            }.focusRequester(focus).focusable()
        }
        Box(rootModifier) {
            BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned {
                if (hostOrigin == null && (ghost || active)) rootOrigin = it.boundsInWindow().topLeft
            }) {
                val effectiveRootOrigin = hostOrigin ?: rootOrigin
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
                val from = (barArtwork ?: square).translate(-effectiveRootOrigin)
                val squarePx = with(density) { squareSize.toPx() }
                val coverHeightPx = with(density) { coverHeight.toPx() }
                val targetTopLeft = if (stacked) Offset((with(density) { maxWidth.toPx() } - squarePx) / 2f,
                    with(density) { RiffImmersive.sidePad.toPx() }) else Offset.Zero
                val targetRect = Rect(targetTopLeft, Size(squarePx, coverHeightPx))
                val arcLiftPx = with(density) { RiffImmersive.handoffArcLift.toPx() }
                val barCornerPx = with(density) { RiffPlayerBar.artworkCorner.toPx() }
                val canMorphCover = !motion.reduced && from.width > 1f && from.height > 1f && targetRect.width > 1f && targetRect.height > 1f
                // kyantBackdropSource is a no-op when kyantReaders == 0 (no liquid glass on desktop); keeping it
                // un-gated avoids recomposing RiffFullPlayer when the open transition settles.
                Box(Modifier.matchParentSize().kyantBackdropSource(overlayBackdrop)) {
                    val splitPx = squarePx.takeUnless { stacked }
                    Box(Modifier.matchParentSize().playerUnifiedBackdrop(toneState, blurredArtwork, coverOpacity, splitPx, edgeLight, carry, living))
                    if (!compactStacked) {
                    // The square's final place, reported by an invisible spacer, for the morph's target and the fade.
                    Box(Modifier.offset { IntOffset(targetTopLeft.x.roundToInt(), targetTopLeft.y.roundToInt()) }
                        .size(squareSize, coverHeight).onGloballyPositioned { if (ghost || active) square = it.boundsInWindow() })
                    Box(Modifier.offset { IntOffset(targetTopLeft.x.roundToInt(), targetTopLeft.y.roundToInt()) }
                        .size(squareSize, coverHeight)
                        .graphicsLayer {
                            val t = carry()
                            if (canMorphCover) {
                                val shown = playerArtworkRect(from, targetRect, t)
                                val arc = kotlin.math.sin(t * kotlin.math.PI).toFloat()
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                                translationX = shown.left - targetTopLeft.x
                                translationY = shown.top - targetTopLeft.y - arc * arcLiftPx
                                scaleX = (shown.width / targetRect.width).coerceAtLeast(0.01f)
                                scaleY = (shown.height / targetRect.height).coerceAtLeast(0.01f)
                            }
                        }
                        .semantics { contentDescription = "Player artwork" }
                        .playerCoverWithEdgeFade(
                            artwork = artwork,
                            coverOpacity = coverOpacity,
                            placeholder = targetTone,
                            animatedFrame = animatedCover.frame,
                            animatedAlpha = animatedCover.alpha,
                            edgeFadeStrength = {
                                when {
                                    stacked -> 0f
                                    motion.reduced -> 1f
                                    else -> motionRamp(carry(), 0.60f, 1f)
                                }
                            },
                            flightScaleX = {
                                if (!canMorphCover) RiffOpacity.opaque
                                else (playerArtworkRect(from, targetRect, carry()).width / targetRect.width).coerceAtLeast(0.01f)
                            },
                            flightScaleY = {
                                if (!canMorphCover) RiffOpacity.opaque
                                else (playerArtworkRect(from, targetRect, carry()).height / targetRect.height).coerceAtLeast(0.01f)
                            },
                            flightCornerRadiusPx = {
                                if (!canMorphCover) 0f
                                else barCornerPx * (1f - motionRamp(carry(), 0.78f, 0.995f))
                            },
                        ))
                    }
                }
                // kyantPageSource is a no-op when pageReaders == 0 (no liquid glass on desktop).
                val cornerButtonAlpha: () -> Float = { motionRamp(carry(), 0.4f, 0.92f) }
                Box(Modifier.matchParentSize().kyantPageSource(overlayBackdrop)) {
                // The ⌄ close button at (38, 34), 48 dp circle (`10-player.html .close`).
                Box(Modifier.offset { IntOffset(with(density) { RiffRedesignPlayer.closeLeft.toPx() }.roundToInt(),
                        with(density) { RiffRedesignPlayer.cornerTop.toPx() }.roundToInt()) }
                    .playerFlightFadeAndRise(motion.reduced, cornerButtonAlpha)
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
                            .playerFlightFadeAndRise(motion.reduced, cornerButtonAlpha),
                    )
                }
                // Mini-player button at top-right (end = 40, top = 34), 48 dp circle (`10-player.html .minip`).
                Box(Modifier.align(Alignment.TopEnd)
                    .padding(top = RiffRedesignPlayer.cornerTop, end = RiffRedesignPlayer.miniRight)
                    .playerFlightFadeAndRise(motion.reduced, cornerButtonAlpha)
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
                            panel = panel, onPanel = onPanel, controlsWidth = controlsWidth, artwork = artwork, partnerPosition = partnerPosition, onClose = onClose, settledState = settledState, stacked = true)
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
                                heightShare = RiffImmersive.controlsHeightShare, settledState = settledState, stacked = false)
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
        PlayerSongMenuRows(song, dispatch, remoteName, effectiveSleepText, effectiveShowStats, copyLink, onDismissMenu, onNavigateAway,
            onSheet = { sheet = it }, onAddTo = { menuAddingTo = true })
    }
    if (menuAddingTo || externalAddingTo) {
        PlaylistChooser(song, onDismiss = { menuAddingTo = false; onDismissExternalAddingTo() }, dispatch = dispatch)
    }
    sheet?.let { which ->
        val title = playerSheetTitle(which)
        val dialogWidth = when (which) {
            "sleep", "speed" -> RiffToolDialog.compactWidth
            "eq" -> RiffToolDialog.equalizerWidth
            else -> RiffToolDialog.wideWidth
        }
        RiffGlassPopup(expanded = true, onDismissRequest = { sheet = null }, anchor = null, veil = true,
            width = dialogWidth, paneTitle = title) {
            PlayerSheetBody(which, song, remoteName, dispatch)
        }
    }
}

internal fun playerSheetTitle(which: String): String = when (which) {
    "sleep" -> "Sleep timer"
    "speed" -> "Playback speed"
    "eq" -> "Equalizer"
    "about" -> "About this song"
    "stats" -> "Stats for nerds"
    else -> "Player"
}

/** What one of the player menu's dialogs shows; the mini player's menu window shows the same inside itself. */
@Composable
internal fun PlayerSheetBody(which: String, song: SongItem, remoteName: String?, dispatch: HostCommandSink) {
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

/** The player menu's rows, in the full player's pop-up and in the mini player's own menu window (H6). */
@Composable
internal fun PlayerSongMenuRows(
    song: SongItem, dispatch: HostCommandSink, remoteName: String?, sleepText: String?, showStats: Boolean, copyLink: (String) -> Unit,
    onDismissMenu: () -> Unit, onNavigateAway: () -> Unit, onSheet: (String) -> Unit, onAddTo: () -> Unit,
) {
    val host = LocalDesktopHost.current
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
    RiffGlassMenuRow(if (sleepText != null) "Sleep timer · $sleepText" else "Sleep timer",
        RiffIcons.Timer, compact = true) { onDismissMenu(); onSheet("sleep") }
    if (remoteName == null) {
        RiffGlassMenuRow("Playback speed", RiffIcons.Play, compact = true) { onDismissMenu(); onSheet("speed") }
        RiffGlassMenuRow("Sing", RiffIcons.Sing, compact = true) { onDismissMenu(); dispatch(DesktopCommand.OpenSing) }
        RiffGlassMenuRow("Equalizer", RiffIcons.GraphicEq, compact = true) { onDismissMenu(); onSheet("eq") }
    }
    RiffMenuGroupLabel("This song", compact = true)
    RiffGlassMenuRow("Add to playlist", RiffIcons.Add, compact = true) { onDismissMenu(); onAddTo() }
    RiffGlassMenuRow("View artist", RiffIcons.Podcasts, enabled = song.artist.isNotBlank(), compact = true) {
        onDismissMenu(); onNavigateAway()
        dispatch(DesktopCommand.OpenArtistDetail(song.artistId ?: "artist:${song.artist}"))
    }
    RiffGlassMenuRow("View album", RiffIcons.Library, enabled = song.album.isNotBlank(), compact = true) {
        onDismissMenu(); onNavigateAway()
        dispatch(DesktopCommand.OpenAlbumDetail(song.albumId ?: "album:${song.album}:${song.artist}"))
    }
    RiffGlassMenuRow("About this song", RiffIcons.Open, compact = true) {
        onDismissMenu(); onSheet("about")
    }
    RiffGlassMenuRow("Share YouTube Music link", RiffIcons.Share,
        enabled = videoId != null, compact = true) {
        onDismissMenu()
        videoId?.let { id ->
            songShareText(song.title, song.artist, id, false)?.let(copyLink)
        }
    }
    if (remoteName == null && showStats) RiffGlassMenuRow("Stats for nerds", RiffIcons.Info, compact = true) {
        onDismissMenu(); onSheet("stats"); dispatch(DesktopCommand.RefreshDiagnostics)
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

/**
 * Applies flight fade + rise and skips RenderNode/saveLayer completely when fully transparent.
 * When [stableOffscreen] is true, the layer keeps [CompositingStrategy.Offscreen] at full opacity too so its child
 * tree compiles once against the offscreen RGBA render target instead of compiling a second set of Direct3D12 PSOs
 * when transitioning between flight and settled opacity.
 */
private fun Modifier.playerFlightFadeAndRise(
    reduced: Boolean,
    alphaAt: () -> Float,
    risePx: Float = 0f,
    stableOffscreen: Boolean = false,
): Modifier = this
    .graphicsLayer {
        if (reduced) {
            alpha = RiffOpacity.opaque
            translationY = 0f
        } else {
            val shown = alphaAt().coerceIn(0f, 1f)
            if (stableOffscreen) compositingStrategy = CompositingStrategy.Offscreen
            alpha = shown
            if (risePx != 0f) translationY = (1f - shown) * risePx
        }
    }
    .drawWithContent {
        if (reduced || alphaAt() > 0.001f) drawContent()
    }

/** Reads [settledState] in its own scope so crossing 0.995f never recomposes the player's controls column. */
@Composable
private fun TurntableSettledStage(
    track: SongItem, artwork: ImageBitmap?, shape: com.musicglass.desktop.automix.SongShape?,
    playing: Boolean, saved: Boolean, position: State<Long>,
    partner: BlendPartner?, partnerPosition: State<Long>,
    onSeek: (Long) -> Unit, onTogglePlay: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onLike: () -> Unit,
    settledState: State<Boolean>,
    flightAlpha: () -> Float = { RiffOpacity.opaque },
) {
    TurntableStage(
        track, artwork, shape, playing, saved, position,
        partner, partnerPosition, onSeek, onTogglePlay, onNext, onPrevious, onLike,
        Modifier.fillMaxSize(), animating = !settledState.value, flightAlpha = flightAlpha,
    )
}

/** The panels worth keeping: each took its heaviest frame just as its animation began, every time it was opened. */
private val KEPT_PLAYER_PANELS = setOf(PlayerPanel.Controls, PlayerPanel.Queue, PlayerPanel.Lyrics)
private const val PANEL_GONE = 0.004f

/**
 * A10 (23 December 2026): a panel is built when it is first opened and then kept, out of sight, so opening it again only moves
 * and fades it. What is out of sight is neither placed nor drawn, takes no clicks, keys or focus, and all but the lyrics (which
 * must be at the right line when they return) are given a clock that stands still.
 */
@Composable
internal fun KeptPlayerPanels(panel: PlayerPanel, position: State<Long>, content: @Composable (PlayerPanel, State<Long>) -> Unit) {
    val motion = LocalMotionPolicy.current
    val built = remember { androidx.compose.runtime.mutableStateListOf(panel) }
    if (panel !in built) androidx.compose.runtime.SideEffect { if (panel !in built) built += panel }
    val came = remember { arrayOf(panel) }
    // Where the panel that arrives comes from: below for one opened over the controls, above for the controls themselves,
    // and from its own side between two others.
    val from = remember(panel) {
        val last = came[0]
        came[0] = panel
        when {
            last == PlayerPanel.Controls -> androidx.compose.ui.geometry.Offset(0f, 1f)
            panel == PlayerPanel.Controls -> androidx.compose.ui.geometry.Offset(0f, -1f)
            else -> androidx.compose.ui.geometry.Offset(if (panel == PlayerPanel.Queue) 1f else -1f, 0f)
        }
    }
    Box(Modifier.fillMaxSize()) {
        (if (panel in built) built.toList() else built + panel).forEach { each ->
            androidx.compose.runtime.key(each) {
                val shown = each == panel
                val shownNow = androidx.compose.runtime.rememberUpdatedState(shown)
                val fade = remember { androidx.compose.animation.core.Animatable(if (shown && built.size == 1) 1f else 0f) }
                LaunchedEffect(shown, motion.reduced) {
                    when {
                        motion.reduced -> fade.snapTo(if (shown) 1f else 0f)
                        shown -> fade.animateTo(1f, GlassMotion.timed(GlassMotion.screenMs, motion))
                        else -> fade.animateTo(0f, GlassMotion.leaving(GlassMotion.pageOutMs, motion))
                    }
                    if (!shown && each !in KEPT_PLAYER_PANELS) built -= each
                }
                val inSight = remember { androidx.compose.runtime.derivedStateOf { shownNow.value || fade.value > PANEL_GONE } }
                val clock = remember(position) {
                    val held = longArrayOf(position.value)
                    androidx.compose.runtime.derivedStateOf {
                        if (shownNow.value || each == PlayerPanel.Lyrics) held[0] = position.value
                        held[0]
                    }
                }
                CompositionLocalProvider(LocalPageHidden provides !shown) {
                    Box(
                        Modifier
                            .zIndex(if (shown) 1f else 0f)
                            .fillMaxSize()
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) { if (inSight.value) placeable.place(0, 0) }
                            }
                            .graphicsLayer {
                                val p = if (motion.reduced) (if (shownNow.value) 1f else 0f) else fade.value
                                alpha = p
                                if (p < 1f) {
                                    val side = if (shownNow.value) 1f else -RiffMotionTokens.pageLeaveShare
                                    translationX = ((1f - p) * from.x * side * size.width * RiffMotionTokens.pageSlideFraction).roundToInt().toFloat()
                                    translationY = ((1f - p) * from.y * side * size.height * RiffMotionTokens.pageSlideFraction).roundToInt().toFloat()
                                }
                            }
                            .then(
                                if (shown) Modifier
                                else Modifier.clearAndSetSemantics {}.focusProperties { onEnter = { cancelFocusChange() } }.focusGroup(),
                            ),
                    ) { content(each, clock) }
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
    settledState: State<Boolean> = remember { mutableStateOf(true) },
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
    @Composable fun controlsGroups(position: State<Long>) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val tallSplit = !stacked && maxHeight >= RiffRedesignPlayer.tallBreakpoint && maxWidth >= RiffRedesignPlayer.ctlWidth
            val partner = state.partner?.let { it.copy(artwork = it.artwork ?: rememberTrackArtworkBitmap(it.song)) }
            val turntableFlightAlpha: () -> Float = {
                if (motion.reduced) RiffOpacity.opaque else motionRamp(carry(), RiffTurntable.riseStart, 0.92f)
            }
            val controlsFlightAlpha: () -> Float = { motionRamp(carry(), 0.22f, 0.92f) }
            if (tallSplit) {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = RiffRedesignPlayer.deckTurntableBoxTop)
                            .height(RiffRedesignPlayer.deckTurntableBoxHeight)
                            .offset(x = RiffRedesignPlayer.deckTurntableBoxOffsetX)
                            .graphicsLayer {
                                translationY = if (motion.reduced) 0f else (1f - turntableFlightAlpha()) * rise * 0.6f
                            },
                    ) {
                        TurntableSettledStage(
                            state.track, artwork, effectiveShape, state.playing, state.saved, position,
                            partner, partnerPosition, onSeek, onTogglePlay, onNext, onPrevious, onLike,
                            settledState, flightAlpha = turntableFlightAlpha,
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
                        settled = true,
                        compact = false,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = RiffRedesignPlayer.ctlTop)
                            .width(RiffRedesignPlayer.ctlWidth)
                            .playerFlightFadeAndRise(motion.reduced, controlsFlightAlpha, rise, stableOffscreen = true),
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
                                    translationY = if (motion.reduced) 0f else (1f - turntableFlightAlpha()) * rise * 0.6f
                                },
                        ) {
                            TurntableSettledStage(
                                state.track, artwork, effectiveShape, state.playing, state.saved, position,
                                partner, partnerPosition, onSeek, onTogglePlay, onNext, onPrevious, onLike,
                                settledState, flightAlpha = turntableFlightAlpha,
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
                        settled = true,
                        compact = true,
                        modifier = Modifier
                            .widthIn(max = RiffRedesignPlayer.ctlWidth)
                            .fillMaxWidth()
                            .playerFlightFadeAndRise(motion.reduced, controlsFlightAlpha, rise, stableOffscreen = true),
                    )
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            KeptPlayerPanels(panel, position) { shown, position ->
                when (shown) {
                    PlayerPanel.Controls -> controlsGroups(position)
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
 * Devices and Windows sound outputs: one-tap rows for This PC and each linked phone (Gemini's Wi-Fi sync concept,
 * owner, 10 December 2026, replacing the 24 November switcher and slide-to-move bar), Project lyrics, and the local
 * Windows audio endpoints.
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
            // Gemini concept, change 4 (owner, 10 December 2026): one tap on a device moves the music there or takes
            // control of it, in place of the device switcher and the slide-to-move bar.
            val remote = snapshot?.remoteTargetPeerId?.takeIf { id -> phones.any { it.id == id } }
            val remoteNow = remote?.let { wifi?.nowPlayingFor(it) }
            val pcSong = snapshot?.currentTrack?.takeIf { it.id.isNotBlank() }
            val pcCanMove = pcSong?.toSyncSong() != null
            RiffMenuGroupLabel("Listen on", compact = true)
            RiffGlassMenuRow("This PC", if (remote == null) RiffIcons.Check else RiffIcons.Computer,
                detail = if (remote != null && remoteNow != null) "Bring the music here" else null, compact = true) {
                onDismiss()
                if (remote != null && remoteNow != null) {
                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.SendRemote(remote, RemoteCommand.RequestHandoff)))
                } else {
                    dispatch(DesktopCommand.SetRemoteTarget(null))
                }
            }
            phones.forEach { phone ->
                val now = wifi?.nowPlayingFor(phone.id)
                val controlling = remote == phone.id
                val moves = remote == null && pcCanMove
                val detail = when {
                    moves -> "Move the music there"
                    controlling -> "Controlling"
                    now != null -> (if (now.playing) "Playing \u00b7 " else "Paused \u00b7 ") + now.title
                    else -> "Linked"
                }
                RiffGlassMenuRow(phone.name, if (controlling) RiffIcons.Check else RiffIcons.Phone, detail = detail,
                    enabled = moves || controlling || now?.phoneTrack() != null, compact = true) {
                    onDismiss()
                    if (moves) dispatch(DesktopCommand.WifiSync(WifiSyncAction.HandOffToPhone(phone.id)))
                    else dispatch(DesktopCommand.SetRemoteTarget(phone.id))
                }
            }
            val lyricsPhone = phones.first()
            if (pcCanMove && remote == null) {
                RiffGlassMenuRow("Project lyrics", RiffIcons.Lyrics, detail = lyricsPhone.name, compact = true) {
                    onDismiss()
                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.ProjectLyricsToPhone(lyricsPhone.id)))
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
    val activePresent = open || present
    val progress = remember { Animatable(if (open) 1f else 0f) }
    val barArtwork = remember { mutableStateOf<Rect?>(null) }
    var hostOrigin by remember { mutableStateOf<Offset?>(null) }
    val projected = snapshot.projectedPhoneOutput()?.takeIf { snapshot.playerPanel == PlayerPanel.Lyrics }
    val output = projected ?: snapshot.remotePhoneOutput()
    val playerPosition = rememberRemotePhonePosition(output, snapshot.remoteSeek, position)
    val ownTrack = snapshot.currentTrack.takeIf { output == null && projected == null }
    val isLivePlayer = ownTrack?.isLive == true
    val isEpisodeOrVideoPlayer = !isLivePlayer && (ownTrack?.isEpisode == true || ownTrack?.isVideo == true)
    val activeTrack = output?.track ?: snapshot.currentTrack
    val usesSongPlayer = !isLivePlayer && !isEpisodeOrVideoPlayer && activeTrack.id.isNotBlank()
    var songPlayerWarm by remember { mutableStateOf(open && usesSongPlayer) }
    if (activePresent && inMain && usesSongPlayer && !songPlayerWarm) songPlayerWarm = true
    // Share the actual cover and its preparation across opens, including when an open races the decode.
    val playerTrack = activeTrack.takeIf { inMain && it.id.isNotBlank() }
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
    // Pre-mount the kept RiffFullPlayer off-window right after RiffPlayerGhost finishes so even the session's first
    // click starts animating immediately with zero composition or Paragraph.layout spike.
    LaunchedEffect(inMain, usesSongPlayer) {
        if (!inMain || !usesSongPlayer || songPlayerWarm) return@LaunchedEffect
        PlayerGhostDraw.finishedFlow.first { it }
        if (inMain && usesSongPlayer && !songPlayerWarm) {
            songPlayerWarm = true
        }
    }
    val latestSongAlreadyWarm by rememberUpdatedState(songPlayerWarm && inMain && usesSongPlayer)
    LaunchedEffect(open, inMain, motion.reduced) {
        if (open) {
            val wasHidden = !present
            val alreadyWarm = latestSongAlreadyWarm
            present = true
            if (motion.reduced) {
                progress.snapTo(1f)
            } else {
                if (wasHidden) {
                    // Owner, 12 December 2026: the session's first open logs its frames (RIFF_FIRST_OPEN player ...).
                    val traceName = when {
                        FirstOpenTrace.first("player") -> "player"
                        FirstOpenTrace.first("player-2") -> "player-2"
                        else -> null
                    }
                    if (traceName != null) {
                        launch { FirstOpenTrace.frames(traceName) }
                        if (FirstOpenTrace.samplingEnabled) {
                            launch {
                                val t0 = System.nanoTime()
                                var prev = t0
                                var idx = 0
                                while (System.nanoTime() - t0 < 2_500_000_000L) {
                                    withFrameNanos {}
                                    val now = System.nanoTime()
                                    val dt = (now - prev) / 1_000_000L
                                    val el = (now - t0) / 1_000_000L
                                    val p = progress.value
                                    val tt = motionRamp(p, RiffTurntable.riseStart, 0.92f)
                                    val btn = motionRamp(p, 0.4f, 0.92f)
                                    val fade = motionRamp(p, 0.60f, 1f)
                                    if (dt >= 40L || idx < 12) {
                                        System.err.println(
                                            "RIFF_PLAYER_FRAME $traceName #$idx el=${el}ms dt=${dt}ms p=%.3f tt=%.2f btn=%.2f fade=%.2f clip=%s"
                                                .format(java.util.Locale.US, p, tt, btn, fade, false),
                                        )
                                    }
                                    idx++
                                    prev = now
                                }
                            }
                        }
                    }
                    progress.snapTo(0f)
                    if (!alreadyWarm) {
                        withFrameNanos {}
                    }
                }
                progress.animateTo(1f, GlassMotion.player(open = true, motion))
            }
        } else if (!inMain) {
            progress.snapTo(0f)
            present = false
        } else if (present) {
            if (FirstOpenTrace.first("player-close")) launch { FirstOpenTrace.frames("player-close") }
            if (motion.reduced) progress.snapTo(0f) else progress.animateTo(0f, GlassMotion.player(open = false, motion))
            present = false
        }
    }
    val presentState = rememberUpdatedState(activePresent && inMain)
    val coverState = remember(progress) { derivedStateOf { if (presentState.value) progress.value else 0f } }
    // G14 (23 December 2026): a song giving way to an episode or a station (or back) cross-fades. The incoming episode or
    // room fades in over the song player, which holds its last song meanwhile; an outgoing one is drawn as it last looked.
    val otherKind = when { !activePresent || !inMain -> 0; isLivePlayer -> 1; isEpisodeOrVideoPlayer -> 2; else -> 0 }
    val songShowing = activePresent && inMain && usesSongPlayer
    val swap = remember { PlayerSwap(otherKind) }
    swap.turnTo(otherKind, animate = present && !motion.reduced)
    LaunchedEffect(swap.run) {
        if (swap.run == 0) return@LaunchedEffect
        androidx.compose.animation.core.animate(0f, 1f, animationSpec = GlassMotion.timed(GlassMotion.selectionMs, motion)) { value, _ ->
            if (swap.songUnder) swap.entering = value
            swap.leavingAlpha = 1f - value
        }
        swap.settle()
    }
    androidx.compose.runtime.SideEffect { swap.songWasUp = songShowing || swap.songUnder }
    val otherPictures = listOf(rememberGraphicsLayer(), rememberGraphicsLayer())
    val songUnder = swap.songUnder && activePresent && inMain && !usesSongPlayer
    val songOverlayActive = songShowing || songUnder
    val songOverlayActiveState = rememberUpdatedState(songOverlayActive)
    // G15: whichever player is up covers the page once it is fully open, so the page behind is not drawn.
    val playerCoversState = rememberUpdatedState(songOverlayActive || otherKind != 0)
    val songOverlayOpaque = remember(coverState) {
        derivedStateOf { playerCoversState.value && coverState.value >= 0.999f }
    }
    if (coverOut != null) {
        LaunchedEffect(coverOut, coverState) {
            snapshotFlow { coverState.value }.collect { coverOut.floatValue = it }
        }
    }
    // Keep the underlying workspace completely static during the player open/close flight (never wrap the entire
    // shell in a translucent graphicsLayer, which forces a full-window offscreen FBO re-rasterization on every frame),
    // and skip drawing the workspace once the opaque song overlay completely covers it.
    CompositionLocalProvider(LocalPlayerBarArtwork provides barArtwork, LocalPlayerCover provides coverState) {
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { hostOrigin = it.boundsInWindow().topLeft }
                .drawWithContent { if (!songOverlayOpaque.value) drawContent() },
        ) {
            PlayerHostContent(content)
        }
        val mountSongOverlay = inMain && (usesSongPlayer || songUnder) && (songOverlayActive || songPlayerWarm)
        if (mountSongOverlay) {
            val shape = rememberSongShape(
                snapshot.currentTrack.takeIf { output == null },
                active = songOverlayActive && snapshot.isPlaying,
            )
            val entries = snapshot.queueEntries
            val partnerEntry = if (songOverlayActive) {
                snapshot.secondaryEntryId?.takeIf { it != snapshot.currentEntryId }
                    ?.let { id -> entries.firstOrNull { it.queueId == id } }
            } else null
            val partnerShape = rememberSongShape(partnerEntry?.song, active = songOverlayActive && snapshot.isPlaying)
            val partner = partnerEntry?.takeIf { output == null }?.let { entry ->
                BlendPartner(entry.song, entries.indexOf(entry) > entries.indexOfFirst { it.queueId == snapshot.currentEntryId },
                    partnerShape, blendLengthMs = snapshot.blendLengthMs.toLong())
            }
            val clock = LocalDesktopHost.current?.clock?.collectAsState()
            val partnerPosition = remember(clock) {
                derivedStateOf { if (songOverlayActiveState.value) clock?.value?.secondaryPositionMs ?: 0L else 0L }
            }
            val gatedPlayerPosition = remember(playerPosition) {
                val held = longArrayOf(0L)
                derivedStateOf {
                    if (songOverlayActiveState.value) playerPosition.value.also { held[0] = it } else held[0]
                }
            }
            val heldSongState = remember { arrayOfNulls<FullPlayerState>(1) }
            val songState = if ((!songUnder || heldSongState[0] == null) &&
                (songOverlayActive || heldSongState[0] == null || heldSongState[0]!!.track.id != activeTrack.id)) {
                fullPlayerState(snapshot, null, includeProjected = true)
                    .copy(shape = shape, partner = partner)
                    .also { heldSongState[0] = it }
            } else {
                heldSongState[0]!!
            }
            val heldPanel = remember { arrayOf(snapshot.playerPanel) }
            val heldArtwork = remember { arrayOf(preparedArtwork) }
            if (!songUnder) heldArtwork[0] = preparedArtwork
            val shownPanel = if (songOverlayActive) snapshot.playerPanel.also { heldPanel[0] = it } else heldPanel[0]
            Layout(
                content = {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .drawWithContent { if (songOverlayActiveState.value) drawContent() },
                    ) {
                        RiffFullPlayer(
                            state = songState, position = gatedPlayerPosition,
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
                            modifier = modifier, panel = shownPanel,
                            onPanel = { dispatch(DesktopCommand.SetPlayerPanel(it)) },
                            overlayBackdrop = overlayBackdrop, preparedArtwork = heldArtwork[0],
                            open = open, active = songOverlayActive, hostOrigin = hostOrigin,
                        )
                    }
                },
            ) { measurables, constraints ->
                val placeable = measurables.first().measure(constraints)
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val x = if (songOverlayActiveState.value) 0 else constraints.maxWidth + placeable.width
                    placeable.placeRelative(x, 0)
                }
            }
        }
        if (activePresent && inMain && !usesSongPlayer) {
            // Owner, 9 December 2026: as on the phone (RiffApp's inRoom / inEpisode), a live station plays in its
            // room and an episode in the episode player; a phone's output keeps the song player.
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = swap.entering }.drawWithContent {
                val picture = otherPictures[otherKind.coerceAtLeast(1) - 1]
                picture.record { this@drawWithContent.drawContent() }
                drawLayer(picture)
            }) {
                if (isLivePlayer) LiveRadioPlayer(snapshot, dispatch, modifier.graphicsLayer { alpha = progress.value })
                else if (isEpisodeOrVideoPlayer) EpisodePlayerRedesign(snapshot, playerPosition, { progress.value }, dispatch, modifier, watchFirst = ownTrack?.isVideo == true)
            }
        }
        // The one that just left, as it last looked, fading over whatever took its place.
        if (activePresent && inMain && swap.leaving != 0) Box(Modifier.fillMaxSize().graphicsLayer { alpha = swap.leavingAlpha }.drawBehind {
            drawLayer(otherPictures[swap.leaving - 1])
        })
        if (inMain) {
            val activeBackdrop = if (activePresent) overlayBackdrop else LocalRiffBackdrop.current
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

/**
 * G14: which of the two other players (1 a live station's room, 2 the episode player; 0 neither) is up, and the short
 * cross-fade between them and the song player.
 */
@androidx.compose.runtime.Stable
internal class PlayerSwap(private var kind: Int) {
    var entering by mutableFloatStateOf(1f)
    var leavingAlpha by mutableFloatStateOf(0f)
    var leaving by mutableIntStateOf(0)
        private set
    var songUnder by mutableStateOf(false)
        private set
    var run by mutableIntStateOf(0)
        private set
    var songWasUp = false

    fun turnTo(next: Int, animate: Boolean) {
        if (next == kind) return
        val before = kind
        kind = next
        if (!animate) { settle(); return }
        leaving = before
        leavingAlpha = if (before != 0) 1f else 0f
        songUnder = before == 0 && next != 0 && songWasUp
        entering = if (songUnder) 0f else 1f
        run++
    }

    fun settle() { entering = 1f; leavingAlpha = 0f; leaving = 0; songUnder = false }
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

/**
 * Owner, 12 December 2026 ("just focus on making the player even smoother"): the session's first open stalled on the
 * graphics card (Direct3D flushes of 180-840 ms; a second open ran at 20-40 ms a frame). Once per session, a few seconds
 * after start-up, the song player flies in, settles and flies back out here, at full opacity but beneath the window's
 * opaque black backdrop ([com.musicglass.desktop.ui.theme.RiffShellSurface] draws it over this), so that first-time work
 * is done then and nothing shows. A faint copy over the page did not help: drawn into an offscreen layer, it prepared
 * the card for that layer, not for the window. It takes no input and no semantics, and stops when the player opens.
 */
@Composable
internal fun RiffPlayerGhost(snapshot: HostSnapshot, position: State<Long>, dispatch: HostCommandSink, modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current
    val realTrack = snapshot.currentTrack.takeIf { it.id.isNotBlank() && !it.isLive && !it.isEpisode }
    val eligible = snapshot.windowMode == WindowMode.Main && snapshot.remotePhoneOutput() == null &&
        snapshot.projectedPhoneOutput() == null
    val latestOpened by rememberUpdatedState(snapshot.playerOpen)
    var shown by remember { mutableStateOf(false) }
    var precomputedFallback by remember { mutableStateOf<FullPlayerArtwork?>(null) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(eligible, motion.reduced) {
        if (motion.reduced) {
            PlayerGhostDraw.markFinished()
            return@LaunchedEffect
        }
        if (!eligible || !PlayerGhostDraw.pending()) return@LaunchedEffect
        precomputedFallback = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            prewarmTurntableRuntime()
            ghostWarmPlayerArtwork()
        }
        com.musicglass.desktop.StartupTrace.shellReadyFlow.first { it }
        withFrameNanos {}
        if (latestOpened) {
            PlayerGhostDraw.markFinished()
            return@LaunchedEffect
        }
        if (!PlayerGhostDraw.claim()) return@LaunchedEffect
        try {
            // Fast 2-step Direct3D12 PSO prewarm behind RiffShellSurface's opaque black wall:
            // 1) 0.70f runs FIRST: warms mid-flight hero cover SkSL (scaled + SDF corners + edge fade), unified
            //    LivingBackdrop SkSL, immutable Turntable, Close/Mini saveLayer FBOs, and ControlsColumn's permanent
            //    Offscreen RGBA FBO (shared identically with settled state, so ControlsColumn compiles only once!).
            // 2) 1.0f runs SECOND (skipped if user already clicked open): warms only the 2 tiny direct-draw
            //    Close/Mini corner buttons and unscaled cover.
            val logSteps = System.getenv("RIFF_STARTUP_SAMPLER") == "1"
            suspend fun stepFrame(label: String) {
                val t0 = System.nanoTime()
                withFrameNanos {}
                withFrameNanos {}
                if (logSteps) {
                    val ms = (System.nanoTime() - t0) / 1_000_000L
                    System.err.println("RIFF_PLAYER_GHOST step=$label dt=${ms}ms")
                }
            }
            progress.snapTo(0.70f)
            shown = true
            if (FirstOpenTrace.first("ghost")) launch { FirstOpenTrace.frames("ghost") }
            stepFrame("0.70-flight")
            if (!latestOpened) {
                progress.snapTo(1f)
                stepFrame("1.0-settled")
            }
            System.err.println("RIFF_PLAYER_GHOST done")
        } finally {
            shown = false
            PlayerGhostDraw.markFinished()
        }
    }
    if (!shown || !eligible) return
    val realArtwork = realTrack?.let { rememberTrackArtworkBitmap(it) }
    val realBackdrop = rememberPreparedPlayerBackdrop(realArtwork)
    val prepared = remember(realArtwork, realBackdrop, precomputedFallback) {
        if (realArtwork != null && realBackdrop != null) FullPlayerArtwork(realArtwork, realBackdrop)
        else precomputedFallback ?: ghostWarmPlayerArtwork()
    }
    val ghostTrack = realTrack ?: GHOST_WARM_TRACK
    val shape = rememberSongShape(realTrack, active = false)
    val baseGhostState = fullPlayerState(snapshot, null, includeProjected = true)
    val ghostState = baseGhostState.copy(
        track = ghostTrack,
        shape = shape,
        playing = true,
        livingBackdrop = true,
        animatedCovers = false,
        replay = baseGhostState.replay ?: ReplayPeakState(
            entryId = baseGhostState.entryId ?: "ghost",
            scope = ghostTrack.scope,
            trackId = ghostTrack.id,
            positionMs = (ghostTrack.durationMs / 2L).coerceAtLeast(1_000L),
        ),
        formatLine = baseGhostState.formatLine ?: "Opus \u00b7 48.0 kHz \u00b7 Stereo",
    )
    BoxWithConstraints(modifier.fillMaxSize().clearAndSetSemantics {}) {
        // Provide a realistic bottom-bar artwork origin so RiffPlayerGhost actually exercises the scaled + translated
        // flight transform on D3D12 (previously LocalPlayerBarArtwork was null here, leaving scale == 1.0 in ghost).
        val density = LocalDensity.current
        val simulatedBarArtwork = remember(maxWidth, maxHeight, density) {
            with(density) {
                val barArtPx = RiffPlayerBar.artwork.toPx()
                val left = RiffSpace.screenEdge.toPx()
                val bottom = (maxHeight.toPx() - RiffSpace.item.toPx()).coerceAtLeast(barArtPx)
                mutableStateOf<Rect?>(Rect(left, (bottom - barArtPx).coerceAtLeast(0f), left + barArtPx, bottom))
            }
        }
        CompositionLocalProvider(LocalPlayerBarArtwork provides simulatedBarArtwork) {
            RiffFullPlayer(
                state = ghostState, position = position,
                progress = 1f, progressState = progress.asState(), onClose = {}, dispatch = {}, onSeek = {},
                onTogglePlay = {}, onNext = {}, onPrevious = {}, onToggleShuffle = {}, onToggleRepeat = {}, onVolume = {},
                onLike = {}, onLyrics = {}, onQueue = {}, onMiniPlayer = {}, panel = snapshot.playerPanel, onPanel = {},
                preparedArtwork = prepared, ghost = true, open = true)
        }
    }
}

/**
 * Deferred sibling shader primer behind [com.musicglass.desktop.ui.theme.RiffShellSurface]'s opaque black wall:
 * warms secondary-page D3D12 PSOs (Podcasts, Radio, Library, Charts, Settings) only AFTER [RiffPlayerGhost] finishes
 * and the shell is quietly idle on Home with the Full Player closed, so it never delays an immediate player open.
 */
@Composable
internal fun RiffPageShaderPrimer(snapshot: HostSnapshot, modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current
    val eligible = snapshot.windowMode == WindowMode.Main && !motion.reduced
    val latestPlayerOpen by rememberUpdatedState(snapshot.playerOpen)
    val latestRoute by rememberUpdatedState(snapshot.currentRoute)
    var shown by remember { mutableStateOf(false) }
    var sampleImage by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(eligible) {
        if (!eligible || !PageShaderPrimerDraw.pending()) return@LaunchedEffect
        PlayerGhostDraw.finishedFlow.first { it }
        while (true) {
            snapshotFlow { !latestPlayerOpen && latestRoute == WorkspaceRoute.Home }.first { it }
            kotlinx.coroutines.delay(PAGE_PRIMER_IDLE_MS)
            if (!latestPlayerOpen && latestRoute == WorkspaceRoute.Home) break
        }
        if (!PageShaderPrimerDraw.claim()) return@LaunchedEffect
        val fill = RiffColors.raised.toArgb()
        sampleImage = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            opaqueArtworkBitmap(IntArray(PAGE_PRIMER_SIDE * PAGE_PRIMER_SIDE) { fill }, PAGE_PRIMER_SIDE, PAGE_PRIMER_SIDE)
        }
        try {
            shown = true
            withFrameNanos {}
            withFrameNanos {}
        } finally {
            shown = false
            PageShaderPrimerDraw.markFinished()
        }
    }
    if (!shown || !eligible) return
    Box(modifier.fillMaxSize().clearAndSetSemantics {}) {
        GhostPageShaderPrimer(sampleImage)
    }
}

@Composable
private fun GhostPageShaderPrimer(sampleImage: ImageBitmap?) {
    val cardShape = RoundedCornerShape(RiffRedesignShell.coverCorner)
    val sampleState = remember(sampleImage) { mutableStateOf(sampleImage) }
    val fullAlpha = remember { mutableFloatStateOf(RiffOpacity.opaque) }
    val halfAlpha = remember { mutableFloatStateOf(RiffMotionTokens.iconRestAlpha) }
    val skylinePath = remember {
        androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, 36f)
            lineTo(12f, 20f)
            lineTo(24f, 28f)
            lineTo(36f, 12f)
            lineTo(48f, 36f)
            close()
        }
    }
    Row(Modifier.clearAndSetSemantics {}) {
        // A fade-in pass (matching RouteHost kept-page transitions) with vertical/linear gradients.
        Box(
            Modifier
                .size(RiffRedesignPlayer.cornerSize)
                .graphicsLayer {
                    alpha = halfAlpha.floatValue
                }
                .shadow(RiffRedesignPodcasts.epShadow, cardShape)
                .clip(cardShape)
                .background(
                    Brush.verticalGradient(
                        listOf(RiffColors.brandRose, RiffColors.raised, RiffPageColour.podcastsFloor),
                    ),
                )
                .paintTrackArtwork(sampleImage, fullAlpha, RiffColors.raised)
                .animatedCoverFrame(sampleState, fullAlpha),
        )
        Box(
            Modifier
                .size(RiffRedesignPlayer.cornerSize)
                .shadow(RiffRedesignLibrary.frontShadow, cardShape)
                .clip(cardShape)
                .background(Brush.linearGradient(listOf(RiffRedesignLibrary.likedGradStart, RiffRedesignLibrary.likedGradEnd))),
        )
        // Radio skyline path + radial circle glow + rounded-rect radial glow + waveform rounded ticks.
        androidx.compose.foundation.Canvas(
            Modifier
                .size(RiffRedesignPlayer.cornerSize)
                .graphicsLayer {
                    alpha = halfAlpha.floatValue
                },
        ) {
            drawRect(Brush.horizontalGradient(listOf(RiffColors.brandRose, RiffColors.ink)))
            drawRoundRect(
                brush = Brush.radialGradient(listOf(RiffColors.brandRose, Color.Transparent)),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * 0.25f),
            )
            drawCircle(
                brush = Brush.radialGradient(listOf(RiffColors.white, Color.Transparent)),
                radius = size.minDimension * 0.45f,
            )
            drawPath(skylinePath, RiffColors.ink)
            drawRoundRect(
                color = RiffColors.white,
                topLeft = Offset(size.width * 0.2f, size.height * 0.3f),
                size = Size(size.width * 0.15f, size.height * 0.4f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * 0.05f),
            )
        }
        Box(
            Modifier
                .size(RiffRedesignPlayer.cornerSize)
                .shadow(RiffRedesignCharts.artistCoverShadow, CircleShape)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(RiffColors.brandRose, RiffColors.ink))),
        )
        RiffLiquidSwitch(checked = true)
    }
}

private val GHOST_WARM_TRACK = EmptyDesktopTrack.copy(
    id = "ghost-warmup",
    title = "Warmup",
    artist = "Riff",
    album = "Warmup",
    durationMs = 180_000L,
)

/** Once per session: coordinates [RiffPlayerGhost] so [RouteHost] and [ScreenWarmup] never contend with its GPU pass. */
internal object PlayerGhostDraw {
    private val claimed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val completed = kotlinx.coroutines.flow.MutableStateFlow(false)
    val finishedFlow: kotlinx.coroutines.flow.StateFlow<Boolean> = completed
    fun pending(): Boolean = !claimed.get()
    fun claim(): Boolean = claimed.compareAndSet(false, true)
    fun finished(): Boolean = completed.value
    fun markFinished() { completed.value = true }
}

/** Once per session: tracks [RiffPageShaderPrimer] completion after [RiffPlayerGhost]. */
internal object PageShaderPrimerDraw {
    private val claimed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val completed = kotlinx.coroutines.flow.MutableStateFlow(false)
    fun pending(): Boolean = !claimed.get()
    fun claim(): Boolean = claimed.compareAndSet(false, true)
    fun markFinished() { completed.value = true }
}

private const val PAGE_PRIMER_IDLE_MS = 600L
private const val PAGE_PRIMER_SIDE = 16
