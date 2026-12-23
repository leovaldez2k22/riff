@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 0.50.0 Phase 7.3 (T7.3), ported from the phone's `FullScreenPlayer.kt`, `FullScreenPlayerParts.kt` and
 * `FullScreenPlayerState.kt`.
 *
 * The desktop Theater: the whole window is the picture. Owner, 12 December 2026 ("copy the exact layout and behaviour
 * of the player on the phone app"): the phone's layout, control for control. Along the top a round back button, the
 * title and show, the volume and a round settings button; in the middle back 15, play and on 30; along the foot the
 * timeline, then the clock and chapter, the speed pill, chapters, lock and leave full screen. Settings and chapters
 * slide in from the right; the lock leaves a thin progress line and a hold-to-unlock pill. Controls fade after three
 * seconds of playback, and come back when the pointer moves (desktop only: the phone has no pointer); the pointer itself
 * hides with them. A click on the middle third shows or hides them, a double click on an outer third skips, and
 * `Space`, arrows, `Escape` and the other keys of [theaterAction] work as before. While the picture is still coming
 * ([loading]) a loading ring turns in the middle.
 */
@Composable internal fun FullScreenPlayer(
    title: String,
    subtitle: String,
    isLive: Boolean,
    positionMs: Long,
    durationMs: Long,
    playing: Boolean,
    chapters: List<Chapter> = emptyList(),
    episode: Episode? = null,
    speed: Float = 1f,
    volume: Float = .8f,
    quality: String = DEFAULT_VIDEO_QUALITY_KEY,
    captions: Boolean = false,
    liveOffsetMs: Long = 0L,
    videoUrl: String? = null,
    soundOnly: Boolean = false,
    loading: Boolean = false,
    onPlayPause: () -> Unit = {},
    onSeek: (Long) -> Unit = {},
    onVolume: (Float) -> Unit = {},
    onSpeed: (Float) -> Unit = {},
    onCaptions: (Boolean) -> Unit = {},
    onSoundOnly: () -> Unit = {},
    onQuality: (String) -> Unit = {},
    onGoLive: () -> Unit = {},
    onSleep: (Int) -> Unit = {},
    onClose: () -> Unit = {},
    cover: (@Composable BoxScope.() -> Unit)? = null,
) {
    val motion = LocalMotionPolicy.current
    val autohide = remember { ControlsAutoHide() }
    var tick by remember { mutableIntStateOf(0) }
    var doubleTap by remember { mutableStateOf<Long?>(null) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableLongStateOf(0L) }
    var settingsOpen by remember { mutableStateOf(false) }
    var chaptersOpen by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var unlockPrompt by remember { mutableStateOf(false) }
    var overControls by remember { mutableStateOf(false) }
    var fill by remember { mutableStateOf(false) }
    var draggedDown by remember { mutableFloatStateOf(0f) }
    val pull = remember { androidx.compose.animation.core.Animatable(0f) }
    val pullScope = androidx.compose.runtime.rememberCoroutineScope()
    val skips = remember { DoubleTapAccumulator() }
    val focus = remember { FocusRequester() }
    val shownPosition = if (scrubbing) scrubMs else positionMs
    val total = durationMs.coerceAtLeast(0L)
    val panelOpen = settingsOpen || chaptersOpen
    fun now() = System.nanoTime() / 1_000_000
    fun touched() { if (!locked) autohide.interaction(now()); tick++ }

    fun skip(seconds: Int) {
        tick++
        onSeek((shownPosition + seconds * 1000L).coerceIn(0L, if (total > 0) total else Long.MAX_VALUE))
    }
    // G2: the picture's click handler lives longer than one position; it asks for today's skip.
    val latestSkip by rememberUpdatedState<(Int) -> Unit> { skip(it) }
    fun openSettings() { settingsOpen = true; chaptersOpen = false; tick++ }
    fun openChapters() { chaptersOpen = true; settingsOpen = false; tick++ }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // The 3 s auto-hide, checked on the same monotonic clock the headless test drives. Every interaction restarts it;
    // while paused, scrubbing, a drawer is open or the pointer rests on the controls, the timer keeps being pushed.
    LaunchedEffect(playing, scrubbing, panelOpen, overControls, locked, autohide.visible, tick) {
        if (locked) { autohide.hide(); return@LaunchedEffect }
        if (!autohide.visible) return@LaunchedEffect
        autohide.interaction(now())
        while (autohide.visible) {
            delay(TheaterAutoHidePollMs)
            autohide.update(now(), playing, scrubbing = scrubbing, panelOpen = panelOpen || overControls)
        }
    }
    LaunchedEffect(doubleTap) { if (doubleTap != null) { delay(FS_DOUBLE_TAP_CHAIN_MS); doubleTap = null; skips.clear() } }
    LaunchedEffect(unlockPrompt) { if (unlockPrompt && locked) { delay(FS_HIDE_DELAY_MS); unlockPrompt = false } }

    val controlsUp = (autohide.visible || motion.reduced) && !locked
    Box(Modifier.fillMaxSize().background(Color.Black).blockInputBehind().testTag("fs_player")
        .focusRequester(focus).focusable()
        // Desktop: the pointer hides with the controls, as YouTube's does.
        .pointerHoverIcon(if (controlsUp || panelOpen || unlockPrompt) PointerIcon.Default else BlankPointer)
        // Desktop: moving the pointer brings the controls back; the phone has only the tap.
        .onPointerEvent(PointerEventType.Move) { if (locked) unlockPrompt = true else autohide.interaction(now()) }
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            if (locked) { unlockPrompt = true; return@onPreviewKeyEvent true }
            touched()
            when (theaterAction(event.key)) {
                TheaterAction.PlayPause -> { onPlayPause(); true }
                TheaterAction.SeekBack -> { skip(-FS_BACK_SECONDS); true }
                TheaterAction.SeekForward -> { skip(FS_FORWARD_SECONDS); true }
                TheaterAction.Exit -> { if (settingsOpen) settingsOpen = false else if (chaptersOpen) chaptersOpen = false else onClose(); true }
                TheaterAction.ToggleControls -> { autohide.toggle(now()); true }
                TheaterAction.ToggleFill -> { fill = !fill; true }
                TheaterAction.ToggleCaptions -> { onCaptions(!captions); true }
                TheaterAction.ToggleSoundOnly -> { onSoundOnly(); true }
                TheaterAction.SleepTimer -> { onSleep(nextSleepMinutes(0)); true }
                TheaterAction.VolumeUp -> { onVolume((volume + .05f).coerceAtMost(1f)); true }
                TheaterAction.VolumeDown -> { onVolume((volume - .05f).coerceAtLeast(0f)); true }
                TheaterAction.NextSpeed -> { onSpeed(nextSpeed(speed)); true }
                null -> false
            }
        }
        .pointerInput(isLive, total, locked) {
            var lastTapAt = -TAP_AGAIN_MS * 2
            var lastTapSide = 0
            var tapUndone = false
            detectTapGestures(
                // G18 (23 December 2026): the first click acts at once instead of waiting to see whether a second one comes;
                // a second one at the side puts the controls back as they were and skips.
                onTap = { offset ->
                    val at = now()
                    val side = if (locked || panelOpen) 0 else theaterSkipAt(offset.x, size.width.toFloat())
                    val second = side != 0 && side == lastTapSide && at - lastTapAt <= TAP_AGAIN_MS
                    when {
                        locked -> unlockPrompt = true
                        panelOpen -> { settingsOpen = false; chaptersOpen = false; tick++ }
                        second -> {
                            if (!tapUndone) autohide.toggle(at)
                            tapUndone = true
                            doubleTap = skips.tap(side > 0, at).toLong()
                            latestSkip(side)
                        }
                        else -> { autohide.toggle(at); tapUndone = false }
                    }
                    lastTapSide = side; lastTapAt = at
                },
            )
        }) {
        // The picture: the decoder's frames when a video is active, otherwise the episode's cover.
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            // G18: the picture goes down with the hand and gets a little smaller, and springs back when it is let go early.
            Box(Modifier.fillMaxSize().graphicsLayer {
                val down = pull.value
                translationY = down
                val away = (down / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                scaleX = 1f - away * .25f; scaleY = 1f - away * .25f
                val faded = away * RiffMotionTokens.pulledPictureFade
                alpha = (1f - faded)
            }) {
            if (videoUrl != null && !soundOnly) {
                TheaterVideoSurface(videoUrl, quality, playing, fill, Modifier.fillMaxSize())
            } else if (cover != null) {
                cover()
            } else {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Riff050.Theater.pictureTop, Color.Black))))
            }
            }
            // Drag down to leave: the phone's gesture, kept for the mouse.
            if (!locked) Box(Modifier.fillMaxSize().pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (draggedDown > 140f) onClose() else pullScope.launch { pull.animateTo(0f, GlassMotion.settle(motion)) }
                        draggedDown = 0f
                    },
                    onDragCancel = { draggedDown = 0f; pullScope.launch { pull.animateTo(0f, GlassMotion.settle(motion)) } },
                    onVerticalDrag = { change, amount ->
                        change.consume(); draggedDown = (draggedDown + amount).coerceAtLeast(0f)
                        val to = draggedDown
                        pullScope.launch { pull.snapTo(to) }
                    },
                )
            })
        }

        if (loading && !soundOnly) VideoLoadingSpinner(Modifier.align(Alignment.Center))

        // The label keeps its words while it fades out.
        val skipHeld = remember { longArrayOf(0L) }
        doubleTap?.let { skipHeld[0] = it }
        AnimatedVisibility(doubleTap != null, Modifier.align(if (skipHeld[0] < 0) Alignment.CenterStart else Alignment.CenterEnd),
            enter = fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) {
            val seconds = skipHeld[0]
            Box(Modifier.padding(horizontal = Riff050.Theater.phoneEdge)
                .clip(CircleShape).background(Color.Black.copy(alpha = Riff050.Theater.pillVeil))
                .padding(horizontal = RiffSpace.block, vertical = RiffSpace.item).testTag("fs_double_tap_total")) {
                RiffText((if (seconds < 0) "−" else "+") + abs(seconds) + " s", style = RiffText.rowTitle, color = RiffColors.white)
            }
        }

        // While scrubbing, the chapter under the thumb along the top, as on the phone.
        if (scrubbing && chapters.isNotEmpty()) {
            val chapter = chapterFor(chapters, scrubMs)?.title.orEmpty()
            if (chapter.isNotBlank()) Box(Modifier.align(Alignment.TopCenter).padding(top = RiffSpace.block).clip(CircleShape)
                .background(Color.Black.copy(alpha = Riff050.Theater.pillVeil)).padding(horizontal = RiffSpace.block, vertical = RiffSpace.item)
                .testTag("fs_scrub_chapter")) {
                RiffText(chapter, style = RiffText.rowTitle, color = RiffColors.white, maxLines = 1)
            }
        }

        // Locked: a thin progress line along the foot, and the hold-to-unlock pill when the screen is touched.
        if (locked) {
            val accent = LocalAccent.current
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(Riff050.Theater.lockedLine).testTag("fs_locked_line")) {
                Canvas(Modifier.fillMaxSize()) {
                    val fraction = if (total > 0) (shownPosition.toFloat() / total).coerceIn(0f, 1f) else if (isLive) 1f else 0f
                    drawRect(accent.copy(alpha = Riff050.Theater.track))
                    drawRect(accent, size = Size(size.width * fraction, size.height))
                }
            }
            if (unlockPrompt) HoldToUnlock(Modifier.align(Alignment.BottomCenter).padding(bottom = RiffSpace.section)) {
                locked = false; unlockPrompt = false; autohide.interaction(now()); tick++
            }
        }

        // The controls fade in and out as one piece: the scrim, the bars and the middle buttons.
        val enter = fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion))
        val exit = fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion))
        AnimatedVisibility(controlsUp, enter = enter, exit = exit) {
            Box(Modifier.fillMaxSize().testTag("fs_controls").drawBehind {
                drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = Riff050.Theater.phoneScrim), .35f to Color.Transparent,
                    .62f to Color.Transparent, 1f to Color.Black.copy(alpha = Riff050.Theater.phoneScrim)))
            }) {
                // Top bar: back, title and show, volume, settings.
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .onPointerEvent(PointerEventType.Enter) { overControls = true }.onPointerEvent(PointerEventType.Exit) { overControls = false }
                    .padding(horizontal = Riff050.Theater.phoneEdge, vertical = RiffSpace.item),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    TheaterRoundButton(RiffIcons.Back, "Leave full screen", "fs_back", onClick = onClose)
                    Column(Modifier.weight(1f)) {
                        RiffText(title, style = RiffText.rowTitle, color = RiffColors.white, maxLines = 1)
                        if (subtitle.isNotBlank()) RiffText(subtitle, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
                    }
                    RiffIcon(if (volume <= 0f) RiffIcons.VolumeOff else RiffIcons.Volume, tint = RiffColors.white,
                        modifier = Modifier.size(Riff050.Theater.touchGlyph))
                    RiffSlider(label = "Volume", value = volume, range = 0f..1f, onChange = { onVolume(it); tick++ },
                        modifier = Modifier.width(Riff050.Theater.phoneVolumeWidth).testTag("fs_volume"), step = .01f,
                        valueText = { "${(it * 100).roundToInt()}%" }, showHeader = false)
                    TheaterRoundButton(RiffIcons.Settings, "Settings", "fs_settings") { openSettings() }
                }

                // Middle: back 15, play or pause in a white circle, on 30.
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.section)) {
                    if (!isLive || total > 0) TheaterSkipButton(-FS_BACK_SECONDS, "fs_back15") { skip(-FS_BACK_SECONDS) }
                    if (!loading || soundOnly) {
                        Box(Modifier.size(Riff050.Theater.phonePlay).clip(CircleShape).background(RiffColors.white)
                            .riffClickable(role = Role.Button, label = if (playing) "Pause" else "Play", hover = HoverKind.None, onClick = {
                                tick++; onPlayPause()
                            }).testTag("fs_play"), contentAlignment = Alignment.Center) {
                            RiffIcon(if (playing) RiffIcons.Pause else RiffIcons.Play, tint = RiffColors.ink, modifier = Modifier.size(Riff050.Theater.phonePlayGlyph))
                        }
                    } else Spacer(Modifier.size(Riff050.Theater.phonePlay).testTag("fs_play"))
                    if (!isLive || total > 0) TheaterSkipButton(FS_FORWARD_SECONDS, "fs_fwd30") { skip(FS_FORWARD_SECONDS) }
                }

                // Foot: the timeline, then the clock, the chapter and the actions.
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .onPointerEvent(PointerEventType.Enter) { overControls = true }.onPointerEvent(PointerEventType.Exit) { overControls = false }
                    .padding(horizontal = Riff050.Theater.phoneEdge, vertical = RiffSpace.item)) {
                    TheaterTimeline(total = total, position = shownPosition, chapters = chapters, episode = episode,
                        onScrubStart = { scrubMs = it; scrubbing = true; tick++ },
                        onScrubMove = { scrubMs = it },
                        onScrubEnd = { onSeek(it); scrubbing = false; tick++ })
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        if (isLive) {
                            Box(Modifier.clip(CircleShape).background(Riff050.Theater.liveBadge)
                                .padding(horizontal = Riff050.Theater.chipPadX, vertical = Riff050.Theater.chipPadY).testTag("fs_live_badge")) {
                                RiffText("LIVE", style = RiffText.subtitle, color = RiffColors.white)
                            }
                            if (shouldGoLive(liveOffsetMs)) {
                                RiffText("−" + episodeClock(extraBehindLiveMs(liveOffsetMs)), style = RiffText.subtitle, color = RiffColors.white)
                                RiffButton("Go live", onGoLive, emphasis = ButtonEmphasis.Primary, modifier = Modifier.testTag("fs_go_live"))
                            }
                        } else {
                            RiffText(episodeClock(shownPosition) + " / " + episodeClock(total), style = RiffText.subtitle,
                                color = RiffColors.white, modifier = Modifier.testTag("fs_clock"))
                            val chapter = chapterFor(chapters, shownPosition)?.title.orEmpty()
                            if (chapter.isNotBlank()) RiffText(chapter, style = RiffText.subtitle, color = RiffColors.white, maxLines = 1,
                                modifier = Modifier.weight(1f, fill = false).riffClickable(role = Role.Button, label = "Chapters: $chapter",
                                    hover = HoverKind.None, onClick = { openChapters() }).testTag("fs_chapter_pill"))
                        }
                        Spacer(Modifier.weight(1f))
                        if (!isLive) {
                            Box(Modifier.heightIn(min = Riff050.Theater.touch).clip(CircleShape).background(Color.Black.copy(alpha = Riff050.Theater.pillVeil))
                                .riffClickable(role = Role.Button, label = "Playback speed ${speedLabel(speed)}", hover = HoverKind.None, onClick = { openSettings() })
                                .padding(horizontal = RiffSpace.block).testTag("fs_speed"), contentAlignment = Alignment.Center) {
                                RiffText(speedLabel(speed), style = RiffText.subtitle, color = RiffColors.white)
                            }
                            if (chapters.isNotEmpty()) TheaterRoundButton(RiffIcons.ListBulleted, "Chapters", "fs_chapters") { openChapters() }
                        }
                        TheaterRoundButton(RiffIcons.Lock, "Lock the screen", "fs_lock") {
                            locked = true; unlockPrompt = false; settingsOpen = false; chaptersOpen = false; overControls = false
                        }
                        TheaterRoundButton(RiffIcons.FullscreenExit, "Leave full screen", "room_full_close", onClick = onClose)
                    }
                }
            }
        }

        // The settings and chapters drawers, sliding in from the right as on the phone.
        val slideIn = slideInHorizontally(GlassMotion.timed(GlassMotion.screenMs, motion)) { it }
        val slideOut = slideOutHorizontally(GlassMotion.exit(GlassMotion.screenMs, motion)) { it }
        AnimatedVisibility(settingsOpen && !locked, modifier = Modifier.align(Alignment.CenterEnd), enter = slideIn, exit = slideOut) {
            TheaterSettings(quality = quality, captions = captions, speed = speed, isLive = isLive,
                onQuality = { onQuality(it); tick++ }, onCaptions = { onCaptions(it); tick++ }, onSpeed = { onSpeed(it); tick++ },
                onSleep = { onSleep(it); settingsOpen = false; tick++ },
                onSoundOnly = { settingsOpen = false; onSoundOnly() }, onClose = { settingsOpen = false; tick++ })
        }
        AnimatedVisibility(chaptersOpen && !locked, modifier = Modifier.align(Alignment.CenterEnd), enter = slideIn, exit = slideOut) {
            TheaterChapters(chapters, shownPosition, onSeek = { onSeek(it); chaptersOpen = false; tick++ }, onClose = { chaptersOpen = false; tick++ })
        }
    }
}

