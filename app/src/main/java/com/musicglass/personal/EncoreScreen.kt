package com.musicglass.personal

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Encore (feature 12; a page of its own since 0.46.0): the period and its time, then everything played in it as a heap of covers,
 * and under it the same listening told in days, hours, facts, lists and coins. Everything is read off the main thread from the
 * daily totals; the page follows the signed-in account and the phone's own files.
 */
@Composable internal fun EncoreScreen(model: ShellModel, bottom: Dp, provider: YouTubeMusicProvider, playback: PlaybackGateway,
    onNotice: (String) -> Unit, process: AppContainer = AppContainer.get(LocalContext.current)) {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val io = process.runtime.dispatchers.io
    val revision by process.history.revision.collectAsStateWithLifecycle()
    val accountKey = remember(provider.authRevision, provider.storageRevision) { provider.storageScopeKey() }
    val scopes = remember(accountKey) { encoreScopes(accountKey) }
    val today = remember(revision) { LocalDate.now() }; val firstDay = remember { EncorePeriod.firstDayOfWeek() }
    var rangeIndex by rememberSaveable { mutableIntStateOf(EncoreRange.Week.ordinal) }
    var anchor by rememberSaveable { mutableStateOf(today.toString()) }
    var chosenKind by rememberSaveable { mutableStateOf(EncoreKind.ALBUM) }
    var sort by rememberSaveable { mutableStateOf(EncoreSort.Minutes) }
    var all by rememberSaveable { mutableStateOf(false) }
    // The heap that has fallen already: on the way back to the page it lies there.
    var fallen by rememberSaveable { mutableStateOf("") }
    var genresOn by remember { mutableStateOf(encoreGenresOn(context)) }; var genresFound by remember { mutableIntStateOf(0) }; var finding by remember { mutableStateOf(false) }
    var goalHours by remember { mutableIntStateOf(encoreGoalHours(context)) }
    var summary by remember { mutableStateOf<EncoreSummary?>(null) }; var more by remember { mutableStateOf<EncoreMore?>(null) }; var nearest by remember { mutableStateOf<List<LocalDate>>(emptyList()) }
    var historyStart by remember { mutableStateOf<LocalDate?>(null) }; var failed by remember { mutableStateOf(false) }; var again by remember { mutableIntStateOf(0) }; var told by remember { mutableStateOf(false) }
    var story by remember { mutableStateOf<EncorePeriod?>(null) }; var settings by rememberSaveable { mutableStateOf(false) }
    var close by remember { mutableStateOf<CloseUp?>(null) }; var first by remember { mutableStateOf<LocalDate?>(null) }
    var saving by remember { mutableStateOf<List<ProviderTrack>?>(null) }; var csvFor by remember { mutableStateOf<EncoreSummary?>(null) }
    LaunchedEffect(Unit) { withContext(io) { EncoreRecap.schedule(context) } }
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val chosen = csvFor; csvFor = null
        if (uri != null && chosen != null) scope.launch {
            val ok = withContext(io) { runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(encoreCsv { chosen.top(it, EncoreSort.Minutes) }.toByteArray(Charsets.UTF_8)) } }.isSuccess }
            onNotice(string(if (ok) R.string.encore_csv_saved else R.string.encore_csv_failed))
        }
    }
    val range = EncoreRange.entries[rangeIndex]
    val period = remember(range, anchor, historyStart) { EncorePeriod.containing(range, LocalDate.parse(anchor), firstDay, historyStart) }
    LaunchedEffect(scopes, range, anchor, revision, genresOn, genresFound, again) {
        val now = System.currentTimeMillis()
        val read = withContext(io) { suspendCatching {
            process.stateReady.await(); val start = process.encore.historyStart(scopes)
            val one = process.encore.summary(scopes, EncorePeriod.containing(range, LocalDate.parse(anchor), firstDay, start), now)
            Triple(start, one, if (one.empty) process.encore.nearestHeard(scopes, one.period) else emptyList())
        }.getOrNull() }
        failed = read == null; if (read == null) return@LaunchedEffect
        historyStart = read.first; nearest = read.third; summary = read.second
        // The rest of the page after the heap, which is all there is to see at first.
        more = withContext(io) { suspendCatching { process.encore.more(scopes, read.second, today, now) }.getOrNull() } ?: more; told = true
    }
    val artistPhotos = rememberEncoreArtistPhotos(summary, scopes, provider, process)
    // The optional genre lookup (12.4): only with the setting on, on Wi-Fi, for the top artists of all time.
    LaunchedEffect(genresOn, scopes) {
        finding = genresOn; if (!genresOn) return@LaunchedEffect
        val found = withContext(io) { suspendCatching {
            val artists = process.encore.top(scopes, EncorePeriod.containing(EncoreRange.All, today, firstDay, process.encore.historyStart(scopes)), EncoreKind.ARTIST, EncoreSort.Minutes, ENCORE_GENRE_ARTISTS)
            process.encoreGenres.refresh(artists.map { it.title })
        }.getOrDefault(0) }
        finding = false; if (found > 0) genresFound += found
    }

    val list = rememberLazyListState(); var started by remember { mutableStateOf(list.firstVisibleItemIndex == 0) }; val keeper = remember { HeapKeeper() }; val motion = LocalMotionPolicy.current
    // What is shown belongs to the period that was asked for, or it is not there yet.
    val current = summary?.takeIf { it.period == period }; val below = more?.takeIf { it.period == period }
    val kinds = current?.let(::encoreKinds).orEmpty(); val kind = chosenKind.takeIf { it in kinds } ?: kinds.firstOrNull { it == EncoreKind.ALBUM } ?: kinds.firstOrNull() ?: chosenKind
    // Back at a place further down, the list waits for the parts above it; with fewer parts it would start over.
    if (!started && (told || failed)) started = true
    fun go(next: EncorePeriod) { rangeIndex = next.range.ordinal; anchor = next.start.toString(); all = false; scope.launch { if (motion.reduced) list.scrollToItem(0) else list.animateScrollToItem(0) } }
    val back = period.previous()?.takeIf { p -> range != EncoreRange.All && historyStart?.let { p.end.isAfter(it) } == true }; val next = period.next(today)
    fun step(forward: Boolean) { (if (forward) next else back)?.let { uiHaptic(HapticCue.Selection); anchor = it.start.toString(); all = false } }
    fun photos(items: List<EncoreItem>) = if (current != null && items.firstOrNull()?.kind == EncoreKind.ARTIST) items.withArtistPhotos(artistPhotos, current.top(EncoreKind.SONG)) else items
    fun up(item: EncoreItem, from: CoverSpot?, place: Int?, heap: Boolean = false) { first = null; close = CloseUp(photos(listOf(item)).first(), from, place, heap); scope.launch { first = withContext(io) { suspendCatching { process.encore.history(scopes, item.kind, item.key, today)?.firstDay }.getOrNull() } } }
    // A year that is over (or nearly) has its own story; one with too little in it keeps the ordinary one.
    val toyYear = period.start.year.takeIf { range == EncoreRange.Year && toyboxOpens(it, today) }; val toyReady = rememberToyboxReady(scopes, toyYear, process) == true

    story?.let { shown -> EncoreStories(scopes, shown, process, onClose = { story = null }, onPeriod = { story = it }) }
    saving?.let { tracks -> SaveTracksPlaylistDialog(provider, string(R.string.encore_playlist_name, encorePeriodLabel(period, today)), tracks, onDismiss = { saving = null }) { name, count -> saving = null; onNotice(string(R.string.encore_saved_playlist, count, name)) } }
    if (settings) EncoreSettingsSheet(goalHours, { uiHaptic(); goalHours = it; setEncoreGoalHours(context, it) }, genresOn, finding, { on -> genresOn = on; setEncoreGenresOn(context, on); if (!on) scope.launch { withContext(io) { process.encoreGenres.clear() } } }, current?.estimated == true) { settings = false }
    close?.let { shown -> val item = shown.item; val track = item.track(); val page = encoreRoute(item); val history = Route.encoreDetail(item.kind, item.key, item.title)
        EncoreCloseUp(shown, first, encorePeriodInside(period, today),
            onPlay = if (track != null) ({ scope.launch { playRealTrack(provider, playback, track, onNotice) } }) else page?.let { { scope.launch { playCollectionCard(provider, playback, ProviderHomeCard(item.title, item.subtitle, item.artwork, browseId = it.id, kind = if (item.kind == EncoreKind.ALBUM) CatalogKind.Album else CatalogKind.Artist), false, onNotice) } } },
            onOpen = page?.let { { model.push(it) } }, onHistory = history?.let { { model.push(it) } }) { close = null } }

    val tone = rememberEncoreTone(current?.top(EncoreKind.SONG).orEmpty().take(3).map { it.artwork })
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(); val side = WindowInsets.displayCutout.asPaddingValues(); val direction = LocalLayoutDirection.current
    BoxWithConstraints(Modifier.fillMaxSize().drawBehind { drawRect(tone.value); drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .04f), Color.Black.copy(alpha = .42f))))
        drawRect(Brush.radialGradient(listOf(White.copy(alpha = .15f), Color.Transparent), Offset(size.width / 2, size.height * .2f), size.width * .9f)) }.padding(start = side.calculateStartPadding(direction), end = side.calculateEndPadding(direction)).testTag("encore_page")) {
        val heapHigh = (maxHeight - RiffEncorePage.notHeap).coerceIn(RiffEncorePage.heapLeast, RiffEncorePage.heapMost); val id = "$period|$kind|$scopes"; val between = Modifier.padding(top = RiffEncorePage.between)
        if (started) LazyColumn(Modifier.fillMaxSize().testTag("encore_list"), list, PaddingValues(bottom = bottom + RiffSpace.section)) {
            item(key = "top") { Column(Modifier.fillMaxWidth().padding(top = status + RiffSpace.item)) {
                Column(Modifier.encoreColumn(), Arrangement.spacedBy(RiffSpace.rowGap)) {
                    EncoreTitle(current, current != null && encoreStorySeen(context, current.period), model::back, { settings = true }) { if (toyReady && toyYear != null) ToyboxActivity.open(context, toyYear) else story = period }
                    EncoreRanges(range, { if (it != range) { rangeIndex = it.ordinal; anchor = today.toString(); all = false } }) { story = EncorePeriod.containing(it, today, firstDay, historyStart) }
                    EncoreTime(encorePeriodLabel(period, today), current, back != null, next != null, ::step)
                }
                Spacer(Modifier.height(RiffSpace.item)); EncoreKindChips(current, kind) { if (it != kind) { chosenKind = it; all = false } }
                Spacer(Modifier.height(RiffSpace.item)); if (current != null) EncoreLine(current, goalHours) else EncoreLineQuiet()
                when {
                    current?.empty == true -> EncoreNothing(heapHigh, nearest.map { EncorePeriod.containing(range, it, firstDay, historyStart) }, today) { uiHaptic(); anchor = it.start.toString() }
                    current != null -> EncoreHeap(keeper, id, photos(current.top(kind)), kind, heapHigh, fallen == id, close?.takeIf { it.heap }?.item?.key, { if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset else 0 }, { fallen = id }) { item, from -> up(item, from, photos(current.top(kind)).indexOfFirst { it.key == item.key } + 1, heap = true) }
                    else -> Box(Modifier.fillMaxWidth().height(heapHigh).encoreFloor(), Alignment.Center) { if (failed) ContentProblem(string(R.string.encore_failed), { again++ }) else Text(string(R.string.encore_loading), color = Color.Transparent, modifier = Modifier.testTag("encore_loading")) }
                }
            } }
            if (!historyEnabled(context)) item(key = "off") { Column(between.encoreColumn().testTag("encore_off"), Arrangement.spacedBy(RiffSpace.rowGap)) {
                Text(string(R.string.encore_history_off), color = White, style = RiffEncorePage.detail)
                ChoiceChip(string(R.string.encore_open_privacy), false, "encore_open_privacy", RiffEncorePage.chip) { uiHaptic(); model.push(Route.Settings(SettingsSection.PrivacyData)) } } }
            if (toyboxSeason(today) != null) item(key = "toybox") { ToyboxCard(provider, Modifier.padding(top = RiffSpace.section).encoreColumn(), process = process) }
            if (current != null && !current.empty) {
                if (range != EncoreRange.Day && below != null && current.bars.count { it.listenedMs > 0 } > 1) item(key = "biggest") { Box(between) { key(period) { EncoreBiggest(current, below.covers, ::go) } } }
                if (below != null && current.goldenHour != null) item(key = "dial") { Box(between) { key(period) { EncoreDial(below.hours, current.weekHours, firstDay) { item, from -> up(item, from, null) } } } }
                if (below != null && below.facts.isNotEmpty()) item(key = "facts") { EncoreFactCards(below.facts, range, today, list, "facts", status) { item, from -> up(item, from, null) } }
                val top = photos(current.top(kind, sort))
                if (top.isNotEmpty()) {
                    val style = EncoreTopStyle(sort, current.previousListenedMs != null, { item, place, from -> up(item, from, place + 1) }) { item, held, done -> EncoreRowMenu(item, held, done, { encoreOpen(it, model, provider, playback, onNotice, scope) }, provider, playback, onNotice) }
                    item(key = "top_head") { Box(between) { EncoreTopHead(kind, sort) { sort = if (sort == EncoreSort.Minutes) EncoreSort.Plays else EncoreSort.Minutes } } }
                    item(key = "poster") { EncorePoster(top.take(3), style) }
                    val rows = top.take(if (all) ENCORE_TOP_LIMIT else ENCORE_TOP_FIRST).drop(3)
                    itemsIndexed(rows, key = { _, it -> "row:" + it.kind + it.key }, contentType = { _, _ -> "row" }) { i, item -> EncoreTopRow(item, i + 3, style) }
                    item(key = "top_end") { EncoreTopEnd(top.size, all, current.habits.sources) { all = !all } }
                }
                if (below != null && below.days.isNotEmpty()) { val months = encoreMonths(period, historyStart, today).filter { m -> range == EncoreRange.Month || current.daily.any { it.value > 0 && it.key.year == m.year && it.key.month == m.month } }; val most = current.daily.filterKeys { day -> months.any { it.year == day.year && it.month == day.month } }.values.maxOrNull() ?: 0
                    if (months.isNotEmpty()) item(key = "every_day") { Column(between) { EncoreHeading(string(R.string.encore_calendar)); EncoreWeekdays(firstDay) } }
                    itemsIndexed(months, key = { _, it -> "month:$it" }, contentType = { _, _ -> "month" }) { _, month -> EncoreMonth(month, months.size > 1, current.daily, below.days, most, firstDay, today, ::go) }
                }
            }
            if (below != null) {
                if (below.forgotten.size >= 3) item(key = "loved") { Box(between) { EncoreMemories(string(R.string.encore_loved), "encore_loved", below.forgotten.map { (item, day) -> item to string(R.string.encore_last_played, item.subtitle, encoreShortDay(day, today)) }) { item, from -> up(item, from, null) } } }
                if (below.onThisDay.isNotEmpty()) item(key = "on_this_day") { Box(between) { EncoreMemories(string(R.string.encore_on_this_day), "encore_on_this_day", below.onThisDay.map { it to string(R.string.encore_value_line, it.subtitle, today.year.minus(1).toString()) }) { item, from -> up(item, from, null) } } }
                if (below.coins.isNotEmpty() && historyStart != null) item(key = "coins") { Box(between) { EncoreCoinRow(below.coins, today, list) } }
            }
            val songs = current?.top(EncoreKind.SONG, EncoreSort.Minutes).orEmpty()
            if (current != null && songs.isNotEmpty()) item(key = "end") { val tracks = songs.mapNotNull { item -> item.track()?.let { item to it } }.take(ENCORE_FAN)
                // Riff's own playlist create, so the account write is the one the owner starts here, never automatic.
                Box(between) { EncoreEnd(tracks.map { it.first }, list, "end", { playback.playCollection(tracks.map { it.second }, 0, string(R.string.encore_play_top, tracks.size)) }, if (tracks.size > 1 && provider.capabilities.editPlaylists.available) ({ saving = tracks.map { it.second } }) else null) { csvFor = current; saveCsv.launch(encoreCsvName(current.period)) } } }
        }
    }
}

