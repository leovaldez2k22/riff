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

/**
 * Inspector pane providing Queue management (pointer dragging, revision safety,
 * Alt+Up/Down, multiselect, context menus, Undo) and real-time synchronized karaoke Lyrics.
 */
@Composable
internal fun InspectorPane(activeTab: InspectorTab, currentTrack: SongItem, queue: List<SongItem>, queueEntries: List<QueueEntry> = remember(queue) { queue.map { QueueEntry(song = it) } }, queueRevision: Long = 0L, currentEntryId: String? = null, position: State<Long>, lastRemovedItem: Pair<Int, QueueEntry>? = null, onSelectTab: (InspectorTab) -> Unit, onClose: () -> Unit, onPlayTrack: (SongItem) -> Unit, onPlayQueueEntry: (String,Long) -> Unit = { id,_ -> queueEntries.firstOrNull{it.queueId==id}?.let{onPlayTrack(it.song)} }, onReorder: (from: Int, to: Int) -> Unit = { _, _ -> }, onReorderEntry: (entryId: String, moveUp: Boolean, expectedRevision: Long) -> Unit = { _, _, _ -> }, onMoveEntryToPosition: (entryId: String, targetIndex: Int, expectedRevision: Long) -> Unit = { _, _, _ -> }, onRemove: (String) -> Unit = {}, onRemoveEntry: (String) -> Unit = { id -> onRemove(id) }, onUndoRemove: () -> Unit = {}, onOpenAlbum: (String) -> Unit = {}, onOpenArtist: (String) -> Unit = {}, onSeek: (Long) -> Unit, backgroundTrack: SongItem? = null, backgroundLookup: BackgroundQuery? = null, modifier: Modifier = Modifier) {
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
            InspectorTabs(activeTab,onSelectTab,Modifier.weight(1f))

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
                    QueueView(currentTrack = currentTrack, queueEntries = queueEntries, queueRevision = queueRevision, currentEntryId = currentEntryId, lastRemovedItem = lastRemovedItem, position = position, onPlayQueueEntry = onPlayQueueEntry, onReorder = onReorder, onReorderEntry = onReorderEntry, onMoveEntryToPosition = onMoveEntryToPosition, onRemoveEntry = onRemoveEntry, onUndoRemove = onUndoRemove, onOpenAlbum = onOpenAlbum, onOpenArtist = onOpenArtist)
                }
                InspectorTab.Lyrics -> {
                    LyricsView(currentTrack = currentTrack, position = position, onSeek = onSeek)
                }
                InspectorTab.Background -> SongBackgroundPanel(backgroundTrack ?: currentTrack, lookup=backgroundLookup)
                InspectorTab.None -> {}
            }
        }
    }
}

/** The tab scrollbar's idle animation must not invalidate the inspector/lyrics region. */
@Composable private fun InspectorTabs(activeTab:InspectorTab,onSelectTab:(InspectorTab)->Unit,modifier:Modifier) {
    val scroll=rememberScrollState()
    LaunchedEffect(activeTab,scroll.maxValue) { scroll.scrollTo(if(activeTab==InspectorTab.Background)scroll.maxValue else 0) }
    Row(modifier=modifier.riffHorizontalScroll(scroll)
        .background(RiffColors.white.copy(alpha=RiffOpacity.card),RoundedCornerShape(RiffDesktop.rowInset))
        .padding(RiffDesktop.microInset),verticalAlignment=Alignment.CenterVertically) {
        InspectorTabButton("Queue",activeTab==InspectorTab.Queue) {onSelectTab(InspectorTab.Queue)}
        Spacer(Modifier.width(RiffDesktop.microInset))
        InspectorTabButton("Lyrics",activeTab==InspectorTab.Lyrics) {onSelectTab(InspectorTab.Lyrics)}
        InspectorTabButton("Background",activeTab==InspectorTab.Background) {onSelectTab(InspectorTab.Background)}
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

/** The queue's time left, read a minute at a time so a clock tick does not recompose the pane. */
