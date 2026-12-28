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
import com.musicglass.personal.keep.KeepCopy
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.Keeping
import com.musicglass.personal.mediaIdOf
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Which of a channel's [uploads] are to be downloaded: what came since it was asked for and was not taken before, the newest few. */
internal fun toFetch(uploads: List<Upload>, since: Long, taken: Set<String>): List<Upload> = uploads.filter { it.at >= since && it.id !in taken && !it.short }.sortedByDescending { it.at }.take(FETCH_AT_ONCE)
private const val FETCH_AT_ONCE = 3; private const val TAKEN_KEPT = 60; private const val LATER_MOST = 25

/** Downloads by itself: the new videos of the channels it was asked for, and Watch later. The rules of downloads (Wi-Fi, hours, charging) count for these as for all. */
internal class KeepNew(private val context: Context, private val store: WatchStore, private val owner: String, private val catalog: WatchCatalog) { private val choices = WatchChoices(context)
    suspend fun run() { channels(); later(); over() }
    private suspend fun over() { val days = choices.pick(WatchPick.KeepDays); if (days == 0) return; val here = KeepStore.get(context); here.settled(); val gone = seenOff(here.all.value, store.places(owner), System.currentTimeMillis(), days); if (gone.isNotEmpty()) Keeping.remove(context, gone.map { it.id }) }
    private fun high() = KeepCopy.high(context) ?: 720
    private suspend fun channels() { for (one in store.things(owner, ThingKind.Fetch)) { val since = one.body["since"].long ?: one.at; val taken = one.body["taken"].list.mapNotNull { it.string }; val name = one.body["name"].string.orEmpty()
        val found = WatchExtras.shared.uploads(Bell(one.id, name, null, owner, since)); if (found is Look.Refused) return; val new = toFetch((found as? Look.Found)?.uploads.orEmpty(), since, taken.toSet()).filter { WatchExtras.shared.kindOf(it.id) == UploadKind.Video }; if (new.isEmpty()) continue
        Keeping.add(context, new.map { WatchVideo(it.id, it.title, name, one.id).toKeep(high()) }); store.keep(owner, fetchThing(one.id, name, since, new.map { it.id } + taken).copy(at = one.at)) } }
    /** Only what it brought itself does it take away again, once that has left the list. */
    private suspend fun later() { if (!choices.on(WatchSwitch.LaterKept)) return; val list = (if (catalog.signedIn) catalog.playlist(LATER).getOrNull()?.videos ?: return else store.inList(owner, LATER)).filter { !it.live && !it.upcoming && it.id.isNotBlank() }.take(LATER_MOST); val here = KeepStore.get(context)
        val own = choices.laterKept; val gone = own - list.mapTo(HashSet()) { it.id }; if (gone.isNotEmpty()) Keeping.remove(context, gone.map(::mediaIdOf))
        val new = list.filter { here.of(mediaIdOf(it.id)) == null && it.id !in own }; if (new.isNotEmpty()) Keeping.add(context, new.map { it.toKeep(high()) }); choices.laterKept = (own - gone) + new.map { it.id } } }
internal fun fetchThing(id: String, name: String, since: Long, taken: List<String>) = Thing(ThingKind.Fetch, id, buildJsonObject { put("name", name); put("since", since); put("taken", buildJsonArray { taken.take(TAKEN_KEPT).forEach { add(JsonPrimitive(it)) } }) }, since)

/** Whether a channel's new videos are downloaded, in its menu. */
@Composable internal fun ColumnScope.DailyFetchRow(channel: WatchChannel, model: WatchModel, close: () -> Unit) { val on = model.kept(false) { thing(model.owner, ThingKind.Fetch, channel.id) != null }; val context = LocalContext.current
    WatchMenuRow(WatchSigns.Load, string(R.string.watch_fetch), "watch_channel_menu_fetch", string(if (on) R.string.watch_on else R.string.watch_off)) { close(); val now = System.currentTimeMillis(); model.inBackground { withContext(Dispatchers.IO) { if (on) model.store.drop(model.owner, ThingKind.Fetch, channel.id) else model.store.keep(model.owner, fetchThing(channel.id, channel.name, now, emptyList())) }; WatchDaily.plan(context); model.notice(string(if (on) R.string.watch_fetch_off_x else R.string.watch_fetch_on_x, channel.name)) } } }
