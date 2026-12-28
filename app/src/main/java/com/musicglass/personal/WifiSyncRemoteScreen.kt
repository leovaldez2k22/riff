package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.QueueEdit
import com.musicglass.sync.QueueEditResult
import com.musicglass.sync.QueueEntry as SyncQueueEntry
import com.musicglass.sync.QueueSnapshot
import com.musicglass.sync.RemoteCommand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** One optimistic edit sent to the laptop, kept until its result or matching queue snapshot arrives. */
internal data class PendingRemoteEdit(val edit: QueueEdit, val confirmedRevision: Long? = null)

/** Applies [edit] optimistically to [snapshot] so the touch remote responds at once without waiting for the round trip. */
internal fun applyRemoteQueueEdit(snapshot: QueueSnapshot, edit: QueueEdit): QueueSnapshot {
    val entries = snapshot.entries
    return when (edit) {
        is QueueEdit.Remove -> {
            val remaining = entries.filterNot { it.entryId == edit.entryId }
            val current = snapshot.currentEntryId?.takeIf { id -> remaining.any { it.entryId == id } }
            snapshot.copy(entries = remaining, currentEntryId = current)
        }
        is QueueEdit.Move -> {
            val from = entries.indexOfFirst { it.entryId == edit.entryId }
            if (from < 0) return snapshot
            val mutable = entries.toMutableList()
            val moved = mutable.removeAt(from)
            val insertAt = if (edit.afterEntryId == null) 0 else {
                val after = mutable.indexOfFirst { it.entryId == edit.afterEntryId }
                if (after < 0) return snapshot
                after + 1
            }
            mutable.add(insertAt, moved)
            snapshot.copy(entries = mutable)
        }
        is QueueEdit.Jump -> {
            if (entries.any { it.entryId == edit.entryId }) snapshot.copy(currentEntryId = edit.entryId) else snapshot
        }
        is QueueEdit.PlayNext -> {
            if (edit.entryId == snapshot.currentEntryId) return snapshot
            val from = entries.indexOfFirst { it.entryId == edit.entryId }
            if (from < 0) return snapshot
            val mutable = entries.toMutableList()
            val moved = mutable.removeAt(from)
            val currentIdx = snapshot.currentEntryId?.let { id -> mutable.indexOfFirst { it.entryId == id } } ?: -1
            mutable.add(if (currentIdx >= 0) currentIdx + 1 else 0, moved)
            snapshot.copy(entries = mutable)
        }
    }
}

/**
 * Touch remote queue state on the phone (plan item 34): tracks the laptop's latest authoritative snapshot,
 * optimistic edits awaiting an answer or matching revision, whether the laptop answered `queue_unavailable`,
 * and whether the laptop has accepted a watch once (which gates the entry point).
 */
internal class RemoteQueueState {
    var snapshot by mutableStateOf<QueueSnapshot?>(null); private set
    var pendingEdits by mutableStateOf<List<PendingRemoteEdit>>(emptyList()); private set
    var unavailable by mutableStateOf(false); private set
    var acceptedOnce by mutableStateOf(false); private set

    val displayed: QueueSnapshot?
        get() = snapshot?.let { base -> pendingEdits.fold(base) { acc, item -> applyRemoteQueueEdit(acc, item.edit) } }

    fun onSnapshot(incoming: QueueSnapshot) {
        snapshot = incoming
        unavailable = false
        acceptedOnce = true
        pendingEdits = pendingEdits.filterNot { it.confirmedRevision != null && incoming.revision >= it.confirmedRevision }
    }

    fun onUnavailable() {
        unavailable = true
        pendingEdits = emptyList()
    }

    fun addPending(edit: QueueEdit) {
        pendingEdits = pendingEdits + PendingRemoteEdit(edit)
    }

    fun onEditResult(result: QueueEditResult): QueueEditResult.Status? {
        val index = pendingEdits.indexOfFirst { it.edit.requestId == result.requestId }
        if (result.status == QueueEditResult.Status.OFF) unavailable = true
        if (index < 0) return if (result.status == QueueEditResult.Status.OK) null else result.status
        val currentRev = snapshot?.revision ?: -1L
        pendingEdits = when (result.status) {
            QueueEditResult.Status.OK ->
                if (result.revision >= 0 && currentRev >= result.revision) pendingEdits.filterIndexed { i, _ -> i != index }
                else pendingEdits.mapIndexed { i, p -> if (i == index) p.copy(confirmedRevision = result.revision) else p }
            QueueEditResult.Status.GONE, QueueEditResult.Status.REFUSED, QueueEditResult.Status.OFF ->
                pendingEdits.filterIndexed { i, _ -> i != index }
        }
        return result.status
    }

