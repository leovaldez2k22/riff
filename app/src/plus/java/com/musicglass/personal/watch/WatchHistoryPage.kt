package com.musicglass.personal.watch

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.string
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.aspectRatio

/** What the bin offers: which list, and for YouTube's own a second question. */
private enum class PastAsks { Which, There }

/**
 * What was watched, by day: the account's own history at YouTube with what this phone saw just now at its top, or this
 * phone's list alone when nobody is signed in or YouTube sends nothing.
 */
@Composable internal fun WatchHistoryScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit, onlyShorts: Boolean = false) {
    val feed = model.past; val signedIn = model.signedIn; val withShorts = onlyShorts || model.choices.shortsIn(WatchIn.History); val places = model.kept(null as List<WatchPlace>?) { places(model.owner) }
    val zone = remember { ZoneId.systemDefault() }; val today = LocalDate.now(zone); val list = rememberLazyListState(); val gone by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    var typed by rememberSaveable { mutableStateOf("") }; var part by rememberSaveable { mutableStateOf(if (onlyShorts) true else null) }; var asks by remember { mutableStateOf<PastAsks?>(null) }; var more by remember { mutableStateOf(false) }
    if (signedIn) LaunchedEffect(feed) { feed.fresh() }
    val page = feed.page; val words = typed.trim(); val seek = page?.seek
    // YouTube searches the whole history. Until it answers, and where it offers no search, what is loaded is looked through.
    LaunchedEffect(model, words, seek) { model.sought = null; if (signedIn && seek != null && words.length >= LEAST_TYPED) { delay(TYPED_MS); model.sought = model.pastOf(seek, words).also { it.start() } } }
    val answered = model.sought?.takeIf { words.isNotEmpty() && it.days.isNotEmpty() }; val turns = answered ?: feed; val theirs = signedIn && feed.days.isNotEmpty()
    val all = remember(feed.days, places, theirs, today) { if (theirs) mergedPast(feed.days, places.orEmpty(), feed.since, today, zone) else pastOfPhone(places.orEmpty(), today, zone) }
    val days = remember(all, answered?.days, words, part, withShorts) { if (answered != null) answered.days.fitting("", part, withShorts) else all.fitting(words, part, withShorts) }
    LoadsPast(list, turns, days.sumOf { it.entries.size }, signedIn && (words.isEmpty() || answered != null))
    LaunchedEffect(page, feed.failure, places == null) { if (BuildConfig.DEBUG && places != null) android.util.Log.i("RiffWatch", "history page owner=${ownerKind(model.owner)} signed=$signedIn phone=${places.size} youtube=${page?.days?.sumOf { it.entries.size }} failed=${feed.failure != null} shows=${if (theirs) "youtube" else "phone"}") }
    val wipes = page?.clear?.takeIf { signedIn && watchActs }; val stops = page?.pause?.takeIf { signedIn && watchActs }; val resumes = page?.resume?.takeIf { signedIn && watchActs }
    fun turn(token: String, said: Int) = feed.act { model.acts.past(token).onSuccess { model.notice(string(said)); feed.start(again = true) }.onFailure { model.notice(it.message.orEmpty()) } }
    val any = all.isNotEmpty()
    UnderBars(list, padding, stays = true, bars = { WatchTop(if (gone) string(if (onlyShorts) R.string.watch_shorts_seen else R.string.history) else "", "watch_history_title", nav::back) {
        if (!places.isNullOrEmpty() || wipes != null) WatchRound(WatchSigns.Bin, string(R.string.watch_clear_history), "watch_history_clear") { asks = PastAsks.Which }
        if (stops != null || resumes != null) WatchRound(WatchSigns.DotsUp, string(R.string.watch_options), "watch_history_more") { more = true } } }) { under -> WatchRefresh(turns.loading, { if (signedIn) turns.start(again = true) }, under, list = list) { LazyColumn(Modifier.fillMaxSize().testTag("watch_history"), list, under) {
        item("name") { Text(string(if (onlyShorts) R.string.watch_shorts_seen else R.string.history), color = White, style = WatchLook.title, modifier = Modifier.padding(horizontal = WatchLook.inset, vertical = WatchLook.gap).semantics { heading() }) }
        if (places == null) return@LazyColumn
        if (signedIn && WatchTold.refused > 0) item("refused") { PastNote(string(R.string.watch_history_not_taken), "watch_history_refused") }
        if (resumes != null) item("paused") { PastNote(string(R.string.watch_past_paused), "watch_history_paused") { PillAction(WatchSigns.Play, string(R.string.watch_past_resume), "watch_history_resume", enabled = !feed.acting) { turn(resumes, R.string.watch_past_goes_on) } } }
        if (signedIn && !theirs && !feed.loading) { if (feed.failure != null) item("problem") { PastNote(string(R.string.watch_past_only_here), "watch_history_only_here") { PillAction(WatchSigns.Again, string(R.string.try_again), "watch_history_retry") { feed.retry() } } }
            else if (page != null && any) item("problem") { PastNote(string(R.string.watch_past_none_there), "watch_history_none_there") } }
        if (!any) { if (signedIn && feed.loading) item("first") { WatchRowsWaiting() } else item("empty") { ContentEmpty(string(R.string.watch_history_empty), Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
        item("find") { PastField(typed) { typed = it } }
        if (withShorts && !onlyShorts && (part != null || all.any { day -> day.entries.any { it.brief } })) item("kinds") { WatchChips(listOf(null, false, true), part, "watch_history_kind", { string(if (it == null) R.string.all else if (it) R.string.watch_shorts else R.string.watch_only_videos) }) { part = it } }
        if (days.isEmpty() && !turns.loading && model.sought?.loading != true) item("none") { ContentEmpty(string(R.string.watch_history_none), Modifier.padding(horizontal = WatchLook.edge)) }
        val named = HashSet<String>(); days.forEachIndexed { at, day -> pastDay(if (named.add(day.title)) day.title else "${day.title}#$at", day, model, nav, onMenu, onlyShorts) }
        if (turns.failure != null && turns.page != null) item("tail") { ContentProblem(turns.failure?.message, turns::retry, Modifier.padding(horizontal = WatchLook.edge)) }
        else if (turns.loading && turns.page?.next != null) item("tail") { Box(Modifier.fillMaxWidth().padding(WatchLook.under), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(WatchLook.menuIcon), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) } }
    } } }
    if (more) WatchFloatingMenu(string(R.string.watch_options), { more = false }) { close ->
        if (stops != null) WatchMenuRow(WatchSigns.Pause, string(R.string.watch_past_pause), "watch_history_pause") { close(); turn(stops, R.string.watch_past_is_paused) }
        if (resumes != null) WatchMenuRow(WatchSigns.Play, string(R.string.watch_past_resume), "watch_history_go_on") { close(); turn(resumes, R.string.watch_past_goes_on) } }
    when (asks) {
        PastAsks.Which -> WatchPanel({ asks = null }) { PastAsked(string(if (wipes == null) R.string.watch_clear_history_ask else R.string.watch_past_clear_here_ask))
            WatchMenuRow(WatchSigns.Bin, string(if (wipes == null) R.string.watch_clear_history else R.string.watch_past_clear_here), "watch_history_clear_yes") { asks = null; model.change { clear(model.owner) }; model.catalog.past.wipe() }
            if (wipes != null) WatchMenuRow(WatchSigns.Bin, string(R.string.watch_past_clear_all), "watch_history_clear_there") { asks = PastAsks.There }; Box(Modifier.padding(WatchLook.gap)) }
        PastAsks.There -> WatchPanel({ asks = null }) { PastAsked(string(R.string.watch_past_clear_all_ask))
            WatchMenuRow(WatchSigns.Bin, string(R.string.watch_past_clear_all_yes), "watch_history_clear_sure") { asks = null; if (wipes != null) feed.act { model.acts.past(wipes).onSuccess { model.change { clear(model.owner) }; model.catalog.past.wipe(); model.notice(string(R.string.watch_past_cleared)); feed.start(again = true) }.onFailure { model.notice(it.message.orEmpty()) } } }
            WatchMenuRow(WatchSigns.Close, string(R.string.cancel), "watch_history_clear_no") { asks = null }; Box(Modifier.padding(WatchLook.gap)) }
        null -> Unit
    }
}
private const val SHORTS_ACROSS = 3; private const val TYPED_MS = 600L; private const val LEAST_TYPED = 2

/** A day: its name, its Shorts beside each other, and its videos. */
private fun LazyListScope.pastDay(key: String, day: PastDay, model: WatchModel, nav: WatchNav, onMenu: (WatchVideo) -> Unit, whole: Boolean) {
    if (day.title.isNotEmpty()) item("day:$key") { Box(arrives()) { WatchHeading(day.title, "watch_history_day") } }
    val brief = day.entries.filter { it.brief }.distinctBy { it.id }
    // On the page of Shorts alone all of a day are seen at once.
    if (whole) items(brief.chunked(SHORTS_ACROSS), { "$key:${it.first().id}" }) { row -> Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap), Arrangement.spacedBy(WatchLook.gap)) { row.forEach { one -> one.asShort()?.let { WatchShortCard(it, Modifier.weight(1f).aspectRatio(9f / 16f), onMenu, onOpen = nav::openShort) } }; repeat(SHORTS_ACROSS - row.size) { Box(Modifier.weight(1f)) } } }
    else if (brief.isNotEmpty()) item("shorts:$key") { LazyRow(Modifier.padding(bottom = WatchLook.gap), contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        items(brief, { it.id }) { one -> one.asShort()?.let { WatchShortCard(it, Modifier.size(WatchLook.seenShortWide, WatchLook.seenShortHigh), onMenu, onOpen = nav::openShort) } } } }
    items(day.entries.filter { !it.brief }, { "$key:${it.item.key}" }) { one -> (one.item as? WatchVideo)?.let { video -> Box(arrives()) { WatchRow(video, model::play, onMenu, kind = RowKind.Seen) } } }
}
internal fun PastEntry.asShort(): WatchShort? = when (item) { is WatchShort -> item; is WatchVideo -> WatchShort(item.id, item.title, item.views, item.channelId); else -> null }

