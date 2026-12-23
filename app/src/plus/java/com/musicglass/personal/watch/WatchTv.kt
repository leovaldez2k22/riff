package com.musicglass.personal.watch

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.hapticClick
import com.musicglass.personal.jellyfin.JellyfinAccounts
import com.musicglass.personal.jellyfin.JellyfinChannel
import com.musicglass.personal.jellyfin.JellyfinException
import com.musicglass.personal.jellyfin.JellyfinId
import com.musicglass.personal.jellyfin.JellyfinLive
import com.musicglass.personal.jellyfin.JellyfinPage
import com.musicglass.personal.jellyfin.JellyfinParts
import com.musicglass.personal.jellyfin.JellyfinProgram
import com.musicglass.personal.jellyfin.said
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The live TV of the server in use; null while none is signed in to. */
@Composable internal fun serverTv(): JellyfinLive? { val context = LocalContext.current; val account = remember(context) { JellyfinAccounts.get(context) }.active?.takeIf { it.token != null } ?: return null
    return remember(account) { JellyfinLive(JellyfinAccounts.api(context), account) } }

internal fun JellyfinChannel.asVideo() = WatchVideo(id, name, channel = now?.title.orEmpty(), live = true)
private fun hours(context: Context, program: JellyfinProgram) = DateFormat.getTimeFormat(context).let { "${it.format(Date(program.startMs))} – ${it.format(Date(program.endMs))}" }
/** The time, moving on twice a minute while it is shown. */
@Composable private fun now(): Long { var now by remember { mutableLongStateOf(System.currentTimeMillis()) }; LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }; return now }

/** The channels, each with what it shows now. They are read again when a programme ends. */
@Composable internal fun rememberChannels(tv: JellyfinLive?): JellyfinParts<JellyfinChannel>? { if (tv == null) return null
    var turn by remember(tv) { mutableStateOf(0) }; val list = remember(tv) { mutableStateOf(JellyfinParts { tv.channels().let { JellyfinPage(it, 0) } }) }
    LaunchedEffect(tv, turn) { val next = if (turn == 0) list.value else JellyfinParts { tv.channels().let { JellyfinPage(it, 0) } }; if (next.items == null) next.more(); if (next.items != null) list.value = next
        val ends = next.items.orEmpty().mapNotNull { it.now?.endMs }.filter { it > System.currentTimeMillis() }.minOrNull() ?: return@LaunchedEffect; delay((ends - System.currentTimeMillis()).coerceAtLeast(20_000) + 2_000); turn++ }
    return list.value }

@Composable private fun Logo(channel: JellyfinChannel, modifier: Modifier) = Box(modifier.clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.slot), contentAlignment = Alignment.Center) {
    if (channel.picture) coil3.compose.AsyncImage(watchPicture(channel.id, large = false), null, Modifier.fillMaxSize().padding(WatchLook.gap), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
    else Text(channel.number.ifEmpty { channel.name.take(1) }, color = White, style = WatchLook.title)
}
@Composable private fun Gone(part: Float, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(WatchLook.line).background(Color.White.copy(alpha = .25f))) { Box(Modifier.fillMaxWidth(part).height(WatchLook.line).background(WatchLook.accent)) }

/** The channels as a row on the server's page. */
internal fun LazyListScope.tvShelf(channels: List<JellyfinChannel>, model: WatchModel, nav: WatchNav) { if (channels.isEmpty()) return
    item("server_tv") { val now = now(); WatchHeading(string(R.string.jf_tv), "server_tv") { nav.open(WatchRoute.Server("tv")) }
        LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), modifier = Modifier.padding(bottom = WatchLook.under)) { items(channels, { it.id }) { one ->
            Column(Modifier.width(WatchLook.rowPicture).clickable(role = Role.Button, onClick = hapticClick { model.play(one.asVideo()) }).semantics(mergeDescendants = true) { contentDescription = "${one.name}, ${one.now?.title.orEmpty()}" }.testTag("server_channel")) {
                Box(Modifier.fillMaxWidth().aspectRatio(WIDE).clip(RoundedCornerShape(WatchLook.rowCorner))) { Logo(one, Modifier.fillMaxSize()); one.now?.let { Gone(it.part(now), Modifier.align(Alignment.BottomStart)) } }
                Text(one.name, color = White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = WatchLook.gap)); Text(one.now?.title.orEmpty(), color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) } } } } }

