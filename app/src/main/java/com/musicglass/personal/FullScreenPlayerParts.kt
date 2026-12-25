package com.musicglass.personal

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

/**
 * Riff-pink timeline for the full-screen video player:
 * played #ff4f8b, loaded at 55 %, rest at 28 %, with chapter gaps.
 * Scrubbing thickens the bar, previews the film frame and time above the finger, and fires a haptic tick per chapter.
 */
@Composable internal fun FullScreenTimeline(
    durationMs: Long,
    isLive: Boolean,
    chapters: List<Chapter>,
    film: EpisodeFilm?,
    at: () -> Long,
    buffered: () -> Long,
    scrubbing: Boolean,
    onScrubStart: (Long) -> Unit,
    onScrubMove: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    modifier: Modifier = Modifier,
    marks: List<BarMark> = emptyList(),
) {
    val heat = LocalWatchedMost.current; val tint = LocalFullScreenTint.current; val own = tint == RiffFullPlayer.pink
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current
    val now by rememberUpdatedState(at)
    val loaded by rememberUpdatedState(buffered)
    val maxMs = durationMs.coerceAtLeast(0L)
    var widthPx by remember { mutableIntStateOf(1) }
    var scrubChapter by remember { mutableIntStateOf(-1) }
    val barHeight by animateDpAsState(if (scrubbing) RiffFullPlayer.barScrub else RiffFullPlayer.barIdle, GlassMotion.timed(GlassMotion.pressMs, motion), label = "fs bar")
    val thumbSize by animateDpAsState(if (scrubbing) RiffFullPlayer.thumbScrub else RiffFullPlayer.thumb, GlassMotion.timed(GlassMotion.pressMs, motion), label = "fs thumb")

    fun msForX(x: Float): Long {
        if (maxMs <= 0L) return 0L
        val raw = ((x / widthPx.coerceAtLeast(1)).coerceIn(0f, 1f) * maxMs).toLong()
        return if (isLive) clampLiveSeekMs(raw, maxMs) else raw.coerceIn(0L, maxMs)
    }
    fun notifyChapter(ms: Long) {
        if (chapters.isEmpty()) return
        val idx = chapterAt(chapters, ms)
        if (idx != scrubChapter) {
            if (scrubChapter >= 0) uiHaptic(HapticCue.Mark)
            scrubChapter = idx
        }
    }

    val second by remember(maxMs) { derivedStateOf { (now() / 1000L).toInt() } }
    val spokenTime = episodeClock(second * 1000L)
    val scrubLabel = string(R.string.position)

    Column(modifier.fillMaxWidth()) {
        if (scrubbing && maxMs > 0L) {
            val fraction = (now().toFloat() / maxMs).coerceIn(0f, 1f)
            val previewW = with(density) { RiffFullPlayer.previewWidth.toPx() }
            val xPx = (fraction * widthPx - previewW / 2f).coerceIn(0f, (widthPx - previewW).coerceAtLeast(0f)).roundToInt()
            Column(Modifier.offset { IntOffset(xPx, 0) }.width(RiffFullPlayer.previewWidth).padding(bottom = RiffSpace.item).testTag("fs_scrub_preview"),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (film != null && !film.still) {
                    Box(Modifier.size(RiffFullPlayer.previewWidth, RiffFullPlayer.previewHeight).clip(RoundedCornerShape(RiffFullPlayer.previewCorner)).background(Color.Black)) {
                        FilmPicture(film, maxMs, "fs_scrub_frame", at)
                    }
                }
                Text(episodeClock(now()), color = White, style = RiffFullPlayer.clock, modifier = Modifier.padding(top = RiffSpace.tight))
            }
        }
        Box(Modifier.fillMaxWidth().height(RiffFullPlayer.barTouch).onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .semantics {
                contentDescription = scrubLabel
                stateDescription = spokenTime
                progressBarRangeInfo = ProgressBarRangeInfo(second.toFloat(), 0f..(maxMs / 1000f).coerceAtLeast(1f))
                setProgress { to ->
                    val target = (to * 1000f).toLong().let { if (isLive) clampLiveSeekMs(it, maxMs) else it.coerceIn(0L, maxMs) }
                    onScrubStart(target); onScrubEnd(target); true
                }
            }
            .pointerInput(maxMs, isLive, chapters) {
                detectTapGestures { offset ->
                    val target = msForX(offset.x)
                    onScrubStart(target); onScrubEnd(target)
                }
            }
            .pointerInput(maxMs, isLive, chapters) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val target = msForX(offset.x)
                        scrubChapter = if (chapters.isEmpty()) -1 else chapterAt(chapters, target)
                        onScrubStart(target)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val target = msForX(change.position.x)
                        notifyChapter(target)
                        onScrubMove(target)
                    },
                    onDragEnd = { onScrubEnd(now()); scrubChapter = -1 },
                    onDragCancel = { onScrubEnd(now()); scrubChapter = -1 },
                )
            }
            .drawBehind {
                val h = barHeight.toPx()
                val top = (size.height - h) / 2f
                if (scrubbing) watchedMost(heat, top, RiffFullPlayer.barTouch.toPx() * 1.1f)
                val r = CornerRadius(h / 2f)
                val playedFrac = if (maxMs > 0L) (now().toFloat() / maxMs).coerceIn(0f, 1f) else if (isLive) 1f else 0f
                val loadedFrac = if (maxMs > 0L) (loaded().toFloat() / maxMs).coerceIn(playedFrac, 1f) else playedFrac
                drawRoundRect(if (own) RiffFullPlayer.track else White.copy(alpha = .3f), Offset(0f, top), Size(size.width, h), r)
                if (loadedFrac > 0f) drawRoundRect(if (own) RiffFullPlayer.loaded else White.copy(alpha = .35f), Offset(0f, top), Size(size.width * loadedFrac, h), r)
                if (playedFrac > 0f) drawRoundRect(tint, Offset(0f, top), Size(size.width * playedFrac, h), r)
                if (maxMs > 0L) marks.forEach { m ->
                    val from = (m.startMs.toFloat() / maxMs).coerceIn(0f, 1f) * size.width; val to = (m.endMs.toFloat() / maxMs).coerceIn(0f, 1f) * size.width
                    drawRoundRect(m.color, Offset(from, top), Size((to - from).coerceAtLeast(h), h), r)
                }
                if (maxMs > 0L && chapters.size > 1) {
                    val gap = RiffFullPlayer.chapterGap.toPx()
                    chapters.drop(1).forEach { c ->
                        val cx = (c.startMs.toFloat() / maxMs).coerceIn(0f, 1f) * size.width
                        drawRect(Color.Black, Offset(cx - gap / 2f, top), Size(gap, h))
                    }
                }
                val thumbR = thumbSize.toPx() / 2f
                drawCircle(tint, thumbR, Offset((playedFrac * size.width).coerceIn(thumbR, (size.width - thumbR).coerceAtLeast(thumbR)), size.height / 2f))
            }
            .testTag("fs_timeline"))
    }
}

