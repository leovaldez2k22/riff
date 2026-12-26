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
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A group of channels with a feed of its own. */
internal data class Circle(val id: String, val name: String, val channels: List<WatchChannel>) {
    fun body(): JsonObject = buildJsonObject { put("name", name); put("channels", buildJsonArray { channels.forEach { add(buildJsonObject { put("id", it.id); put("name", it.name); it.avatar?.let { face -> put("face", face) } }) } }) }
    fun with(channel: WatchChannel, on: Boolean) = copy(channels = channels.filter { it.id != channel.id } + if (on) listOf(channel) else emptyList())
    companion object { fun of(thing: Thing) = Circle(thing.id, thing.body["name"].string.orEmpty(), thing.body["channels"].list.mapNotNull { WatchChannel(it["id"].string ?: return@mapNotNull null, it["name"].string.orEmpty(), it["face"].string) }) } }
internal fun WatchStore.circles(scope: String): List<Circle> = things(scope, ThingKind.Group).sortedBy { it.at }.map(Circle::of)
internal fun WatchModel.keepCircle(circle: Circle) = change { val at = thing(owner, ThingKind.Group, circle.id)?.at ?: System.currentTimeMillis(); keep(owner, Thing(ThingKind.Group, circle.id, circle.body(), at)) }
internal fun newCircle(name: String, channels: List<WatchChannel> = emptyList()) = Circle("g" + System.currentTimeMillis().toString(36), name.trim(), channels)

/** Which of [channels] stand first: those that were pinned, in the order they were. */
internal fun pinnedFirst(channels: List<WatchChannel>, pins: List<String>): List<WatchChannel> { if (pins.isEmpty()) return channels; val by = channels.associateBy { it.id }; return pins.mapNotNull(by::get) + channels.filter { it.id !in pins } }
@Composable internal fun WatchModel.pins(): List<String> = kept(emptyList()) { things(owner, ThingKind.Pin).sortedBy { it.at }.map { it.id } }

/** What a list of the newest videos is narrowed to. [length]: 0 any, 1 under four minutes, 2 up to twenty, 3 longer. */
internal data class SubsNarrow(val length: Int = 0, val words: String = "") {
    val any get() = length != 0 || words.isNotBlank()
    fun keeps(video: WatchVideo): Boolean { val long = when (length) { 0 -> true; 1 -> video.seconds in 1 until 240; 2 -> video.seconds in 240..1200; else -> video.seconds > 1200 }
        val sought = words.split(',').map { it.trim() }.filter { it.isNotEmpty() }; return long && (sought.isEmpty() || sought.any { video.title.contains(it, true) || video.channel.contains(it, true) }) } }
internal val NARROW_LENGTHS = listOf(R.string.watch_any, R.string.watch_short_length, R.string.watch_middle_length, R.string.watch_long_length)

/** Videos that were called watched without playing them. They lie apart from the history, which stays true. */
internal const val SEEN_ALL = "all"; private const val SEEN_MOST = 3_000
internal fun WatchStore.calledSeen(scope: String): List<String> = thing(scope, ThingKind.Seen, SEEN_ALL)?.body?.get("ids").list.mapNotNull { it.string }
internal fun WatchStore.callSeen(scope: String, ids: List<String>, on: Boolean) { val left = calledSeen(scope).filter { it !in ids }; val all = if (on) ids + left else left
    keep(scope, Thing(ThingKind.Seen, SEEN_ALL, buildJsonObject { put("ids", buildJsonArray { all.take(SEEN_MOST).forEach { add(JsonPrimitive(it)) } }) }, System.currentTimeMillis())) }