/** Every channel, what it shows now, and its guide. */
@Composable internal fun WatchTvPage(model: WatchModel, nav: WatchNav, padding: PaddingValues) { val tv = serverTv(); val list = rememberChannels(tv); val scope = rememberCoroutineScope(); val now = now(); val context = LocalContext.current
    val timers = remember(tv) { JellyfinParts { tv!!.timers().let { JellyfinPage(it, 0) } } }; if (tv != null) LaunchedEffect(timers) { if (timers.items == null) timers.more() }
    WatchGround(null) { LazyColumn(Modifier.fillMaxSize().testTag("watch_tv"), contentPadding = padding) {
        item("top") { WatchTop(string(R.string.jf_tv), "watch_server_title", nav::back) }
        if (list == null) { item("none") { ContentEmpty(string(R.string.jf_signed_out), Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
        items(list.items.orEmpty(), { it.id }) { one -> Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = hapticClick { model.play(one.asVideo()) }).padding(start = WatchLook.edge, top = WatchLook.gap, bottom = WatchLook.gap).testTag("server_channel"), verticalAlignment = Alignment.CenterVertically) {
            Logo(one, Modifier.width(WatchLook.poster).aspectRatio(WIDE))
            Column(Modifier.weight(1f).padding(start = WatchLook.badgeEdge)) { Text(one.name, color = White, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                one.now?.let { Text(it.title, color = WatchLook.dim, style = WatchLook.body, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(hours(context, it), color = WatchLook.dim, style = WatchLook.small); Gone(it.part(now), Modifier.padding(top = WatchLook.badgePadV)) } }
            WatchRound(Icons.AutoMirrored.Rounded.ListAlt, string(R.string.jf_guide_x, one.name), "server_guide", Modifier.padding(horizontal = WatchLook.gap)) { nav.open(WatchRoute.Server("channel", one.id, one.name)) } } }
        when { list.trouble != null -> item("state") { ContentProblem(string(list.trouble!!), { scope.launch { list.more() } }, Modifier.padding(horizontal = WatchLook.edge)) }
            list.items == null -> item("state") { WatchRowsWaiting() }
            list.items!!.isEmpty() -> item("state") { ContentEmpty(string(R.string.jf_no_tv), Modifier.padding(horizontal = WatchLook.edge)) } }
        val planned = timers.items.orEmpty(); if (planned.isNotEmpty()) { item("planned") { WatchHeading(string(R.string.jf_planned), "server_planned") }
            items(planned, { it.id }) { one -> Line(one.title, "${day(context, one.startMs, now)} · ${DateFormat.getTimeFormat(context).format(Date(one.startMs))} · ${one.channel}", one.running, null, Icons.Rounded.Close, string(R.string.jf_unrecord)) { act(scope, model, R.string.jf_unrecorded, { tv!!.unrecord(one.id) }) { timers.again() } } } }
    } }
}

private fun day(context: Context, at: Long, now: Long): String = if (DateUtils.isToday(at)) string(R.string.jf_today) else DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL)
private fun act(scope: CoroutineScope, model: WatchModel, done: Int, work: () -> Unit, then: suspend () -> Unit) { scope.launch {
    val trouble = withContext(Dispatchers.IO) { try { work(); null } catch (e: JellyfinException) { e.trouble } }
    if (trouble == null) { uiHaptic(HapticCue.Confirm); model.notice(string(done)); then() } else { uiHaptic(HapticCue.Reject); model.notice(string(if (trouble == com.musicglass.personal.jellyfin.JellyfinTrouble.Failed) R.string.jf_would_not else trouble.said())) } } }

/** A programme, and the button to record it or not. */
@Composable private fun Line(title: String, under: String, on: Boolean, part: Float?, icon: androidx.compose.ui.graphics.vector.ImageVector, does: String, about: String = "", onDo: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = WatchLook.edge, end = WatchLook.gap, top = WatchLook.badgePadV, bottom = WatchLook.badgePadV).testTag("server_program"), verticalAlignment = Alignment.CenterVertically) {
    var whole by remember(title, under) { mutableStateOf(false) }
    Column(Modifier.weight(1f).clickable(enabled = about.isNotEmpty()) { whole = !whole }) { Text(title, color = White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(under, color = if (on) WatchLook.accent else WatchLook.dim, style = WatchLook.small)
        if (about.isNotEmpty()) Text(about, color = WatchLook.dim, style = WatchLook.small, maxLines = if (whole) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
        if (part != null) Gone(part, Modifier.padding(top = WatchLook.badgePadV)) }
    Box(Modifier.size(WatchLook.touch).clip(androidx.compose.foundation.shape.CircleShape).clickable(role = Role.Button, onClickLabel = does, onClick = hapticClick(onDo)).semantics { contentDescription = "$does, $title" }.testTag("server_record"), contentAlignment = Alignment.Center) { Icon(icon, null, tint = if (on) WatchLook.accent else if (icon == Icons.Rounded.FiberManualRecord) WatchLook.record else White, modifier = Modifier.size(WatchLook.menuIcon)) }
}

/** What [channel] shows, now and later. Used on its own page and under the picture while it plays. */
@Composable internal fun ChannelGuide(channel: String, model: WatchModel, most: Int = Int.MAX_VALUE) { val tv = serverTv() ?: return; val id = JellyfinId.of(channel)?.item ?: return; val scope = rememberCoroutineScope(); val context = LocalContext.current; val now = now()
    val list = remember(tv, id) { JellyfinParts { tv.programs(id, System.currentTimeMillis()).let { JellyfinPage(it, 0) } } }; LaunchedEffect(list) { if (list.items == null) list.more() }
    Column(Modifier.fillMaxWidth().testTag("server_guide_list")) {
        val coming = list.items.orEmpty().filter { it.endMs > now }.take(most); var before = ""
        coming.forEach { one -> val day = day(context, one.startMs, now); if (day != before && one.startMs > now) { if (before.isNotEmpty() || day != string(R.string.jf_today)) Text(day, color = White, style = WatchLook.heading, modifier = Modifier.padding(start = WatchLook.edge, top = WatchLook.badgeEdge).semantics { heading() }); before = day }
            val planned = one.timer != null
            Line(one.title, hours(context, one) + if (planned) " · " + string(R.string.jf_will_record) else "", planned, if (one.startMs <= now) one.part(now) else null, if (planned) Icons.Rounded.Close else Icons.Rounded.FiberManualRecord, string(if (planned) R.string.jf_unrecord else R.string.jf_record), one.about) {
                act(scope, model, if (planned) R.string.jf_unrecorded else R.string.jf_recorded, { if (planned) tv.unrecord(one.timer!!) else tv.record(one.id) }) { list.again() } } }
        when { list.trouble != null && list.items == null -> ContentProblem(string(list.trouble!!), { scope.launch { list.more() } }, Modifier.padding(horizontal = WatchLook.edge)); list.items == null -> WatchRowsWaiting(3)
            coming.isEmpty() -> ContentEmpty(string(R.string.jf_no_guide), Modifier.padding(horizontal = WatchLook.edge)) }
    }
}
@Composable internal fun WatchChannelPage(route: WatchRoute.Server, model: WatchModel, nav: WatchNav, padding: PaddingValues) = WatchGround(null) { LazyColumn(Modifier.fillMaxSize().testTag("watch_channel_guide"), contentPadding = padding) {
    item("top") { WatchTop(route.title, "watch_server_title", nav::back) }; item("play") { Row(Modifier.heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.edge)) { ServerPress(string(R.string.jf_watch_now)) { model.play(WatchVideo(route.id, route.title, live = true)) } } }
    item("guide") { ChannelGuide(route.id, model) } } }
