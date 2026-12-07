@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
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
 * The desktop Theater: the whole window is the picture, controls fade after three seconds of playback, and the pointer
 * and the keyboard do the same jobs the phone's gestures do. `Space` plays or pauses, `Left`/`Right` (or a double-click
 * on the outer thirds) go back 15 s and on 30 s, `Escape` or a downward drag leaves, and the pink timeline shows the
 * chapter ticks with the moment and storyboard picture above the pointer. Video frames come from Wave B's
 * [DesktopVideoDecoders] seam, which Track 8 (`T8.5`) binds to Windows Media Foundation; until then the passed cover is
 * drawn and the Theater says so.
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
    var fill by remember { mutableStateOf(false) }
    var draggedDown by remember { mutableFloatStateOf(0f) }
    val skips = remember { DoubleTapAccumulator() }
    val focus = remember { FocusRequester() }
    val shownPosition = if (scrubbing) scrubMs else positionMs
    val total = durationMs.coerceAtLeast(0L)

    fun skip(seconds: Int) {
        tick++
        onSeek((shownPosition + seconds * 1000L).coerceIn(0L, if (total > 0) total else Long.MAX_VALUE))
    }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // The 3 s auto-hide, checked on the same monotonic clock the headless test drives. Every interaction restarts it;
    // while pausing, scrubbing or a panel holds the controls up, the timer keeps being pushed instead.
    LaunchedEffect(playing, scrubbing, settingsOpen, autohide.visible, tick) {
        if (!autohide.visible) return@LaunchedEffect
        autohide.interaction(System.nanoTime() / 1_000_000)
        while (autohide.visible) {
            delay(TheaterAutoHidePollMs)
            autohide.update(System.nanoTime() / 1_000_000, playing, scrubbing = scrubbing, panelOpen = settingsOpen)
        }
    }
    LaunchedEffect(doubleTap) { if (doubleTap != null) { delay(FS_DOUBLE_TAP_CHAIN_MS); doubleTap = null; skips.clear() } }

    Box(Modifier.fillMaxSize().background(Color.Black).blockInputBehind().testTag("fs_player")
        .focusRequester(focus).focusable()
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (theaterAction(event.key)) {
                TheaterAction.PlayPause -> { tick++; onPlayPause(); true }
                TheaterAction.SeekBack -> { skip(-FS_BACK_SECONDS); true }
                TheaterAction.SeekForward -> { skip(FS_FORWARD_SECONDS); true }
                TheaterAction.Exit -> { if (settingsOpen) settingsOpen = false else onClose(); true }
                TheaterAction.ToggleControls -> { autohide.toggle(System.nanoTime() / 1_000_000); true }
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
        .pointerInput(isLive, total) {
            detectTapGestures(
                onDoubleTap = { offset ->
                    val side = theaterSkipAt(offset.x, size.width.toFloat())
                    if (side != 0) {
                        doubleTap = skips.tap(side > 0, System.nanoTime() / 1_000_000).toLong()
                        skip(side)
                    }
                },
                onTap = { autohide.toggle(System.nanoTime() / 1_000_000) },
            )
        }) {
        // The picture: the decoder's frames when a video is active, otherwise the episode's cover.
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(if (fill) Riff050.Theater.cornerNone else RiffRadius.card)).background(Color.Black)) {
            if (videoUrl != null && !soundOnly) {
                TheaterVideoSurface(videoUrl, quality, playing, fill, Modifier.fillMaxSize())
            } else if (cover != null) {
                cover()
            } else {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Riff050.Theater.pictureTop, Color.Black))))
            }
            // Drag down to leave: the phone's gesture, kept for the mouse.
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { if (draggedDown > 140f) onClose(); draggedDown = 0f },
                    onDragCancel = { draggedDown = 0f },
                    onVerticalDrag = { change, amount -> change.consume(); draggedDown = (draggedDown + amount).coerceAtLeast(0f) },
                )
            })
        }

        doubleTap?.let { seconds ->
            Box(Modifier.align(if (seconds < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = Riff050.Theater.doubleTapInset)
                .clip(CircleShape).background(Color.Black.copy(alpha = Riff050.Theater.doubleTapVeil))
                .padding(horizontal = RiffSpace.block, vertical = RiffSpace.item).testTag("fs_double_tap_total")) {
                RiffText((if (seconds < 0) "−" else "+") + abs(seconds) + " s", style = RiffText.rowTitle, color = RiffColors.white)
            }
        }

        // The controls fade as one piece: the scrim, the words and the timeline.
        val visible = autohide.visible || motion.reduced
        val alpha by animateFloatAsState(if (visible) 1f else 0f, GlassMotion.timed(GlassMotion.pressMs, motion), label = "fs controls")
        if (alpha > .01f) Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.testTag("fs_controls")) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to Color.Black.copy(alpha = Riff050.Theater.scrimTop), .32f to Color.Transparent, .66f to Color.Transparent, 1f to Color.Black.copy(alpha = Riff050.Theater.scrimBottom))))
            Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = Riff050.Theater.controlsSide, vertical = Riff050.Theater.controlsEdge),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RoomButton("Leave the Theater", onClose)
                Column(Modifier.weight(1f)) {
                    RiffText(title, style = RiffText.sectionHeading, color = RiffColors.white, maxLines = 1)
                    if (subtitle.isNotBlank()) RiffText(subtitle, style = RiffText.subtitle,
                        color = RiffColors.white.copy(alpha = RiffOpacity.secondary), maxLines = 1)
                }
                if (isLive) {
                    LiveBadge(tag = "fs_live_badge")
                    if (shouldGoLive(liveOffsetMs)) {
                        RiffButton("Go live", onGoLive, emphasis = ButtonEmphasis.Primary, modifier = Modifier.testTag("fs_go_live"))
                    }
                }
                TheaterIconChip(if (captions) "Captions on" else "Captions", "fs_captions", captions) { onCaptions(!captions) }
                TheaterIconChip("Settings", "fs_settings", settingsOpen) { settingsOpen = !settingsOpen; tick++ }
            }
            Row(Modifier.align(Alignment.Center).fillMaxWidth(), horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically) {
                if (!isLive || total > 0) TheaterSkipChip(-FS_BACK_SECONDS, "fs_back15") { skip(-FS_BACK_SECONDS) }
                Box(Modifier.padding(horizontal = RiffSpace.section).size(Riff050.Theater.play).clip(CircleShape).background(RiffColors.white)
                    .riffClickable(role = Role.Button, label = if (playing) "Pause" else "Play", hover = HoverKind.None, onClick = {
                        tick++; onPlayPause()
                    }).testTag("fs_play"), contentAlignment = Alignment.Center) {
                    RiffIcon(if (playing) RiffIcons.Pause else RiffIcons.Play, tint = RiffColors.ink, modifier = Modifier.size(Riff050.Theater.playGlyph))
                }
                if (!isLive || total > 0) TheaterSkipChip(FS_FORWARD_SECONDS, "fs_fwd30") { skip(FS_FORWARD_SECONDS) }
            }
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = Riff050.Theater.controlsSide, vertical = Riff050.Theater.controlsEdge),
                verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                TheaterTimeline(total = total, position = shownPosition, chapters = chapters, episode = episode,
                    onScrubStart = { scrubMs = it; scrubbing = true; tick++ },
                    onScrubMove = { scrubMs = it },
                    onScrubEnd = { onSeek(it); scrubbing = false; tick++ })
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    if (isLive) {
                        RiffText(if (liveOffsetMs > 0) "−" + episodeClock(extraBehindLiveMs(liveOffsetMs)) else "Live edge",
                            style = RiffText.subtitle, color = RiffColors.white.copy(alpha = RiffOpacity.secondary))
                    } else {
                        RiffText(episodeClock(shownPosition) + " / " + episodeClock(total), style = RiffText.subtitle,
                            color = RiffColors.white.copy(alpha = RiffOpacity.secondary), modifier = Modifier.testTag("fs_clock"))
                        TheaterIconChip(speedLabel(speed), "fs_speed", false) { onSpeed(nextSpeed(speed)) }
                        TheaterIconChip("Sleep", "fs_sleep", false) { onSleep(nextSleepMinutes(0)) }
                    }
                    Spacer(Modifier.weight(1f))
                    TheaterIconChip("Sound only", "fs_sound_only", soundOnly, onSoundOnly)
                    RiffSlider(label = "Volume", value = volume, range = 0f..1f, onChange = onVolume,
                        modifier = Modifier.width(Riff050.Theater.volumeWidth).testTag("fs_volume"), step = .01f, valueText = { "${(it * 100).roundToInt()}%" })
                }
            }
            if (settingsOpen) TheaterSettings(quality = quality, captions = captions, speed = speed, isLive = isLive,
                soundOnly = soundOnly, onQuality = onQuality, onCaptions = onCaptions, onSpeed = onSpeed, onSleep = onSleep,
                onSoundOnly = onSoundOnly, onClose = { settingsOpen = false; tick++ }, modifier = Modifier.align(Alignment.CenterEnd))
        }
    }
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

