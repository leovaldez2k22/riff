package com.musicglass.personal.watch

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.time.format.TextStyle as DayStyle

/** Where the numbers come from: YouTube's own page, YouTube's history of the week added up, or what this phone counted. */
internal enum class TimeFrom { YouTube, Estimate, Phone }
/** How long was watched, in milliseconds; null where it is not known. [days] are the last seven, today at the end. [partly]: the history goes back further than was read. */
internal data class TimeSpent(val from: TimeFrom, val today: Long?, val yesterday: Long?, val week: Long?, val average: Long?, val days: List<Long>? = null, val partly: Boolean = false, val guessed: Boolean = from == TimeFrom.Estimate)
/** Seven days, today at the end, and what follows from them. */
internal fun timeOf(days: List<Long>, from: TimeFrom, partly: Boolean = false) = TimeSpent(from, days.last(), days[days.size - 2], days.sum(), days.sum() / days.size, days, partly)

// ---- YouTube's own page. What it looks like for someone signed in is not known, so its words are read and not its shape.

private val HOURS = Regex("(\\d+)\\s*(?:hours?|hrs?|h)\\b", RegexOption.IGNORE_CASE); private val MINUTES = Regex("(\\d+)\\s*(?:minutes?|mins?|m)\\b", RegexOption.IGNORE_CASE); private val SECONDS = Regex("\\d+\\s*(?:seconds?|secs?|s)\\b", RegexOption.IGNORE_CASE)
/** "1 hr, 5 min" in milliseconds; null for words without a length of time. */
internal fun spentIn(text: String): Long? { val hours = HOURS.find(text)?.groupValues?.get(1)?.toLongOrNull(); val minutes = MINUTES.find(text)?.groupValues?.get(1)?.toLongOrNull()
    return if (hours == null && minutes == null) 0L.takeIf { SECONDS.containsMatchIn(text) } else ((hours ?: 0L) * 60L + (minutes ?: 0L)) * 60_000L }
/** Every label of an answer, in its order. */
private fun textsOf(root: JsonElement?): List<String> = buildList { fun visit(node: JsonElement?) { when (node) {
    is JsonArray -> node.forEach { visit(it) }
    is JsonObject -> { val said = words(node).trim(); if (said.isNotEmpty()) add(said) else node.forEach { (name, value) -> if (name != "responseContext" && name != "topbar" && name != "frameworkUpdates" && name != "accessibility" && name != "accessibilityData") visit(value) } }
    else -> Unit } }; visit(root) }
private val SPANS = listOf(Regex("\\btoday\\b", RegexOption.IGNORE_CASE), Regex("\\byesterday\\b", RegexOption.IGNORE_CASE), Regex("\\b(?:last|past) (?:7|seven) days\\b", RegexOption.IGNORE_CASE), Regex("\\bdaily average\\b", RegexOption.IGNORE_CASE))
/** Null unless at least two of its four numbers were found: one alone may be anything. */
internal fun readTimeWatched(root: JsonElement?): TimeSpent? { val texts = textsOf(root)
    val found = SPANS.map { span -> texts.indexOfFirst { span.containsMatchIn(it) }.takeIf { it >= 0 }?.let { at -> spentIn(texts[at].replace(span, " ")) ?: texts.getOrNull(at + 1)?.takeIf { next -> SPANS.none { it.containsMatchIn(next) } }?.let(::spentIn) } }
    return if (found.count { it != null } < 2) null else TimeSpent(TimeFrom.YouTube, found[0], found[1], found[2], found[3]) }
/** For the log: what kinds of parts an answer has, never its words. */
internal fun timeShape(root: JsonElement?): String { val kinds = LinkedHashMap<String, Int>(); fun visit(node: JsonElement?) { when (node) { is JsonArray -> node.forEach { visit(it) }; is JsonObject -> node.forEach { (name, value) -> if (name.endsWith("Renderer") || name.endsWith("ViewModel") || name == "elementRenderer") kinds[name] = (kinds[name] ?: 0) + 1; visit(value) }; else -> Unit } }
    visit(root["contents"]); return "contents=${root["contents"] != null} texts=${textsOf(root["contents"]).size} times=${textsOf(root["contents"]).count { spentIn(it) != null }} kinds=${kinds.entries.take(12).joinToString(",") { "${it.key}:${it.value}" }}" }

