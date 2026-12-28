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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.json.JsonElement

/** What videos are about, in YouTube's own words, as far as its answers said so while Riff was open. */
internal object VideoTopics { private const val MOST = 400
    private val known = object : LinkedHashMap<String, String>() { override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > MOST }
    fun of(id: String): String? = synchronized(known) { known[id] }
    fun learn(answer: JsonElement?) { val id = answer["videoDetails"]["videoId"].string ?: return; val said = answer["microformat"]; val topic = (said["playerMicroformatRenderer"]["category"].string ?: said["microformatDataRenderer"]["category"].string)?.takeIf { it.isNotBlank() } ?: return; synchronized(known) { known[id] = topic.take(60) } } }
/** Time by topic lies beside time by channel, under a name no channel has. */
internal const val TOPIC_SPENT = "topic:"
internal fun WatchModel.topicNow(): String { val now = video; return if (shortPlays) string(R.string.watch_shorts) else now?.let { VideoTopics.of(it.id) } ?: if (now != null && soundsLikeMusic(now)) string(R.string.watch_topic_music) else "" }

/** YouTube says what a video is about some seconds after it began; until then its time is held back, and counts as "not known" only when the next one plays. */
internal class TopicClock(private val add: (topic: String, ms: Long) -> Unit) { private var last: String? = null; private var held = 0L
    fun goes(id: String, topic: String, ms: Long) { if (id != last) { if (held > 0) add("", held); held = 0; last = id }; if (topic.isEmpty()) held += ms else { add(topic, held + ms); held = 0 } } }

/** One line of the statistics. */
internal data class Share(val id: String, val name: String, val ms: Long)
/** Who or what had the most of [spent], the most first; what is over [most] lines becomes the last one, without a name. */
internal fun shares(spent: List<SpentOn>, topics: Boolean, most: Int = 20): List<Share> { val all = spent.filter { it.channel.startsWith(TOPIC_SPENT) == topics }.groupBy { it.channel }.map { (id, those) -> Share(id, those.maxBy { it.day }.name, those.sumOf { it.ms }) }.sortedByDescending { it.ms }
    return if (all.size <= most) all else all.take(most - 1) + Share("", "", all.drop(most - 1).sumOf { it.ms }) }
/** The time of all channels together; topics would count it twice. */
internal fun wholeTime(spent: List<SpentOn>): Long = spent.filterNot { it.channel.startsWith(TOPIC_SPENT) }.sumOf { it.ms }
/** Milliseconds of each month of [year], January first. */
internal fun byMonth(spent: List<SpentOn>, year: Int): List<Long> { val sums = LongArray(12); spent.forEach { one -> if (!one.channel.startsWith(TOPIC_SPENT)) LocalDate.ofEpochDay(one.day).let { if (it.year == year) sums[it.monthValue - 1] += one.ms } }; return sums.toList() }
/** The longest row of days with something watched. */
internal fun longestRow(days: Collection<Long>): Int { var best = 0; var now = 0; var last = Long.MIN_VALUE; days.toSortedSet().forEach { day -> now = if (day == last + 1) now + 1 else 1; last = day; best = maxOf(best, now) }; return best }

private val SPANS = listOf(R.string.watch_stats_week to 6L, R.string.watch_stats_month to 29L, R.string.watch_stats_year to 364L)
internal val STAT_INKS = listOf(0xFFFF7AD1, 0xFF7CC7FF, 0xFF5FE39A, 0xFFFFB36B, 0xFFC9A7FF, 0xFFFFE27A, 0xFFFF8FA3, 0xFF7BE0E0).map { Color(it) }