/** A film or a station of Listen's over the whole screen: what it is and what its player may do. */
internal class FullFilm(val title: String, val subtitle: String, val isLive: Boolean, val playback: PlaybackGateway, val film: EpisodeFilm?, val chapters: List<Chapter>, val onSoundOnly: () -> Unit, val onNotice: (String) -> Unit, val onClose: () -> Unit)
/** Riff Lite's player for it. */
@Composable internal fun FullFilm.Plain(picture: @Composable BoxScope.(VideoZoom) -> Unit) = FullScreenPlayer(title, subtitle, isLive, playback, film, chapters, onSoundOnly = onSoundOnly, onNotice = onNotice, onClose = onClose, videoContent = picture)

/** Right-side settings panel: quality (capped at 480p on mobile data), speed, captions, sleep timer, sound only. */
@Composable internal fun FullScreenSettingsPanel(
    metered: Boolean,
    isLive: Boolean,
    playback: PlaybackGateway,
    onSoundOnly: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val speed by remember(playback) { derivedStateOf { playback.state.speed } }
    val watching = playback.state.watch; val qualities = remember(metered, watching) { allowedQualities(metered, watching) }
    Column(modifier.width(RiffFullPlayer.panelWidth).fillMaxHeight().background(RiffFullPlayer.panel)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical))
        .padding(RiffSpace.block).verticalScroll(rememberScrollState()).testTag("fs_settings_panel")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(string(R.string.fs_settings), color = White, style = RiffFullPlayer.panelTitle, modifier = Modifier.semantics { heading() })
            RoomButton(Icons.Rounded.Close, string(R.string.close), "fs_settings_close", size = RiffSpace.touch, onClick = onClose)
        }
        Spacer(Modifier.height(RiffSpace.item))
        val own = ownServer(playback.state.mediaId)
        if (!own) Text(string(R.string.fs_quality), color = Muted, style = RiffFullPlayer.subtitle)
        if (!own) qualities.forEach { q ->
            val selected = PlaybackModes.quality == q
            SettingsRow(string(q.labelRes), selected, "fs_quality_${if (q == VideoQuality.Auto) "auto" else q.maxHeight}") {
                uiHaptic(HapticCue.Selection); PlaybackModes.quality = q
            }
        }
        if (!isLive) {
            Spacer(Modifier.height(RiffSpace.rowGap))
            Text(string(R.string.playback_speed), color = Muted, style = RiffFullPlayer.subtitle)
            FS_SPEEDS.forEach { s ->
                SettingsRow(playbackSpeedLabel(s), kotlin.math.abs(speed - s) < .01f, "fs_speed_$s") {
                    uiHaptic(HapticCue.Selection); playback.setPlaybackSpeed(s)
                }
            }
        }
        Spacer(Modifier.height(RiffSpace.rowGap))
        Text(string(R.string.fs_captions), color = Muted, style = RiffFullPlayer.subtitle)
        SettingsRow(string(if (PlaybackModes.captions) R.string.fs_captions_on else R.string.fs_captions_off), PlaybackModes.captions, "fs_captions") {
            uiHaptic(HapticCue.Selection); PlaybackModes.captions = !PlaybackModes.captions
        }
        Spacer(Modifier.height(RiffSpace.rowGap))
        Text(string(R.string.sleep_timer), color = Muted, style = RiffFullPlayer.subtitle)
        FS_SLEEP_PRESETS.forEach { mins ->
            val label = if (mins == 0) string(R.string.fs_sleep_off) else string(R.string.fs_sleep_minutes, mins)
            SettingsRow(label, false, "fs_sleep_$mins") { uiHaptic(HapticCue.Selection); playback.setSleepTimer(mins); onClose() }
        }
        Spacer(Modifier.height(RiffSpace.rowGap))
        Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch).clip(RoundedCornerShape(RiffFullPlayer.previewCorner))
            .background(White.copy(alpha = .12f)).clickable(role = Role.Button) { uiHaptic(); onSoundOnly() }
            .padding(horizontal = RiffSpace.rowGap).testTag("fs_sound_only"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Icon(Icons.Rounded.Headphones, null, tint = White, modifier = Modifier.size(RiffSpace.icon))
            Text(string(R.string.fs_sound_only), color = White, style = RiffFullPlayer.panelRow)
        }
    }
}

