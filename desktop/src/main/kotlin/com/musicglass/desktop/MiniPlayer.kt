package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The mini player's own numbers (vision 1.5): compact 360x132, expanded 360x460, 96 dp artwork, 32 dp Pill circles and a
 * 38 dp play circle. The small paddings live here so the screens carry no literal sizes.
 */
internal object RiffMini {
    val artwork = 96.dp
    val artworkCorner = 8.dp
    val circle = 32.dp
    val glyph = 18.dp
    val smallGlyph = 14.dp
    val playCircle = 38.dp
    val iconButton = 28.dp
    val pad = 12.dp
    val topPad = 6.dp
    val gap = 6.dp
    val seekHeight = 3.dp
    val seekTouch = 20.dp
    val titleSize = 15.sp
    val artistSize = 13.sp
    const val expandedArtworkShare = .40f
    const val sideFade = .55f
    const val shelf = .70f
}

private val MiniInk = Color(0xFF120A16)
private fun Color.darker(factor: Float) = Color(red * factor, green * factor, blue * factor)

/**
 * Recovery R4.10 (vision 1.5): the mini player. Its own colour backdrop (the artwork's readable tone, M9), the artwork
 * fading into it, the compact row of Pill-glass controls with the seek bar and times, and the expanded lyrics view. The
 * two contents cross-fade (M29); the title rolls on a song change (M16). The window itself is the main window resized -
 * the G1 note records that.
 */
@Composable
internal fun MiniPlayerContent(
    currentTrack: SongItem, isPlaying: Boolean, isBuffering: Boolean = false, position: State<Long>,
    volume: Float, isExpanded: Boolean, isAlwaysOnTop: Boolean = false, isSaved: Boolean = false,
    onTogglePlay: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onSeek: (Long) -> Unit = {},
    onVolumeChange: (Float) -> Unit = {}, onToggleAlwaysOnTop: () -> Unit = {}, onToggleExpand: () -> Unit,
    onRestoreMain: () -> Unit, onToggleLike: () -> Unit = {}, modifier: Modifier = Modifier,
) {
    val positionMs by position
    val motion = LocalMotionPolicy.current
    val tone by rememberArtworkTone(currentTrack)
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(
        listOf(tone, tone.darker(RiffMini.shelf), MiniInk)))) {
        AnimatedContent(targetState = isExpanded,
            transitionSpec = {
                fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) togetherWith
                    fadeOut(GlassMotion.exit(GlassMotion.screenMs, motion))
            }, label = "mini layout") { expanded ->
            if (expanded) MiniExpanded(currentTrack, isPlaying, position, positionMs, tone, isAlwaysOnTop,
                isSaved, onTogglePlay, onNext, onPrevious, onSeek, onToggleAlwaysOnTop, onToggleExpand,
                onRestoreMain, onToggleLike)
            else MiniCompact(currentTrack, isPlaying, positionMs, tone, isAlwaysOnTop, isSaved,
                onTogglePlay, onNext, onPrevious, onSeek, onToggleAlwaysOnTop, onToggleExpand, onRestoreMain,
                onToggleLike)
        }
    }
}

@Composable
private fun MiniCompact(
    currentTrack: SongItem, isPlaying: Boolean, positionMs: Long, tone: Color, pinned: Boolean, saved: Boolean,
    onTogglePlay: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onSeek: (Long) -> Unit,
    onTogglePin: () -> Unit, onToggleExpand: () -> Unit, onRestore: () -> Unit, onToggleLike: () -> Unit,
) {
    val motion = LocalMotionPolicy.current
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize().padding(RiffMini.pad), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(RiffMini.artwork).clip(RoundedCornerShape(RiffMini.artworkCorner))) {
                RiffSongContextMenu(currentTrack) {
                    Box(Modifier.fillMaxSize().trackArtwork(currentTrack, 512))
                }
                Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                    listOf(Color.Transparent, Color.Transparent, tone), startX = 0f)))
            }
            Spacer(Modifier.width(RiffMini.pad))
            Column(Modifier.weight(1f)) {
                AnimatedContent(targetState = currentTrack,
                    transitionSpec = {
                        fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith
                            fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))
                    }, label = "mini title") { song ->
                    RiffText(song.title, style = RiffText.rowTitle.copy(fontSize = RiffMini.titleSize),
                        color = RiffColors.white, maxLines = 1)
                }
                RiffText(if (isPlaying) currentTrack.artist else "Paused",
                    style = RiffText.subtitle.copy(fontSize = RiffMini.artistSize),
                    color = RiffColors.muted, maxLines = 1)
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
        Row(Modifier.align(Alignment.TopEnd).padding(RiffMini.topPad), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            MiniIconButton("Back to the full window", RiffIcons.Restore, onRestore)
            MiniIconButton("Lyrics", RiffIcons.Lyrics, onToggleExpand)
            MiniIconButton(if (pinned) "Unpin" else "Always on top", RiffIcons.ArrowUp, onTogglePin)
        }
        MiniSeekWithTimes(positionMs, currentTrack.durationMs, onSeek,
            Modifier.align(Alignment.BottomCenter).padding(horizontal = RiffMini.pad, vertical = RiffMini.topPad))
    }
}

