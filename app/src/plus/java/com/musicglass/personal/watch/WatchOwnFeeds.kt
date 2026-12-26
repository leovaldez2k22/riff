package com.musicglass.personal.watch

import android.content.Context
import android.content.SharedPreferences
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.hapticClick
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put

/** A feed the user described in [words]; [name] stands on its chip over Home. */
@Immutable internal data class OwnFeed(val id: String, val name: String, val words: String)

/** The user's own feeds, kept on this phone for one account, in their order. */
@Stable internal class OwnFeeds(context: Context, owner: String) {
    private val kept: SharedPreferences = prefs(context); private val key = "own_feeds:$owner"
    var all by mutableStateOf(readOwnFeeds(kept.getString(key, null))); private set
    private fun keep(feeds: List<OwnFeed>) { all = feeds.take(MOST); kept.edit().putString(key, writtenFeeds(all)).apply() }
    fun of(id: String): OwnFeed? = all.firstOrNull { it.id == id }
    val full: Boolean get() = all.size >= MOST
    /** Adds [feed], or puts it in the place of the one with its id. False when there is no room for another. */
    fun put(feed: OwnFeed): Boolean { val at = all.indexOfFirst { it.id == feed.id }; if (at < 0 && full) return false
        keep(if (at < 0) all + feed else all.map { if (it.id == feed.id) feed else it }); return true }
    fun move(id: String, by: Int) { val at = all.indexOfFirst { it.id == id }; val to = at + by; if (at < 0 || to !in all.indices) return; keep(all.toMutableList().apply { add(to, removeAt(at)) }) }
    fun drop(id: String) = keep(all.filter { it.id != id })
    companion object { const val MOST = 8 }
}
internal fun writtenFeeds(all: List<OwnFeed>): String = buildJsonArray { all.forEach { one -> addJsonObject { put("id", one.id); put("name", one.name); put("words", one.words) } } }.toString()
internal fun readOwnFeeds(kept: String?): List<OwnFeed> = if (kept == null) emptyList() else runCatching { Json.parseToJsonElement(kept) }.getOrNull().list.mapNotNull { one -> OwnFeed(one["id"].string?.ifBlank { null } ?: return@mapNotNull null, one["name"].string.orEmpty(), one["words"].string.orEmpty()) }.distinctBy { it.id }

internal fun feedRoute(feed: OwnFeed) = WatchRoute.More(WatchPageKind.Feed, feed.id, feed.name)

// ---- what a feed is made of

/** One list a feed draws from, and which of its videos fit. */
internal class FeedSource(val keeps: (WatchVideo) -> Boolean = { true }, val load: suspend (String?) -> Result<WatchPage>)
/**
 * Mixes [sources] into one list, one of each in turn, without what [plan] leaves out and what is [seen]. A page asks every
 * source once; only when nothing of it fits is each asked once more. After two pages in a row with nothing the feed ends.
 */
