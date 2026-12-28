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
import android.content.Context
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.lazy.LazyRow
import com.musicglass.personal.keep.KeepHold
import com.musicglass.personal.keep.KeepRules
import com.musicglass.personal.keep.KeepState
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.Keeping
import com.musicglass.personal.keep.Kept
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A folder of downloads; a download is in one of them at most. The files themselves stay where they are. */
internal data class KeepFolder(val id: String, val name: String, val of: Set<String>) {
    fun thing(at: Long) = Thing(ThingKind.Folder, id, buildJsonObject { put("name", name); put("ids", buildJsonArray { of.forEach { add(JsonPrimitive(it)) } }) }, at)
    companion object { fun of(thing: Thing) = KeepFolder(thing.id, thing.body["name"].string.orEmpty(), thing.body["ids"].list.mapNotNull { it.string }.toSet()) } }
/** Downloads belong to the phone and not to an account, and so do their folders. */
private const val PHONE_SCOPE = "phone"
internal fun WatchStore.keepFolders(): List<KeepFolder> = things(PHONE_SCOPE, ThingKind.Folder).sortedBy { it.at }.map(KeepFolder::of)
/** Puts the download [id] into [into], out of every other; null takes it out of all. */
internal fun WatchStore.toFolder(id: String, into: String?) = things(PHONE_SCOPE, ThingKind.Folder).forEach { thing -> val old = KeepFolder.of(thing); val new = old.copy(of = if (old.id == into) old.of + id else old.of - id); if (new != old) keep(PHONE_SCOPE, new.thing(thing.at)) }
internal fun WatchStore.keepFolder(folder: KeepFolder) = keep(PHONE_SCOPE, folder.thing(thing(PHONE_SCOPE, ThingKind.Folder, folder.id)?.at ?: System.currentTimeMillis()))
internal fun WatchStore.dropFolder(id: String) = drop(PHONE_SCOPE, ThingKind.Folder, id)

internal enum class KeptOrder(val label: Int) { New(R.string.watch_kept_new), Old(R.string.watch_kept_old), Name(R.string.watch_sort_name), Channel(R.string.watch_kept_channel), Long(R.string.watch_smart_long), Big(R.string.watch_kept_big);
    fun of(all: List<Kept>): List<Kept> = when (this) { New -> all.sortedByDescending { it.at }; Old -> all.sortedBy { it.at }; Name -> all.sortedBy { it.title.lowercase() }; Channel -> all.sortedWith(compareBy<Kept> { it.by.lowercase() }.thenByDescending { it.at }); Long -> all.sortedByDescending { it.seconds }; Big -> all.sortedByDescending { it.got } }
    companion object { private fun prefs(context: Context) = context.getSharedPreferences("watch_lists", Context.MODE_PRIVATE)
        fun kept(context: Context) = entries.firstOrNull { it.name == prefs(context).getString("kept_order", null) } ?: New
        fun keep(context: Context, order: KeptOrder) = prefs(context).edit().putString("kept_order", order.name).apply() } }

/** Which folder shows, and in which order; new folders are made here too. */
@Composable internal fun KeptShelf(folders: List<KeepFolder>, folder: String?, order: KeptOrder, model: WatchModel, onFolder: (String?) -> Unit, onOrder: (KeptOrder) -> Unit) { val context = LocalContext.current; var sorts by remember { mutableStateOf(false) }; var names by remember { mutableStateOf<KeepFolder?>(null) }; var held by remember { mutableStateOf<KeepFolder?>(null) }
    LazyRow(Modifier.fillMaxWidth().testTag("watch_kept_shelf"), contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        item("order") { WatchChip(string(order.label), false, "watch_kept_order", arrow = true) { sorts = true } }
        items(folders, { it.id }) { one -> WatchChip(one.name, one.id == folder, "watch_kept_folder:${one.id}") { if (one.id == folder) held = one else onFolder(one.id) } }
        item("new") { WatchChip("+ " + string(R.string.watch_folder), false, "watch_kept_folder_new") { names = KeepFolder("f" + System.currentTimeMillis().toString(36), "", emptySet()) } } }
    if (sorts) WatchPanel({ sorts = false }) { KeptOrder.entries.forEach { one -> WatchChoiceRow(string(one.label), one == order, "watch_kept_order:${one.name}") { sorts = false; KeptOrder.keep(context, one); onOrder(one) } }; Box(Modifier.size(WatchLook.gap)) }
    held?.let { one -> WatchFloatingMenu(one.name, { held = null }) { close -> WatchMenuRow(WatchSigns.Lines, string(R.string.watch_folder_all), "watch_folder_all") { close(); onFolder(null) }
        WatchMenuRow(WatchSigns.Pencil, string(R.string.watch_folder_rename), "watch_folder_rename") { close(); names = one }
        // Only the folder goes; what was in it stays.
        WatchMenuRow(WatchSigns.Bin, string(R.string.watch_folder_delete), "watch_folder_delete") { close(); uiHaptic(HapticCue.Remove); onFolder(null); model.change { dropFolder(one.id) } } } }
    names?.let { one -> EditWords(string(if (one.name.isEmpty()) R.string.watch_folder_new else R.string.watch_folder_rename), one.name, 40, needed = true, tag = "watch_folder_name", onClose = { names = null }) { names = null; model.change { keepFolder(one.copy(name = it)) } } } }

