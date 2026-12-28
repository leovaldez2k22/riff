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
import androidx.compose.foundation.layout.ColumnScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** What can be done with a whole playlist, from the three dots on its page. */
@Composable internal fun ListMenu(id: String, name: String, model: WatchModel, videos: List<WatchVideo>, more: Boolean, onGone: () -> Unit) { val picks = LocalPicks.current; var sheet by remember { mutableStateOf<Pair<Boolean, List<WatchVideo>>?>(null) }; var loads by remember { mutableStateOf(false) }; val scope = rememberCoroutineScope()
    // A long list comes in parts: what is done with all of it waits for the last one.
    fun whole(then: (List<WatchVideo>) -> Unit) { if (!more) return then(videos); loads = true; scope.launch { model.wholeList(id).onSuccess(then).onFailure { model.notice(it.message.orEmpty()); onGone() } } }
    val now = sheet; if (now != null) { if (now.first) KeepManySheet(now.second, model, onGone) else ListsSheet(model, now.second, string(R.string.watch_copy_list), onGone, not = id); return }
    if (loads) return WatchPanel(onGone) { Text(string(R.string.watch_list_loads), color = White, style = WatchLook.name, modifier = Modifier.padding(WatchLook.card).testTag("watch_list_loads")) }
    WatchFloatingMenu(name, { if (sheet == null && !loads) onGone() }) { close ->
        if (picks != null) WatchMenuRow(WatchSigns.Tick, string(R.string.watch_pick_several), "watch_list_pick") { close(); picks.begin(null) }
        WatchMenuRow(WatchSigns.Load, string(R.string.watch_keep_list), "watch_list_load") { whole { sheet = true to it } }
        WatchMenuRow(WatchSigns.Copy, string(R.string.watch_copy_list), "watch_list_copy") { whole { sheet = false to it } }
        WatchMenuRow(WatchSigns.QueueNext, string(R.string.watch_you_next), "watch_list_queue_next") { whole { model.queue(it.filter { one -> !one.upcoming }, true); onGone() } }
        WatchMenuRow(WatchSigns.QueueLast, string(R.string.watch_you_last), "watch_list_queue_last") { whole { model.queue(it.filter { one -> !one.upcoming }, false); onGone() } } } }

/** What of a list is no longer to be watched: those that only come when YouTube is asked for its hidden videos too, and those that have no length, channel or beginning. */
internal fun lostOf(shown: List<ListRow>, all: List<ListRow>): List<ListRow> { val known = shown.mapTo(HashSet()) { it.key }; return all.filter { it.key !in known || it.video.seconds == 0 && it.video.channel.isBlank() && !it.video.live && !it.video.upcoming } }
/** What stands in a list again, without the first of each. */
internal fun doublesOf(rows: List<ListRow>): List<ListRow> { val seen = HashSet<String>(); return rows.filterNot { seen.add(it.video.id) } }
/** What YouTube wants to hear so that a list names its hidden videos as well. */
internal const val WITH_LOST = "wgYCCAA="; private const val ASKED_AT_ONCE = 6
/** The phone's own lists: each video is asked for by itself. One that nobody answered for counts as there. */
internal suspend fun lostHere(rows: List<ListRow>, there: suspend (String) -> Boolean?): List<ListRow> = coroutineScope { rows.filter { isVideoId(it.video.id) }.chunked(ASKED_AT_ONCE).flatMap { few -> few.map { row -> async { row to there(row.video.id) } }.awaitAll() }.filter { it.second == false }.map { it.first } }

/** Finds what is double or gone in a list of the user's, and asks before it is taken out. */
@Composable internal fun ColumnScope.TidyRows(edit: ListEdit, phone: Boolean) { var found by remember { mutableStateOf<Pair<Boolean, List<ListRow>>?>(null) }; var looks by remember { mutableStateOf(false) }
    if (!phone) WatchMenuRow(WatchSigns.Copy, string(R.string.watch_find_doubles), "watch_find_doubles") { looks = true; edit.doubles { looks = false; found = true to it } }
    WatchMenuRow(WatchSigns.NotThis, string(R.string.watch_find_lost), "watch_find_lost", if (looks) string(R.string.watch_looking) else "") { looks = true; edit.lost { looks = false; found = false to it } }
    found?.let { (double, rows) -> val none = rows.isEmpty(); val close = { found = null }
        if (none) WatchPanel(close) { Text(string(if (double) R.string.watch_doubles_none else R.string.watch_lost_none), color = White, style = WatchLook.name, modifier = Modifier.padding(WatchLook.card).testTag("watch_tidy_none")) }
        else Sure(quantity(if (double) R.plurals.watch_doubles_n else R.plurals.watch_lost_n, rows.size), WatchSigns.Bin, string(R.string.watch_tidy_out), "watch_tidy", close) { close(); edit.remove(rows) } } }