/** The pointer while the Theater's controls are hidden: none, as on YouTube. */
private val BlankPointer: PointerIcon by lazy {
    runCatching {
        val image = java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        PointerIcon(java.awt.Toolkit.getDefaultToolkit().createCustomCursor(image, java.awt.Point(0, 0), "riff-theater-blank"))
    }.getOrDefault(PointerIcon.Default)
}

/** The next playback speed after [speed] in the phone's list, wrapping to the first. */
internal fun nextSpeed(speed: Float): Float {
    val index = FS_SPEEDS.indexOfFirst { abs(it - speed) < .01f }
    return FS_SPEEDS[(index + 1).mod(FS_SPEEDS.size)]
}

/** The next sleep timer after [current] in the phone's presets, wrapping; 0 is Off. */
internal fun nextSleepMinutes(current: Int): Int {
    val index = FS_SLEEP_PRESETS.indexOf(current)
    return FS_SLEEP_PRESETS[(index + 1).mod(FS_SLEEP_PRESETS.size)]
}

/** The moment under a pointer at [x] of a [width]-wide timeline: a scrubbed position, not a fraction. */
internal fun hoverTime(x: Float, width: Float, total: Long): Long =
    if (total <= 0 || width <= 0f || x <= 0f) 0L else ((x.coerceAtMost(width) / width) * total).toLong().coerceIn(0L, total)