/** The floor of the heap, also where there is nothing on it. */
private fun Modifier.encoreFloor() = drawBehind { drawRect(Brush.horizontalGradient(listOf(Color.Transparent, White.copy(alpha = .42f), Color.Transparent)), Offset(0f, size.height - RiffEncorePage.floor.toPx()), Size(size.width, RiffEncorePage.floor.toPx())) }

/** A period without listening: the empty floor, and the way to the nearest ones that have some. */
@Composable private fun EncoreNothing(height: Dp, others: List<EncorePeriod>, today: LocalDate, onGo: (EncorePeriod) -> Unit) = Column(Modifier.fillMaxWidth().heightIn(min = height).encoreFloor().padding(RiffEncorePage.edge).testTag("encore_empty"), Arrangement.spacedBy(RiffSpace.rowGap, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Text(string(R.string.encore_empty), color = White, style = RiffEncorePage.song, textAlign = TextAlign.Center)
    others.distinct().forEach { one -> ChoiceChip(string(R.string.encore_go_to, encorePeriodLabel(one, today)), false, "encore_go_to", RiffEncorePage.chip) { onGo(one) } }
}

/** The page's ground: the strongest colour among the covers of the top songs. */
@Composable private fun rememberEncoreTone(covers: List<String?>): State<Color> {
    if (BlackPages.on) return BlackPages.ground
    val found = List(3) { rememberArtworkTargetColorState(covers.getOrNull(it)).value }.take(covers.size.coerceAtLeast(1))
    val strongest = found.maxBy { maxOf(it.red, it.green, it.blue) - minOf(it.red, it.green, it.blue) }
    return animateColorAsState(pageTone(strongest, PageColour.ENCORE), GlassMotion.timed(PageColour.EASE_MS, LocalMotionPolicy.current), label = "encore colour")
}

/** An album's or artist's page, when Riff knows its id. */
internal fun encoreRoute(item: EncoreItem): Route.Collection? = when (item.kind) {
    EncoreKind.ALBUM -> Route.collection(item.key.takeUnless { it.startsWith("name:") }, item.title)
    EncoreKind.ARTIST -> Route.collection(item.key.takeIf { it.startsWith("id:") }?.removePrefix("id:"), item.title)
    else -> null
}
/** From a row's menu: a song plays, an album or an artist opens its page. */
private fun encoreOpen(item: EncoreItem, model: ShellModel, provider: YouTubeMusicProvider, playback: PlaybackGateway, onNotice: (String) -> Unit, scope: CoroutineScope) {
    if (item.kind == EncoreKind.SONG) item.track()?.let { track -> scope.launch { playRealTrack(provider, playback, track, onNotice) } } ?: onNotice(string(R.string.encore_open_on_phone)) else encoreRoute(item)?.let(model::push)
}

@Composable internal fun EncoreCard(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().riffGlass(GlassRole.Card, RiffRadius.hero, backdrop = LocalPageBackdrop.current, kyant = true).padding(RiffSpace.block),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) { content() }
}

