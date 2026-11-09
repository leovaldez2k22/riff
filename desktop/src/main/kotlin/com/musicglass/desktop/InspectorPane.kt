@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.musicglass.desktop

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState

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

/**
 * Inspector pane providing Queue management (pointer dragging, revision safety,
 * Alt+Up/Down, multiselect, context menus, Undo) and real-time synchronized karaoke Lyrics.
 */
@Composable
internal fun InspectorPane(activeTab: InspectorTab, currentTrack: SongItem, queue: List<SongItem>, queueEntries: List<QueueEntry> = remember(queue) { queue.map { QueueEntry(song = it) } }, queueRevision: Long = 0L, currentEntryId: String? = null, position: State<Long>, lastRemovedItem: Pair<Int, QueueEntry>? = null, onSelectTab: (InspectorTab) -> Unit, onClose: () -> Unit, onPlayTrack: (SongItem) -> Unit, onPlayQueueEntry: (String,Long) -> Unit = { id,_ -> queueEntries.firstOrNull{it.queueId==id}?.let{onPlayTrack(it.song)} }, onReorder: (from: Int, to: Int) -> Unit = { _, _ -> }, onReorderEntry: (entryId: String, moveUp: Boolean, expectedRevision: Long) -> Unit = { _, _, _ -> }, onMoveEntryToPosition: (entryId: String, targetIndex: Int, expectedRevision: Long) -> Unit = { _, _, _ -> }, onRemove: (String) -> Unit = {}, onRemoveEntry: (String) -> Unit = { id -> onRemove(id) }, onUndoRemove: () -> Unit = {}, onOpenAlbum: (String) -> Unit = {}, onOpenArtist: (String) -> Unit = {}, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    // PLAN.md Task 3.4: the pane passes the position on to the lyrics, which read it; the pane itself never does.
    recompositionProbe("inspector")

    Column(
        modifier = modifier
            .fillMaxHeight()
            .riffGlassPanel()
            .border(RiffDesktop.hairline, RiffColors.white.copy(alpha = RiffOpacity.border))
            .padding(RiffDesktop.panelRadius)
    ) {
        // Inspector Header: Tabs + Close Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Tab Pill Selector (Queue vs Lyrics)
            Row(
                modifier = Modifier
                    .background(RiffColors.white.copy(alpha = RiffOpacity.card), RoundedCornerShape(RiffDesktop.rowInset))
                    .padding(RiffDesktop.microInset),
                verticalAlignment = Alignment.CenterVertically
            ) {
                InspectorTabButton(label = "Queue", isSelected = activeTab == InspectorTab.Queue, onClick = { onSelectTab(InspectorTab.Queue) })
                Spacer(Modifier.width(RiffDesktop.microInset))
                InspectorTabButton(label = "Lyrics", isSelected = activeTab == InspectorTab.Lyrics, onClick = { onSelectTab(InspectorTab.Lyrics) })
            }

            // Close Inspector Button
            RiffTooltip("Close inspector") { Box(
                modifier = Modifier
                    .size(RiffDesktop.screenHorizontalInset)
                    .clip(CircleShape)
                    .riffClickable(role = Role.Button, onClickLabel = "Close Inspector", onClick = onClose)
                    .semantics { contentDescription = "Close Inspector" },
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.size(RiffDesktop.rowInset)) {
                    val stroke = RiffDesktop.transportStroke.toPx()
                    val ink = RiffColors.muted
                    drawLine(ink, Offset(0f, 0f), Offset(size.width, size.height), strokeWidth = stroke)
                    drawLine(ink, Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = stroke)
                }
            } }
        }

        Spacer(Modifier.height(RiffDesktop.panelRadius))

        // Content Area
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeTab) {
                InspectorTab.Queue -> {
                    QueueView(currentTrack = currentTrack, queueEntries = queueEntries, queueRevision = queueRevision, currentEntryId = currentEntryId, lastRemovedItem = lastRemovedItem, onPlayQueueEntry = onPlayQueueEntry, onReorder = onReorder, onReorderEntry = onReorderEntry, onMoveEntryToPosition = onMoveEntryToPosition, onRemoveEntry = onRemoveEntry, onUndoRemove = onUndoRemove, onOpenAlbum = onOpenAlbum, onOpenArtist = onOpenArtist)
                }
                InspectorTab.Lyrics -> {
                    LyricsView(currentTrack = currentTrack, position = position, onSeek = onSeek)
                }
                InspectorTab.None -> {}
            }
        }
    }
}

