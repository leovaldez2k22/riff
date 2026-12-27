package com.musicglass.personal

import androidx.compose.ui.input.pointer.PointerEventPass
import android.content.pm.ActivityInfo
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Shared landscape full-screen video player for Podcasts and Radio (review 3.1, 4.2, 4.3).
 * Forces sensor landscape edge-to-edge with transient system bars and restores orientation on dispose.
 */
/** What the controls of full screen can read and do, for a player that lays them out its own way. */
internal class FullScreenControls(
    val isLive: Boolean, val playing: Boolean, val durationMs: Long, val at: () -> Long, val speed: Float, val behindMs: Long,
    /** Something was touched: the controls stay a while longer. */
    val touched: () -> Unit, val toggle: () -> Unit, val settings: () -> Unit, val chapters: () -> Unit, val lock: () -> Unit, val leave: () -> Unit, val goLive: () -> Unit,
    /** Something is open over the controls: they stay for as long as it is. */
    val busy: (Boolean) -> Unit, val timeline: @Composable () -> Unit,
    /** A finger is moving through the video: only the line and what it points at should show. */
    val scrubbing: Boolean = false,
    /** Moves by that many seconds, back when negative. */
    val skip: (Int) -> Unit = {},
    /** Puts the controls away. */
    val hide: () -> Unit = {},
)