/** What can be done with a download beyond playing it: another folder, the SD card, or not waiting any longer. */
@Composable internal fun ColumnScope.KeptMore(one: Kept, model: WatchModel, close: () -> Unit, onFolder: (Kept) -> Unit) { val context = LocalContext.current; val store = remember { KeepStore.get(context) }; val hold = remember(one.id, one.state) { if (one.state == KeepState.Waiting) KeepRules.hold(context, one) else null }
    if (hold != null) WatchMenuRow(WatchSigns.Load, string(R.string.keep_now), "keep_now", holdWords(hold)) { close(); uiHaptic(HapticCue.Confirm); Keeping.now(context, one.id) }
    WatchMenuRow(WatchSigns.List, string(R.string.watch_folder_to), "keep_folder") { close(); onFolder(one) }
    if (one.state == KeepState.Done && !one.phone && store.hasCard) WatchMenuRow(WatchSigns.Swap, string(if (one.card) R.string.keep_from_card else R.string.keep_to_card), "keep_card") { close(); model.notice(string(R.string.keep_moving)); model.inBackground { model.notice(string(if (store.toCardOrBack(one.id, !one.card)) R.string.keep_moved else R.string.keep_not_moved)) } } }
internal fun holdWords(hold: KeepHold) = string(when (hold) { KeepHold.Hours -> R.string.keep_waits_hours; KeepHold.Charging -> R.string.keep_waits_charge })
@Composable internal fun FolderSheet(one: Kept, folders: List<KeepFolder>, model: WatchModel, onClose: () -> Unit) { var names by remember { mutableStateOf(false) }
    if (names) return EditWords(string(R.string.watch_folder_new), "", 40, needed = true, tag = "watch_folder_name", onClose = onClose) { onClose(); model.change { val new = KeepFolder("f" + System.currentTimeMillis().toString(36), it, emptySet()); keepFolder(new); toFolder(one.id, new.id) } }
    WatchPanel(onClose) { Text(string(R.string.watch_folder_to), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge)); val at = folders.firstOrNull { one.id in it.of }?.id
        WatchChoiceRow(string(R.string.watch_folder_none), at == null, "watch_folder_into:") { onClose(); model.change { toFolder(one.id, null) } }
        folders.forEach { to -> WatchChoiceRow(to.name, to.id == at, "watch_folder_into:${to.id}") { onClose(); model.change { toFolder(one.id, to.id) } } }
        WatchMenuRow(WatchSigns.Plus, string(R.string.watch_folder_new), "watch_folder_into_new") { names = true }; Box(Modifier.size(WatchLook.gap)) } }

/** Which downloads go: those watched to their end [days] ago or longer. */
internal fun seenOff(kept: List<Kept>, places: List<WatchPlace>, now: Long, days: Int): List<Kept> { if (days <= 0) return emptyList(); val over = places.filter { it.finished && now - it.at >= days * 86_400_000L }.mapTo(HashSet()) { it.video.id }
    return kept.filter { it.film && !it.phone && it.state == KeepState.Done && it.media.startsWith("yt:") && it.media.removePrefix("yt:") in over } }