@Composable
private fun InspectorTabButton(label: String, isSelected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(RiffDesktop.smallRadius)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (isSelected) RiffColors.white.copy(alpha = RiffOpacity.selected) else Color.Transparent)
            .riffClickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = RiffDesktop.compactInset, vertical = RiffDesktop.compactGap)
    ) {
        RiffText(label, style=RiffText.body, color=if (isSelected) RiffColors.white else RiffColors.muted)
    }
}

@Composable
private fun QueueView(currentTrack: SongItem, queueEntries: List<QueueEntry>, queueRevision: Long, currentEntryId: String?, lastRemovedItem: Pair<Int, QueueEntry>?, onPlayQueueEntry: (String,Long) -> Unit, onReorder: (from: Int, to: Int) -> Unit, onReorderEntry: (entryId: String, moveUp: Boolean, expectedRevision: Long) -> Unit, onMoveEntryToPosition: (entryId: String, targetIndex: Int, expectedRevision: Long) -> Unit, onRemoveEntry: (String) -> Unit, onUndoRemove: () -> Unit, onOpenAlbum: (String) -> Unit, onOpenArtist: (String) -> Unit) {
    val projection=remember(queueEntries,currentEntryId){queueInspectorProjection(queueEntries,currentEntryId)}
    var selectionAnchor by remember {mutableStateOf<String?>(null)}
    var clickControl by remember {mutableStateOf(false)};var clickShift by remember {mutableStateOf(false)}
    val dropHost=LocalDesktopHost.current
    var selectedQueueIds by remember { mutableStateOf(setOf<String>()) }
    var contextMenuEntry by remember { mutableStateOf<QueueEntry?>(null) }
    var draggingEntryId by remember { mutableStateOf<String?>(null) }
    var dragOffsetPx by remember { mutableStateOf(0f) }

    Column(modifier = Modifier.fillMaxSize().riffSongDropTarget {song->dropHost?.dispatch(DesktopCommand.AddTrackToQueue(song))}) {
        dropHost?.let{host->
            val shuffled by remember(host){host.state.map{it.isShuffle}.distinctUntilChanged()}.collectAsState(host.state.value.isShuffle)
            if(shuffled)DataAction("Reshuffle"){host.dispatch(DesktopCommand.ReshuffleQueue)}
        }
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
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(RiffDesktop.smallRadius)
        ) {
            // Now Playing Section
            item {
                RiffText("NOW PLAYING", style=RiffText.subtitle, color=RiffColors.muted)
                Spacer(Modifier.height(RiffDesktop.compactGap))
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

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset {
                            if (isCurrentlyDragged) IntOffset(0, dragOffsetPx.roundToInt())
                            else IntOffset.Zero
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
                                            val rowHeightPx = RiffDesktop.touchTarget.toPx()
                                            val deltaIndex = (dragOffsetPx / rowHeightPx).roundToInt()
                                            if (deltaIndex != 0) {
                                                val targetIndex = projection.rows[(displayIndex + deltaIndex).coerceIn(projection.rows.indices)].queueIndex
                                                if (targetIndex != index) {
                                                    onMoveEntryToPosition(entry.queueId, targetIndex, queueRevision)
                                                }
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
                        ActionMiniIcon("More Actions", onClick = { contextMenuEntry = entry })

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
            )+if(selectedQueueIds.size>1)listOf(MenuAction("remove-selected","Remove selected (${selectedQueueIds.size})",RiffIcons.Close){selectedQueueIds.forEach(onRemoveEntry);selectedQueueIds=emptySet()})else emptyList()) {contextMenuEntry=null}

        }
    }
}

@Composable private fun ActionMiniIcon(action:String,onClick:()->Unit) {
    val icon=when(action){"More Actions"->RiffIcons.More;"Remove from queue"->RiffIcons.Close;else->RiffIcons.Back}
    val angle=when{action.startsWith("Move Up")->90f;action.startsWith("Move Down")->-90f;else->0f}
    RiffIconButton(icon,action,shortcut=when{action.startsWith("Move Up")->"Alt+Up";action.startsWith("Move Down")->"Alt+Down";action=="More Actions"->"Shift+F10";action=="Remove from queue"->"Delete";else->null},
        modifier=Modifier.rotate(angle),onClick=onClick)
}

