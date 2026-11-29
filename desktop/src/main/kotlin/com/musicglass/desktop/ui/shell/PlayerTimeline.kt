package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onSizeChanged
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
internal fun PlayerTimeline(position:State<Long>,durationMs:Long,onSeek:(Long)->Unit,peakMs:Long?=null,onReplayJump:(()->Unit)?=null,probeName:String="dock-time",seekLyric:((Long)->String?)?=null,loadedMs:State<Long?>?=null,onSeekDrag:((SeekDrag?)->Unit)?=null,showTimes:Boolean=true,countdown:Boolean=false,
    barIdle:androidx.compose.ui.unit.Dp=RiffDesktop.microInset,barHeld:androidx.compose.ui.unit.Dp=RiffDesktop.smallRadius,
    playedAlpha:Float=RiffOpacity.opaque,restAlpha:Float=RiffOpacity.selected,zoom:Float=1f,
    hitHeight:androidx.compose.ui.unit.Dp=RiffDesktop.screenVerticalInset) {
    recompositionProbe(probeName)
    val hostLoaded=LocalDesktopHost.current?.audioBridge?.loadedPositionMs
    val loadedState=loadedMs?:hostLoaded?.collectAsState(initial=null)
    val peak=peakMs?.takeIf{onReplayJump!=null && it in 0 until durationMs}
    Column {
    if(peak!=null && onReplayJump!=null)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){ReplayPeakPill(peak,onReplayJump)}
    // Lag audit, 27 November 2026: the clock ticks ten times a second, and reading it here rebuilt the whole timeline (and
    // its glass dock) each tick. The words and the screen-reader value change once a second; the bar redraws only when
    // the played edge moves a whole pixel ([playedPx], read in the draw).
    val positionMs by remember(position) { derivedStateOf { position.value / 1000L * 1000L } }
    var barWidthPx by remember { mutableIntStateOf(0) }
    val playedPx = remember(position, durationMs) { derivedStateOf {
        if (durationMs <= 0L || barWidthPx == 0) 0 else ((position.value.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * barWidthPx).toInt() } }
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

        // Owner, 21 November 2026 (the flashing bar): until the song's length is known the bar is empty and still. Dividing
        // by 1 ms made any position fill it, so it flashed full and empty while the song loaded.
        val known = durationMs > 0L
        // Only the held thumb reads this; at rest the thumb is hidden and the bar draws from [playedPx].
        val progressFraction = if (isDraggingSeek) dragProgress else 0f

        Box(
            modifier = Modifier
                .weight(1f)
                .height(hitHeight)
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
                    // Audit W16 (22 November 2026): with Ctrl, Alt or the Windows key held the arrows belong to the window's
                    // shortcuts (Ctrl+Right is Next), and the steps match theirs: 5 s, or 30 s with Shift.
                    if (keyEvent.type == KeyEventType.KeyDown && !keyEvent.isCtrlPressed && !keyEvent.isAltPressed && !keyEvent.isMetaPressed) {
                        val stepMs = if (keyEvent.isShiftPressed) SEEK_FAR_MS else SEEK_STEP_MS
                        when (keyEvent.key) {
                            Key.DirectionLeft -> {
                                onSeek((position.value - stepMs).coerceAtLeast(0L))
                                true
                            }
                            Key.DirectionRight -> {
                                onSeek((position.value + stepMs).coerceAtMost(durationMs))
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
                    // Owner, 20 November 2026: the phone's seek bar. A press takes hold at once (the bar thickens and the
                    // glass thumb appears where the pointer is), every move follows with no slop, and letting go seeks.
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (durationMs <= 0L) return@awaitEachGesture
                        down.consume()
                        fun at(x: Float) = (x / size.width.toFloat()).coerceIn(0f, 1f)
                        isDraggingSeek = true; dragProgress = at(down.position.x); reportDrag()
                        var released = false
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) { released = true; break }
                                change.consume(); dragProgress = at(change.position.x); reportDrag()
                            }
                        } finally {
                            isDraggingSeek = false
                            if (released) onSeek((dragProgress * durationMs).toLong())
                            onSeekDrag?.invoke(null)
                        }
                    }
                }
                .then(
                    if (isSeekFocused) Modifier.border(RiffDesktop.hairline, LocalAccent.current, RoundedCornerShape(RiffDesktop.microInset))
                    else Modifier
                ),
            contentAlignment = Alignment.CenterStart
        ) {
            val motion = LocalMotionPolicy.current
            val accent = LocalAccent.current
            val barHeight by androidx.compose.animation.core.animateDpAsState(
                if (isDraggingSeek) barHeld else barIdle,
                GlassMotion.timed(GlassMotion.pressMs, motion), label = "seek bar")
            Canvas(Modifier.fillMaxWidth().height(barHeight).onSizeChanged { barWidthPx = it.width }) {
                val corner = CornerRadius(size.height / 2)
                drawRoundRect(RiffColors.white.copy(alpha = restAlpha), cornerRadius = corner)
                // R3.17: the loaded layer, read in the draw lambda so updates redraw without recomposing.
                val loaded=if(!known)0f else (loadedState?.value?.toFloat()?.div(durationMs.toFloat())?:0f).coerceIn(0f,1f)
                if(loaded>0f)drawRoundRect(RiffColors.white.copy(alpha = RiffOpacity.loaded),size = Size(size.width * loaded, size.height),cornerRadius = corner)
                val played = if (isDraggingSeek) size.width * dragProgress else if (!known) 0f else playedPx.value.toFloat()
                drawRoundRect(
                    color = RiffColors.white.copy(alpha = playedAlpha),
                    size = Size(played, size.height),
                    cornerRadius = corner
                )
            }
            SeekThumb(isDraggingSeek, progressFraction)
            // Owner, 21 November 2026: the phone's most-replayed mark, a 2 by 10 dp accent bar at 90 %.
            if(peak!=null)Canvas(Modifier.matchParentSize().testTag("replay_peak_mark")) {
                val mark=RiffImmersive.replayMark
                val w=mark.width.toPx()*zoom; val h=mark.height.toPx()*zoom
                val x=size.width*(peak.toDouble()/durationMs).toFloat()
                drawRoundRect(accent.copy(alpha=RiffImmersive.replayMarkAlpha),Offset(x-w/2,size.height/2-h/2),Size(w,h),
                    CornerRadius(RiffImmersive.replayMarkCorner.toPx()*zoom))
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

/**
 * Owner, 20 November 2026: the phone's seek thumb. None at rest; held, a clear glass capsule centred on the played edge,
 * grown 1.3 times as the phone's is.
 */
@Composable internal fun BoxScope.SeekThumb(held: Boolean, fraction: Float) {
    val motion = LocalMotionPolicy.current
    val lift by androidx.compose.animation.core.animateFloatAsState(if (held) 1f else 0f, GlassMotion.settle(motion), label = "seek thumb")
    if (lift <= .01f) return
    val thumb = RiffPlayerBar.seekThumb
    val capsule = RoundedCornerShape(50)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.matchParentSize()) {
        val x = maxWidth * fraction - thumb.width / 2
        Box(Modifier.align(Alignment.CenterStart).offset(x = x).size(thumb)
            .graphicsLayer { val grow = 1f + (RiffLiquidSlider.PRESSED_SCALE - 1f) * lift; scaleX = grow; scaleY = grow; alpha = lift }
            .riffGlass(RiffGlassRole.Control, capsule)
            .border(RiffDesktop.hairline, RiffColors.white.copy(alpha = RiffOpacity.selected), capsule))
    }
}

/** Owner, 21 November 2026: the phone's dot under shuffle and repeat while on; [strength] fades it in and out. */
@Composable internal fun ActiveDot(strength: Float, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = RiffImmersive.activeDot) {
    Box(modifier.size(size).graphicsLayer { alpha = strength }
        .drawBehind { drawCircle(RiffColors.white, this.size.minDimension / 2f) })
}

/** The seek steps of the arrow keys, here and in the window's shortcuts (ShortcutRegistry). */
internal const val SEEK_STEP_MS = 5_000L
internal const val SEEK_FAR_MS = 30_000L