internal class FeedMixer(private val plan: FeedPlan, private val seen: suspend () -> Set<String>, private val sources: suspend () -> List<FeedSource>) {
    private var open: List<Pair<FeedSource, String?>>? = null; private var pages = 0; private var empty = 0; private val turn = Mutex()
    /** One at a time: a pull to refresh can come while more is on its way. */
    suspend fun load(token: String?): Result<WatchPage> = turn.withLock { draw(token) }
    private suspend fun draw(token: String?): Result<WatchPage> { if (token == null) { open = null; empty = 0 }
        val gone = seen(); var found = emptyList<WatchItem>(); var failed: Throwable? = null; var rounds = 0
        while (found.isEmpty() && rounds++ < ROUNDS) { val now = open ?: sources().map { it to null }; if (now.isEmpty()) break
            val answers = coroutineScope { now.map { (source, next) -> async { source.load(next) } }.awaitAll() }
            if (answers.all { it.isFailure }) { failed = answers.first().exceptionOrNull(); break }
            found = interleaved(answers.mapIndexed { i, answer -> answer.getOrNull()?.items.orEmpty().mapNotNull { fits(it, now[i].first) } }).filter { it.key.substringAfter(':') !in gone }.distinctBy { it.key }
            // What failed is asked for again with the next page.
            open = now.mapIndexedNotNull { i, (source, next) -> answers[i].fold({ page -> page.next?.takeIf { it != next }?.let { source to it } }, { source to next }) }
        }
        placeLog { "feed subjects=${plan.subjects.size} followed=${plan.followed} goOn=${open?.size} found=${found.size} failed=${failed != null}" }
        if (failed != null && found.isEmpty()) return Result.failure(failed)
        empty = if (found.isEmpty()) empty + 1 else 0; val more = !open.isNullOrEmpty() && empty < EMPTY_MOST
        return Result.success(WatchPage(listOf(WatchShelf("", found)).filter { it.items.isNotEmpty() }, if (more) "more:${++pages}" else null))
    }
    private fun fits(item: WatchItem, source: FeedSource): WatchItem? = when {
        plan.shorts -> when { item is WatchShort -> item.takeUnless { plan.leavesOut(it.title, "") || !source.keeps(it.asVideo()) }; item is WatchVideo && item.short -> WatchShort(item.id, item.title, item.views, item.channelId).takeUnless { plan.leavesOut(it.title, item.channel) || !source.keeps(item) }; else -> null }
        item is WatchVideo -> item.takeIf { plan.keeps(it) && source.keeps(it) && it.watched == 0 }
        else -> null }
    private companion object { const val ROUNDS = 2; const val EMPTY_MOST = 2 }
}

private const val CHANNELS_ASKED = 6; private const val FOLLOWED_PAGES = 3
/** The searches of [plan]; for one that is only for the channels that are followed, those channels' newest videos as well. */
private suspend fun WatchModel.sourcesOf(plan: FeedPlan): List<FeedSource> {
    if (!plan.followed) return plan.subjects.map { subject -> searchFor(plan, subject) { true } }
    // A search for Shorts does not say whose they are, so only the lists of those that are followed can bring them.
    val sought = if (plan.shorts) emptyList() else plan.subjects
    val spoken = { video: WatchVideo -> plan.subjects.isEmpty() || plan.subjects.any { speaksOf(video.title, it) } }
    if (!signedIn) { val here = withContext(Dispatchers.IO) { runCatching { store.followed(owner) }.getOrDefault(emptyList()) }; val ids = here.mapTo(HashSet()) { it.id }; if (ids.isEmpty()) return emptyList()
        return sought.map { subject -> searchFor(plan, subject) { it.channelId in ids } } + here.takeLast(CHANNELS_ASKED).map { channel -> FeedSource(spoken) { token -> if (token != null) catalog.more(token) else catalog.channel(channel.id, if (plan.shorts) SHORTS_TAB else VIDEOS_TAB).map { it.page.copy(next = null) } } } }
    val ids = HashSet<String>(); if (sought.isNotEmpty()) { var next: String? = null; for (i in 0 until FOLLOWED_PAGES) { val page = catalog.list(WatchList.Channels, next).getOrNull() ?: break; trulyFollowed(page.items.filterIsInstance<WatchChannel>(), mine.follows).mapTo(ids) { it.id }; next = page.next ?: break } }
    return sought.map { subject -> searchFor(plan, subject) { it.channelId in ids } } + FeedSource(spoken) { token -> catalog.list(WatchList.Subscriptions, token) }
}
private fun WatchModel.searchFor(plan: FeedPlan, subject: String, keeps: (WatchVideo) -> Boolean) = FeedSource(keeps) { token -> catalog.search(plan.asks(subject), WatchFilter.All, token, plan.sift).map { it.page } }
/** The list of [feed], kept while Watch is open. Other words make another list. */
internal fun WatchModel.own(feed: OwnFeed): WatchFeed { val plan = feedPlanOf(feed.words)
    val mixer = FeedMixer(plan, { withContext(Dispatchers.IO) { runCatching { store.places(owner).mapTo(HashSet<String>()) { it.video.id } }.getOrDefault(HashSet()) } }) { sourcesOf(plan) }
    return this.feed("own:${feed.id}:${feed.words}") { token -> mixer.load(token) } }

