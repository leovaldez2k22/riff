package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.isShiftPressed

/**
 * The player bar's time, seek bar and length: the one part of the bar that reads [position], so a clock tick recomposes
 * only this (PLAN.md Task 3.4). Recovery R4.7 keeps it unchanged from the 88 dp dock, including R3.17's faint loaded-ahead
 * layer and the lyric line floating above the cursor while dragging.
 */
/** A drag on the seek bar, in window coordinates, so the bar can float its lyric above the cursor. */
internal data class SeekDrag(val positionMs: Long, val centreX: Float, val top: Float, /** The song of a long mix that plays there. */ val part: String? = null)

/** What the bubble over the seek line says: the time, the song inside a mix, and the lyric line. */
internal fun seekWords(positionMs: Long, part: String?, lyric: String?): String = listOfNotNull(formatDuration(positionMs), part, lyric).joinToString(" \u00b7 ")

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PlayerTimeline(position:State<Long>,durationMs:Long,onSeek:(Long)->Unit,peakMs:Long?=null,onReplayJump:(()->Unit)?=null,probeName:String="dock-time",seekLyric:((Long)->String?)?=null,loadedMs:State<Long?>?=null,onSeekDrag:((SeekDrag?)->Unit)?=null,showTimes:Boolean=true,countdown:Boolean=false,
    barIdle:androidx.compose.ui.unit.Dp=RiffDesktop.microInset,barHeld:androidx.compose.ui.unit.Dp=RiffDesktop.smallRadius,
    playedAlpha:Float=RiffOpacity.opaque,restAlpha:Float=RiffOpacity.selected,zoom:Float=1f,
    hitHeight:androidx.compose.ui.unit.Dp=RiffDesktop.screenVerticalInset,
    /** False where the page shows the "Most replayed" pill itself; the pink mark on the line stays. */
    replayPill:Boolean=true) {
    recompositionProbe(probeName)
    val line=collectHostSlice(SeekLine.Plain){it.seekLine()}
    val host=LocalDesktopHost.current
    val hostLoaded=LocalDesktopHost.current?.audioBridge?.loadedPositionMs
    val loadedState=loadedMs?:hostLoaded?.collectAsState(initial=null)
    val peak=peakMs?.takeIf{onReplayJump!=null && it in 0 until durationMs}
    Column {
    if(replayPill && peak!=null && onReplayJump!=null)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){ReplayPeakPill(peak,onReplayJump)}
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
        // Feature 10: where the pointer rests over the line, or -1. It says what is there without moving anything.
        var pointed by remember { mutableFloatStateOf(-1f) }
        // Feature 46: where a part to repeat began, while Shift is held and the pointer moves; -1 otherwise.
        var loopFrom by remember { mutableFloatStateOf(-1f) }
        val parts by rememberUpdatedState(line.parts)
        val drag by rememberUpdatedState(onSeekDrag)
        val seekTo by rememberUpdatedState(onSeek)
        fun report(at: Float) {
            val ms = (at * durationMs).toLong()
            drag?.invoke(SeekDrag(ms, seekWindow.left + seekWindow.width * at, seekWindow.top, chapterFor(parts, ms)?.title))
        }
        fun reportDrag() = report(dragProgress)

        // Owner, 21 November 2026 (the flashing bar): until the song's length is known the bar is empty and still. Dividing
        // by 1 ms made any position fill it, so it flashed full and empty while the song loaded.
        val known = durationMs > 0L
        // Only the thumb reads this. It keeps the place it was let go at while it fades (G5); the bar draws from [playedPx].
        val progressFraction = dragProgress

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
            .onPointerEvent(PointerEventType.Move) { event ->
                if (!isDraggingSeek && durationMs > 0) event.changes.firstOrNull()?.let { pointed = (it.position.x / size.width).coerceIn(0f, 1f); report(pointed) }
            }
            .onPointerEvent(PointerEventType.Exit) { if (!isDraggingSeek) { pointed = -1f; drag?.invoke(null) } }
            .pointerInput(durationMs) {
                    // Owner, 20 November 2026: the phone's seek bar. A press takes hold at once (the bar thickens and the
                    // glass thumb appears where the pointer is), every move follows with no slop, and letting go seeks.
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (durationMs <= 0L) return@awaitEachGesture
                        down.consume()
                        fun at(x: Float) = (x / size.width.toFloat()).coerceIn(0f, 1f)
                        isDraggingSeek = true; dragProgress = at(down.position.x); reportDrag()
                        loopFrom = if (currentEvent.keyboardModifiers.isShiftPressed && host != null) dragProgress else -1f
                        var released = false
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) { released = true; break }
                                change.consume(); dragProgress = at(change.position.x); reportDrag()
                            }
                        } finally {
                            isDraggingSeek = false
                            val from = loopFrom; loopFrom = -1f; pointed = -1f
                            if (released && from >= 0f) host?.dispatch(DesktopCommand.LoopSongPart((minOf(from, dragProgress) * durationMs).toLong(), (maxOf(from, dragProgress) * durationMs).toLong()))
                            else if (released) seekTo((dragProgress * durationMs).toLong())
                            drag?.invoke(null)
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
            // Feature 25: pointed at, the line shows what people play again: a low curve that rises from it.
            val rise by androidx.compose.animation.core.animateFloatAsState(if (line.curve.isNotEmpty() && (pointed >= 0f || isDraggingSeek)) 1f else 0f,
                GlassMotion.timed(GlassMotion.selectionMs, motion), label = "replay curve")
            if (rise > 0f) Canvas(Modifier.matchParentSize().testTag("replay_curve")) {
                val base = size.height / 2; val tall = RiffImmersive.replayCurve.toPx() * rise
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(0f, base)
                    line.curve.forEachIndexed { i, height -> lineTo(size.width * (i + .5f) / line.curve.size, base - height * tall) }
                    lineTo(size.width, base); close()
                }
                drawPath(path, RiffColors.white.copy(alpha = RiffImmersive.replayCurveAlpha))
            }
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
                if (known) {
                    // Feature 37: a gap where each song of a long mix begins.
                    val gap = RiffImmersive.partGap.toPx()
                    line.parts.forEach { part -> if (part.startMs > 0) drawRect(Color.Black, Offset(size.width * (part.startMs.toFloat() / durationMs) - gap / 2, 0f), Size(gap, size.height)) }
                    val loop = line.loop
                    val from = if (loopFrom >= 0f) minOf(loopFrom, dragProgress) else (loop?.startMs ?: 0L).toFloat() / durationMs
                    val to = if (loopFrom >= 0f) maxOf(loopFrom, dragProgress) else (loop?.endMs ?: 0L).toFloat() / durationMs
                    if (to > from) drawRect(accent, Offset(size.width * from, 0f), Size(size.width * (to - from), size.height))
                }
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
            val shownAt = if (isDraggingSeek) dragProgress else pointed
            if (shownAt >= 0f && known && onSeekDrag == null) {
                val ms = (shownAt * durationMs).toLong()
                val lyric = remember(ms / 250) { seekLyric?.invoke(ms) }
                // Over the pointer, and never past either end of the line.
                var words by remember { mutableIntStateOf(0) }
                RiffText(seekWords(ms, chapterFor(line.parts, ms)?.title, lyric), style = RiffText.subtitle, color = RiffColors.white, maxLines = 1,
                    modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true).widthIn(max = RiffPlayerBar.lyricBubbleMaxWidth)
                        .graphicsLayer { translationX = lyricBubbleLeft(shownAt * barWidthPx, words.toFloat(), barWidthPx.toFloat()); translationY = -RiffDesktop.screenVerticalInset.toPx() }
                        .onSizeChanged { words = it.width }.testTag("seek_lyric"))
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
