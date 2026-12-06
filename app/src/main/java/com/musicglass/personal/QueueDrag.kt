package com.musicglass.personal

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** How long a dropped row waits for the player's list to agree before the list on screen follows the player anyway. */
private const val QUEUE_MOVE_WAIT_MS = 1_500L

/** One queue entry's key on screen. Two copies of a song are told apart by how many came before. */
internal fun queueRowKey(queue: List<QueueEntry>, index: Int, item: QueueEntry) =
    item.queueId.ifBlank { "${item.mediaId}:${queue.take(index).count { it.mediaId == item.mediaId }}" }

/** A row's place and height in the list, for the pure part of a drag. */
internal data class QueueSlot(val offset: Int, val size: Int)

/**
 * Whether a dragged row whose middle is at [middle] changes places with the row [before] it (-1), with the one [after] it
 * (1), or with neither. Rows differ in height, so it goes by their real middles: a row that has just moved needs a real
 * distance to go back, and never swaps to and fro under a still finger.
 */
internal fun queueDragStep(middle: Float, before: QueueSlot?, after: QueueSlot?): Int = when {
    before != null && middle < before.offset + before.size / 2f -> -1
    after != null && middle > after.offset + after.size / 2f -> 1
    else -> 0
}

/**
 * Where a dragged song goes when the row nearest the finger is [nearest]. While the list is not at its very top, the song
 * stops at the second row on screen, so the row above it, not the song, keeps the list's place.
 */
internal fun queueDragTarget(nearest: Int, from: Int, firstVisible: Int, firstOffset: Int): Int {
    val lowest = if (firstVisible == 0 && firstOffset == 0) 0 else firstVisible + 1
    return if (nearest < lowest && from >= lowest) lowest else nearest
}

/** The dragged row stays whole inside the list at both edges, rather than mostly hidden above the top (seen on the phone, 6 Nov). */
internal fun queueDraggedTop(wanted: Float, viewportStart: Int, viewportEnd: Int, rowSize: Int): Float =
    if (viewportEnd - viewportStart < rowSize) wanted else wanted.coerceIn(viewportStart.toFloat(), (viewportEnd - rowSize).toFloat())

/**
 * A song being carried through the queue. The order on screen is its own until the song is let go: sending each step to
 * the player and waiting for the list to come back left the row and the scroll position fighting (owner's video, 5 Nov).
 */
