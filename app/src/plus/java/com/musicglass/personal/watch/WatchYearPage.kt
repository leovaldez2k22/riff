package com.musicglass.personal.watch

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.lyricCardShareIntent
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.key
import com.musicglass.personal.rememberLoopClock
import kotlinx.coroutines.delay

private enum class YearPart(val inks: List<Long>) { Whole(listOf(0xFF3A0CA3, 0xFFF72585, 0xFFF9844A)), Channels(listOf(0xFF05668D, 0xFF02C39A, 0xFFF0F3BD)), Topics(listOf(0xFF7209B7, 0xFF4CC9F0, 0xFFF72585)), Months(listOf(0xFF9D0208, 0xFFFFBA08, 0xFFE85D04)), Best(listOf(0xFF0B3D91, 0xFF56CFE1, 0xFF9D4EDD)), Row(listOf(0xFF1B4332, 0xFF95D5B2, 0xFFFFD166)), All(listOf(0xFFB5179E, 0xFFFFBE0B, 0xFF3A86FF)) }
/** Only what there is something to say of. */
private fun parts(tale: YearTale) = YearPart.entries.filter { when (it) { YearPart.Channels -> tale.channels.isNotEmpty(); YearPart.Topics -> tale.topics.size > 1; YearPart.Months -> tale.months.count { ms -> ms > 0 } > 1; YearPart.Best -> tale.best != null; YearPart.Row -> tale.row > 1; else -> true } }
private const val PART_MS = 7_000