@Composable private fun PastNote(words: String, tag: String, action: @Composable () -> Unit = {}) = Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.inset).padding(bottom = WatchLook.inset).testTag(tag), Arrangement.spacedBy(WatchLook.gap)) { Text(words, color = WatchLook.dim, style = WatchLook.body); action() }
@Composable private fun PastAsked(words: String) = Text(words, color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap))
@Composable private fun PastField(typed: String, onType: (String) -> Unit) { val name = string(R.string.watch_find_history)
    Row(Modifier.fillMaxWidth().padding(bottom = WatchLook.inset).heightIn(min = WatchLook.touch).background(WatchLook.pill).padding(horizontal = WatchLook.inset), Arrangement.spacedBy(WatchLook.inset), Alignment.CenterVertically) { Icon(WatchSigns.Seek, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.menuIcon))
        BasicTextField(typed, onType, Modifier.weight(1f).semantics { contentDescription = name }.testTag("watch_history_field"), textStyle = WatchLook.name.copy(color = White, fontWeight = FontWeight.Normal), cursorBrush = SolidColor(WatchLook.accent), singleLine = true) { field -> Box(Modifier.heightIn(min = WatchLook.touch), contentAlignment = Alignment.CenterStart) { if (typed.isEmpty()) Text(name, color = WatchLook.dim, style = WatchLook.name, fontWeight = FontWeight.Normal, maxLines = 1); field() } } } }

