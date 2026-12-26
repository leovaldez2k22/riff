package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import kotlinx.coroutines.flow.collectLatest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import com.musicglass.personal.ownServer

/** A queue as it stood: its videos, which one played, and what it was called. */
internal data class KeptLine(val name: String, val videos: List<WatchVideo>, val at: String) {
    fun body(): JsonObject = buildJsonObject { put("name", name); put("at", at); put("videos", buildJsonArray { videos.take(LINE_MOST).forEach { add(it.brief()) } }) }
    companion object { fun of(body: JsonObject): KeptLine? { val all = body["videos"].list.mapNotNull(::briefVideo); return if (all.isEmpty()) null else KeptLine(body["name"].string.orEmpty(), all, body["at"].string ?: all.first().id) } } }
private const val LINE_MOST = 300; private const val NOW = "now"; private const val LAST = "last"; private const val QUIET_MS = 1_500L
/** What is needed of a video to stand in a list and to be played. */
internal fun WatchVideo.brief(): JsonObject = buildJsonObject { put("id", id); put("title", title); put("channel", channel); channelId?.let { put("channelId", it) }; put("seconds", seconds) }
internal fun briefVideo(node: JsonElement): WatchVideo? = node["id"].string?.let { WatchVideo(it, node["title"].string.orEmpty(), node["channel"].string.orEmpty(), node["channelId"].string, seconds = node["seconds"].long?.toInt() ?: 0) }

/** Writes the queue down as it changes. One that is replaced by another, or that Riff was closed with, can be brought back. */
internal suspend fun WatchModel.keepsLine() { var before = emptySet<String>()
    fun aside() { store.thing(owner, ThingKind.Queue, NOW)?.let { store.keep(owner, it.copy(id = LAST)); store.drop(owner, ThingKind.Queue, NOW) } }
    withContext(Dispatchers.IO) { aside() }
    snapshotFlow { Triple(line, video?.id, lineName) }.collectLatest { (all, at, name) -> delay(QUIET_MS)
        // A queue that was closed or emptied is the one to be brought back.
        if (all.size < 2 && before.isNotEmpty()) { before = emptySet(); withContext(Dispatchers.IO) { aside() } }
        if (all.size < 2 || at == null || all.any { ownServer(it.id) }) return@collectLatest; val ids = all.mapTo(HashSet()) { it.id }; val other = before.isNotEmpty() && ids.none { it in before }; before = ids
        withContext(Dispatchers.IO) { if (other) aside(); store.keep(owner, Thing(ThingKind.Queue, NOW, KeptLine(name, all, at).body(), System.currentTimeMillis())) } } }
internal fun WatchStore.lastLine(scope: String): KeptLine? = thing(scope, ThingKind.Queue, LAST)?.body?.let(KeptLine::of)
/** The queue before this one, from the video it stood at. */
internal fun WatchModel.bringBack(last: KeptLine) { val first = last.videos.firstOrNull { it.id == last.at } ?: last.videos.first(); playLine(last.videos, first, last.name) }

