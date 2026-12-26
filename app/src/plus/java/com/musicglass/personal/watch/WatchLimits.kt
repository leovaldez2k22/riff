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
import java.time.LocalDate
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What was watched of one channel on one day. */
internal data class SpentOn(val day: Long, val channel: String, val name: String, val ms: Long)
internal fun WatchStore.spent(scope: String, from: Long): List<SpentOn> = things(scope, ThingKind.Spent).mapNotNull { SpentOn(it.id.substringBefore('|').toLongOrNull()?.takeIf { day -> day >= from } ?: return@mapNotNull null, it.id.substringAfter('|'), it.body["name"].string.orEmpty(), it.body["ms"].long ?: 0L) }
/** Counts while something plays and writes it down now and then: every write makes the lists on the screen look again. */
internal class SpentClock(private val write: (SpentOn) -> Unit, private val day: () -> Long = { LocalDate.now().toEpochDay() }) { private var open: SpentOn? = null
    /** Not yet written. */
    fun pending(channel: String): Long = open?.takeIf { it.channel == channel && it.day == day() }?.ms ?: 0L
    fun add(channel: String, name: String, ms: Long) { val now = open; if (now != null && (now.channel != channel || now.day != day())) flush(); val was = open; open = SpentOn(day(), channel, name.ifBlank { was?.name.orEmpty() }, (was?.ms ?: 0L) + ms); if (open!!.ms >= WRITE_MS) flush() }
    fun flush() { open?.let(write); open = null }
    private companion object { const val WRITE_MS = 60_000L } }
/** Adds [one] to what the day had already; what is over a year old goes. */
internal fun WatchStore.addSpent(scope: String, one: SpentOn) { val id = "${one.day}|${one.channel}"; val before = thing(scope, ThingKind.Spent, id); keep(scope, Thing(ThingKind.Spent, id, buildJsonObject { put("name", one.name.ifBlank { before?.body?.get("name").string.orEmpty() }); put("ms", one.ms + (before?.body?.get("ms").long ?: 0L)) }, System.currentTimeMillis()))
    if (before == null) things(scope, ThingKind.Spent).filter { (it.id.substringBefore('|').toLongOrNull() ?: 0L) < one.day - SPENT_DAYS }.forEach { drop(scope, ThingKind.Spent, it.id) } }
private const val SPENT_DAYS = 400L
/** All Shorts together count as one, whoever made them. */
internal const val SHORTS_SPENT = "shorts"

/** So much of something a day: a channel, a group of channels, or Shorts. */
internal data class DayLimit(val of: String, val name: String, val minutes: Int) { fun thing() = Thing(ThingKind.Limit, of, buildJsonObject { put("name", name); put("minutes", minutes) }, System.currentTimeMillis())
    companion object { fun of(thing: Thing) = DayLimit(thing.id, thing.body["name"].string.orEmpty(), thing.body["minutes"].long?.toInt() ?: 0) } }
/** The limit that what plays has reached: its channel's own, or that of a group it is in. [spent] is of today. */
internal fun limitReached(channel: String, limits: List<DayLimit>, circles: List<Circle>, spent: Map<String, Long>): DayLimit? = limits.firstOrNull { limit -> val those = if (limit.of == channel) listOf(channel) else circles.firstOrNull { it.id == limit.of }?.channels?.map { it.id }?.takeIf { channel in it } ?: return@firstOrNull false
    limit.minutes > 0 && those.sumOf { spent[it] ?: 0L } >= limit.minutes * 60_000L }

internal val LIMITS = listOf(0, 10, 15, 30, 45, 60, 90, 120, 180)
@Composable internal fun ColumnScope.LimitRow(channel: WatchChannel, model: WatchModel, close: () -> Unit) { val now = model.kept(0) { thing(model.owner, ThingKind.Limit, channel.id)?.let(DayLimit::of)?.minutes ?: 0 }
    WatchMenuRow(WatchSigns.Clock, string(R.string.watch_limit), "watch_channel_menu_limit", if (now == 0) string(R.string.watch_off) else quantity(R.plurals.watch_focus_minutes, now)) { close(); model.limits = channel.id to channel.name } }
@Composable internal fun LimitSheet(of: String, name: String, model: WatchModel, onGone: () -> Unit) { val now = model.kept(0) { thing(model.owner, ThingKind.Limit, of)?.let(DayLimit::of)?.minutes ?: 0 }
    WatchPanel(onGone, full = true) { Text(string(R.string.watch_limit_x, name), color = White, style = WatchLook.page, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = WatchLook.card)); Text(string(R.string.watch_limit_help), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap))
        LIMITS.forEach { long -> WatchChoiceRow(if (long == 0) string(R.string.watch_off) else quantity(R.plurals.watch_focus_minutes, long), now == long, "watch_limit:$long") { onGone(); model.change { if (long == 0) drop(model.owner, ThingKind.Limit, of) else keep(model.owner, DayLimit(of, name, long).thing()) } } }; Box(Modifier.size(WatchLook.gap)) } }

/** What the time that passes now belongs to: Shorts, or the channel of the video. */
internal fun WatchModel.spentOn(): Pair<String, String>? = if (shortPlays) SHORTS_SPENT to "" else video?.let { now -> now.channelId?.let { it to now.channel } }
/** The limit that is reached now; [pending] is not written down yet, and [more] are minutes that were added today. */
internal suspend fun WatchModel.limitNow(of: String, pending: Long, more: Map<String, Int>): DayLimit? { val shorts = choices.pick(WatchPick.ShortsDay).takeIf { it > 0 }?.let { DayLimit(SHORTS_SPENT, string(R.string.watch_shorts), it) }
    return withContext(Dispatchers.IO) { val limits = (store.things(owner, ThingKind.Limit).map(DayLimit::of) + listOfNotNull(shorts)).map { it.copy(minutes = it.minutes + (more[it.of] ?: 0)) }; if (limits.isEmpty()) null else { val today = LocalDate.now().toEpochDay()
        val spent = store.spent(owner, today).groupBy { it.channel }.mapValues { (_, all) -> all.sumOf { it.ms } }.toMutableMap(); spent[of] = (spent[of] ?: 0L) + pending; limitReached(of, limits, store.circles(owner), spent) } } }

@Composable internal fun LimitReached(limit: DayLimit, onDone: () -> Unit, onMore: () -> Unit) = WatchPanel(onDone, full = true) { Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.inset).padding(bottom = WatchLook.inset).testTag("watch_limit_reached"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
    RestScene(false); Text(string(R.string.watch_limit_reached), color = White, style = WatchLook.heading); Text(string(R.string.watch_limit_reached_x, limit.name), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(bottom = WatchLook.gap))
    Choice(string(R.string.watch_break_done), "watch_limit_done", WatchLook.chosen, WatchLook.onChosen, onDone); Choice(string(R.string.watch_limit_more), "watch_limit_more", WatchLook.pill, White, onMore) } }
