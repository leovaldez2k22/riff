package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DesktopDock(currentTrack: SongItem, isPlaying: Boolean, isBuffering: Boolean = false, position: State<Long>, volume: Float, isShuffle: Boolean, repeatMode: RepeatMode, inspectorTab: InspectorTab, onTogglePlay: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onSeek: (Long) -> Unit, onVolumeChange: (Float) -> Unit, onToggleShuffle: () -> Unit, onToggleRepeat: () -> Unit, onToggleInspector: (InspectorTab) -> Unit, onOpenMiniPlayer: () -> Unit, onOpenFocusedPlayer: () -> Unit = {}, modifier: Modifier = Modifier, replay:ReplayPeakState?=null,onReplayJump:(()->Unit)?=null,seekLyric:((Long)->String?)?=null,loadedMs:State<Long?>?=null,playbackFailure:String?=null) {
    recompositionProbe("dock")
    val status=dockStatus(playbackFailure,isBuffering,isPlaying)
    val target=replay?.takeIf{onReplayJump!=null && it.scope==currentTrack.scope && it.trackId==currentTrack.id && !currentTrack.isLive && it.positionMs in 0 until currentTrack.durationMs}
    // Recovery R3.22: the gallery's spike reads the same source through Kyant. Solid keeps Riff's fallback.
    val style=LocalGlassStyle.current
    val kyantPage=(LocalPageBackdrop.current?:LocalRiffBackdrop.current)?.takeIf{LocalKyantGlass.current&&it.kyant!=null&&style.quality!=GlassQuality.Solid}
    val panel=if(kyantPage!=null)Modifier.kyantGlass(RiffRadius.card,kyantPage,checkNotNull(kyantPage.kyant),style) else Modifier.riffGlassPanel()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(dockHeightForReplay(target?.positionMs))
            .then(panel)
            .border(RiffDesktop.hairline, RiffColors.white.copy(alpha = RiffOpacity.border))
            .padding(horizontal = RiffDesktop.largeArtworkRadius, vertical = RiffDesktop.smallRadius)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left block: Artwork & Track Metadata (clamped width for 800dp-1920dp responsiveness)
            Row(
                modifier = Modifier
                    .widthIn(min = RiffDesktop.searchMinimum, max = RiffDesktop.searchMaximum)
                    .riffClickable(
                        role = Role.Button,
                        onClickLabel = "Open Now Playing view",
                        onClick = onOpenFocusedPlayer
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // The same keyed memory/disk artwork path used by the player and Mini-Player.
                RiffSongContextMenu(currentTrack) {Box(Modifier.size(RiffDesktop.touchTarget).clip(RoundedCornerShape(RiffDesktop.rowInset)).trackArtwork(currentTrack))}

                Spacer(Modifier.width(RiffDesktop.compactInset))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    RiffText(currentTrack.title, style=RiffText.rowTitle, color=RiffColors.white)
                    Spacer(Modifier.height(RiffDesktop.detailGap))
                    RiffText(status?.text?:currentTrack.artist, style=RiffText.subtitle, color=if(status?.failed==true)RiffColors.pink else RiffColors.muted,
                        modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                    PlaybackSpeedChip()
                }

                // The label and state follow the actual account mutation or device-local save path.
                val saveHost=LocalDesktopHost.current
                val saveState=saveHost?.state?.collectAsState()?.value
                val saved=saveState?.isCurrentTrackSaved==true
                val accountLike=saveState?.let{canLikeOnAccount(currentTrack,it)}==true
                val reconnectLike=currentTrack.scope.startsWith("account_")&&!accountLike
                DockIconButton(
                    description=if(reconnectLike)"Reconnect to like on YouTube Music"else if(accountLike)if(saved)"Unlike on YouTube Music"else"Like on YouTube Music"else if(saved)"Remove local save"else"Save locally",
                    onClick={if(currentTrack.id.isNotBlank()){val token=saveState?.accountToken;saveHost?.dispatch(if(reconnectLike)DesktopCommand.SetRoute(WorkspaceRoute.Account)else if(accountLike&&token!=null)DesktopCommand.AccountWrite(AccountWriteAction.Like(currentTrack,!saved,token))else DesktopCommand.ToggleSavedTrack(currentTrack))}}
                ){color->
                    Canvas(Modifier.size(RiffDesktop.largeArtworkRadius)){
                        withTransform({scale(size.width/24f,size.height/24f,pivot=Offset.Zero)}){drawPath(if(saved)RiffHeartFilled else RiffHeartOutline,if(saved)RiffColors.pink else color)}
                    }
                }
            }

            Spacer(Modifier.width(RiffDesktop.panelRadius))

            // Center block: Transport Controls & Seek Slider
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Transport Buttons Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffDesktop.rowInset)
                ) {
                    // Shuffle
                    DockIconButton(
                        description = "Shuffle",
                        onClick = onToggleShuffle
                    ) {color->RiffIcon(RiffIcons.Shuffle,tint=if(isShuffle)RiffColors.pink else color)}

                    // Previous Track (44dp button)
                    DockIconButton(
                        description = "Previous Track",
                        size = RiffDesktop.transportCompact,
                        onClick = onPrevious
                    ) {color->RiffIcon(RiffIcons.Previous,tint=color)}

                    // Primary Play/Pause Button (56dp prominent action); a failed playback makes it Retry.
                    val retry=status?.retry==true
                    RiffTooltip(if(retry)"Retry" else if(isPlaying)"Pause"else"Play","Space") { Box(
                        modifier = Modifier
                            .size(RiffDesktop.transportPrimary)
                            .clip(CircleShape)
                            .background(RiffColors.white)
                            .riffClickable(role = Role.Button, onClickLabel = if (retry) "Retry" else if (isPlaying) "Pause" else "Play", onClick = onTogglePlay)
                            .semantics { contentDescription = if (retry) "Retry" else if (isPlaying) "Pause" else "Play" },
                        contentAlignment = Alignment.Center
                    ) {
                        RiffIcon(if(retry)RiffIcons.Refresh else if(isPlaying)RiffIcons.Pause else RiffIcons.Play,tint=RiffColors.ink)
                    } }

                    // Next Track (44dp button)
                    DockIconButton(
                        description = "Next Track",
                        size = RiffDesktop.transportCompact,
                        onClick = onNext
                    ) {color->RiffIcon(RiffIcons.Next,tint=color)}

                    // Repeat Mode
                    DockIconButton(
                        description = "Repeat: $repeatMode",
                        onClick = onToggleRepeat
                    ) {color->RiffIcon(if(repeatMode==RepeatMode.One)RiffIcons.RepeatOne else RiffIcons.Repeat,tint=if(repeatMode!=RepeatMode.Off)RiffColors.pink else color)}
                }

                Spacer(Modifier.height(RiffDesktop.microInset))

                // Timeline Seek Bar (click-to-seek, drag cancellation, keyboard increments, and accessibility).
                // PLAN.md Task 3.4: its own composable, so a clock tick recomposes it and not the dock.
                PlayerTimeline(position,currentTrack.durationMs,onSeek,target?.positionMs,onReplayJump,seekLyric=seekLyric,loadedMs=loadedMs)
            }

            Spacer(Modifier.width(RiffDesktop.panelRadius))

            // Right block: Volume & Inspector Toggles (width constrained for 800dp-1920dp)
            Row(
                modifier = Modifier.widthIn(min = RiffDesktop.searchMinimum, max = RiffDesktop.chartHeight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                // Volume Icon
                RiffIcon(RiffIcons.Volume,tint=RiffColors.muted)

                Spacer(Modifier.width(RiffDesktop.smallRadius))

                // Volume Slider (click, drag, wheel-scoped, keyboard a11y)
                var isDraggingVol by remember { mutableStateOf(false) }
                var isVolFocused by remember { mutableStateOf(false) }

                Box(
                    modifier = Modifier
                        .width(RiffDesktop.mediumArtwork)
                        .height(RiffDesktop.screenVerticalInset)
                        .onFocusChanged { isVolFocused = it.isFocused }
                        .focusable()
                        .semantics {
                            progressBarRangeInfo = ProgressBarRangeInfo(
                                current = volume,
                                range = 0f..1f
                            )
                            contentDescription = "Volume slider. Current volume: ${(volume * 100).roundToInt()} percent. Use Up and Down or Left and Right arrows to adjust."
                        }
                        .onKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyDown) {
                                val step = if (keyEvent.isShiftPressed) 0.10f else 0.05f
                                when (keyEvent.key) {
                                    Key.DirectionLeft, Key.DirectionDown -> {
                                        onVolumeChange((volume - step).coerceIn(0f, 1f))
                                        true
                                    }
                                    Key.DirectionRight, Key.DirectionUp -> {
                                        onVolumeChange((volume + step).coerceIn(0f, 1f))
                                        true
                                    }
                                    Key.M -> {
                                        onVolumeChange(if (volume > 0.01f) 0f else 0.8f)
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
                        .onPointerEvent(PointerEventType.Scroll) { event ->
                            val scrollDelta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                            if (scrollDelta != 0f) {
                                val delta = -scrollDelta * 0.02f
                                onVolumeChange((volume + delta).coerceIn(0f, 1f))
                                event.changes.forEach {it.consume()}
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                onVolumeChange((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    isDraggingVol = true
                                    onVolumeChange((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                                },
                                onDragEnd = { isDraggingVol = false },
                                onDragCancel = { isDraggingVol = false },
                                onHorizontalDrag = { change, _ ->
                                    onVolumeChange((change.position.x / size.width.toFloat()).coerceIn(0f, 1f))
                                }
                            )
                        }
                        .then(
                            if (isVolFocused) Modifier.border(RiffDesktop.hairline, RiffColors.pink, RoundedCornerShape(RiffDesktop.microInset))
                            else Modifier
                        ),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Canvas(Modifier.fillMaxWidth().height(if (isDraggingVol) RiffDesktop.compactGap else RiffDesktop.progressThickness)) {
                        val corner = CornerRadius(size.height / 2)
                        drawRoundRect(RiffColors.white.copy(alpha = RiffOpacity.selected), cornerRadius = corner)
                        drawRoundRect(
                            color = if (isDraggingVol) RiffColors.pink else RiffColors.white,
                            size = Size(size.width * volume, size.height),
                            cornerRadius = corner
                        )
                    }
                }

                Spacer(Modifier.width(RiffDesktop.panelRadius))

                // Queue Toggle Button
                val isQueueOpen = inspectorTab == InspectorTab.Queue
                DockIconButton(
                    description = "Queue",
                    onClick = { onToggleInspector(InspectorTab.Queue) }
                ) {color->RiffIcon(RiffIcons.Queue,tint=if(isQueueOpen)RiffColors.pink else color)}

                Spacer(Modifier.width(RiffDesktop.smallRadius))

                // Lyrics Toggle Button
                val isLyricsOpen = inspectorTab == InspectorTab.Lyrics
                DockIconButton(
                    description = "Lyrics",
                    onClick = { onToggleInspector(InspectorTab.Lyrics) }
                ) {color->RiffIcon(RiffIcons.Lyrics,tint=if(isLyricsOpen)RiffColors.pink else color)}

                Spacer(Modifier.width(RiffDesktop.smallRadius))

                // Mini-Player Toggle Button
                DockIconButton(
                    description = "Open Mini-Player",
                    onClick = onOpenMiniPlayer
                ) {color->RiffIcon(RiffIcons.Mini,tint=color)}
            }
        }
    }
}

@Composable
private fun DockIconButton(
    description: String,
    size: androidx.compose.ui.unit.Dp = RiffDesktop.compactArtwork,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    RiffTooltip(description) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .riffClickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description }
            .then(
                if (isFocused) Modifier.border(RiffDesktop.hairline, RiffColors.pink, CircleShape)
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        val color = when {
            isFocused -> RiffColors.white
            else -> RiffColors.muted
        }
        icon(color)
    }
}
}

/**
 * The dock's time, seek bar and length: the one part of the dock that reads [position], so a clock tick recomposes
 * only this (PLAN.md Task 3.4).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PlayerTimeline(position:State<Long>,durationMs:Long,onSeek:(Long)->Unit,peakMs:Long?=null,onReplayJump:(()->Unit)?=null,probeName:String="dock-time",seekLyric:((Long)->String?)?=null,loadedMs:State<Long?>?=null) {
    recompositionProbe(probeName)
    val hostLoaded=LocalDesktopHost.current?.audioBridge?.loadedPositionMs
    val loadedState=loadedMs?:hostLoaded?.collectAsState(initial=null)
    val peak=peakMs?.takeIf{onReplayJump!=null && it in 0 until durationMs}
    Column {
    if(peak!=null && onReplayJump!=null)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){ReplayPeakPill(peak,onReplayJump)}
    val positionMs by position
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = RiffDesktop.smallRadius),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RiffText(formatDuration(positionMs), style=RiffText.subtitle, color=RiffColors.muted)
        Spacer(Modifier.width(RiffDesktop.cardInset))

        var isDraggingSeek by remember { mutableStateOf(false) }
        var dragProgress by remember { mutableFloatStateOf(0f) }
        var isSeekFocused by remember { mutableStateOf(false) }

        val progressFraction = if (isDraggingSeek) dragProgress
        else (positionMs.toFloat() / durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .weight(1f)
                .height(RiffDesktop.screenVerticalInset)
                .onFocusChanged { isSeekFocused = it.isFocused }
                .focusable()
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = positionMs.toFloat(),
                        range = 0f..durationMs.toFloat()
                    )
                    contentDescription = "Playback seek slider. Current position: ${formatDuration(positionMs)} of ${formatDuration(durationMs)}. Use Left and Right arrow keys to seek."
                }
                .onKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown) {
                        val stepMs = if (keyEvent.isShiftPressed) 15_000L else 5_000L
                        when (keyEvent.key) {
                            Key.DirectionLeft -> {
                                onSeek((positionMs - stepMs).coerceAtLeast(0L))
                                true
                            }
                            Key.DirectionRight -> {
                                onSeek((positionMs + stepMs).coerceAtMost(durationMs))
                                true
                            }
                            Key.MoveHome -> {
                                onSeek(0L)
                                true
                            }
                            Key.MoveEnd -> {
                                onSeek(durationMs)
                                true
                            }
                            else -> false
                        }
                    } else false
                }
                .onPointerEvent(PointerEventType.Scroll) {event->
                val amount=event.changes.firstOrNull()?.scrollDelta?.y?:0f
                if(amount!=0f&&durationMs>0){onSeek((position.value-amount*5000).toLong().coerceIn(0,durationMs));event.changes.forEach {it.consume()}}
            }
            .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onSeek((frac * durationMs).toLong())
                    }
                }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDraggingSeek = true
                            dragProgress = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            isDraggingSeek = false
                            val targetMs = (dragProgress * durationMs).toLong()
                            onSeek(targetMs)
                        },
                        onDragCancel = { isDraggingSeek = false },
                        onHorizontalDrag = { change, _ ->
                            dragProgress = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        }
                    )
                }
                .then(
                    if (isSeekFocused) Modifier.border(RiffDesktop.hairline, RiffColors.pink, RoundedCornerShape(RiffDesktop.microInset))
                    else Modifier
                ),
            contentAlignment = Alignment.CenterStart
        ) {
            Canvas(Modifier.fillMaxWidth().height(if (isDraggingSeek) RiffDesktop.smallRadius else RiffDesktop.microInset)) {
                val corner = CornerRadius(size.height / 2)
                drawRoundRect(RiffColors.white.copy(alpha = RiffOpacity.selected), cornerRadius = corner)
                // R3.17: the loaded layer, read in the draw lambda so updates redraw without recomposing.
                val loaded=(loadedState?.value?.toFloat()?.div(durationMs.coerceAtLeast(1L).toFloat())?:0f).coerceIn(0f,1f)
                if(loaded>0f)drawRoundRect(RiffColors.white.copy(alpha = RiffOpacity.loaded),size = Size(size.width * loaded, size.height),cornerRadius = corner)
                drawRoundRect(
                    color = if (isDraggingSeek) RiffColors.pink else RiffColors.white,
                    size = Size(size.width * progressFraction, size.height),
                    cornerRadius = corner
                )
            }
            if(peak!=null)Canvas(Modifier.matchParentSize().testTag("replay_peak_mark")) {
                val x=size.width*(peak.toDouble()/durationMs).toFloat()
                drawLine(RiffColors.pink,Offset(x,size.height/2-RiffDesktop.microInset.toPx()),Offset(x,size.height/2+RiffDesktop.microInset.toPx()),strokeWidth=RiffDesktop.hairline.toPx())
            }
            if(isDraggingSeek&&seekLyric!=null){
                val lyric=remember(dragProgress){seekLyric.invoke((dragProgress*durationMs).toLong())}
                if(lyric!=null)RiffText(lyric,style=RiffText.subtitle,color=RiffColors.white,maxLines=1,
                    modifier=Modifier.align(Alignment.TopCenter).offset(y=-RiffDesktop.screenVerticalInset).testTag("seek_lyric"))
            }
        }

        Spacer(Modifier.width(RiffDesktop.cardInset))
        RiffText(formatDuration(durationMs), style=RiffText.subtitle, color=RiffColors.muted)
    }
}
}
