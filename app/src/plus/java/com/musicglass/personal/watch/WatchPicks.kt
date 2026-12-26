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
import android.content.Intent
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.musicglass.personal.keep.KeepCopy
import com.musicglass.personal.keep.KeepState
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.Keeping
import com.musicglass.personal.mediaIdOf

/** Videos chosen together, in the order they were tapped. While choosing goes on, a tap on a video adds it or takes it back. */
@Stable internal class WatchPicks {
    private val chosen = mutableStateListOf<WatchVideo>()
    var on by mutableStateOf(false); private set
    /** The list on the page that shows: what "all" means, and which list something can be taken out of. */
    var page by mutableStateOf<PickPage?>(null)
    val videos: List<WatchVideo> get() = chosen.toList()
    val count get() = chosen.size
    operator fun contains(id: String) = chosen.any { it.id == id }
    fun begin(first: WatchVideo?) { on = true; if (first != null && first.id !in this) chosen.add(first) }
    /** False when nothing is being chosen, so that the tap opens the video. */
    fun turn(video: WatchVideo): Boolean { if (!on) return false; uiHaptic(HapticCue.Check); val at = chosen.indexOfFirst { it.id == video.id }; if (at >= 0) chosen.removeAt(at) else chosen.add(video); if (chosen.isEmpty()) end(); return true }
    fun all() { page?.videos.orEmpty().forEach { if (it.id !in this) chosen.add(it) } }
    fun end() { chosen.clear(); on = false }
}
internal data class PickPage(val list: String, val videos: List<WatchVideo>, val changes: Boolean)
internal val LocalPicks = staticCompositionLocalOf<WatchPicks?> { null }

/** On the picture of a video while several are chosen: a round that is empty or ticked. */
@Composable internal fun BoxScope.PickMark(video: WatchVideo) { val picks = LocalPicks.current?.takeIf { it.on } ?: return; val on = video.id in picks
    if (on) Box(Modifier.matchParentSize().background(WatchLook.accent.copy(alpha = .32f)))
    Box(Modifier.align(Alignment.TopStart).padding(WatchLook.gap).size(WatchLook.menuIcon).clip(CircleShape).background(if (on) WatchLook.accent else Color.Black.copy(alpha = .6f)).testTag(if (on) "watch_picked:${video.id}" else "watch_unpicked:${video.id}"), contentAlignment = Alignment.Center) {
        if (on) Icon(WatchSigns.Tick, string(R.string.watch_pick_chosen), tint = WatchLook.onChosen, modifier = Modifier.size(WatchLook.chipEdge)) } }

/** What can be done with the videos that were chosen; it stands where Watch's bar is. */
@Composable internal fun PickBar(picks: WatchPicks, model: WatchModel, modifier: Modifier = Modifier) { val context = LocalContext.current; var more by remember { mutableStateOf(false) }; var lists by remember { mutableStateOf<List<WatchVideo>?>(null) }; var keeps by remember { mutableStateOf<List<WatchVideo>?>(null) }
    fun with(then: (List<WatchVideo>) -> Unit) { val all = picks.videos.filter { !it.upcoming }; uiHaptic(HapticCue.Confirm); picks.end(); if (all.isNotEmpty()) then(all) }
    if (picks.on) Row(modifier.fillMaxWidth().clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.raised).padding(horizontal = WatchLook.badgePadH).testTag("watch_picks"), Arrangement.spacedBy(WatchLook.badgePadV), Alignment.CenterVertically) {
        WatchRound(WatchSigns.Close, string(R.string.watch_pick_end), "watch_picks_end") { picks.end() }
        Text(quantity(R.plurals.watch_pick_n, picks.count), color = White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("watch_picks_count"))
        WatchRound(WatchSigns.QueueLast, string(R.string.watch_queue_add), "watch_picks_queue") { with { model.queue(it, next = false) } }
        WatchRound(WatchSigns.Save, string(R.string.watch_add_to_list), "watch_picks_save") { lists = picks.videos }
        WatchRound(WatchSigns.Load, string(R.string.keep_add), "watch_picks_keep") { keeps = picks.videos }
        WatchRound(WatchSigns.Dots, string(R.string.more), "watch_picks_more") { more = true } }
    if (more) WatchFloatingMenu(string(R.string.watch_options), { more = false }) { close -> val page = picks.page
        if (page != null && page.videos.any { it.id !in picks }) WatchMenuRow(WatchSigns.Lines, string(R.string.watch_pick_all), "watch_picks_all") { close(); picks.all() }
        WatchMenuRow(WatchSigns.Play, string(R.string.watch_pick_play), "watch_picks_play") { close(); with { model.playLine(it, it.first()) } }
        WatchMenuRow(WatchSigns.QueueNext, string(R.string.watch_queue_next), "watch_picks_next") { close(); with { model.queue(it, next = true) } }
        WatchMenuRow(WatchSigns.Tick, string(R.string.watch_pick_seen), "watch_picks_seen") { close(); with { all -> model.change { callSeen(model.owner, all.map { it.id }, true) }; model.notice(quantity(R.plurals.watch_pick_seen_n, all.size)) } }
        WatchMenuRow(WatchSigns.Share, string(R.string.share), "watch_picks_share") { close(); with { all -> context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, all.joinToString("\n") { "${it.title}\n${shareAddress(it.id, short = it.short)}" }), string(R.string.share))) } }
        if (page?.changes == true) WatchMenuRow(WatchSigns.Close, string(R.string.watch_pick_out), "watch_picks_out") { close(); val gone = picks.videos.map { it.id }.toSet(); picks.end(); page.videos.filter { it.id in gone }.forEach { model.save(page.list, it, false) } } }
    lists?.let { all -> ListsSheet(model, all, string(R.string.watch_add_to_list), { lists = null }) { picks.end() } }
    keeps?.let { all -> KeepManySheet(all, model, { keeps = null }) { picks.end() } } }