@Composable private fun TheaterSkipChip(seconds: Int, tag: String, onClick: () -> Unit) {
    val back = seconds < 0
    Box(Modifier.size(Riff050.Theater.skip).clip(CircleShape).background(Color.White.copy(alpha = Riff050.Theater.skipFill))
        .riffClickable(role = Role.Button, label = (if (back) "Back " else "Forward ") + abs(seconds) + " seconds",
            hover = HoverKind.None, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RiffIcon(RiffIcons.Refresh, tint = RiffColors.white, modifier = Modifier.size(Riff050.Theater.skipGlyph).graphicsLayer { if (!back) scaleX = -1f })
            RiffText(abs(seconds).toString(), style = RiffText.subtitle, color = RiffColors.white)
        }
    }
}

@Composable private fun TheaterIconChip(label: String, tag: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = Riff050.Theater.chipHeight).clip(CircleShape)
        .background(if (selected) RiffColors.white.copy(alpha = Riff050.Theater.chipOn) else Color.White.copy(alpha = Riff050.Theater.chipOff))
        .riffClickable(role = Role.Button, label = label, hover = HoverKind.None, onClick = onClick)
        .padding(horizontal = Riff050.Theater.chipPadX, vertical = Riff050.Theater.chipPadY).testTag(tag), contentAlignment = Alignment.Center) {
        RiffText(label, style = RiffText.subtitle, color = if (selected) RiffColors.ink else RiffColors.white, maxLines = 1)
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
    Box(Modifier.fillMaxWidth().height(Riff050.Theater.timeline).onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
        .onPointerEvent(PointerEventType.Move) { event -> hoverX = event.changes.firstOrNull()?.position?.x ?: -1f }
        .onPointerEvent(PointerEventType.Exit) { hoverX = -1f }
        .pointerInput(total, chapters) {
            detectDragGestures(
                onDragStart = { offset -> lastX = offset.x; dragging = true; onScrubStart(at(offset.x)) },
                onDragEnd = { dragging = false; onScrubEnd(at(lastX)) },
                onDragCancel = { dragging = false },
                onDrag = { change, _ -> change.consume(); lastX = change.position.x; onScrubMove(at(change.position.x)) },
            )
        }
        .pointerInput(total) { detectTapGestures { offset -> val target = at(offset.x); onScrubStart(target); onScrubEnd(target) } }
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
    var frame by remember(source) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(source) { mutableStateOf(false) }
    val session = remember(source, quality) { arrayOfNulls<DesktopVideoFrameSession>(1) }
    DisposableEffect(source, quality) {
        val decoder = DesktopVideoDecoders.current
        if (!decoder.available) { failed = true; return@DisposableEffect onDispose { } }
        val opened = decoder.open(source, maxSize = maxOf(maxWidth, maxHeight), maxFps = 30,
            onFrame = { frame = it }, onEnded = { }, onError = { failed = true })
        session[0] = opened
        onDispose { session[0] = null; runCatching { opened?.close() }; frame = null }
    }
    // Play and pause without reopening the decoder or flushing its buffer: only a quality change does that.
    LaunchedEffect(playing, source, quality) { if (playing) session[0]?.play() else session[0]?.pause() }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        val picture = frame
        if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = if (fill) ContentScale.Crop else ContentScale.Fit)
        else if (failed) RiffText("Picture not available on this PC yet", style = RiffText.subtitle,
            color = RiffColors.white.copy(alpha = RiffOpacity.secondary))
    }
}

