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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import com.musicglass.personal.keep.KeepState
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.Kept
import java.util.Locale
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// ---- what is on the phone itself

/** [words] all stand in [texts], whatever their order. */
internal fun saysAll(words: String, vararg texts: String): Boolean { val each = words.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }; return each.isNotEmpty() && each.all { one -> texts.any { it.contains(one, ignoreCase = true) } } }
internal enum class HereFrom(val label: Int) { Kept(R.string.watch_here_kept), Past(R.string.watch_here_past), Saved(R.string.watch_here_saved), Marked(R.string.watch_here_marked) }
internal data class Here(val video: WatchVideo, val from: HereFrom, val note: String = "", val atMs: Long = 0)
/** What of downloads, history, lists and bookmarks answers a search. Each video once, where it is nearest at hand. */
internal fun foundHere(words: String, kept: List<Kept>, places: List<WatchPlace>, saved: List<WatchVideo>, marks: List<MomentMark>): List<Here> = (kept.filter { it.film && !it.phone && it.state == KeepState.Done }.map { Here(it.asKeptVideo(), HereFrom.Kept) } + marks.filter { it.note.isNotBlank() }.map { Here(it.video, HereFrom.Marked, it.note, it.atMs) } + places.map { Here(it.video, HereFrom.Past) } + saved.map { Here(it, HereFrom.Saved) })
    .filter { saysAll(words, it.video.title, it.video.channel, it.note) }.distinctBy { it.video.id }
@Composable internal fun hereFor(words: String, model: WatchModel): List<Here> { val context = LocalContext.current; val seen = !model.choices.on(WatchSwitch.Private); val looks = model.choices.on(WatchSwitch.FoundOnPhone)
    val found by produceState(emptyList<Here>(), words, model.owner, model.store, seen, looks) { if (!looks || words.isBlank()) value = emptyList() else model.store.follows({ hereNow(words, context, model, seen) }) { value = it.orEmpty() } }; return found }
private fun hereNow(words: String, context: android.content.Context, model: WatchModel, past: Boolean): List<Here> = try { val store = model.store; val scope = model.owner
    foundHere(words, KeepStore.get(context).all.value, if (past) store.places(scope) else emptyList(), (listOf(LATER) + store.lists(scope).map { it.id }.filter { it.startsWith(ON_PHONE) }).flatMap { store.inList(scope, it) }, model.tools.marks()) } catch (_: android.database.SQLException) { emptyList() }
internal fun LazyListScope.hereRows(all: List<Here>, whole: Boolean, model: WatchModel, onMenu: (WatchVideo) -> Unit, onWhole: () -> Unit) { if (all.isEmpty()) return
    item("here") { WatchHeading(string(R.string.watch_here), "watch_here", WatchSigns.Load, onAll = if (all.size > HERE_FIRST && !whole) onWhole else null) }
    items(if (whole) all else all.take(HERE_FIRST), { "here:${it.video.id}" }) { one -> Column { Text(listOf(string(one.from.label), one.note).filter { it.isNotBlank() }.joinToString(" · "), color = WatchLook.accent, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = WatchLook.edge)); WatchRow(one.video, { model.play(it, one.atMs) }, onMenu) } } }
private const val HERE_FIRST = 2

// ---- searches that are looked at again

/** A search the user keeps: Riff looks now and then whether there is something new to it. */
internal data class KeptSearch(val words: String, val known: List<String>, val fresh: Int, val at: Long) { val id get() = words.lowercase(Locale.ROOT)
    fun thing() = Thing(ThingKind.Search, id, buildJsonObject { put("words", words); put("fresh", fresh); put("known", buildJsonArray { known.take(KNOWN).forEach { add(JsonPrimitive(it)) } }) }, at)
    /** What came of asking again: how many were not there before. */
    fun after(found: List<String>): KeptSearch { val new = found.filter { it !in known }; return copy(known = new + known, fresh = if (known.isEmpty()) 0 else fresh + new.size) }
    fun looked() = copy(fresh = 0)
    companion object { private const val KNOWN = 200; fun of(thing: Thing) = KeptSearch(thing.body["words"].string ?: thing.id, thing.body["known"].list.mapNotNull { it.string }, thing.body["fresh"].long?.toInt() ?: 0, thing.at) } }