// ---- The history added up

/** How long a Short is taken to be: YouTube's history does not say. */
private const val SHORT_GUESS_MS = 30_000L; private const val WEEK = 7; private const val MOST_PAGES = 10; private const val FRESH_MS = 60_000L
/** How long the videos of each of the last seven days were watched, from how long they are and how far YouTube says they were seen. */
internal fun estimated(days: List<PastDay>, today: LocalDate): List<Long> { val spent = LongArray(WEEK)
    days.forEach { day -> val ago = dayOf(day.title, today)?.let { today.toEpochDay() - it.toEpochDay() } ?: return@forEach; if (ago in 0 until WEEK) spent[WEEK - 1 - ago.toInt()] += day.entries.sumOf { it.spentMs() } }
    return spent.toList() }
internal fun PastEntry.spentMs(): Long = (item as? WatchVideo)?.takeIf { it.seconds > 0 }?.let { it.seconds * 10L * it.watched.coerceIn(0, 100) } ?: if (brief) SHORT_GUESS_MS else 0L
/** Whether [days] reach back over the whole week. */
internal fun coversWeek(days: List<PastDay>, today: LocalDate): Boolean = days.asReversed().firstNotNullOfOrNull { dayOf(it.title, today) }?.let { it <= today.minusDays(WEEK.toLong()) } == true

private suspend fun WatchModel.estimate(today: LocalDate): TimeSpent? { var page = (past.page?.takeIf { System.currentTimeMillis() - past.since < FRESH_MS } ?: catalog.history().getOrNull())?.takeIf { it.days.any { day -> dayOf(day.title, today) != null } } ?: return null; var pages = 1; var broke = false
    while (!coversWeek(page.days, today) && pages < MOST_PAGES) { val next = page.next ?: break; val more = catalog.history(next).getOrNull(); if (more == null) { broke = true; break }; page = page.then(more); pages++ }
    val partly = broke || !coversWeek(page.days, today) && page.next != null; if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "time estimate pages=$pages days=${page.days.size} understood=${page.days.count { dayOf(it.title, today) != null }} partly=$partly")
    return timeOf(estimated(page.days, today), TimeFrom.Estimate, partly) }
/** By hook or by crook: YouTube's own numbers, else its history added up, else what this phone counted. */
private suspend fun WatchModel.timeSpent(phone: WatchTime, today: LocalDate): TimeSpent {
    suspend fun here() = timeOf(withContext(Dispatchers.IO) { phone.week(today.toEpochDay()) }, TimeFrom.Phone)
    if (!signedIn) return here()
    val told = catalog.timeWatched(); val added = estimate(today)
    // YouTube's page names no days that could be read, so the bars are taken from its history, and said to be.
    return (told?.copy(days = added?.days, guessed = added != null) ?: added ?: here()).also { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "time shown=${it.from} days=${it.days != null}") } }

// ---- The page

