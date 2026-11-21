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


@Composable internal fun QueueTimeLeftText(queueEntries:List<QueueEntry>,currentEntryId:String?,currentTrack:SongItem,position:State<Long>?) {
    val minute by remember(position){derivedStateOf{(position?.value?:0L)/60_000}}
    val index=queueEntries.indexOfFirst{it.queueId==currentEntryId}
    val left=remember(queueEntries,index,currentTrack.durationMs,minute){
        queueTimeLeft(queueEntries,index,currentTrack.durationMs,minute*60_000)?.let(::queueTimeLeftLabel) }
    left?.let{RiffText(it,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1,modifier=Modifier.testTag("queue_time_left"))}
}

@Composable
internal fun QueueView(currentTrack: SongItem, queueEntries: List<QueueEntry>, queueRevision: Long, currentEntryId: String?, lastRemovedItem: Pair<Int, QueueEntry>?, position: State<Long>? = null, onPlayQueueEntry: (String,Long) -> Unit, onReorder: (from: Int, to: Int) -> Unit, onReorderEntry: (entryId: String, moveUp: Boolean, expectedRevision: Long) -> Unit, onMoveEntryToPosition: (entryId: String, targetIndex: Int, expectedRevision: Long) -> Unit, onRemoveEntry: (String) -> Unit, onUndoRemove: () -> Unit, onOpenAlbum: (String) -> Unit, onOpenArtist: (String) -> Unit,
    /** Live audit (21 November 2026): the full player shows DJ order in its own panel, so it passes how to open it. */
    onOpenDj: (() -> Unit)? = null) {
    val projection=remember(queueEntries,currentEntryId){queueInspectorProjection(queueEntries,currentEntryId)}
    var selectionAnchor by remember {mutableStateOf<String?>(null)}
    var clickControl by remember {mutableStateOf(false)};var clickShift by remember {mutableStateOf(false)}
    val dropHost=LocalDesktopHost.current
    var selectedQueueIds by remember { mutableStateOf(setOf<String>()) }
    var contextMenuEntry by remember { mutableStateOf<QueueEntry?>(null) }
    // Audit F7 (owner, 20 November): the menu opens where it was asked for: the pointer, the ⋮ button or the row.
    var contextMenuAnchor by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var draggingEntryId by remember { mutableStateOf<String?>(null) }
    var dragOffsetPx by remember { mutableStateOf(0f) }
    val listState = rememberLazyListState()

    Column(modifier = Modifier.fillMaxSize().riffSongDropTarget {song->dropHost?.dispatch(DesktopCommand.AddTrackToQueue(song))}) {
        dropHost?.let{host->
            val shuffled by remember(host){host.state.map{it.isShuffle}.distinctUntilChanged()}.collectAsState(host.state.value.isShuffle)
            val currentIndex=queueEntries.indexOfFirst{it.queueId==currentEntryId}
            if(currentIndex>=0&&queueEntries.drop(currentIndex+1).any{it.automatic})RiffIconButton(RiffIcons.Refresh,"Refresh suggestions"){host.dispatch(DesktopCommand.RefreshSuggestions)}
            if(queueEntries.size-queueEntries.indexOfFirst{it.queueId==currentEntryId}-1>=2)RiffButton("DJ order",{onOpenDj?.invoke()?:host.dispatch(DesktopCommand.Dj(DjAction.Open))})
            if(shuffled)RiffButton("Reshuffle",{host.dispatch(DesktopCommand.ReshuffleQueue)})
        }
        QueueTimeLeftText(queueEntries,currentEntryId,currentTrack,position)
        // Undo Banner if an item was recently removed
        if (lastRemovedItem != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = RiffDesktop.cardInset)
                    .background(RiffSurfaceColors.storyRose, RoundedCornerShape(RiffDesktop.smallRadius))
                    .border(RiffDesktop.hairline, RiffColors.pink.copy(alpha = RiffOpacity.half), RoundedCornerShape(RiffDesktop.smallRadius))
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
                    RiffText("Undo", style=RiffText.subtitle, color=RiffColors.pink)
                }
            }
        }

        RiffLazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(), state = listState,
            verticalArrangement = Arrangement.spacedBy(RiffDesktop.smallRadius)
        ) {
            // Now Playing Section
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RiffColors.white.copy(alpha = RiffOpacity.border), RoundedCornerShape(RiffDesktop.rowInset))
                        .padding(RiffDesktop.cardInset),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(RiffDesktop.desktopRowHeight)
                            .clip(RoundedCornerShape(RiffDesktop.smallRadius))
                            .trackArtwork(currentTrack)
                    )
                    Spacer(Modifier.width(RiffDesktop.rowInset))
                    Column(Modifier.weight(1f)) {
                        RiffText(currentTrack.title, style=RiffText.body, color=RiffColors.white)
                        Spacer(Modifier.height(RiffDesktop.detailGap))
                        RiffText(currentTrack.artist, style=RiffText.subtitle, color=RiffColors.muted)
                    }
                    Box(
                        modifier = Modifier
                            .size(RiffDesktop.smallRadius)
                            .background(RiffColors.pink, CircleShape)
                    )
                }
                Spacer(Modifier.height(RiffDesktop.compactInset))
                val upNextCount = projection.upNextCount
                RiffText("UP NEXT ($upNextCount)", style=RiffText.subtitle, color=RiffColors.muted)
            }

            // Up Next items with pointer dragging, keyboard reordering, multiselect, and context menu
            itemsIndexed(
                items = projection.rows,
                key = { _, row -> row.entry.queueId }
            ) { displayIndex, row ->
                val index=row.queueIndex
                val entry=row.entry
                if(row.earlier && (displayIndex==0 || !projection.rows[displayIndex-1].earlier))RiffText("EARLIER IN QUEUE (${projection.rows.size-projection.upNextCount})", style=RiffText.subtitle, color=RiffColors.muted)
                val track = entry.song
                val isSelected = entry.queueId in selectedQueueIds
                val isCurrentlyDragged = entry.queueId == draggingEntryId
                var isRowFocused by remember { mutableStateOf(false) }
                var rowBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
                var moreBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }

                val rowMotion = LocalMotionPolicy.current
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { rowBounds = it.boundsInWindow() }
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
                            color = if (isCurrentlyDragged) RiffColors.pink else Color.Transparent,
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
                                    if(event.type==PointerEventType.Press){clickControl=event.keyboardModifiers.isCtrlPressed;clickShift=event.keyboardModifiers.isShiftPressed}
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
                                onTap = {
                                    val picked=selectRows(queueEntries.map{it.queueId},selectedQueueIds,selectionAnchor,entry.queueId,clickControl,clickShift);selectedQueueIds=picked.keys;selectionAnchor=picked.anchor
                                },
                                onDoubleTap = {
                                    onPlayQueueEntry(entry.queueId,queueRevision)
                                }
                            )
                        }
                        .padding(horizontal = RiffDesktop.smallRadius, vertical = RiffDesktop.compactGap)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Drag Grip Handle with Pointer Drag Gestures
                        Box(
                            modifier = Modifier
                                .size(RiffDesktop.largeArtworkRadius, RiffDesktop.screenHorizontalInset)
                                .pointerInput(entry.queueId, queueRevision, currentEntryId) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            draggingEntryId = entry.queueId
                                            dragOffsetPx = 0f
                                        },
                                        onDragEnd = {
                                            // Audit F6: the drop lands on the row under the dragged row's centre, from
                                            // the rows' measured places, not a fixed row height.
                                            val ids = projection.rows.associate { it.entry.queueId to it.queueIndex }
                                            val placed = listState.layoutInfo.visibleItemsInfo
                                                .filter { it.key is String && it.key in ids }
                                                .map { QueueRowPlace(it.key as String, it.offset, it.size) }
                                            val targetId = queueDropTarget(entry.queueId, dragOffsetPx, placed)
                                            val targetIndex = targetId?.let(ids::get)
                                            if (targetIndex != null && targetIndex != index) {
                                                onMoveEntryToPosition(entry.queueId, targetIndex, queueRevision)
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
                                    )
                                }
                                .padding(end = RiffDesktop.microInset),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(Modifier.size(RiffDesktop.cardInset, RiffDesktop.panelRadius)) {
                                val dotRadius = RiffDesktop.lyricStrokeThin.toPx()
                                val color = if (isCurrentlyDragged) RiffColors.pink else RiffColors.muted.copy(alpha = RiffOpacity.secondary)
                                drawCircle(color, dotRadius, Offset(RiffDesktop.detailGap.toPx(), RiffDesktop.microInset.toPx()))
                                drawCircle(color, dotRadius, Offset(RiffDesktop.compactGap.toPx(), RiffDesktop.microInset.toPx()))
                                drawCircle(color, dotRadius, Offset(RiffDesktop.detailGap.toPx(), RiffDesktop.smallRadius.toPx()))
                                drawCircle(color, dotRadius, Offset(RiffDesktop.compactGap.toPx(), RiffDesktop.smallRadius.toPx()))
                                drawCircle(color, dotRadius, Offset(RiffDesktop.detailGap.toPx(), RiffDesktop.rowInset.toPx()))
                                drawCircle(color, dotRadius, Offset(RiffDesktop.compactGap.toPx(), RiffDesktop.rowInset.toPx()))
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(RiffDesktop.compactArtwork)
                                .clip(RoundedCornerShape(RiffDesktop.smallRadius))
                                .trackArtwork(track)
                        )
                        Spacer(Modifier.width(RiffDesktop.cardInset))
                        Column(Modifier.weight(1f).riffSongDragSource(track)) {
                            RiffText(track.title, style=RiffText.body, color=RiffColors.white)
                            Spacer(Modifier.height(RiffDesktop.detailGap))
                            RiffText(track.artist, style=RiffText.subtitle, color=RiffColors.muted)
                        }

                        // Move Up Action (revision-safe)
                        if (index > 0) {
                            ActionMiniIcon("Move Up (Alt+Up)", onClick = {
                                onReorderEntry(entry.queueId, true, queueRevision)
                            })
                        }

                        // Move Down Action (revision-safe)
                        if (index < queueEntries.size - 1) {
                            ActionMiniIcon("Move Down (Alt+Down)", onClick = {
                                onReorderEntry(entry.queueId, false, queueRevision)
                            })
                        }

                        // Overflow / Context Menu Action Button
                        Box(Modifier.onGloballyPositioned { moreBounds = it.boundsInWindow() }) {
                            ActionMiniIcon("More Actions", onClick = { contextMenuAnchor = moreBounds; contextMenuEntry = entry })
                        }

                        // Remove Action
                        ActionMiniIcon("Remove from queue", onClick = { onRemoveEntry(entry.queueId) })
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

@Composable private fun ActionMiniIcon(action:String,onClick:()->Unit) {
    val icon=when(action){"More Actions"->RiffIcons.More;"Remove from queue"->RiffIcons.Close;else->RiffIcons.Back}
    val angle=when{action.startsWith("Move Up")->90f;action.startsWith("Move Down")->-90f;else->0f}
    RiffIconButton(icon,action,shortcut=when{action.startsWith("Move Up")->"Alt+Up";action.startsWith("Move Down")->"Alt+Down";action=="More Actions"->"Shift+F10";action=="Remove from queue"->"Delete";else->null},
        modifier=Modifier.rotate(angle),onClick=onClick)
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
