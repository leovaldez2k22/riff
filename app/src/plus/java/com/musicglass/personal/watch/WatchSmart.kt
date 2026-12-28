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
import com.musicglass.personal.keep.KeepState
import com.musicglass.personal.keep.KeepStore
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** Where a smart playlist looks. */
internal enum class SmartFrom(val label: Int) { Subs(R.string.watch_smart_subs), Later(R.string.watch_later), Liked(R.string.watch_liked), Lists(R.string.watch_smart_lists), Past(R.string.history), Kept(R.string.watch_downloads) }
internal enum class SmartOrder(val label: Int) { New(R.string.watch_sort_new), Old(R.string.watch_sort_old), Short(R.string.watch_smart_short), Long(R.string.watch_smart_long), Any(R.string.shuffle) }
/** A video a rule is asked about: how old it is in minutes, where that is known, and how much of it was watched. */
internal data class SmartOne(val video: WatchVideo, val age: kotlin.Long?, val seen: Int)

/** A playlist that fills itself: what [from] brings and all of this is true of. Words are parted by commas, and one of them is enough. */
internal data class SmartRule(val id: String, val name: String, val from: Set<SmartFrom> = setOf(SmartFrom.Subs), val words: String = "", val channels: String = "", val least: Int = 0, val most: Int = 0, val days: Int = 0, val unseen: Boolean = true, val order: SmartOrder = SmartOrder.New) {
    fun body(): JsonObject = buildJsonObject { put("name", name); put("from", buildJsonArray { from.forEach { add(JsonPrimitive(it.name)) } }); put("words", words); put("channels", channels); put("least", least); put("most", most); put("days", days); put("unseen", unseen); put("order", order.name) }
    private fun any(list: String, said: String) = list.split(',').map { it.trim() }.filter { it.isNotEmpty() }.let { all -> all.isEmpty() || all.any { said.contains(it, ignoreCase = true) } }
    fun takes(one: SmartOne): Boolean { val v = one.video; return !v.upcoming && any(words, v.title) && any(channels, v.channel) && (least == 0 || v.seconds >= least * 60) && (most == 0 || v.seconds in 1..most * 60) && (days == 0 || one.age != null && one.age <= days * 1_440L) && (!unseen || one.seen < SEEN_PART) }
    fun of(all: List<SmartOne>): List<WatchVideo> = all.filter(::takes).distinctBy { it.video.id }.let { found -> when (order) { SmartOrder.New -> found.sortedBy { it.age ?: kotlin.Long.MAX_VALUE }; SmartOrder.Old -> found.sortedByDescending { it.age ?: -1L }; SmartOrder.Short -> found.sortedBy { it.video.seconds }; SmartOrder.Long -> found.sortedByDescending { it.video.seconds }; SmartOrder.Any -> found.shuffled() } }.map { it.video }.take(SMART_MOST)
    /** What it does, in words. */
    fun said(): String = listOfNotNull(from.joinToString(", ") { string(it.label) }, words.ifBlank { null }, channels.ifBlank { null }, if (most > 0) string(R.string.watch_smart_up_to, most) else null, if (least > 0) string(R.string.watch_smart_from, least) else null, if (days > 0) quantity(R.plurals.watch_smart_days, days) else null).joinToString(" · ")
    companion object { private const val SEEN_PART = 90; private const val SMART_MOST = 200
        fun of(thing: Thing) = with(thing.body) { SmartRule(thing.id, this["name"].string.orEmpty(), this["from"].list.mapNotNull { one -> SmartFrom.entries.firstOrNull { it.name == one.string } }.toSet().ifEmpty { setOf(SmartFrom.Subs) }, this["words"].string.orEmpty(), this["channels"].string.orEmpty(), this["least"].long?.toInt() ?: 0, this["most"].long?.toInt() ?: 0, this["days"].long?.toInt() ?: 0, this["unseen"].flag, SmartOrder.entries.firstOrNull { it.name == this["order"].string } ?: SmartOrder.New) } } }
internal fun WatchStore.smarts(scope: String): List<SmartRule> = things(scope, ThingKind.Smart).sortedBy { it.at }.map(SmartRule::of)
internal fun WatchModel.keepSmart(rule: SmartRule) = change { keep(owner, Thing(ThingKind.Smart, rule.id, rule.body(), thing(owner, ThingKind.Smart, rule.id)?.at ?: System.currentTimeMillis())) }