// ---- on the screen

/** The chips over Home: the way to Explore, the user's own feeds, YouTube's topics, and a way to describe another feed. */
@Composable internal fun HomeChips(model: WatchModel, nav: WatchNav, topics: List<String>, topic: String?, onChoose: (String?) -> Unit) { val all = string(R.string.all); val words = if (topics.isEmpty()) emptyList() else (listOf(all) + topics).distinct(); val homes = model.kept(emptyList()) { profiles(model.owner) }; val profile = model.profile()
    LazyRow(Modifier.fillMaxWidth().testTag("watch_topic"), contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        item("explore") { val name = string(R.string.watch_explore); Box(Modifier.sizeIn(minWidth = WatchLook.touch, minHeight = WatchLook.touch).clickable(role = Role.Button, onClick = hapticClick { nav.open(WatchRoute.More(WatchPageKind.Explore)) }).semantics { contentDescription = name }.testTag("watch_home_explore"), contentAlignment = Alignment.Center) {
            Box(Modifier.heightIn(min = WatchLook.chip).clip(RoundedCornerShape(WatchLook.chipCorner)).background(WatchLook.pill).padding(horizontal = WatchLook.gap, vertical = WatchLook.dot), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Explore, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon)) } } }
        // Which Home it is stands here once there is a choice.
        if (homes.isNotEmpty() || model.choices.focusing) item("homes") { WatchChip(profile?.name ?: string(R.string.watch_home_usual), profile != null, "watch_homes", arrow = true) { model.picksHome = true } }
        items(model.ownFeeds.all, { "own:${it.id}" }) { one -> WatchChip(one.name, false, "watch_own:${one.id}") { nav.open(feedRoute(one)) } }
        items(words, { "topic:$it" }) { one -> WatchChip(one, one == (topic ?: all), "watch_topic:$one") { onChoose(one.takeIf { it != all }) } }
        if (!model.ownFeeds.full) item("new") { WatchChip(string(R.string.watch_feed_new_short), false, "watch_home_new_feed") { nav.open(WatchRoute.More(WatchPageKind.Feed)) } }
    }
}

/** A feed the user described themself, or, without an id, the page to describe a new one. */
@Composable internal fun WatchFeedScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val feeds = model.ownFeeds; val feed = feeds.of(route.id); var editing by rememberSaveable(route.id) { mutableStateOf(false) }; var menu by remember { mutableStateOf(false) }; var sure by remember { mutableStateOf(false) }
    if (route.id.isEmpty()) { FeedEditor(null, model, nav, padding, nav::back) { made -> if (feeds.put(made)) { nav.back(); nav.open(feedRoute(made)) } else model.notice(string(R.string.watch_feed_most, OwnFeeds.MOST)) }; return }
    if (feed == null) { UnderTop(route.title, "watch_feed_title", nav, padding, "watch_feed") { item("gone") { ContentEmpty(string(R.string.watch_feed_gone), Modifier.padding(horizontal = WatchLook.edge)) } }; return }
    if (editing) { FeedEditor(feed, model, nav, padding, { editing = false }) { made -> feeds.put(made); editing = false }; return }
    FeedList(feed, model, nav, padding, onMenu) { menu = true }
    if (menu) WatchFloatingMenu(feed.name, { menu = false }) { close -> val at = feeds.all.indexOf(feed)
        WatchMenuRow(WatchSigns.Pencil, string(R.string.watch_feed_edit), "watch_feed_edit") { menu = false; editing = true }
        if (at > 0) WatchMenuRow(WatchSigns.Up, string(R.string.watch_feed_earlier), "watch_feed_earlier") { close(); feeds.move(feed.id, -1) }
        if (at < feeds.all.lastIndex) WatchMenuRow(WatchSigns.Down, string(R.string.watch_feed_later), "watch_feed_later") { close(); feeds.move(feed.id, 1) }
        WatchMenuRow(WatchSigns.Bin, string(R.string.watch_feed_delete), "watch_feed_delete") { close(); sure = true } }
    if (sure) WatchPanel({ sure = false }) { Text(string(R.string.watch_feed_delete_ask, feed.name), color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap))
        WatchMenuRow(WatchSigns.Bin, string(R.string.watch_feed_delete), "watch_feed_delete_yes") { sure = false; nav.back(); feeds.drop(feed.id) }; Box(Modifier.padding(WatchLook.gap)) }
}