@Composable internal fun SectionTitle(text: String) {
    Text(text, color = White, style = RiffText.sectionHeading, modifier = Modifier.semantics { heading() })
}

@Composable internal fun HabitLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, fontSize = RiffType.body, modifier = Modifier.weight(1f))
        Text(value, color = White, fontSize = RiffType.body, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.4f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

/** How long was listened this week, or in the week a Sunday looks back on. Null until it is known. */
@Composable internal fun encoreWeek(provider: YouTubeMusicProvider, sunday: Boolean = false, process: AppContainer = AppContainer.get(LocalContext.current)): Long? {
    val revision by process.history.revision.collectAsStateWithLifecycle()
    val accountKey = remember(provider.authRevision, provider.storageRevision) { provider.storageScopeKey() }
    var week by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(accountKey, revision) {
        val scopes = encoreScopes(accountKey)
        week = withContext(process.runtime.dispatchers.io) {
            suspendCatching {
                process.stateReady.await()
                process.encore.quick(scopes, EncorePeriod.containing(EncoreRange.Week, if (sunday) encoreRecapDay(LocalDate.now()) else LocalDate.now(), EncorePeriod.firstDayOfWeek(), null)).first
            }.getOrNull()
        }
    }
    return week
}

/**
 * Feature 12.6: the Encore card at the top of Library: this week's time and the story ring. As Home's Sunday row
 * ([sunday]) it names the week that is ending and stays away until that week has some listening.
 */
@Composable internal fun EncoreLibraryCard(model: ShellModel, provider: YouTubeMusicProvider, sunday: Boolean = false,
    process: AppContainer = AppContainer.get(LocalContext.current)) {
    val week = encoreWeek(provider, sunday, process)
    if (sunday && (week ?: 0L) <= 0L) return
    Row(Modifier.fillMaxWidth().riffGlass(GlassRole.Card, RiffRadius.card, backdrop = LocalPageBackdrop.current, kyant = true).clip(RoundedCornerShape(RiffRadius.card))
        .clickable { uiHaptic(); model.push(Route.Encore) }.padding(RiffSpace.block).testTag(if (sunday) "home_encore" else "library_encore"),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(string(if (sunday) R.string.encore_your_week else R.string.encore), color = White, style = RiffText.rowTitle)
            week?.let { Text(string(R.string.encore_this_week_value, encoreDuration(it)), color = Muted, fontSize = RiffType.detail) }
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Muted)
    }
}