internal fun WatchStore.searches(scope: String): List<KeptSearch> = things(scope, ThingKind.Search).sortedByDescending { it.at }.map(KeptSearch::of)
/** The newest of the week to some words. */
internal val NEWEST = SearchSift(mapOf(SiftPart.Type to 1, SiftPart.Date to 3, SiftPart.Order to 2))
internal fun WatchModel.keepSearch(words: String, on: Boolean) = inBackground { val id = words.lowercase(Locale.ROOT); if (!on) { change { drop(owner, ThingKind.Search, id) }; return@inBackground }
    val now = catalog.search(words, WatchFilter.All, null, NEWEST).getOrNull()?.page?.videos.orEmpty().map { it.id }; change { keep(owner, KeptSearch(words, now, 0, System.currentTimeMillis()).thing()) }; notice(string(R.string.watch_search_kept)); WatchDaily.plan(WatchDaily.app ?: return@inBackground) }

// ---- what a country watches

internal val COUNTRIES: List<String> by lazy { Locale.getISOCountries().filter { it !in setOf("AQ", "BV", "HM", "TF", "UM", "CN", "KP") }.sortedBy(::countryName) }
internal fun countryName(code: String): String = Locale("", code).getDisplayCountry(Locale.getDefault())
private val POPULAR = listOf(R.string.watch_topic_news to "news", R.string.watch_place_music to "music video", R.string.watch_topic_gaming to "gaming", R.string.watch_topic_sport to "highlights", R.string.watch_topic_comedy to "comedy", R.string.watch_popular_trailers to "trailer")
/** The most watched of this week in one country. YouTube's own page for that is gone, so this is a search in the place of that country, the most watched first. */
@Composable internal fun WatchPopularScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) { val list = rememberLazyListState(); var country by rememberSaveable { mutableStateOf(model.choices.country) }; var kind by rememberSaveable { mutableStateOf(-1) }; var picks by remember { mutableStateOf(false) }
    val feed = remember(model, country, kind) { model.feed("popular:$country:$kind") { token -> model.catalog.popular(country, if (kind < 0) POPULAR.map { it.second } else listOf(POPULAR[kind].second), token) } }; LaunchedEffect(feed) { feed.start() }; LoadsMore(list, feed); val hidden = model.kept(emptySet()) { hidden(model.owner) }; val sieve = model.choices.sieve(WatchIn.Home)
    UnderBars(list, padding, WatchLook.bar + WatchLook.touch, stays = true, bars = { WatchTop(string(R.string.watch_popular), "watch_popular_top", nav::back)
        LazyRow(Modifier.fillMaxWidth().testTag("watch_popular_kinds"), contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { item { WatchChip(countryName(country), false, "watch_popular_country", arrow = true) { picks = true } }; item { WatchChip(string(R.string.all), kind < 0, "watch_popular:all") { kind = -1 } }; items(POPULAR.indices.toList()) { WatchChip(string(POPULAR[it].first), kind == it, "watch_popular:$it") { kind = it } } } }) { under ->
        LazyColumn(Modifier.fillMaxSize().testTag("watch_popular"), list, under) { if (watchFirst(feed)) return@LazyColumn; val all = feed.page?.without(hidden)?.sifted(sieve)?.videos.orEmpty(); if (all.isEmpty()) item("none") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }
            items(all, { it.key }) { WatchRow(it, { one -> nav.show(one, model) }, onMenu) }; watchTail(feed) } }
    if (picks) WatchPanel({ picks = false }, full = true) { LazyColumn(Modifier.weight(1f, fill = false).testTag("watch_countries")) { items(COUNTRIES) { code -> WatchChoiceRow(countryName(code), code == country, "watch_country:$code") { picks = false; country = code; model.choices.country = code } } } } }
