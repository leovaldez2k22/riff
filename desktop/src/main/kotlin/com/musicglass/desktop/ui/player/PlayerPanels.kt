@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp



/**
 * R4.9: the queue panel's frame inside the full player - the header with the source and time left, its ... (DJ order and
 * the queue's actions) and x, then today's `QueueView` untouched so R3.15/R3.16 keep their behaviour.
 */
/** The end inset a panel's header keeps so its buttons never sit under the full player's corner button. */
internal val LocalPlayerCornerInset = staticCompositionLocalOf { RiffDesktop.zero }

private data class QueuePanelSlice(
    val remoteTargetPeerId: String?,
    val remoteQueue: com.musicglass.sync.QueueSnapshot?,
    val phoneQueueNotice: String?,
    val isShuffle: Boolean,
    val repeatMode: RepeatMode,
    val queueSourceName: String?,
    val queueEntries: List<QueueEntry>,
    val currentEntryId: String?,
    val currentTrack: SongItem,
    val queueRevision: Long,
    val lastRemovedQueueItem: Pair<Int, QueueEntry>?,
)

@Composable
internal fun PlayerQueuePanel(
    state: FullPlayerState, position: State<Long>, dispatch: HostCommandSink, onPanel: (PlayerPanel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val host = LocalDesktopHost.current ?: return
    val slice by host.collectSlice(state.remoteName) { snapshot ->
        val peerId = snapshot.remoteTargetPeerId?.takeIf { state.remoteName != null }
        QueuePanelSlice(
            remoteTargetPeerId = peerId,
            remoteQueue = peerId?.let { snapshot.wifiSync.queueForPhone(it) },
            phoneQueueNotice = snapshot.wifiSync.phoneQueueNotice,
            isShuffle = snapshot.isShuffle,
            repeatMode = snapshot.repeatMode,
            queueSourceName = snapshot.queueSourcePlaylistId?.let { id -> snapshot.libraryPlaylists.firstOrNull { it.id == id }?.name },
            queueEntries = snapshot.queueEntries,
            currentEntryId = snapshot.currentEntryId,
            currentTrack = snapshot.currentTrack,
            queueRevision = snapshot.queueRevision,
            lastRemovedQueueItem = snapshot.lastRemovedQueueItem,
        )
    }
    val remotePeerId = slice.remoteTargetPeerId
    val remoteQueue = slice.remoteQueue
    if (remotePeerId != null && remoteQueue != null) {
        RemotePhoneQueuePanel(
            peerId = remotePeerId,
            phoneName = state.remoteName ?: "Phone",
            queue = remoteQueue,
            notice = slice.phoneQueueNotice,
            dispatch = dispatch,
            onClose = { onPanel(PlayerPanel.Controls) },
            modifier = modifier,
        )
        return
    }
    // Owner, 21 November 2026 (queue markup): the phone's queue. Four glass buttons on top, "Continue playing" with
    // where it plays from, History on the right, and rows with a remove button and a drag handle.
    var history by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = RiffImmersive.panelHeader).padding(end = LocalPlayerCornerInset.current),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            QueuePill(RiffIcons.Shuffle, if (slice.isShuffle) "Shuffle on" else "Shuffle off", slice.isShuffle,
                Modifier.weight(1f)) { dispatch(DesktopCommand.ToggleShuffle) }
            QueuePill(if (slice.repeatMode == RepeatMode.One) RiffIcons.RepeatOne else RiffIcons.Repeat,
                when (slice.repeatMode) { RepeatMode.One -> "Repeat one"; RepeatMode.Off -> "Repeat off"; else -> "Repeat all" },
                slice.repeatMode != RepeatMode.Off, Modifier.weight(1f)) { dispatch(DesktopCommand.ToggleRepeat) }
            QueuePill(RiffIcons.Refresh, "Refresh suggestions", false, Modifier.weight(1f)) {
                dispatch(DesktopCommand.RefreshSuggestions)
            }
            QueuePill(RiffIcons.GraphicEq, "DJ order", false, Modifier.weight(1f)) { openPlayerDj(dispatch, onPanel) }
            RiffIconButton(RiffIcons.Close, "Back to the controls") { onPanel(PlayerPanel.Controls) }
        }
        Spacer(Modifier.height(RiffSpace.item))
        Row(Modifier.fillMaxWidth().padding(end = LocalPlayerCornerInset.current), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                RiffText("Continue playing", style = RiffText.headline.copy(fontSize = RiffImmersive.titleSize),
                    color = RiffColors.white, maxLines = 1)
                val source = slice.queueSourceName
                val left = queueTimeLeftText(slice.queueEntries, slice.currentEntryId, slice.currentTrack, position)
                RiffText(listOfNotNull(source?.let { "From $it" }, left).joinToString(" · ").ifBlank { "From your queue" },
                    style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1, modifier = Modifier.testTag("queue_time_left"))
            }
            if (slice.isShuffle) RiffButton("Reshuffle", { dispatch(DesktopCommand.ReshuffleQueue) }, emphasis = ButtonEmphasis.Quiet)
            RiffButton(if (history) "Hide history" else "History", { history = !history }, emphasis = ButtonEmphasis.Quiet)
        }
        Spacer(Modifier.height(RiffSpace.item))
        Box(Modifier.weight(1f)) {
            QueueView(currentTrack = slice.currentTrack, queueEntries = slice.queueEntries,
                queueRevision = slice.queueRevision, currentEntryId = slice.currentEntryId,
                lastRemovedItem = slice.lastRemovedQueueItem, position = position,
                onPlayQueueEntry = { id, rev -> dispatch(DesktopCommand.PlayQueueEntry(id, rev)) },
                onReorder = { from, to -> dispatch(DesktopCommand.ReorderQueue(from, to)) },
                onReorderEntry = { id, up, rev -> dispatch(DesktopCommand.ReorderQueueByEntryId(id, up, rev)) },
                onMoveEntryToPosition = { id, index, rev -> dispatch(DesktopCommand.MoveQueueEntryToPosition(id, index, rev)) },
                onRemoveEntry = { dispatch(DesktopCommand.RemoveQueueEntry(it)) },
                onUndoRemove = { dispatch(DesktopCommand.UndoQueueAction) },
                // Owner, 21 November 2026: the player closes first, so the page opens in front instead of behind it.
                onOpenAlbum = { dispatch(DesktopCommand.CloseFocusedPlayer); dispatch(DesktopCommand.OpenAlbumDetail(it)) },
                onOpenArtist = { dispatch(DesktopCommand.CloseFocusedPlayer); dispatch(DesktopCommand.OpenArtistDetail(it)) },
                showHistory = history, onShowHistory = { history = true })
        }
    }
}