@Composable private fun SettingsRow(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    val tint = LocalFullScreenTint.current
    Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch).clip(RoundedCornerShape(RiffFullPlayer.previewCorner))
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = RiffSpace.item).testTag(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = if (selected) tint else White, style = RiffFullPlayer.panelRow, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (selected) Icon(Icons.Rounded.Check, null, tint = tint, modifier = Modifier.size(RiffSpace.icon))
    }
}

/** Right-side chapters panel for podcasts in full screen. */
@Composable internal fun FullScreenChaptersPanel(chapters: List<Chapter>, at: () -> Long, onSeek: (Long) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val now by rememberUpdatedState(at)
    val current by remember(chapters) { derivedStateOf { chapterAt(chapters, now()) } }
    Column(modifier.width(RiffFullPlayer.panelWidth).fillMaxHeight().background(RiffFullPlayer.panel)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical))
        .padding(RiffSpace.block).verticalScroll(rememberScrollState()).testTag("fs_chapters_panel")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(string(R.string.fs_chapters), color = White, style = RiffFullPlayer.panelTitle, modifier = Modifier.semantics { heading() })
            RoomButton(Icons.Rounded.Close, string(R.string.close), "fs_chapters_close", size = RiffSpace.touch, onClick = onClose)
        }
        Spacer(Modifier.height(RiffSpace.item))
        chapters.forEachIndexed { idx, ch ->
            val here = idx == current; val tint = LocalFullScreenTint.current
            Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch).clip(RoundedCornerShape(RiffFullPlayer.previewCorner))
                .clickable(role = Role.Button) { uiHaptic(HapticCue.Selection); onSeek(ch.startMs); onClose() }
                .padding(horizontal = RiffSpace.item).testTag("fs_chapter_item_$idx"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
                Text(episodeClock(ch.startMs), color = if (here) tint else Muted, style = RiffFullPlayer.clock)
                Text(ch.title, color = if (here) tint else White, style = RiffFullPlayer.panelRow, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }
    }
}