/** What holding a channel offers. */
@Composable internal fun ChannelMenu(channel: WatchChannel, model: WatchModel, nav: WatchNav, onGone: () -> Unit) { val pinned = channel.id in model.pins(); var sheet by remember { mutableStateOf(0) }; val note = model.kept("") { thing(model.owner, ThingKind.Note, channel.id)?.body?.get("note").string.orEmpty() }
    when (sheet) { 0 -> WatchFloatingMenu(channel.name, { if (sheet == 0) onGone() }) { close ->
            WatchMenuRow(WatchSigns.Account, string(R.string.watch_open_channel), "watch_channel_menu_open") { close(); nav.open(WatchRoute.Channel(channel.id, channel.name)) }
            WatchMenuRow(WatchSigns.Pin, string(if (pinned) R.string.watch_unpin else R.string.watch_pin), "watch_channel_menu_pin") { close(); model.change { if (pinned) drop(model.owner, ThingKind.Pin, channel.id) else keep(model.owner, Thing(ThingKind.Pin, channel.id, buildJsonObject { put("name", channel.name) }, System.currentTimeMillis())) } }
            WatchMenuRow(WatchSigns.People, string(R.string.watch_groups), "watch_channel_menu_groups") { sheet = 1 }
            WatchMenuRow(WatchSigns.Pencil, string(if (note.isEmpty()) R.string.watch_note_add else R.string.watch_note_change), "watch_channel_menu_note") { sheet = 2 }
            DailyFetchRow(channel, model, close); LimitRow(channel, model, close); KidRow(channel, model, close) }
        1 -> CirclesSheet(channel, model, onGone)
        else -> NoteEditor(channel, note, model, onGone) } }
@Composable internal fun NoteEditor(channel: WatchChannel, note: String, model: WatchModel, onGone: () -> Unit) = EditWords(channel.name, note, 1_000, needed = false, tag = "watch_note_edit", onClose = onGone, hint = string(R.string.watch_note_hint)) { text -> onGone()
    model.change { if (text.isBlank()) drop(model.owner, ThingKind.Note, channel.id) else keep(model.owner, Thing(ThingKind.Note, channel.id, buildJsonObject { put("note", text); put("name", channel.name) }, System.currentTimeMillis())) } }
/** What was written about a channel, on its page: only here to be seen. */
@Composable internal fun ChannelNote(channel: WatchChannel, model: WatchModel) { val note = model.kept("") { thing(model.owner, ThingKind.Note, channel.id)?.body?.get("note").string.orEmpty() }; var edits by remember { mutableStateOf(false) }
    if (note.isNotEmpty()) Row(Modifier.fillMaxWidth().watchPane(WatchLook.rowCorner).clickable(onClickLabel = string(R.string.watch_note_change), role = Role.Button) { uiHaptic(); edits = true }.padding(WatchLook.badgeEdge).testTag("watch_channel_note"), Arrangement.spacedBy(WatchLook.gap)) { Icon(WatchSigns.Pencil, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.card)); Text(note, color = White.copy(alpha = .9f), style = WatchLook.body) }
    if (edits) NoteEditor(channel, note, model) { edits = false } }

/** Which groups a channel belongs to, and a new one. */
@Composable private fun CirclesSheet(channel: WatchChannel, model: WatchModel, onGone: () -> Unit) { val all = model.kept(emptyList()) { circles(model.owner) }; var names by remember { mutableStateOf(false) }
    if (names) { EditWords(string(R.string.watch_group_new), "", 40, needed = true, tag = "watch_group_name", onClose = onGone, hint = string(R.string.watch_group_hint)) { names = false; model.keepCircle(newCircle(it, listOf(channel))) }; return }
    WatchPanel(onGone) { Text(string(R.string.watch_groups_of_x, channel.name), color = White, style = WatchLook.page, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = WatchLook.card))
        all.forEach { one -> val on = one.channels.any { it.id == channel.id }; SetTurn(one.name, quantity(R.plurals.watch_n_channels, one.channels.size), on, true, "watch_group_has:${one.id}") { model.keepCircle(one.with(channel, it)) } }
        WatchMenuRow(WatchSigns.Plus, string(R.string.watch_group_new), "watch_group_new") { names = true }; Box(Modifier.size(WatchLook.gap)) } }