private const val SUBS_PAGES = 3; private const val LISTS_MOST = 12
/** What the places of [rule] hold. One that does not answer is left out, unless none did. */
internal suspend fun WatchModel.smart(rule: SmartRule): Result<List<WatchVideo>> { val now = System.currentTimeMillis(); val (places, called) = withContext(Dispatchers.IO) { store.places(owner) to store.calledSeen(owner).toSet() }; val seen = places.associate { it.video.id to it.video.watched }; val all = ArrayList<SmartOne>(); var failed: Throwable? = null; var came = false
    fun add(videos: List<WatchVideo>) { came = true; videos.forEach { all.add(SmartOne(it, it.age.takeIf(String::isNotBlank)?.let(::ageOf), maxOf(it.watched, if (it.id in called) 100 else seen[it.id] ?: 0))) } }
    suspend fun list(id: String) = (if (onPhone(id)) Result.success(stored(id)) else catalog.playlist(id).map { it.videos }).onSuccess(::add).onFailure { failed = it }
    for (from in rule.from) when (from) {
        SmartFrom.Subs -> if (signedIn) { var token: String? = null; for (page in 1..SUBS_PAGES) { val got = catalog.list(WatchList.Subscriptions, token).onFailure { failed = it }.getOrNull() ?: break; add(got.videos); token = got.next ?: break } } else newest(this, withContext(Dispatchers.IO) { store.followed(owner) }).onSuccess { add(it.videos) }.onFailure { failed = it }
        SmartFrom.Later -> list(LATER)
        SmartFrom.Liked -> if (signedIn) list(LIKED_LIST)
        SmartFrom.Lists -> (if (signedIn) catalog.list(WatchList.Playlists).getOrNull()?.items.orEmpty().filterIsInstance<WatchPlaylist>().filter { !it.mix && it.id != LATER && it.id != LIKED_LIST } else withContext(Dispatchers.IO) { store.lists(owner) }).take(LISTS_MOST).forEach { list(it.id) }
        SmartFrom.Past -> { came = true; places.forEach { all.add(SmartOne(it.video, (now - it.at) / 60_000, it.video.watched)) } }
        SmartFrom.Kept -> { val store = KeepStore.get(appContext); store.settled(); came = true; store.all.value.filter { it.state == KeepState.Done && it.film && !it.phone }.forEach { all.add(SmartOne(it.asKeptVideo(), (now - it.at) / 60_000, seen[it.media.removePrefix("yt:")] ?: 0)) } } }
    val why = failed; return if (!came && why != null) Result.failure(why) else Result.success(rule.of(all)) }

