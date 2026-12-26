package com.musicglass.personal.watch

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.musicglass.personal.AccentMode
import com.musicglass.personal.Looks
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.PlaybackStatus
import com.musicglass.personal.R
import com.musicglass.personal.artworkColour
import com.musicglass.personal.hapticClick
import com.musicglass.personal.rememberLoopClock
import com.musicglass.personal.string
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** How long was watched on each day of a week. It stays on this phone, beside the settings, and is no setting. */
internal class WatchTime(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("watch", Context.MODE_PRIVATE)
    private fun kept(): Map<Long, Long> = prefs.getString(KEY, null).orEmpty().split(',').mapNotNull { one -> val day = one.substringBefore(':').toLongOrNull(); val ms = one.substringAfter(':', "").toLongOrNull(); if (day == null || ms == null || ms < 0) null else day to ms }.toMap()
    fun add(ms: Long, day: Long = LocalDate.now().toEpochDay()) { if (ms <= 0) return; val all = kept().filterKeys { it in day - 6..day }.toMutableMap(); all[day] = (all[day] ?: 0L) + ms; prefs.edit().putString(KEY, all.entries.joinToString(",") { "${it.key}:${it.value}" }).apply() }
    /** The last seven days, today at the end. */
    fun week(day: Long = LocalDate.now().toEpochDay()): List<Long> = kept().let { all -> (6 downTo 0).map { all[day - it] ?: 0L } }
    private companion object { const val KEY = "time_spent" }
}
internal fun timeWords(ms: Long): String = (ms / 60_000).toInt().let { if (it < 60) string(R.string.watch_time_minutes, it) else string(R.string.watch_time_hours, it / 60, it % 60) }

/** How long someone has watched without a rest. Ten minutes without a video are one. */
internal class RestClock {
    private var watched = 0L; private var stopped: Long? = null
    val minutes get() = (watched / 60_000).toInt()
    fun begins(now: Long) { if (stopped?.let { now - it >= RESTED_MS } == true) watched = 0; stopped = null }
    fun stops(now: Long) { if (stopped == null) stopped = now }
    /** Whether a break is due after [ms] more; [every] is in minutes, 0 for never. */
    fun goes(ms: Long, every: Int): Boolean { watched += ms; return every > 0 && watched >= every * 60_000L }
    fun again() { watched = 0 }
}
private const val RESTED_MS = 600_000L

/** The night [now] belongs to when it is between [from] and [to], in minutes of the day; one that goes over midnight is the evening's. Null by day. */
internal fun bedNight(now: LocalDateTime, from: Int, to: Int): LocalDate? { val minute = now.hour * 60 + now.minute; val day = now.toLocalDate()
    return when { from == to -> null; from < to -> day.takeIf { minute in from until to }; minute >= from -> day; minute < to -> day.minusDays(1); else -> null } }

/** Bedtime is said once a night. Where the video may be finished first, that is once another one plays or this one has ended; a Short is not waited for. */
internal class BedClock(private val waits: () -> Boolean) {
    private var since: Pair<LocalDate, String>? = null
    fun asks(night: LocalDate?, asked: Long, id: String, ended: Boolean, short: Boolean): Boolean { if (night == null || night.toEpochDay() == asked) { since = null; return false }
        if (!waits() || short || ended) return true; val first = since?.takeIf { it.first == night } ?: (night to id).also { since = it }; return first.second != id }
}

private enum class Reminder { Break, Bed, Limit }

