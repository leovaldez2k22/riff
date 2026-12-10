@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** The queue's time left, e.g. "18 min left", for the panel's subtitle; null when it cannot be told. */
@Composable internal fun queueTimeLeftText(queueEntries:List<QueueEntry>,currentEntryId:String?,currentTrack:SongItem,position:State<Long>?):String? {
    val minute by remember(position){derivedStateOf{(position?.value?:0L)/60_000}}
    val index=queueEntries.indexOfFirst{it.queueId==currentEntryId}
    return remember(queueEntries,index,currentTrack.durationMs,minute){
        queueTimeLeft(queueEntries,index,currentTrack.durationMs,minute*60_000)?.let(::queueTimeLeftLabel) }
}

/** T6.1: the playback facts the queue's real-time start times need, read once per state change rather than per row. */
private data class QueuePlaybackSlice(val playing:Boolean,val speed:Float,val repeat:RepeatMode,val live:Boolean,val shuffle:Boolean=false)

/** Active viewport-anchored drag session. Lives outside LazyColumn so edge-scrolling past the row never cancels the drag. */
private class QueueDragSession(
    val entry: QueueEntry,
    val startQueueIndex: Int,
    val grabOffsetY: Float,
    val rowHeightPx: Float,
    initialPointerY: Float,
) {
    var pointerYInViewport by mutableFloatStateOf(initialPointerY)
}

/** One item of the queue list: a real row, or one of the headings that group it. */
private data class QueueSlot(val row: QueueInspectorRow?=null,val title:String?=null) {
    val key:String get()=row?.entry?.queueId ?: "heading:$title"
}