@Composable internal fun FullScreenPlayer(
    title: String,
    subtitle: String,
    isLive: Boolean,
    playback: PlaybackGateway,
    film: EpisodeFilm?,
    chapters: List<Chapter>,
    metered: Boolean = MeteredNetwork.metered(LocalContext.current) || dataSaverOn(LocalContext.current),
    onSoundOnly: () -> Unit,
    onNotice: (String) -> Unit,
    onClose: () -> Unit,
    backSeconds: Int = FS_BACK_SECONDS,
    forwardSeconds: Int = FS_FORWARD_SECONDS,
    slides: FullScreenSlides? = null,
    marks: List<BarMark> = emptyList(),
    /** Stands upright, for a picture taller than wide. */
    upright: Boolean = false,
    /** Turns with the phone, as the rest of Riff does, whichever way it stands now. */
    free: Boolean = false,
    /** False while something else still lies over it: its controls come in once it is seen. */
    seen: Boolean = true,
    controls: (@Composable BoxScope.(FullScreenControls) -> Unit)? = null,
    /** Shows what double taps skipped, in seconds and 0 for nothing, instead of the small words at the side. */
    skipMark: (@Composable BoxScope.(Int) -> Unit)? = null,
    /** Kept by whoever locks the screen from elsewhere too; [unlock] is then the way out, in place of holding the pill. */
    lock: FullScreenLock? = null,
    unlock: (@Composable BoxScope.(onUnlock: () -> Unit) -> Unit)? = null,
    videoContent: @Composable BoxScope.(zoom: VideoZoom) -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val talkBack = remember(context) { context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true }

    var controlsVisible by remember { mutableStateOf(true) }
    val latch = lock ?: remember { FullScreenLock() }
    var locked by latch::on
    var unlockPrompt by latch::asks
    var settingsOpen by remember { mutableStateOf(false) }
    var chaptersOpen by remember { mutableStateOf(false) }
    var outputOpen by remember { mutableStateOf(false) }
    // Pinch zoom (owner, 12 December 2026): fit to 3x, a strong vibration at full screen, one finger moves a zoomed picture.
    val zoom = remember(slides) { VideoZoom(slides?.zoomMost ?: VIDEO_ZOOM_MAX) }
    var pinching by remember { mutableStateOf(false) }
    var zoomPill by remember { mutableStateOf(false) }
    var zoomPillTick by remember { mutableIntStateOf(0) }
    var interactionTick by remember { mutableIntStateOf(0) }

    var scrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableLongStateOf(0L) }
    // Watch: back near where the finger set out, it is held at that very place.
    var snap by remember { mutableStateOf<SeekSnap?>(null) }
    fun snapped(to: Long) = snap?.place(to) { uiHaptic(HapticCue.Threshold) } ?: to
    val at = remember(playback) { { if (scrubbing) scrubMs else playback.positionMs } }
    val buffered = remember(playback) { { playback.bufferedMs } }
    val durationMs by remember(playback, isLive) { derivedStateOf { if (isLive) playback.seekableWindowMs.coerceAtLeast(playback.state.durationMs) else playback.state.durationMs } }
    // Once it is over nothing plays any more, even though the player still wants to.
    val ended by remember(playback) { derivedStateOf { playback.state.playback.status == PlaybackStatus.Ended } }
    val playing by remember(playback) { derivedStateOf { playback.state.wantsPlayback && playback.state.playback.status != PlaybackStatus.Ended } }
    val speed by remember(playback) { derivedStateOf { playback.state.speed } }
    val liveOffsetMs by remember(playback, isLive) { derivedStateOf { if (isLive) playback.liveOffsetMs else 0L } }

    val doubleTap = remember(backSeconds, forwardSeconds) { DoubleTapAccumulator(backSeconds, forwardSeconds) }
    var skipFeedback by remember { mutableIntStateOf(0) }
    var skipJob by remember { mutableStateOf<Job?>(null) }
    // A tap at a side shows or hides the controls at once; a second one takes that back and skips.
    val taps = remember { TapCount(FS_DOUBLE_TAP_MS) }; var before by remember { mutableStateOf(true) }
    fun sideOf(x: Float, wide: Int) = when { x < wide / 3f -> -1; x > wide * 2 / 3f -> 1; else -> 0 }

    // Commit overlay state inside a mutable snapshot so multi-field transitions apply atomically and wake Compose immediately.
    fun commitOverlay(update: () -> Unit) {
        Snapshot.withMutableSnapshot(update)
    }

    BackHandler(enabled = true) {
        when {
            locked -> commitOverlay { unlockPrompt = true }
            settingsOpen -> commitOverlay { settingsOpen = false }
            chaptersOpen -> commitOverlay { chaptersOpen = false }
            else -> onClose()
        }
    }
    val turnedBefore = remember(activity) { activity?.requestedOrientation }
    LaunchedEffect(activity, upright, free) { activity?.requestedOrientation = if (free) ActivityInfo.SCREEN_ORIENTATION_USER else if (upright) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
    DisposableEffect(activity) {
        if (activity == null) return@DisposableEffect onDispose {}
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { turnedBefore?.let { activity.requestedOrientation = it }; bars.show(if (Edition.statusBar) WindowInsetsCompat.Type.systemBars() else WindowInsetsCompat.Type.navigationBars()) }
    }

    // Auto-hide controls after 3 s of playing unless paused, scrubbing, locked, TalkBack, or panel/output picker open.
    val stays = LocalControlsStay.current; val asked = LocalControlsAsked.current; val begun = remember { asked }
    LaunchedEffect(ended) { if (ended && !locked) commitOverlay { controlsVisible = true } }
    LaunchedEffect(asked) { if (asked != begun && !locked) commitOverlay { controlsVisible = true; interactionTick++ } }
    LaunchedEffect(controlsVisible, playing, scrubbing, settingsOpen, chaptersOpen, outputOpen, locked, talkBack, interactionTick, stays) {
        if (stays != null && controlsVisible && playing && !scrubbing && !settingsOpen && !chaptersOpen && !outputOpen && !locked && !talkBack) {
            delay(stays)
            commitOverlay { controlsVisible = false }
        }
    }
    // Re-hide system bars cleanly after closing the audio output picker or system output switcher.
    LaunchedEffect(activity, outputOpen) {
        if (activity != null && !outputOpen) {
            WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                .hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    LaunchedEffect(unlockPrompt) {
        if (unlockPrompt && locked) { delay(FS_HIDE_DELAY_MS); commitOverlay { unlockPrompt = false } }
    }
    // The zoom pill stays while pinching and for the controls' delay after, long enough to tap it back to fit.
    LaunchedEffect(zoomPill, pinching, zoomPillTick) {
        if (zoomPill && !pinching) { delay(FS_HIDE_DELAY_MS); commitOverlay { zoomPill = false } }
    }

    fun seekClamped(targetMs: Long) {
        val clamped = if (isLive) clampLiveSeekMs(targetMs, durationMs) else targetMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
        playback.seekTo(clamped)
    }
    fun skipBy(seconds: Int) {
        interactionTick++
        uiHaptic(if (seconds < 0) HapticCue.SkipBack else HapticCue.Skip)
        seekClamped(at() + seconds * 1000L)
    }
    fun triggerDoubleTap(forward: Boolean) {
        val total = doubleTap.tap(forward, SystemClock.uptimeMillis())
        skipFeedback = total
        skipBy(if (forward) forwardSeconds else -backSeconds)
        skipJob?.cancel()
        skipJob = scope.launch { delay(FS_DOUBLE_TAP_CHAIN_MS); skipFeedback = 0; doubleTap.clear() }
    }

    val fills = slides?.fills == true; val fillAt = zoom.fill
    // The screen turns a moment after this opens: until it lies as the video does, filling it would cut most of the picture
    // away (owner, 24 December). What was filled by itself is filled anew when the screen's size changes.
    val turned = upright || zoom.screen.width > zoom.screen.height; var filled by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(fills, fillAt, turned) { if (fills && turned && fillsWell(fillAt) && (!zoom.zoomed || zoom.scale == filled)) { zoom.fillNow(); filled = zoom.scale } }
    val dragClosePx = with(density) { RiffFullPlayer.dragClose.toPx() }
    // Never let popups over full-screen video record the root SurfaceView into an offscreen frosted GraphicsLayer.
    CompositionLocalProvider(LocalFrostedBackdrop provides null) {
    Box(Modifier.fillMaxSize().background(Color.Black).onSizeChanged { zoom.screen = it.toSize() }.testTag("fs_player")
        // The second tap is taken here, before a button that came up with the first could have it.
        .pointerInput(locked, talkBack) { awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); val side = sideOf(down.position.x, size.width)
            // While a skip stands on the picture each single tap on that half of it goes further (owner, 25 December 2026).
            val chained = skipFeedback != 0 && (down.position.x > size.width / 2f) == (skipFeedback > 0)
            if (locked || talkBack || side == 0 && !chained) return@awaitEachGesture
            val goesOn = !chained && taps.goesOn(down.position, down.uptimeMillis, size.width / 3f); if (!goesOn && !chained) return@awaitEachGesture
            down.consume(); takenTap(down.id, down.position) ?: return@awaitEachGesture
            taps.forget(); if (goesOn) commitOverlay { controlsVisible = before }; triggerDoubleTap(forward = if (chained) skipFeedback > 0 else side > 0)
        } }) {
        videoContent(zoom)

        // Gesture capture layer: single tap, double tap left/right thirds, drag down to leave (at fit size), pinch to
        // zoom, one finger to move a zoomed picture.
        Box(Modifier.fillMaxSize().testTag("fs_gesture_surface")
            .pointerInput(locked, talkBack, isLive, durationMs, slides) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.isConsumed) return@awaitEachGesture
                    val downPos = down.position; var upMs = down.uptimeMillis
                    var draggedDown = 0f
                    var pinched = false
                    var moved = false
                    var slid = false
                    var held = false
                    // A drag that starts on a zoomed picture moves it; only a picture at its fit size can be dragged away.
                    // Where slides do something, a picture that just fills the screen leaves the finger to them.
                    val panning = zoom.zoomed && !(slides != null && zoom.atFill)
                    val centre = Offset(size.width / 2f, size.height / 2f)
                    zoom.holdPx = VIDEO_FILL_HOLD_DP.dp.toPx(); zoom.letGoPx = VIDEO_FILL_LET_GO_DP.dp.toPx()
                    while (true) {
                        // A finger that stays where it came down holds the picture, for a player that does something with that.
                        val waits = slides != null && !held && !moved && !pinched && !panning && !locked && !talkBack
                        val event = if (waits) withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { awaitPointerEvent() } else awaitPointerEvent()
                        if (event == null) { held = true; slides?.hold(true); commitOverlay { controlsVisible = false }; continue }
                        val pressed = event.changes.count { it.pressed }
                        if (!locked && !talkBack && pressed >= 2 && slides?.pinches != false) {
                            val factor = event.calculateZoom()
                            val pan = if (zoom.locked) Offset.Zero else event.calculatePan()
                            // Centroid size is the fingers' mean distance from their middle: twice it is roughly their spread.
                            val spread = 2f * (event.calculateCentroidSize(useCurrent = true) - event.calculateCentroidSize(useCurrent = false))
                            if (factor != 1f || pan != Offset.Zero) {
                                if (!pinched) { pinched = true; pinching = true; zoomPill = true }
                                if (zoom.zoomBy(factor, event.calculateCentroid(useCurrent = true) - centre, pan, spread) && slides?.felt != false) uiHaptic(HapticCue.VideoFullScreen)
                                event.changes.forEach { it.consume() }
                            }
                        } else if (!locked && !talkBack && pressed == 1 && !pinched) {
                            val c = event.changes.first()
                            val delta = c.position - downPos
                            if (delta.getDistance() > viewConfiguration.touchSlop) moved = true
                            if (panning) { if (moved) { zoom.panBy(c.positionChange()); c.consume() } }
                            else if (held) slides?.held(delta)
                            else if (moved && slides?.move(downPos, delta, size.toSize()) == true) { slid = true; c.consume() }
                            else if (!slid && delta.y > 0f && abs(delta.y) > abs(delta.x) * 1.3f) draggedDown = delta.y
                        }
                        if (pressed == 0) { upMs = event.changes.first().uptimeMillis; break }
                    }
                    if (held) slides?.hold(false)
                    if (moved) slides?.end(cancelled = pinched || !slid)
                    if (pinched) {
                        pinching = false
                        if (zoom.settle() && slides?.felt != false) uiHaptic(HapticCue.VideoFullScreen)
                        zoomPillTick++
                        return@awaitEachGesture
                    }
                    if (!locked && !talkBack && !panning && draggedDown >= dragClosePx) { uiHaptic(); onClose(); return@awaitEachGesture }
                    if (moved || held) return@awaitEachGesture
                    if (locked) { commitOverlay { unlockPrompt = true }; return@awaitEachGesture }
                    if (talkBack) { commitOverlay { controlsVisible = !controlsVisible; interactionTick++ }; return@awaitEachGesture }

                    if (sideOf(downPos.x, size.width) == 0) taps.forget() else { before = controlsVisible; taps.tap(downPos, upMs, false) }
                    commitOverlay { controlsVisible = !controlsVisible; interactionTick++ }
                }
            })

        slides?.run { Marks(!controlsVisible) }

        // Growing double-tap total feedback on the left or right third
        if (skipMark != null) skipMark(skipFeedback)
        else if (skipFeedback != 0) {
            val align = if (skipFeedback < 0) Alignment.CenterStart else Alignment.CenterEnd
            val label = if (skipFeedback < 0) string(R.string.fs_skip_back_total, -skipFeedback) else string(R.string.fs_skip_fwd_total, skipFeedback)
            Box(Modifier.align(align).padding(horizontal = RiffFullPlayer.edge).clip(CircleShape).background(RiffFullPlayer.pill)
                .padding(horizontal = RiffSpace.block, vertical = RiffSpace.rowGap).testTag("fs_double_tap_total")) {
                Text(label, color = White, style = RiffFullPlayer.skipTotal.here())
            }
        }
        if (zoomPill && !locked) ZoomPill(zoom, Modifier.align(Alignment.TopCenter).padding(top = RiffSpace.block)) {
            uiHaptic(HapticCue.Selection); commitOverlay { zoom.reset(); zoomPillTick++ }
        }

        // Scrubbing chapter name at top
        if (scrubbing && chapters.isNotEmpty()) {
            val ch = chapters.getOrNull(chapterAt(chapters, at()))?.title.orEmpty()
            if (ch.isNotBlank()) Box(Modifier.align(Alignment.TopCenter).padding(top = RiffSpace.block).clip(CircleShape).background(RiffFullPlayer.pill)
                .padding(horizontal = RiffSpace.block, vertical = RiffSpace.item).testTag("fs_scrub_chapter")) {
                Text(ch, color = White, style = RiffFullPlayer.title.here(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        // Locked state: 3 px progress line at bottom + Hold-to-unlock pill when tapped
        if (locked && unlock != null) {
            if (unlockPrompt || talkBack) unlock { commitOverlay { locked = false; unlockPrompt = false; controlsVisible = true; interactionTick++ } }
        } else if (locked) {
            val tint = fullScreenTint()
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(RiffSpace.tight).drawBehind {
                val frac = if (durationMs > 0L) (at().toFloat() / durationMs).coerceIn(0f, 1f) else if (isLive) 1f else 0f
                drawRect(RiffFullPlayer.track, Offset(0f, size.height - LOCKED_LINE_PX), Size(size.width, LOCKED_LINE_PX))
                drawRect(tint, Offset(0f, size.height - LOCKED_LINE_PX), Size(size.width * frac, LOCKED_LINE_PX))
            }.testTag("fs_locked_line"))
            if (unlockPrompt) {
                HoldToUnlockButton(talkBack, Modifier.align(Alignment.BottomCenter).padding(bottom = RiffSpace.section)) {
                    commitOverlay { locked = false; unlockPrompt = false; controlsVisible = true; interactionTick++ }
                }
            }
        }

        // Main controls overlay
        val controlsContent: @Composable () -> Unit = {
            Box(Modifier.fillMaxSize().drawBehind {
                if (controls != null) drawRect(Color.Black.copy(alpha = .3f))
                drawRect(Brush.verticalGradient(0f to RiffFullPlayer.scrim, .35f to Color.Transparent, .62f to Color.Transparent, 1f to RiffFullPlayer.scrim))
            }.windowInsetsPadding(WindowInsets.safeDrawing)) {
                val timeline: @Composable () -> Unit = {
                    FullScreenTimeline(
                        durationMs = durationMs, isLive = isLive, chapters = chapters, film = film,
                        at = at, buffered = buffered, scrubbing = scrubbing,
                        onScrubStart = { if (slides != null && !isLive) snap = SeekSnap(playback.positionMs, (durationMs * SNAP_PART).toLong(), chapters.map { it.startMs }); scrubMs = snapped(it); scrubbing = true; interactionTick++ },
                        onScrubMove = { scrubMs = snapped(it); interactionTick++ },
                        onScrubEnd = { if (snap?.held != true) seekClamped(it); snap = null; scrubbing = false; interactionTick++ },
                        marks = snap?.takeIf { scrubbing }?.let { marks + BarMark(it.homeMs, it.homeMs, Color.White) } ?: marks,
                    )
                }
                if (controls != null) {
                    controls(FullScreenControls(isLive, playing, durationMs, at, speed, liveOffsetMs, { interactionTick++ }, { uiHaptic(); interactionTick++; playback.toggle() },
                        settings = { uiHaptic(); commitOverlay { interactionTick++; settingsOpen = true; chaptersOpen = false } }, chapters = { uiHaptic(); commitOverlay { interactionTick++; chaptersOpen = true; settingsOpen = false } },
                        lock = { uiHaptic(HapticCue.Selection); commitOverlay { locked = true; controlsVisible = false; unlockPrompt = false } }, leave = { uiHaptic(); onClose() }, goLive = { uiHaptic(); interactionTick++; playback.seekToLive() },
                        busy = { open -> commitOverlay { outputOpen = open; if (open) { settingsOpen = false; chaptersOpen = false }; interactionTick++ } }, timeline = timeline, scrubbing = scrubbing, skip = ::skipBy,
                        hide = { uiHaptic(); commitOverlay { controlsVisible = false } }))
                    return@Box
                }
                // Top bar: back, title & show, output pill + volume slider, settings
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = RiffFullPlayer.edge, vertical = RiffSpace.item),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RoomButton(Icons.AutoMirrored.Rounded.ArrowBack, string(R.string.leave_full_screen), "fs_back", ground = RiffFullPlayer.pill, size = RiffSpace.touch) { uiHaptic(); onClose() }
                    Column(Modifier.weight(1f)) {
                        Text(title, color = White, style = RiffFullPlayer.title.here(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (subtitle.isNotBlank()) Text(subtitle, color = Muted, style = RiffFullPlayer.subtitle.here(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FullScreenAudioControls(onNotice, { playback.state.playing }, onInteraction = { interactionTick++ },
                        onPickerOpenChange = { open -> commitOverlay { outputOpen = open; if (open) { settingsOpen = false; chaptersOpen = false }; interactionTick++ } })
                    RoomButton(Icons.Rounded.Settings, string(R.string.fs_settings), "fs_settings", ground = RiffFullPlayer.pill, size = RiffSpace.touch) {
                        uiHaptic(); commitOverlay { interactionTick++; settingsOpen = true; chaptersOpen = false }
                    }
                }

                // Middle controls: -15 / play-pause (white circle) / +30
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.section)) {
                    if (!isLive || durationMs > 0L) FsSkipButton(-backSeconds) { skipBy(-backSeconds) }
                    RoomButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (playing) R.string.pause else R.string.play), "fs_play",
                        ground = White, tint = Color.Black, size = RiffFullPlayer.play, iconSize = RiffFullPlayer.playIcon) {
                        uiHaptic(); interactionTick++; playback.toggle()
                    }
                    if (!isLive || durationMs > 0L) FsSkipButton(forwardSeconds) { skipBy(forwardSeconds) }
                }

                // Bottom: timeline + bottom actions row
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = RiffFullPlayer.edge, vertical = RiffSpace.item)) {
                    timeline()
                    BottomControlRow(isLive, durationMs, liveOffsetMs, chapters, speed, at,
                        onGoLive = { uiHaptic(); interactionTick++; playback.seekToLive() },
                        onChapters = { uiHaptic(); commitOverlay { interactionTick++; chaptersOpen = true; settingsOpen = false } },
                        onSettings = { uiHaptic(); commitOverlay { interactionTick++; settingsOpen = true; chaptersOpen = false } },
                        onLock = { uiHaptic(HapticCue.Selection); commitOverlay { locked = true; controlsVisible = false; unlockPrompt = false } },
                        onLeave = { uiHaptic(); onClose() })
                }
            }
        }
        if (motion.reduced) {
            if (controlsVisible && !locked && seen) controlsContent()
        } else {
            AnimatedVisibility(
                visible = controlsVisible && !locked && seen,
                enter = fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion)),
                exit = fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion)),
            ) { controlsContent() }
        }

        // Right-side Settings and Chapters drawers
        AnimatedVisibility(visible = settingsOpen && !locked, modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(GlassMotion.timed(GlassMotion.screenMs, motion)) { it },
            exit = slideOutHorizontally(GlassMotion.exit(GlassMotion.screenMs, motion)) { it }) {
            FullScreenSettingsPanel(metered, isLive, playback, onSoundOnly = { commitOverlay { settingsOpen = false }; onSoundOnly() }, onClose = { commitOverlay { settingsOpen = false; interactionTick++ } })
        }
        AnimatedVisibility(visible = chaptersOpen && !locked, modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(GlassMotion.timed(GlassMotion.screenMs, motion)) { it },
            exit = slideOutHorizontally(GlassMotion.exit(GlassMotion.screenMs, motion)) { it }) {
            FullScreenChaptersPanel(chapters, at, onSeek = { seekClamped(it); playback.resume() }, onClose = { commitOverlay { chaptersOpen = false; interactionTick++ } })
        }
    }
    }
}

