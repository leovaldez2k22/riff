package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PillAction
import com.musicglass.personal.QueueSlot
import com.musicglass.personal.R
import com.musicglass.personal.queueDragStep
import com.musicglass.personal.queueDragTarget
import com.musicglass.personal.queueDraggedTop
import com.musicglass.personal.queueEdgeScroll
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What is asked for in a sheet of its own. */
private enum class EditPart { Name, About, Who, Watched, Delete }
/** Before the key of a video's row, so that no other part of the page is taken for one. */
private const val ROW = ListDrag.ROW

/** One of the user's own playlists, to be changed: at YouTube, or on this phone for someone signed out. */
@Composable internal fun WatchEditListScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val id = route.id; val phone = model.onPhone(id); val liked = id == LIKED_LIST; val later = id == LATER; val edit = remember(model, id) { model.edit(id, route.title) }; LaunchedEffect(edit) { edit.start() }
    val own = edit.list; val rows = own?.rows.orEmpty(); val list = rememberLazyListState(); val scope = rememberCoroutineScope(); val edge = with(LocalDensity.current) { WatchLook.faceSlot.toPx() }
    val drag = remember(edit, list) { ListDrag(list, scope, edge) { key, after -> edit.move(key, after) } }; DisposableEffect(drag) { onDispose(drag::stop) }
    var part by remember { mutableStateOf<EditPart?>(null) }; var asked by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(list, edit) { snapshotFlow { list.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - AHEAD } to edit.list?.next }.collect { (near, next) -> if (near && next != null) edit.more() } }
    val mine = own != null && (own.facts.mine || later || liked)
    // Liked videos stand in the order they were liked in; elsewhere a video is moved by the name of its place, and only in the user's own order.
    val moves = mine && !liked && own!!.facts.ownOrder && rows.size > 1 && (phone || rows.any { it.setId != null })
    UnderBars(list, padding, stays = true, bars = { WatchTop(string(R.string.watch_edit_list), "watch_edit_title", nav::back) }) { under ->
        LazyColumn(Modifier.fillMaxSize().testTag("watch_edit").onGloballyPositioned { drag.coordinates = it }, list, under) {
            if (own == null) { item("first") { if (edit.failure != null) ContentProblem(edit.failure?.message, edit::retry, Modifier.padding(horizontal = WatchLook.edge)) else WatchRowsWaiting() }; return@LazyColumn }
            if (!mine) { item("not") { ContentEmpty(string(R.string.watch_edit_not_yours), Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
            item("facts") { Column(Modifier.fillMaxWidth().padding(bottom = WatchLook.gap)) {
                if (!later && !liked) {
                    Line(string(R.string.watch_edit_name), own.name.ifBlank { route.title }, "watch_edit_name") { part = EditPart.Name }
                    Line(string(R.string.watch_edit_about), own.about.ifBlank { string(R.string.watch_edit_no_about) }, "watch_edit_about") { part = EditPart.About }
                    if (!phone) Line(string(R.string.watch_edit_who), PRIVACY.firstOrNull { it.first == own.facts.privacy }?.let { string(it.second) } ?: string(R.string.watch_edit_who_unknown), "watch_edit_who") { part = EditPart.Who }
                    if (own.facts.deletes) Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { WatchMenuRow(WatchSigns.Bin, string(R.string.watch_delete_list), "watch_delete_list") { if (!edit.going) part = EditPart.Delete } }
                        if (edit.going) CircularProgressIndicator(Modifier.padding(end = WatchLook.inset).size(WatchLook.card), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) }
                } else Text(own.name.ifBlank { route.title }, color = White, style = WatchLook.title, modifier = Modifier.padding(horizontal = WatchLook.inset, vertical = WatchLook.gap).testTag("watch_edit_plain"))
                if (later && rows.isNotEmpty()) WatchMenuRow(WatchSigns.Tick, string(R.string.watch_edit_watched), "watch_edit_watched") { part = EditPart.Watched }
                if (rows.isNotEmpty() && !liked) TidyRows(edit, phone) } }
            if (rows.isEmpty()) { item("empty") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
            val back = own.facts.sorts.firstOrNull { it.own }?.takeIf { !own.facts.ownOrder && !liked }
            item("help") { Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.inset).padding(bottom = WatchLook.gap), Arrangement.spacedBy(WatchLook.gap)) {
                Text(string(if (moves) R.string.watch_edit_help else if (back != null) R.string.watch_edit_sorted else R.string.watch_edit_help_fixed), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.testTag("watch_edit_help"))
                if (back != null) PillAction(WatchSigns.Lines, string(R.string.watch_edit_use_own), "watch_edit_use_own") { uiHaptic(HapticCue.Confirm); edit.sort(back) } } }
            val shown = drag.order?.let { order -> val by = rows.associateBy { it.key }; order.mapNotNull(by::get) } ?: rows
            itemsIndexed(shown, { _, row -> ROW + row.key }) { at, row -> EditRow(row, at, shown, own.next != null, moves, drag, { asked = row.key }, { edit.remove(listOf(row)) }, { edit.toBottom(row.key) }) { after -> edit.move(row.key, after) } }
            if (edit.failure != null) item("tail") { ContentProblem(edit.failure?.message, edit::retry, Modifier.padding(horizontal = WatchLook.edge)) }
            else if (edit.loading && own.next != null) item("tail") { Box(Modifier.fillMaxWidth().padding(WatchLook.under), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(WatchLook.menuIcon), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) } }
        } }
    // The same without dragging, for whoever cannot or would rather not.
    asked?.let { key -> rows.indexOfFirst { it.key == key }.takeIf { it >= 0 } }?.let { at -> val row = rows[at]; val close = { asked = null }; WatchPanel(close) {
        Text(row.video.title, color = White, style = WatchLook.button, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
        if (moves && at > 0) WatchMenuRow(WatchSigns.Up, string(R.string.watch_edit_top), "watch_edit_top") { close(); edit.move(row.key, null) }
        if (moves && (at < rows.lastIndex || own?.next != null)) WatchMenuRow(WatchSigns.Down, string(R.string.watch_edit_bottom), "watch_edit_bottom") { close(); edit.toBottom(row.key) }
        WatchMenuRow(WatchSigns.Close, string(R.string.watch_edit_remove), "watch_edit_remove") { close(); uiHaptic(HapticCue.Remove); edit.remove(listOf(row)) }
        Box(Modifier.size(WatchLook.gap)) } }
    val shut = { part = null }
    if (own != null) when (part) {
        EditPart.Name -> EditWords(string(R.string.watch_edit_name), own.name.ifBlank { route.title }, if (phone) PHONE_NAME else LIST_NAME_LONGEST, needed = true, tag = "watch_edit_name", onClose = shut) { shut(); edit.rename(it) }
        EditPart.About -> EditWords(string(R.string.watch_edit_about), own.about, LIST_ABOUT_LONGEST, needed = false, tag = "watch_edit_about", onClose = shut) { shut(); edit.describe(it) }
        EditPart.Who -> WatchPanel(shut) { Text(string(R.string.watch_edit_who), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
            PRIVACY.forEach { (to, label, help) -> WatchChoiceRow(string(label), to == own.facts.privacy, "watch_edit_who:$to", string(help)) { shut(); edit.show(to) } }; Box(Modifier.size(WatchLook.gap)) }
        EditPart.Watched -> Sure(string(R.string.watch_edit_watched_ask), WatchSigns.Tick, string(R.string.watch_edit_watched), "watch_edit_watched_yes", shut) { shut()
            // What was watched to its end on this phone counts as well.
            model.finished { seen -> edit.removeWatched(seen) { model.notice(string(R.string.watch_edit_watched_none)) } } }
        EditPart.Delete -> Sure(string(R.string.watch_delete_list_ask, own.name.ifBlank { route.title }), WatchSigns.Bin, string(R.string.watch_delete_list), "watch_delete_list_sure", shut) { shut(); val name = own.name.ifBlank { route.title }
            edit.delete { model.notice(string(R.string.watch_edit_deleted_x, name)); if (nav.route == route) { nav.back(); if ((nav.route as? WatchRoute.Playlist)?.id == id) nav.back() } } }
        null -> Unit
    }
}
private const val AHEAD = 6; private const val PHONE_NAME = 80

/** One thing that is known of the list; a tap changes it. */
@Composable private fun Line(label: String, value: String, tag: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.setRow).clickable(role = Role.Button) { uiHaptic(); onClick() }.padding(horizontal = WatchLook.inset, vertical = WatchLook.headingTop).testTag(tag), Arrangement.spacedBy(WatchLook.inset), Alignment.CenterVertically) {
    Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(label, color = WatchLook.dim, style = WatchLook.small); Text(value, color = White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    Icon(WatchSigns.Pencil, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.card)) }