@Composable
internal fun QueueView(currentTrack: SongItem, queueEntries: List<QueueEntry>, queueRevision: Long, currentEntryId: String?, lastRemovedItem: Pair<Int, QueueEntry>?, position: State<Long>? = null, onPlayQueueEntry: (String,Long) -> Unit, onReorder: (from: Int, to: Int) -> Unit, onReorderEntry: (entryId: String, moveUp: Boolean, expectedRevision: Long) -> Unit, onMoveEntryToPosition: (entryId: String, targetIndex: Int, expectedRevision: Long) -> Unit, onRemoveEntry: (String) -> Unit, onUndoRemove: () -> Unit, onOpenAlbum: (String) -> Unit, onOpenArtist: (String) -> Unit,
    /** Owner, 21 November 2026 (queue markup): History shows the songs already played, under those up next. */
    showHistory: Boolean = false,
    /** Night plan 5B (23 November 2026): the empty queue's button shows History; null leaves the state without one. */
    onShowHistory: (() -> Unit)? = null,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberRiffLazyListState()) {
    val projection=remember(queueEntries,currentEntryId){queueInspectorProjection(queueEntries,currentEntryId)}
    val shownRows=remember(projection,showHistory){if(showHistory)projection.rows else projection.rows.filterNot{it.earlier}}
    val currentIndex=remember(queueEntries,currentEntryId){queueEntries.indexOfFirst{it.queueId==currentEntryId}.let{if(it>=0)it else -1}}
    var selectionAnchor by remember {mutableStateOf<String?>(null)}
    var clickControl by remember {mutableStateOf(false)};var clickShift by remember {mutableStateOf(false)};var clickSecondary by remember {mutableStateOf(false)}
    val dropHost=LocalDesktopHost.current
    var selectedQueueIds by remember { mutableStateOf(setOf<String>()) }
    var contextMenuEntry by remember { mutableStateOf<QueueEntry?>(null) }
    // Audit F7 (owner, 20 November): the menu opens where it was asked for: the pointer, the ⋮ button or the row.
    var contextMenuAnchor by remember { mutableStateOf<Rect?>(null) }
    var dragSession by remember { mutableStateOf<QueueDragSession?>(null) }
    val draggingEntryId = dragSession?.entry?.queueId
    val density = LocalDensity.current
    val edgeZonePx = with(density) { RiffQueuePanel.edgeScrollZone.toPx() }
    val viewportBoundsInWindow = remember { AtomicReference(Rect.Zero) }
    var viewportHeightPx by remember { mutableFloatStateOf(0f) }
    val rowRectsInWindow = remember { HashMap<String, Rect>() }
    val handleRectsInWindow = remember { HashMap<String, Rect>() }
    // Owner, 22 November 2026: a drag goes on while the song changes. The drop reads the queue as it is then.
    val latestRows by rememberUpdatedState(shownRows)
    val latestRevision by rememberUpdatedState(queueRevision)
    val latestOnMoveEntryToPosition by rememberUpdatedState(onMoveEntryToPosition)
    // T6.1: song-tinted backdrop, as the phone's queue is drawn on the colour of the song playing.
    val tone by rememberArtworkTone(currentTrack)
    ShareToneWithShell(tone)
    val playback=collectHostSlice(QueuePlaybackSlice(true,1f,RepeatMode.Off,currentTrack.isLive,false)){snapshot->
        QueuePlaybackSlice(snapshot.isPlaying,effectivePlaybackSpeed(snapshot,snapshot.currentTrack),snapshot.repeatMode,
            snapshot.currentTrack.isLive,snapshot.isShuffle)
    }
    // A drag ends when the row disappears (it started playing, or was removed).
    LaunchedEffect(shownRows, dragSession) {
        val active = dragSession ?: return@LaunchedEffect
        if (shownRows.none { it.entry.queueId == active.entry.queueId }) dragSession = null
    }
    // History opens above Up next: show the two most recent played songs and keep Up next in view; hiding it goes back to the top.
    LaunchedEffect(showHistory) {
        val played=shownRows.count{it.earlier}
        listState.scrollToItem(if(showHistory)(played-2).coerceAtLeast(0) else 0)
    }
    // Task 13.12 (Q18-096): scrolling to the last queue item asks radio for another batch up to RADIO_QUEUE_LIMIT (200).
    LaunchedEffect(listState, shownRows.size) {
        if (shownRows.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .collect { last -> if (last != null && last >= shownRows.lastIndex) dropHost?.dispatch(DesktopCommand.ExtendRadio) }
    }

    // Frame-synced edge-scrolling loop while dragging near the upper or lower bounds of the queue viewport.
    LaunchedEffect(dragSession, edgeZonePx) {
        val session = dragSession ?: return@LaunchedEffect
        var lastFrameNanos = 0L
        var fractionalPx = 0f
        while (isActive && dragSession === session) {
            val frameNanos = withFrameNanos { it }
            if (lastFrameNanos == 0L) {
                lastFrameNanos = frameNanos
                continue
            }
            val dtSec = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, QUEUE_EDGE_SCROLL_MAX_DT_SEC)
            lastFrameNanos = frameNanos
            if (dtSec <= 0f) continue
            val velocityPxPerSec = queueEdgeScrollVelocityPxPerSec(
                pointerYInViewport = session.pointerYInViewport,
                viewportHeightPx = viewportHeightPx,
                edgeZonePx = edgeZonePx,
                density = density.density,
            )
            if (velocityPxPerSec == 0f) {
                fractionalPx = 0f
                continue
            }
            val canScroll = if (velocityPxPerSec < 0f) listState.canScrollBackward else listState.canScrollForward
            if (!canScroll) {
                fractionalPx = 0f
                continue
            }
            val desired = velocityPxPerSec * dtSec + fractionalPx
            var consumed = 0f
            // Use UserInput priority so active drag edge-scrolling immediately preempts any lingering wheel momentum.
            listState.scroll(androidx.compose.foundation.MutatePriority.UserInput) {
                consumed = scrollBy(desired)
            }
            fractionalPx = if (consumed == 0f && abs(desired) >= 1f) 0f else desired - consumed
        }
    }

    fun visibleQueueRowPlaces(): List<QueueRowPlace> {
        val ids = latestRows.associate { it.entry.queueId to it.queueIndex }
        val viewportStart = listState.layoutInfo.viewportStartOffset
        return listState.layoutInfo.visibleItemsInfo
            .filter { it.key is String && it.key in ids }
            .map { QueueRowPlace(it.key as String, it.offset - viewportStart, it.size) }
    }

    fun commitDrop(session: QueueDragSession) {
        val ids = latestRows.associate { it.entry.queueId to it.queueIndex }
        val placed = visibleQueueRowPlaces()
        val draggedTopY = queueDraggedRowTopPx(
            pointerYInViewport = session.pointerYInViewport,
            grabOffsetY = session.grabOffsetY,
            viewportHeightPx = viewportHeightPx,
        )
        val draggedCentreY = draggedTopY + session.rowHeightPx / 2f
        val targetId = queueDropTargetAtViewportY(session.entry.queueId, draggedCentreY, placed)
        val targetIndex = targetId?.let(ids::get)
        if (targetIndex != null && targetIndex != ids[session.entry.queueId]) {
            latestOnMoveEntryToPosition(session.entry.queueId, targetIndex, latestRevision)
        }
    }

    // T6.1: real-time start times: the next song says "in 4 min" and the rest their clock time. They are hidden while
    // paused, under repeat-one and after a length YouTube did not state, exactly as on the phone.
    val currentDuration=currentTrack.durationMs
    val repeatOne=playback.repeat==RepeatMode.One
    val now by produceState(System.currentTimeMillis(),playback.playing,repeatOne,playback.live){
        value=System.currentTimeMillis()
        if(playback.playing&&!repeatOne&&!playback.live)while(true){delay(QUEUE_CLOCK_TICK_MS);value=System.currentTimeMillis()}
    }
    // The clock ticks ten times a second; the start times only need it every QUEUE_CLOCK_TICK_MS.
    val positionMs by remember(position){derivedStateOf{(position?.value?:0L)/QUEUE_CLOCK_TICK_MS*QUEUE_CLOCK_TICK_MS}}
    val endAt=queuePlaybackEndsAt(playback.playing&&!currentTrack.isLive,repeatOne,currentDuration,positionMs,now,playback.speed)
    val upNextEntries=remember(queueEntries,currentIndex){queueEntries.drop((currentIndex+1).coerceAtLeast(0))}
    val starts=remember(upNextEntries,endAt,playback.speed){queueStartTimes(upNextEntries,endAt,playback.speed)}
    fun startLabel(row:QueueInspectorRow):String? {
        val away=queueRowAway(row.queueIndex,currentIndex)
        if(away<=0)return null
        val start=starts.getOrNull(away-1) ?: return null
        return if(away==1)queueInLabel(start,now) else queueClockLabel(start)
    }
    val heldPlace=if(draggingEntryId==null)-1 else shownRows.indexOfFirst{it.entry.queueId==draggingEntryId}
    val heldStays=dragSession?.let{session->latestRows.firstOrNull{it.entry.queueId==session.entry.queueId}?.queueIndex==session.startQueueIndex}?:false
    val autoplayAt=remember(shownRows,heldPlace,heldStays){queueAutoplayAt(shownRows.map{it.entry},-1,heldPlace,heldStays)}
    val slots=remember(shownRows,autoplayAt,showHistory){
        buildList {
            shownRows.forEachIndexed { index, row ->
                if(showHistory&&row.earlier&&(index==0||!shownRows[index-1].earlier))add(QueueSlot(title="Played earlier"))
                if(showHistory&&!row.earlier&&index>0&&shownRows[index-1].earlier)add(QueueSlot(title="Up next"))
                if(index==autoplayAt)add(QueueSlot(title="Autoplay"))
                add(QueueSlot(row=row))
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(0f to tone.copy(alpha=RiffOpacity.card),
        1f to Color.Transparent)).riffSongDropTarget {song->dropHost?.dispatch(DesktopCommand.AddTrackToQueue(song))}) {
        // Undo Banner if an item was recently removed
        if (lastRemovedItem != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = RiffDesktop.cardInset)
                    .background(RiffSurfaceColors.storyRose, RoundedCornerShape(RiffDesktop.smallRadius))
                    .border(RiffDesktop.hairline, LocalAccent.current.copy(alpha = RiffOpacity.half), RoundedCornerShape(RiffDesktop.smallRadius))
                    .padding(horizontal = RiffDesktop.rowInset, vertical = RiffDesktop.smallRadius),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                RiffText("Track removed from queue", style=RiffText.subtitle, color=RiffColors.white)
                Box(
                    modifier = Modifier
                        .riffClickable(role = Role.Button, onClick = onUndoRemove)
                        .padding(horizontal = RiffDesktop.smallRadius, vertical = RiffDesktop.detailGap)
                ) {
                    RiffText("Undo", style = RiffText.subtitle, color = LocalAccent.current)
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    val bounds = coords.boundsInWindow()
                    viewportBoundsInWindow.set(bounds)
                    viewportHeightPx = bounds.height
                }
                // Container-level drag gesture: never disposed when LazyColumn scrolls the dragged row off-screen,
                // and tracks pointer Y directly in fixed viewport coordinates for zero-lag sync during edge-scrolling.
                // T6.1: a hold anywhere on a row drags it; the handle keeps its immediate grab.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val initialEvent = currentEvent
                        if (initialEvent.buttons.isSecondaryPressed ||
                            (initialEvent.button != null && initialEvent.button != PointerButton.Primary)
                        ) return@awaitEachGesture
                        val vp = viewportBoundsInWindow.get()
                        if (vp == Rect.Zero) return@awaitEachGesture
                        val downWindow = Offset(vp.left + down.position.x, vp.top + down.position.y)
                        val hitEntryId = rowRectsInWindow.entries.firstOrNull { (_, rect) ->
                            downWindow.x in rect.left..rect.right && downWindow.y in rect.top..rect.bottom
                        }?.key ?: return@awaitEachGesture
                        val onHandle = handleRectsInWindow[hitEntryId]?.let { rect ->
                            downWindow.x in rect.left..rect.right && downWindow.y in rect.top..rect.bottom
                        } == true
                        val hitRow = latestRows.firstOrNull { it.entry.queueId == hitEntryId } ?: return@awaitEachGesture
                        val rowRect = rowRectsInWindow[hitEntryId] ?: return@awaitEachGesture

                        // Grabbing the handle consumes the press at once, so it can never also play the row. Pressing
                        // the row body leaves the tap to the row and only takes the gesture once the pointer has moved.
                        if (onHandle) down.consume()

                        val rowHeightPx = rowRect.height.coerceAtLeast(1f)
                        val grabOffsetY = (downWindow.y - rowRect.top).coerceIn(0f, rowHeightPx)
                        val touchSlop = viewConfiguration.touchSlop
                        var activeSession: QueueDragSession? = null

                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                    ?: break
                                if (activeSession != null && dragSession !== activeSession) {
                                    // Drag ended externally (e.g., the dragged track started playing or was removed).
                                    break
                                }
                                if (!change.pressed) {
                                    if (activeSession != null) {
                                        change.consume()
                                        activeSession.pointerYInViewport = change.position.y
                                        commitDrop(activeSession)
                                    }
                                    break
                                }
                                val currentY = change.position.y
                                if (activeSession == null) {
                                    if (abs(currentY - down.position.y) >= touchSlop) {
                                        change.consume()
                                        activeSession = QueueDragSession(
                                            entry = hitRow.entry,
                                            startQueueIndex = hitRow.queueIndex,
                                            grabOffsetY = grabOffsetY,
                                            rowHeightPx = rowHeightPx,
                                            initialPointerY = currentY,
                                        )
                                        dragSession = activeSession
                                    }
                                } else {
                                    change.consume()
                                    activeSession.pointerYInViewport = currentY
                                }
                            }
                        } finally {
                            if (activeSession != null && dragSession === activeSession) {
                                dragSession = null
                            }
                        }
                    }
                }
                .testTag("queue_list")
        ) {
            RiffLazyColumn(
                modifier = Modifier.fillMaxSize(), state = listState,
                contentPadding = if (queueEntries.isNotEmpty()) PaddingValues(bottom = RiffQueuePanel.pillHeight + RiffDesktop.cardInset) else PaddingValues(),
                verticalArrangement = Arrangement.spacedBy(RiffDesktop.detailGap)
            ) {
                // Queue markup: the current song is on the left and in the player, so the list starts with what comes next.
                if(projection.upNextCount==0&&!showHistory)item{
                    // Night plan 5B: the shared empty state, as Library and Search use, in place of a plain muted line.
                    RiffEmptyState(RiffIcons.Queue,"Nothing up next","Add songs from any page, or open History.",
                        onShowHistory?.let{"Show history"},onShowHistory?:{},alignStart=true)
                }

                items(slots,key={it.key},contentType={if(it.title!=null)"queue-heading" else "queue-row"}){slot->
                    val title=slot.title
                    if(title!=null){
                        QueueHeading(title)
                    }else{
                        val row=slot.row?:return@items
                        val index=row.queueIndex
                        val entry=row.entry
                        val track = entry.song
                        val away=queueRowAway(index,currentIndex)
                        val isSelected = entry.queueId in selectedQueueIds
                        val isCurrentlyDragged = entry.queueId == draggingEntryId
                        var isRowFocused by remember { mutableStateOf(false) }
                        var rowBounds by remember { mutableStateOf(Rect.Zero) }

                        DisposableEffect(entry.queueId) {
                            onDispose {
                                rowRectsInWindow.remove(entry.queueId)
                                handleRectsInWindow.remove(entry.queueId)
                            }
                        }

                        val rowMotion = LocalMotionPolicy.current
                        if (isCurrentlyDragged) {
                            // Recessed ghost slot preserves list height while the floating overlay tracks the pointer.
                            val slotHeight = with(density) { (dragSession?.rowHeightPx ?: 0f).toDp() }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(slotHeight)
                                    .animateItem(
                                        fadeInSpec = GlassMotion.timed(GlassMotion.selectionMs, rowMotion),
                                        placementSpec = GlassMotion.settle(rowMotion),
                                        fadeOutSpec = GlassMotion.exit(GlassMotion.selectionMs, rowMotion),
                                    )
                                    .clip(RoundedCornerShape(RiffDesktop.cardInset))
                                    .background(RiffColors.white.copy(alpha = RiffOpacity.border))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onGloballyPositioned {
                                        val bounds = it.boundsInWindow()
                                        rowBounds = bounds
                                        rowRectsInWindow[entry.queueId] = bounds
                                    }
                                    // R4.9 (M27): a reordered row fades in, slides to its new place and fades out when removed.
                                    .animateItem(fadeInSpec = GlassMotion.timed(GlassMotion.selectionMs, rowMotion),
                                        placementSpec = GlassMotion.settle(rowMotion),
                                        fadeOutSpec = GlassMotion.exit(GlassMotion.selectionMs, rowMotion))
                                    .zIndex(1f)
                                    .clip(RoundedCornerShape(RiffDesktop.cardInset))
                                    .background(
                                        when {
                                            isSelected -> RiffColors.white.copy(alpha = RiffOpacity.rim)
                                            isRowFocused -> RiffColors.white.copy(alpha = RiffOpacity.border)
                                            else -> Color.Transparent
                                        }
                                    )
                                    .riffHover(HoverKind.Row).riffFocusRing().pointerHoverIcon(PointerIcon.Hand)
                                    .semantics {role=Role.Button;selected=isSelected;contentDescription=track.title+", "+track.artist}
                                    .onFocusChanged { isRowFocused = it.isFocused }
                                    .focusable()
                                    .onKeyEvent { keyEvent ->
                                        if (keyEvent.type == KeyEventType.KeyDown) {
                                            when {
                                                keyEvent.isCtrlPressed && keyEvent.key==Key.A -> {selectedQueueIds=queueEntries.map{it.queueId}.toSet();true}
                                                // Alt+Up revision-safe reorder
                                                keyEvent.isAltPressed && keyEvent.key == Key.DirectionUp -> {
                                                    if (index > 0) {
                                                        onReorderEntry(entry.queueId, true, queueRevision)
                                                        true
                                                    } else false
                                                }
                                                // Alt+Down revision-safe reorder
                                                keyEvent.isAltPressed && keyEvent.key == Key.DirectionDown -> {
                                                    if (index < queueEntries.size - 1) {
                                                        onReorderEntry(entry.queueId, false, queueRevision)
                                                        true
                                                    } else false
                                                }
                                                // Shift+F10 context menu
                                                (keyEvent.isShiftPressed && keyEvent.key == Key.F10) || keyEvent.key==Key.Menu -> {
                                                    contextMenuAnchor = rowBounds
                                                    contextMenuEntry = entry
                                                    true
                                                }
                                                // Delete key removes entry
                                                keyEvent.key == Key.Delete -> {
                                                    if (selectedQueueIds.contains(entry.queueId) && selectedQueueIds.size > 1) {
                                                        selectedQueueIds.forEach { onRemoveEntry(it) }
                                                        selectedQueueIds = emptySet()
                                                    } else {
                                                        onRemoveEntry(entry.queueId)
                                                    }
                                                    true
                                                }
                                                keyEvent.key == Key.Enter -> {
                                                    onPlayQueueEntry(entry.queueId,queueRevision)
                                                    true
                                                }
                                                else -> false
                                            }
                                        } else false
                                    }
                                    .pointerInput(entry.queueId) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                if(event.type==PointerEventType.Press){clickControl=event.keyboardModifiers.isCtrlPressed;clickShift=event.keyboardModifiers.isShiftPressed;clickSecondary=event.button!=null&&event.button!=PointerButton.Primary}
                                                if (event.type == PointerEventType.Press &&
                                                    event.button == PointerButton.Secondary) {
                                                    val at = event.changes.firstOrNull()?.position
                                                    contextMenuAnchor = at?.let { p -> rowBounds.topLeft + p }
                                                        ?.let { p -> Rect(p, p) } ?: rowBounds
                                                    contextMenuEntry = entry
                                                }
                                            }
                                        }
                                    }
                                    .pointerInput(entry.queueId,queueRevision) {
                                        detectTapGestures(
                                            // Owner, 27 November 2026: one click plays the song, as a tap does on the phone; Ctrl or
                                            // Shift with the click still selects.
                                            onTap = {
                                                if(clickSecondary){}
                                                else if(clickControl||clickShift){
                                                    val picked=selectRows(queueEntries.map{it.queueId},selectedQueueIds,selectionAnchor,entry.queueId,clickControl,clickShift);selectedQueueIds=picked.keys;selectionAnchor=picked.anchor
                                                }else{selectedQueueIds=emptySet();selectionAnchor=entry.queueId;onPlayQueueEntry(entry.queueId,queueRevision)}
                                            }
                                        )
                                    }
                                    .padding(vertical = RiffDesktop.compactGap)
                            ) {
                                QueueRowContent(
                                    track = track,
                                    away = away,
                                    timeLabel = startLabel(row),
                                    isDragged = false,
                                    onRemove = { onRemoveEntry(entry.queueId) },
                                    onHandleBounds = { handleRectsInWindow[entry.queueId] = it },
                                )
                            }
                        }
                    }
                }
            }

            // Live drop-insertion indicator and pointer-synced floating dragged row overlay.
            val activeDrag = dragSession
            if (activeDrag != null) {
                val dropIndicatorY by remember(activeDrag) {
                    derivedStateOf {
                        val placed = visibleQueueRowPlaces()
                        val draggedTopY = queueDraggedRowTopPx(
                            pointerYInViewport = activeDrag.pointerYInViewport,
                            grabOffsetY = activeDrag.grabOffsetY,
                            viewportHeightPx = viewportHeightPx,
                        )
                        val draggedCentreY = draggedTopY + activeDrag.rowHeightPx / 2f
                        val targetId = queueDropTargetAtViewportY(activeDrag.entry.queueId, draggedCentreY, placed)
                            ?: return@derivedStateOf null
                        val targetPlace = placed.firstOrNull { it.id == targetId } ?: return@derivedStateOf null
                        val draggedIndex = latestRows.firstOrNull { it.entry.queueId == activeDrag.entry.queueId }?.queueIndex
                        val targetIndex = latestRows.firstOrNull { it.entry.queueId == targetId }?.queueIndex
                        val rawY = if (draggedIndex != null && targetIndex != null && targetIndex > draggedIndex) {
                            (targetPlace.top + targetPlace.height).toFloat()
                        } else {
                            targetPlace.top.toFloat()
                        }
                        val barH = with(density) { RiffQueuePanel.dropIndicatorHeight.toPx() }
                        rawY.coerceIn(0f, (viewportHeightPx - barH).coerceAtLeast(0f))
                    }
                }
                dropIndicatorY?.let { yPx ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(5f)
                            .offset { IntOffset(0, yPx.roundToInt()) }
                            .height(RiffQueuePanel.dropIndicatorHeight)
                            .clip(RoundedCornerShape(RiffQueuePanel.dropIndicatorHeight))
                            .background(LocalAccent.current)
                    )
                }

                val draggedTrack = activeDrag.entry.song
                val draggedSelected = activeDrag.entry.queueId in selectedQueueIds
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(10f)
                        .offset {
                            val topY = queueDraggedRowTopPx(
                                pointerYInViewport = activeDrag.pointerYInViewport,
                                grabOffsetY = activeDrag.grabOffsetY,
                                viewportHeightPx = viewportHeightPx,
                            )
                            IntOffset(0, topY.roundToInt())
                        }
                        .graphicsLayer {
                            scaleX = 1.02f
                            scaleY = 1.02f
                        }
                        .clip(RoundedCornerShape(RiffDesktop.cardInset))
                        .background(RiffColors.white.copy(alpha = RiffOpacity.frost))
                        .border(
                            width = RiffDesktop.focusStroke,
                            color = LocalAccent.current,
                            shape = RoundedCornerShape(RiffDesktop.cardInset),
                        )
                        .semantics {
                            role = Role.Button
                            selected = draggedSelected
                            contentDescription = draggedTrack.title + ", " + draggedTrack.artist
                        }
                        .padding(vertical = RiffDesktop.compactGap)
                ) {
                    QueueRowContent(
                        track = draggedTrack,
                        away = queueRowAway(activeDrag.entry.queueId.let{id->queueEntries.indexOfFirst{it.queueId==id}},currentIndex),
                        timeLabel = null,
                        isDragged = true,
                        onRemove = {},
                        onHandleBounds = null,
                    )
                }
            }
            // T6.1: the footer says what is left and when it ends, with the matched shuffle and repeat controls beside it.
            // Positioned inside the drag container Box (below the zIndex=10f floating dragged row) so dragging to the
            // lower viewport edge stays strictly pointer-synced with zero clamping offset.
            if(queueEntries.isNotEmpty()) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().zIndex(3f)
                    .background(RiffColors.ink.copy(alpha = RiffOpacity.frost))
            ) {
                QueueFooter(
                    left=queueTimeLeft(queueEntries,currentIndex,currentDuration,positionMs),
                    endsAt=queueEndsAt(upNextEntries,endAt,playback.speed,playback.repeat!=RepeatMode.Off),
                    autoplay=queueEntries.any{it.automatic},
                    shuffle=playback.shuffle,
                    repeat=playback.repeat,
                    onShuffle=dropHost?.let { host -> { host.dispatch(DesktopCommand.ToggleShuffle) } },
                    onRepeat=dropHost?.let { host -> { host.dispatch(DesktopCommand.ToggleRepeat) } },
                )
            }
        }

        // Themed Glass Context Menu
        contextMenuEntry?.let { entry ->
            val track = entry.song
            RiffMenuPopup(listOf(
                MenuAction("play","Play",RiffIcons.Play,"Enter"){onPlayQueueEntry(entry.queueId,queueRevision)},
                MenuAction("album","Go to album",RiffIcons.Library,enabled=track.album.isNotBlank()){onOpenAlbum(track.albumId?:"album:${track.album}:${track.artist}")},
                MenuAction("artist","Go to artist",RiffIcons.Podcasts,enabled=track.artist.isNotBlank()){onOpenArtist(track.artistId?:"artist:${track.artist}")},
                MenuAction("remove","Remove from queue",RiffIcons.Close,"Delete"){onRemoveEntry(entry.queueId)}
            )+if(selectedQueueIds.size>1)listOf(MenuAction("remove-selected","Remove selected (${selectedQueueIds.size})",RiffIcons.Close){selectedQueueIds.forEach(onRemoveEntry);selectedQueueIds=emptySet()})else emptyList(), buttonAnchor = contextMenuAnchor) {contextMenuEntry=null}

        }
    }
}