/** The year, one thing after another, each in colours of its own. A tap at the right goes on, at the left back; holding it stops the clock. */
@Composable internal fun WatchYearScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) { val context = LocalContext.current; val scope = rememberCoroutineScope(); val now = remember { LocalDate.now().year }; var year by rememberSaveable { mutableIntStateOf(now) }; val tale = key(year) { model.kept(null as YearTale?) { tale(model.owner, year) } }
    var reads by remember { mutableStateOf<LocalDate?>(null) }; var reading by remember { mutableStateOf(false) }
    fun adds() { if (reading) return; reading = true; scope.launch { try { val whole = model.addPast(year) { reads = it }; model.notice(string(if (whole) R.string.watch_year_added else R.string.watch_year_partly)) } finally { reading = false; reads = null } } }
    val said = if (reading) reads?.let { string(R.string.watch_year_reads, dateWords(it)) } ?: string(R.string.watch_year_reading) else null
    Box(Modifier.fillMaxSize().testTag("watch_year")) { val one = tale; if (one == null) return@Box
        if (one.empty) { YearLight(YearPart.Whole); Column(Modifier.align(Alignment.Center).widthIn(max = WatchLook.barMost).padding(WatchLook.inset), Arrangement.spacedBy(WatchLook.inset), Alignment.CenterHorizontally) { Text(string(R.string.watch_year_none), color = White, style = WatchLook.heading, textAlign = TextAlign.Center); PastPart(model, said, ::adds) } }
        else YearStory(one, model, said, padding, ::adds) { scope.launch { val card = withContext(Dispatchers.Default) { yearCard(one) }; val sends = withContext(Dispatchers.IO) { runCatching { lyricCardShareIntent(context, card) }.getOrNull() }; if (sends != null) tried(model) { context.startActivity(Intent.createChooser(sends, string(R.string.share)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } } }
        Row(Modifier.padding(padding).padding(top = WatchLook.badgeEdge, start = WatchLook.gap, end = WatchLook.gap).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { WatchRound(WatchSigns.Back, string(R.string.back), "watch_back") { nav.back() }; Text(string(R.string.watch_year), color = White, style = WatchLook.page, modifier = Modifier.weight(1f).padding(horizontal = WatchLook.gap))
            listOf(now - 1, now).forEach { which -> WatchChip("$which", year == which, "watch_year:$which") { year = which } } } } }
@Composable private fun PastPart(model: WatchModel, said: String?, onAdd: () -> Unit) { if (!model.signedIn) return
    if (said != null) Text(said, color = White, style = WatchLook.body, textAlign = TextAlign.Center, modifier = Modifier.testTag("watch_year_reads")) else { Choice(string(R.string.watch_year_add), "watch_year_add", WatchLook.shade, White, onAdd); Text(string(R.string.watch_year_add_help), color = White.copy(alpha = .8f), style = WatchLook.small, textAlign = TextAlign.Center) } }

@Composable private fun YearStory(tale: YearTale, model: WatchModel, said: String?, padding: PaddingValues, onAdd: () -> Unit, onShare: () -> Unit) { val all = remember(tale) { parts(tale) }; var at by rememberSaveable(tale.year) { mutableIntStateOf(0) }; val here = at.coerceIn(0, all.lastIndex); val motion = LocalMotionPolicy.current; val gone = remember { Animatable(0f) }; var held by remember { mutableStateOf(false) }
    fun turn(by: Int) { val to = (here + by).coerceIn(0, all.lastIndex); if (to != here) { uiHaptic(HapticCue.Selection); at = to } }
    // Whoever asked for less motion turns the pages alone.
    LaunchedEffect(here) { gone.snapTo(0f) }; LaunchedEffect(here, held, motion.reduced) { if (motion.reduced || held || here == all.lastIndex) return@LaunchedEffect; gone.animateTo(1f, tween((PART_MS * (1f - gone.value)).toInt().coerceAtLeast(1), easing = LinearEasing)); turn(1) }
    Box(Modifier.fillMaxSize().pointerInput(all.size, here) { detectTapGestures(onPress = { held = true; tryAwaitRelease(); held = false }) { turn(if (it.x < size.width / 3f) -1 else 1) } }.semantics { customActions = listOf(CustomAccessibilityAction(string(R.string.watch_next)) { turn(1); true }, CustomAccessibilityAction(string(R.string.watch_previous)) { turn(-1); true }) }.testTag("watch_year_story")) {
        AnimatedContent(here, Modifier.fillMaxSize(), label = "year", transitionSpec = { (fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) + scaleIn(GlassMotion.settle(motion), if (motion.reduced) 1f else .92f)) togetherWith fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)) }) { which -> val part = all[which.coerceIn(0, all.lastIndex)]
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { YearLight(part); Column(Modifier.widthIn(max = WatchLook.barMost).fillMaxWidth().padding(padding).padding(horizontal = WatchLook.under).padding(top = WatchLook.nav).testTag("watch_year_part:${part.name}"), Arrangement.spacedBy(WatchLook.inset), Alignment.CenterHorizontally) { YearWords(part, tale, model, said, onAdd, onShare) } } }
        Row(Modifier.fillMaxWidth().padding(padding).padding(horizontal = WatchLook.inset), Arrangement.spacedBy(WatchLook.dot)) { all.indices.forEach { i -> Box(Modifier.weight(1f).height(WatchLook.dot).clip(CircleShape).background(White.copy(alpha = .3f)).drawBehind { val part = if (i < here || i == here && here == all.lastIndex) 1f else if (i == here) gone.value else 0f; drawRect(White, size = Size(size.width * part, size.height)) }) } } } }

/** A number that counts up to what it is. */
@Composable private fun Counted(to: Long, words: (Long) -> String) { val motion = LocalMotionPolicy.current; val part = remember(to) { Animatable(if (motion.reduced) 1f else 0f) }; LaunchedEffect(to) { part.animateTo(1f, GlassMotion.unfolds(motion)) }
    Text(words((to * part.value).toLong()), color = White, style = WatchLook.huge, textAlign = TextAlign.Center) }
