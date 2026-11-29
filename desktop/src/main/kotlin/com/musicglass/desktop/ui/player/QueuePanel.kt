@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.nestedscroll.*
import kotlinx.coroutines.isActive
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch


/** The queue's time left, e.g. "18 min left", for the panel's subtitle; null when it cannot be told. */
@Composable internal fun queueTimeLeftText(queueEntries:List<QueueEntry>,currentEntryId:String?,currentTrack:SongItem,position:State<Long>?):String? {
    val minute by remember(position){derivedStateOf{(position?.value?:0L)/60_000}}
    val index=queueEntries.indexOfFirst{it.queueId==currentEntryId}
    return remember(queueEntries,index,currentTrack.durationMs,minute){
        queueTimeLeft(queueEntries,index,currentTrack.durationMs,minute*60_000)?.let(::queueTimeLeftLabel) }
}

@Composable
internal fun QueueView(currentTrack: SongItem, queueEntries: List<QueueEntry>, queueRevision: Long, currentEntryId: String?, lastRemovedItem: Pair<Int, QueueEntry>?, position: State<Long>? = null, onPlayQueueEntry: (String,Long) -> Unit, onReorder: (from: Int, to: Int) -> Unit, onReorderEntry: (entryId: String, moveUp: Boolean, expectedRevision: Long) -> Unit, onMoveEntryToPosition: (entryId: String, targetIndex: Int, expectedRevision: Long) -> Unit, onRemoveEntry: (String) -> Unit, onUndoRemove: () -> Unit, onOpenAlbum: (String) -> Unit, onOpenArtist: (String) -> Unit,
    /** Owner, 21 November 2026 (queue markup): History shows the songs already played, under those up next. */
    showHistory: Boolean = false,
    /** Night plan 5B (23 November 2026): the empty queue's button shows History; null leaves the state without one. */
    onShowHistory: (() -> Unit)? = null) {
    val projection=remember(queueEntries,currentEntryId){queueInspectorProjection(queueEntries,currentEntryId)}
    val shownRows=remember(projection,showHistory){if(showHistory)projection.rows else projection.rows.filterNot{it.earlier}}
    var selectionAnchor by remember {mutableStateOf<String?>(null)}
    var clickControl by remember {mutableStateOf(false)};var clickShift by remember {mutableStateOf(false)};var clickSecondary by remember {mutableStateOf(false)}
    val dropHost=LocalDesktopHost.current
    var selectedQueueIds by remember { mutableStateOf(setOf<String>()) }
    var contextMenuEntry by remember { mutableStateOf<QueueEntry?>(null) }
    // Audit F7 (owner, 20 November): the menu opens where it was asked for: the pointer, the ⋮ button or the row.
    var contextMenuAnchor by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var draggingEntryId by remember { mutableStateOf<String?>(null) }
    var dragOffsetPx by remember { mutableStateOf(0f) }
    val listState = rememberLazyListState()
    // Owner, 22 November 2026: a drag goes on while the song changes. The drop reads the queue as it is then.
    val latestRows by rememberUpdatedState(shownRows)
    val latestRevision by rememberUpdatedState(queueRevision)
    // A dragged song that leaves the list (it started playing, or was removed) ends its drag.
    LaunchedEffect(shownRows) { if (draggingEntryId != null && shownRows.none { it.entry.queueId == draggingEntryId }) { draggingEntryId = null; dragOffsetPx = 0f } }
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

    Column(modifier = Modifier.fillMaxSize().riffSongDropTarget {song->dropHost?.dispatch(DesktopCommand.AddTrackToQueue(song))}) {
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
                    RiffText("Undo", style=RiffText.subtitle, color=LocalAccent.current)
                }
            }
        }

        RiffLazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(), state = listState,
            verticalArrangement = Arrangement.spacedBy(RiffDesktop.detailGap)
        ) {
            // Queue markup: the current song is on the left and in the player, so the list starts with what comes next.
            if(projection.upNextCount==0&&!showHistory)item{
                // Night plan 5B: the shared empty state, as Library and Search use, in place of a plain muted line.
                RiffEmptyState(RiffIcons.Queue,"Nothing up next","Add songs from any page, or open History.",
                    onShowHistory?.let{"Show history"},onShowHistory?:{},alignStart=true)
            }

            // Up Next items with pointer dragging, keyboard reordering, multiselect, and context menu
            itemsIndexed(
                items = shownRows,
                key = { _, row -> row.entry.queueId }
            ) { displayIndex, row ->
                val index=row.queueIndex
                val entry=row.entry
                if(row.earlier && (displayIndex==0 || !shownRows[displayIndex-1].earlier))RiffText("Played earlier", style=RiffText.rowTitle, color=RiffColors.white,
                    modifier=Modifier.padding(top=RiffSpace.item,bottom=RiffDesktop.detailGap))
                if(!row.earlier && displayIndex>0 && shownRows[displayIndex-1].earlier)RiffText("Up next", style=RiffText.rowTitle, color=RiffColors.white,
                    modifier=Modifier.padding(top=RiffSpace.item,bottom=RiffDesktop.detailGap))
                val track = entry.song
                val isSelected = entry.queueId in selectedQueueIds
                val isCurrentlyDragged = entry.queueId == draggingEntryId
                var isRowFocused by remember { mutableStateOf(false) }
                var rowBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }

                val rowMotion = LocalMotionPolicy.current
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned {
                            val bounds = it.boundsInWindow()
                            // Owner, 22 November 2026: when the list moves under a dragged row (the song changed and a
                            // row above left), the row keeps its place under the pointer instead of jumping with it.
                            if (entry.queueId == draggingEntryId && rowBounds != androidx.compose.ui.geometry.Rect.Zero)
                                dragOffsetPx -= bounds.top - rowBounds.top
                            rowBounds = bounds
                        }
                        // R4.9 (M27): a reordered row fades in, slides to its new place and fades out when removed.
                        .animateItem(fadeInSpec = GlassMotion.timed(GlassMotion.selectionMs, rowMotion),
                            placementSpec = GlassMotion.settle(rowMotion),
                            fadeOutSpec = GlassMotion.exit(GlassMotion.selectionMs, rowMotion))
                        .offset {
                            if (isCurrentlyDragged) IntOffset(0, dragOffsetPx.roundToInt())
                            else IntOffset.Zero
                        }
                        .graphicsLayer {
                            val grow = if (isCurrentlyDragged) 1.02f else 1f
                            scaleX = grow
                            scaleY = grow
                        }
                        .zIndex(if (isCurrentlyDragged) 10f else 1f)
                        .clip(RoundedCornerShape(RiffDesktop.cardInset))
                        .background(
                            when {
                                isCurrentlyDragged -> RiffColors.white.copy(alpha = RiffOpacity.frost)
                                isSelected -> RiffColors.white.copy(alpha = RiffOpacity.rim)
                                isRowFocused -> RiffColors.white.copy(alpha = RiffOpacity.border)
                                else -> Color.Transparent
                            }
                        )
                        .border(
                            width = if (isCurrentlyDragged) RiffDesktop.focusStroke else RiffDesktop.zero,
                            color = if (isCurrentlyDragged) LocalAccent.current else Color.Transparent,
                            shape = RoundedCornerShape(RiffDesktop.cardInset)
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
                                            ?.let { p -> androidx.compose.ui.geometry.Rect(p, p) } ?: rowBounds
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(RiffQueuePanel.art)
                                .clip(RoundedCornerShape(RiffDesktop.smallRadius))
                                .trackArtwork(track, requestPixels = 96)
                        )
                        Spacer(Modifier.width(RiffQueuePanel.rowGap))
                        Column(Modifier.weight(1f).riffSongDragSource(track)) {
                            RiffText(track.title, style=RiffText.body, color=RiffColors.white)
                            Spacer(Modifier.height(RiffDesktop.detailGap))
                            RiffText(track.artist, style=RiffText.subtitle, color=RiffColors.muted)
                        }

                        RiffIconButton(RiffIcons.RemoveCircle, "Remove from queue", shortcut = "Delete") { onRemoveEntry(entry.queueId) }
                        // Queue markup: the drag handle sits at the end of the row, as on the phone.
                        Box(
                            modifier = Modifier
                                .size(RiffDesktop.iconTarget).pointerHoverIcon(PointerIcon.Hand)
                                // Keyed on the row alone: keyed on the revision or the playing song, a song change
                                // restarted the listener mid-drag and left the row lifted over its neighbour.
                                .pointerInput(entry.queueId) {
                                    try { detectVerticalDragGestures(
                                        onDragStart = {
                                            draggingEntryId = entry.queueId
                                            dragOffsetPx = 0f
                                        },
                                        onDragEnd = {
                                            // Audit F6: the drop lands on the row under the dragged row's centre, from
                                            // the rows' measured places, not a fixed row height.
                                            val ids = latestRows.associate { it.entry.queueId to it.queueIndex }
                                            val placed = listState.layoutInfo.visibleItemsInfo
                                                .filter { it.key is String && it.key in ids }
                                                .map { QueueRowPlace(it.key as String, it.offset, it.size) }
                                            val targetId = queueDropTarget(entry.queueId, dragOffsetPx, placed)
                                            val targetIndex = targetId?.let(ids::get)
                                            if (targetIndex != null && targetIndex != ids[entry.queueId]) {
                                                onMoveEntryToPosition(entry.queueId, targetIndex, latestRevision)
                                            }
                                            draggingEntryId = null
                                            dragOffsetPx = 0f
                                        },
                                        onDragCancel = {
                                            draggingEntryId = null
                                            dragOffsetPx = 0f
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetPx += dragAmount
                                        }
                                    ) } finally {
                                        // The listener ended without a drop (the row left the list): never leave it lifted.
                                        if (draggingEntryId == entry.queueId) { draggingEntryId = null; dragOffsetPx = 0f }
                                    }
                                }
                                .semantics { contentDescription = "Drag to reorder" },
                            contentAlignment = Alignment.Center
                        ) {
                            val accent = LocalAccent.current
                            Canvas(Modifier.size(RiffQueuePanel.handleWidth, RiffQueuePanel.handleGap + RiffQueuePanel.handleBar * 2)) {
                                val color = if (isCurrentlyDragged) accent else RiffColors.white.copy(alpha = RiffOpacity.secondary)
                                val bar = RiffQueuePanel.handleBar.toPx()
                                val corner = androidx.compose.ui.geometry.CornerRadius(bar / 2)
                                drawRoundRect(color, size = androidx.compose.ui.geometry.Size(size.width, bar), cornerRadius = corner)
                                drawRoundRect(color, topLeft = Offset(0f, size.height - bar),
                                    size = androidx.compose.ui.geometry.Size(size.width, bar), cornerRadius = corner)
                            }
                        }
                    }
                }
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

/** A visible queue row's place in the list, in pixels. */
internal data class QueueRowPlace(val id: String, val top: Int, val height: Int)

/**
 * Audit F6 (owner, 20 November): where a dragged queue row lands. Its centre, moved by the drag, picks the row it is
 * over, or the nearest row past either end. Null when it stays on itself or is not on screen.
 */
internal fun queueDropTarget(draggedId: String, dragOffsetPx: Float, rows: List<QueueRowPlace>): String? {
    val dragged = rows.firstOrNull { it.id == draggedId } ?: return null
    val centre = dragged.top + dragged.height / 2f + dragOffsetPx
    val target = rows.firstOrNull { centre >= it.top && centre < it.top + it.height }
        ?: rows.minByOrNull { kotlin.math.abs(it.top + it.height / 2f - centre) }
    return target?.id?.takeIf { it != draggedId }
}