private const val LOCKED_LINE_PX = 3f

/** A locked screen takes no touch but the one that unlocks it; [asks] while the way to that shows. */
@Stable internal class FullScreenLock {
    var on by mutableStateOf(false)
    var asks by mutableStateOf(false)
    /** Locked from outside the player, which says at once how it is unlocked again. */
    fun close() { on = true; asks = true }
    fun open() { on = false; asks = false }
}

@Composable private fun BottomControlRow(
    isLive: Boolean, durationMs: Long, liveOffsetMs: Long, chapters: List<Chapter>, speed: Float, at: () -> Long,
    onGoLive: () -> Unit, onChapters: () -> Unit, onSettings: () -> Unit, onLock: () -> Unit, onLeave: () -> Unit,
) {
    val now by rememberUpdatedState(at)
    val second by remember { derivedStateOf { now() / 1000L } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            if (isLive) {
                Box(Modifier.clip(CircleShape).background(RiffFullPlayer.liveBadge).padding(horizontal = RiffFullPlayer.badgePadH, vertical = RiffFullPlayer.badgePadV).testTag("fs_live_badge")) {
                    Text(string(R.string.fs_live_badge), color = White, style = RiffFullPlayer.badge.here())
                }
                if (shouldShowGoLive(liveOffsetMs)) {
                    Text(formatBehindLive(liveOffsetMs), color = White, style = RiffFullPlayer.clock.here(), modifier = Modifier.testTag("fs_behind_text"))
                    GoLiveButton(onGoLive)
                }
            } else {
                Text(episodeClock(second * 1000L) + " / " + episodeClock(durationMs), color = White, style = RiffFullPlayer.clock.here(), modifier = Modifier.testTag("fs_clock"))
                val currentChapter = chapters.getOrNull(chapterAt(chapters, second * 1000L))?.title.orEmpty()
                if (currentChapter.isNotBlank()) {
                    Text(currentChapter, color = White, style = RiffFullPlayer.subtitle.here(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).heightIn(min = RiffSpace.touch).wrapContentHeight().clickable(role = Role.Button, onClick = onChapters).testTag("fs_chapter_pill"))
                }
            }
        }
        if (!isLive) {
            Box(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).background(RiffFullPlayer.pill).clickable(role = Role.Button, onClick = onSettings)
                .padding(horizontal = RiffSpace.rowGap).testTag("fs_speed"), contentAlignment = Alignment.Center) {
                Text(playbackSpeedLabel(speed), color = White, style = RiffFullPlayer.clock.here())
            }
            if (chapters.isNotEmpty()) RoomButton(Icons.AutoMirrored.Rounded.List, string(R.string.fs_chapters), "fs_chapters", ground = RiffFullPlayer.pill, size = RiffSpace.touch, onClick = onChapters)
        }
        RoomButton(Icons.Rounded.Lock, string(R.string.fs_lock), "fs_lock", ground = RiffFullPlayer.pill, size = RiffSpace.touch, onClick = onLock)
        RoomButton(Icons.Rounded.FullscreenExit, string(R.string.leave_full_screen), "room_full_close", ground = RiffFullPlayer.pill, size = RiffSpace.touch, onClick = onLeave)
    }
}

