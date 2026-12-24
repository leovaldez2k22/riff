package com.musicglass.desktop

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.flow.collectLatest

/**
 * Feature 44: a song is put elsewhere in a playlist by dragging the handle its row shows. The list itself stands still; a
 * line says where the song will go, and near the top or bottom edge the list runs on. The gesture belongs to the list, so
 * it goes on when the row it began in has scrolled away.
 */
@Stable internal class RowMover(private val list: LazyListState, private val move: (Int, Int) -> Unit) {
    /** How many rows can move, and how far down a song may be put (less than [count] while more songs are to load). */
    var count = 0
    var lastSlot = 0
    /** The row being moved, or -1, and the gap it would go into: 0 is above the first row. */
    var from by mutableIntStateOf(-1); private set
    var slot by mutableIntStateOf(-1); private set
    var y = 0f; private set
    private val handles = HashMap<Int, PlacedBounds>()
    private var firstRowAt = 0
    fun handle(at: Int, bounds: PlacedBounds?) { if (bounds == null) handles.remove(at) else handles[at] = bounds }
    fun handleAt(point: Offset): Int? = handles.entries.firstOrNull { it.value.inWindow().contains(point) }?.key
    /** [rowOf] says which row a lazy item is; the list has other things above its rows. */
    fun begin(at: Int, y: Float) {
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size } ?: return
        firstRowAt = item.index - at; from = at; slot = at; this.y = y
    }
    fun drag(y: Float) { this.y = y; aim() }
    fun aim() {
        if (from < 0) return
        val rows = list.layoutInfo.visibleItemsInfo.filter { it.index - firstRowAt in 0 until count }
        val over = rows.firstOrNull { y < it.offset + it.size } ?: rows.lastOrNull() ?: return
        val row = over.index - firstRowAt
        slot = (if (y < over.offset + over.size / 2f) row else row + 1).coerceIn(0, lastSlot)
    }
    fun cancel() { from = -1; slot = -1 }
    fun drop() {
        val (a, gap) = from to slot; cancel()
        val to = movedTo(a, gap)
        if (a >= 0 && gap >= 0 && to != a) move(a, to)
    }
    suspend fun scrollBy(px: Float) { list.scrollBy(px); aim() }
    val height: Int get() = list.layoutInfo.viewportSize.height
}
/** Where a row taken from [from] ends when it goes into gap [slot]. */
internal fun movedTo(from: Int, slot: Int): Int = if (slot > from) slot - 1 else slot
/** The entry that follows the moved one when it stands at [to]: what YouTube Music asks for; null at the end. */
internal fun <T> followerAfterMove(entries: List<T>, from: Int, to: Int): T? = entries.filterIndexed { i, _ -> i != from }.getOrNull(to)

/** On the list: takes a press on one of the rows' handles and moves that row. */
internal fun Modifier.movesRows(mover: RowMover?): Modifier = if (mover == null) this else composed {
    val placed = rememberPlacedBounds()
    val density = LocalDensity.current
    LaunchedEffect(mover) {
        snapshotFlow { mover.from >= 0 }.collectLatest { moving ->
            var last = 0L
            while (moving) withFrameNanos { it }.let { now ->
                val speed = queueEdgeScrollVelocityPxPerSec(mover.y, mover.height.toFloat(), with(density) { RiffRedesignCollection.playlistRowHeight.toPx() }, density.density)
                if (last != 0L && speed != 0f) mover.scrollBy(speed * ((now - last) / 1_000_000_000f).coerceAtMost(.05f))
                last = now
            }
        }
    }
    placedBounds(placed).pointerInput(mover) {
        awaitPointerEventScope {
            while (true) {
                val press = awaitPointerEvent(PointerEventPass.Initial)
                if (press.type != PointerEventType.Press || !press.buttons.isPrimaryPressed) continue
                val down = press.changes.firstOrNull() ?: continue
                val at = mover.handleAt(placed.inWindow().topLeft + down.position) ?: continue
                down.consume(); mover.begin(at, down.position.y)
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull() ?: break
                    change.consume()
                    if (!change.pressed) { mover.drop(); break }
                    mover.drag(change.position.y)
                }
                mover.cancel()
            }
        }
    }
}

/** The line that says where the song goes, on the row at [at]; the row being moved is faint. */
internal fun Modifier.showsMove(mover: RowMover?, at: Int, line: Color): Modifier = if (mover == null) this else drawWithContent {
    drawContent()
    if (mover.from < 0) return@drawWithContent
    if (mover.from == at) drawRect(Color.Black.copy(alpha = RiffOpacity.quiet))
    val thick = RiffDesktop.microInset.toPx()
    if (mover.slot == at) drawRect(line, size = Size(size.width, thick))
    if (mover.slot == at + 1 && at + 1 == mover.count) drawRect(line, topLeft = Offset(0f, size.height - thick), size = Size(size.width, thick))
}

/** The handle itself. Its keyboard way is "Move up" and "Move down" in the song's menu. */
@Composable internal fun RowMoveHandle(mover: RowMover, at: Int, title: String, modifier: Modifier = Modifier) {
    val placed = rememberPlacedBounds()
    DisposableEffect(mover, at) { mover.handle(at, placed); onDispose { mover.handle(at, null) } }
    Box(modifier.placedBounds(placed).pointerHoverIcon(PointerIcon.Hand).semantics { contentDescription = "Drag to move $title" }, contentAlignment = Alignment.Center) {
        RiffIcon(RiffIcons.DragHandle, tint = RiffColors.white)
    }
}