/** PLAN.md Task 15.10: remote phone queue viewer and editor (Jump, PlayNext, Move, Remove) over Wi-Fi sync. */
@Composable
internal fun RemotePhoneQueuePanel(
    peerId: String,
    phoneName: String,
    queue: com.musicglass.sync.QueueSnapshot,
    notice: String?,
    dispatch: HostCommandSink,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reqCounter = remember(peerId) { java.util.concurrent.atomic.AtomicLong(1L) }
    fun sendEdit(build: (String) -> com.musicglass.sync.QueueEdit) {
        val reqId = "pc-${reqCounter.getAndIncrement()}"
        dispatch(DesktopCommand.WifiSync(com.musicglass.desktop.sync.WifiSyncAction.EditPhoneQueue(peerId, build(reqId))))
    }
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = RiffImmersive.panelHeader).padding(end = LocalPlayerCornerInset.current),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                RiffText("$phoneName's queue", style = RiffText.headline.copy(fontSize = RiffImmersive.titleSize), color = RiffColors.white, maxLines = 1)
                RiffText("${queue.entries.size} songs", style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
            }
            RiffIconButton(RiffIcons.Close, "Back to the controls", onClick = onClose)
        }
        if (!notice.isNullOrBlank()) {
            RiffText(notice, style = RiffText.subtitle, color = LocalAccent.current, maxLines = 2)
        }
        Spacer(Modifier.height(RiffSpace.item))
        RiffLazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
            items(queue.entries.size, key = { queue.entries[it].entryId }) { index ->
                val entry = queue.entries[index]
                val current = entry.entryId == queue.currentEntryId
                Row(
                    Modifier.fillMaxWidth()
                        .riffClickable(role = Role.Button, label = "Play ${entry.song.title}") {
                            sendEdit { com.musicglass.sync.QueueEdit.Jump(it, queue.revision, entry.entryId) }
                        }
                        .padding(horizontal = RiffSpace.item, vertical = RiffSpace.tight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight),
                ) {
                    Column(Modifier.weight(1f)) {
                        RiffText(entry.song.title, style = RiffText.rowTitle, color = if (current) LocalAccent.current else RiffColors.white, maxLines = 1)
                        if (entry.song.artist.isNotBlank()) {
                            RiffText(entry.song.artist, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
                        }
                    }
                    if (!current) {
                        RiffIconButton(RiffIcons.Queue, "Play next") {
                            sendEdit { com.musicglass.sync.QueueEdit.PlayNext(it, queue.revision, entry.entryId) }
                        }
                    }
                    if (index > 0) {
                        RiffIconButton(RiffIcons.ArrowUp, "Move up") {
                            val afterId = if (index >= 2) queue.entries[index - 2].entryId else null
                            sendEdit { com.musicglass.sync.QueueEdit.Move(it, queue.revision, entry.entryId, afterId) }
                        }
                    }
                    if (index < queue.entries.lastIndex) {
                        RiffIconButton(RiffIcons.ArrowDown, "Move down") {
                            sendEdit { com.musicglass.sync.QueueEdit.Move(it, queue.revision, entry.entryId, queue.entries[index + 1].entryId) }
                        }
                    }
                    if (queue.entries.size > 1) {
                        RiffIconButton(RiffIcons.Close, "Remove from queue") {
                            sendEdit { com.musicglass.sync.QueueEdit.Remove(it, queue.revision, entry.entryId) }
                        }
                    }
                }
            }
        }
    }
}