/** White pill button with a Riff pink dot (#ff4f8b), shown when a Radio station is > 30 s behind its normal live offset. */
@Composable internal fun GoLiveButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).background(White).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = RiffSpace.rowGap).testTag("fs_go_live"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap)) {
        Box(Modifier.size(RiffFullPlayer.liveDot).clip(CircleShape).background(RiffFullPlayer.pink))
        Text(string(R.string.fs_go_live), color = Color.Black, style = RiffFullPlayer.action.here(RiffFullPlayer.actionKept), maxLines = 1)
    }
}

@Composable private fun FsSkipButton(seconds: Int, onClick: () -> Unit) {
    val back = seconds < 0; val n = abs(seconds)
    val words = string(if (back) R.string.back_n_seconds else R.string.forward_n_seconds, n)
    Box(Modifier.size(RiffFullPlayer.skip).clip(CircleShape).background(RiffFullPlayer.pill)
        .clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = words }
        .testTag(if (back) "fs_back15" else "fs_fwd30"), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Replay, null, tint = White, modifier = Modifier.size(RiffFullPlayer.skipIcon).graphicsLayer { if (!back) scaleX = -1f })
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
            Text(n.toString(), color = White, style = RiffPodcast.skip.here(), modifier = Modifier.padding(top = RiffSpace.progressLine))
        }
    }
}

