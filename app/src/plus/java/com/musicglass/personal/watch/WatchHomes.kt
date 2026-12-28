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
import com.musicglass.personal.isVideoId
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.random.Random
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// ---- several Homes

/** A Home of its own, described as the user's feeds are: "cooking, trains, no politics". */
internal data class HomeProfile(val id: String, val name: String, val words: String) { val feed get() = OwnFeed("home:$id", name, words) }
internal fun WatchStore.profiles(scope: String): List<HomeProfile> = things(scope, ThingKind.Home).sortedBy { it.at }.map { HomeProfile(it.id, it.body["name"].string.orEmpty(), it.body["words"].string.orEmpty()) }
/** The Home that shows now; null for the usual one. */
@Composable internal fun WatchModel.profile(): HomeProfile? { val id = choices.homeOf(owner); return if (id.isEmpty()) null else kept(emptyList()) { profiles(owner) }.firstOrNull { it.id == id } }

/** Which Home, a new one, and a time without any. */
@Composable internal fun HomesSheet(model: WatchModel, onGone: () -> Unit) { val all = model.kept(emptyList()) { profiles(model.owner) }; val now = model.choices.homeOf(model.owner); var edits by remember { mutableStateOf<HomeProfile?>(null) }; var words by remember { mutableStateOf<HomeProfile?>(null) }; var focus by remember { mutableStateOf(false) }
    if (focus) { FocusSheet(model, onGone); return }
    edits?.let { one -> EditWords(string(R.string.watch_home_name), one.name, 30, needed = true, tag = "watch_home_name", onClose = onGone, hint = string(R.string.watch_home_name_hint)) { edits = null; words = one.copy(name = it) }; return }
    words?.let { one -> EditWords(string(R.string.watch_home_words_x, one.name), one.words, 300, needed = true, tag = "watch_home_words", onClose = onGone, hint = string(R.string.watch_home_words_hint)) { onGone(); model.choices.homeOf(model.owner, one.id); model.change { keep(model.owner, Thing(ThingKind.Home, one.id, buildJsonObject { put("name", one.name); put("words", it) }, thing(model.owner, ThingKind.Home, one.id)?.at ?: System.currentTimeMillis())) } }; return }
    WatchPanel(onGone) { Text(string(R.string.watch_homes), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.gap))
        WatchChoiceRow(string(R.string.watch_home_usual), now.isEmpty(), "watch_home:usual") { model.choices.homeOf(model.owner, ""); onGone() }
        all.forEach { one -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { WatchChoiceRow(one.name, now == one.id, "watch_home:${one.id}", one.words) { model.choices.homeOf(model.owner, one.id); onGone() } }
            WatchRound(WatchSigns.Pencil, string(R.string.watch_home_change), "watch_home_pencil:${one.id}") { edits = one }; WatchRound(WatchSigns.Bin, string(R.string.delete), "watch_home_bin:${one.id}") { uiHaptic(HapticCue.Remove); if (now == one.id) model.choices.homeOf(model.owner, ""); model.change { drop(model.owner, ThingKind.Home, one.id) } } } }
        if (all.size < HOMES_MOST) WatchMenuRow(WatchSigns.Plus, string(R.string.watch_home_new), "watch_home_new") { edits = HomeProfile("h" + System.currentTimeMillis().toString(36), "", "") }
        WatchMenuRow(WatchSigns.Moon, string(R.string.watch_focus), "watch_home_focus", string(if (model.choices.focusing) R.string.watch_on else R.string.watch_off)) { focus = true }; Box(Modifier.size(WatchLook.gap)) } }
private const val HOMES_MOST = 8

// ---- focus

private val FOCUS_MINUTES = listOf(25, 60, 120, 240)
internal fun momentAt(ms: Long): String = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
@Composable internal fun FocusSheet(model: WatchModel, onGone: () -> Unit) = WatchPanel(onGone) { val choices = model.choices; fun until(ms: Long) { uiHaptic(HapticCue.Confirm); choices.focusUntil = ms; onGone() }
    Text(string(R.string.watch_focus), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card)); Text(string(R.string.watch_focus_help), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap))
    if (choices.focusing) WatchChoiceRow(string(R.string.watch_focus_end), false, "watch_focus:end") { until(0) }
    FOCUS_MINUTES.forEach { long -> WatchChoiceRow(quantity(R.plurals.watch_focus_minutes, long), false, "watch_focus:$long") { until(System.currentTimeMillis() + long * 60_000L) } }
    WatchChoiceRow(string(R.string.watch_focus_always), choices.focusUntil == Long.MAX_VALUE, "watch_focus:always") { until(Long.MAX_VALUE) }; Box(Modifier.size(WatchLook.gap)) }
/** What Home says instead of videos while somebody wants to keep to one thing. */
@Composable internal fun FocusCard(model: WatchModel, nav: WatchNav) = Column(Modifier.fillMaxWidth().padding(WatchLook.edge).testTag("watch_focus_card"), Arrangement.spacedBy(WatchLook.edge)) { val until = model.choices.focusUntil
    Text(if (until == Long.MAX_VALUE) string(R.string.watch_focus_on) else string(R.string.watch_focus_until_x, momentAt(until)), color = White, style = WatchLook.heading); Text(string(R.string.watch_focus_card), color = WatchLook.dim, style = WatchLook.body)
    Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { PillAction(WatchSigns.Seek, string(R.string.search), "watch_focus_search", light = true) { nav.choose(WatchRoot.Search) }; PillAction(WatchSigns.Close, string(R.string.watch_focus_end), "watch_focus_end") { model.choices.focusUntil = 0 } } }