/** T6.1: the sparse section headings of the phone's queue ("Played earlier", "Up next", "Autoplay"). */
@Composable
private fun QueueHeading(title:String) {
    Row(Modifier.fillMaxWidth().heightIn(min=RiffSpace.compactRow)
        .padding(start=RiffQueuePanel.rowGap,end=RiffQueuePanel.rowGap)
        .then(if(title=="Autoplay")Modifier.testTag("queue_autoplay") else Modifier),
        verticalAlignment=Alignment.CenterVertically) {
        RiffText(title,style=RiffText.rowTitle,color=RiffColors.white,modifier=Modifier.weight(1f))
        if(title=="Autoplay")RiffText("added for you",style=RiffText.subtitle,color=RiffColors.muted)
    }
}

/**
 * T6.1: the foot of the queue. The time left is the rest of the song plus every song after it; under it, when the queue
 * ends, or that autoplay keeps adding songs. The shuffle and repeat controls use the player's own rounded transport
 * icons, so the two screens match.
 */
@Composable
private fun QueueFooter(left:QueueTimeLeft?,endsAt:Long?,autoplay:Boolean,shuffle:Boolean,repeat:RepeatMode,
    onShuffle:(()->Unit)?,onRepeat:(()->Unit)?) {
    Row(Modifier.fillMaxWidth().heightIn(min=RiffQueuePanel.pillHeight)
        .padding(top=RiffDesktop.cardInset).testTag("queue_footer"),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffDesktop.detailGap)) {
        if(onShuffle!=null)RiffIconButton(RiffIcons.Shuffle,
            if(shuffle)"Queue shuffle on" else "Queue shuffle off",selected=shuffle,onClick=onShuffle)
        if(onRepeat!=null)RiffIconButton(if(repeat==RepeatMode.One)RiffIcons.RepeatOne else RiffIcons.Repeat,
            when(repeat){RepeatMode.One->"Queue repeat one";RepeatMode.Off->"Queue repeat off";else->"Queue repeat all"},
            selected=repeat!=RepeatMode.Off,onClick=onRepeat)
        Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
            left?.let{RiffText(queueTimeLeftLabel(it.copy(autoplay=false)),style=RiffText.rowTitle,
                color=RiffColors.white,textAlign=TextAlign.Center,modifier=Modifier.testTag("queue_time_left_footer"))}
            queueEndsAtLabel(endsAt,autoplay,::queueClockLabel)?.let{
                RiffText(it,style=RiffText.subtitle,color=RiffColors.muted,textAlign=TextAlign.Center,
                    modifier=Modifier.testTag("queue_ends_at"))}
        }
        Spacer(Modifier.size(RiffDesktop.iconTarget))
        Spacer(Modifier.size(RiffDesktop.iconTarget))
    }
}