@Composable private fun HoldToUnlockButton(talkBack: Boolean, modifier: Modifier, onUnlock: () -> Unit) {
    val scope = rememberCoroutineScope()
    val unlockText = string(R.string.fs_unlock_hold)
    Row(modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).background(RiffFullPlayer.pill)
        .then(if (talkBack) Modifier.clickable(role = Role.Button) { uiHaptic(HapticCue.Confirm); onUnlock() }
        else Modifier.pointerInput(onUnlock) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                val job = scope.launch { delay(FS_UNLOCK_HOLD_MS); uiHaptic(HapticCue.Confirm); onUnlock() }
                waitForUpOrCancellation()
                job.cancel()
            }
        })
        .padding(horizontal = RiffSpace.block).semantics { contentDescription = unlockText }.testTag("fs_unlock"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        Icon(Icons.Rounded.LockOpen, null, tint = White, modifier = Modifier.size(RiffSpace.icon))
        Text(unlockText, color = White, style = RiffFullPlayer.action.here(RiffFullPlayer.actionKept))
    }
}

/** The zoom while pinching, and for a moment after: "1.4×", or Fit screen and Fill screen at those two sizes. A tap fits it again. */
@Composable private fun ZoomPill(zoom: VideoZoom, modifier: Modifier, onFit: () -> Unit) {
    val label = when {
        !zoom.zoomed -> string(R.string.fs_fit_screen)
        zoom.atFill -> string(R.string.fs_fill_screen)
        // The phone's own locale, read so a change of language redraws the pill (lint: NonObservableLocale).
        else -> string(R.string.fs_zoom_level, String.format(androidx.compose.ui.platform.LocalConfiguration.current.locales[0], "%.1f", zoom.scale))
    }
    val spoken = string(R.string.fs_zoom_reset, label)
    Box(modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).background(RiffFullPlayer.pill)
        .clickable(role = Role.Button, enabled = zoom.zoomed, onClick = onFit)
        .semantics { contentDescription = spoken }
        .padding(horizontal = RiffSpace.block, vertical = RiffSpace.item).testTag("fs_zoom_pill"), contentAlignment = Alignment.Center) {
        Text(label, color = White, style = RiffFullPlayer.subtitle.here())
    }
}