@Composable private fun FeedList(feed: OwnFeed, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit, onMore: () -> Unit) {
    val videos = remember(model, feed) { model.own(feed) }; val plan = remember(feed) { feedPlanOf(feed.words) }; LaunchedEffect(videos) { videos.start() }
    val list = rememberLazyListState(); LoadsMore(list, videos); val hidden = model.kept(emptySet()) { hidden(model.owner) }
    // Shorts are asked for by name here, whatever Home leaves out; a phone without any Shorts has none here either.
    val sieve = model.choices.sieve(WatchIn.Home).copy(shorts = !model.choices.on(WatchSwitch.ShowShorts)); val page = remember(videos.page, hidden, sieve) { videos.page?.without(hidden)?.sifted(sieve) }; val beside = cardsBeside()
    UnderBars(list, padding, bars = { WatchTop(feed.name, "watch_feed_title", nav::back) { WatchRound(WatchSigns.DotsUp, string(R.string.watch_options), "watch_feed_more", onClick = onMore) } }) { under -> WatchRefresh(videos.loading, { videos.start(again = true) }, under, list = list) { LazyColumn(Modifier.fillMaxSize().testTag("watch_feed"), list, under) {
        if (!plan.any) { item("none") { ContentEmpty(string(R.string.watch_feed_unclear), Modifier.padding(horizontal = WatchLook.edge)) }; return@LazyColumn }
        if (watchFirst(videos)) return@LazyColumn
        val found = page?.videos.orEmpty(); val shorts = page?.items.orEmpty().filterIsInstance<WatchShort>()
        if (found.isEmpty() && shorts.isEmpty() && videos.page?.next == null) item("empty") { ContentEmpty(string(if (plan.followed) R.string.watch_feed_empty_followed else R.string.watch_feed_empty), Modifier.padding(horizontal = WatchLook.edge)) }
        shortsWall("feed", shorts, onMenu, nav::openShort); cards(found, beside) { video -> WatchCard(video, { nav.show(it, model) }, onMenu) }; watchTail(videos)
    } } }
}

/** What Riff understood of a description, a line for each thing. */
private fun understood(plan: FeedPlan): List<String> = buildList {
    if (plan.subjects.isNotEmpty()) add(string(R.string.watch_feed_looks_for, plan.subjects.joinToString(" · ")))
    fun long(seconds: Int) = if (seconds % 3600 == 0) quantity(R.plurals.watch_feed_hours, seconds / 3600) else if (seconds % 60 == 0) quantity(R.plurals.watch_feed_minutes, seconds / 60) else quantity(R.plurals.watch_feed_seconds, seconds)
    if (plan.shortest > 0 && plan.longest > 0) add(string(R.string.watch_feed_between, long(plan.shortest), long(plan.longest))) else if (plan.longest > 0) add(string(R.string.watch_feed_at_most, long(plan.longest))) else if (plan.shortest > 0) add(string(R.string.watch_feed_at_least, long(plan.shortest)))
    if (plan.days > 0) add(quantity(R.plurals.watch_feed_days, plan.days)); if (plan.shorts) add(string(R.string.watch_feed_only_shorts)); if (plan.noLive) add(string(R.string.watch_feed_no_live)); if (plan.followed) add(string(R.string.watch_feed_followed))
    if (plan.without.isNotEmpty()) add(string(R.string.watch_feed_without, plan.without.joinToString(", "))) }