/** The phone's skip button: a round veil, the replay arrow (mirrored for forward) and the seconds inside it. */
@Composable private fun TheaterSkipButton(seconds: Int, tag: String, onClick: () -> Unit) {
    val back = seconds < 0
    Box(Modifier.size(Riff050.Theater.phoneSkip).clip(CircleShape).background(Color.Black.copy(alpha = Riff050.Theater.pillVeil))
        .riffClickable(role = Role.Button, label = (if (back) "Back " else "Forward ") + abs(seconds) + " seconds",
            hover = HoverKind.None, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) {
        RiffIcon(RiffIcons.Replay, tint = RiffColors.white, modifier = Modifier.size(Riff050.Theater.phoneSkipGlyph).graphicsLayer { if (!back) scaleX = -1f })
        RiffText(abs(seconds).toString(), style = RiffText.subtitle.copy(fontSize = Riff050.Theater.skipNumber,
            lineHeight = Riff050.Theater.skipNumberLine, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                androidx.compose.ui.text.style.LineHeightStyle.Trim.Both)),
            color = RiffColors.white, tracked = false, modifier = Modifier.padding(top = Riff050.Theater.skipNumberDrop))
    }
}

/** The phone's `RoomButton`: a round dark veil with a white icon. */
@Composable private fun TheaterRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, onClick: () -> Unit) {
    Box(Modifier.size(Riff050.Theater.touch).clip(CircleShape).background(Color.Black.copy(alpha = Riff050.Theater.pillVeil))
        .riffClickable(role = Role.Button, label = label, hover = HoverKind.None, onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(Riff050.Theater.touchGlyph))
    }
}