/** Every group, and who is in one. */
@Composable internal fun WatchGroupsScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) { val list = rememberLazyListState(); val all = model.kept(emptyList()) { circles(model.owner) }; var open by rememberSaveable { mutableStateOf<String?>(null) }; val followed = followedChannels(model).orEmpty(); var names by remember { mutableStateOf<Circle?>(null) }; var fresh by remember { mutableStateOf(false) }; var sure by remember { mutableStateOf<Circle?>(null) }
    val one = all.firstOrNull { it.id == open }; com.musicglass.personal.RiffBackHandler(one != null, com.musicglass.personal.LocalMotionPolicy.current.reduced) { open = null }
    if (fresh) EditWords(string(R.string.watch_group_new), "", 40, needed = true, tag = "watch_group_name", onClose = { fresh = false }, hint = string(R.string.watch_group_hint)) { fresh = false; newCircle(it).let { made -> model.keepCircle(made); open = made.id } }
    names?.let { was -> EditWords(string(R.string.watch_group_rename), was.name, 40, needed = true, tag = "watch_group_rename", onClose = { names = null }) { names = null; model.keepCircle(was.copy(name = it)) } }
    sure?.let { gone -> Sure(string(R.string.watch_group_delete_x, gone.name), WatchSigns.Bin, string(R.string.delete), "watch_group_delete", { sure = null }) { sure = null; open = null; model.change { drop(model.owner, ThingKind.Group, gone.id) } } }
    UnderBars(list, padding, stays = true, bars = { WatchTop(one?.name ?: string(R.string.watch_groups), "watch_groups_top", { if (one != null) open = null else nav.back() }) { if (one == null) WatchRound(WatchSigns.Plus, string(R.string.watch_group_new), "watch_groups_new") { fresh = true } else { WatchRound(WatchSigns.Pencil, string(R.string.watch_group_rename), "watch_group_pencil") { names = one }; WatchRound(WatchSigns.Bin, string(R.string.delete), "watch_group_bin") { sure = one } } } }) { under ->
        LazyColumn(Modifier.fillMaxSize().testTag("watch_groups"), list, under) {
            if (one == null) { if (all.isEmpty()) item("none") { Column(Modifier.padding(horizontal = WatchLook.edge), Arrangement.spacedBy(WatchLook.edge)) { ContentEmpty(string(R.string.watch_groups_none)); PillAction(WatchSigns.Plus, string(R.string.watch_group_new), "watch_groups_first", light = true) { fresh = true } } }
                items(all, { it.id }) { group -> Row(Modifier.fillMaxWidth().then(arrives()).clickable(role = Role.Button) { uiHaptic(); open = group.id }.heightIn(min = WatchLook.menuRow).padding(horizontal = WatchLook.edge).testTag("watch_group:${group.id}"), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) {
                    Icon(WatchSigns.People, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon)); Column(Modifier.weight(1f)) { Text(group.name, color = White, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(quantity(R.plurals.watch_n_channels, group.channels.size), color = WatchLook.dim, style = WatchLook.small) }
                    group.channels.take(3).forEach { WatchFace(it.avatar, "", WatchLook.menuIcon) } } } }
            else { val ids = one.channels.mapTo(HashSet()) { it.id }; items((one.channels + followed).distinctBy { it.id }, { "m:${it.id}" }) { who -> val on = who.id in ids
                Row(Modifier.fillMaxWidth().then(arrives()).clickable(role = Role.Checkbox) { uiHaptic(HapticCue.Check); model.keepCircle(one.with(who, !on)) }.heightIn(min = WatchLook.menuRow).padding(horizontal = WatchLook.edge).testTag("watch_member:${who.id}"), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) {
                    WatchFace(who.avatar, "", WatchLook.avatar); Text(who.name, color = White, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); Icon(if (on) WatchSigns.Tick else WatchSigns.Plus, string(if (on) R.string.watch_in_group else R.string.watch_not_in_group), tint = if (on) WatchLook.accent else WatchLook.dim, modifier = Modifier.size(WatchLook.menuIcon)) } } } } } }

