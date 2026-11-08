package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun MiniPlayerContent(currentTrack: SongItem, isPlaying: Boolean, isBuffering: Boolean = false, position: State<Long>, volume: Float, isExpanded: Boolean, isAlwaysOnTop: Boolean = false, onTogglePlay: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onSeek: (Long) -> Unit = {}, onVolumeChange: (Float) -> Unit = {}, onToggleAlwaysOnTop: () -> Unit = {}, onToggleExpand: () -> Unit, onRestoreMain: () -> Unit, modifier: Modifier = Modifier) {
    // PLAN.md Task 3.2: only this composable reads the clock, so a tick recomposes it and not the shell.
    val positionMs by position

    Column(
        modifier = modifier
            .fillMaxSize()
            .riffGlassPanel()
            .padding(horizontal=14.dp,vertical=if(isExpanded)14.dp else 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        if (!isExpanded) {
            // ==========================================
            // COMPACT MODE (360x160)
            // ==========================================
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RiffSongContextMenu(currentTrack) { Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .trackArtwork(currentTrack)
                ) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    androidx.compose.foundation.text.BasicText(currentTrack.title,style=RiffText.body.copy(fontFamily = InterFamily,fontSize=15.sp,color=RiffColors.white),maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Spacer(Modifier.height(2.dp))
                    androidx.compose.foundation.text.BasicText(if(isBuffering)"Buffering..."else currentTrack.artist,style=RiffText.body.copy(fontFamily = InterFamily,fontSize=12.sp,color=RiffColors.muted),maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }

                // Always on top toggle pin
                RiffTooltip("Always on top") { Box(
                    modifier = Modifier
                        .size(RiffDesktop.iconTarget)
                        .clip(CircleShape)
                        .riffClickable(role = Role.Button, onClickLabel = "Always on top", onClick = onToggleAlwaysOnTop)
                        .semantics { contentDescription = "Always on top" },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.size(10.dp)) {
                        val color = if (isAlwaysOnTop) RiffColors.pink else RiffColors.muted
                        drawCircle(color, radius = 3.dp.toPx())
                        drawLine(color, Offset(size.width * 0.5f, size.height * 0.5f), Offset(size.width * 0.5f, size.height), strokeWidth = 1.5.dp.toPx())
                    }
                }
 }
                Spacer(Modifier.width(4.dp))

                // Expand toggle
                RiffTooltip("Expand Mini-Player") { Box(
                    modifier = Modifier
                        .size(RiffDesktop.iconTarget)
                        .clip(CircleShape)
                        .riffClickable(role = Role.Button, onClickLabel = "Expand Mini-Player", onClick = onToggleExpand)
                        .semantics { contentDescription = "Expand Mini-Player" },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.size(10.dp)) {
                        val stroke = 1.6.dp.toPx()
                        drawLine(RiffColors.muted, Offset(0f, size.height * 0.7f), Offset(size.width * 0.5f, size.height * 0.2f), strokeWidth = stroke)
                        drawLine(RiffColors.muted, Offset(size.width, size.height * 0.7f), Offset(size.width * 0.5f, size.height * 0.2f), strokeWidth = stroke)
                    }
                }
 }
                Spacer(Modifier.width(4.dp))

                // Restore Main
                RiffTooltip("Restore Main Workspace") { Box(
                    modifier = Modifier
                        .size(RiffDesktop.iconTarget)
                        .clip(CircleShape)
                        .riffClickable(role = Role.Button, onClickLabel = "Restore Main Workspace", onClick = onRestoreMain)
                        .semantics { contentDescription = "Restore Main Workspace" },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.size(10.dp)) {
                        drawRect(RiffColors.muted, style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
                    }
                }
 }            }

            // Compact Transport row
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniTransportButton("Previous", onClick = onPrevious) {color->RiffIcon(RiffIcons.Previous,tint=color)}

                // Play / Pause Circle
                RiffTooltip("Play or pause") { Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(RiffColors.white)
                        .riffClickable(role = Role.Button, onClick = onTogglePlay),
                    contentAlignment = Alignment.Center
                ) {
                    RiffIcon(if(isPlaying)RiffIcons.Pause else RiffIcons.Play,if(isPlaying)"Pause"else"Play",tint=RiffColors.ink)
                }
 }
                MiniTransportButton("Next", onClick = onNext) {color->RiffIcon(RiffIcons.Next,tint=color)}
            }
        } else {
            // ==========================================
            // EXPANDED MODE (360x460)
            // ==========================================
            // Header bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RiffText("Now Playing", style=RiffText.subtitle, color=RiffColors.muted)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isAlwaysOnTop) RiffColors.pink.copy(alpha = 0.25f) else Color.Transparent)
                            .riffClickable(onClick = onToggleAlwaysOnTop)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        RiffText(if (isAlwaysOnTop) "Pinned" else "Pin", style=RiffText.subtitle, color=if (isAlwaysOnTop) RiffColors.pink else RiffColors.muted)
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .riffClickable(onClick = onToggleExpand)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        RiffText("Compact", style=RiffText.subtitle, color=RiffColors.muted)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Bounded Album Art
            RiffSongContextMenu(currentTrack) { Box(
                modifier = Modifier
                    .size(160.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .trackArtwork(currentTrack)
                    .border(1.dp, RiffColors.white.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            ) }

            Spacer(Modifier.height(10.dp))

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                androidx.compose.foundation.text.BasicText(currentTrack.title,style=RiffText.rowTitle.copy(fontFamily = InterFamily,color=RiffColors.white),maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                androidx.compose.foundation.text.BasicText(if(isBuffering)"Buffering..."else currentTrack.artist,style=RiffText.subtitle.copy(fontFamily = InterFamily,color=RiffColors.muted),maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }

            // Real-time current lyric line
            val host=LocalDesktopHost.current
            val state=host?.state?.collectAsState()?.value
            val loaded=(state?.lyricsState as? LyricsLoadState.Loaded)?.takeIf{state.lyricsTrackId==currentTrack.id}
            var frameNanos by remember(currentTrack.id){mutableLongStateOf(System.nanoTime())}
            LaunchedEffect(host,currentTrack.id){while(true)withFrameNanos{frameNanos=System.nanoTime()}}
            val presented=LyricsPresentationClock.position(host?.clockAnchor?.value,state?.currentEntryId,state?.isPlaying==true&&!state.isBuffering,frameNanos,positionMs,currentTrack.durationMs)
            val lyricLines=remember(loaded?.document){loaded?.document?.let{if(it.timed)withInstrumentalGaps(it.lines)else it.lines}.orEmpty()}
            val currentLine=miniLyricText(loaded,presented,lyricLines)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp),
                contentAlignment = Alignment.Center
            ) {
                if (currentLine != null) {
                    androidx.compose.foundation.text.BasicText(currentLine,style=RiffText.body.copy(fontFamily = InterFamily,fontSize=13.sp,color=RiffColors.pink),maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }

            // Seek slider
            val progressFraction = (positionMs.toFloat() / currentTrack.durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RiffText(formatDuration(positionMs), style=RiffText.subtitle, color=RiffColors.muted)
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(16.dp)
                        .pointerInput(currentTrack.durationMs) {
                            detectTapGestures { offset ->
                                val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                onSeek((frac * currentTrack.durationMs).toLong())
                            }
                        },
                    contentAlignment = Alignment.CenterStart
                ) {
                    Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                        val corner = CornerRadius(size.height / 2)
                        drawRoundRect(RiffColors.white.copy(alpha = 0.15f), cornerRadius = corner)
                        drawRoundRect(RiffColors.white, size = Size(size.width * progressFraction, size.height), cornerRadius = corner)
                    }
                }
                Spacer(Modifier.width(8.dp))
                RiffText(formatDuration(currentTrack.durationMs), style=RiffText.subtitle, color=RiffColors.muted)
            }

            // Transport row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniTransportButton("Previous", onClick = onPrevious) {color->RiffIcon(RiffIcons.Previous,tint=color)}

                RiffTooltip("Play or pause") { Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(RiffColors.white)
                        .riffClickable(role = Role.Button, onClick = onTogglePlay),
                    contentAlignment = Alignment.Center
                ) {
                    RiffIcon(if(isPlaying)RiffIcons.Pause else RiffIcons.Play,if(isPlaying)"Pause"else"Play",tint=RiffColors.ink)
                }
 }
                MiniTransportButton("Next", onClick = onNext) {color->RiffIcon(RiffIcons.Next,tint=color)}
            }

            // Restore Main button
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .riffClickable(role = Role.Button, onClick = onRestoreMain)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                RiffText("Restore Main Workspace", style=RiffText.subtitle, color=RiffColors.pink)
            }
        }
    }
}

@Composable
private fun MiniTransportButton(
    description: String,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit
) {
    RiffTooltip(description) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .riffClickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        icon(RiffColors.white)
    }
}
}

/** Plain documents have no timed current line; respect the shared document offset and romanization. */
internal fun miniLyricText(loaded:LyricsLoadState.Loaded?,presentedMs:Long,lines:List<LyricLine> = loaded?.document?.lines.orEmpty()):String? {
    if(loaded?.document?.timed!=true)return null
    val line=lines.getOrNull(activeLyricLine(lines,presentedMs+loaded.offsetMs))?:return null
    if(line.gap)return "Instrumental"
    val roman=line.romanized?.let{it+if(line.romanizedAuto)" · Auto"else""}
    return when(loaded.romanMode){
        LyricsRomanMode.Original->line.text
        LyricsRomanMode.Romanized->roman?:line.text
        LyricsRomanMode.Both->if(roman==null)line.text else line.text+"\n"+roman
    }
}