/** The phone's hold-to-unlock pill: held down for [FS_UNLOCK_HOLD_MS], it unlocks; a click alone does not. */
@Composable private fun HoldToUnlock(modifier: Modifier, onUnlock: () -> Unit) {
    val scope = rememberCoroutineScope()
    val unlock by rememberUpdatedState(onUnlock)
    Row(modifier.heightIn(min = Riff050.Theater.touch).clip(CircleShape).background(Color.Black.copy(alpha = Riff050.Theater.pillVeil))
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                val job = scope.launch { delay(FS_UNLOCK_HOLD_MS); unlock() }
                waitForUpOrCancellation()
                job.cancel()
            }
        }
        .semantics { contentDescription = "Hold to unlock" }
        .padding(horizontal = RiffSpace.block).testTag("fs_unlock"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        RiffIcon(RiffIcons.Lock, tint = RiffColors.white, modifier = Modifier.size(Riff050.Theater.touchGlyph))
        RiffText("Hold to unlock", style = RiffText.rowTitle, color = RiffColors.white)
    }
}

/**
 * The Riff-pink timeline: played pink, the rest white at 28 %, chapter ticks as dark gaps, and a thumb. Hovering shows
 * the moment, its chapter and the episode's storyboard picture; dragging scrubs and reports the target until it lets go.
 */
