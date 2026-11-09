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
            .padding(horizontal=RiffDesktop.compactInset,vertical=if(isExpanded)RiffDesktop.compactInset else RiffDesktop.cardInset),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        if (!isExpanded) {
            // ==========================================
            // COMPACT MODE (360x160)
            // ==========================================
            Row(
                modifier = Modifier.fillMaxWidth().height(RiffDesktop.touchTarget),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RiffSongContextMenu(currentTrack) { Box(
                    modifier = Modifier
                        .size(RiffDesktop.transportCompact)
                        .clip(RoundedCornerShape(RiffDesktop.cardInset))
                        .trackArtwork(currentTrack)
                ) }
                Spacer(Modifier.width(RiffDesktop.cardInset))
                Column(Modifier.weight(1f)) {
                    androidx.compose.foundation.text.BasicText(currentTrack.title,style=RiffText.body.copy(fontFamily = InterFamily,fontSize=RiffDesktopType.control,color=RiffColors.white),maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Spacer(Modifier.height(RiffDesktop.detailGap))
                    androidx.compose.foundation.text.BasicText(if(isBuffering)"Buffering..."else currentTrack.artist,style=RiffText.body.copy(fontFamily = InterFamily,fontSize=RiffDesktopType.caption,color=RiffColors.muted),maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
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
                    Canvas(Modifier.size(RiffDesktop.cardInset)) {
                        val color = if (isAlwaysOnTop) RiffColors.pink else RiffColors.muted
                        drawCircle(color, radius = RiffDesktop.progressThickness.toPx())
                        drawLine(color, Offset(size.width * 0.5f, size.height * 0.5f), Offset(size.width * 0.5f, size.height), strokeWidth = RiffDesktop.focusStroke.toPx())
                    }
                }
 }
                Spacer(Modifier.width(RiffDesktop.microInset))

                // Expand toggle
                RiffTooltip("Expand Mini-Player") { Box(
                    modifier = Modifier
                        .size(RiffDesktop.iconTarget)
                        .clip(CircleShape)
                        .riffClickable(role = Role.Button, onClickLabel = "Expand Mini-Player", onClick = onToggleExpand)
                        .semantics { contentDescription = "Expand Mini-Player" },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.size(RiffDesktop.cardInset)) {
                        val stroke = RiffDesktop.transportStroke.toPx()
                        drawLine(RiffColors.muted, Offset(0f, size.height * 0.7f), Offset(size.width * 0.5f, size.height * 0.2f), strokeWidth = stroke)
                        drawLine(RiffColors.muted, Offset(size.width, size.height * 0.7f), Offset(size.width * 0.5f, size.height * 0.2f), strokeWidth = stroke)
                    }
                }
 }
                Spacer(Modifier.width(RiffDesktop.microInset))

                // Restore Main
                RiffTooltip("Restore Main Workspace") { Box(
                    modifier = Modifier
                        .size(RiffDesktop.iconTarget)
                        .clip(CircleShape)
                        .riffClickable(role = Role.Button, onClickLabel = "Restore Main Workspace", onClick = onRestoreMain)
                        .semantics { contentDescription = "Restore Main Workspace" },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.size(RiffDesktop.cardInset)) {
                        drawRect(RiffColors.muted, style = androidx.compose.ui.graphics.drawscope.Stroke(RiffDesktop.miniIconStroke.toPx()))
                    }
                }
 }            }

            // Compact Transport row
            Row(
                modifier = Modifier.fillMaxWidth().height(RiffDesktop.touchTarget),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniTransportButton("Previous", onClick = onPrevious) {color->RiffIcon(RiffIcons.Previous,tint=color)}

                // Play / Pause Circle
                RiffTooltip("Play or pause") { Box(
                    modifier = Modifier
                        .size(RiffDesktop.transportCompact)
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
                            .clip(RoundedCornerShape(RiffDesktop.compactGap))
                            .background(if (isAlwaysOnTop) RiffColors.pink.copy(alpha = RiffOpacity.frost) else Color.Transparent)
                            .riffClickable(onClick = onToggleAlwaysOnTop)
                            .padding(horizontal = RiffDesktop.compactGap, vertical = RiffDesktop.detailGap)
                    ) {
                        RiffText(if (isAlwaysOnTop) "Pinned" else "Pin", style=RiffText.subtitle, color=if (isAlwaysOnTop) RiffColors.pink else RiffColors.muted)
                    }
                    Spacer(Modifier.width(RiffDesktop.smallRadius))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(RiffDesktop.compactGap))
                            .riffClickable(onClick = onToggleExpand)
                            .padding(horizontal = RiffDesktop.compactGap, vertical = RiffDesktop.detailGap)
                    ) {
                        RiffText("Compact", style=RiffText.subtitle, color=RiffColors.muted)
                    }
                }
            }

            Spacer(Modifier.height(RiffDesktop.smallRadius))

            // Bounded Album Art
            RiffSongContextMenu(currentTrack) { Box(
                modifier = Modifier
                    .size(RiffDesktop.providerTileWidth)
                    .clip(RoundedCornerShape(RiffDesktop.panelRadius))
                    .trackArtwork(currentTrack)
                    .border(RiffDesktop.hairline, RiffColors.white.copy(alpha = RiffOpacity.selectionWash), RoundedCornerShape(RiffDesktop.panelRadius))
            ) }

            Spacer(Modifier.height(RiffDesktop.cardInset))

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                androidx.compose.foundation.text.BasicText(currentTrack.title,style=RiffText.rowTitle.copy(fontFamily = InterFamily,color=RiffColors.white),maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Spacer(Modifier.height(RiffDesktop.detailGap))
                androidx.compose.foundation.text.BasicText(if(isBuffering)"Buffering..."else currentTrack.artist,style=RiffText.subtitle.copy(fontFamily = InterFamily,color=RiffColors.muted),maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }

            // Real-time current lyric line
            val host=LocalDesktopHost.current
            val state=host?.state?.collectAsState()?.value
            val loaded=(state?.lyricsState as? LyricsLoadState.Loaded)?.takeIf{state.lyricsTrackId==currentTrack.id&&state.lyricsTrackScope==currentTrack.scope}
            var frameNanos by remember(currentTrack.id){mutableLongStateOf(System.nanoTime())}
            LaunchedEffect(host,currentTrack.id){while(true)withFrameNanos{frameNanos=System.nanoTime()}}
            val presented=LyricsPresentationClock.position(host?.clockAnchor?.value,state?.currentEntryId,state?.isPlaying==true&&!state.isBuffering,frameNanos,positionMs,currentTrack.durationMs)
            val lyricLines=remember(loaded?.document){loaded?.document?.let{if(it.timed)withInstrumentalGaps(it.lines)else it.lines}.orEmpty()}
            val currentLine=miniLyricText(loaded,presented,lyricLines)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(RiffDesktop.screenHorizontalInset),
                contentAlignment = Alignment.Center
            ) {
                if (currentLine != null) {
                    androidx.compose.foundation.text.BasicText(currentLine,style=RiffText.body.copy(fontFamily = InterFamily,fontSize=RiffDesktopType.secondary,color=RiffColors.pink),maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }

            // Seek slider
            val progressFraction = (positionMs.toFloat() / currentTrack.durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = RiffDesktop.rowInset),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RiffText(formatDuration(positionMs), style=RiffText.subtitle, color=RiffColors.muted)
                Spacer(Modifier.width(RiffDesktop.smallRadius))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(RiffDesktop.panelRadius)
                        .pointerInput(currentTrack.durationMs) {
                            detectTapGestures { offset ->
                                val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                onSeek((frac * currentTrack.durationMs).toLong())
                            }
                        },
                    contentAlignment = Alignment.CenterStart
                ) {
                    Canvas(Modifier.fillMaxWidth().height(RiffDesktop.microInset)) {
                        val corner = CornerRadius(size.height / 2)
                        drawRoundRect(RiffColors.white.copy(alpha = RiffOpacity.selected), cornerRadius = corner)
                        drawRoundRect(RiffColors.white, size = Size(size.width * progressFraction, size.height), cornerRadius = corner)
                    }
                }
                Spacer(Modifier.width(RiffDesktop.smallRadius))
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
                        .size(RiffDesktop.searchResultArtwork)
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
                    .clip(RoundedCornerShape(RiffDesktop.smallRadius))
                    .riffClickable(role = Role.Button, onClick = onRestoreMain)
                    .padding(horizontal = RiffDesktop.compactInset, vertical = RiffDesktop.compactGap)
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
            .size(RiffDesktop.compactArtwork)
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