/** Who is followed and was not watched here for [days]; with when that was last, or 0. The phone's own history knows it. */
internal fun quietChannels(followed: List<WatchChannel>, places: List<WatchPlace>, now: Long, days: Int = QUIET_DAYS): List<Pair<WatchChannel, Long>> { val last = places.filter { it.video.channelId != null }.groupBy { it.video.channelId }.mapValues { (_, all) -> all.maxOf { it.at } }
    return followed.map { it to (last[it.id] ?: 0L) }.filter { now - it.second > days * 86_400_000L }.sortedBy { it.second } }
internal const val QUIET_DAYS = 90
@Composable internal fun WatchQuietScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) { val list = rememberLazyListState(); val followed = followedChannels(model); val places = model.kept(null as List<WatchPlace>?) { places(model.owner) }; val quiet = remember(followed, places) { if (followed == null || places == null) null else quietChannels(followed, places, System.currentTimeMillis()) }
    UnderBars(list, padding, stays = true, bars = { WatchTop(string(R.string.watch_quiet), "watch_quiet_top", nav::back) }) { under -> LazyColumn(Modifier.fillMaxSize().testTag("watch_quiet"), list, under) {
        if (quiet == null) { item("waiting") { WatchRowsWaiting() }; return@LazyColumn }
        item("help") { Text(string(if (quiet.isEmpty()) R.string.watch_quiet_none else R.string.watch_quiet_help, QUIET_DAYS), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap)) }
        items(quiet, { it.first.id }) { (who, last) -> Row(Modifier.fillMaxWidth().then(arrives()).clickable(role = Role.Button) { uiHaptic(); nav.open(WatchRoute.Channel(who.id, who.name)) }.heightIn(min = WatchLook.menuRow).padding(start = WatchLook.edge, end = WatchLook.badgeEdge).testTag("watch_quiet:${who.id}"), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) { WatchFace(who.avatar, "", WatchLook.avatar)
            Column(Modifier.weight(1f)) { Text(who.name, color = White, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(if (last == 0L) string(R.string.watch_quiet_never) else string(R.string.watch_quiet_last_x, java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(last)), color = WatchLook.dim, style = WatchLook.small) }; FollowButton(who, model) } } } } }

/** Only some of the newest videos: by their length and by words; and the way to call all that stand here watched. */
@Composable internal fun NarrowSheet(now: SubsNarrow, shown: List<String>, model: WatchModel, onGone: () -> Unit, onChange: (SubsNarrow) -> Unit) { var words by remember { mutableStateOf(false) }; val called = model.kept(emptySet()) { calledSeen(model.owner).toSet() }
    if (words) { EditWords(string(R.string.watch_narrow_words), now.words, 200, needed = false, tag = "watch_narrow_words", onClose = onGone, hint = string(R.string.watch_narrow_hint)) { onGone(); onChange(now.copy(words = it)) }; return }
    WatchPanel(onGone, full = true) { Text(string(R.string.watch_filter_length), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card)); NARROW_LENGTHS.forEachIndexed { i, one -> WatchChoiceRow(string(one), now.length == i, "watch_narrow:$i") { onGone(); onChange(now.copy(length = i)) } }
        WatchMenuRow(WatchSigns.Seek, string(R.string.watch_narrow_words), "watch_narrow_ask", now.words) { words = true }
        val new = shown.filter { it !in called }; if (new.isNotEmpty()) WatchMenuRow(WatchSigns.Tick, string(R.string.watch_seen_all), "watch_seen_all") { onGone(); uiHaptic(HapticCue.Mark); model.change { callSeen(model.owner, new, true) }; model.notice(quantity(R.plurals.watch_seen_done, new.size)) }
        val back = shown.filter { it in called }; if (back.isNotEmpty()) WatchMenuRow(WatchSigns.Before, string(R.string.watch_seen_undo), "watch_seen_undo") { onGone(); model.change { callSeen(model.owner, back, false) } }; Box(Modifier.size(WatchLook.gap)) } }