/** One of the queue's four glass buttons: an icon on a glass pill, pink while it is on. */
@Composable
private fun QueuePill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, modifier: Modifier,
    onClick: () -> Unit) {
    val shape = RoundedCornerShape(RiffQueuePanel.pillHeight / 2)
    // The weight belongs on the Row's own child, outside the tooltip, or the pill shrinks to its icon.
    Box(modifier) { RiffTooltip(label, null) {
        RiffGlassSurface(RiffGlassRole.Chrome, Modifier.fillMaxWidth().height(RiffQueuePanel.pillHeight).clip(shape)
            .riffClickable(focusShape = shape, role = Role.Button, label = label, hover = HoverKind.Row, onClick = onClick)
            .semantics { contentDescription = label }, shape) {
            RiffIcon(icon, tint = if (on) LocalAccent.current else RiffColors.white,
                modifier = Modifier.size(RiffQueuePanel.pillGlyph).align(Alignment.Center))
        }
    } }
}

/** R4.9: the DJ order panel in place of the queue; its x returns to the queue. */
@Composable
internal fun PlayerDjPanel(dispatch: HostCommandSink, onPanel: (PlayerPanel) -> Unit, modifier: Modifier = Modifier) {
    val host = LocalDesktopHost.current ?: return
    val djSlice by host.collectSlice { it.dj to it.djMode }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = RiffImmersive.panelHeader).padding(end = LocalPlayerCornerInset.current), verticalAlignment = Alignment.CenterVertically) {
            // Overnight wireframe, 22 November 2026: a back arrow to the queue beside the title, as on the phone's sheet.
            RiffIconButton(RiffIcons.ChevronLeft, "Queue") {
                dispatch(DesktopCommand.Dj(DjAction.Close))
                onPanel(PlayerPanel.Queue)
            }
            RiffText("DJ order", style = RiffText.headline.copy(fontSize = RiffImmersive.titleSize),
                color = RiffColors.white, modifier = Modifier.weight(1f))
            RiffIconButton(RiffIcons.Close, "Back to the queue") {
                dispatch(DesktopCommand.Dj(DjAction.Close))
                onPanel(PlayerPanel.Queue)
            }
        }
        Box(Modifier.weight(1f)) { DjOrderPanel(djSlice.first, djSlice.second, dispatch, embedded = true) }
    }
}