/** What of [videos] can be downloaded and is not here yet, at most [high] lines tall. */
internal fun toKeepOf(videos: List<WatchVideo>, high: Int, here: (String) -> Boolean) = videos.filter { !it.live && !it.upcoming && it.id.isNotBlank() && !here(mediaIdOf(it.id)) }.distinctBy { it.id }.map { it.toKeep(high) }
/** Asks how sharp, and downloads all of [videos] into Riff. */
@Composable internal fun KeepManySheet(videos: List<WatchVideo>, model: WatchModel, onClose: () -> Unit, onDone: () -> Unit = {}) { val context = LocalContext.current; val store = remember { KeepStore.get(context) }
    val new = remember(videos) { toKeepOf(videos, 0) { store.of(it)?.state in listOf(KeepState.Done, KeepState.Waiting, KeepState.Running) } }
    WatchPanel(onClose) { Text(if (new.isEmpty()) string(R.string.watch_keep_all_there) else quantity(R.plurals.watch_keep_all_n, new.size), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).testTag("watch_keep_many"))
        if (new.isNotEmpty()) { val usual = firstChoice(model.choices.pick(WatchPick.KeepQuality), KeepCopy.sound(context), KeepCopy.high(context)).lines
            Text(string(if (new.size < videos.size) R.string.watch_keep_all_rest else R.string.watch_keep_all_help), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.card).padding(top = WatchLook.badgePadV, bottom = WatchLook.badgeEdge))
            WatchPick.KeepQuality.answers.filter { it >= 0 }.forEach { high -> WatchChoiceRow(WatchPick.KeepQuality.words(high), high == usual, "watch_keep_many:$high") { uiHaptic(HapticCue.Confirm); onClose(); onDone(); Keeping.add(context, new.map { it.copy(high = high) }); model.notice(quantity(R.plurals.watch_keep_many_began, new.size)) } } }
        Box(Modifier.size(WatchLook.gap)) } }

/** The user's own playlists, one of which takes [videos], or a new one. What a list has already is not put in twice. */
@Composable internal fun ListsSheet(model: WatchModel, videos: List<WatchVideo>, title: String, onClose: () -> Unit, not: String? = null, onDone: () -> Unit = {}) { var names by remember { mutableStateOf(false) }; var asked by remember { mutableStateOf<List<SaveList>?>(null) }; var failed by remember { mutableStateOf(false) }; val later = string(R.string.watch_later); val first = videos.firstOrNull() ?: return
    val here = model.kept(null as List<SaveList>?) { savedIn(model.owner, first.id) }
    if (model.signedIn) LaunchedEffect(first.id) { model.acts.lists(first.id).onSuccess { asked = it }.onFailure { failed = true; model.notice(it.message.orEmpty()) } }
    if (names) return NewList({ names = false }, !model.signedIn) { name, privacy -> onClose(); onDone(); model.newList(name, privacy, videos) }
    val all = (if (model.signedIn) asked else here)?.map { if (it.id == LATER) it.copy(name = later) else it }?.filter { it.id != not }
    WatchPanel(onClose) { Text(title, color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card)); Text(quantity(R.plurals.watch_n_videos, videos.size), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
        if (all == null && !failed) WatchRowsWaiting()
        all?.forEach { one -> WatchMenuRow(if (one.id == LATER) WatchSigns.Clock else WatchSigns.List, one.name, "watch_into:${one.id}") { onClose(); onDone(); model.saveAll(one.id, one.name, videos) } }
        if (all != null || failed) WatchMenuRow(WatchSigns.Plus, string(R.string.watch_new_list), "watch_into_new") { names = true }; Box(Modifier.size(WatchLook.gap)) } }