@Composable
private fun QueueRowContent(
    track: SongItem,
    away: Int,
    timeLabel: String?,
    isDragged: Boolean,
    onRemove: () -> Unit,
    onHandleBounds: ((Rect) -> Unit)?,
) {
    val motion=LocalMotionPolicy.current
    val cover by animateDpAsState(queueCoverDp(away).dp,GlassMotion.timed(GlassMotion.screenMs,motion),label="queue cover")
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min=cover),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(cover)
                .clip(RoundedCornerShape(RiffDesktop.smallRadius))
                .trackArtwork(track, requestPixels = if(cover>RiffQueuePanel.art)192 else 96)
        )
        Spacer(Modifier.width(RiffQueuePanel.rowGap))
        Column(
            modifier = if (isDragged) Modifier.weight(1f) else Modifier.weight(1f).riffSongDragSource(track)
        ) {
            RiffText(track.title,
                style = if(away in 1..3) RiffText.rowTitle else RiffText.body,
                color = if(away<=0) RiffColors.muted else RiffColors.white,
                maxLines = if(away in 1..3) 2 else 1)
            Spacer(Modifier.height(RiffDesktop.detailGap))
            RiffText(withPlayCount(listOfNotNull(timeLabel,track.artist.takeIf(String::isNotBlank)).joinToString(" · "),rememberSongPlayCount(track)),
                style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
        }

        RiffIconButton(RiffIcons.RemoveCircle, "Remove from queue", shortcut = "Delete", onClick = onRemove)
        // Queue markup: the drag handle sits at the end of the row, as on the phone.
        Box(
            modifier = Modifier
                .size(RiffDesktop.iconTarget)
                .pointerHoverIcon(PointerIcon.Hand)
                .then(
                    if (onHandleBounds != null) {
                        Modifier
                            .onGloballyPositioned { onHandleBounds(it.boundsInWindow()) }
                            .semantics { contentDescription = "Drag to reorder" }
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            val accent = LocalAccent.current
            Canvas(Modifier.size(RiffQueuePanel.handleWidth, RiffQueuePanel.handleGap + RiffQueuePanel.handleBar * 2)) {
                val color = if (isDragged) accent else RiffColors.white.copy(alpha = RiffOpacity.secondary)
                val bar = RiffQueuePanel.handleBar.toPx()
                val corner = androidx.compose.ui.geometry.CornerRadius(bar / 2)
                drawRoundRect(color, size = androidx.compose.ui.geometry.Size(size.width, bar), cornerRadius = corner)
                drawRoundRect(
                    color,
                    topLeft = Offset(0f, size.height - bar),
                    size = androidx.compose.ui.geometry.Size(size.width, bar),
                    cornerRadius = corner,
                )
            }
        }
    }
}

/** Edge-scroll velocity parameters in dp/second (frame-rate independent via withFrameNanos). */
private const val QUEUE_EDGE_SCROLL_MIN_DP_PER_SEC = 180f
private const val QUEUE_EDGE_SCROLL_MAX_DP_PER_SEC = 920f
private const val QUEUE_EDGE_SCROLL_OVERSHOOT_DP_PER_SEC = 360f
private const val QUEUE_EDGE_SCROLL_CAP_DP_PER_SEC = 1100f
private const val QUEUE_EDGE_SCROLL_MAX_ZONE_FRACTION = 0.25f
private const val QUEUE_EDGE_SCROLL_MAX_DT_SEC = 0.05f
/** T6.1: start-time labels settle five times a minute; a queue of a thousand rows is never recomputed per frame. */
private const val QUEUE_CLOCK_TICK_MS = 12_000L

/**
 * Computes vertical auto-scroll velocity in px/sec when dragging a queue row near the upper or lower bounds
 * of the queue viewport. Negative scrolls upward (toward earlier items); positive scrolls downward (toward
 * later items); `0f` inside the middle dead zone.
 */
internal fun queueEdgeScrollVelocityPxPerSec(
    pointerYInViewport: Float,
    viewportHeightPx: Float,
    edgeZonePx: Float,
    density: Float,
): Float {
    if (viewportHeightPx <= 0f || edgeZonePx <= 0f || density <= 0f) return 0f
    val effectiveZone = minOf(edgeZonePx, viewportHeightPx * QUEUE_EDGE_SCROLL_MAX_ZONE_FRACTION)
    if (effectiveZone <= 0f) return 0f
    val penetration: Float
    val sign: Float
    when {
        pointerYInViewport < effectiveZone -> {
            penetration = (effectiveZone - pointerYInViewport) / effectiveZone
            sign = -1f
        }
        pointerYInViewport > viewportHeightPx - effectiveZone -> {
            penetration = (pointerYInViewport - (viewportHeightPx - effectiveZone)) / effectiveZone
            sign = 1f
        }
        else -> return 0f
    }
    val normalized = penetration.coerceIn(0f, 1f)
    val overshoot = (penetration - 1f).coerceIn(0f, 1f)
    val speedDp = (
        QUEUE_EDGE_SCROLL_MIN_DP_PER_SEC +
            (QUEUE_EDGE_SCROLL_MAX_DP_PER_SEC - QUEUE_EDGE_SCROLL_MIN_DP_PER_SEC) * normalized * normalized +
            QUEUE_EDGE_SCROLL_OVERSHOOT_DP_PER_SEC * overshoot
        ).coerceAtMost(QUEUE_EDGE_SCROLL_CAP_DP_PER_SEC)
    return sign * speedDp * density
}

/**
 * Computes the floating dragged row's top Y in viewport pixels so it stays strictly synced with the pointer
 * during active scrolling and queue mutations. Anchors pointer reference at `[0f, viewportHeightPx]` only when
 * the pointer moves outside the viewport bounds.
 */
internal fun queueDraggedRowTopPx(
    pointerYInViewport: Float,
    grabOffsetY: Float,
    viewportHeightPx: Float,
): Float {
    val anchoredPointerY = if (viewportHeightPx > 0f) {
        pointerYInViewport.coerceIn(0f, viewportHeightPx)
    } else {
        pointerYInViewport
    }
    return anchoredPointerY - grabOffsetY
}

/** A visible queue row's place in the list, in pixels. */
internal data class QueueRowPlace(val id: String, val top: Int, val height: Int)

/**
 * Resolves the drop target from the dragged row's centre in viewport coordinates against currently visible rows.
 * T6.1: each row contributes its own height, so the taller songs near the player and the compact ones further down
 * are measured as they really are. Works even when the dragged row's original slot has scrolled off-screen.
 */
internal fun queueDropTargetAtViewportY(
    draggedId: String,
    draggedCentreY: Float,
    rows: List<QueueRowPlace>,
): String? {
    if (rows.isEmpty()) return null
    val target = rows.firstOrNull { it.height > 0 && draggedCentreY >= it.top && draggedCentreY < it.top + it.height }
        ?: rows.minByOrNull { abs(it.top + it.height / 2f - draggedCentreY) }
    return target?.id?.takeIf { it != draggedId }
}

/**
 * Audit F6 (owner, 20 November): where a dragged queue row lands. Its centre, moved by the drag, picks the row it is
 * over, or the nearest row past either end. Null when it stays on itself or is not on screen.
 */
internal fun queueDropTarget(draggedId: String, dragOffsetPx: Float, rows: List<QueueRowPlace>): String? {
    val dragged = rows.firstOrNull { it.id == draggedId } ?: return null
    val centre = dragged.top + dragged.height / 2f + dragOffsetPx
    return queueDropTargetAtViewportY(draggedId, centre, rows)
}