    fun reset() {
        snapshot = null
        pendingEdits = emptyList()
        unavailable = false
        acceptedOnce = false
    }
}

private class RemoteQueueCoordinates { var value: LayoutCoordinates? = null }

/**
 * Compact now-playing card for a linked laptop on the Wi-Fi sync screen. Offers transport controls and,
 * once the laptop has accepted a queue watch (plan step 4), opens [WifiSyncRemoteScreen].
 */
@Composable internal fun LaptopNowPlayingCard(laptop: PairedLaptop, nowPlaying: NowPlaying?, remoteSupported: Boolean,
    onRemote: (RemoteCommand) -> Unit, onOpenRemote: () -> Unit) {
    val canOpen = wifiSyncShown && remoteSupported
    BentoTile(
        modifier = Modifier.fillMaxWidth().padding(top = RiffSpace.tight),
        lit = nowPlaying?.playing == true,
        tag = "wifi_sync_now_playing_card_${laptop.id}",
        onClick = if (canOpen) { { uiHaptic(); onOpenRemote() } } else null,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (nowPlaying != null) {
                CatalogArtwork(nowPlaying.artworkUrl.ifBlank { null }, "yt:${nowPlaying.songId}",
                    Modifier.size(RiffTouchRemote.previewArtwork).clip(RoundedCornerShape(RiffTouchRemote.previewCorner)))
                Column(Modifier.weight(1f).padding(horizontal = RiffSpace.rowPad)) {
                    Text(nowPlaying.title, color = White, fontSize = RiffTouchRemote.previewTitle, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(playerArtistLabel(nowPlaying.artist), color = Muted, fontSize = RiffTouchRemote.previewArtist, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                Text(string(R.string.wifi_sync_remote_nothing_playing, laptop.name), color = Muted, fontSize = RiffType.detail,
                    modifier = Modifier.weight(1f))
            }
            if (nowPlaying != null) {
                IconButton(onClick = hapticClick { onRemote(RemoteCommand.Previous) }, modifier = Modifier.size(RiffTouchRemote.previewButton)) {
                    Icon(Icons.Rounded.SkipPrevious, string(R.string.widget_previous), tint = White)
                }
                IconButton(onClick = hapticClick { onRemote(if (nowPlaying.playing) RemoteCommand.Pause else RemoteCommand.Play) },
                    modifier = Modifier.size(RiffTouchRemote.previewButton)) {
                    Icon(if (nowPlaying.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        string(if (nowPlaying.playing) R.string.pause else R.string.play), tint = White)
                }
                IconButton(onClick = hapticClick { onRemote(RemoteCommand.Next) }, modifier = Modifier.size(RiffTouchRemote.previewButton)) {
                    Icon(Icons.Rounded.SkipNext, string(R.string.widget_next), tint = White)
                }
            }
        }
        if (canOpen) {
            TextButton(onClick = { uiHaptic(); onOpenRemote() },
                modifier = Modifier.testTag("wifi_sync_open_remote_${laptop.id}")) {
                Text(string(R.string.wifi_sync_remote_open), color = Pink)
            }
        }
    }
}

/**
 * Touch remote screen (plan item 34, `docs/touch-remote-plan-2026-11-23.md`):
 * watches the linked laptop's queue while open, shows now playing + transport + seek at the top,
 * local YouTube Music search sending via [RemoteCommand.AddToQueue], and the laptop's queue below
 * (drag to reorder, swipe to remove, tap to jump, Play next in row menu).
 */
@Composable internal fun WifiSyncRemoteScreen(model: ShellModel, bottom: Dp, provider: YouTubeMusicProvider, onNotice: (String) -> Unit) {
    if (!wifiSyncShown) return
    val link = wifiSyncLink
    val laptop = link?.connected
    DisposableEffect(link, laptop?.id) {
        if (link != null && laptop != null) link.watchQueue(true)
        onDispose { link?.watchQueue(false) }
    }
    if (link == null || laptop == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.tight)
            .testTag("wifi_remote_screen")) {
            BackHeading(string(R.string.wifi_sync), model::back)
            Text(string(R.string.wifi_sync_remote_not_linked), color = Muted, fontSize = RiffType.body,
                modifier = Modifier.padding(top = RiffSpace.section).testTag("wifi_remote_not_linked"))
        }
        return
    }
    WifiSyncRemoteContent(
        laptopName = laptop.name,
        nowPlaying = link.handler.laptopPlaying,
        remoteQueue = link.remoteQueue,
        bottom = bottom,
        onBack = model::back,
        onRemote = link::remote,
        onMove = { entryId, afterEntryId -> link.moveQueueEntry(entryId, afterEntryId) },
        onRemove = { entryId -> link.removeQueueEntry(entryId) },
        onJump = { entryId -> link.jumpToQueueEntry(entryId) },
        onPlayNext = { entryId -> link.playNextQueueEntry(entryId) },
        onAddTracks = { tracks -> link.addToQueue(tracks) },
        searchTracks = provider::search,
        onNotice = onNotice,
    )
}

@Composable internal fun WifiSyncRemoteContent(
    laptopName: String,
    nowPlaying: NowPlaying?,
    remoteQueue: RemoteQueueState,
    bottom: Dp,
    onBack: () -> Unit,
    onRemote: (RemoteCommand) -> Unit,
    onMove: (entryId: String, afterEntryId: String?) -> Unit,
    onRemove: (entryId: String) -> Unit,
    onJump: (entryId: String) -> Unit,
    onPlayNext: (entryId: String) -> Unit,
    onAddTracks: (List<ProviderTrack>) -> Unit,
    searchTracks: suspend (String) -> Result<List<ProviderTrack>>,
    onNotice: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val motion = LocalMotionPolicy.current
    val listState = rememberLazyListState()
    val listCoordinates = remember { RemoteQueueCoordinates() }

    // Live position interpolation for the laptop's seek bar.
    var clockNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(nowPlaying?.songId, nowPlaying?.playing, nowPlaying?.sentAt) {
        clockNow = System.currentTimeMillis()
        while (nowPlaying?.playing == true) {
            delay(1_000)
            clockNow = System.currentTimeMillis()
        }
    }
    var seeking by remember(nowPlaying?.songId) { mutableStateOf(false) }
    var seekPos by remember(nowPlaying?.songId) { mutableFloatStateOf(0f) }
    val durationMs = nowPlaying?.durationMs?.coerceAtLeast(0L) ?: 0L
    val livePosMs = nowPlaying?.positionAt(clockNow) ?: 0L

    // Step 3: local phone YouTube Music search sending results with RemoteCommand.AddToQueue.
    var query by remember { mutableStateOf("") }
    var searchBusy by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<ProviderTrack>?>(null) }
    var searchError by remember { mutableStateOf<String?>(null) }
    fun runSearch() {
        val q = query.trim()
        if (q.isEmpty() || searchBusy) return
        searchBusy = true; searchError = null
        scope.launch {
            val res = try { searchTracks(q) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
            searchBusy = false
            res.onSuccess { searchResults = it.filter { t -> !t.isLive }.take(12) }
                .onFailure { searchError = string(R.string.wifi_sync_remote_search_failed) }
        }
    }

    // Queue drag state, matching InlineQueue + QueueDragPolicy.
    val displayed by remember(remoteQueue) { derivedStateOf { remoteQueue.displayed } }
    val entries = displayed?.entries.orEmpty()
    val currentEntryId = displayed?.currentEntryId
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOrder by remember { mutableStateOf<List<SyncQueueEntry>?>(null) }
    var fingerY by remember { mutableFloatStateOf(0f) }
    var grabY by remember { mutableFloatStateOf(0f) }
    var autoScroll by remember { mutableStateOf<Job?>(null) }
    val visible = dragOrder ?: entries
    val latestVisible by rememberUpdatedState(visible)
    val latestEntries by rememberUpdatedState(entries)
    DisposableEffect(Unit) { onDispose { autoScroll?.cancel() } }

    fun reorder() {
        val order = dragOrder ?: return
        val target = listState.layoutInfo.visibleItemsInfo
            .filter { it.key is String && (it.key as String).startsWith("q:") }
            .minByOrNull { kotlin.math.abs(fingerY - (it.offset + it.size / 2f)) } ?: return
        val from = order.indexOfFirst { it.entryId == draggingId }
        val targetEntryId = (target.key as String).removePrefix("q:")
        val nearest = order.indexOfFirst { it.entryId == targetEntryId }
        if (from < 0 || nearest < 0) return
        val to = queueDragTarget(nearest, from, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        if (to in order.indices && to != from) {
            val anchor = listState.firstVisibleItemIndex; val offset = listState.firstVisibleItemScrollOffset
            dragOrder = order.toMutableList().apply { add(to, removeAt(from)) }
            listState.requestScrollToItem(anchor, offset); uiHaptic(HapticCue.DragStep)
        }
    }

    fun finishDrag() {
        autoScroll?.cancel(); autoScroll = null
        val id = draggingId; val order = dragOrder
        if (id != null && order != null) {
            val at = order.indexOfFirst { it.entryId == id }
            val originalAt = latestEntries.indexOfFirst { it.entryId == id }
            if (at >= 0 && at != originalAt) {
                val afterId = if (at == 0) null else order[at - 1].entryId
                onMove(id, afterId)
            }
        }
        dragOrder = null; draggingId = null; uiHaptic(HapticCue.DragEnd)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = RiffSpace.screenEdge).testTag("wifi_remote_screen")) {
        BackHeading(string(R.string.wifi_sync_remote_title, laptopName), onBack)
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f).testTag("wifi_remote_list")
                .onGloballyPositioned { listCoordinates.value = it },
            state = listState,
            userScrollEnabled = dragOrder == null,
            contentPadding = PaddingValues(top = RiffSpace.tight, bottom = bottom + RiffSpace.section),
            verticalArrangement = Arrangement.spacedBy(RiffSpace.tight),
        ) {
            // Top: Now playing + seek + transport controls (existing remote commands).
            item(key = "now_playing") {
                BentoTile(Modifier.fillMaxWidth(), lit = nowPlaying?.playing == true, tag = "wifi_remote_now_playing") {
                    if (nowPlaying == null) {
                        Text(string(R.string.wifi_sync_remote_nothing_playing, laptopName), color = Muted, fontSize = RiffType.body)
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            CatalogArtwork(nowPlaying.artworkUrl.ifBlank { null }, "yt:${nowPlaying.songId}",
                                Modifier.size(RiffTouchRemote.nowPlayingArtwork).clip(RoundedCornerShape(RiffTouchRemote.nowPlayingCorner)))
                            Column(Modifier.weight(1f).padding(start = RiffSpace.rowGap)) {
                                Text(nowPlaying.title, color = White, fontSize = RiffTouchRemote.nowPlayingTitle, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(playerArtistLabel(nowPlaying.artist), color = Muted, fontSize = RiffTouchRemote.trackTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (durationMs > 0L) {
                            val shownPos = if (seeking) seekPos.toLong() else livePosMs
                            ThinSlider(
                                value = shownPos.toFloat(),
                                onValueChange = { seeking = true; seekPos = it },
                                valueRange = 0f..durationMs.toFloat(),
                                onValueChangeFinished = {
                                    seeking = false
                                    onRemote(RemoteCommand.Seek(seekPos.toLong().coerceIn(0L, durationMs)))
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = RiffSpace.chipGap).testTag("wifi_remote_seek"),
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(playerClock(shownPos), color = Muted, fontSize = RiffTouchRemote.trackDetail)
                                Text(playerClock(durationMs), color = Muted, fontSize = RiffTouchRemote.trackDetail)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = RiffSpace.tight), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = hapticClick { onRemote(RemoteCommand.Previous) }, modifier = Modifier.testTag("wifi_remote_prev")) {
                            Icon(Icons.Rounded.SkipPrevious, string(R.string.widget_previous), tint = White, modifier = Modifier.size(RiffTouchRemote.skipIcon))
                        }
                        IconButton(
                            onClick = hapticClick { onRemote(if (nowPlaying?.playing == true) RemoteCommand.Pause else RemoteCommand.Play) },
                            modifier = Modifier.testTag("wifi_remote_play_pause"),
                        ) {
                            Icon(if (nowPlaying?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                string(if (nowPlaying?.playing == true) R.string.pause else R.string.play), tint = Pink, modifier = Modifier.size(RiffTouchRemote.playIcon))
                        }
                        IconButton(onClick = hapticClick { onRemote(RemoteCommand.Next) }, modifier = Modifier.testTag("wifi_remote_next")) {
                            Icon(Icons.Rounded.SkipNext, string(R.string.widget_next), tint = White, modifier = Modifier.size(RiffTouchRemote.skipIcon))
                        }
                    }
                    // Owner (#11): allow adjusting PC volume directly from the Wi-Fi sync remote screen.
                    val remoteVol = nowPlaying?.volume?.takeIf { it >= 0f }
                    if (remoteVol != null) {
                        var slidingVol by remember { mutableStateOf(false) }
                        var draftVol by remember { mutableFloatStateOf(remoteVol) }
                        LaunchedEffect(remoteVol) { if (!slidingVol) draftVol = remoteVol }
                        Row(
                            Modifier.fillMaxWidth().padding(top = RiffSpace.tight),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeDown, null, tint = Muted, modifier = Modifier.size(RiffTouchRemote.volumeIcon))
                            ThinSlider(
                                value = if (slidingVol) draftVol else remoteVol,
                                onValueChange = { next ->
                                    val clamped = next.coerceIn(0f, 1f)
                                    slidingVol = true
                                    draftVol = clamped
                                    onRemote(RemoteCommand.SetVolume(clamped))
                                },
                                valueRange = 0f..1f,
                                onValueChangeFinished = {
                                    slidingVol = false
                                    onRemote(RemoteCommand.SetVolume(draftVol.coerceIn(0f, 1f)))
                                },
                                modifier = Modifier.weight(1f).padding(horizontal = RiffSpace.tight).testTag("wifi_remote_volume"),
                            )
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = Muted, modifier = Modifier.size(RiffTouchRemote.volumeIcon))
                        }
                    }
                }
            }

            // Step 4: Off state — now playing + transport only, with one line saying the queue is not shared.
            if (remoteQueue.unavailable) {
                item(key = "queue_unavailable") {
                    Text(string(R.string.wifi_sync_remote_queue_unavailable, laptopName), color = Muted, fontSize = RiffType.body,
                        modifier = Modifier.padding(vertical = RiffSpace.item).testTag("wifi_remote_queue_unavailable"))
                }
            } else {
                // Step 3: Local YouTube Music search sending results with RemoteCommand.AddToQueue.
                item(key = "search_box") {
                    BentoTile(Modifier.fillMaxWidth(), tag = "wifi_remote_search") {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it.take(120); if (it.isBlank()) { searchResults = null; searchError = null } },
                                singleLine = true,
                                placeholder = { Text(string(R.string.wifi_sync_remote_search_hint, laptopName), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                                modifier = Modifier.weight(1f).testTag("wifi_remote_search_input"),
                            )
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = ""; searchResults = null; searchError = null }, modifier = Modifier.testTag("wifi_remote_search_clear")) {
                                    Icon(Icons.Rounded.Close, string(R.string.clear_search), tint = Muted)
                                }
                            }
                            IconButton(enabled = !searchBusy && query.isNotBlank(), onClick = { uiHaptic(); runSearch() },
                                modifier = Modifier.testTag("wifi_remote_search_go")) {
                                Icon(Icons.Rounded.Search, string(R.string.wifi_sync_remote_search_button), tint = Pink)
                            }
                        }
                        searchError?.let { err -> Text(err, color = Pink, fontSize = RiffType.detail, modifier = Modifier.padding(top = RiffSpace.chipGap)) }
                        val results = searchResults
                        if (results != null) {
                            if (results.isEmpty()) {
                                Text(string(R.string.wifi_sync_remote_search_empty), color = Muted, fontSize = RiffType.detail, modifier = Modifier.padding(top = RiffSpace.chipGap))
                            } else {
                                Column(Modifier.fillMaxWidth().padding(top = RiffSpace.chipGap), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                                    results.forEach { track ->
                                        Row(Modifier.fillMaxWidth().heightIn(min = RiffTouchRemote.searchRow).testTag("wifi_remote_search_result_${track.videoId}"),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            CatalogArtwork(track.artworkUrl, "yt:${track.videoId}", Modifier.size(RiffTouchRemote.searchArtwork).clip(RoundedCornerShape(RiffTouchRemote.trackArtworkCorner)))
                                            Column(Modifier.weight(1f).padding(horizontal = RiffSpace.rowPad)) {
                                                Text(track.title, color = White, fontSize = RiffTouchRemote.trackTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(playerArtistLabel(track.artist), color = Muted, fontSize = RiffTouchRemote.trackDetail, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            IconButton(
                                                onClick = {
                                                    uiHaptic(HapticCue.Confirm)
                                                    onAddTracks(listOf(track))
                                                    onNotice(string(R.string.wifi_sync_remote_added_song, track.title, laptopName))
                                                },
                                                modifier = Modifier.size(RiffTouchRemote.rowAction).testTag("wifi_remote_search_add_${track.videoId}"),
                                            ) {
                                                Icon(Icons.Rounded.Add, string(R.string.wifi_sync_queue_on, laptopName), tint = Pink)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Step 2: Laptop's queue below, built from InlineQueue's row parts.
                item(key = "queue_header") {
                    Text(string(R.string.wifi_sync_remote_queue_title, laptopName), color = White, fontWeight = FontWeight.SemiBold, fontSize = RiffTouchRemote.queueHeading,
                        modifier = Modifier.padding(top = RiffSpace.tight).testTag("wifi_remote_queue_header"))
                }
                if (visible.isEmpty()) {
                    item(key = "queue_empty") {
                        Text(string(R.string.wifi_sync_remote_queue_empty, laptopName), color = Muted, fontSize = RiffType.body,
                            modifier = Modifier.padding(vertical = RiffSpace.item).testTag("wifi_remote_queue_empty"))
                    }
                } else {
                    itemsIndexed(visible, key = { _, entry -> "q:${entry.entryId}" }) { index, entry ->
                        val isCurrent = entry.entryId == currentEntryId
                        val dragged = draggingId == entry.entryId
                        val handleCoordinates = remember(entry.entryId) { RemoteQueueCoordinates() }
                        var swipe by remember(entry.entryId) { mutableFloatStateOf(0f) }
                        var menuOpen by remember(entry.entryId) { mutableStateOf(false) }
                        fun fingerInList(point: Offset): Float? {
                            val list = listCoordinates.value; val handle = handleCoordinates.value
                            return if (list?.isAttached == true && handle?.isAttached == true) list.localPositionOf(handle, point).y else null
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = RiffSpace.compactRow)
                                .zIndex(if (dragged) 1f else 0f)
                                .then(if (motion.reduced || dragged) Modifier else Modifier.animateItem())
                                .graphicsLayer {
                                    val info = if (dragged) listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "q:${entry.entryId}" } else null
                                    val view = listState.layoutInfo
                                    translationY = if (info != null) queueDraggedTop(fingerY - grabY, view.viewportStartOffset, view.viewportEndOffset, info.size) - info.offset else 0f
                                    scaleX = if (dragged) 1.015f else 1f; scaleY = scaleX
                                }
                                .background(
                                    when {
                                        dragged -> White.copy(alpha = .12f)
                                        isCurrent -> Pink.copy(alpha = .14f)
                                        else -> Color.Transparent
                                    },
                                    RoundedCornerShape(RiffTouchRemote.previewCorner),
                                )
                                .pointerInput(entry.entryId) {
                                    detectHorizontalDragGestures(
                                        onHorizontalDrag = { change, x ->
                                            val before = swipe; swipe += x
                                            if (before >= -RiffTouchRemote.swipeThreshold.toPx() && swipe < -RiffTouchRemote.swipeThreshold.toPx()) uiHaptic(HapticCue.Threshold)
                                            change.consume()
                                        },
                                        onDragCancel = { swipe = 0f },
                                        onDragEnd = {
                                            if (swipe < -RiffTouchRemote.swipeThreshold.toPx()) { onRemove(entry.entryId); uiHaptic(HapticCue.Confirm) }
                                            swipe = 0f
                                        },
                                    )
                                }
                                .clickable { uiHaptic(); onJump(entry.entryId) }
                                .semantics {
                                    customActions = buildList {
                                        if (index > 0) add(CustomAccessibilityAction(string(R.string.move_up)) {
                                            val after = if (index - 1 == 0) null else visible[index - 2].entryId
                                            onMove(entry.entryId, after); uiHaptic(HapticCue.Selection); true
                                        })
                                        if (index < visible.lastIndex) add(CustomAccessibilityAction(string(R.string.move_down)) {
                                            onMove(entry.entryId, visible[index + 1].entryId); uiHaptic(HapticCue.Selection); true
                                        })
                                        if (!isCurrent) add(CustomAccessibilityAction(string(R.string.wifi_sync_remote_play_next)) {
                                            onPlayNext(entry.entryId); uiHaptic(HapticCue.Selection); true
                                        })
                                        add(CustomAccessibilityAction(string(R.string.remove_from_queue)) {
                                            onRemove(entry.entryId); uiHaptic(HapticCue.Remove); true
                                        })
                                    }
                                }
                                .testTag("wifi_remote_row_${entry.entryId}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Spacer(Modifier.width(RiffSpace.tight))
                            CatalogArtwork(entry.song.artworkUrl.ifBlank { null }, "yt:${entry.song.id}",
                                Modifier.size(RiffTouchRemote.queueArtwork).clip(RoundedCornerShape(RiffTouchRemote.trackArtworkCorner)))
                            Column(Modifier.weight(1f).padding(horizontal = RiffSpace.rowPad)) {
                                Text(entry.song.title, color = if (isCurrent) Pink else White, fontSize = RiffTouchRemote.trackTitle,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = if (isCurrent) string(R.string.wifi_sync_remote_playing_now) else playerArtistLabel(entry.song.artist)
                                Text(sub, color = if (isCurrent) Pink.copy(alpha = .85f) else White.copy(alpha = .6f), fontSize = RiffTouchRemote.trackDetail, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Box {
                                IconButton(onClick = { uiHaptic(); menuOpen = true },
                                    modifier = Modifier.size(RiffTouchRemote.rowAction).testTag("wifi_remote_menu_${entry.entryId}")) {
                                    Icon(Icons.Rounded.MoreVert, string(R.string.song_options), tint = White.copy(alpha = .7f), modifier = Modifier.size(RiffTouchRemote.menuIcon))
                                }
                                SongActionMenu(menuOpen, { menuOpen = false }) {
                                    if (!isCurrent) {
                                        SongActionItem(string(R.string.wifi_sync_remote_play_next)) {
                                            menuOpen = false; onPlayNext(entry.entryId)
                                        }
                                    }
                                    SongActionItem(string(R.string.remove_from_queue)) {
                                        menuOpen = false; onRemove(entry.entryId)
                                    }
                                }
                            }
                            Icon(
                                Icons.Rounded.DragHandle, null, tint = White.copy(alpha = .45f),
                                modifier = Modifier.size(RiffTouchRemote.rowAction)
                                    .clearAndSetSemantics { testTag = "wifi_remote_drag_${entry.entryId}" }
                                    .onGloballyPositioned { handleCoordinates.value = it }
                                    .clickable { uiHaptic(HapticCue.Selection) }
                                    .pointerInput(entry.entryId) {
                                        detectVerticalDragGestures(
                                            onDragStart = { point ->
                                                dragOrder = latestVisible; draggingId = entry.entryId
                                                val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "q:${entry.entryId}" }
                                                fingerY = fingerInList(point) ?: ((info?.offset ?: 0) + point.y + RiffTouchRemote.dragAnchorAdjustment.toPx())
                                                grabY = fingerY - (info?.offset ?: 0)
                                                uiHaptic(HapticCue.DragStart)
                                                autoScroll?.cancel()
                                                autoScroll = scope.launch {
                                                    while (isActive) {
                                                        val view = listState.layoutInfo; val edge = RiffTouchRemote.dragScrollEdge.toPx()
                                                        val amount = queueEdgeScroll(fingerY, view.viewportStartOffset.toFloat(), view.viewportEndOffset.toFloat(), edge)
                                                        if (amount != 0f) { listState.scrollBy(amount); reorder() }
                                                        delay(16)
                                                    }
                                                }
                                            },
                                            onDragCancel = { finishDrag() },
                                            onDragEnd = { finishDrag() },
                                            onVerticalDrag = { change, _ ->
                                                change.consume()
                                                fingerInList(change.position)?.let { fingerY = it }
                                                reorder()
                                            },
                                        )
                                    }
                                    .padding(RiffSpace.tight),
                            )
                        }
                    }
                }
            }
        }
    }
}