/** The queue: what plays, what comes, and in which order. A row is dragged by its handle, or moved by the actions a screen reader names. */
@Composable internal fun ColumnScope.LineSheet(model: WatchModel, now: WatchVideo, pulls: Modifier, onMenu: (WatchVideo) -> Unit, onClose: () -> Unit) {
    val at = model.line.indexOfFirst { it.id == now.id }; val list = rememberLazyListState((at - 1).coerceAtLeast(0)); val scope = rememberCoroutineScope(); val edge = with(LocalDensity.current) { WatchLook.faceSlot.toPx() }; var more by remember { mutableStateOf(false) }; var saves by remember { mutableStateOf(false) }
    val drag = remember(model, list) { ListDrag(list, scope, edge) { key, after -> model.moveInLine(key, after) } }; DisposableEffect(drag) { onDispose(drag::stop) }
    SheetHeading(model.lineName.ifBlank { string(if (model.queued.isEmpty()) R.string.watch_up_next else R.string.watch_queue) }, "watch_line_close", pulls, onClose)
    Row(Modifier.fillMaxWidth().padding(start = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) { val left = model.line.drop(at.coerceAtLeast(0)); val time = left.sumOf { it.seconds.toLong() }
        Text(listOf("${at + 1}/${model.line.size}", if (time < 60) "" else string(R.string.watch_line_left_x, timeWords(time * 1000))).filter { it.isNotEmpty() }.joinToString(" · "), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.weight(1f).testTag("watch_line_time"))
        WatchRound(WatchSigns.Save, string(R.string.watch_line_save), "watch_line_save") { saves = true }; WatchRound(WatchSigns.Dots, string(R.string.watch_options), "watch_line_more") { more = true } }
    val by = model.line.associateBy { it.key }; val shown = drag.order?.mapNotNull(by::get) ?: model.line; val keys by rememberUpdatedState(shown.map { it.key })
    LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("watch_line_list").onGloballyPositioned { drag.coordinates = it }, list, contentPadding = PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.under)) {
        items(shown, { ListDrag.ROW + it.key }) { one -> val held = drag.key == one.key; val place = keys.indexOf(one.key); val ways = buildList<Pair<Int, () -> Unit>> { if (place > 0) add(R.string.move_up to { model.moveInLine(one.key, keys.getOrNull(place - 2)) }); if (place < keys.lastIndex) add(R.string.move_down to { model.moveInLine(one.key, keys[place + 1]) }) }
            Row(Modifier.zIndex(if (held) 1f else 0f).then(if (held) Modifier else arrives()).graphicsLayer { if (held) translationY = drag.shift() }.background(if (held) WatchLook.raised else if (one.id == now.id) WatchLook.soft else androidx.compose.ui.graphics.Color.Transparent).semantics { customActions = ways.map { (label, act) -> CustomAccessibilityAction(string(label)) { act(); true } } }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { WatchRow(one, { model.playLine(model.line, it, model.lineName) }, onMenu) }
                if (one.id != now.id) Box(Modifier.size(WatchLook.touch).clickable(role = Role.Button) { uiHaptic(HapticCue.Remove); model.unqueue(one) }.testTag("watch_unqueue:${one.id}"), contentAlignment = Alignment.Center) { Icon(WatchSigns.Close, string(R.string.watch_queue_remove), tint = WatchLook.dim, modifier = Modifier.size(WatchLook.roundIcon)) }
                Handle(one.key, held, drag) { keys } } } }
    if (more) WatchFloatingMenu(string(R.string.watch_queue), { more = false }) { close -> val last = model.kept(null as KeptLine?) { lastLine(model.owner) }
        if (at < model.line.lastIndex) WatchMenuRow(WatchSigns.Shuffle, string(R.string.watch_line_mix), "watch_line_mix") { close(); model.mixLine() }
        if (at < model.line.lastIndex) WatchMenuRow(WatchSigns.Clear, string(R.string.watch_line_clear), "watch_line_clear") { close(); uiHaptic(HapticCue.Remove); model.clearLine(); onClose() }
        last?.let { WatchMenuRow(WatchSigns.Before, string(R.string.watch_line_back), "watch_line_back", quantity(R.plurals.watch_n_videos, it.videos.size)) { close(); onClose(); model.bringBack(it) } } }
    if (saves) ListsSheet(model, model.line, string(R.string.watch_line_save), { saves = false })
}
private class LineGrip { var at: LayoutCoordinates? = null }
@Composable private fun Handle(key: String, held: Boolean, drag: ListDrag, keys: () -> List<String>) { val hold = remember(key) { LineGrip() }; val now by rememberUpdatedState(keys)
    Icon(WatchSigns.Lines, null, tint = if (held) White else WatchLook.dim, modifier = Modifier.size(WatchLook.touch).testTag("watch_line_drag:$key").onGloballyPositioned { hold.at = it }.pointerInput(key) {
        detectVerticalDragGestures(onDragStart = { drag.start(key, now(), hold.at, it) }, onDragCancel = drag::end, onDragEnd = drag::end, onVerticalDrag = { change, _ -> change.consume(); drag.move(hold.at, change.position) }) }.padding(WatchLook.badgeEdge)) }

/** Offered while nothing plays: the queue Riff was closed with. */
@Composable internal fun LastLineRow(model: WatchModel) { val last = model.kept(null as KeptLine?) { lastLine(model.owner) } ?: return; if (model.video != null) return
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { uiHaptic(HapticCue.Play); model.bringBack(last) }.heightIn(min = WatchLook.menuRow).padding(horizontal = WatchLook.edge).testTag("watch_last_line"), Arrangement.spacedBy(WatchLook.edge), Alignment.CenterVertically) { Icon(WatchSigns.Before, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon))
        Column(Modifier.weight(1f)) { Text(string(R.string.watch_line_back), color = White, style = WatchLook.name); Text(listOf(last.name, quantity(R.plurals.watch_n_videos, last.videos.size)).filter { it.isNotBlank() }.joinToString(" · "), color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) } } }