@Composable private fun TheaterTimeline(total: Long, position: Long, chapters: List<Chapter>, episode: Episode?,
    onScrubStart: (Long) -> Unit, onScrubMove: (Long) -> Unit, onScrubEnd: (Long) -> Unit) {
    var width by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    var hoverX by remember { mutableFloatStateOf(-1f) }
    var lastX by remember { mutableFloatStateOf(0f) }
    val accent = LocalAccent.current
    val fraction = if (total > 0) (position.toFloat() / total).coerceIn(0f, 1f) else 0f
    fun at(x: Float): Long = hoverTime(x, width, total)
    // G12: chapters or a length that arrive during a drag used to restart the handler, which never ended the drag.
    val latestAt by rememberUpdatedState<(Float) -> Long> { at(it) }
    val latestStart by rememberUpdatedState(onScrubStart)
    val latestMove by rememberUpdatedState(onScrubMove)
    val latestEnd by rememberUpdatedState(onScrubEnd)
    DisposableEffect(Unit) { onDispose { if (dragging) latestEnd(latestAt(lastX)) } }
    Box(Modifier.fillMaxWidth().height(Riff050.Theater.timeline).onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
        .onPointerEvent(PointerEventType.Move) { event -> hoverX = event.changes.firstOrNull()?.position?.x ?: -1f }
        .onPointerEvent(PointerEventType.Exit) { hoverX = -1f }
        .pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { offset -> lastX = offset.x; dragging = true; latestStart(latestAt(offset.x)) },
                onDragEnd = { dragging = false; latestEnd(latestAt(lastX)) },
                onDragCancel = { dragging = false; latestEnd(latestAt(lastX)) },
                onDrag = { change, _ -> change.consume(); lastX = change.position.x; latestMove(latestAt(change.position.x)) },
            )
        }
        .pointerInput(Unit) { detectTapGestures { offset -> val target = latestAt(offset.x); latestStart(target); latestEnd(target) } }
        .semantics { contentDescription = if (episode != null) "Position in ${episode.title}" else "Position" }
        .testTag("fs_timeline")) {
        Canvas(Modifier.fillMaxSize()) {
            val bar = if (dragging) Riff050.Theater.barHeld.toPx() else Riff050.Theater.barRest.toPx()
            val top = (size.height - bar) / 2
            drawRoundRect(Color.White.copy(alpha = Riff050.Theater.track), Offset(0f, top), Size(size.width, bar), CornerRadius(bar / 2))
            if (fraction > 0f) drawRoundRect(accent, Offset(0f, top), Size(size.width * fraction, bar), CornerRadius(bar / 2))
            if (total > 0 && chapters.size > 1) {
                val gap = Riff050.Theater.chapterGap.toPx()
                chapters.drop(1).forEach { chapter ->
                    val x = (chapter.startMs.toFloat() / total).coerceIn(0f, 1f) * size.width
                    drawRect(Color.Black, Offset(x - gap / 2, top), Size(gap, bar))
                }
            }
            drawCircle(accent, if (dragging) Riff050.Theater.thumbHeld.toPx() else Riff050.Theater.thumbRest.toPx(),
                Offset((fraction * size.width).coerceIn(0f, size.width), size.height / 2))
        }
        if (hoverX >= 0f && total > 0) {
            val atMs = hoverTime(hoverX, width, total)
            val chapter = chapterFor(chapters, atMs)?.title.orEmpty()
            val previewWidth = Riff050.Theater.preview
            Column(Modifier.offset { IntOffset((hoverX - previewWidth.toPx() / 2).roundToInt()
                .coerceIn(0, (width - previewWidth.toPx()).toInt().coerceAtLeast(0)), 0) }
                .width(previewWidth).clip(RoundedCornerShape(RiffRadius.card)).background(Color.Black.copy(alpha = Riff050.Theater.previewVeil))
                .padding(Riff050.Theater.previewPad).testTag("fs_hover_preview"), verticalArrangement = Arrangement.spacedBy(Riff050.Theater.previewGap)) {
                if (episode != null) {
                    val density = LocalDensity.current
                    val pixels = remember(density.density) { artworkRequestPixels(with(density) { Riff050.Theater.preview.toPx() }) }
                    Box(Modifier.fillMaxWidth().height(Riff050.Theater.previewArt).clip(RoundedCornerShape(RiffRadius.card)).background(Color.Black)) {
                        Box(Modifier.matchParentSize().trackArtwork(episode.card().song(), pixels))
                    }
                }
                RiffText(episodeClock(atMs), style = RiffText.subtitle, color = RiffColors.white, maxLines = 1)
                if (chapter.isNotBlank()) RiffText(chapter, style = RiffText.subtitle,
                    color = RiffColors.white.copy(alpha = RiffOpacity.secondary), maxLines = 1)
            }
        }
    }
}

