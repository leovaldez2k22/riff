package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * The player bar's time, seek bar and length: the one part of the bar that reads [position], so a clock tick recomposes
 * only this (PLAN.md Task 3.4). Recovery R4.7 keeps it unchanged from the 88 dp dock, including R3.17's faint loaded-ahead
 * layer and the lyric line floating above the cursor while dragging.
 */
/** A drag on the seek bar, in window coordinates, so the bar can float its lyric above the cursor. */
internal data class SeekDrag(val positionMs: Long, val centreX: Float, val top: Float)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PlayerTimeline(position:State<Long>,durationMs:Long,onSeek:(Long)->Unit,peakMs:Long?=null,onReplayJump:(()->Unit)?=null,probeName:String="dock-time",seekLyric:((Long)->String?)?=null,loadedMs:State<Long?>?=null,onSeekDrag:((SeekDrag?)->Unit)?=null,showTimes:Boolean=true,countdown:Boolean=false) {
    recompositionProbe(probeName)
    val hostLoaded=LocalDesktopHost.current?.audioBridge?.loadedPositionMs
    val loadedState=loadedMs?:hostLoaded?.collectAsState(initial=null)
    val peak=peakMs?.takeIf{onReplayJump!=null && it in 0 until durationMs}
    Column {
    if(peak!=null && onReplayJump!=null)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){ReplayPeakPill(peak,onReplayJump)}
    val positionMs by position
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = if(showTimes) RiffDesktop.smallRadius else RiffDesktop.zero),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if(showTimes){
        RiffText(formatDuration(positionMs), style=RiffText.subtitle, color=RiffColors.muted)
        Spacer(Modifier.width(RiffDesktop.cardInset))
        }

        var isDraggingSeek by remember { mutableStateOf(false) }
        var dragProgress by remember { mutableFloatStateOf(0f) }
        var isSeekFocused by remember { mutableStateOf(false) }
        var seekWindow by remember { mutableStateOf(Rect.Zero) }
        fun reportDrag() {
            val ms = (dragProgress * durationMs).toLong()
            onSeekDrag?.invoke(SeekDrag(ms, seekWindow.left + seekWindow.width * dragProgress, seekWindow.top))
        }

        val progressFraction = if (isDraggingSeek) dragProgress
        else (positionMs.toFloat() / durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .weight(1f)
                .height(RiffDesktop.screenVerticalInset)
                .onGloballyPositioned { seekWindow = it.boundsInWindow() }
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
                            reportDrag()
                        },
                        onDragEnd = {
                            isDraggingSeek = false
                            val targetMs = (dragProgress * durationMs).toLong()
                            onSeek(targetMs)
                            onSeekDrag?.invoke(null)
                        },
                        onDragCancel = { isDraggingSeek = false; onSeekDrag?.invoke(null) },
                        onHorizontalDrag = { change, _ ->
                            dragProgress = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            reportDrag()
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
            if(isDraggingSeek&&seekLyric!=null&&onSeekDrag==null){
                val lyric=remember(dragProgress){seekLyric.invoke((dragProgress*durationMs).toLong())}
                if(lyric!=null)RiffText(lyric,style=RiffText.subtitle,color=RiffColors.white,maxLines=1,
                    modifier=Modifier.align(Alignment.TopCenter).offset(y=-RiffDesktop.screenVerticalInset).testTag("seek_lyric"))
            }
        }

        if(showTimes){
        Spacer(Modifier.width(RiffDesktop.cardInset))
        // The phone's full player counts down what is left ("-2:51"); the bar shows the length.
        RiffText(if(countdown)"-"+formatDuration((durationMs-positionMs).coerceAtLeast(0L)) else formatDuration(durationMs),
            style=RiffText.subtitle, color=RiffColors.muted)
        }
    }
}
}