/** Asks for more before the end is reached. Where little of what comes is shown, it stops after a few pages that brought nothing, until the list is moved again. */
@Composable private fun LoadsPast(list: LazyListState, feed: PastFeed, shown: Int, on: Boolean) { val many by rememberUpdatedState(shown)
    if (on) LaunchedEffect(list, feed) { var last = -1; var vain = 0
        snapshotFlow { Triple(list.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - AHEAD }, feed.page?.next, many) }.collect { (near, next, _) -> if (many != last) { last = many; vain = 0 }; if (near && next != null && vain++ < VAIN_PAGES) feed.more() } } }
private const val AHEAD = 6; private const val VAIN_PAGES = 5

/** The newest of the same history, for the row on the user's own page. */
@Composable internal fun recentPast(model: WatchModel, most: Int): List<WatchVideo> { val feed = model.past; val places = model.kept(emptyList()) { places(model.owner, most) }; if (model.signedIn) LaunchedEffect(feed) { feed.newest() }
    val zone = remember { ZoneId.systemDefault() }; val today = LocalDate.now(zone); val shorts = model.choices.shortsIn(WatchIn.History)
    return remember(feed.days, places, today, shorts, most) { (if (model.signedIn && feed.days.isNotEmpty()) mergedPast(feed.days, places, feed.since, today, zone) else pastOfPhone(places, today, zone)).fitting("", null, shorts).asSequence().flatMap { it.entries }.distinctBy { it.id }.take(most)
        .mapNotNull { one -> (one.item as? WatchVideo) ?: one.asShort()?.asVideo()?.copy(short = true) }.toList() } }

/** [video] with the name of its channel, which YouTube leaves out for a Short in the history: asked for once it is to be seen. */
@Composable internal fun withMaker(video: WatchVideo, extras: WatchExtras): WatchVideo { if (video.channel.isNotBlank() || !isVideoId(video.id)) return video
    LaunchedEffect(video.id) { MakerNames.learn(video.id, extras) }; return MakerNames.of(video.id)?.let { video.copy(channel = it) } ?: video }