/**
 * The video's frames through Wave B's decoder seam. A quality change closes and reopens the session at once, which is
 * the buffer flush the settings promise; a decoder that is not bound yet (before `T8.5`) draws nothing, and the
 * caller's cover stays under it.
 */
@Composable private fun TheaterVideoSurface(source: String, quality: String, playing: Boolean, fill: Boolean, modifier: Modifier) {
    val choice = VideoQuality.of(checkedVideoQuality(quality))
    val (maxWidth, maxHeight) = effectiveVideoSize(choice)
    val frameSlot = remember(source) { VideoFrameSlot() }
    var failed by remember(source) { mutableStateOf(false) }
    val session = remember(source, quality) { arrayOfNulls<DesktopVideoFrameSession>(1) }
    DisposableEffect(source, quality) {
        val decoder = DesktopVideoDecoders.current
        if (!decoder.available) { failed = true; return@DisposableEffect onDispose { } }
        val opened = decoder.open(source, maxSize = maxOf(maxWidth, maxHeight), maxFps = 30,
            onFrame = { frameSlot.update(it) }, onEnded = { }, onError = { failed = true })
        session[0] = opened
        onDispose { session[0] = null; runCatching { opened?.close() }; frameSlot.clear() }
    }
    // Play and pause without reopening the decoder or flushing its buffer: only a quality change does that.
    LaunchedEffect(playing, source, quality) {
        if (playing) session[0]?.play() else {
            session[0]?.pause()
            withFrameNanos {}
            withFrameNanos {}
            frameSlot.drainRetired()
        }
    }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        val picture = frameSlot.frame.value
        if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = if (fill) ContentScale.Crop else ContentScale.Fit)
        else if (failed) RiffText("Picture not available on this PC yet", style = RiffText.subtitle,
            color = RiffColors.white.copy(alpha = RiffOpacity.secondary))
    }
}