// ---- why a video is offered

/** One reason a video stands on Home, as a word and what belongs into it. */
internal data class Reason(val words: Int, val with: String = "", val count: Int = 0)
/** What Riff can tell of it. Of its own choices it knows everything; what YouTube weighs beyond this it does not say. */
internal fun whySeen(video: WatchVideo, followed: Boolean, places: List<WatchPlace>, home: String?, topic: String?, signedIn: Boolean): List<Reason> = buildList {
    if (home != null) add(Reason(R.string.watch_why_home_x, home)) else if (topic != null) add(Reason(R.string.watch_why_topic_x, topic))
    if (followed) add(Reason(R.string.watch_why_followed_x, video.channel))
    val same = places.count { it.video.channelId != null && it.video.channelId == video.channelId && it.video.id != video.id }; if (same > 0) add(Reason(R.string.watch_why_channel_x, video.channel, same))
    places.firstOrNull { it.video.id == video.id && !it.finished }?.let { add(Reason(R.string.watch_why_begun)) }
    val mine = keyWords(video.title); places.asSequence().filter { it.video.id != video.id && it.video.channelId != video.channelId }.map { it.video.title to keyWords(it.video.title).intersect(mine) }.filter { it.second.size >= 2 }.maxByOrNull { it.second.size }?.let { add(Reason(R.string.watch_why_like_x, it.first)) }
    if (signedIn && home == null) add(Reason(R.string.watch_why_youtube)) else if (isEmpty()) add(Reason(R.string.watch_why_popular)) }
private val PLAIN_WORDS = setOf("this", "that", "with", "from", "what", "your", "have", "will", "about", "video", "official", "full", "best", "ever", "when", "they", "them", "then", "than", "into", "over", "after", "before", "most", "more", "every", "episode", "part")
internal fun keyWords(title: String): Set<String> = Regex("[\\p{L}\\p{N}]{4,}").findAll(title.lowercase()).map { it.value }.filter { it !in PLAIN_WORDS }.toSet()
@Composable internal fun WhySheet(video: WatchVideo, model: WatchModel, nav: WatchNav, onGone: () -> Unit) = WatchPanel(onGone, full = true) { val home = model.profile(); val local = model.kept(emptyList()) { followed(model.owner) }; val places = model.kept(emptyList()) { places(model.owner) }; val theirs = if (model.signedIn) model.feed("channels") { token -> if (token == null) model.catalog.list(WatchList.Channels) else model.catalog.more(token) }.page?.items.orEmpty().filterIsInstance<WatchChannel>() else local
    val why = remember(video, home, places, theirs) { whySeen(video, video.channelId != null && (model.mine.follows[video.channelId] ?: theirs.any { it.id == video.channelId && it.subscribed != false }), places, home?.name, if (model.signedIn || home != null) null else model.topicsChosen.firstOrNull { one -> keyWords(one.words).any { it in keyWords(video.title) } }?.let { string(it.label) }, model.signedIn) }
    Column(Modifier.padding(horizontal = WatchLook.card).testTag("watch_why"), Arrangement.spacedBy(WatchLook.badgeEdge)) { Text(string(R.string.watch_why), color = White, style = WatchLook.page); Text(shownTitle(video.id, video.title), color = WatchLook.dim, style = WatchLook.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
        why.forEach { one -> Row(Modifier.testTag("watch_why_reason"), Arrangement.spacedBy(WatchLook.gap)) { Icon(WatchSigns.Tick, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.card)); Text(if (one.count > 0) string(one.words, one.with, one.count) else if (one.with.isNotEmpty()) string(one.words, one.with) else string(one.words), color = White, style = WatchLook.body) } } }
    WatchMenuRow(WatchSigns.Before, string(R.string.history), "watch_why_history") { onGone(); nav.open(WatchRoute.History) }; WatchMenuRow(WatchSigns.Sliders, string(R.string.watch_homes), "watch_why_homes") { onGone(); model.picksHome = true }; Box(Modifier.size(WatchLook.gap)) }

// ---- any one of what was saved

/** Plays one video out of all the user's lists, whichever it is. The list is drawn first, so a long one does not push the others out. */
internal suspend fun WatchModel.surprise(random: Random = Random.Default): WatchVideo? { val lists = if (signedIn) (listOf(LATER, LIKED_LIST) + catalog.list(WatchList.Playlists).getOrNull()?.items.orEmpty().filterIsInstance<WatchPlaylist>().filter { !it.mix }.map { it.id }).distinct() else withContext(Dispatchers.IO) { listOf(LATER) + store.lists(owner).map { it.id } }
    for (id in lists.shuffled(random).take(SURPRISE_TRIES)) { val all = (if (!signedIn || id.startsWith(ON_PHONE)) stored(id) else catalog.playlist(id).getOrNull()?.videos.orEmpty()).filter { isVideoId(it.id) && !it.upcoming && it.id != video?.id }; if (all.isNotEmpty()) return all.random(random) }
    return null }
private const val SURPRISE_TRIES = 6