/** Where a feed is described and named. Below the field stands how it works, and what was understood so far. */
@Composable private fun FeedEditor(old: OwnFeed?, model: WatchModel, nav: WatchNav, padding: PaddingValues, onBack: () -> Unit, onDone: (OwnFeed) -> Unit) {
    var words by rememberSaveable { mutableStateOf(old?.words.orEmpty()) }; var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }; val plan = remember(words) { feedPlanOf(words) }; val list = rememberLazyListState()
    val full = old == null && model.ownFeeds.full; val given = name.trim().ifEmpty { plan.subjects.firstOrNull().orEmpty().replaceFirstChar(Char::titlecase) }.ifEmpty { if (plan.followed) string(R.string.watch_subscriptions) else "" }.take(NAME_LONG)
    if (old != null) androidx.activity.compose.BackHandler(onBack = onBack)
    UnderBars(list, padding, stays = true, bars = { WatchTop(string(if (old == null) R.string.watch_feed_new else R.string.watch_feed_edit), "watch_feed_editor_title", onBack) }) { under -> LazyColumn(Modifier.fillMaxSize().imePadding().testTag("watch_feed_editor"), list, under) { item("all") {
        Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.inset, vertical = WatchLook.gap), Arrangement.spacedBy(WatchLook.edge)) {
            Text(string(R.string.watch_feed_ask), color = White, style = WatchLook.name)
            FeedField(words, { words = it.take(FEED_WORDS_MOST) }, string(R.string.watch_feed_example), string(R.string.watch_feed_ask), "watch_feed_words", lines = 3)
            Text(string(R.string.watch_feed_help), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.testTag("watch_feed_help"))
            val lines = understood(plan); if (words.isNotBlank()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.pill).padding(WatchLook.edge).testTag("watch_feed_understood"), Arrangement.spacedBy(WatchLook.badgePadH)) {
                if (!plan.any) Text(string(R.string.watch_feed_unclear), color = White, style = WatchLook.body) else lines.forEach { Text(it, color = White, style = WatchLook.body) } }
            Text(string(R.string.watch_feed_name), color = White, style = WatchLook.name)
            FeedField(name, { name = it.replace('\n', ' ').take(NAME_LONG) }, given.ifEmpty { string(R.string.watch_feed_name) }, string(R.string.watch_feed_name), "watch_feed_name", lines = 1)
            if (full) Text(string(R.string.watch_feed_most, OwnFeeds.MOST), color = WatchLook.dim, style = WatchLook.body)
            Row { PillAction(WatchSigns.Tick, string(R.string.save), "watch_feed_save", light = true, enabled = plan.any && given.isNotEmpty() && !full) { onDone(OwnFeed(old?.id ?: UUID.randomUUID().toString(), given, words.trim())) } }
        } } } }
}
private const val NAME_LONG = 30
@Composable private fun FeedField(words: String, onWords: (String) -> Unit, hint: String, name: String, tag: String, lines: Int) = BasicTextField(words, onWords, Modifier.fillMaxWidth().semantics { contentDescription = name }.testTag(tag), textStyle = WatchLook.menu.copy(color = White), cursorBrush = SolidColor(WatchLook.accent), singleLine = lines == 1, minLines = lines, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)) { field ->
    Box(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.pill).padding(WatchLook.edge), contentAlignment = if (lines == 1) Alignment.CenterStart else Alignment.TopStart) { if (words.isEmpty()) Text(hint, color = WatchLook.dim, style = WatchLook.menu); field() } }