@Composable
internal fun LyricsView(currentTrack: SongItem, position: State<Long>, onSeek: (Long) -> Unit,frameSource:LyricsFrameSource=ComposeLyricsFrameSource) {
    // PLAN.md Task 3.2: only this composable reads the clock, so a tick recomposes it and not the shell.
    val positionMs by position
    val host=LocalDesktopHost.current
    val hostState=host?.state?.collectAsState()?.value
    LaunchedEffect(currentTrack.id,currentTrack.scope){host?.dispatch(DesktopCommand.LoadLyrics)}
    val lyricState=hostState?.lyricsState?.takeIf{hostState.lyricsTrackId==currentTrack.id&&hostState.lyricsTrackScope==currentTrack.scope}?:LyricsLoadState.Idle
    val loaded=lyricState as? LyricsLoadState.Loaded
    val playing=hostState?.let{it.isPlaying&&!it.isBuffering}==true
    val timed=loaded?.document?.timed?:currentTrack.lyrics.any{it.startMs>=0}
    val visible=LocalLyricsVisible.current
    val refreshRate=LocalUiRefreshRate.current
    var frameNanos by remember(currentTrack.scope,currentTrack.id){mutableLongStateOf(System.nanoTime())}
    LaunchedEffect(host,currentTrack.scope,currentTrack.id,playing,timed,visible,frameSource){
        if(playing&&timed&&visible)while(isActive)frameNanos=frameSource.nextFrameNanos()
    }
    val position:()->Long={
        LyricsPresentationClock.position(host?.clockAnchor?.value,hostState?.currentEntryId,playing,frameNanos,positionMs,currentTrack.durationMs)+loaded?.offsetMs.orZero()+if(playing)lyricDisplayLeadMs(refreshRate)else 0
    }
    val lyrics=remember(loaded,currentTrack.lyrics){loaded?.document?.let{if(it.timed)withInstrumentalGaps(it.lines)else it.lines}?:currentTrack.lyrics}
    val listState=rememberLazyListState()
    val coroutineScope=rememberCoroutineScope()
    val follow=remember(currentTrack.scope,currentTrack.id){LyricsFollowState()}
    val userScroll=remember(follow){object:NestedScrollConnection {
        override fun onPostScroll(consumed:Offset,available:Offset,source:NestedScrollSource):Offset {
            if(source==NestedScrollSource.UserInput&&consumed.y!=0f)follow.onUserScroll()
            return Offset.Zero
        }
    }}
    LaunchedEffect(currentTrack.scope,currentTrack.id){listState.scrollToItem(0)}
    val latestPosition by rememberUpdatedState(position)
    val activeIndices by remember(lyrics,timed){derivedStateOf{if(timed)activeLyricLines(lyrics,latestPosition())else emptyList()}}
    val scrollIndex by remember(lyrics,timed){derivedStateOf{if(timed)activeLyricLines(lyrics,latestPosition()).firstOrNull()?:startedLyricLine(lyrics,latestPosition())else -1}}
    val viewportHeight=listState.layoutInfo.viewportSize.height
    val reduced=LocalMotionPolicy.current.reduced
    LaunchedEffect(scrollIndex,follow.following,viewportHeight,reduced){if(follow.following&&scrollIndex in lyrics.indices&&viewportHeight>0){
        val inset=-(viewportHeight/3)
        if(reduced)listState.scrollToItem(scrollIndex,inset)else listState.animateScrollToItem(scrollIndex,inset)
    }}
    Column(Modifier.fillMaxSize()){
        when(val status=lyricState){
            LyricsLoadState.Loading->RiffText("Loading lyrics…", style=RiffText.body, color=RiffColors.muted)
            LyricsLoadState.NoLyrics->RiffText("No lyrics found. Put a matching .lrc, .ttml or .txt beside a local audio file.", style=RiffText.body, color=RiffColors.muted)
            is LyricsLoadState.Failed->RiffText(status.message, style=RiffText.body, color=RiffColors.muted, maxLines=3)
            is LyricsLoadState.Ambiguous->{
                RiffText("Choose the matching recording (${status.count})", style=RiffText.body, color=RiffColors.muted)
                Column(Modifier.heightIn(max=RiffDesktop.playerControlArea).riffVerticalScroll(rememberScrollState())){status.candidates.forEach{candidate->
                    DataAction("${candidate.title} · ${candidate.artist} · ${formatDuration(candidate.durationMs)}"){host?.dispatch(DesktopCommand.SelectLyricsCandidate(candidate.id))}
                }}
            }
            else->Unit
        }
        if(lyricState !in listOf(LyricsLoadState.Idle,LyricsLoadState.Loading))DataAction(if(loaded==null)"Retry lyrics"else "Refresh lyrics"){host?.dispatch(DesktopCommand.RetryLyrics)}
        if(loaded!=null){
            RiffText(loaded.document.source+if(loaded.cached)" · cached"else"", style=RiffText.subtitle, color=RiffColors.muted)
            if(loaded.findingFiner)RiffText("Checking lyrics sources…",style=RiffText.subtitle,color=RiffColors.muted)
            if(loaded.document.instrumental)RiffText("This recording has no sung lyrics", style=RiffText.body, color=RiffColors.muted)
            Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.compactGap)){
                DataAction("−0.1s"){host?.dispatch(DesktopCommand.SetLyricsPreferences((loaded.offsetMs-100).coerceAtLeast(-5000),loaded.romanized,loaded.romanMode))}
                RiffText("${loaded.offsetMs}ms", style=RiffText.subtitle, color=RiffColors.muted)
                DataAction("+0.1s"){host?.dispatch(DesktopCommand.SetLyricsPreferences((loaded.offsetMs+100).coerceAtMost(5000),loaded.romanized,loaded.romanMode))}
                if(lyrics.any{it.romanized!=null})DataAction("Romanized"){host?.dispatch(DesktopCommand.SetLyricsPreferences(loaded.offsetMs,!loaded.romanized,loaded.romanMode))}
            }
        }
        RiffLazyColumn(state=listState,onUserScroll=follow::onUserScroll,modifier=Modifier.weight(1f).fillMaxWidth().nestedScroll(userScroll),contentPadding=PaddingValues(vertical=RiffDesktop.screenHorizontalInset),verticalArrangement=Arrangement.spacedBy(RiffDesktop.cardInset)){
            itemsIndexed(lyrics,key={index,line->"$index-${line.startMs}"}){index,line->
                val active=index in activeIndices
                val motion=LocalMotionPolicy.current
                Column(Modifier.fillMaxWidth().semantics{selected=active}.riffClickable(enabled=line.startMs>=0){follow.onLineTap();onSeek((line.startMs-(loaded?.offsetMs?:0)).coerceAtLeast(0))}){
                    if(line.gap){if(active)Canvas(Modifier.height(RiffDesktop.desktopRowHeight).fillMaxWidth().semantics{contentDescription="Instrumental"}){val p=((position()-line.startMs).toFloat()/(line.endMs-line.startMs).coerceAtLeast(1)).coerceIn(0f,1f);repeat(3){dot->drawCircle(RiffColors.white.copy(alpha=RiffOpacity.frost+.75f*lyricGapDotFill(p,dot)),RiffDesktop.lyricsDotRadius.toPx(),Offset((6.5f+18*dot).dp.toPx(),RiffDesktop.largeArtworkRadius.toPx()))}}}
                    else {
                        val mode=loaded?.romanMode?:LyricsRomanMode.Original
                        if(mode!=LyricsRomanMode.Romanized||line.romanized==null){
                            if(loaded?.document?.timed==false)RiffText(line.text, style=RiffText.settingsRow, color=RiffColors.white)
                            else KaraokeLine(line,active,line.backing?.let{position() in it.startMs..it.endMs}==true,position,motion,"desktop-backing-$index")
                        }
                        if(mode!=LyricsRomanMode.Original&&line.romanized!=null){
                            RiffText(line.romanized, style=if(mode==LyricsRomanMode.Both) RiffText.body else RiffText.settingsRow, color=if(active)RiffColors.white else RiffColors.muted, maxLines=3)
                            if(line.romanizedAuto)RiffText("Auto", style=RiffText.subtitle, color=RiffColors.muted)
                        }
                    }
                }
            }
        }
        if(!follow.following)DataAction("Resume follow"){follow.onResume()}
    }
}
private fun Long?.orZero()=this?:0L