/** How long was watched: today, yesterday and the week, a bar for each day, and where that is known from. */
@Composable internal fun WatchTimeScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val context = LocalContext.current; val list = rememberLazyListState(); val today = remember { LocalDate.now() }; var turn by remember { mutableIntStateOf(0) }; var busy by remember { mutableStateOf(false) }
    var spent by remember(model) { mutableStateOf(model.spent?.takeIf { System.currentTimeMillis() - it.first < KEPT_MS }?.second) }
    LaunchedEffect(model, turn) { if (spent != null && turn == 0) return@LaunchedEffect; busy = true; try { spent = model.timeSpent(WatchTime(context), today).also { model.spent = System.currentTimeMillis() to it } } finally { busy = false } }
    UnderBars(list, padding, stays = true, bars = { WatchTop("", "watch_time_top", nav::back) }) { under -> WatchRefresh(busy, { turn++ }, under) { LazyColumn(Modifier.fillMaxSize().testTag("watch_time"), list, under) {
        item("name") { Text(string(R.string.watch_time_watched), color = White, style = WatchLook.title, modifier = Modifier.padding(horizontal = WatchLook.inset, vertical = WatchLook.gap).semantics { heading() }) }
        val known = spent; if (known == null) { item("wait") { WatchRowsWaiting(3) }; return@LazyColumn }
        known.days?.let { days -> item("bars") { WeekBars(days, today, WatchLook.heart, WatchLook.small, Modifier.padding(horizontal = WatchLook.inset).padding(bottom = WatchLook.inset)) } }
        item("numbers") { Column(Modifier.fillMaxWidth()) { TimeLine(R.string.watch_time_today, known.today, "watch_time_day"); TimeLine(R.string.watch_day_yesterday, known.yesterday, "watch_time_yesterday"); TimeLine(R.string.watch_time_week, known.week, "watch_time_week"); TimeLine(R.string.watch_time_average, known.average, "watch_time_average") } }
        item("from") { Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.inset, vertical = WatchLook.inset), Arrangement.spacedBy(WatchLook.gap)) {
            Text(string(when (known.from) { TimeFrom.YouTube -> R.string.watch_time_from_youtube; TimeFrom.Estimate -> R.string.watch_time_from_history; TimeFrom.Phone -> if (model.signedIn) R.string.watch_time_from_phone_failed else R.string.watch_time_from_phone }), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.testTag("watch_time_from"))
            if (known.from == TimeFrom.YouTube && known.guessed) Text(string(R.string.watch_time_bars_guess), color = WatchLook.dim, style = WatchLook.body)
            if (known.partly) Text(string(R.string.watch_time_partly), color = WatchLook.dim, style = WatchLook.body) } }
    } } }
}
private const val KEPT_MS = 300_000L

@Composable private fun TimeLine(label: Int, ms: Long?, tag: String) { if (ms != null) Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.inset).semantics(mergeDescendants = true) {}.testTag(tag), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
    Text(string(label), color = White, style = WatchLook.body, modifier = Modifier.weight(1f)); Text(timeWords(ms), color = White, style = WatchLook.button) } }

/** A bar for each of seven days, today in Watch's colour. */
private fun dayName(day: LocalDate, style: DayStyle): String = day.dayOfWeek.getDisplayName(style, Locale.getDefault())
@Composable internal fun WeekBars(week: List<Long>, today: LocalDate, high: Dp, style: TextStyle, modifier: Modifier = Modifier) { val motion = LocalMotionPolicy.current; val most = (week.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Row(modifier.fillMaxWidth().padding(top = WatchLook.gap), Arrangement.spacedBy(WatchLook.gap)) { week.forEachIndexed { i, ms -> val day = today.minusDays((week.lastIndex - i).toLong()); val last = i == week.lastIndex; val grown = remember { Animatable(if (motion.reduced) 1f else 0f) }; LaunchedEffect(Unit) { grown.animateTo(1f, GlassMotion.grown(i, motion)) }
        val said = "${dayName(day, DayStyle.FULL_STANDALONE)}, ${timeWords(ms)}"
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = said }, Arrangement.spacedBy(WatchLook.dot), Alignment.CenterHorizontally) { val ink = if (last) WatchLook.accent else WatchLook.stack
            Canvas(Modifier.fillMaxWidth().height(high)) { val tall = (size.height * ms / most * grown.value).coerceAtLeast(WatchLook.line.toPx()); drawRoundRect(ink, Offset(0f, size.height - tall), Size(size.width, tall), CornerRadius(minOf(WatchLook.dot.toPx(), tall / 2))) }
            Text(dayName(day, DayStyle.NARROW), color = if (last) White else WatchLook.dim, style = style) } } } }

/** The way to that page from the user's own. */
@Composable internal fun TimeRow(onOpen: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button) { uiHaptic(); onOpen() }.padding(horizontal = WatchLook.edge).testTag("watch_open_time"), Arrangement.spacedBy(WatchLook.card), Alignment.CenterVertically) {
    Icon(WatchSigns.Clock, null, tint = White); Text(string(R.string.watch_time_watched), color = White, style = WatchLook.body, modifier = Modifier.weight(1f)); Icon(WatchSigns.Right, null, tint = WatchLook.dim) }