// ---- lists as a whole

private const val WHOLE_PAGES = 60; private const val AT_ONCE = 50
/** Every video of a list, page after page; what came until then when one of them does not answer. */
internal suspend fun WatchModel.wholeList(id: String): Result<List<WatchVideo>> { if (onPhone(id)) return Result.success(stored(id)); val first = catalog.playlist(id).getOrElse { return Result.failure(it) }; val all = LinkedHashMap<String, WatchVideo>(); first.videos.forEach { all.putIfAbsent(it.id, it) }
    var next = first.next.takeIf { !isMix(id) }; var pages = 1; while (next != null && pages++ < WHOLE_PAGES) { val page = catalog.more(next).getOrElse { return Result.failure(it) }; page.videos.forEach { all.putIfAbsent(it.id, it) }; next = page.next?.takeIf { it != next } }; return Result.success(all.values.toList()) }
/** Puts [videos] into a list, leaving out those it has. */
internal fun WatchModel.saveAll(list: String, name: String, videos: List<WatchVideo>) = inBackground { val has = wholeList(list).getOrElse { notice(it.message.orEmpty()); return@inBackground }.mapTo(HashSet()) { it.id }; val new = videos.filter { isVideoId(it.id) && it.id !in has }.distinctBy { it.id }
    if (new.isEmpty()) { notice(string(R.string.watch_all_in_x, name)); return@inBackground }
    if (onPhone(list)) { val now = System.currentTimeMillis(); withContext(Dispatchers.IO) { new.forEachIndexed { at, one -> store.save(owner, list, one, true, now - at) } } }
    else for (few in new.chunked(AT_ONCE)) { val answer = acts.putIn(list, few.map { it.id }); forget("playlist:$list"); if (answer.isFailure) { notice(answer.exceptionOrNull()?.message.orEmpty()); return@inBackground } }
    notice(string(R.string.watch_added_n_to_x, quantity(R.plurals.watch_n_videos, new.size), name)) }
/** A new list with [videos] in it. */
internal fun WatchModel.newList(name: String, privacy: String, videos: List<WatchVideo>) = inBackground { val all = videos.filter { isVideoId(it.id) }.distinctBy { it.id }
    if (!signedIn) { val id = ON_PHONE + java.util.UUID.randomUUID(); val now = System.currentTimeMillis(); withContext(Dispatchers.IO) { store.makeList(owner, id, name, now); all.forEachIndexed { at, one -> store.save(owner, id, one, true, now - at) } }; notice(string(R.string.watch_list_made_x, name)) }
    else acts.makeList(name, privacy, all.take(AT_ONCE).map { it.id }).onSuccess { id -> forget("playlists"); for (few in all.drop(AT_ONCE).chunked(AT_ONCE)) { val answer = acts.putIn(id, few.map { it.id }); if (answer.isFailure) { notice(answer.exceptionOrNull()?.message.orEmpty()); return@inBackground } }; notice(string(R.string.watch_list_made_x, name)) }.onFailure { notice(it.message.orEmpty()) } }

/** How long [videos] are together, and how much of that is not watched yet; [seen] says how much of each was, of a hundred. */
internal fun listTime(videos: List<WatchVideo>, seen: Map<String, Int>): Pair<Long, Long> { val all = videos.sumOf { it.seconds.toLong() }; val left = videos.sumOf { one -> val part = maxOf(one.watched, seen[one.id] ?: 0).let { if (it >= 90) 100 else it }; one.seconds * (100L - part) / 100 }; return all to left }
@Composable internal fun listTimeWords(videos: List<WatchVideo>, more: Boolean): String { val (all, left) = listTime(videos, LocalWatchPlaces.current); if (all < 60) return ""
    val whole = timeWords(all * 1000) + if (more) "+" else ""; return if (left >= all - 60) string(R.string.watch_list_long_x, whole) else if (left < 60) string(R.string.watch_list_long_done_x, whole) else string(R.string.watch_list_long_left, whole, timeWords(left * 1000)) }