/** What Watch does by itself while it is open: it takes the colour of the video when asked to, lets old history go, counts what is watched, and says when it is time for a break or for bed. */
@Composable internal fun WatchHabits(model: WatchModel, nav: WatchNav) {
    val context = LocalContext.current; val choices = model.choices; val playback = model.playback
    val follows = Looks.of(context, AppSide.Watch).mode == AccentMode.MatchArtwork; val shown = model.shortNow?.takeIf { model.shortPlays }?.video?.id ?: model.video?.id
    LaunchedEffect(follows, shown) { if (follows && shown != null) artworkColour(context, watchPicture(shown))?.let { Looks.onPicture(context, it) } }
    val keeps = choices.pick(WatchPick.KeepHistory); LaunchedEffect(model, keeps) { choices.historyFrom()?.let { from -> val at = from.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(); model.change { forgetBefore(model.owner, at) } } }
    var says by remember(model) { mutableStateOf<Reminder?>(null) }; val rest = remember(model) { RestClock() }; val bed = remember(model) { BedClock { choices.on(WatchSwitch.BedWaits) } }; val time = remember(context) { WatchTime(context) }
    val night = remember(context) { context.getSharedPreferences("watch", Context.MODE_PRIVATE) }; var later by remember(model) { mutableStateOf(0L) }
    fun bedDue(id: String, ended: Boolean) = choices.on(WatchSwitch.Bed) && SystemClock.elapsedRealtime() >= later && bed.asks(bedNight(LocalDateTime.now(), choices.pick(WatchPick.BedFrom), choices.pick(WatchPick.BedTo)), night.getLong(BED_SAID, Long.MIN_VALUE), id, ended, model.shortPlays)
    val spent = remember(model) { SpentClock({ one -> model.change { addSpent(model.owner, one) } }) }; val about = remember(model) { SpentClock({ one -> model.change { addSpent(model.owner, one) } }) }; val topics = remember(about) { TopicClock { topic, ms -> about.add(TOPIC_SPENT + topic, topic, ms) } }; val more = remember(model) { HashMap<String, Int>() }; var limit by remember(model) { mutableStateOf<DayLimit?>(null) }
    fun say(what: Reminder) { playback.pause(); says = what }
    // Only while a video is seen to play: listening with the screen off is neither watched nor interrupted.
    LaunchedEffect(model) { snapshotFlow { Triple(playback.state.watch && playback.state.playing && PlaybackModes.seen, playback.state.mediaId, playback.state.watch && playback.state.playback.status == PlaybackStatus.Ended) }.collectLatest { (plays, id, ended) ->
        if (!plays) { spent.flush(); about.flush(); rest.stops(SystemClock.elapsedRealtime()); if (ended && says == null && bedDue(id, ended = true)) say(Reminder.Bed); return@collectLatest }
        var at = SystemClock.elapsedRealtime(); rest.begins(at); if (says == null && bedDue(id, ended = false)) { say(Reminder.Bed); return@collectLatest }
        while (true) { delay(LOOKS_MS); val now = SystemClock.elapsedRealtime(); val passed = now - at; at = now; if (!choices.on(WatchSwitch.Private)) time.add(passed); val due = rest.goes(passed, choices.pick(WatchPick.Rest)); val of = model.spentOn(); if (of != null && !choices.on(WatchSwitch.Private)) topics.goes(id.orEmpty(), model.topicNow(), passed); if (of != null && !choices.on(WatchSwitch.Private)) spent.add(of.first, of.second, passed); if (says != null) continue
            if (of != null) model.limitNow(of.first, spent.pending(of.first), more)?.let { limit = it; say(Reminder.Limit) }; if (says != null) continue
            if (bedDue(id, ended = false)) say(Reminder.Bed) else if (due) say(Reminder.Break) } } }
    if (says == Reminder.Limit) limit?.let { over -> fun leave() { says = null; model.full = false; if (over.of == SHORTS_SPENT) nav.choose(WatchRoot.Home) else model.close() }
        LimitReached(over, ::leave) { says = null; more[over.of] = (more[over.of] ?: 0) + MORE_MINUTES; playback.resume() } }
    says?.takeIf { it != Reminder.Limit }?.let { what -> val bedtime = what == Reminder.Bed
        fun done() { says = null; if (bedtime) bedNight(LocalDateTime.now(), choices.pick(WatchPick.BedFrom), choices.pick(WatchPick.BedTo))?.let { night.edit().putLong(BED_SAID, it.toEpochDay()).apply() } else rest.again() }
        WatchPanel(::done, full = true) { Reminds(bedtime, if (bedtime) string(R.string.watch_bed_said, LocalTime.now().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))) else string(R.string.watch_break_said, timeWords(rest.minutes * 60_000L)),
            onMore = { if (bedtime) { says = null; later = SystemClock.elapsedRealtime() + MORE_MS } else done(); playback.resume() }, onDone = { done(); model.full = false; model.open = false }, onChange = { done(); model.full = false; model.open = false; nav.open(WatchRoute.Settings(WatchGroup.Rest)) }) } }
}
private const val MORE_MINUTES = 10; private const val LOOKS_MS = 5_000L; private const val MORE_MS = 600_000L; private const val BED_SAID = "bed_said"