/** R4.9 (G13): the slim strip at the column's bottom while a panel is open. */
@Composable
internal fun PlayerSlimStrip(
    state: FullPlayerState, position: State<Long>, panel: PlayerPanel, onPanel: (PlayerPanel) -> Unit,
    onSeek: (Long) -> Unit, onTogglePlay: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = LocalMotionPolicy.current
    androidx.compose.animation.AnimatedVisibility(
        visible = panel != PlayerPanel.Controls,
        enter = androidx.compose.animation.fadeIn(GlassMotion.timed(GlassMotion.sheetMs, motion)) +
            androidx.compose.animation.slideInVertically(GlassMotion.timed(GlassMotion.sheetMs, motion)) { it / 2 },
        exit = androidx.compose.animation.fadeOut(GlassMotion.exit(GlassMotion.sheetMs, motion)),
        modifier = modifier,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Audit S1 (owner, 20 November): too narrow for the controls and a usable seek bar, the bar takes its own row.
        val stacked = maxWidth < RiffPlayerStrip.minWidth
        RiffGlassSurface(RiffGlassRole.Chrome, Modifier.fillMaxWidth()
            .height(if (stacked) RiffPlayerStrip.stackedHeight else RiffPlayerStrip.height),
            RoundedCornerShape(RiffPlayerStrip.height / 2)) {
            Column(Modifier.fillMaxSize().padding(horizontal = RiffDesktop.rowInset),
                verticalArrangement = Arrangement.Center) {
            if (stacked) SlimSeek(position, state.track.durationMs, onSeek, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (stacked) Arrangement.SpaceBetween else Arrangement.spacedBy(RiffPlayerStrip.gap)) {
                StripButton(RiffIcons.Previous, "Previous", onPrevious)
                Box(Modifier.size(RiffPlayerStrip.play).clip(CircleShape).background(RiffColors.white)
                    .riffClickable(focusShape=CircleShape,role = Role.Button, label = if (state.playing) "Pause" else "Play",
                        hover = HoverKind.None, onClick = onTogglePlay)
                    .semantics { contentDescription = if (state.playing) "Pause" else "Play" },
                    contentAlignment = Alignment.Center) {
                    RiffIcon(if (state.playing) RiffIcons.Pause else RiffIcons.Play, tint = RiffColors.ink,
                        modifier = Modifier.size(RiffPlayerStrip.glyph))
                }
                StripButton(RiffIcons.Next, "Next", onNext)
                if (!stacked) SlimSeek(position, state.track.durationMs, onSeek, Modifier.weight(1f))
                StripToggle(RiffIcons.Lyrics, "Lyrics", panel == PlayerPanel.Lyrics) { onPanel(PlayerPanel.Lyrics) }
                StripToggle(RiffIcons.Queue, "Queue", panel == PlayerPanel.Queue) { onPanel(PlayerPanel.Queue) }
                StripButton(RiffIcons.Close, "Back to the controls") { onPanel(PlayerPanel.Controls) }
            }
            }
        }
        }
    }
}

@Composable
private fun StripButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(RiffPlayerStrip.icon).riffClickable(role = Role.Button, label = label, hover = HoverKind.Icon, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffPlayerStrip.glyph))
    }
}

@Composable
private fun StripToggle(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean,
    onClick: () -> Unit) {
    val motion = LocalMotionPolicy.current
    val tint by androidx.compose.animation.animateColorAsState(if (on) LocalAccent.current else RiffColors.white,
        GlassMotion.timed(GlassMotion.selectionMs, motion), label = "strip $label")
    Box(Modifier.size(RiffPlayerStrip.icon).riffClickable(role = Role.Button, label = label, hover = HoverKind.Icon, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = tint, modifier = Modifier.size(RiffPlayerStrip.glyph))
    }
}

/** The strip's 3 dp seek bar, with no times: tap or drag anywhere along it. */
@Composable
private fun SlimSeek(position: State<Long>, durationMs: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    // The clock is read while drawing only, so the strip does not recompose ten times a second.
    val fraction = { (position.value.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f) }
    var dragging by remember { mutableStateOf(false) }
    var dragged by remember { mutableFloatStateOf(0f) }
    // Audit F8: the target is as tall as the buttons beside it; the 3 dp bar is drawn on its centre line.
    Box(modifier.height(RiffPlayerStrip.icon).semantics { contentDescription = "Seek" }
        .pointerInput(durationMs) {
            detectTapGestures { offset ->
                onSeek((offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f).times(durationMs).toLong())
            }
        }
        .pointerInput(durationMs) {
            detectHorizontalDragGestures(
                onDragStart = { offset -> dragging = true; dragged = (offset.x / size.width).coerceIn(0f, 1f) },
                onDragEnd = { dragging = false; onSeek((dragged * durationMs).toLong()) },
                onDragCancel = { dragging = false },
                onHorizontalDrag = { change, _ -> dragged = (change.position.x / size.width).coerceIn(0f, 1f) },
            )
        }) {
        Canvas(Modifier.fillMaxWidth().height(RiffPlayerStrip.seekHeight).align(Alignment.Center)) {
            val corner = CornerRadius(size.height / 2)
            drawRoundRect(RiffColors.white.copy(alpha = RiffOpacity.selected), cornerRadius = corner)
            val shown = if (dragging) dragged else fraction()
            drawRoundRect(if (dragging) accent else RiffColors.white,
                size = Size(size.width * shown, size.height), cornerRadius = corner)
        }
    }
}

/** Opens DJ order inside the full player: loads it and shows its panel in place of the queue. */
internal fun openPlayerDj(dispatch: HostCommandSink, onPanel: (PlayerPanel) -> Unit) {
    dispatch(DesktopCommand.Dj(DjAction.Open))
    onPanel(PlayerPanel.DjOrder)
}