@Composable internal fun Sure(question: String, icon: androidx.compose.ui.graphics.vector.ImageVector, yes: String, tag: String, onClose: () -> Unit, onYes: () -> Unit) = WatchPanel(onClose) {
    Text(question, color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap)); WatchMenuRow(icon, yes, tag) { uiHaptic(HapticCue.Confirm); onYes() }
    WatchMenuRow(WatchSigns.Close, string(R.string.cancel), "${tag}_no", onClick = onClose); Box(Modifier.size(WatchLook.gap)) }

/** Words to be written anew. [needed]: they cannot be left empty. */
@Composable internal fun EditWords(title: String, before: String, longest: Int, needed: Boolean, tag: String, onClose: () -> Unit, hint: String = "", onSave: (String) -> Unit) = WatchPanel(onClose, full = true) {
    var typed by remember { mutableStateOf(TextFieldValue(before, TextRange(before.length))) }; val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.imePadding(), Arrangement.spacedBy(WatchLook.badgeEdge)) {
        Text(title, color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card))
        Box(Modifier.fillMaxWidth().padding(horizontal = WatchLook.card).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.soft).heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeRise), contentAlignment = Alignment.CenterStart) {
            if (hint.isNotEmpty() && typed.text.isEmpty()) Text(hint, color = WatchLook.dim, style = WatchLook.name)
            BasicTextField(typed, { typed = if (it.text.length <= longest) it else typed }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = title }.testTag("${tag}_field"), textStyle = WatchLook.name.copy(color = White), cursorBrush = SolidColor(WatchLook.accent), singleLine = needed, maxLines = if (needed) 1 else 8,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences)) }
        Row(Modifier.padding(horizontal = WatchLook.card)) { PillAction(WatchSigns.Tick, string(R.string.save), "${tag}_save", light = true, enabled = !needed || typed.text.isNotBlank()) { uiHaptic(HapticCue.Confirm); onSave(typed.text.trim()) } }
        Box(Modifier.size(WatchLook.gap)) } }