@Composable private fun Say(words: String, large: Boolean = false) = Text(words, color = if (large) White else White.copy(alpha = .86f), style = if (large) WatchLook.title else WatchLook.heading, textAlign = TextAlign.Center)
@Composable private fun YearWords(part: YearPart, tale: YearTale, model: WatchModel, said: String?, onAdd: () -> Unit, onShare: () -> Unit) { when (part) {
    YearPart.Whole -> { Say(string(R.string.watch_year_of, tale.year)); Counted(tale.wholeMs, ::timeWords); Say(string(R.string.watch_year_watched)); if (tale.videos > 0) Say(quantity(R.plurals.watch_videos, tale.videos), large = true); tale.since?.let { if (it.dayOfYear > 7) Say(string(R.string.watch_year_since, dateWords(it))) } }
    YearPart.Channels -> { Say(string(R.string.watch_year_channels)); Bars(tale.channels) }
    YearPart.Topics -> { Say(string(R.string.watch_year_topics)); Bars(tale.topics) }
    YearPart.Months -> { val best = tale.months.indices.maxBy { tale.months[it] }; Say(string(R.string.watch_year_month)); Text(monthName(best + 1), color = White, style = WatchLook.huge, textAlign = TextAlign.Center); MonthBars(tale.months, best); Say(timeWords(tale.months[best])) }
    YearPart.Best -> tale.best?.let { (day, ms) -> Say(string(R.string.watch_year_best)); Say(dateWords(day), large = true); Counted(ms, ::timeWords) }
    YearPart.Row -> { Say(string(R.string.watch_year_row)); Counted(tale.row.toLong()) { quantity(R.plurals.watch_year_days, it.toInt()) }; Say(string(R.string.watch_year_on_days, tale.days)) }
    YearPart.All -> { Say(string(R.string.watch_year_of, tale.year)); Say(timeWords(tale.wholeMs), large = true); tale.channels.firstOrNull()?.let { Say(string(R.string.watch_year_most, it.name)) }; tale.first?.let { Say(string(R.string.watch_year_first, it.title)) }; Choice(string(R.string.share), "watch_year_share", WatchLook.chosen, WatchLook.onChosen, onShare); PastPart(model, said, onAdd); Text(string(if (tale.fromPast) R.string.watch_year_from_both else R.string.watch_stats_from), color = White.copy(alpha = .8f), style = WatchLook.small, textAlign = TextAlign.Center) } } }
@Composable private fun Bars(all: List<Share>) { val motion = LocalMotionPolicy.current; val most = all.maxOf { it.ms }.coerceAtLeast(1L); all.forEachIndexed { at, one -> val grown = remember(one.id) { Animatable(if (motion.reduced) 1f else 0f) }; LaunchedEffect(one.id) { delay(at * 3L * GlassMotion.staggerMs); grown.animateTo(1f, GlassMotion.unfolds(motion)) }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(WatchLook.badgePadH)) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) { Text("${at + 1}", color = White, style = WatchLook.title); Text(one.name, color = White, style = WatchLook.heading, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); Text(timeWords(one.ms), color = White, style = WatchLook.button) }
        Canvas(Modifier.fillMaxWidth().height(WatchLook.badgeEdge)) { drawRoundRect(White.copy(alpha = .9f), size = Size((size.width * one.ms / most * grown.value).coerceAtLeast(size.height), size.height), cornerRadius = CornerRadius(size.height / 2)) } } } }
@Composable private fun MonthBars(months: List<Long>, best: Int) { val most = months.max().coerceAtLeast(1L); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.Bottom) { months.forEachIndexed { at, ms -> Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
    Canvas(Modifier.fillMaxWidth().height(WatchLook.levelHigh)) { val tall = (size.height * ms / most).coerceAtLeast(size.width / 2); drawRoundRect(White.copy(alpha = if (at == best) 1f else .45f), Offset(0f, size.height - tall), Size(size.width, tall), CornerRadius(size.width / 2)) }; Text(monthName(at + 1, short = true), color = White, style = WatchLook.small) } } } }
/** Light in the part's colours that wanders slowly. */
@Composable private fun YearLight(part: YearPart) { val clock = rememberLoopClock(); val inks = part.inks.map { Color(it) }
    Canvas(Modifier.fillMaxSize()) { drawRect(inks[0]); val t = clock() / 1000f; for (i in 0 until 5) { val turn = i * 2 * PI.toFloat() / 5; val at = Offset(size.width * (.5f + .46f * sin(t * .21f + turn)), size.height * (.5f + .44f * cos(t * .17f + turn * 1.7f))); val r = size.maxDimension * (.34f + .05f * sin(t * .4f + i)); drawCircle(Brush.radialGradient(listOf(inks[1 + i % 2].copy(alpha = .75f), Color.Transparent), at, r), r, at) }; drawRect(Color.Black.copy(alpha = .22f)) } }