/** The smart playlists, or one of them with what is in it now. */
@Composable internal fun WatchSmartScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) { val rules = model.kept(null as List<SmartRule>?) { smarts(model.owner) }; var edits by remember { mutableStateOf<SmartRule?>(null) }; var copies by remember { mutableStateOf<List<WatchVideo>?>(null) }; val rule = rules?.firstOrNull { it.id == route.id }
    if (route.id.isEmpty()) UnderTop(string(R.string.watch_smart), "watch_smart_top", nav, padding, "watch_smart", { WatchRound(WatchSigns.Plus, string(R.string.watch_smart_new), "watch_smart_new") { edits = SmartRule("s" + System.currentTimeMillis().toString(36), "") } }) {
        if (rules != null && rules.isEmpty()) item("none") { Column(Modifier.padding(horizontal = WatchLook.edge), Arrangement.spacedBy(WatchLook.edge)) { ContentEmpty(string(R.string.watch_smart_none)); PillAction(WatchSigns.Plus, string(R.string.watch_smart_new), "watch_smart_first", light = true) { edits = SmartRule("s" + System.currentTimeMillis().toString(36), "") } } }
        items(rules.orEmpty(), { it.id }) { one -> Row(Modifier.fillMaxWidth().then(arrives()).clickable(role = Role.Button) { uiHaptic(); nav.open(WatchRoute.More(WatchPageKind.Smart, one.id, one.name)) }.heightIn(min = WatchLook.menuRow).padding(horizontal = WatchLook.edge).testTag("watch_smart:${one.id}"), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) {
            Icon(WatchSigns.Star, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.menuIcon)); Column(Modifier.weight(1f)) { Text(one.name, color = White, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(one.said(), color = WatchLook.dim, style = WatchLook.small, maxLines = 2, overflow = TextOverflow.Ellipsis) } } } }
    else { val feed = rule?.let { now -> remember(model, now) { model.feed("smart:${now.id}:${now.hashCode()}") { model.smart(now).map { all -> WatchPage(listOf(WatchShelf("", all))) } } } }; LaunchedEffect(feed) { feed?.start() }; val list = rememberLazyListState(); val videos = feed?.page?.videos.orEmpty()
        UnderBars(list, padding, stays = true, bars = { WatchTop(rule?.name ?: route.title, "watch_smart_top", nav::back) { if (rule != null) { WatchRound(WatchSigns.Save, string(R.string.watch_copy_list), "watch_smart_copy") { copies = videos }; WatchRound(WatchSigns.Pencil, string(R.string.watch_smart_edit), "watch_smart_edit") { edits = rule } } } }) { under -> LazyColumn(Modifier.fillMaxSize().testTag("watch_smart"), list, under) {
            if (rule == null || feed == null) { item("gone") { if (rules != null) ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
            item("about") { Column(Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.badgeEdge), Arrangement.spacedBy(WatchLook.gap)) { Text(listOf(rule.said(), listTimeWords(videos, false)).filter { it.isNotBlank() }.joinToString("\n"), color = WatchLook.dim, style = WatchLook.small)
                if (videos.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { PillAction(WatchSigns.Play, string(R.string.play_all), "watch_smart_play", light = true) { model.playLine(videos, videos.first(), rule.name) }; PillAction(WatchSigns.Shuffle, string(R.string.shuffle), "watch_smart_shuffle") { videos.shuffled().let { model.playLine(it, it.first(), rule.name) } } } } }
            if (watchFirst(feed, small = true)) return@LazyColumn
            if (videos.isEmpty()) item("empty") { ContentEmpty(string(R.string.watch_smart_empty), Modifier.padding(horizontal = WatchLook.edge)) }
            items(videos, { it.key }) { Box(arrives()) { WatchRow(it, { chosen -> model.playLine(videos, chosen, rule.name) }, onMenu) } } } } }
    edits?.let { one -> SmartEditor(one, rules.orEmpty().any { it.id == one.id }, { edits = null }, { gone -> edits = null; model.change { drop(model.owner, ThingKind.Smart, gone.id) }; if (route.id.isNotEmpty()) nav.back() }) { edits = null; model.keepSmart(it) } }
    copies?.takeIf { it.isNotEmpty() }?.let { all -> ListsSheet(model, all, string(R.string.watch_copy_list), { copies = null }) } }

@Composable private fun SmartEditor(was: SmartRule, there: Boolean, onClose: () -> Unit, onDelete: (SmartRule) -> Unit, onSave: (SmartRule) -> Unit) = WatchPanel(onClose, full = true) { var rule by remember { mutableStateOf(was) }
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = WatchLook.card).testTag("watch_smart_editor"), Arrangement.spacedBy(WatchLook.gap)) {
        Text(string(if (there) R.string.watch_smart_edit else R.string.watch_smart_new), color = White, style = WatchLook.page)
        Words(string(R.string.watch_list_name), rule.name, "watch_smart_name") { rule = rule.copy(name = it) }
        Part(R.string.watch_smart_where); Choices(SmartFrom.entries, { it in rule.from }, "watch_smart_from", { string(it.label) }) { one -> rule = rule.copy(from = (if (one in rule.from) rule.from - one else rule.from + one).ifEmpty { rule.from }) }
        Part(R.string.watch_smart_what); Words(string(R.string.watch_smart_words), rule.words, "watch_smart_words") { rule = rule.copy(words = it) }; Words(string(R.string.watch_smart_channels), rule.channels, "watch_smart_channels") { rule = rule.copy(channels = it) }
        Part(R.string.watch_smart_length); Choices(LENGTHS, { it == rule.least to rule.most }, "watch_smart_length", { (from, to) -> if (from == 0 && to == 0) string(R.string.watch_any) else if (to == 0) string(R.string.watch_smart_from, from) else if (from == 0) string(R.string.watch_smart_up_to, to) else string(R.string.watch_smart_between, from, to) }) { rule = rule.copy(least = it.first, most = it.second) }
        Part(R.string.watch_smart_age); Choices(AGES, { it == rule.days }, "watch_smart_age", { if (it == 0) string(R.string.watch_any) else quantity(R.plurals.watch_smart_days, it) }) { rule = rule.copy(days = it) }
        Part(R.string.watch_sort_title); Choices(SmartOrder.entries, { it == rule.order }, "watch_smart_order", { string(it.label) }) { rule = rule.copy(order = it) }
        SetTurn(string(R.string.watch_smart_unseen), null, rule.unseen, true, "watch_smart_unseen") { rule = rule.copy(unseen = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { PillAction(WatchSigns.Tick, string(R.string.save), "watch_smart_save", light = true, enabled = rule.name.isNotBlank()) { uiHaptic(HapticCue.Confirm); onSave(rule.copy(name = rule.name.trim())) }
            if (there) PillAction(WatchSigns.Bin, string(R.string.delete), "watch_smart_delete") { uiHaptic(HapticCue.Remove); onDelete(was) } }
        Box(Modifier.size(WatchLook.gap)) } }
private val LENGTHS = listOf(0 to 0, 0 to 4, 4 to 20, 20 to 0, 60 to 0); private val AGES = listOf(0, 1, 7, 30, 365)
@Composable private fun Part(label: Int) = Text(string(label), color = WatchLook.dim, style = WatchLook.button)
@Composable private fun <T> Choices(all: List<T>, on: (T) -> Boolean, tag: String, words: (T) -> String, onPick: (T) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { all.forEachIndexed { at, one -> WatchChip(words(one), on(one), "$tag:$at") { onPick(one) } } }
/** One line to be typed in, inside a sheet. */
@Composable internal fun Words(label: String, words: String, tag: String, onWords: (String) -> Unit) = Box(Modifier.fillMaxWidth().clip(CircleShape).background(WatchLook.soft).heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.edge), contentAlignment = Alignment.CenterStart) {
    BasicTextField(words, { onWords(it.take(120)) }, Modifier.fillMaxWidth().semantics { contentDescription = label }.testTag(tag), textStyle = WatchLook.name.copy(color = White), cursorBrush = SolidColor(WatchLook.accent), singleLine = true) { field -> if (words.isEmpty()) Text(label, color = WatchLook.dim, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis); field() } }