/** The right-hand settings bench: quality, captions, speed, sleep timer and the sound-only switch. */
@Composable private fun TheaterSettings(quality: String, captions: Boolean, speed: Float, isLive: Boolean, soundOnly: Boolean,
    onQuality: (String) -> Unit, onCaptions: (Boolean) -> Unit, onSpeed: (Float) -> Unit, onSleep: (Int) -> Unit,
    onSoundOnly: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.width(Riff050.Theater.benchWidth).fillMaxHeight().background(Riff050.Theater.bench.copy(alpha = Riff050.Theater.benchVeil))
        .padding(RiffSpace.block).testTag("fs_settings_panel"), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RiffText("Theater", style = RiffText.sectionHeading, color = RiffColors.white, modifier = Modifier.weight(1f))
            RiffLink("Close", onClose)
        }
        RiffText("Video quality", style = RiffText.subtitle, color = RiffColors.muted)
        allowedQualities().forEach { choice ->
            TheaterSettingRow(choice.label, checkedVideoQuality(quality) == choice.label, "fs_quality_${choice.key}") { onQuality(choice.label) }
        }
        if (!isLive) {
            RiffText("Playback speed", style = RiffText.subtitle, color = RiffColors.muted)
            FS_SPEEDS.forEach { rate -> TheaterSettingRow(speedLabel(rate), abs(speed - rate) < .01f, "fs_speed_$rate") { onSpeed(rate) } }
        }
        RiffText("Captions", style = RiffText.subtitle, color = RiffColors.muted)
        TheaterSettingRow(if (captions) "Captions on" else "Captions off", captions, "fs_captions_row") { onCaptions(!captions) }
        RiffText("Sleep timer", style = RiffText.subtitle, color = RiffColors.muted)
        FS_SLEEP_PRESETS.forEach { minutes ->
            TheaterSettingRow(if (minutes == 0) "Off" else "$minutes min", false, "fs_sleep_$minutes") { onSleep(minutes) }
        }
        RiffButton(if (soundOnly) "Picture on" else "Sound only", onSoundOnly, emphasis = ButtonEmphasis.Secondary,
            modifier = Modifier.fillMaxWidth().testTag("fs_sound_only_row"))
    }
}

@Composable private fun TheaterSettingRow(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Row(Modifier.fillMaxWidth().heightIn(min = Riff050.Theater.settingRow).clip(RoundedCornerShape(RiffRadius.card))
        .riffClickable(role = Role.Button, label = label, hover = HoverKind.None, onClick = onClick).padding(horizontal = RiffSpace.item)
        .testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        RiffText(label, style = RiffText.body, color = if (selected) accent else RiffColors.white,
            modifier = Modifier.weight(1f), maxLines = 1)
        if (selected) RiffIcon(RiffIcons.Check, tint = accent, modifier = Modifier.size(Riff050.Theater.check))
    }
}

/** The controls' auto-hide loop asks its clock how long is left this often; it is not a motion length. */
private const val TheaterAutoHidePollMs = 200L