@Composable private fun Reminds(bedtime: Boolean, said: String, onMore: () -> Unit, onDone: () -> Unit, onChange: () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.inset).padding(bottom = WatchLook.inset).testTag(if (bedtime) "watch_bed" else "watch_break"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
    RestScene(bedtime); Text(string(if (bedtime) R.string.watch_bed_title else R.string.watch_break_title), color = White, style = WatchLook.heading, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
    Text(said, color = WatchLook.dim, style = WatchLook.body, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = WatchLook.gap))
    Choice(string(if (bedtime) R.string.watch_bed_done else R.string.watch_break_done), "watch_rest_done", WatchLook.chosen, WatchLook.onChosen, onDone); Choice(string(if (bedtime) R.string.watch_bed_more else R.string.watch_break_on), "watch_rest_more", WatchLook.pill, White, onMore)
    Choice(string(R.string.watch_break_change), "watch_rest_change", Color.Transparent, WatchLook.accent, onChange) }
@Composable internal fun Choice(words: String, tag: String, ground: Color, ink: Color, onClick: () -> Unit) = Box(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clip(CircleShape).background(ground).clickable(role = Role.Button, onClick = hapticClick(onClick)).testTag(tag), contentAlignment = Alignment.Center) { Text(words, color = ink, style = WatchLook.button) }

/** A pause that breathes slowly, or a moon among stars that twinkle. It stands still for who asked for less motion. */
@Composable internal fun RestScene(bedtime: Boolean) { val clock = rememberLoopClock(); val tint = WatchLook.accent
    Canvas(Modifier.size(WatchLook.heart)) { val t = clock() / 1000f; val r = size.minDimension / 2
        if (!bedtime) { val breath = .5f + .5f * sin(t * 2 * PI.toFloat() / BREATH_S)
            repeat(3) { ring -> drawCircle(tint.copy(alpha = .16f - .04f * ring), r * (.5f + (.12f + .05f * breath) * (ring + 1))) }; drawCircle(tint, r * (.5f + .04f * breath))
            val ink = WatchLook.onAccent; val wide = r * .13f; val high = r * .42f; for (side in listOf(-1, 1)) drawRoundRect(ink, Offset(center.x + side * r * .14f - wide / 2, center.y - high / 2), Size(wide, high), CornerRadius(wide / 2)) }
        else { val whole = Path().apply { addOval(Rect(center, r * .52f)) }; val bite = Path().apply { addOval(Rect(center + Offset(r * .27f, -r * .16f), r * .46f)) }
            drawCircle(tint.copy(alpha = .14f), r * (.8f + .05f * sin(t))); drawPath(Path.combine(PathOperation.Difference, whole, bite), Color(MOON))
            STARS.forEachIndexed { i, (x, y, big) -> drawCircle(White.copy(alpha = .35f + .6f * (.5f + .5f * sin(t * (1.1f + i * .23f) + i * 1.7f))), r * big, center + Offset(r * x, r * y)) } } } }
private const val BREATH_S = 6f; private const val MOON = 0xFFFFE7A8
private val STARS = listOf(Triple(.5f, -.55f, .035f), Triple(.72f, -.05f, .025f), Triple(-.62f, -.5f, .028f), Triple(.34f, -.12f, .03f), Triple(-.78f, .2f, .022f), Triple(.56f, .5f, .026f))