/** Whom and what the time went to: channels or topics, over a week, a month or a year. */
@Composable internal fun WatchStatsScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) { val list = rememberLazyListState(); var span by rememberSaveable { mutableIntStateOf(0) }; var topics by rememberSaveable { mutableStateOf(false) }; val today = remember { LocalDate.now() }; val from = today.toEpochDay() - SPANS[span].second
    val spent = model.kept(null as List<SpentOn>?) { spent(model.owner, today.toEpochDay() - 364L) }; val here = remember(spent, from) { spent?.filter { it.day >= from } }; val lines = remember(here, topics) { here?.let { shares(it, topics) } }; val whole = here?.let(::wholeTime) ?: 0L
    UnderBars(list, padding, stays = true, bars = { WatchTop(string(R.string.watch_stats), "watch_stats_top", nav::back) }) { under -> LazyColumn(Modifier.fillMaxSize().testTag("watch_stats"), list, under) {
        item("spans") { Row(Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap), Arrangement.spacedBy(WatchLook.gap)) { SPANS.forEachIndexed { at, (name, _) -> WatchChip(string(name), at == span, "watch_stats_span:$at") { span = at } } } }
        item("kinds") { Row(Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap), Arrangement.spacedBy(WatchLook.gap)) { WatchChip(string(R.string.watch_stats_channels), !topics, "watch_stats_channels") { topics = false }; WatchChip(string(R.string.watch_stats_topics), topics, "watch_stats_topics") { topics = true } } }
        if (lines == null) return@LazyColumn
        if (lines.isEmpty()) { item("none") { Column(Modifier.padding(horizontal = WatchLook.edge)) { ContentEmpty(string(R.string.watch_stats_none)) } }; return@LazyColumn }
        item("whole") { Column(Modifier.padding(horizontal = WatchLook.inset, vertical = WatchLook.gap)) { Text(timeWords(whole), color = White, style = WatchLook.title, modifier = Modifier.testTag("watch_stats_whole")); Text(string(R.string.watch_stats_whole), color = WatchLook.dim, style = WatchLook.body) } }
        itemsIndexed(lines, { _, one -> "$topics:${one.id}" }) { at, one -> ShareLine(one, at, lines.first().ms, whole, topics) { nav.open(WatchRoute.Channel(one.id, one.name)) } }
        item("from") { Text(string(R.string.watch_stats_from), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(WatchLook.inset)) } } } }
@Composable private fun ShareLine(one: Share, at: Int, most: Long, whole: Long, topics: Boolean, onOpen: () -> Unit) { val motion = LocalMotionPolicy.current; val grown = remember(one.id) { Animatable(if (motion.reduced) 1f else 0f) }; LaunchedEffect(one.id) { grown.animateTo(1f, GlassMotion.settle(motion)) }
    val name = if (one.id == SHORTS_SPENT) string(R.string.watch_shorts) else one.name.ifBlank { string(if (one.id.isEmpty()) R.string.watch_stats_rest else if (topics) R.string.watch_topic_unknown else R.string.watch_stats_nameless) }; val ink = STAT_INKS[at % STAT_INKS.size]; val opens = !topics && one.id.startsWith("UC")
    Column(Modifier.fillMaxWidth().then(if (opens) Modifier.clickable(role = Role.Button) { uiHaptic(); onOpen() } else Modifier).heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.inset, vertical = WatchLook.gap).semantics(mergeDescendants = true) {}.testTag("watch_stats_line:${one.id}"), Arrangement.spacedBy(WatchLook.badgePadH)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) { Text(name, color = White, style = WatchLook.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); Text(timeWords(one.ms), color = White, style = WatchLook.body); if (whole > 0) Text("${(one.ms * 100 / whole).coerceAtMost(100)} %", color = WatchLook.dim, style = WatchLook.body) }
        Canvas(Modifier.fillMaxWidth().height(WatchLook.badgeEdge)) { val round = CornerRadius(size.height / 2); drawRoundRect(WatchLook.slot, cornerRadius = round); val wide = (size.width * one.ms / most.coerceAtLeast(1L) * grown.value).coerceAtLeast(size.height); drawRoundRect(Brush.horizontalGradient(listOf(ink.copy(alpha = .65f), ink), endX = wide), Offset.Zero, Size(wide, size.height), round) } } }