@Composable
private fun MiniExpanded(
    currentTrack: SongItem, isPlaying: Boolean, position: State<Long>, positionMs: Long,
    tone: Color, pinned: Boolean, saved: Boolean, onTogglePlay: () -> Unit, onNext: () -> Unit,
    onPrevious: () -> Unit, onSeek: (Long) -> Unit, onTogglePin: () -> Unit, onToggleExpand: () -> Unit,
    onRestore: () -> Unit, onToggleLike: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(RiffMini.expandedArtworkShare)) {
            RiffSongContextMenu(currentTrack) {
                Box(Modifier.fillMaxSize().trackArtwork(currentTrack, 1024))
            }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                listOf(Color.Transparent, Color.Transparent, tone), startY = 0f)))
        }
        Box(Modifier.fillMaxWidth().weight(1f - RiffMini.expandedArtworkShare - .25f).padding(horizontal = RiffMini.pad)) {
            LyricsView(currentTrack, position, onSeek, surface = LyricsSurface.Player)
        }
        Column(Modifier.fillMaxWidth().weight(.25f).padding(RiffMini.pad)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically) {
                MiniCircle("Previous", RiffIcons.Previous, onPrevious)
                Spacer(Modifier.width(RiffSpace.block))
                MiniPlay(isPlaying, onTogglePlay)
                Spacer(Modifier.width(RiffSpace.block))
                MiniCircle("Next", RiffIcons.Next, onNext)
                Spacer(Modifier.width(RiffSpace.item))
                MiniLike(saved, onToggleLike)
            }
            MiniSeekWithTimes(positionMs, currentTrack.durationMs, onSeek, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                MiniIconButton("Compact", RiffIcons.ArrowDown, onToggleExpand)
            }
        }
    }
    Row(Modifier.align(Alignment.TopEnd).padding(RiffMini.topPad), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        MiniIconButton("Back to the full window", RiffIcons.Restore, onRestore)
        MiniIconButton(if (pinned) "Unpin" else "Always on top", RiffIcons.ArrowUp, onTogglePin)
    }
    }
}

@Composable
private fun MiniCircle(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Box(Modifier.size(RiffMini.circle).clip(CircleShape).riffGlass(RiffGlassRole.Pill, CircleShape)
        .riffClickable(role = Role.Button, label = label, hover = HoverKind.None, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffMini.glyph))
    }
}

@Composable
private fun MiniIconButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Box(Modifier.size(RiffMini.iconButton).clip(CircleShape)
        .riffClickable(role = Role.Button, label = label, hover = HoverKind.None, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = RiffColors.white.copy(alpha = RiffOpacity.nearOpaque),
            modifier = Modifier.size(RiffMini.smallGlyph))
    }
}

@Composable
private fun MiniPlay(isPlaying: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(RiffMini.playCircle).clip(CircleShape).background(RiffColors.white)
        .riffClickable(role = Role.Button, label = if (isPlaying) "Pause" else "Play", hover = HoverKind.None, onClick = onClick)
        .semantics { contentDescription = if (isPlaying) "Pause" else "Play" }, contentAlignment = Alignment.Center) {
        RiffIcon(if (isPlaying) RiffIcons.Pause else RiffIcons.Play, tint = RiffColors.ink,
            modifier = Modifier.size(RiffMini.glyph))
    }
}

@Composable
private fun MiniLike(saved: Boolean, onClick: () -> Unit) {
    val motion = LocalMotionPolicy.current
    val tint by animateColorAsState(if (saved) RiffColors.pink else RiffColors.white,
        GlassMotion.timed(GlassMotion.selectionMs, motion), label = "mini like")
    Box(Modifier.size(RiffMini.circle).clip(CircleShape).riffGlass(RiffGlassRole.Pill, CircleShape)
        .riffClickable(role = Role.Button, label = if (saved) "Unlike" else "Like", hover = HoverKind.None, onClick = onClick)
        .semantics { contentDescription = if (saved) "Unlike" else "Like" }, contentAlignment = Alignment.Center) {
        RiffLikeIcon(saved, tint, Modifier.size(RiffMini.glyph))
    }
}

/** The seek bar with both times; a tap seeks. */
@Composable
private fun MiniSeekWithTimes(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val fraction = (positionMs.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RiffText(formatDuration(positionMs), style = RiffText.subtitle, color = RiffColors.muted)
        Spacer(Modifier.width(RiffSpace.item))
        Box(Modifier.weight(1f).height(RiffMini.seekTouch).pointerInput(durationMs) {
            detectTapGestures { offset ->
                onSeek((offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f).times(durationMs).toLong())
            }
        }, contentAlignment = Alignment.CenterStart) {
            Canvas(Modifier.fillMaxWidth().height(RiffMini.seekHeight)) {
                val corner = CornerRadius(size.height / 2)
                drawRoundRect(RiffColors.white.copy(alpha = RiffOpacity.selected), cornerRadius = corner)
                drawRoundRect(RiffColors.white, size = Size(size.width * fraction, size.height), cornerRadius = corner)
            }
        }
        Spacer(Modifier.width(RiffSpace.item))
        RiffText(formatDuration(durationMs), style = RiffText.subtitle, color = RiffColors.muted)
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