/** The phone's settings drawer: quality, speed, captions, sleep timer and sound only, with a round close button. */
@Composable private fun TheaterSettings(quality: String, captions: Boolean, speed: Float, isLive: Boolean,
    onQuality: (String) -> Unit, onCaptions: (Boolean) -> Unit, onSpeed: (Float) -> Unit, onSleep: (Int) -> Unit,
    onSoundOnly: () -> Unit, onClose: () -> Unit) {
    TheaterDrawer("Settings", "fs_settings_panel", "fs_settings_close", onClose) {
        RiffText("Video quality", style = RiffText.subtitle, color = RiffColors.muted)
        allowedQualities().forEach { choice ->
            TheaterSettingRow(choice.label, checkedVideoQuality(quality) == choice.label, "fs_quality_${choice.key}") { onQuality(choice.label) }
        }
        if (!isLive) {
            Spacer(Modifier.height(RiffSpace.item))
            RiffText("Playback speed", style = RiffText.subtitle, color = RiffColors.muted)
            FS_SPEEDS.forEach { rate -> TheaterSettingRow(speedLabel(rate), abs(speed - rate) < .01f, "fs_speed_$rate") { onSpeed(rate) } }
        }
        Spacer(Modifier.height(RiffSpace.item))
        RiffText("Captions", style = RiffText.subtitle, color = RiffColors.muted)
        TheaterSettingRow(if (captions) "Captions on" else "Captions off", captions, "fs_captions") { onCaptions(!captions) }
        Spacer(Modifier.height(RiffSpace.item))
        RiffText("Sleep timer", style = RiffText.subtitle, color = RiffColors.muted)
        FS_SLEEP_PRESETS.forEach { minutes ->
            TheaterSettingRow(if (minutes == 0) "Off" else "$minutes min", false, "fs_sleep_$minutes") { onSleep(minutes) }
        }
        Spacer(Modifier.height(RiffSpace.item))
        Row(Modifier.fillMaxWidth().heightIn(min = Riff050.Theater.touch).clip(RoundedCornerShape(Riff050.Theater.panelCorner))
            .background(RiffColors.white.copy(alpha = Riff050.Theater.soundOnlyFill))
            .riffClickable(role = Role.Button, label = "Sound only", hover = HoverKind.None, onClick = onSoundOnly)
            .padding(horizontal = RiffSpace.block).testTag("fs_sound_only"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffIcon(RiffIcons.Headphones, tint = RiffColors.white, modifier = Modifier.size(Riff050.Theater.touchGlyph))
            RiffText("Sound only", style = RiffText.body, color = RiffColors.white)
        }
    }
}

/** The phone's chapters drawer: each chapter's start and title, the current one in the accent. */
@Composable private fun TheaterChapters(chapters: List<Chapter>, position: Long, onSeek: (Long) -> Unit, onClose: () -> Unit) {
    val accent = LocalAccent.current
    val current = chapterAt(chapters, position)
    TheaterDrawer("Chapters", "fs_chapters_panel", "fs_chapters_close", onClose) {
        chapters.forEachIndexed { index, chapter ->
            val here = index == current
            Row(Modifier.fillMaxWidth().heightIn(min = Riff050.Theater.touch).clip(RoundedCornerShape(Riff050.Theater.panelCorner))
                .riffClickable(role = Role.Button, label = chapter.title, hover = HoverKind.None, onClick = { onSeek(chapter.startMs) })
                .padding(horizontal = RiffSpace.item).testTag("fs_chapter_item_$index"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffText(episodeClock(chapter.startMs), style = RiffText.subtitle, color = if (here) accent else RiffColors.muted)
                RiffText(chapter.title, style = RiffText.body, color = if (here) accent else RiffColors.white, maxLines = 2, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable private fun TheaterDrawer(title: String, tag: String, closeTag: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    Column(Modifier.width(Riff050.Theater.panelWidth).fillMaxHeight().background(Riff050.Theater.panel)
        .pointerInput(Unit) { detectTapGestures { } }
        .padding(RiffSpace.block).riffVerticalScroll(scroll).testTag(tag)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            RiffText(title, style = RiffText.sectionHeading, color = RiffColors.white)
            TheaterRoundButton(RiffIcons.Close, "Close", closeTag, onClick = onClose)
        }
        Spacer(Modifier.height(RiffSpace.item))
        content()
    }
}

@Composable private fun TheaterSettingRow(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Row(Modifier.fillMaxWidth().heightIn(min = Riff050.Theater.touch).clip(RoundedCornerShape(Riff050.Theater.panelCorner))
        .riffClickable(role = Role.Button, label = label, hover = HoverKind.None, onClick = onClick).padding(horizontal = RiffSpace.item)
        .testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        RiffText(label, style = RiffText.body, color = if (selected) accent else RiffColors.white,
            modifier = Modifier.weight(1f), maxLines = 1)
        if (selected) RiffIcon(RiffIcons.Check, tint = accent, modifier = Modifier.size(Riff050.Theater.check))
    }
}

/** The phone's hold-to-unlock length. */
internal const val FS_UNLOCK_HOLD_MS = 600L

/** The controls' auto-hide loop asks its clock how long is left this often; it is not a motion length. */
private const val TheaterAutoHidePollMs = 200L
/** G18: a second click on the same side within this time skips. */
private const val TAP_AGAIN_MS = 300L