@Stable internal class QueueDrag(private val list: LazyListState, private val scope: CoroutineScope, private val edgePx: Float,
    private val playback: PlaybackGateway) {
    /** The rows on screen while a song is held or has just landed; the song playing is among them. */
    var order by mutableStateOf<List<IndexedValue<QueueEntry>>?>(null); private set
    var key by mutableStateOf<String?>(null); private set
    /** The held song keeps the size it had; the others take theirs from their place. */
    var cover by mutableStateOf<Dp?>(null); private set
    /** Whether the held song was autoplay's when it was picked up, for as long as it has not moved. */
    private var start = -1
    private var finger by mutableFloatStateOf(0f)
    private var grab = 0f
    private var first = 0
    /** The highest place a song may take: under the song playing, or the very top while the songs already played are shown. */
    private var highest = 1
    private var autoScroll: Job? = null
    private var landed by mutableStateOf<Pair<String, Int>?>(null)
    var coordinates: LayoutCoordinates? = null
    /** The queue as the player has it now, set as it changes. */
    var queue: List<QueueEntry> by mutableStateOf(emptyList())

    private fun keyOf(row: IndexedValue<QueueEntry>) = queueRowKey(queue, row.index, row.value)
    val at: Int get() = order?.indexOfFirst { keyOf(it) == key } ?: -1
    /** Still where it was picked up, so still under the heading it was under. */
    val unmoved: Boolean get() = at == start

    private val viewEnd get() = list.layoutInfo.let { it.viewportEndOffset - it.afterContentPadding }

    /** [point] is in [from]'s own coordinates; the list's rows count from under its header. */
    private fun inList(from: LayoutCoordinates?, point: Offset): Float? {
        val into = coordinates
        return if (into?.isAttached == true && from?.isAttached == true) into.localPositionOf(from, point).y - list.layoutInfo.beforeContentPadding else null
    }

    fun start(rowKey: String, rows: List<IndexedValue<QueueEntry>>, size: Dp, history: Boolean, from: LayoutCoordinates?, point: Offset) {
        val info = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == rowKey } ?: return
        order = rows; landed = null; key = rowKey; cover = size; first = rows.first().index; highest = if (history) 0 else 1; start = at
        finger = inList(from, point) ?: (info.offset + info.size / 2f); grab = finger - info.offset
        uiHaptic(HapticCue.DragStart)
        autoScroll?.cancel()
        autoScroll = scope.launch {
            while (isActive) {
                val amount = queueEdgeScroll(finger, 0f, viewEnd.toFloat(), edgePx)
                if (amount != 0f) list.scrollBy(amount)
                step()
                withFrameNanos {}
            }
        }
    }

    fun move(from: LayoutCoordinates?, point: Offset) { inList(from, point)?.let { finger = it } }

    /** At most one place a frame: the next one is measured from the rows as they then lie. */
    private fun step() {
        val rows = order ?: return
        val own = row(key) ?: return
        val from = at
        val above = rows.getOrNull(from - 1)?.takeIf { from - 1 >= highest }?.let { row(keyOf(it)) }
        val below = rows.getOrNull(from + 1)?.let { row(keyOf(it)) }
        val way = queueDragStep(finger - grab + own.size / 2f, above?.slot(), below?.slot())
        if (way == 0) return
        // Dragging up works as dragging down does: the song never takes the first row on screen while the list can still
        // scroll up under it. Taking it pinned the list to the song, mostly above the top (owner, 6 Nov).
        if (way < 0 && above != null && queueDragTarget(above.index, own.index, list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) != above.index) return
        val anchor = list.firstVisibleItemIndex; val offset = list.firstVisibleItemScrollOffset
        order = rows.toMutableList().apply { add(from + way, removeAt(from)) }
        list.requestScrollToItem(anchor, offset); uiHaptic(HapticCue.DragStep)
    }

    private fun row(rowKey: String?): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == rowKey }
    private fun LazyListItemInfo.slot() = QueueSlot(offset, size)

    /** How far the held row is drawn from the place it has in the list. Read while drawing. */
    fun shift(): Float {
        val own = row(key) ?: return 0f
        return queueDraggedTop(finger - grab, 0, viewEnd, own.size) - own.offset
    }

    /** [chosen]: the song came from autoplay and now stands among the user's own. */
    fun end(chosen: Boolean) {
        val held = key ?: return
        autoScroll?.cancel(); autoScroll = null
        val place = at
        val from = queue.indices.firstOrNull { queueRowKey(queue, it, queue[it]) == held } ?: -1
        val to = first + place
        if (place >= 0 && from >= 0 && from != to) {
            playback.moveQueueItem(from, to); landed = held to to
            if (chosen && queue[from].automatic) playback.chooseQueueItem(queue[from].queueId)
        } else order = null
        // A song dropped at the top edge stays in sight, not a row above it.
        val shown = row(held)
        if (shown != null && shown.index <= list.firstVisibleItemIndex && place > 0) list.requestScrollToItem(shown.index, 0)
        key = null; cover = null; uiHaptic(HapticCue.DragEnd)
    }

    /** After a drop the list on screen waits for the player's, then follows it from where it stands. */
    suspend fun settle() {
        val (moved, to) = landed ?: return
        withTimeoutOrNull(QUEUE_MOVE_WAIT_MS) { snapshotFlow { queue }.first { now -> now.getOrNull(to)?.let { queueRowKey(now, to, it) } == moved } }
        // The same rows in the same order, so the list stays where it is: left alone, it jumped on release (seen on the phone).
        val anchor = list.firstVisibleItemIndex; val offset = list.firstVisibleItemScrollOffset
        order = null; landed = null; list.requestScrollToItem(anchor, offset)
    }
    val landing: Any? get() = landed

    fun stop() { autoScroll?.cancel() }
}