private class Grip { var at: LayoutCoordinates? = null }
/** A video in its place: carried by the lines before it, taken out by the cross behind it. A screen reader is offered every move by name. */
@Composable private fun LazyItemScope.EditRow(row: ListRow, at: Int, rows: List<ListRow>, more: Boolean, moves: Boolean, drag: ListDrag, onAsk: () -> Unit, onRemove: () -> Unit, onBottom: () -> Unit, onMove: (String?) -> Unit) {
    val held = drag.key == row.key; val grip = remember(row.key) { Grip() }; val now by rememberUpdatedState(rows); val name = row.video.title
    val ways = buildList<Pair<Int, () -> Unit>> { if (moves && at > 0) { add(R.string.watch_edit_top to { onMove(null) }); add(R.string.move_up to { onMove(rows.getOrNull(at - 2)?.key) }) }
        if (moves && at < rows.lastIndex) add(R.string.move_down to { onMove(rows[at + 1].key) }); if (moves && (at < rows.lastIndex || more)) add(R.string.watch_edit_bottom to onBottom); add(R.string.watch_edit_remove to onRemove) }
    Row(Modifier.fillMaxWidth().zIndex(if (held) 1f else 0f).then(if (held) Modifier else arrives()).graphicsLayer { if (held) translationY = drag.shift() }.background(if (held) WatchLook.raised else Color.Transparent)
        .clickable(onClickLabel = string(R.string.watch_edit_change_x, name), role = Role.Button) { uiHaptic(); onAsk() }.semantics { customActions = ways.map { (label, act) -> CustomAccessibilityAction(string(label)) { act(); true } } }
        .padding(start = if (moves) WatchLook.badgePadV else WatchLook.edge, end = WatchLook.badgePadV, top = WatchLook.headingTop, bottom = WatchLook.headingTop).testTag("watch_edit_row:${row.key}"), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
        // Dragging is for a finger; everything else moves with the actions of the row.
        if (moves) Icon(WatchSigns.Lines, null, tint = if (held) White else WatchLook.dim, modifier = Modifier.size(WatchLook.touch).clearAndSetSemantics { testTag = "watch_edit_drag:${row.key}" }.onGloballyPositioned { grip.at = it }.pointerInput(row.key) {
            detectVerticalDragGestures(onDragStart = { drag.start(row.key, now.map { it.key }, grip.at, it) }, onDragCancel = drag::end, onDragEnd = drag::end, onVerticalDrag = { change, _ -> change.consume(); drag.move(grip.at, change.position) }) }.padding(WatchLook.badgeEdge))
        WatchStill(row.video.id, Modifier.width(WatchLook.sheetPicture).aspectRatio(WIDE).clip(RoundedCornerShape(WatchLook.rowCorner)), large = false)
        Column(Modifier.weight(1f).padding(start = WatchLook.badgePadH), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(name, color = White, style = WatchLook.rowName, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (row.video.channel.isNotBlank()) Text(row.video.channel, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        WatchRound(WatchSigns.Close, string(R.string.watch_edit_remove_x, name), "watch_edit_out:${row.key}") { uiHaptic(HapticCue.Remove); onRemove() } }
}

/**
 * A video being carried through its list. The order on screen is its own until it is let go: only then, and once, YouTube is
 * told, with [onDrop]: the key of the video and that of the one now before it. It moves as a song does in Listen's queue.
 */
@Stable internal class ListDrag(private val list: LazyListState, private val scope: CoroutineScope, private val edgePx: Float, private val onDrop: (String, String?) -> Unit) {
    /** What the names of the rows in the list begin with. */
    companion object { const val ROW = "row:" }
    var order by mutableStateOf<List<String>?>(null); private set
    var key by mutableStateOf<String?>(null); private set
    private var began = -1; private var finger by mutableFloatStateOf(0f); private var grab = 0f; private var rolling: Job? = null
    /** Where the list lies, for places given in a row's own measure. */
    var coordinates: LayoutCoordinates? = null

    private fun info(key: String?): LazyListItemInfo? = if (key == null) null else list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == ROW + key }
    private fun LazyListItemInfo.slot() = QueueSlot(offset, size)
    private val low get() = list.layoutInfo.let { it.viewportEndOffset - it.afterContentPadding }
    private fun inList(from: LayoutCoordinates?, point: Offset): Float? { val into = coordinates; return if (into?.isAttached == true && from?.isAttached == true) into.localPositionOf(from, point).y - list.layoutInfo.beforeContentPadding else null }

    fun start(which: String, rows: List<String>, from: LayoutCoordinates?, point: Offset) { val here = info(which) ?: return
        order = rows; key = which; began = rows.indexOf(which); finger = inList(from, point) ?: (here.offset + here.size / 2f); grab = finger - here.offset; uiHaptic(HapticCue.DragStart); rolling?.cancel()
        rolling = scope.launch { while (isActive) { val by = queueEdgeScroll(finger, 0f, low.toFloat(), edgePx); if (by != 0f) list.scrollBy(by); step(); withFrameNanos {} } } }
    fun move(from: LayoutCoordinates?, point: Offset) { inList(from, point)?.let { finger = it } }
    /** At most one place a frame: the next one is measured from the rows as they then lie. */
    private fun step() { val rows = order ?: return; val held = key ?: return; val own = info(held) ?: return; val at = rows.indexOf(held); val above = info(rows.getOrNull(at - 1)); val below = info(rows.getOrNull(at + 1))
        val way = queueDragStep(finger - grab + own.size / 2f, above?.slot(), below?.slot()); if (way == 0) return
        if (way < 0 && above != null && queueDragTarget(above.index, own.index, list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) != above.index) return
        val first = list.firstVisibleItemIndex; val offset = list.firstVisibleItemScrollOffset; order = rows.toMutableList().apply { add(at + way, removeAt(at)) }; list.requestScrollToItem(first, offset); uiHaptic(HapticCue.DragStep) }
    /** How far the held row is drawn from its place in the list. Read while drawing. */
    fun shift(): Float { val own = info(key) ?: return 0f; return queueDraggedTop(finger - grab, 0, low, own.size) - own.offset }
    fun end() { val held = key ?: return; rolling?.cancel(); rolling = null; val rows = order.orEmpty(); val at = rows.indexOf(held); if (at >= 0 && at != began) onDrop(held, rows.getOrNull(at - 1)); order = null; key = null; uiHaptic(HapticCue.DragEnd) }
    fun stop() { rolling?.cancel(); rolling = null; order = null; key = null }
}
